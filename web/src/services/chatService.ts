import {
  get,
  onValue,
  push,
  ref,
  remove,
  set,
} from 'firebase/database';
import { db } from '../config/firebase';
import { decryptGroupMessage, encryptGroupMessage } from '../crypto/aesGcm';
import { decryptFromContact, encryptForContact } from '../crypto/ecdh';
import { PsiRaConverter } from '../crypto/psiraConverter';
import type { Group, Message, MessageType, PresenceState } from '../types/models';
import { searchAgentById } from './authService';

const BURN_PURGE_DELAY_MS = 10_000;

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
  myDisplayName: string,
  onMessages: (messages: Message[]) => void,
): () => void {
  const channelId = getDirectChannelId(myUid, targetUid);
  const messagesRef = ref(db, `direct_messages/${channelId}`);

  return onValue(messagesRef, async (snap) => {
    const rawItems: { key: string; raw: Partial<Message> }[] = [];
    snap.forEach((child) => {
      if (child.key) {
        rawItems.push({ key: child.key, raw: child.val() as Partial<Message> });
      }
    });

    const now = Date.now();
    const resolved: Message[] = [];

    for (const { key, raw } of rawItems) {
      const ts = raw.timestamp && raw.timestamp > 0 ? raw.timestamp : now;
      const status = raw.status ?? 'sent';
      const isBurnable = Boolean(raw.isBurnable);

      if (raw.sender && raw.sender !== myDisplayName && status !== 'read') {
        set(ref(db, `direct_messages/${channelId}/${key}/status`), 'read').catch(() => undefined);
      }

      if (isBurnable && status === 'read' && now - ts > BURN_PURGE_DELAY_MS) {
        remove(ref(db, `direct_messages/${channelId}/${key}`)).catch(() => undefined);
        continue;
      }

      const decrypted = raw.content
        ? await decryptFromContact(targetUid, raw.content)
        : '';

      resolved.push({
        id: key,
        sender: raw.sender ?? null,
        content: decrypted,
        isBurnable,
        type: raw.type ?? 'text',
        timestamp: ts,
        status,
        replyToId: raw.replyToId ?? null,
        replyToSender: raw.replyToSender ?? null,
        replyToText: raw.replyToText ?? null,
      });
    }

    onMessages(resolved);
  });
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
  onMessages: (messages: Message[]) => void,
): () => void {
  const messagesRef = ref(db, channelPath);
  return onValue(messagesRef, async (snap) => {
    const rawItems: { key: string; raw: Partial<Message> }[] = [];
    snap.forEach((child) => {
      if (child.key) {
        rawItems.push({ key: child.key, raw: child.val() as Partial<Message> });
      }
    });

    const resolved: Message[] = await Promise.all(
      rawItems.map(async ({ key, raw }) => {
        const decrypted = raw.content ? await decryptGroupMessage(raw.content) : '';
        return {
          id: key,
          sender: raw.sender ?? null,
          content: decrypted,
          isBurnable: Boolean(raw.isBurnable),
          type: raw.type ?? 'text',
          timestamp: raw.timestamp && raw.timestamp > 0 ? raw.timestamp : Date.now(),
          status: raw.status ?? 'sent',
          replyToId: raw.replyToId ?? null,
          replyToSender: raw.replyToSender ?? null,
          replyToText: raw.replyToText ?? null,
        };
      }),
    );

    onMessages(resolved);
  });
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
  const encrypted = await encryptGroupMessage(payloadToSend);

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
  return group;
}

export async function addMemberByAgentId(group: Group, agentId: string): Promise<void> {
  if (!group.id) throw new Error('Group ID is required');
  if (group.memberCount >= 50) {
    throw new Error('Group is full (50/50)');
  }
  const user = await searchAgentById(agentId);
  if (!user?.uid) {
    throw new Error(`No agent found with ID #${agentId}`);
  }
  await set(ref(db, `user_groups/${user.uid}/${group.id}`), true);
  await set(ref(db, `groups/${group.id}/memberCount`), group.memberCount + 1);
}

export async function destroyGroup(groupId: string, myUid: string): Promise<void> {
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
