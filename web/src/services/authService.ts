import {
  createUserWithEmailAndPassword,
  onAuthStateChanged,
  signInWithCustomToken,
  signInWithEmailAndPassword,
  signOut as firebaseSignOut,
  updateProfile,
  type User as FirebaseUser,
} from 'firebase/auth';
import {
  equalTo,
  get,
  onValue,
  orderByChild,
  query,
  ref,
  remove,
  set,
  update,
} from 'firebase/database';
import { auth, COMMANDER_EMAIL, db } from '../config/firebase';
import {
  clearEcdhCache,
  importEncryptedPrivateKeyFromPairing,
  initializeKeys,
} from '../crypto/ecdh';
import type { OverwatchStatus, User } from '../types/models';

function generateAgentId(): string {
  return String(Math.floor(100000 + Math.random() * 900000));
}

async function checkOverwatchAccess(uid: string): Promise<void> {
  const [userBanSnap, nodeSnap] = await Promise.all([
    get(ref(db, `users/${uid}/banned`)),
    get(ref(db, `banned_nodes/${uid}`)),
  ]);

  if (userBanSnap.val() === true) {
    await firebaseSignOut(auth);
    throw new Error('[PSI-AUTH-003] ACCESS REVOKED: This account has been blacklisted by Network Command.');
  }

  if (nodeSnap.exists()) {
    const nodeVal = nodeSnap.val() as { deleted?: boolean; banned?: boolean; reason?: string } | null;
    if (nodeVal?.deleted === true) {
      await firebaseSignOut(auth);
      throw new Error('[PSI-AUTH-003] ACCOUNT DELETED: This account was permanently deleted from PsiRa.');
    }
    if (nodeVal?.banned !== false) {
      await firebaseSignOut(auth);
      throw new Error(
        `[PSI-AUTH-003] ACCESS REVOKED: ${nodeVal?.reason ?? 'Blacklisted by Network Command.'}`,
      );
    }
  }
}

export async function ensureAgentId(uid: string, fallbackName?: string | null, email?: string | null): Promise<string> {
  const userRef = ref(db, `users/${uid}`);
  const snap = await get(userRef);
  const existing = snap.val() as Partial<User> | null;
  if (existing?.agentId) {
    return existing.agentId;
  }
  const agentId = generateAgentId();
  await update(userRef, {
    uid,
    agentId,
    name: existing?.name ?? fallbackName ?? 'Agent',
    email: existing?.email ?? email ?? null,
    banned: existing?.banned ?? false,
    online: true,
  });
  return agentId;
}

export async function signIn(email: string, password: string): Promise<FirebaseUser> {
  const cred = await signInWithEmailAndPassword(auth, email.trim(), password);
  const user = cred.user;
  await checkOverwatchAccess(user.uid);
  await ensureAgentId(user.uid, user.displayName, user.email);
  await initializeKeys(user.uid);
  await set(ref(db, `users/${user.uid}/online`), true);
  return user;
}

export function listenForQrLogin(
  sessionId: string,
  webEphPrivateKey: CryptoKey,
  onApproved: (user: FirebaseUser) => void,
  onError?: (err: Error) => void,
): () => void {
  const loginRef = ref(db, `qr_login/${sessionId}`);
  let handled = false;
  return onValue(
    loginRef,
    async (snap) => {
      if (handled) return;
      const val = snap.val() as {
        customToken?: string;
        ephPubKey?: string;
        encryptedKey?: string;
        uid?: string;
      } | null;
      if (!val?.customToken || !val.ephPubKey || !val.encryptedKey) return;
      handled = true;
      try {
        const cred = await signInWithCustomToken(auth, val.customToken);
        const user = cred.user;
        await checkOverwatchAccess(user.uid);
        await importEncryptedPrivateKeyFromPairing(
          webEphPrivateKey,
          val.ephPubKey,
          val.encryptedKey,
          user.uid,
        );
        await ensureAgentId(user.uid, user.displayName, user.email);
        await initializeKeys(user.uid);
        await set(ref(db, `users/${user.uid}/online`), true);
        await remove(loginRef).catch(() => undefined);
        onApproved(user);
      } catch (err) {
        handled = false;
        onError?.(err instanceof Error ? err : new Error(String(err)));
      }
    },
    (err) => {
      onError?.(err);
    },
  );
}

