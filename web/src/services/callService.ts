import {
  get,
  onChildAdded,
  onValue,
  push,
  ref,
  remove,
  set,
  update,
} from 'firebase/database';
import { db, ORACLE_TURN_HOST } from '../config/firebase';
import type { CallSignal, CallType, IceCandidatePayload } from '../types/models';

export function buildIceServers(_callType: CallType = 'voice'): RTCIceServer[] {
  return [
    { urls: 'stun:stun.l.google.com:19302' },
    { urls: `stun:${ORACLE_TURN_HOST}` },
    {
      urls: `turn:${ORACLE_TURN_HOST}`,
      username: 'psira',
      credential: '94aa22dcea59f05adf0e9380fb663ee3',
    },
    {
      urls: `turn:${ORACLE_TURN_HOST}?transport=tcp`,
      username: 'psira',
      credential: '94aa22dcea59f05adf0e9380fb663ee3',
    },
  ];
}

export function listenForIncomingCalls(
  myUid: string,
  onIncoming: (signal: CallSignal) => void,
  onCancelled?: () => void,
): () => void {
  const myCallRef = ref(db, `calls/${myUid}`);
  return onValue(myCallRef, (snap) => {
    const val = snap.val() as CallSignal | null;
    if (!val || val.status === 'ended' || val.status === 'rejected') {
      onCancelled?.();
      return;
    }
    if ((val.status === 'ringing' || (val.status as string) === 'calling') && val.callerUid) {
      onIncoming(val);
    }
  });
}

export function subscribeCallSignal(
  uid: string,
  onSignal: (signal: CallSignal | null) => void,
): () => void {
  const callRef = ref(db, `calls/${uid}`);
  return onValue(callRef, (snap) => {
    onSignal((snap.val() as CallSignal | null) ?? null);
  });
}

export async function initiateCallSignal(
  myUid: string,
  myName: string,
  targetUid: string,
  callType: CallType,
): Promise<void> {
  const existingSnap = await get(ref(db, `calls/${targetUid}`));
  if (existingSnap.exists()) {
    throw new Error('User is currently busy on another call.');
  }
  await remove(ref(db, `calls/${myUid}`)).catch(() => undefined);
  await set(ref(db, `calls/${targetUid}`), {
    callerUid: myUid,
    callerName: myName,
    callType,
    status: 'ringing',
    timestamp: Date.now(),
  } satisfies CallSignal);
}

export async function acceptCallSignal(myUid: string): Promise<void> {
  await update(ref(db, `calls/${myUid}`), { status: 'accepted' });
}

export async function rejectCallSignal(myUid: string): Promise<void> {
  await update(ref(db, `calls/${myUid}`), { status: 'rejected' });
}

export async function clearCallSignal(myUid: string, targetUid?: string): Promise<void> {
  await remove(ref(db, `calls/${myUid}`)).catch(() => undefined);
  if (targetUid) {
    await remove(ref(db, `calls/${targetUid}`)).catch(() => undefined);
  }
}

export interface WebRtcCallbacks {
  onRemoteStream: (stream: MediaStream) => void;
  onCallReady: () => void;
  onCallEnded: () => void;
  onError: (message: string) => void;
}

export interface LocalMediaOptions {
  muted?: boolean;
  cameraOff?: boolean;
  facingMode?: 'user' | 'environment';
}

export function isSinkIdSupported(): boolean {
  return (
    typeof HTMLMediaElement !== 'undefined' &&
    'setSinkId' in HTMLMediaElement.prototype
  );
}

export async function applyAudioSinkId(
  element: HTMLMediaElement | null,
  sinkId: string,
): Promise<boolean> {
  if (!element) return false;
  const sinkable = element as HTMLMediaElement & {
    setSinkId?: (id: string) => Promise<void>;
  };
  if (typeof sinkable.setSinkId !== 'function') {
    return false;
  }
  await sinkable.setSinkId(sinkId);
  return true;
}

export class PsiRaWebRtcSession {
  private pc: RTCPeerConnection | null = null;
  private localStream: MediaStream | null = null;
  private remoteStream: MediaStream | null = null;
  private unsubscribers: (() => void)[] = [];
  private iceQueue: RTCIceCandidateInit[] = [];
  private isRemoteDescriptionSet = false;
  private isLocalDescriptionSet = false;
  private closed = false;
  private disconnectGraceTimer: ReturnType<typeof setTimeout> | null = null;
  private muted = false;
  private cameraOff = false;
  private facingMode: 'user' | 'environment' = 'user';

  constructor(
    private readonly myUid: string,
    private readonly targetUid: string,
    private readonly callType: CallType,
    private readonly callbacks: WebRtcCallbacks,
  ) {}

