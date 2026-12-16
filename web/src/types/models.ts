export type MessageType = 'text' | 'voice' | 'image' | 'doc' | 'steg';
export type MessageStatus = 'sent' | 'delivered' | 'read';

export interface Message {
  id?: string | null;
  sender?: string | null;
  content?: string | null;
  isBurnable: boolean;
  type: MessageType | string;
  timestamp: number;
  status: MessageStatus | string;
  replyToId?: string | null;
  replyToSender?: string | null;
  replyToText?: string | null;
}

export interface User {
  uid?: string | null;
  email?: string | null;
  name?: string | null;
  agentId?: string | null;
  banned: boolean;
  online: boolean;
  publicKey?: string | null;
  pqcPublicKey?: string | null;
}

export interface PqcSessionPayload {
  initiatorUid: string;
  responderUid: string;
  initiatorEcPubB64: string;
  responderEcPubB64: string;
  responderPqcPubB64: string;
  kemCiphertextB64: string;
  createdAt: number;
}

export interface GroupWrappedKeyPayload {
  wrappedKeyB64: string;
  kemCiphertextB64?: string | null;
  senderUid: string;
  senderEcPubB64: string;
  version: 'pqc-v1' | 'ecdh-v1';
}

export interface Group {
  id?: string | null;
  name?: string | null;
  createdBy?: string | null;
  adminUids: Record<string, boolean>;
  imageBase64?: string | null;
  memberCount: number;
}

export type NotePaperStyle = 'blank' | 'lined' | 'dotted' | 'grid';
export type NoteTheme = 'cream' | 'night' | 'sage' | 'rose' | 'sky' | 'lavender';
export type NoteFont = 'sans' | 'serif' | 'mono' | 'handwritten';

export interface Note {
  id?: string | null;
  title?: string | null;
  content?: string | null;
  paperStyle?: NotePaperStyle;
  theme?: NoteTheme;
  font?: NoteFont;
  pinned?: boolean;
  timestamp: number;
}

export interface PresenceState {
  online: boolean;
  typing: boolean;
}

export interface OverwatchStatus {
  banned: boolean;
  deleted: boolean;
  lockdown: boolean;
  reason?: string | null;
}

export type CallType = 'voice' | 'video';
export type CallDirection = 'outgoing' | 'incoming';
export type CallStatus = 'ringing' | 'accepted' | 'rejected' | 'ended';

export interface CallSignal {
  callerUid: string;
  callerName?: string;
  callType: CallType;
  status: CallStatus;
  offer?: string;
  answer?: string;
  timestamp?: number;
}

export interface IceCandidatePayload {
  sdpMid: string;
  sdpMLineIndex: number;
  sdp: string;
}

export interface QrPairingPayload {
  sessionId: string;
  publicKeyB64: string;
  privateKeyEncrypted?: string;
  pqcSeedB64?: string;
  createdAt: number;
}

export interface KeyBackupBundle {
  version: 1 | 2;
  saltB64: string;
  ivB64: string;
  ciphertextB64: string;
  publicKeyB64: string;
  pqcPublicKeyB64?: string;
  createdAt: number;
}