export async function register(
  email: string,
  password: string,
  displayName: string,
): Promise<FirebaseUser> {
  const cred = await createUserWithEmailAndPassword(auth, email.trim(), password);
  const user = cred.user;
  const cleanName = displayName.trim() || 'Agent';
  await updateProfile(user, { displayName: cleanName });

  const agentId = generateAgentId();
  const profile: User = {
    uid: user.uid,
    email: user.email,
    name: cleanName,
    agentId,
    banned: false,
    online: true,
  };
  await set(ref(db, `users/${user.uid}`), profile);
  await initializeKeys(user.uid);
  return user;
}

export async function signOut(): Promise<void> {
  const uid = auth.currentUser?.uid;
  if (uid) {
    await set(ref(db, `users/${uid}/online`), false).catch(() => undefined);
  }
  await clearEcdhCache();
  await firebaseSignOut(auth);
}

export async function updateAgentCodename(uid: string, newName: string): Promise<string> {
  const cleanName = newName.trim();
  if (!cleanName) {
    throw new Error('Codename cannot be empty.');
  }
  if (cleanName.length > 32) {
    throw new Error('Codename must be 32 characters or fewer.');
  }

  if (auth.currentUser && auth.currentUser.uid === uid) {
    await updateProfile(auth.currentUser, { displayName: cleanName });
  }
  await set(ref(db, `users/${uid}/name`), cleanName);
  return cleanName;
}

export function onAuthChange(callback: (user: FirebaseUser | null) => void): () => void {
  return onAuthStateChanged(auth, callback);
}

export function subscribeOverwatch(
  uid: string,
  email: string | null | undefined,
  onStatus: (status: OverwatchStatus) => void,
): () => void {
  const state: OverwatchStatus = {
    banned: false,
    deleted: false,
    lockdown: false,
    reason: null,
  };

  const isCommander = email?.toLowerCase() === COMMANDER_EMAIL.toLowerCase();

  const emit = () => onStatus({ ...state });

  const unsubUserBan = onValue(ref(db, `users/${uid}/banned`), (snap) => {
    state.banned = snap.val() === true || state.banned;
    if (snap.val() === false) {
      // Re-evaluated alongside banned_nodes
    }
    emit();
  });

  const unsubBannedNode = onValue(ref(db, `banned_nodes/${uid}`), (snap) => {
    if (!snap.exists()) {
      state.deleted = false;
      state.reason = null;
    } else {
      const val = snap.val() as { banned?: boolean; deleted?: boolean; reason?: string } | null;
      state.deleted = val?.deleted === true;
      state.banned = val?.banned !== false;
      state.reason = val?.reason ?? null;
    }
    emit();
  });

  const unsubLockdown = onValue(ref(db, 'network_status/lockdown'), (snap) => {
    state.lockdown = !isCommander && snap.val() === true;
    emit();
  });

  return () => {
    unsubUserBan();
    unsubBannedNode();
    unsubLockdown();
  };
}

export async function searchAgentById(agentId: string): Promise<User | null> {
  const cleanId = agentId.trim().replace(/^#/, '');
  if (!cleanId) return null;

  const q = query(ref(db, 'users'), orderByChild('agentId'), equalTo(cleanId));
  const snap = await get(q);
  if (!snap.exists()) return null;

  let matched: User | null = null;
  snap.forEach((child) => {
    if (!matched) {
      const val = child.val() as Partial<User>;
      matched = {
        uid: child.key ?? val.uid ?? null,
        email: val.email ?? null,
        name: val.name ?? 'Unknown Agent',
        agentId: val.agentId ?? cleanId,
        banned: val.banned ?? false,
        online: val.online ?? false,
        publicKey: val.publicKey ?? null,
      };
    }
  });
  return matched;
}

export async function getUserProfile(uid: string): Promise<User | null> {
  const snap = await get(ref(db, `users/${uid}`));
  if (!snap.exists()) return null;
  const val = snap.val() as Partial<User>;
  return {
    uid: uid,
    email: val.email ?? null,
    name: val.name ?? 'Agent',
    agentId: val.agentId ?? null,
    banned: val.banned ?? false,
    online: val.online ?? false,
    publicKey: val.publicKey ?? null,
  };
}

export function subscribeDirectChatContacts(
  myUid: string,
  onContacts: (users: User[]) => void,
): () => void {
  const chatsRef = ref(db, `user_direct_chats/${myUid}`);
  return onValue(chatsRef, async (snap) => {
    if (!snap.exists()) {
      onContacts([]);
      return;
    }
    const uids: string[] = [];
    snap.forEach((child) => {
      if (child.key && child.val() !== false) {
        uids.push(child.key);
      }
    });
    const profiles = await Promise.all(uids.map((id) => getUserProfile(id)));
    onContacts(profiles.filter((u): u is User => u !== null));
  });
}