  setInitialMediaState(options: LocalMediaOptions): void {
    if (options.muted !== undefined) this.muted = options.muted;
    if (options.cameraOff !== undefined) this.cameraOff = options.cameraOff;
    if (options.facingMode !== undefined) this.facingMode = options.facingMode;
  }

  async startLocalMedia(options?: LocalMediaOptions): Promise<MediaStream> {
    if (options) {
      this.setInitialMediaState(options);
    }
    const stream = await navigator.mediaDevices.getUserMedia({
      audio: true,
      video: this.callType === 'video' ? { facingMode: this.facingMode } : false,
    });
    stream.getAudioTracks().forEach((t) => {
      t.enabled = !this.muted;
    });
    stream.getVideoTracks().forEach((t) => {
      t.enabled = !this.cameraOff;
    });
    this.localStream = stream;
    return stream;
  }

  async flipCamera(): Promise<MediaStream | null> {
    if (this.callType !== 'video') return null;
    this.facingMode = this.facingMode === 'user' ? 'environment' : 'user';
    if (!this.localStream) return null;

    const currentVideoTrack = this.localStream.getVideoTracks()[0];
    const currentDeviceId = currentVideoTrack?.getSettings?.().deviceId;
    let videoConstraint: MediaTrackConstraints = { facingMode: this.facingMode };

    if (navigator.mediaDevices?.enumerateDevices) {
      const devices = await navigator.mediaDevices.enumerateDevices().catch(() => []);
      const videoInputs = devices.filter((d) => d.kind === 'videoinput');
      if (videoInputs.length > 1 && currentDeviceId) {
        const idx = videoInputs.findIndex((d) => d.deviceId === currentDeviceId);
        const nextDevice = videoInputs[(idx + 1) % videoInputs.length];
        if (nextDevice?.deviceId) {
          videoConstraint = { deviceId: { exact: nextDevice.deviceId } };
        }
      }
    }

    const nextStream = await navigator.mediaDevices.getUserMedia({
      audio: false,
      video: videoConstraint,
    });
    const newVideoTrack = nextStream.getVideoTracks()[0];
    if (!newVideoTrack) return this.localStream;

    newVideoTrack.enabled = !this.cameraOff;

    this.localStream.getVideoTracks().forEach((oldTrack) => {
      oldTrack.stop();
      this.localStream?.removeTrack(oldTrack);
    });
    this.localStream.addTrack(newVideoTrack);

    if (this.pc) {
      const videoSender = this.pc
        .getSenders()
        .find((sender) => sender.track?.kind === 'video');
      if (videoSender) {
        await videoSender.replaceTrack(newVideoTrack);
      }
    }

    return this.localStream;
  }

  private initPeerConnection(): RTCPeerConnection {
    const pc = new RTCPeerConnection({
      iceServers: buildIceServers(this.callType),
    });

    this.remoteStream = new MediaStream();
    pc.ontrack = (event) => {
      if (!this.remoteStream) {
        this.remoteStream = new MediaStream();
      }
      const tracks = event.streams[0]?.getTracks().length
        ? event.streams[0].getTracks()
        : event.track
          ? [event.track]
          : [];
      tracks.forEach((track) => {
        if (!this.remoteStream?.getTracks().some((t) => t.id === track.id)) {
          this.remoteStream?.addTrack(track);
        }
      });
      this.callbacks.onRemoteStream(this.remoteStream);
    };

    this.localStream?.getTracks().forEach((track) => {
      if (this.localStream) {
        pc.addTrack(track, this.localStream);
      }
    });

    pc.onicecandidate = (event) => {
      if (!event.candidate) return;
      const payload: IceCandidatePayload = {
        sdpMid: event.candidate.sdpMid ?? '',
        sdpMLineIndex: event.candidate.sdpMLineIndex ?? 0,
        sdp: event.candidate.candidate,
      };
      push(ref(db, `calls/${this.myUid}/iceCandidates`), payload).catch(() => undefined);
    };

    pc.oniceconnectionstatechange = () => {
      if (this.closed) return;
      const state = pc.iceConnectionState;
      if (state === 'connected' || state === 'completed') {
        this.clearDisconnectGraceTimer();
        this.callbacks.onCallReady();
      } else if (state === 'failed') {
        this.clearDisconnectGraceTimer();
        this.callbacks.onError('[PSI-CALL-001] ICE connection failed.');
      } else if (state === 'disconnected') {
        this.clearDisconnectGraceTimer();
        this.disconnectGraceTimer = setTimeout(() => {
          this.disconnectGraceTimer = null;
          if (!this.closed) {
            this.callbacks.onCallEnded();
          }
        }, 6000);
      } else if (state === 'closed') {
        this.clearDisconnectGraceTimer();
        this.callbacks.onCallEnded();
      }
    };

    this.pc = pc;
    return pc;
  }

