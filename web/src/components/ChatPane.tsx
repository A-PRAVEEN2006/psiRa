import { useEffect, useRef, useState, type ChangeEvent, type FormEvent } from 'react';
import {
  ArrowLeft,
  Check,
  CheckCheck,
  FileText,
  Flame,
  Lock,
  Mic,
  Paperclip,
  Phone,
  Reply,
  Send,
  ShieldAlert,
  Sparkles,
  Trash2,
  UserPlus,
  Video,
  X,
} from 'lucide-react';
import { getContactSafetyNumber } from '../crypto/ecdh';
import { PsiRaConverter } from '../crypto/psiraConverter';
import { PsiRaEmblem } from './PsiRaEmblem';
import {
  addMemberByAgentId,
  burnMessage,
  destroyGroup,
  getDirectChannelId,
  registerPresenceOnDisconnect,
  sendDirectMessage,
  sendGroupMessage,
  setPresence,
  subscribeDirectMessages,
  subscribeGroupMessages,
  subscribePresence,
  type DecryptedMessage,
} from '../services/chatService';
import {
  compressImageToDataUrl,
  readFileAsDataUrl,
  startVoiceRecording,
  type VoiceRecorderHandle,
} from '../services/mediaService';
import type { CallType, Message, PresenceState, User } from '../types/models';
import type { ActiveTarget } from './Sidebar';

interface ChatPaneProps {
  myProfile: User;
  target: ActiveTarget | null;
  onBackMobile?: () => void;
  onStartCall: (targetUid: string, targetName: string, callType: CallType) => void;
  onGroupDestroyed?: () => void;
}

