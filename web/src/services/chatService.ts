import {
  get,
  onDisconnect,
  onValue,
  push,
  ref,
  remove,
  set,
} from 'firebase/database';
import { auth, db } from '../config/firebase';
import {
  decryptGroupMessage,
  decryptWithKey,
  encryptGroupMessage,
  encryptWithKey,
  importAesGcmKey,
} from '../crypto/aesGcm';
import {
  decryptFromContact,
  encryptForContact,
  unwrapGroupKey,
  wrapGroupKeyForMember,
} from '../crypto/ecdh';
import { PsiRaConverter } from '../crypto/psiraConverter';
import type {
  Group,
  GroupWrappedKeyPayload,
  Message,
  MessageType,
  PresenceState,
} from '../types/models';
import { searchAgentById } from './authService';

const groupKeyCache = new Map<string, CryptoKey>();
const groupKeyRawCache = new Map<string, Uint8Array>();

function extractGroupId(channelPath: string): string | null {
  return channelPath.startsWith('group_') ? channelPath.slice('group_'.length) : null;
}

export async function getOrLoadGroupKey(groupId: string): Promise<CryptoKey | null> {
  const cached = groupKeyCache.get(groupId);
  if (cached) return cached;

  const myUid = auth.currentUser?.uid;
  if (!myUid) return null;

  try {
    const snap = await get(ref(db, `groups/${groupId}/keys/${myUid}`));
    const val = snap.val() as Partial<GroupWrappedKeyPayload> | null;
    if (!val?.wrappedKeyB64 || !val.senderEcPubB64) return null;

    const rawBytes = await unwrapGroupKey(val as GroupWrappedKeyPayload);
    const key = await importAesGcmKey(rawBytes, true);
    groupKeyCache.set(groupId, key);
    groupKeyRawCache.set(groupId, rawBytes);
    return key;
  } catch {
    return null;
  }
}

const BURN_PURGE_DELAY_MS = 10_000;

export interface DecryptedMessage extends Message {
  decryptionFailed?: boolean;
}

function looksLikeCiphertext(value: string): boolean {
  const trimmed = value.trim();
  return (
    trimmed.length >= 40 &&
    trimmed.length % 4 === 0 &&
    /^[A-Za-z0-9+/]+={0,2}$/.test(trimmed)
  );
}

async function decryptPayloadSafely(
  rawContent: string | null | undefined,
  type: string,
  decryptFn: (cipher: string) => Promise<string>,
): Promise<{ content: string; decryptionFailed: boolean }> {
  if (!rawContent) {
    return { content: '', decryptionFailed: false };
  }
  try {
    const decrypted = await decryptFn(rawContent);
    const isMedia = type === 'image' || type === 'voice' || type === 'doc' || type === 'steg';
    if (isMedia && !decrypted.startsWith('data:')) {
      return { content: '', decryptionFailed: true };
    }
    if (!isMedia && decrypted === rawContent && looksLikeCiphertext(rawContent)) {
      return { content: '', decryptionFailed: true };
    }
    return { content: decrypted, decryptionFailed: false };
  } catch {
    return { content: '', decryptionFailed: true };
  }
}

export interface SendMessageOptions {
  type?: MessageType;
  isBurnable?: boolean;
  encodeCipher?: boolean;
  replyToId?: string | null;
  replyToSender?: string | null;
  replyToText?: string | null;
}

export function getDirectChannelId(uidA: string, uidB: string): string {
  return uidA < uidB ? `${uidA}_${uidB}` : `${uidB}_${uidA}`;
}

