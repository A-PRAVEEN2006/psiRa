import { useEffect, useState } from 'react';
import type { User as FirebaseUser } from 'firebase/auth';
import { CallModal, type ActiveCallInfo } from './components/CallModal';
import { ChatPane } from './components/ChatPane';
import { DisguiseOverlay, type DisguiseMode } from './components/DisguiseOverlay';
import { LoginScreen } from './components/LoginScreen';
import { NotesVaultView } from './components/NotesVaultView';
import { QrSyncModal } from './components/QrSyncModal';
import { SettingsView, type AccentTheme } from './components/SettingsView';
import { Sidebar, type ActiveTarget, type NavTab } from './components/Sidebar';
import { initializeKeys, wipeAllEcdhKeys } from './crypto/ecdh';
import {
  ensureAgentId,
  getUserProfile,
  onAuthChange,
  signOut,
  subscribeDirectChatContacts,
  subscribeOverwatch,
} from './services/authService';
import { listenForIncomingCalls } from './services/callService';
import { subscribeUserGroups } from './services/chatService';
import type { CallType, Group, OverwatchStatus, User } from './types/models';

export function App() {
  const [fbUser, setFbUser] = useState<FirebaseUser | null>(null);
  const [authReady, setAuthReady] = useState(false);
  const [profile, setProfile] = useState<User | null>(null);
  const [overwatch, setOverwatch] = useState<OverwatchStatus>({
    banned: false,
    deleted: false,
    lockdown: false,
    reason: null,
  });

  const [activeTab, setActiveTab] = useState<NavTab>('chats');
  const [contacts, setContacts] = useState<User[]>([]);
  const [groups, setGroups] = useState<Group[]>([]);
  const [activeTarget, setActiveTarget] = useState<ActiveTarget | null>(null);
  const [mobileShowChat, setMobileShowChat] = useState(false);

  const [showQrSync, setShowQrSync] = useState(false);
  const [activeCall, setActiveCall] = useState<ActiveCallInfo | null>(null);

  const [accent, setAccent] = useState<AccentTheme>(() => {
    const saved = localStorage.getItem('psira-accent') as AccentTheme | null;
    return saved ?? 'emerald';
  });
  const [disguised, setDisguised] = useState(false);
  const [disguiseMode, setDisguiseMode] = useState<DisguiseMode>('calculator');

  useEffect(() => {
    if (accent === 'emerald') {
      delete document.documentElement.dataset.accent;
    } else {
      document.documentElement.dataset.accent = accent;
    }
    localStorage.setItem('psira-accent', accent);
  }, [accent]);

  useEffect(() => {
    return onAuthChange((user) => {
      setFbUser(user);
      setAuthReady(true);
      if (!user) {
        setProfile(null);
        setContacts([]);
        setGroups([]);
        setActiveTarget(null);
      }
    });
  }, []);

  useEffect(() => {
    if (!fbUser) return;
    let cancelled = false;

    const bootstrap = async () => {
      await ensureAgentId(fbUser.uid, fbUser.displayName, fbUser.email).catch(() => undefined);
      await initializeKeys(fbUser.uid).catch(() => undefined);
      const prof = await getUserProfile(fbUser.uid).catch(() => null);
      if (!cancelled) {
        setProfile(
          prof ?? {
            uid: fbUser.uid,
            email: fbUser.email,
            name: fbUser.displayName ?? 'Agent',
            agentId: null,
            banned: false,
            online: true,
          },
        );
      }
    };
    void bootstrap();

    const unsubOverwatch = subscribeOverwatch(fbUser.uid, fbUser.email, (status) => {
      setOverwatch(status);
      if (status.banned || status.deleted) {
        void signOut();
      }
    });

    const unsubContacts = subscribeDirectChatContacts(fbUser.uid, setContacts);
    const unsubGroups = subscribeUserGroups(fbUser.uid, setGroups);
    const unsubCalls = listenForIncomingCalls(
      fbUser.uid,
      (signal) => {
        setActiveCall((prev) =>
          prev
            ? prev
            : {
                direction: 'incoming',
                callType: signal.callType,
                targetUid: signal.callerUid,
                targetName: signal.callerName ?? 'Unknown Agent',
              },
        );
      },
      () => {
        setActiveCall((prev) => (prev?.direction === 'incoming' ? null : prev));
      },
    );

    return () => {
      cancelled = true;
      unsubOverwatch();
      unsubContacts();
      unsubGroups();
      unsubCalls();
    };
  }, [fbUser]);

  const handleSelectTarget = (target: ActiveTarget) => {
    setActiveTarget(target);
    setMobileShowChat(true);
  };

  const handleStartCall = (targetUid: string, targetName: string, callType: CallType) => {
    setActiveCall({
      direction: 'outgoing',
      callType,
      targetUid,
      targetName,
    });
  };

  const handlePanicWipe = async () => {
    await wipeAllEcdhKeys().catch(() => undefined);
    setDisguised(false);
    await signOut().catch(() => undefined);
  };

  if (!authReady) {
    return (
      <div className="login-shell">
        <div style={{ color: 'var(--text-secondary)', fontSize: 14 }}>
          Initializing PsiRa Enclave...
        </div>
      </div>
    );
  }

  const overwatchError = overwatch.deleted
    ? '[PSI-AUTH-003] ACCOUNT DELETED: This account was permanently deleted from PsiRa.'
    : overwatch.banned
      ? `[PSI-AUTH-003] ACCESS REVOKED: ${overwatch.reason ?? 'Blacklisted by Network Command.'}`
      : null;

  if (!fbUser || overwatch.banned || overwatch.deleted || overwatch.lockdown) {
    return (
      <LoginScreen
        overwatchBanner={overwatchError}
        lockdownBanner={overwatch.lockdown}
      />
    );
  }

  const myProfile: User = profile ?? {
    uid: fbUser.uid,
    email: fbUser.email,
    name: fbUser.displayName ?? 'Agent',
    agentId: null,
    banned: false,
    online: true,
  };

  const showRightPaneOnMobile =
    mobileShowChat || activeTab === 'notes' || activeTab === 'settings';

  return (
    <div className="app-shell">
      <Sidebar
        profile={myProfile}
        activeTab={activeTab}
        onSelectTab={(tab) => {
          setActiveTab(tab);
          if (tab === 'chats' || tab === 'groups') {
            setMobileShowChat(false);
          }
        }}
        contacts={contacts}
        groups={groups}
        activeTarget={activeTarget}
        onSelectTarget={handleSelectTarget}
        onOpenQrSync={() => setShowQrSync(true)}
        onActivateDisguise={() => setDisguised(true)}
        mobileHidden={showRightPaneOnMobile}
      />

      {activeTab === 'notes' ? (
        <main className="main-pane">
          <NotesVaultView />
        </main>
      ) : activeTab === 'settings' ? (
        <main className="main-pane">
          <SettingsView
            profile={myProfile}
            accent={accent}
            onChangeAccent={setAccent}
            disguiseMode={disguiseMode}
            onChangeDisguiseMode={setDisguiseMode}
            onActivateDisguise={() => setDisguised(true)}
            onOpenQrSync={() => setShowQrSync(true)}
            onCodenameUpdated={(name) =>
              setProfile((prev) => (prev ? { ...prev, name } : prev))
            }
          />
        </main>
      ) : (
        <ChatPane
          myProfile={myProfile}
          target={activeTarget}
          onBackMobile={() => setMobileShowChat(false)}
          onStartCall={handleStartCall}
          onGroupDestroyed={() => {
            setActiveTarget(null);
            setMobileShowChat(false);
          }}
        />
      )}

      {showQrSync && (
        <QrSyncModal
          uid={fbUser.uid}
          onClose={() => setShowQrSync(false)}
          onSynced={() => setShowQrSync(false)}
        />
      )}

      {activeCall && (
        <CallModal
          myUid={fbUser.uid}
          myName={myProfile.name ?? 'Agent'}
          call={activeCall}
          onClose={() => setActiveCall(null)}
        />
      )}

      {disguised && (
        <DisguiseOverlay
          mode={disguiseMode}
          onUnlock={() => setDisguised(false)}
          onPanicWipe={handlePanicWipe}
        />
      )}
    </div>
  );
}

export default App;
