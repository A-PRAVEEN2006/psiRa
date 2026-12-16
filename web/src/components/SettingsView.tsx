import { useEffect, useState, type FormEvent } from 'react';
import {
  Bell,
  Check,
  KeyRound,
  LogOut,
  Palette,
  Pencil,
  PhoneCall,
  ShieldCheck,
  Trash2,
  UserCheck,
  Volume2,
  X,
} from 'lucide-react';
import { getOwnPqcPublicKeyB64, getOwnPublicKeyB64, wipeAllEcdhKeys } from '../crypto/ecdh';
import { signOut, updateAgentCodename } from '../services/authService';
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

const SOUND_CALLS_KEY = 'psira-sound-calls';
const SOUND_NOTIFS_KEY = 'psira-sound-notifications';

function readBoolPref(key: string, fallback = true): boolean {
  try {
    const val = localStorage.getItem(key);
    if (val === null) return fallback;
    return val === 'true';
  } catch {
    return fallback;
  }
}

interface SettingsViewProps {
  profile: User | null;
  accent: AccentTheme;
  onChangeAccent: (accent: AccentTheme) => void;
  disguiseMode: DisguiseMode;
  onChangeDisguiseMode: (mode: DisguiseMode) => void;
  onActivateDisguise: () => void;
  onOpenQrSync: () => void;
  onCodenameUpdated?: (name: string) => void;
}

