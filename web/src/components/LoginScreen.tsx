import { useEffect, useMemo, useState, type FormEvent } from 'react';
import { QRCodeSVG } from 'qrcode.react';
import { AlertTriangle, Lock, LogIn, QrCode, RefreshCw, UserPlus } from 'lucide-react';
import { generateEcKeyPair } from '../crypto/ecdh';
import { listenForQrLogin, register, signIn } from '../services/authService';
import { PsiRaEmblem } from './PsiRaEmblem';

interface LoginScreenProps {
  overwatchBanner?: string | null;
  lockdownBanner?: boolean;
}

export function LoginScreen({ overwatchBanner, lockdownBanner }: LoginScreenProps) {
  const [mode, setMode] = useState<'qr' | 'signin' | 'register'>('qr');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [displayName, setDisplayName] = useState('');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const [sessionId, setSessionId] = useState(() => crypto.randomUUID());
  const [ephKeys, setEphKeys] = useState<{ publicKeyB64: string; privateKey: CryptoKey } | null>(
    null,
  );
  const [qrStatus, setQrStatus] = useState<'waiting' | 'authenticating' | 'error'>('waiting');

  useEffect(() => {
    if (mode !== 'qr') return;
    let cancelled = false;
    setEphKeys(null);
    void generateEcKeyPair().then((kp) => {
      if (!cancelled) {
        setEphKeys({ publicKeyB64: kp.publicKeyB64, privateKey: kp.privateKey });
      }
    });
    return () => {
      cancelled = true;
    };
  }, [mode, sessionId]);

  const qrPayload = useMemo(() => {
    if (!ephKeys) return '';
    return JSON.stringify({
      type: 'psira_web_login',
      sessionId,
      ephPubKey: ephKeys.publicKeyB64,
      createdAt: Date.now(),
    });
  }, [sessionId, ephKeys]);

  useEffect(() => {
    if (mode !== 'qr' || !ephKeys) return;
    setQrStatus('waiting');
    setError(null);
    const unsub = listenForQrLogin(
      sessionId,
      ephKeys.privateKey,
      () => {
        setQrStatus('authenticating');
      },
      (err) => {
        setQrStatus('error');
        setError(err.message);
      },
    );
    return unsub;
  }, [mode, sessionId, ephKeys]);

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    setError(null);
    setLoading(true);
    try {
      if (mode === 'signin') {
        await signIn(email, password);
      } else {
        await register(email, password, displayName);
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Authentication failed.');
    } finally {
      setLoading(false);
    }
  };

  const activeBanner = overwatchBanner ?? error;

  return (
    <div className="login-shell">
      <div className="login-card">
        <div className="login-brand">
          <div className="login-logo">
            <PsiRaEmblem size={28} />
          </div>
          <div>
            <h1>PsiRa Enclave</h1>
            <p>End-to-End Encrypted Web Relay</p>
          </div>
        </div>

        {(activeBanner || lockdownBanner) && (
          <div className={`overwatch-banner ${lockdownBanner && !activeBanner ? 'lockdown' : ''}`}>
            <AlertTriangle size={18} strokeWidth={1.9} style={{ flexShrink: 0, marginTop: 2 }} />
            <div>
              {activeBanner ??
                'OVERWATCH LOCKDOWN ACTIVE: Non-commander access is currently restricted.'}
            </div>
          </div>
        )}

        <div className="auth-tabs">
          <button
            type="button"
            className={`auth-tab ${mode === 'qr' ? 'active' : ''}`}
            onClick={() => {
              setMode('qr');
              setError(null);
            }}
          >
            <QrCode size={14} style={{ marginRight: 5, verticalAlign: -2 }} />
            QR Login
          </button>
          <button
            type="button"
            className={`auth-tab ${mode === 'signin' ? 'active' : ''}`}
            onClick={() => {
              setMode('signin');
              setError(null);
            }}
          >
            Email &amp; Pass
          </button>
          <button
            type="button"
            className={`auth-tab ${mode === 'register' ? 'active' : ''}`}
            onClick={() => {
              setMode('register');
              setError(null);
            }}
          >
            Register
          </button>
        </div>

        {mode === 'qr' ? (
          <div style={{ textAlign: 'center' }}>
            <p style={{ fontSize: 13, color: 'var(--text-secondary)', marginBottom: 14, lineHeight: 1.5 }}>
              Open PsiRa on Android &rarr; <strong>Settings &rarr; Link Web Device</strong> and scan
              this QR code to sign in &amp; sync your E2EE keys automatically.
            </p>
            <div className="qr-box">
              {qrPayload ? (
                <QRCodeSVG value={qrPayload} size={196} level="M" />
              ) : (
                <div
                  style={{
                    width: 196,
                    height: 196,
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: 'center',
                    color: '#475569',
                    fontSize: 12,
                  }}
                >
                  Generating session key...
                </div>
              )}
            </div>
            <div style={{ fontSize: 12, color: 'var(--text-secondary)', marginTop: 10 }}>
              {qrStatus === 'authenticating'
                ? 'Approved! Signing into Enclave...'
                : `Waiting for Android scan · ${sessionId.slice(0, 8)}`}
            </div>
            <div style={{ marginTop: 14, display: 'flex', justifyContent: 'center' }}>
              <button
                type="button"
                className="btn-secondary"
                onClick={() => setSessionId(crypto.randomUUID())}
              >
                <RefreshCw size={14} />
                Refresh QR
              </button>
            </div>
          </div>
        ) : (
          <form onSubmit={handleSubmit}>
            {mode === 'register' && (
              <div className="form-field">
                <label htmlFor="displayName">Agent Codename</label>
                <input
                  id="displayName"
                  className="form-input"
                  type="text"
                  placeholder="e.g. Ghost-07"
                  value={displayName}
                  onChange={(e) => setDisplayName(e.target.value)}
                  required
                />
              </div>
            )}

            <div className="form-field">
              <label htmlFor="email">Email Address</label>
              <input
                id="email"
                className="form-input"
                type="email"
                placeholder="agent@psira.net"
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                required
              />
            </div>

            <div className="form-field">
              <label htmlFor="password">Passphrase / Password</label>
              <input
                id="password"
                className="form-input"
                type="password"
                placeholder="••••••••"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                minLength={6}
                required
              />
            </div>

            <button type="submit" className="btn-primary" disabled={loading}>
              {mode === 'signin' ? (
                <LogIn size={16} strokeWidth={1.9} />
              ) : (
                <UserPlus size={16} strokeWidth={1.9} />
              )}
              {loading
                ? 'Authenticating...'
                : mode === 'signin'
                  ? 'Unlock Enclave'
                  : 'Initialize Agent'}
            </button>
          </form>
        )}

        <div
          style={{
            marginTop: 18,
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            gap: 6,
            fontSize: 11,
            color: 'var(--text-secondary)',
          }}
        >
          <Lock size={12} strokeWidth={1.9} />
          <span>ECDH P-256 + AES-256-GCM Zero-Knowledge Transport</span>
        </div>
      </div>
    </div>
  );
}
