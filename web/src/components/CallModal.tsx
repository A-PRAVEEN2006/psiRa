import { useEffect, useRef, useState } from 'react';
import { Mic, MicOff, Phone, PhoneOff, Video, VideoOff } from 'lucide-react';
import {
  acceptCallSignal,
  clearCallSignal,
  initiateCallSignal,
  PsiRaWebRtcSession,
  rejectCallSignal,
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

export function CallModal({ myUid, myName, call, onClose }: CallModalProps) {
  const [status, setStatus] = useState<'ringing' | 'connecting' | 'connected' | 'error'>(
    call.direction === 'incoming' ? 'ringing' : 'connecting',
  );
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [muted, setMuted] = useState(false);
  const [cameraOff, setCameraOff] = useState(false);
  const [elapsedSec, setElapsedSec] = useState(0);

  const sessionRef = useRef<PsiRaWebRtcSession | null>(null);
  const localVideoRef = useRef<HTMLVideoElement | null>(null);
  const remoteVideoRef = useRef<HTMLVideoElement | null>(null);
  const remoteAudioRef = useRef<HTMLAudioElement | null>(null);

  useEffect(() => {
    if (status !== 'connected') return;
    const timer = setInterval(() => setElapsedSec((s) => s + 1), 1000);
    return () => clearInterval(timer);
  }, [status]);

  const createSession = () => {
    const session = new PsiRaWebRtcSession(myUid, call.targetUid, call.callType, {
      onRemoteStream: (stream) => {
        if (call.callType === 'video' && remoteVideoRef.current) {
          remoteVideoRef.current.srcObject = stream;
        }
        if (remoteAudioRef.current) {
          remoteAudioRef.current.srcObject = stream;
        }
      },
      onCallReady: () => setStatus('connected'),
      onCallEnded: () => onClose(),
      onError: (msg) => {
        setStatus('error');
        setErrorMsg(msg);
      },
    });
    sessionRef.current = session;
    return session;
  };

  useEffect(() => {
    if (call.direction !== 'outgoing') return;
    let cancelled = false;

    const start = async () => {
      try {
        const session = createSession();
        const localStream = await session.startLocalMedia();
        if (cancelled) {
          await session.close();
          return;
        }
        if (call.callType === 'video' && localVideoRef.current) {
          localVideoRef.current.srcObject = localStream;
        }
        await initiateCallSignal(myUid, myName, call.targetUid, call.callType);
        await session.startOutgoingCall();
      } catch (err) {
        if (!cancelled) {
          setStatus('error');
          setErrorMsg(err instanceof Error ? err.message : 'Failed to start call.');
        }
      }
    };

    void start();

    return () => {
      cancelled = true;
      void sessionRef.current?.close();
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const handleAccept = async () => {
    setStatus('connecting');
    try {
      const session = createSession();
      const localStream = await session.startLocalMedia();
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
    sessionRef.current?.toggleMute(next);
  };

  const toggleCamera = () => {
    const next = !cameraOff;
    setCameraOff(next);
    sessionRef.current?.toggleVideo(next);
  };

  const formatDuration = (sec: number) => {
    const m = String(Math.floor(sec / 60)).padStart(2, '0');
    const s = String(sec % 60).padStart(2, '0');
    return `${m}:${s}`;
  };

  return (
    <div className="modal-backdrop">
      <div className="modal-card" style={{ textAlign: 'center' }}>
        <div style={{ fontSize: 12, color: 'var(--accent)', fontWeight: 700, marginBottom: 4 }}>
          {call.callType === 'video' ? 'E2EE VIDEO CALL' : 'E2EE VOICE CALL'}
        </div>
        <h3 style={{ fontSize: 20, marginBottom: 4 }}>{call.targetName}</h3>
        <div style={{ fontSize: 13, color: 'var(--text-secondary)' }}>
          {status === 'ringing' && 'Incoming encrypted call...'}
          {status === 'connecting' && 'Establishing WebRTC P2P tunnel...'}
          {status === 'connected' && formatDuration(elapsedSec)}
          {status === 'error' && (errorMsg ?? 'Call failed')}
        </div>

        <audio ref={remoteAudioRef} autoPlay playsInline />

        {call.callType === 'video' ? (
          <div className="call-video-stage">
            <video ref={remoteVideoRef} className="call-remote-video" autoPlay playsInline />
            <video ref={localVideoRef} className="call-local-video" autoPlay playsInline muted />
          </div>
        ) : (
          <div style={{ margin: '26px auto' }}>
            <div
              className="avatar"
              style={{ width: 84, height: 84, fontSize: 28, margin: '0 auto' }}
            >
              {call.targetName.slice(0, 2).toUpperCase()}
            </div>
          </div>
        )}

        <div className="call-controls">
          {status === 'ringing' ? (
            <>
              <button
                type="button"
                className="call-fab accept"
                onClick={handleAccept}
                aria-label="Accept call"
              >
                <Phone size={20} />
              </button>
              <button
                type="button"
                className="call-fab end"
                onClick={handleReject}
                aria-label="Reject call"
              >
                <PhoneOff size={20} />
              </button>
            </>
          ) : (
            <>
              <button
                type="button"
                className="call-fab"
                onClick={toggleMute}
                aria-label={muted ? 'Unmute' : 'Mute'}
              >
                {muted ? <MicOff size={20} color="var(--danger)" /> : <Mic size={20} />}
              </button>
              {call.callType === 'video' && (
                <button
                  type="button"
                  className="call-fab"
                  onClick={toggleCamera}
                  aria-label={cameraOff ? 'Turn camera on' : 'Turn camera off'}
                >
                  {cameraOff ? <VideoOff size={20} color="var(--danger)" /> : <Video size={20} />}
                </button>
              )}
              <button
                type="button"
                className="call-fab end"
                onClick={handleEnd}
                aria-label="End call"
              >
                <PhoneOff size={20} />
              </button>
            </>
          )}
        </div>
      </div>
    </div>
  );
}