export function subscribeDirectMessages(
  myUid: string,
  targetUid: string,
  myDisplayName: string | (() => string),
  onMessages: (messages: DecryptedMessage[]) => void,
): () => void {
  const channelId = getDirectChannelId(myUid, targetUid);
  const messagesRef = ref(db, `direct_messages/${channelId}`);
  let generation = 0;
  const burnTimers = new Map<string, ReturnType<typeof setTimeout>>();

  const scheduleBurnPurge = (key: string, delayMs: number) => {
    if (burnTimers.has(key)) return;
    const timer = setTimeout(() => {
      burnTimers.delete(key);
      remove(ref(db, `direct_messages/${channelId}/${key}`)).catch(() => undefined);
    }, Math.max(0, delayMs));
    burnTimers.set(key, timer);
  };

  const unsubscribe = onValue(messagesRef, async (snap) => {
    const currentGen = ++generation;
    const rawItems: { key: string; raw: Partial<Message> }[] = [];
    snap.forEach((child) => {
      if (child.key) {
        rawItems.push({ key: child.key, raw: child.val() as Partial<Message> });
      }
    });

    const now = Date.now();
    const resolved: DecryptedMessage[] = [];
    const currentDisplayName =
      typeof myDisplayName === 'function' ? myDisplayName() : myDisplayName;

    for (const { key, raw } of rawItems) {
      const ts = raw.timestamp && raw.timestamp > 0 ? raw.timestamp : now;
      const status = raw.status ?? 'sent';
      const isBurnable = Boolean(raw.isBurnable);

      const shouldMarkRead = Boolean(
        raw.sender && raw.sender !== currentDisplayName && status !== 'read',
      );
      if (shouldMarkRead) {
        set(ref(db, `direct_messages/${channelId}/${key}/status`), 'read').catch(() => undefined);
        if (isBurnable) {
          scheduleBurnPurge(key, BURN_PURGE_DELAY_MS);
        }
      } else if (isBurnable && status === 'read') {
        if (!burnTimers.has(key)) {
          if (now - ts > BURN_PURGE_DELAY_MS) {
            remove(ref(db, `direct_messages/${channelId}/${key}`)).catch(() => undefined);
            continue;
          }
          scheduleBurnPurge(key, BURN_PURGE_DELAY_MS - (now - ts));
        }
      }

      const msgType = raw.type ?? 'text';
      const { content, decryptionFailed } = await decryptPayloadSafely(
        raw.content,
        msgType,
        (cipher) => decryptFromContact(targetUid, cipher),
      );

      if (currentGen !== generation) return;

      resolved.push({
        id: key,
        sender: raw.sender ?? null,
        content,
        isBurnable,
        type: msgType,
        timestamp: ts,
        status: shouldMarkRead ? 'read' : status,
        replyToId: raw.replyToId ?? null,
        replyToSender: raw.replyToSender ?? null,
        replyToText: raw.replyToText ?? null,
        decryptionFailed,
      });
    }

    if (currentGen !== generation) return;
    onMessages(resolved);
  });

  return () => {
    generation++;
    for (const timer of burnTimers.values()) {
      clearTimeout(timer);
    }
    burnTimers.clear();
    unsubscribe();
  };
}

export async function sendDirectMessage(
  myUid: string,
  targetUid: string,
  senderName: string,
  content: string,
  options: SendMessageOptions = {},
): Promise<void> {
  const type = options.type ?? 'text';
  const payloadToSend =
    type === 'text' && options.encodeCipher ? PsiRaConverter.encode(content) : content;
  const encrypted = await encryptForContact(targetUid, payloadToSend);

  const channelId = getDirectChannelId(myUid, targetUid);
  const newMsg: Message = {
    id: null,
    sender: senderName,
    content: encrypted,
    isBurnable: Boolean(options.isBurnable),
    type,
    timestamp: Date.now(),
    status: 'sent',
    replyToId: options.replyToId ?? null,
    replyToSender: options.replyToSender ?? null,
    replyToText: options.replyToText ?? null,
  };

  await push(ref(db, `direct_messages/${channelId}`), newMsg);
  await Promise.all([
    set(ref(db, `user_direct_chats/${myUid}/${targetUid}`), true),
    set(ref(db, `user_direct_chats/${targetUid}/${myUid}`), true),
  ]);
}

export async function burnMessage(channelPath: string, messageId: string): Promise<void> {
  await remove(ref(db, `${channelPath}/${messageId}`));
}

