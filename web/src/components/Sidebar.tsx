import { useState, type FormEvent } from 'react';
import {
  FileLock2,
  MessageSquare,
  Plus,
  QrCode,
  Search,
  Settings,
  Users,
  X,
} from 'lucide-react';
import { searchAgentById } from '../services/authService';
import { createGroup } from '../services/chatService';
import type { Group, User } from '../types/models';
import { PsiRaEmblem } from './PsiRaEmblem';
import { KeySyncBanner } from './QrSyncModal';

export type NavTab = 'chats' | 'groups' | 'notes' | 'settings';
export type ActiveTarget =
  | { kind: 'direct'; user: User }
  | { kind: 'group'; group: Group };

interface SidebarProps {
  profile: User | null;
  activeTab: NavTab;
  onSelectTab: (tab: NavTab) => void;
  contacts: User[];
  groups: Group[];
  activeTarget: ActiveTarget | null;
  onSelectTarget: (target: ActiveTarget) => void;
  onOpenQrSync: () => void;
  onActivateDisguise: () => void;
  mobileHidden?: boolean;
}

export function Sidebar({
  profile,
  activeTab,
  onSelectTab,
  contacts,
  groups,
  activeTarget,
  onSelectTarget,
  onOpenQrSync,
  onActivateDisguise: _onActivateDisguise,
  mobileHidden,
}: SidebarProps) {
  const [searchTerm, setSearchTerm] = useState('');
  const [showNewChat, setShowNewChat] = useState(false);
  const [agentQuery, setAgentQuery] = useState('');
  const [agentError, setAgentError] = useState<string | null>(null);
  const [searchingAgent, setSearchingAgent] = useState(false);

  const [showCreateGroup, setShowCreateGroup] = useState(false);
  const [groupName, setGroupName] = useState('');
  const [creatingGroup, setCreatingGroup] = useState(false);

  const filteredContacts = contacts.filter((c) => {
    const q = searchTerm.toLowerCase();
    return (
      (c.name ?? '').toLowerCase().includes(q) ||
      (c.agentId ?? '').toLowerCase().includes(q)
    );
  });

  const filteredGroups = groups.filter((g) =>
    (g.name ?? '').toLowerCase().includes(searchTerm.toLowerCase()),
  );

  const handleFindAgent = async (e: FormEvent) => {
    e.preventDefault();
    setAgentError(null);
    setSearchingAgent(true);
    try {
      const found = await searchAgentById(agentQuery);
      if (!found || !found.uid) {
        setAgentError(`No agent found with ID #${agentQuery.replace(/^#/, '')}`);
      } else if (found.uid === profile?.uid) {
        setAgentError('You cannot start a direct channel with yourself.');
      } else {
        onSelectTarget({ kind: 'direct', user: found });
        onSelectTab('chats');
        setShowNewChat(false);
        setAgentQuery('');
      }
    } catch (err) {
      setAgentError(err instanceof Error ? err.message : 'Search failed.');
    } finally {
      setSearchingAgent(false);
    }
  };

  const handleCreateGroup = async (e: FormEvent) => {
    e.preventDefault();
    if (!profile?.uid || !groupName.trim()) return;
    setCreatingGroup(true);
    try {
      const created = await createGroup(profile.uid, groupName);
      onSelectTarget({ kind: 'group', group: created });
      onSelectTab('groups');
      setShowCreateGroup(false);
      setGroupName('');
    } finally {
      setCreatingGroup(false);
    }
  };

  return (
    <aside className={`sidebar ${mobileHidden ? 'mobile-hidden' : ''}`}>
      <div className="sidebar-header">
        <div className="user-pill">
          <div className="sidebar-brand-emblem" title="PsiRa Enclave">
            <PsiRaEmblem size={20} />
          </div>
          <div className="avatar">
            {(profile?.name ?? 'AG').slice(0, 2).toUpperCase()}
            <span className="online-dot" />
          </div>
          <div className="user-meta">
            <div className="user-meta-name">{profile?.name ?? 'Agent'}</div>
            <div className="user-meta-id">#{profile?.agentId ?? '------'}</div>
          </div>
        </div>

        <div className="icon-actions">
          <button
            type="button"
            className="icon-btn"
            title="QR Device Sync & Key Backup"
            onClick={onOpenQrSync}
          >
            <QrCode size={18} strokeWidth={1.9} />
          </button>
        </div>
      </div>

      <nav className="nav-tabs">
        <button
          type="button"
          className={`nav-tab ${activeTab === 'chats' ? 'active' : ''}`}
          onClick={() => onSelectTab('chats')}
        >
          <MessageSquare size={16} strokeWidth={1.9} />
          <span>Chats</span>
        </button>
        <button
          type="button"
          className={`nav-tab ${activeTab === 'groups' ? 'active' : ''}`}
          onClick={() => onSelectTab('groups')}
        >
          <Users size={16} strokeWidth={1.9} />
          <span>Groups</span>
        </button>
        <button
          type="button"
          className={`nav-tab ${activeTab === 'notes' ? 'active' : ''}`}
          onClick={() => onSelectTab('notes')}
        >
          <FileLock2 size={16} strokeWidth={1.9} />
          <span>Notes</span>
        </button>
        <button
          type="button"
          className={`nav-tab ${activeTab === 'settings' ? 'active' : ''}`}
          onClick={() => onSelectTab('settings')}
        >
          <Settings size={16} strokeWidth={1.9} />
          <span>Settings</span>
        </button>
      </nav>

      <KeySyncBanner onOpenSync={onOpenQrSync} />

      <div className="sidebar-search">
        <div className="search-box">
          <Search size={16} strokeWidth={1.9} />
          <input
            type="text"
            placeholder={
              activeTab === 'groups' ? 'Search enclaves...' : 'Search chats or #ID...'
            }
            value={searchTerm}
            onChange={(e) => setSearchTerm(e.target.value)}
          />
        </div>
        <button
          type="button"
          className="icon-btn active"
          title={activeTab === 'groups' ? 'Create Group' : 'New Chat by Agent ID'}
          onClick={() =>
            activeTab === 'groups' ? setShowCreateGroup(true) : setShowNewChat(true)
          }
        >
          <Plus size={18} strokeWidth={1.9} />
        </button>
      </div>

      <div className="conversation-list">
        {activeTab === 'groups' ? (
          filteredGroups.length === 0 ? (
            <div className="empty-state">
              <Users size={28} strokeWidth={1.6} opacity={0.4} />
              <span>No encrypted groups yet. Click + to create one.</span>
            </div>
          ) : (
            filteredGroups.map((group) => {
              const isActive =
                activeTarget?.kind === 'group' && activeTarget.group.id === group.id;
              return (
                <button
                  key={group.id}
                  type="button"
                  className={`conv-item ${isActive ? 'active' : ''}`}
                  onClick={() => onSelectTarget({ kind: 'group', group })}
                >
                  <div className="avatar">
                    {(group.name ?? 'EN').slice(0, 2).toUpperCase()}
                  </div>
                  <div className="conv-body">
                    <div className="conv-top">
                      <span className="conv-name">{group.name}</span>
                      <span className="conv-time">#{group.id}</span>
                    </div>
                    <div className="conv-preview">
                      {group.memberCount} member{group.memberCount === 1 ? '' : 's'} &middot;
                      AES-256-GCM
                    </div>
                  </div>
                </button>
              );
            })
          )
        ) : filteredContacts.length === 0 ? (
          <div className="empty-state">
            <MessageSquare size={28} strokeWidth={1.6} opacity={0.4} />
            <span>No direct chats yet. Click + to add an Agent ID.</span>
          </div>
        ) : (
          filteredContacts.map((user) => {
            const isActive =
              activeTarget?.kind === 'direct' && activeTarget.user.uid === user.uid;
            return (
              <button
                key={user.uid}
                type="button"
                className={`conv-item ${isActive ? 'active' : ''}`}
                onClick={() => onSelectTarget({ kind: 'direct', user })}
              >
                <div className="avatar">
                  {(user.name ?? 'AG').slice(0, 2).toUpperCase()}
                  {user.online && <span className="online-dot" />}
                </div>
                <div className="conv-body">
                  <div className="conv-top">
                    <span className="conv-name">{user.name ?? 'Unknown Agent'}</span>
                    <span className="conv-time">#{user.agentId ?? '------'}</span>
                  </div>
                  <div className="conv-preview">
                    {user.online ? 'Online · E2EE Ready' : 'Offline · Encrypted'}
                  </div>
                </div>
              </button>
            );
          })
        )}
      </div>

      {showNewChat && (
        <div className="modal-backdrop" onClick={() => setShowNewChat(false)}>
          <div className="modal-card" onClick={(e) => e.stopPropagation()}>
            <div className="modal-header">
              <h3>New Direct Channel</h3>
              <button type="button" className="icon-btn" onClick={() => setShowNewChat(false)}>
                <X size={18} strokeWidth={1.9} />
              </button>
            </div>
            <form onSubmit={handleFindAgent}>
              <div className="form-field">
                <label htmlFor="agentIdInput">Target 6-Digit Agent ID</label>
                <input
                  id="agentIdInput"
                  className="form-input"
                  placeholder="e.g. 482910"
                  value={agentQuery}
                  onChange={(e) => setAgentQuery(e.target.value)}
                  required
                />
              </div>
              {agentError && (
                <p style={{ color: 'var(--danger)', fontSize: 12, marginBottom: 12 }}>
                  {agentError}
                </p>
              )}
              <button type="submit" className="btn-primary" disabled={searchingAgent}>
                {searchingAgent ? 'Locating Agent...' : 'Open Encrypted Channel'}
              </button>
            </form>
          </div>
        </div>
      )}

      {showCreateGroup && (
        <div className="modal-backdrop" onClick={() => setShowCreateGroup(false)}>
          <div className="modal-card" onClick={(e) => e.stopPropagation()}>
            <div className="modal-header">
              <h3>Create Encrypted Enclave</h3>
              <button type="button" className="icon-btn" onClick={() => setShowCreateGroup(false)}>
                <X size={18} strokeWidth={1.9} />
              </button>
            </div>
            <form onSubmit={handleCreateGroup}>
              <div className="form-field">
                <label htmlFor="groupNameInput">Enclave Name</label>
                <input
                  id="groupNameInput"
                  className="form-input"
                  placeholder="e.g. Alpha Squad"
                  value={groupName}
                  onChange={(e) => setGroupName(e.target.value)}
                  required
                />
              </div>
              <button type="submit" className="btn-primary" disabled={creatingGroup}>
                {creatingGroup ? 'Provisioning...' : 'Create Group'}
              </button>
            </form>
          </div>
        </div>
      )}
    </aside>
  );
}
