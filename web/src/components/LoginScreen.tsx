import { useState, type FormEvent } from 'react';
import { AlertTriangle, Lock, Shield, UserPlus, LogIn } from 'lucide-react';
import { register, signIn } from '../services/authService';

interface LoginScreenProps {
  overwatchBanner?: string | null;
  lockdownBanner?: boolean;
}

export function LoginScreen({ overwatchBanner, lockdownBanner }: LoginScreenProps) {
  const [mode, setMode] = useState<'signin' | 'register'>('signin');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [displayName, setDisplayName] = useState('');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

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
            <Shield size={24} />
          </div>
          <div>
            <h1>PsiRa Enclave</h1>
            <p>End-to-End Encrypted Web Relay</p>
          </div>
        </div>

        {(activeBanner || lockdownBanner) && (
          <div className={`overwatch-banner ${lockdownBanner && !activeBanner ? 'lockdown' : ''}`}>
            <AlertTriangle size={18} style={{ flexShrink: 0, marginTop: 2 }} />
            <div>
              {activeBanner ??
                'OVERWATCH LOCKDOWN ACTIVE: Non-commander access is currently restricted.'}
            </div>
          </div>
        )}

        <div className="auth-tabs">
          <button
            type="button"
            className={`auth-tab ${mode === 'signin' ? 'active' : ''}`}
            onClick={() => {
              setMode('signin');
              setError(null);
            }}
          >
            Sign In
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
            {mode === 'signin' ? <LogIn size={16} /> : <UserPlus size={16} />}
            {loading
              ? 'Authenticating...'
              : mode === 'signin'
                ? 'Unlock Enclave'
                : 'Initialize Agent'}
          </button>
        </form>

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
          <Lock size={12} />
          <span>ECDH P-256 + AES-256-GCM Zero-Knowledge Transport</span>
        </div>
      </div>
    </div>
  );
}