export function subscribeGroupMessages(
  channelPath: string,
  onMessages: (messages: DecryptedMessage[]) => void,
): () => void {
  const messagesRef = ref(db, channelPath);
  let generation = 0;

  const unsubscribe = onValue(messagesRef, async (snap) => {
    const currentGen = ++generation;
    const rawItems: { key: string; raw: Partial<Message> }[] = [];
    snap.forEach((child) => {
      if (child.key) {
        rawItems.push({ key: child.key, raw: child.val() as Partial<Message> });
      }
    });

    const groupId = extractGroupId(channelPath);
    const groupKey = groupId ? await getOrLoadGroupKey(groupId) : null;

    const resolved: DecryptedMessage[] = await Promise.all(
      rawItems.map(async ({ key, raw }) => {
        const msgType = raw.type ?? 'text';
        const { content, decryptionFailed } = await decryptPayloadSafely(
          raw.content,
          msgType,
          async (cipher) => {
            if (groupKey) {
              try {
                const res = await decryptWithKey(cipher, groupKey);
                return PsiRaConverter.decodeAny(res);
              } catch {
                // Fall back to legacy GLOBAL_GROUP_KEY
              }
            }
            return decryptGroupMessage(cipher);
          },
        );
        return {
          id: key,
          sender: raw.sender ?? null,
          content,
          isBurnable: Boolean(raw.isBurnable),
          type: msgType,
          timestamp: raw.timestamp && raw.timestamp > 0 ? raw.timestamp : Date.now(),
          status: raw.status ?? 'sent',
          replyToId: raw.replyToId ?? null,
          replyToSender: raw.replyToSender ?? null,
          replyToText: raw.replyToText ?? null,
          decryptionFailed,
        };
      }),
    );

    if (currentGen !== generation) return;
    onMessages(resolved);
  });

  return () => {
    generation++;
    unsubscribe();
  };
}

export async function sendGroupMessage(
  channelPath: string,
  senderName: string,
  content: string,
  options: SendMessageOptions = {},
): Promise<void> {
  const type = options.type ?? 'text';
  const payloadToSend =
    type === 'text' && options.encodeCipher ? PsiRaConverter.encode(content) : content;

  const groupId = extractGroupId(channelPath);
  const groupKey = groupId ? await getOrLoadGroupKey(groupId) : null;
  const encrypted = groupKey
    ? await encryptWithKey(payloadToSend, groupKey)
    : await encryptGroupMessage(payloadToSend);

  const newMsg: Message = {
    id: null,
    sender: senderName,
    content: encrypted,
    isBurnable: Boolean(options.isBurnable),
    type,
    timestamp: Date.now(),
    status: 'sent',
    replyToId: options.replyToId ?? null,
    replyToSender: options.replyToSender ?? null,
    replyToText: options.replyToText ?? null,
  };

  await push(ref(db, channelPath), newMsg);
}

export function subscribeUserGroups(
  uid: string,
  onGroups: (groups: Group[]) => void,
): () => void {
  const userGroupsRef = ref(db, `user_groups/${uid}`);
  return onValue(userGroupsRef, async (snap) => {
    if (!snap.exists()) {
      onGroups([]);
      return;
    }
    const groupIds: string[] = [];
    snap.forEach((child) => {
      if (child.key && child.val() === true) {
        groupIds.push(child.key);
      }
    });

    const groups = await Promise.all(
      groupIds.map(async (gid): Promise<Group | null> => {
        const gSnap = await get(ref(db, `groups/${gid}`));
        if (!gSnap.exists()) return null;
        const val = gSnap.val() as Partial<Group>;
        return {
          id: gid,
          name: val.name ?? `Enclave #${gid}`,
          createdBy: val.createdBy ?? null,
          adminUids: val.adminUids ?? {},
          imageBase64: val.imageBase64 ?? null,
          memberCount: val.memberCount ?? 1,
        };
      }),
    );

    onGroups(groups.filter((g): g is Group => g !== null));
  });
}

