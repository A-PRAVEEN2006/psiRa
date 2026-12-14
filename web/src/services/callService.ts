import {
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

export function buildIceServers(callType: CallType): RTCIceServer[] {
  const servers: RTCIceServer[] = [
    { urls: 'stun:stun.l.google.com:19302' },
  ];

  if (callType === 'video') {
    servers.push(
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
    );
  }

  return servers;
}

export function listenForIncomingCalls(
  myUid: string,
  onIncoming: (signal: CallSignal) => void,
): () => void {
  const myCallRef = ref(db, `calls/${myUid}`);
  return onValue(myCallRef, (snap) => {
    const val = snap.val() as CallSignal | null;
    if (val && val.status === 'ringing' && val.callerUid) {
      onIncoming(val);
    }
  });
}

export async function initiateCallSignal(
  myUid: string,
  myName: string,
  targetUid: string,
  callType: CallType,
): Promise<void> {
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

export class PsiRaWebRtcSession {
  private pc: RTCPeerConnection | null = null;
  private localStream: MediaStream | null = null;
  private remoteStream: MediaStream | null = null;
  private unsubscribers: (() => void)[] = [];
  private iceQueue: RTCIceCandidateInit[] = [];
  private isRemoteDescriptionSet = false;
  private isLocalDescriptionSet = false;
  private closed = false;

  constructor(
    private readonly myUid: string,
    private readonly targetUid: string,
    private readonly callType: CallType,
    private readonly callbacks: WebRtcCallbacks,
  ) {}

  async startLocalMedia(): Promise<MediaStream> {
    const stream = await navigator.mediaDevices.getUserMedia({
      audio: true,
      video: this.callType === 'video',
    });
    this.localStream = stream;
    return stream;
  }

  private initPeerConnection(): RTCPeerConnection {
    const pc = new RTCPeerConnection({
      iceServers: buildIceServers(this.callType),
    });

    this.remoteStream = new MediaStream();
    pc.ontrack = (event) => {
      event.streams[0]?.getTracks().forEach((track) => {
        this.remoteStream?.addTrack(track);
      });
      if (this.remoteStream) {
        this.callbacks.onRemoteStream(this.remoteStream);
      }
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
        this.callbacks.onCallReady();
      } else if (state === 'failed') {
        this.callbacks.onError('[PSI-CALL-001] ICE connection failed.');
      } else if (state === 'closed') {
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
    this.localStream?.getAudioTracks().forEach((t) => {
      t.enabled = !muted;
    });
  }

  toggleVideo(cameraOff: boolean): void {
    this.localStream?.getVideoTracks().forEach((t) => {
      t.enabled = !cameraOff;
    });
  }

  async close(): Promise<void> {
    if (this.closed) return;
    this.closed = true;
    this.unsubscribers.forEach((unsub) => unsub());
    this.unsubscribers = [];
    this.localStream?.getTracks().forEach((t) => t.stop());
    this.pc?.close();
    this.pc = null;
    await clearCallSignal(this.myUid, this.targetUid);
  }
}
