import { useEffect, useState } from 'react';
import { EyeOff, KeyRound, LogOut, Palette, ShieldCheck, Trash2 } from 'lucide-react';
import { getOwnPublicKeyB64, wipeAllEcdhKeys } from '../crypto/ecdh';
import { signOut } from '../services/authService';
import type { User } from '../types/models';
import type { DisguiseMode } from './DisguiseOverlay';

export type AccentTheme = 'emerald' | 'cyan' | 'violet' | 'amber' | 'crimson';

const ACCENTS: { id: AccentTheme; label: string; color: string }[] = [
  { id: 'emerald', label: 'Stealth Emerald', color: '#00a884' },
  { id: 'cyan', label: 'Cyber Cyan', color: '#06b6d4' },
  { id: 'violet', label: 'Phantom Violet', color: '#8b5cf6' },
  { id: 'amber', label: 'Tactical Amber', color: '#f59e0b' },
  { id: 'crimson', label: 'Crimson Ops', color: '#ef4444' },
];

interface SettingsViewProps {
  profile: User | null;
  accent: AccentTheme;
  onChangeAccent: (accent: AccentTheme) => void;
  disguiseMode: DisguiseMode;
  onChangeDisguiseMode: (mode: DisguiseMode) => void;
  onActivateDisguise: () => void;
  onOpenQrSync: () => void;
}

export function SettingsView({
  profile,
  accent,
  onChangeAccent,
  disguiseMode,
  onChangeDisguiseMode,
  onActivateDisguise,
  onOpenQrSync,
}: SettingsViewProps) {
  const [pubKey, setPubKey] = useState<string | null>(null);
  const [wipedMsg, setWipedMsg] = useState<string | null>(null);

  useEffect(() => {
    getOwnPublicKeyB64().then(setPubKey).catch(() => setPubKey(null));
  }, []);

  const handleWipeKeys = async () => {
    await wipeAllEcdhKeys();
    setPubKey(null);
    setWipedMsg('Local ECDH private & public keys wiped from IndexedDB.');
  };

  return (
    <div className="pane-view">
      <div className="pane-header">
        <h2>Enclave Settings</h2>
      </div>

      <div className="settings-section">
        <h3>Agent Identity</h3>
        <div style={{ fontSize: 13, lineHeight: 1.7, color: 'var(--text-secondary)' }}>
          <div>
            Codename: <strong style={{ color: 'var(--text-primary)' }}>{profile?.name ?? 'Agent'}</strong>
          </div>
          <div>
            Agent ID:{' '}
            <code style={{ color: 'var(--accent)' }}>#{profile?.agentId ?? '------'}</code>
          </div>
          <div>Email: {profile?.email ?? '—'}</div>
        </div>
      </div>

      <div className="settings-section">
        <h3 style={{ display: 'flex', alignItems: 'center', gap: 7 }}>
          <Palette size={16} color="var(--accent)" />
          Theme Accent
        </h3>
        <div className="accent-swatches">
          {ACCENTS.map((item) => (
            <button
              key={item.id}
              type="button"
              className={`swatch-btn ${accent === item.id ? 'active' : ''}`}
              onClick={() => onChangeAccent(item.id)}
            >
              <span className="swatch-dot" style={{ background: item.color }} />
              {item.label}
            </button>
          ))}
        </div>
      </div>

      <div className="settings-section">
        <h3 style={{ display: 'flex', alignItems: 'center', gap: 7 }}>
          <ShieldCheck size={16} color="var(--accent)" />
          E2EE Key Status (ECDH P-256)
        </h3>
        <p style={{ fontSize: 12, color: 'var(--text-secondary)', marginBottom: 10 }}>
          {pubKey
            ? `Active Public Key (SPKI): ${pubKey.slice(0, 28)}...${pubKey.slice(-12)}`
            : 'No local ECDH key pair loaded in IndexedDB.'}
        </p>
        <div style={{ display: 'flex', flexWrap: 'wrap', gap: 10 }}>
          <button type="button" className="btn-secondary" onClick={onOpenQrSync}>
            <KeyRound size={15} />
            QR Sync &amp; Key Backup
          </button>
          <button type="button" className="btn-danger" onClick={handleWipeKeys}>
            <Trash2 size={15} />
            Wipe Local Keys
          </button>
        </div>
        {wipedMsg && (
          <p style={{ marginTop: 10, fontSize: 12, color: 'var(--danger)' }}>{wipedMsg}</p>
        )}
      </div>

      <div className="settings-section">
        <h3 style={{ display: 'flex', alignItems: 'center', gap: 7 }}>
          <EyeOff size={16} color="var(--accent)" />
          Stealth Disguise Cloak (Unlock PIN: 1337)
        </h3>
        <div style={{ display: 'flex', gap: 10, flexWrap: 'wrap', alignItems: 'center' }}>
          <button
            type="button"
            className={`swatch-btn ${disguiseMode === 'calculator' ? 'active' : ''}`}
            onClick={() => onChangeDisguiseMode('calculator')}
          >
            Calculator Cloak
          </button>
          <button
            type="button"
            className={`swatch-btn ${disguiseMode === 'clock' ? 'active' : ''}`}
            onClick={() => onChangeDisguiseMode('clock')}
          >
            Digital Clock Cloak
          </button>
          <button type="button" className="btn-secondary" onClick={onActivateDisguise}>
            <EyeOff size={14} />
            Engage Cloak Now
          </button>
        </div>
      </div>

      <div className="settings-section">
        <button type="button" className="btn-danger" onClick={() => void signOut()}>
          <LogOut size={15} />
          Sign Out of Enclave
        </button>
      </div>
    </div>
  );
}