  async startOutgoingCall(): Promise<void> {
    if (!this.localStream) {
      await this.startLocalMedia();
    }
    const pc = this.initPeerConnection();
    const offer = await pc.createOffer();
    await pc.setLocalDescription(offer);
    this.isLocalDescriptionSet = true;

    await set(ref(db, `calls/${this.targetUid}/offer`), offer.sdp ?? '');

    const unsubAnswer = onValue(ref(db, `calls/${this.targetUid}/answer`), async (snap) => {
      if (!this.isLocalDescriptionSet || this.isRemoteDescriptionSet) return;
      const answerSdp = snap.val() as string | null;
      if (!answerSdp) return;
      try {
        await pc.setRemoteDescription({ type: 'answer', sdp: answerSdp });
        this.isRemoteDescriptionSet = true;
        await this.drainIceCandidates();
      } catch (err) {
        this.callbacks.onError(`[PSI-CALL-001] Failed to set remote answer: ${String(err)}`);
      }
    });
    this.unsubscribers.push(unsubAnswer);
    this.listenForRemoteIce(this.targetUid);
  }

  async acceptIncomingCall(): Promise<void> {
    if (!this.localStream) {
      await this.startLocalMedia();
    }
    const pc = this.initPeerConnection();

    const unsubOffer = onValue(ref(db, `calls/${this.myUid}/offer`), async (snap) => {
      if (this.isRemoteDescriptionSet) return;
      const offerSdp = snap.val() as string | null;
      if (!offerSdp) return;
      try {
        await pc.setRemoteDescription({ type: 'offer', sdp: offerSdp });
        this.isRemoteDescriptionSet = true;
        await this.drainIceCandidates();

        const answer = await pc.createAnswer();
        await pc.setLocalDescription(answer);
        this.isLocalDescriptionSet = true;
        await set(ref(db, `calls/${this.myUid}/answer`), answer.sdp ?? '');
      } catch (err) {
        this.callbacks.onError(`[PSI-CALL-001] Failed to answer call: ${String(err)}`);
      }
    });
    this.unsubscribers.push(unsubOffer);
    this.listenForRemoteIce(this.targetUid);
  }

  private listenForRemoteIce(remoteUid: string): void {
    const unsub = onChildAdded(ref(db, `calls/${remoteUid}/iceCandidates`), async (snap) => {
      const val = snap.val() as Partial<IceCandidatePayload> | null;
      if (!val?.sdp || val.sdpMid === undefined || val.sdpMLineIndex === undefined) return;
      const candidate: RTCIceCandidateInit = {
        sdpMid: val.sdpMid,
        sdpMLineIndex: val.sdpMLineIndex,
        candidate: val.sdp,
      };
      if (this.isRemoteDescriptionSet && this.pc) {
        await this.pc.addIceCandidate(candidate).catch(() => undefined);
      } else {
        this.iceQueue.push(candidate);
      }
    });
    this.unsubscribers.push(unsub);
  }

  private async drainIceCandidates(): Promise<void> {
    if (!this.pc) return;
    for (const candidate of this.iceQueue) {
      await this.pc.addIceCandidate(candidate).catch(() => undefined);
    }
    this.iceQueue = [];
  }

  toggleMute(muted: boolean): void {
    this.muted = muted;
    this.localStream?.getAudioTracks().forEach((t) => {
      t.enabled = !muted;
    });
  }

  toggleVideo(cameraOff: boolean): void {
    this.cameraOff = cameraOff;
    this.localStream?.getVideoTracks().forEach((t) => {
      t.enabled = !cameraOff;
    });
  }

  private clearDisconnectGraceTimer(): void {
    if (this.disconnectGraceTimer !== null) {
      clearTimeout(this.disconnectGraceTimer);
      this.disconnectGraceTimer = null;
    }
  }

  async close(options?: { clearSignal?: boolean }): Promise<void> {
    if (this.closed) return;
    this.closed = true;
    this.clearDisconnectGraceTimer();
    this.unsubscribers.forEach((unsub) => unsub());
    this.unsubscribers = [];
    this.localStream?.getTracks().forEach((t) => t.stop());
    this.pc?.close();
    this.pc = null;
    if (options?.clearSignal !== false) {
      await clearCallSignal(this.myUid, this.targetUid);
    }
  }
}
