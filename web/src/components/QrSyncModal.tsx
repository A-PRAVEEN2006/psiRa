import { useEffect, useMemo, useState, type ChangeEvent } from 'react';
import { QRCodeSVG } from 'qrcode.react';
import { Download, KeyRound, QrCode, RefreshCw, ShieldCheck, Upload, X } from 'lucide-react';
import {
  exportKeysWithPassphrase,
  generateEcKeyPair,
  importKeysWithPassphrase,
  listenForQrPairing,
} from '../crypto/ecdh';
import type { KeyBackupBundle } from '../types/models';

interface QrSyncModalProps {
  uid: string;
  onClose: () => void;
  onSynced?: () => void;
}

export function QrSyncModal({ uid, onClose, onSynced }: QrSyncModalProps) {
  const [tab, setTab] = useState<'qr' | 'backup'>('qr');
  const [sessionId, setSessionId] = useState(() => crypto.randomUUID());
  const [qrStatus, setQrStatus] = useState<'waiting' | 'synced' | 'error'>('waiting');
  const [qrMessage, setQrMessage] = useState<string | null>(null);

  const [passphrase, setPassphrase] = useState('');
  const [bundleJson, setBundleJson] = useState('');
  const [backupStatus, setBackupStatus] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [ephKeys, setEphKeys] = useState<{ publicKeyB64: string; privateKey: CryptoKey } | null>(
    null,
  );

  useEffect(() => {
    let cancelled = false;
    void generateEcKeyPair().then((kp) => {
      if (!cancelled) {
        setEphKeys({ publicKeyB64: kp.publicKeyB64, privateKey: kp.privateKey });
      }
    });
    return () => {
      cancelled = true;
    };
  }, [sessionId]);

  const qrPayload = useMemo(
    () =>
      JSON.stringify({
        sessionId,
        uid,
        ephPubKey: ephKeys?.publicKeyB64 ?? '',
        createdAt: Date.now(),
      }),
    [sessionId, uid, ephKeys],
  );

  useEffect(() => {
    if (tab !== 'qr' || !ephKeys) return;
    setQrStatus('waiting');
    setQrMessage(null);
    const unsub = listenForQrPairing(
      sessionId,
      () => {
        setQrStatus('synced');
        setQrMessage('Hybrid PQC keys (ECDH P-256 + ML-KEM-768) imported from Android device!');
        onSynced?.();
      },
      (err) => {
        setQrStatus('error');
        setQrMessage(err.message);
      },
      ephKeys.privateKey,
    );
    return unsub;
  }, [sessionId, tab, onSynced, ephKeys]);

  const handleExport = async () => {
    if (!passphrase.trim()) {
      setBackupStatus('Enter a passphrase to encrypt your key backup.');
      return;
    }
    setBusy(true);
    setBackupStatus(null);
    try {
      const bundle = await exportKeysWithPassphrase(passphrase);
      const serialized = JSON.stringify(bundle, null, 2);
      setBundleJson(serialized);
      const blob = new Blob([serialized], { type: 'application/json' });
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = `psira-key-backup-${uid.slice(0, 6)}.json`;
      a.click();
      URL.revokeObjectURL(url);
      setBackupStatus('Encrypted backup exported & downloaded.');
    } catch (err) {
      setBackupStatus(err instanceof Error ? err.message : 'Export failed.');
    } finally {
      setBusy(false);
    }
  };

  const handleImport = async () => {
    if (!passphrase.trim() || !bundleJson.trim()) {
      setBackupStatus('Provide both the JSON backup bundle and passphrase.');
      return;
    }
    setBusy(true);
    setBackupStatus(null);
    try {
      const parsed = JSON.parse(bundleJson) as KeyBackupBundle;
      await importKeysWithPassphrase(parsed, passphrase);
      setBackupStatus('Keys imported and active on this browser!');
      onSynced?.();
    } catch (err) {
      setBackupStatus(err instanceof Error ? err.message : 'Invalid passphrase or bundle.');
    } finally {
      setBusy(false);
    }
  };

  const handleFileUpload = (e: ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    const reader = new FileReader();
    reader.onload = () => setBundleJson(String(reader.result ?? ''));
    reader.readAsText(file);
  };

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div className="modal-card" onClick={(e) => e.stopPropagation()}>
        <div className="modal-header">
          <h3 style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
            <KeyRound size={18} color="var(--accent)" />
            Device Key Sync &amp; Backup
          </h3>
          <button type="button" className="icon-btn" onClick={onClose} aria-label="Close">
            <X size={18} />
          </button>
        </div>

        <div className="auth-tabs" style={{ marginBottom: 16 }}>
          <button
            type="button"
            className={`auth-tab ${tab === 'qr' ? 'active' : ''}`}
            onClick={() => setTab('qr')}
          >
            <QrCode size={14} style={{ marginRight: 6, verticalAlign: -2 }} />
            Android QR Link
          </button>
          <button
            type="button"
            className={`auth-tab ${tab === 'backup' ? 'active' : ''}`}
            onClick={() => setTab('backup')}
          >
            <KeyRound size={14} style={{ marginRight: 6, verticalAlign: -2 }} />
            Passphrase Backup
          </button>
        </div>

        {tab === 'qr' ? (
          <div style={{ textAlign: 'center' }}>
            <p style={{ fontSize: 13, color: 'var(--text-secondary)', marginBottom: 12 }}>
              Open PsiRa on Android &rarr; <strong>Settings &rarr; Link Web Device</strong> and scan
              this QR code to transfer your ECDH + ML-KEM-768 identity keys.
            </p>
            <div className="qr-box">
              <QRCodeSVG value={qrPayload} size={196} level="M" />
            </div>
            <div style={{ fontSize: 12, color: 'var(--text-secondary)', marginTop: 8 }}>
              Session: <code>{sessionId.slice(0, 8)}...</code>
            </div>
            {qrMessage && (
              <div
                style={{
                  marginTop: 10,
                  padding: '8px 12px',
                  borderRadius: 8,
                  fontSize: 12,
                  background: qrStatus === 'synced' ? 'var(--accent-soft)' : 'var(--danger-soft)',
                  color: qrStatus === 'synced' ? 'var(--accent)' : '#fecaca',
                }}
              >
                {qrMessage}
              </div>
            )}
            <div style={{ marginTop: 14, display: 'flex', justifyContent: 'center', gap: 8 }}>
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
          <div>
            <div className="form-field">
              <label htmlFor="backupPass">Backup Passphrase (PBKDF2 + AES-256-GCM)</label>
              <input
                id="backupPass"
                type="password"
                className="form-input"
                placeholder="Strong passphrase..."
                value={passphrase}
                onChange={(e) => setPassphrase(e.target.value)}
              />
            </div>

            <div style={{ display: 'flex', gap: 8, marginBottom: 14 }}>
              <button type="button" className="btn-secondary" onClick={handleExport} disabled={busy}>
                <Download size={14} />
                Export Key JSON
              </button>
              <label className="btn-secondary" style={{ cursor: 'pointer' }}>
                <Upload size={14} />
                Load File
                <input type="file" accept=".json,application/json" hidden onChange={handleFileUpload} />
              </label>
            </div>

            <div className="form-field">
              <label htmlFor="bundleJson">KeyBackupBundle JSON</label>
              <textarea
                id="bundleJson"
                className="form-input"
                rows={5}
                placeholder='{"version":1,"saltB64":...}'
                value={bundleJson}
                onChange={(e) => setBundleJson(e.target.value)}
                style={{ fontFamily: 'ui-monospace, monospace', fontSize: 11 }}
              />
            </div>

            <button type="button" className="btn-primary" onClick={handleImport} disabled={busy}>
              <ShieldCheck size={15} />
              Import &amp; Activate Keys
            </button>

            {backupStatus && (
              <p style={{ marginTop: 10, fontSize: 12, color: 'var(--accent)' }}>{backupStatus}</p>
            )}
          </div>
        )}
      </div>
    </div>
  );
}

interface KeySyncBannerProps {
  onOpenSync: () => void;
}

export function KeySyncBanner({ onOpenSync }: KeySyncBannerProps) {
  return (
    <div className="key-sync-banner">
      <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
        <QrCode size={16} color="var(--accent)" />
        <span>Sync keys with Android or backup passphrase</span>
      </div>
      <button
        type="button"
        onClick={onOpenSync}
        style={{
          color: 'var(--accent)',
          fontWeight: 700,
          fontSize: 12,
          whiteSpace: 'nowrap',
        }}
      >
        Sync Now
      </button>
    </div>
  );
}