export function ChatPane({
  myProfile,
  target,
  onBackMobile,
  onStartCall,
  onGroupDestroyed,
}: ChatPaneProps) {
  const [messages, setMessages] = useState<DecryptedMessage[]>([]);
  const [presence, setPresenceState] = useState<PresenceState>({ online: false, typing: false });
  const [draft, setDraft] = useState('');
  const [encodeCipher, setEncodeCipher] = useState(false);
  const [isBurnable, setIsBurnable] = useState(false);
  const [replyTo, setReplyTo] = useState<DecryptedMessage | null>(null);
  const [sending, setSending] = useState(false);
  const [mediaError, setMediaError] = useState<string | null>(null);

  const [recording, setRecording] = useState(false);
  const recorderRef = useRef<VoiceRecorderHandle | null>(null);

  const [showAddMember, setShowAddMember] = useState(false);
  const [memberAgentId, setMemberAgentId] = useState('');
  const [memberStatus, setMemberStatus] = useState<string | null>(null);
  const [showDestroyConfirm, setShowDestroyConfirm] = useState(false);
  const [destroyingGroup, setDestroyingGroup] = useState(false);
  const [safetyNumber, setSafetyNumber] = useState<string | null>(null);

  const scrollRef = useRef<HTMLDivElement | null>(null);
  const typingTimeoutRef = useRef<ReturnType<typeof setTimeout> | null>(null);

  const myUid = myProfile.uid ?? '';
  const myName = myProfile.name ?? 'Agent';
  const myNameRef = useRef(myName);
  myNameRef.current = myName;

  const channelPath =
    target?.kind === 'direct' && target.user.uid
      ? `direct_messages/${getDirectChannelId(myUid, target.user.uid)}`
      : target?.kind === 'group' && target.group.id
        ? `group_${target.group.id}`
        : null;

  const directChannelId =
    target?.kind === 'direct' && target.user.uid
      ? getDirectChannelId(myUid, target.user.uid)
      : null;

  useEffect(() => {
    setMessages([]);
    setPresenceState({ online: false, typing: false });
    setReplyTo(null);
    setMediaError(null);
    setShowDestroyConfirm(false);
    setShowAddMember(false);
    setSafetyNumber(null);
    if (!target || !myUid) return;

    if (target.kind === 'direct' && target.user.uid) {
      const targetUid = target.user.uid;
      const unsubMsgs = subscribeDirectMessages(
        myUid,
        targetUid,
        () => myNameRef.current,
        setMessages,
      );
      const chId = getDirectChannelId(myUid, targetUid);
      const unsubPres = subscribePresence(chId, targetUid, setPresenceState);
      void setPresence(chId, myUid, true, false).catch(() => undefined);
      void registerPresenceOnDisconnect(chId, myUid).catch(() => undefined);

      return () => {
        if (typingTimeoutRef.current) {
          clearTimeout(typingTimeoutRef.current);
          typingTimeoutRef.current = null;
        }
        unsubMsgs();
        unsubPres();
        void setPresence(chId, myUid, false, false).catch(() => undefined);
      };
    }

    if (target.kind === 'group' && target.group.id) {
      return subscribeGroupMessages(`group_${target.group.id}`, setMessages);
    }
  }, [target, myUid]);

  useEffect(() => {
    scrollRef.current?.scrollTo({ top: scrollRef.current.scrollHeight, behavior: 'smooth' });
  }, [messages.length]);

  const handleDraftChange = (value: string) => {
    setDraft(value);
    if (!directChannelId || !myUid) return;
    void setPresence(directChannelId, myUid, true, value.trim().length > 0).catch(() => undefined);
    if (typingTimeoutRef.current) clearTimeout(typingTimeoutRef.current);
    typingTimeoutRef.current = setTimeout(() => {
      void setPresence(directChannelId, myUid, true, false).catch(() => undefined);
    }, 1800);
  };

  const dispatchMessage = async (content: string, type: Message['type'] = 'text') => {
    if (!target || !myUid) return;
    setSending(true);
    setMediaError(null);
    try {
      const options = {
        type: type as 'text' | 'voice' | 'image' | 'doc' | 'steg',
        isBurnable,
        encodeCipher: type === 'text' ? encodeCipher : false,
        replyToId: replyTo?.id ?? null,
        replyToSender: replyTo?.sender ?? null,
        replyToText:
          replyTo?.type === 'text'
            ? PsiRaConverter.decodeAny(replyTo.content ?? '')
            : `[${replyTo?.type ?? 'media'}]`,
      };

      if (target.kind === 'direct' && target.user.uid) {
        await sendDirectMessage(myUid, target.user.uid, myName, content, options);
      } else if (target.kind === 'group' && target.group.id) {
        await sendGroupMessage(`group_${target.group.id}`, myName, content, options);
      }
      setReplyTo(null);
    } catch (err) {
      setMediaError(err instanceof Error ? err.message : 'Failed to send message.');
    } finally {
      setSending(false);
    }
  };

  const handleSendText = async (e: FormEvent) => {
    e.preventDefault();
    const trimmed = draft.trim();
    if (!trimmed) return;
    setDraft('');
    if (typingTimeoutRef.current) {
      clearTimeout(typingTimeoutRef.current);
      typingTimeoutRef.current = null;
    }
    if (directChannelId && myUid) {
      void setPresence(directChannelId, myUid, true, false).catch(() => undefined);
    }
    await dispatchMessage(trimmed, 'text');
  };

  const handleFilePick = async (e: ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;
    setMediaError(null);
    try {
      if (file.type.startsWith('image/')) {
        const dataUrl = await compressImageToDataUrl(file);
        await dispatchMessage(dataUrl, 'image');
      } else {
        const dataUrl = await readFileAsDataUrl(file);
        await dispatchMessage(dataUrl, 'doc');
      }
    } catch (err) {
      setMediaError(err instanceof Error ? err.message : 'Attachment failed.');
    }
  };

  const handleToggleVoice = async () => {
    if (recording && recorderRef.current) {
      setRecording(false);
      try {
        const audioDataUrl = await recorderRef.current.stop();
        recorderRef.current = null;
        await dispatchMessage(audioDataUrl, 'voice');
      } catch (err) {
        setMediaError(err instanceof Error ? err.message : 'Voice note failed.');
      }
      return;
    }

    try {
      setMediaError(null);
      const handle = await startVoiceRecording();
      recorderRef.current = handle;
      setRecording(true);
    } catch (err) {
      setMediaError(err instanceof Error ? err.message : 'Microphone unavailable.');
    }
  };

  const handleCancelVoice = () => {
    recorderRef.current?.cancel();
    recorderRef.current = null;
    setRecording(false);
  };

  const handleAddMember = async (e: FormEvent) => {
    e.preventDefault();
    if (target?.kind !== 'group') return;
    setMemberStatus(null);
    try {
      await addMemberByAgentId(target.group, memberAgentId);
      setMemberStatus(`Added agent #${memberAgentId} to enclave.`);
      setMemberAgentId('');
    } catch (err) {
      setMemberStatus(err instanceof Error ? err.message : 'Failed to add member.');
    }
  };

  const isGroupAdmin =
    target?.kind === 'group' &&
    Boolean(
      myUid && (target.group.createdBy === myUid || target.group.adminUids?.[myUid]),
    );

  const handleConfirmDestroyGroup = async () => {
    if (target?.kind !== 'group' || !target.group.id || !myUid || !isGroupAdmin) return;
    setDestroyingGroup(true);
    setMediaError(null);
    try {
      await destroyGroup(target.group.id, myUid);
      setShowDestroyConfirm(false);
      onGroupDestroyed?.();
    } catch (err) {
      setMediaError(err instanceof Error ? err.message : 'Failed to destroy group.');
      setShowDestroyConfirm(false);
    } finally {
      setDestroyingGroup(false);
    }
  };

  if (!target) {
    return (
      <div className="main-pane">
        <div className="chat-welcome">
          <div className="login-logo" style={{ width: 68, height: 68, borderRadius: 16 }}>
            <PsiRaEmblem size={38} />
          </div>
          <h2>PsiRa Encrypted Enclave</h2>
          <p style={{ maxWidth: 400, fontSize: 13, lineHeight: 1.55 }}>
            Select a conversation from the sidebar or start a new encrypted channel by 6-digit
            Agent ID. All messages are secured end-to-end with ECDH P-256 &amp; AES-256-GCM.
          </p>
        </div>
      </div>
    );
  }

  const headerTitle =
    target.kind === 'direct'
      ? target.user.name ?? 'Agent'
      : target.group.name ?? `Enclave #${target.group.id}`;

  return (
    <section className="main-pane">
      <header className="chat-header">
        <div className="chat-header-info">
          {onBackMobile && (
            <button type="button" className="icon-btn" onClick={onBackMobile} aria-label="Back">
              <ArrowLeft size={18} strokeWidth={1.9} />
            </button>
          )}
          <div className="avatar">
            {headerTitle.slice(0, 2).toUpperCase()}
            {target.kind === 'direct' && (presence.online || target.user.online) && (
              <span className="online-dot" />
            )}
          </div>
          <div>
            <div className="chat-header-title">
              <span>{headerTitle}</span>
              <button
                type="button"
                className="e2ee-badge"
                style={{ cursor: target.kind === 'direct' ? 'pointer' : 'default', border: 'none' }}
                title={
                  safetyNumber
                    ? `Safety Number: ${safetyNumber}`
                    : target.kind === 'direct'
                      ? 'Click to verify Hybrid PQC Safety Number'
                      : 'Hybrid PQC E2EE'
                }
                onClick={() => {
                  if (target.kind === 'direct' && target.user.uid) {
                    if (safetyNumber) {
                      setSafetyNumber(null);
                    } else {
                      void getContactSafetyNumber(target.user.uid).then(setSafetyNumber);
                    }
                  }
                }}
              >
                <Lock size={11} strokeWidth={2} />
                {safetyNumber ? `SN: ${safetyNumber.slice(0, 17)}…` : 'E2EE'}
              </button>
            </div>
            <div className="chat-header-sub">
              {target.kind === 'direct' ? (
                presence.typing ? (
                  <span className="typing-text">typing...</span>
                ) : presence.online || target.user.online ? (
                  'online'
                ) : (
                  `#${target.user.agentId ?? '------'}`
                )
              ) : (
                `${target.group.memberCount} members · Group #${target.group.id}`
              )}
            </div>
          </div>
        </div>

        <div className="icon-actions">
          {target.kind === 'direct' && target.user.uid ? (
            <>
              <button
                type="button"
                className="icon-btn"
                title="Voice Call"
                onClick={() => onStartCall(target.user.uid!, headerTitle, 'voice')}
              >
                <Phone size={18} strokeWidth={1.9} />
              </button>
              <button
                type="button"
                className="icon-btn"
                title="Video Call"
                onClick={() => onStartCall(target.user.uid!, headerTitle, 'video')}
              >
                <Video size={18} strokeWidth={1.9} />
              </button>
            </>
          ) : (
            <>
              <button
                type="button"
                className="icon-btn"
                title="Add Member by Agent ID"
                onClick={() => setShowAddMember(true)}
              >
                <UserPlus size={18} strokeWidth={1.9} />
              </button>
              {isGroupAdmin && (
                <button
                  type="button"
                  className="icon-btn"
                  title="Destroy Group"
                  onClick={() => setShowDestroyConfirm(true)}
                >
                  <Trash2 size={18} strokeWidth={1.9} color="var(--danger)" />
                </button>
              )}
            </>
          )}
        </div>
      </header>

      <div className="messages-scroll" ref={scrollRef}>
        {messages.map((msg) => {
          const isOut = Boolean(msg.sender && msg.sender === myName);
          const decodedText =
            msg.type === 'text' && msg.content && !msg.decryptionFailed
              ? PsiRaConverter.decodeAny(msg.content)
              : msg.content;

          return (
            <div key={msg.id ?? msg.timestamp} className={`msg-row ${isOut ? 'out' : 'in'}`}>
              <div className="msg-bubble">
                {target.kind === 'group' && !isOut && msg.sender && (
                  <div className="msg-sender">{msg.sender}</div>
                )}

                {msg.replyToText && (
                  <div className="msg-reply-quote">
                    <strong>{msg.replyToSender ?? 'Agent'}</strong>
                    <span>{msg.replyToText}</span>
                  </div>
                )}

                {msg.decryptionFailed ? (
                  <div
                    className="msg-e2ee-error"
                    style={{
                      display: 'flex',
                      alignItems: 'flex-start',
                      gap: 8,
                      padding: '6px 10px',
                      borderRadius: 8,
                      background: 'rgba(245, 158, 11, 0.14)',
                      border: '1px solid rgba(245, 158, 11, 0.4)',
                      color: '#fde68a',
                      fontSize: 12,
                      lineHeight: 1.4,
                    }}
                  >
                    <ShieldAlert size={16} strokeWidth={2} style={{ flexShrink: 0, marginTop: 1 }} />
                    <div>
                      <strong style={{ display: 'block', marginBottom: 2 }}>
                        E2EE Decryption Failed
                      </strong>
                      <span>
                        Keys may be out of sync. Run <strong>QR Key Sync</strong> in Settings or the
                        Sidebar to restore decryption.
                      </span>
                    </div>
                  </div>
                ) : msg.type === 'image' && msg.content ? (
                  <img className="msg-image" src={msg.content} alt="Encrypted attachment" />
                ) : msg.type === 'voice' && msg.content ? (
                  <audio className="msg-audio" controls src={msg.content} />
                ) : msg.type === 'doc' && msg.content ? (
                  <a
                    className="msg-doc"
                    href={msg.content}
                    download={`psira-file-${msg.timestamp}`}
                  >
                    <FileText size={18} strokeWidth={1.9} color="var(--accent)" />
                    <span>Encrypted Document (Download)</span>
                  </a>
                ) : (
                  <div className="msg-text">{decodedText}</div>
                )}

                <div className="msg-meta">
                  {msg.isBurnable && (
                    <span className="burn-pill" title="Burn on read">
                      <Flame size={12} strokeWidth={1.9} />
                    </span>
                  )}
                  <span>
                    {new Date(msg.timestamp).toLocaleTimeString([], {
                      hour: '2-digit',
                      minute: '2-digit',
                    })}
                  </span>
                  {isOut &&
                    (msg.status === 'read' ? (
                      <CheckCheck size={14} strokeWidth={2} color="#38bdf8" />
                    ) : (
                      <Check size={14} strokeWidth={2} />
                    ))}
                </div>
              </div>

              <div className="msg-actions">
                <button
                  type="button"
                  className="msg-action-chip"
                  onClick={() => setReplyTo(msg)}
                >
                  <Reply size={12} strokeWidth={1.9} />
                  Reply
                </button>
                {msg.id && channelPath && (
                  <button
                    type="button"
                    className="msg-action-chip"
                    onClick={() => void burnMessage(channelPath, msg.id!)}
                    title="Burn message now"
                  >
                    <Flame size={12} strokeWidth={1.9} color="#fb923c" />
                    Burn
                  </button>
                )}
              </div>
            </div>
          );
        })}
      </div>

      {mediaError && (
        <div
          style={{
            padding: '6px 16px',
            background: 'var(--danger-soft)',
            color: '#fecaca',
            fontSize: 12,
          }}
        >
          {mediaError}
        </div>
      )}

      {replyTo && (
        <div className="reply-bar">
          <div className="reply-bar-inner">
            <strong style={{ color: 'var(--accent)', display: 'block' }}>
              Replying to {replyTo.sender ?? 'Agent'}
            </strong>
            <span style={{ color: 'var(--text-secondary)' }}>
              {replyTo.type === 'text'
                ? PsiRaConverter.decodeAny(replyTo.content ?? '')
                : `[${replyTo.type}]`}
            </span>
          </div>
          <button type="button" className="icon-btn" onClick={() => setReplyTo(null)}>
            <X size={16} strokeWidth={1.9} />
          </button>
        </div>
      )}

      <form className="composer" onSubmit={handleSendText}>
        <button
          type="button"
          className={`icon-btn ${encodeCipher ? 'active' : ''}`}
          title="Toggle Tifinagh PsiRa Cipher Encoding"
          onClick={() => setEncodeCipher((v) => !v)}
        >
          <Sparkles size={18} strokeWidth={1.9} />
        </button>
        <button
          type="button"
          className={`icon-btn ${isBurnable ? 'active' : ''}`}
          title="Toggle Burn-on-Read (10s)"
          onClick={() => setIsBurnable((v) => !v)}
        >
          <Flame size={18} strokeWidth={1.9} color={isBurnable ? '#fb923c' : undefined} />
        </button>

        <label className="icon-btn" title="Attach Image or File" style={{ cursor: 'pointer' }}>
          <Paperclip size={18} strokeWidth={1.9} />
          <input type="file" hidden onChange={handleFilePick} />
        </label>

        {recording ? (
          <div className="recording-pill">
            <span>Recording encrypted voice note...</span>
            <div style={{ display: 'flex', gap: 8 }}>
              <button type="button" className="btn-secondary" onClick={handleCancelVoice}>
                Cancel
              </button>
              <button type="button" className="btn-primary" onClick={handleToggleVoice}>
                Send Voice
              </button>
            </div>
          </div>
        ) : (
          <>
            <input
              type="text"
              className="composer-input"
              placeholder={
                encodeCipher
                  ? 'Type message (PsiRa Tifinagh cipher active)...'
                  : 'Type an encrypted message...'
              }
              value={draft}
              onChange={(e) => handleDraftChange(e.target.value)}
            />
            {draft.trim() ? (
              <button type="submit" className="send-btn" disabled={sending} aria-label="Send">
                <Send size={18} strokeWidth={1.9} />
              </button>
            ) : (
              <button
                type="button"
                className="icon-btn"
                title="Record Voice Note"
                onClick={handleToggleVoice}
              >
                <Mic size={18} strokeWidth={1.9} />
              </button>
            )}
          </>
        )}
      </form>

      {showAddMember && (
        <div className="modal-backdrop" onClick={() => setShowAddMember(false)}>
          <div className="modal-card" onClick={(e) => e.stopPropagation()}>
            <div className="modal-header">
              <h3>Add Agent to Enclave</h3>
              <button type="button" className="icon-btn" onClick={() => setShowAddMember(false)}>
                <X size={18} strokeWidth={1.9} />
              </button>
            </div>
            <form onSubmit={handleAddMember}>
              <div className="form-field">
                <label htmlFor="memberIdInput">Agent ID</label>
                <input
                  id="memberIdInput"
                  className="form-input"
                  placeholder="6-digit Agent ID"
                  value={memberAgentId}
                  onChange={(e) => setMemberAgentId(e.target.value)}
                  required
                />
              </div>
              {memberStatus && (
                <p style={{ fontSize: 12, color: 'var(--accent)', marginBottom: 12 }}>
                  {memberStatus}
                </p>
              )}
              <button type="submit" className="btn-primary">
                Add to Group
              </button>
            </form>
          </div>
        </div>
      )}

      {showDestroyConfirm && target.kind === 'group' && (
        <div className="modal-backdrop" onClick={() => !destroyingGroup && setShowDestroyConfirm(false)}>
          <div className="modal-card" onClick={(e) => e.stopPropagation()}>
            <div className="modal-header">
              <h3>Destroy Enclave?</h3>
              <button
                type="button"
                className="icon-btn"
                disabled={destroyingGroup}
                onClick={() => setShowDestroyConfirm(false)}
              >
                <X size={18} strokeWidth={1.9} />
              </button>
            </div>
            <p style={{ fontSize: 13, color: 'var(--text-secondary)', lineHeight: 1.5, marginBottom: 16 }}>
              This will permanently delete <strong>{headerTitle}</strong> and all messages in this
              group. This action cannot be undone.
            </p>
            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 10 }}>
              <button
                type="button"
                className="btn-secondary"
                disabled={destroyingGroup}
                onClick={() => setShowDestroyConfirm(false)}
              >
                Cancel
              </button>
              <button
                type="button"
                className="btn-danger"
                disabled={destroyingGroup}
                onClick={() => void handleConfirmDestroyGroup()}
              >
                <Trash2 size={15} strokeWidth={1.9} />
                {destroyingGroup ? 'Destroying...' : 'Destroy Group'}
              </button>
            </div>
          </div>
        </div>
      )}
    </section>
  );
}
