import { useCallback, useEffect, useRef, useState } from 'react';
import {
  Check,
  Lock,
  Mic,
  MicOff,
  Phone,
  PhoneOff,
  SwitchCamera,
  Video,
  VideoOff,
  Volume2,
  Volume1,
} from 'lucide-react';
import {
  acceptCallSignal,
  applyAudioSinkId,
  clearCallSignal,
  initiateCallSignal,
  isSinkIdSupported,
  PsiRaWebRtcSession,
  rejectCallSignal,
  subscribeCallSignal,
} from '../services/callService';
import type { CallDirection, CallType } from '../types/models';

export interface ActiveCallInfo {
  direction: CallDirection;
  callType: CallType;
  targetUid: string;
  targetName: string;
}

interface CallModalProps {
  myUid: string;
  myName: string;
  call: ActiveCallInfo;
  onClose: () => void;
}

const RING_TIMEOUT_MS = 45_000;

export function CallModal({ myUid, myName, call, onClose }: CallModalProps) {
  const [status, setStatus] = useState<'ringing' | 'connecting' | 'connected' | 'ended' | 'error'>(
    'ringing',
  );
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [muted, setMuted] = useState(false);
  const [cameraOff, setCameraOff] = useState(false);
  const [facingMode, setFacingMode] = useState<'user' | 'environment'>('user');
  const [flippingCamera, setFlippingCamera] = useState(false);
  const [elapsedSec, setElapsedSec] = useState(0);

  const [audioOutputs, setAudioOutputs] = useState<MediaDeviceInfo[]>([]);
  const [selectedSinkId, setSelectedSinkId] = useState<string>('default');
  const [showAudioMenu, setShowAudioMenu] = useState(false);
  const [speakerFallbackOn, setSpeakerFallbackOn] = useState(true);
  const [routeNotice, setRouteNotice] = useState<string | null>(null);

  const sinkSupported = isSinkIdSupported();

  const mutedRef = useRef(muted);
  const cameraOffRef = useRef(cameraOff);
  const facingModeRef = useRef(facingMode);
  const selectedSinkIdRef = useRef(selectedSinkId);
  mutedRef.current = muted;
  cameraOffRef.current = cameraOff;
  facingModeRef.current = facingMode;
  selectedSinkIdRef.current = selectedSinkId;

  const sessionRef = useRef<PsiRaWebRtcSession | null>(null);
  const closeTimerRef = useRef<ReturnType<typeof setTimeout> | null>(null);
  const unmountedRef = useRef(false);
  const localVideoRef = useRef<HTMLVideoElement | null>(null);
  const remoteVideoRef = useRef<HTMLVideoElement | null>(null);
  const remoteAudioRef = useRef<HTMLAudioElement | null>(null);

  useEffect(() => {
    unmountedRef.current = false;
    return () => {
      unmountedRef.current = true;
      if (closeTimerRef.current !== null) {
        clearTimeout(closeTimerRef.current);
        closeTimerRef.current = null;
      }
    };
  }, []);

  useEffect(() => {
    if (status !== 'connected') return;
    const timer = setInterval(() => setElapsedSec((s) => s + 1), 1000);
    return () => clearInterval(timer);
  }, [status]);

  const refreshAudioOutputs = useCallback(async () => {
    if (!navigator.mediaDevices?.enumerateDevices) return;
    try {
      const devices = await navigator.mediaDevices.enumerateDevices();
      const outputs = devices.filter((d) => d.kind === 'audiooutput');
      setAudioOutputs(outputs);
    } catch {
      setAudioOutputs([]);
    }
  }, []);

  useEffect(() => {
    void refreshAudioOutputs();
    const mediaDevices = navigator.mediaDevices;
    if (!mediaDevices?.addEventListener) return;
    const onDeviceChange = () => void refreshAudioOutputs();
    mediaDevices.addEventListener('devicechange', onDeviceChange);
    return () => mediaDevices.removeEventListener('devicechange', onDeviceChange);
  }, [refreshAudioOutputs]);

  const applySinkSelection = useCallback(async (sinkId: string) => {
    setSelectedSinkId(sinkId);
    setShowAudioMenu(false);
    try {
      const appliedAudio = await applyAudioSinkId(remoteAudioRef.current, sinkId);
      await applyAudioSinkId(remoteVideoRef.current, sinkId).catch(() => false);
      if (appliedAudio) {
        const label =
          audioOutputs.find((d) => d.deviceId === sinkId)?.label || 'Selected audio output';
        setRouteNotice(label);
      }
    } catch {
      setRouteNotice('Unable to switch audio output');
    }
  }, [audioOutputs]);

  useEffect(() => {
    if (!routeNotice) return;
    const t = setTimeout(() => setRouteNotice(null), 2400);
    return () => clearTimeout(t);
  }, [routeNotice]);

  const closeAfterDelay = useCallback(
    (message: string, nextStatus: 'ended' | 'error' = 'ended', delayMs = 1200) => {
      if (unmountedRef.current) return;
      setStatus(nextStatus);
      setErrorMsg(message);
      if (closeTimerRef.current !== null) {
        clearTimeout(closeTimerRef.current);
      }
      closeTimerRef.current = setTimeout(() => {
        closeTimerRef.current = null;
        if (!unmountedRef.current) {
          onClose();
        }
      }, delayMs);
    },
    [onClose],
  );

  const createSession = () => {
    const session = new PsiRaWebRtcSession(myUid, call.targetUid, call.callType, {
      onRemoteStream: (stream) => {
        if (call.callType === 'video' && remoteVideoRef.current) {
          if (remoteVideoRef.current.srcObject !== stream) {
            remoteVideoRef.current.srcObject = stream;
          }
          void remoteVideoRef.current.play().catch(() => undefined);
        }
        if (remoteAudioRef.current) {
          if (remoteAudioRef.current.srcObject !== stream) {
            remoteAudioRef.current.srcObject = stream;
          }
          if (sinkSupported && selectedSinkIdRef.current !== 'default') {
            void applyAudioSinkId(remoteAudioRef.current, selectedSinkIdRef.current).catch(
              () => undefined,
            );
          }
          void remoteAudioRef.current.play().catch(() => undefined);
        }
      },
      onCallReady: () => {
        if (!unmountedRef.current) setStatus('connected');
      },
      onCallEnded: () => {
        if (!unmountedRef.current) onClose();
      },
      onError: (msg) => {
        if (!unmountedRef.current) {
          setStatus('error');
          setErrorMsg(msg);
        }
      },
    });
    session.setInitialMediaState({
      muted: mutedRef.current,
      cameraOff: cameraOffRef.current,
      facingMode: facingModeRef.current,
    });
    sessionRef.current = session;
    return session;
  };

  useEffect(() => {
    if (call.direction !== 'outgoing') return;
    let cancelled = false;
    let signalInitiated = false;
    let unsubSignal: (() => void) | null = null;
    let ringTimeout: ReturnType<typeof setTimeout> | null = null;

    const clearTimersAndSub = () => {
      if (ringTimeout !== null) {
        clearTimeout(ringTimeout);
        ringTimeout = null;
      }
      unsubSignal?.();
      unsubSignal = null;
    };

    const start = async () => {
      try {
        const session = createSession();
        const localStream = await session.startLocalMedia({
          muted: mutedRef.current,
          cameraOff: cameraOffRef.current,
          facingMode: facingModeRef.current,
        });
        if (cancelled) {
          await session.close({ clearSignal: false });
          return;
        }
        void refreshAudioOutputs();
        if (call.callType === 'video' && localVideoRef.current) {
          localVideoRef.current.srcObject = localStream;
        }
        await initiateCallSignal(myUid, myName, call.targetUid, call.callType);
        signalInitiated = true;
        if (cancelled) {
          await session.close({ clearSignal: true });
          return;
        }

        let sawCallNode = false;
        let hasStarted = false;

        ringTimeout = setTimeout(() => {
          if (cancelled || hasStarted) return;
          clearTimersAndSub();
          void session.close({ clearSignal: true });
          sessionRef.current = null;
          closeAfterDelay('No answer', 'ended', 1200);
        }, RING_TIMEOUT_MS);

        unsubSignal = subscribeCallSignal(call.targetUid, (signal) => {
          if (cancelled) return;
          if (signal) {
            sawCallNode = true;
          }
          if (signal?.status === 'accepted' && !hasStarted) {
            hasStarted = true;
            if (ringTimeout !== null) {
              clearTimeout(ringTimeout);
              ringTimeout = null;
            }
            setStatus('connecting');
            void session.startOutgoingCall().catch((err) => {
              if (!cancelled) {
                setStatus('error');
                setErrorMsg(err instanceof Error ? err.message : 'Failed to start call.');
              }
            });
          } else if (signal?.status === 'rejected' || (sawCallNode && !signal)) {
            clearTimersAndSub();
            void session.close({ clearSignal: signal?.status === 'rejected' });
            sessionRef.current = null;
            closeAfterDelay(
              signal?.status === 'rejected' ? 'Call rejected' : 'Call ended',
              'ended',
              1200,
            );
          }
        });
      } catch (err) {
        clearTimersAndSub();
        if (!cancelled) {
          if (sessionRef.current) {
            void sessionRef.current.close({ clearSignal: signalInitiated });
            sessionRef.current = null;
          }
          setStatus('error');
          setErrorMsg(err instanceof Error ? err.message : 'Failed to start call.');
        }
      }
    };

    // Defer start to next tick so React StrictMode's synchronous double-mount
    // cancels the first mount before creating media streams or writing Firebase signals.
    const startTimer = setTimeout(() => {
      if (!cancelled) {
        void start();
      }
    }, 0);

    return () => {
      cancelled = true;
      clearTimeout(startTimer);
      clearTimersAndSub();
      if (sessionRef.current) {
        void sessionRef.current.close({ clearSignal: signalInitiated });
        sessionRef.current = null;
      }
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  useEffect(() => {
    if (call.direction !== 'incoming') return;
    let cancelled = false;

    const unsubSignal = subscribeCallSignal(myUid, (signal) => {
      if (cancelled) return;
      if (!signal || signal.status === 'ended' || signal.status === 'rejected') {
        if (sessionRef.current) {
          void sessionRef.current.close({ clearSignal: false });
          sessionRef.current = null;
        }
        onClose();
      }
    });

    return () => {
      cancelled = true;
      unsubSignal();
      if (sessionRef.current) {
        void sessionRef.current.close({ clearSignal: false });
        sessionRef.current = null;
      }
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const handleAccept = async () => {
    setStatus('connecting');
    try {
      const session = createSession();
      const localStream = await session.startLocalMedia({
        muted: mutedRef.current,
        cameraOff: cameraOffRef.current,
        facingMode: facingModeRef.current,
      });
      void refreshAudioOutputs();
      if (call.callType === 'video' && localVideoRef.current) {
        localVideoRef.current.srcObject = localStream;
      }
      await acceptCallSignal(myUid);
      await session.acceptIncomingCall();
    } catch (err) {
      setStatus('error');
      setErrorMsg(err instanceof Error ? err.message : 'Failed to accept call.');
    }
  };

  const handleReject = async () => {
    await rejectCallSignal(myUid).catch(() => undefined);
    await clearCallSignal(myUid, call.targetUid).catch(() => undefined);
    onClose();
  };

  const handleEnd = async () => {
    await sessionRef.current?.close();
    await clearCallSignal(myUid, call.targetUid).catch(() => undefined);
    onClose();
  };

  const toggleMute = () => {
    const next = !muted;
    setMuted(next);
    mutedRef.current = next;
    sessionRef.current?.toggleMute(next);
  };

  const toggleCamera = () => {
    const next = !cameraOff;
    setCameraOff(next);
    cameraOffRef.current = next;
    sessionRef.current?.toggleVideo(next);
  };

  const handleFlipCamera = async () => {
    if (call.callType !== 'video' || flippingCamera) return;
    const nextFacing = facingMode === 'user' ? 'environment' : 'user';
    setFacingMode(nextFacing);
    facingModeRef.current = nextFacing;

    if (!sessionRef.current) return;
    setFlippingCamera(true);
    try {
      const updatedStream = await sessionRef.current.flipCamera();
      if (updatedStream && localVideoRef.current) {
        localVideoRef.current.srcObject = updatedStream;
      }
    } catch {
      setRouteNotice('Camera flip unavailable on this device');
    } finally {
      setFlippingCamera(false);
    }
  };

  const handleSpeakerAction = () => {
    if (sinkSupported && audioOutputs.length > 0) {
      setShowAudioMenu((v) => !v);
      return;
    }
    const next = !speakerFallbackOn;
    setSpeakerFallbackOn(next);
    if (remoteAudioRef.current) {
      remoteAudioRef.current.volume = next ? 1.0 : 0.45;
    }
    setRouteNotice(next ? 'Speaker output: High' : 'Speaker output: Earpiece / Low');
  };

  const formatDuration = (sec: number) => {
    const m = String(Math.floor(sec / 60)).padStart(2, '0');
    const s = String(sec % 60).padStart(2, '0');
    return `${m}:${s}`;
  };

  const statusText =
    status === 'ringing'
      ? call.direction === 'incoming'
        ? 'Incoming encrypted call...'
        : 'Ringing...'
      : status === 'connecting'
        ? 'Connecting P2P...'
        : status === 'connected'
          ? formatDuration(elapsedSec)
          : status === 'ended'
            ? errorMsg ?? 'Call ended'
            : errorMsg ?? 'Call failed';

  const statusPill = (
    <div className={`call-status-pill ${status}`}>
      <span className="call-status-dot" />
      <Lock size={12} strokeWidth={2} />
      <span>{call.callType === 'video' ? 'E2EE VIDEO' : 'E2EE VOICE'}</span>
      <span className="call-status-sep">&middot;</span>
      <span className="call-status-time">{statusText}</span>
    </div>
  );

  const controlsBar = (
    <div className="call-controls-wrap">
      {showAudioMenu && sinkSupported && audioOutputs.length > 0 && (
        <div className="call-audio-menu" role="menu">
          <div className="call-audio-menu-title">Audio Output Route</div>
          {audioOutputs.map((device, index) => {
            const id = device.deviceId || 'default';
            const isSelected = selectedSinkId === id;
            return (
              <button
                key={`${id}-${index}`}
                type="button"
                className={`call-audio-option ${isSelected ? 'active' : ''}`}
                onClick={() => void applySinkSelection(id)}
              >
                <span>{device.label || `Audio Output ${index + 1}`}</span>
                {isSelected && <Check size={14} strokeWidth={2.2} />}
              </button>
            );
          })}
        </div>
      )}

      {routeNotice && <div className="call-route-toast">{routeNotice}</div>}

      <div className="call-controls-glass">
        <button
          type="button"
          className={`call-fab ${muted ? 'is-muted' : ''}`}
          onClick={toggleMute}
          aria-label={muted ? 'Unmute' : 'Mute'}
          title={muted ? 'Unmute microphone' : 'Mute microphone'}
        >
          {muted ? <MicOff size={19} strokeWidth={1.9} /> : <Mic size={19} strokeWidth={1.9} />}
        </button>

        {call.callType === 'video' && (
          <>
            <button
              type="button"
              className={`call-fab ${cameraOff ? 'is-muted' : ''}`}
              onClick={toggleCamera}
              aria-label={cameraOff ? 'Turn camera on' : 'Turn camera off'}
              title={cameraOff ? 'Turn camera on' : 'Turn camera off'}
            >
              {cameraOff ? (
                <VideoOff size={19} strokeWidth={1.9} />
              ) : (
                <Video size={19} strokeWidth={1.9} />
              )}
            </button>

            <button
              type="button"
              className="call-fab"
              onClick={() => void handleFlipCamera()}
              disabled={flippingCamera}
              aria-label="Flip camera"
              title={`Switch camera (${facingMode === 'user' ? 'Front' : 'Rear'})`}
            >
              <SwitchCamera size={19} strokeWidth={1.9} />
            </button>
          </>
        )}

        <button
          type="button"
          className={`call-fab ${showAudioMenu || !speakerFallbackOn ? 'is-active' : ''}`}
          onClick={handleSpeakerAction}
          aria-label="Audio output route"
          title={
            sinkSupported && audioOutputs.length > 0
              ? 'Select speaker / audio output'
              : 'Toggle speaker level'
          }
        >
          {speakerFallbackOn ? (
            <Volume2 size={19} strokeWidth={1.9} />
          ) : (
            <Volume1 size={19} strokeWidth={1.9} />
          )}
        </button>

        {status === 'ringing' && call.direction === 'incoming' ? (
          <>
            <button
              type="button"
              className="call-fab accept"
              onClick={handleAccept}
              aria-label="Accept call"
              title="Accept call"
            >
              <Phone size={19} strokeWidth={2} />
            </button>
            <button
              type="button"
              className="call-fab end"
              onClick={handleReject}
              aria-label="Reject call"
              title="Decline call"
            >
              <PhoneOff size={19} strokeWidth={2} />
            </button>
          </>
        ) : (
          <button
            type="button"
            className="call-fab end"
            onClick={handleEnd}
            aria-label="End call"
            title="End call"
          >
            <PhoneOff size={19} strokeWidth={2} />
          </button>
        )}
      </div>
    </div>
  );

  return (
    <div className="modal-backdrop">
      <div
        className={`modal-card call-modal-card ${call.callType === 'video' ? 'video' : 'voice'}`}
      >
        <audio ref={remoteAudioRef} autoPlay playsInline />

        {call.callType === 'video' ? (
          <div className="call-video-stage">
            <video ref={remoteVideoRef} className="call-remote-video" autoPlay playsInline />

            <div className="call-stage-top">
              {statusPill}
              <div className="call-peer-chip">{call.targetName}</div>
            </div>

            <div className="call-local-pip">
              <video
                ref={localVideoRef}
                className="call-local-video"
                autoPlay
                playsInline
                muted
              />
              {cameraOff && (
                <div className="call-pip-off">
                  <VideoOff size={18} strokeWidth={1.9} />
                </div>
              )}
            </div>

            <div className="call-stage-bottom">{controlsBar}</div>
          </div>
        ) : (
          <div className="call-voice-stage">
            {statusPill}
            <div className="call-voice-avatar-wrap">
              <div className="avatar call-voice-avatar">
                {call.targetName.slice(0, 2).toUpperCase()}
              </div>
              <h3 className="call-voice-name">{call.targetName}</h3>
            </div>
            {controlsBar}
          </div>
        )}
      </div>
    </div>
  );
}