export async function createGroup(uid: string, name: string): Promise<Group> {
  const groupId = String(Math.floor(10000 + Math.random() * 90000));
  const group: Group = {
    id: groupId,
    name: name.trim(),
    createdBy: uid,
    adminUids: { [uid]: true },
    imageBase64: null,
    memberCount: 1,
  };
  await set(ref(db, `groups/${groupId}`), group);
  await set(ref(db, `user_groups/${uid}/${groupId}`), true);

  try {
    const rawGroupKey = crypto.getRandomValues(new Uint8Array(32));
    const wrapped = await wrapGroupKeyForMember(uid, rawGroupKey, uid);
    await set(ref(db, `groups/${groupId}/keys/${uid}`), wrapped);
    groupKeyRawCache.set(groupId, rawGroupKey);
    groupKeyCache.set(groupId, await importAesGcmKey(rawGroupKey, true));
  } catch {
    // Legacy fallback if local keys are not yet initialized
  }
  return group;
}

export async function addMemberByAgentId(group: Group, agentId: string): Promise<void> {
  if (!group.id) throw new Error('Group ID is required');
  const trimmedId = agentId.trim();
  if (!trimmedId) throw new Error('Agent ID is required');
  if (group.memberCount >= 50) {
    throw new Error('Group is full (50/50)');
  }
  const user = await searchAgentById(trimmedId);
  if (!user?.uid) {
    throw new Error(`No agent found with ID #${trimmedId}`);
  }
  const membershipSnap = await get(ref(db, `user_groups/${user.uid}/${group.id}`));
  if (membershipSnap.exists() && membershipSnap.val() === true) {
    throw new Error(`Agent #${trimmedId} is already a member of this group.`);
  }
  await set(ref(db, `user_groups/${user.uid}/${group.id}`), true);
  await set(ref(db, `groups/${group.id}/memberCount`), group.memberCount + 1);

  try {
    await getOrLoadGroupKey(group.id);
    const rawGroupKey = groupKeyRawCache.get(group.id);
    const senderUid = auth.currentUser?.uid;
    if (rawGroupKey && senderUid) {
      const wrapped = await wrapGroupKeyForMember(user.uid, rawGroupKey, senderUid);
      await set(ref(db, `groups/${group.id}/keys/${user.uid}`), wrapped);
    }
  } catch {
    // Member may not have published keys yet; legacy fallback still works
  }
}

export async function destroyGroup(groupId: string, myUid: string): Promise<void> {
  if (!groupId || !myUid) {
    throw new Error('Group ID and user ID are required.');
  }
  const groupSnap = await get(ref(db, `groups/${groupId}`));
  if (groupSnap.exists()) {
    const groupData = groupSnap.val() as Partial<Group>;
    const isCreator = groupData.createdBy === myUid;
    const isAdmin = Boolean(groupData.adminUids?.[myUid]);
    if (!isCreator && !isAdmin) {
      throw new Error('Only the group creator or an admin can destroy this group.');
    }
  }
  await remove(ref(db, `user_groups/${myUid}/${groupId}`));
  await remove(ref(db, `groups/${groupId}`));
  await remove(ref(db, `group_${groupId}`));
}

export function subscribePresence(
  channelId: string,
  targetUid: string,
  onPresence: (presence: PresenceState) => void,
): () => void {
  return onValue(ref(db, `presence/${channelId}/${targetUid}`), (snap) => {
    const val = snap.val() as Partial<PresenceState> | null;
    onPresence({
      online: Boolean(val?.online),
      typing: Boolean(val?.typing),
    });
  });
}

export async function setPresence(
  channelId: string,
  myUid: string,
  online: boolean,
  typing = false,
): Promise<void> {
  await set(ref(db, `presence/${channelId}/${myUid}`), { online, typing });
}

export async function registerPresenceOnDisconnect(
  channelId: string,
  myUid: string,
): Promise<void> {
  await onDisconnect(ref(db, `presence/${channelId}/${myUid}`)).set({
    online: false,
    typing: false,
  });
}