export function SettingsView({
  profile,
  accent,
  onChangeAccent,
  disguiseMode: _disguiseMode,
  onChangeDisguiseMode: _onChangeDisguiseMode,
  onActivateDisguise: _onActivateDisguise,
  onOpenQrSync,
  onCodenameUpdated,
}: SettingsViewProps) {
  const [pubKey, setPubKey] = useState<string | null>(null);
  const [pqcPubKey, setPqcPubKey] = useState<string | null>(null);
  const [wipedMsg, setWipedMsg] = useState<string | null>(null);

  const [editingName, setEditingName] = useState(false);
  const [draftName, setDraftName] = useState(profile?.name ?? 'Agent');
  const [savingName, setSavingName] = useState(false);
  const [nameFeedback, setNameFeedback] = useState<{
    kind: 'success' | 'error';
    text: string;
  } | null>(null);

  const [callSoundEnabled, setCallSoundEnabled] = useState(() =>
    readBoolPref(SOUND_CALLS_KEY, true),
  );
  const [notifSoundEnabled, setNotifSoundEnabled] = useState(() =>
    readBoolPref(SOUND_NOTIFS_KEY, true),
  );
  const [soundFeedback, setSoundFeedback] = useState<string | null>(null);

  useEffect(() => {
    setDraftName(profile?.name ?? 'Agent');
  }, [profile?.name]);

  useEffect(() => {
    getOwnPublicKeyB64().then(setPubKey).catch(() => setPubKey(null));
    getOwnPqcPublicKeyB64().then(setPqcPubKey).catch(() => setPqcPubKey(null));
  }, []);

  useEffect(() => {
    if (!soundFeedback) return;
    const t = setTimeout(() => setSoundFeedback(null), 2200);
    return () => clearTimeout(t);
  }, [soundFeedback]);

  const handleSaveCodename = async (e: FormEvent) => {
    e.preventDefault();
    if (!profile?.uid) return;
    setNameFeedback(null);
    setSavingName(true);
    try {
      const updated = await updateAgentCodename(profile.uid, draftName);
      onCodenameUpdated?.(updated);
      setEditingName(false);
      setNameFeedback({
        kind: 'success',
        text: `Codename updated to "${updated}".`,
      });
    } catch (err) {
      setNameFeedback({
        kind: 'error',
        text: err instanceof Error ? err.message : 'Failed to update codename.',
      });
    } finally {
      setSavingName(false);
    }
  };

  const handleToggleCallSound = () => {
    const next = !callSoundEnabled;
    setCallSoundEnabled(next);
    try {
      localStorage.setItem(SOUND_CALLS_KEY, String(next));
    } catch {
      // Ignore storage quota errors
    }
    setSoundFeedback(`Call ringtone ${next ? 'enabled' : 'muted'}.`);
  };

  const handleToggleNotifSound = () => {
    const next = !notifSoundEnabled;
    setNotifSoundEnabled(next);
    try {
      localStorage.setItem(SOUND_NOTIFS_KEY, String(next));
    } catch {
      // Ignore storage quota errors
    }
    setSoundFeedback(`Message chimes ${next ? 'enabled' : 'muted'}.`);
  };

  const handleWipeKeys = async () => {
    await wipeAllEcdhKeys();
    setPubKey(null);
    setPqcPubKey(null);
    setWipedMsg('Local ECDH & ML-KEM-768 keys wiped from IndexedDB.');
  };

  return (
    <div className="pane-view">
      <div className="pane-header">
        <h2>Enclave Settings</h2>
      </div>

      <div className="settings-section">
        <h3 className="settings-heading">
          <UserCheck size={16} strokeWidth={1.9} color="var(--accent)" />
          Agent Identity
        </h3>

        <div className="settings-identity-grid">
          <div className="settings-identity-row">
            <span className="settings-label">Codename</span>
            {editingName ? (
              <form className="codename-edit-form" onSubmit={handleSaveCodename}>
                <input
                  type="text"
                  className="form-input codename-input"
                  value={draftName}
                  onChange={(e) => setDraftName(e.target.value)}
                  maxLength={32}
                  placeholder="Enter codename"
                  autoFocus
                  required
                />
                <button
                  type="submit"
                  className="icon-btn active"
                  disabled={savingName}
                  title="Save codename"
                  aria-label="Save codename"
                >
                  <Check size={16} strokeWidth={2} />
                </button>
                <button
                  type="button"
                  className="icon-btn"
                  disabled={savingName}
                  onClick={() => {
                    setEditingName(false);
                    setDraftName(profile?.name ?? 'Agent');
                    setNameFeedback(null);
                  }}
                  title="Cancel"
                  aria-label="Cancel editing codename"
                >
                  <X size={16} strokeWidth={2} />
                </button>
              </form>
            ) : (
              <div className="codename-display">
                <strong style={{ color: 'var(--text-primary)' }}>
                  {profile?.name ?? 'Agent'}
                </strong>
                <button
                  type="button"
                  className="btn-inline-edit"
                  onClick={() => {
                    setNameFeedback(null);
                    setEditingName(true);
                  }}
                >
                  <Pencil size={13} strokeWidth={1.9} />
                  Edit
                </button>
              </div>
            )}
          </div>

          <div className="settings-identity-row">
            <span className="settings-label">Agent ID</span>
            <code className="settings-agent-id">#{profile?.agentId ?? '------'}</code>
          </div>

          <div className="settings-identity-row">
            <span className="settings-label">Email</span>
            <span style={{ color: 'var(--text-primary)', fontSize: 13 }}>
              {profile?.email ?? '—'}
            </span>
          </div>
        </div>

        {nameFeedback && (
          <div className={`settings-feedback ${nameFeedback.kind}`}>
            {nameFeedback.text}
          </div>
        )}
      </div>

      <div className="settings-section">
        <h3 className="settings-heading">
          <Volume2 size={16} strokeWidth={1.9} color="var(--accent)" />
          Audio &amp; Notification Alerts
        </h3>

        <div className="settings-toggle-list">
          <div className="settings-toggle-row">
            <div className="settings-toggle-info">
              <PhoneCall size={16} strokeWidth={1.9} color="var(--text-secondary)" />
              <div>
                <div className="settings-toggle-title">Incoming Call Ringtone</div>
                <div className="settings-toggle-sub">
                  Play alert tone when an encrypted voice or video call arrives
                </div>
              </div>
            </div>
            <button
              type="button"
              role="switch"
              aria-checked={callSoundEnabled}
              className={`toggle-switch ${callSoundEnabled ? 'on' : ''}`}
              onClick={handleToggleCallSound}
            >
              <span className="toggle-knob" />
            </button>
          </div>

          <div className="settings-toggle-row">
            <div className="settings-toggle-info">
              <Bell size={16} strokeWidth={1.9} color="var(--text-secondary)" />
              <div>
                <div className="settings-toggle-title">Message Notification Chime</div>
                <div className="settings-toggle-sub">
                  Play subtle chime for incoming encrypted messages
                </div>
              </div>
            </div>
            <button
              type="button"
              role="switch"
              aria-checked={notifSoundEnabled}
              className={`toggle-switch ${notifSoundEnabled ? 'on' : ''}`}
              onClick={handleToggleNotifSound}
            >
              <span className="toggle-knob" />
            </button>
          </div>
        </div>

        {soundFeedback && <div className="settings-feedback success">{soundFeedback}</div>}
      </div>

      <div className="settings-section">
        <h3 className="settings-heading">
          <Palette size={16} strokeWidth={1.9} color="var(--accent)" />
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
        <h3 className="settings-heading">
          <ShieldCheck size={16} strokeWidth={1.9} color="var(--accent)" />
          E2EE Key Status (Hybrid PQC: ECDH P-256 + ML-KEM-768)
        </h3>
        <p style={{ fontSize: 12, color: 'var(--text-secondary)', marginBottom: 6 }}>
          {pubKey
            ? `ECDH Public Key (SPKI): ${pubKey.slice(0, 28)}...${pubKey.slice(-12)}`
            : 'No local ECDH key pair loaded in IndexedDB.'}
        </p>
        <p style={{ fontSize: 12, color: 'var(--text-secondary)', marginBottom: 10 }}>
          {pqcPubKey
            ? `ML-KEM-768 Public Key: ${pqcPubKey.slice(0, 28)}...${pqcPubKey.slice(-12)}`
            : 'No local ML-KEM-768 key loaded in IndexedDB.'}
        </p>
        <div style={{ display: 'flex', flexWrap: 'wrap', gap: 10 }}>
          <button type="button" className="btn-secondary" onClick={onOpenQrSync}>
            <KeyRound size={16} strokeWidth={1.9} />
            QR Sync &amp; Key Backup
          </button>
          <button type="button" className="btn-danger" onClick={handleWipeKeys}>
            <Trash2 size={16} strokeWidth={1.9} />
            Wipe Local Keys
          </button>
        </div>
        {wipedMsg && <div className="settings-feedback error">{wipedMsg}</div>}
      </div>

      <div className="settings-section">
        <button type="button" className="btn-danger" onClick={() => void signOut()}>
          <LogOut size={16} strokeWidth={1.9} />
          Sign Out of Enclave
        </button>
      </div>
    </div>
  );
}
