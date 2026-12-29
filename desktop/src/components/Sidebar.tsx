import React from 'react';
import {
  FileText,
  Inbox,
  Pin,
  Mic,
  CalendarDays,
  Trash2,
  Folder as FolderIcon,
  FolderOpen,
  BookOpen,
  Plus,
  LayoutTemplate,
  Settings,
  Coffee,
  MessageSquarePlus,
  Lock,
  Unlock,
  Pencil,
  ChevronRight,
  ChevronDown
} from 'lucide-react';
import { Folder, LangCode, NavSection, Note, Notebook } from '../types';
import { t } from '../i18n';
import { BrandLogo } from './BrandLogo';
import { openExternalUrl } from '../storage/persistence';

export const BMAC_URL = 'https://buymeacoffee.com/bykyo';
export const GITHUB_ISSUES_URL = 'https://github.com/conquERROR76/SparkNote/issues';

interface SidebarProps {
  lang: LangCode;
  nav: NavSection;
  onSelectNav: (nav: NavSection) => void;
  notes: Note[];
  folders: Folder[];
  notebooks: Notebook[];
  agendaTodayCount: number;
  onCreateNote: () => void;
  onOpenTemplates: () => void;
  onOpenSettings: () => void;
  onCreateFolder: () => void;
  onRenameFolder: (id: string) => void;
  onDeleteFolder: (id: string) => void;
  onToggleFolderLock: (id: string) => void;
  onToggleFolderExpand: (id: string) => void;
  onCreateNotebook: (folderId: string | null) => void;
  onRenameNotebook: (id: string) => void;
  onDeleteNotebook: (id: string) => void;
  onToggleNotebookLock: (id: string) => void;
}

export const Sidebar: React.FC<SidebarProps> = ({
  lang,
  nav,
  onSelectNav,
  notes,
  folders,
  notebooks,
  agendaTodayCount,
  onCreateNote,
  onOpenTemplates,
  onOpenSettings,
  onCreateFolder,
  onRenameFolder,
  onDeleteFolder,
  onToggleFolderLock,
  onToggleFolderExpand,
  onCreateNotebook,
  onRenameNotebook,
  onDeleteNotebook,
  onToggleNotebookLock
}) => {
  const activeNotes = notes.filter((n) => !n.trashed);
  const inboxCount = activeNotes.filter((n) => !n.notebookId).length;
  const pinnedCount = activeNotes.filter((n) => n.pinned).length;
  const voiceCount = activeNotes.filter((n) => n.audios.length > 0).length;
  const trashCount = notes.filter((n) => n.trashed).length;

  const isNav = (type: NavSection['type']) => nav.type === type;
  const rootNotebooks = notebooks.filter((nb) => !nb.folderId);

  const renderNotebookRow = (nb: Notebook) => {
    const count = activeNotes.filter((n) => n.notebookId === nb.id).length;
    const isActive = nav.type === 'notebook' && nav.notebookId === nb.id;
    return (
      <div key={nb.id} className={`tree-row ${isActive ? 'active' : ''}`}>
        <button
          className="tree-row-main"
          onClick={() => onSelectNav({ type: 'notebook', notebookId: nb.id })}
        >
          <span className="nb-dot" style={{ background: nb.color }} />
          <BookOpen size={14} />
          <span className="nav-item-label">{nb.name}</span>
          {nb.locked && <Lock size={11} style={{ color: 'var(--meta)', flexShrink: 0 }} />}
        </button>
        <div className="tree-actions">
          <button className="btn-ghost" style={{ padding: 3 }} title={nb.locked ? t(lang, 'unlock') : t(lang, 'lock')} onClick={() => onToggleNotebookLock(nb.id)}>
            {nb.locked ? <Unlock size={12} /> : <Lock size={12} />}
          </button>
          <button className="btn-ghost" style={{ padding: 3 }} title={t(lang, 'rename')} onClick={() => onRenameNotebook(nb.id)}>
            <Pencil size={12} />
          </button>
          <button className="btn-ghost" style={{ padding: 3, color: 'var(--danger)' }} title={t(lang, 'delete')} onClick={() => onDeleteNotebook(nb.id)}>
            <Trash2 size={12} />
          </button>
        </div>
        <span className="nav-badge">{count}</span>
      </div>
    );
  };

  return (
    <aside className="sidebar">
      <div className="sidebar-top">
        <BrandLogo size={28} />
        <button className="btn-ghost" onClick={onOpenSettings} title={t(lang, 'settings')}>
          <Settings size={17} />
        </button>
      </div>

      <div className="sidebar-quick-row">
        <button className="btn-primary" onClick={onCreateNote}>
          <Plus size={16} />
          {t(lang, 'newNote')}
        </button>
        <button className="btn-secondary" onClick={onOpenTemplates} title={t(lang, 'templates')}>
          <LayoutTemplate size={15} />
        </button>
      </div>

      <div className="sidebar-scroll">
        <button className={`nav-item ${isNav('all') ? 'active' : ''}`} onClick={() => onSelectNav({ type: 'all' })}>
          <span className="nav-item-left">
            <FileText size={16} />
            <span className="nav-item-label">{t(lang, 'navAllNotes')}</span>
          </span>
          <span className="nav-badge">{activeNotes.length}</span>
        </button>

        <button className={`nav-item ${isNav('inbox') ? 'active' : ''}`} onClick={() => onSelectNav({ type: 'inbox' })}>
          <span className="nav-item-left">
            <Inbox size={16} />
            <span className="nav-item-label">{t(lang, 'navInbox')}</span>
          </span>
          <span className="nav-badge">{inboxCount}</span>
        </button>

        <button className={`nav-item ${isNav('pinned') ? 'active' : ''}`} onClick={() => onSelectNav({ type: 'pinned' })}>
          <span className="nav-item-left">
            <Pin size={16} />
            <span className="nav-item-label">{t(lang, 'navPinned')}</span>
          </span>
          <span className="nav-badge">{pinnedCount}</span>
        </button>

        <button className={`nav-item ${isNav('voice') ? 'active' : ''}`} onClick={() => onSelectNav({ type: 'voice' })}>
          <span className="nav-item-left">
            <Mic size={16} />
            <span className="nav-item-label">{t(lang, 'navVoice')}</span>
          </span>
          <span className="nav-badge">{voiceCount}</span>
        </button>

        <button className={`nav-item ${isNav('agenda') ? 'active' : ''}`} onClick={() => onSelectNav({ type: 'agenda' })}>
          <span className="nav-item-left">
            <CalendarDays size={16} />
            <span className="nav-item-label">{t(lang, 'navAgenda')}</span>
          </span>
          <span className="nav-badge">{agendaTodayCount}</span>
        </button>

        <button className={`nav-item ${isNav('trash') ? 'active' : ''}`} onClick={() => onSelectNav({ type: 'trash' })}>
          <span className="nav-item-left">
            <Trash2 size={16} />
            <span className="nav-item-label">{t(lang, 'navTrash')}</span>
          </span>
          <span className="nav-badge">{trashCount}</span>
        </button>

        <div className="section-header">
          <span>{t(lang, 'foldersAndNotebooks')}</span>
          <div style={{ display: 'flex', gap: 2 }}>
            <button className="btn-ghost" style={{ padding: 3 }} title={t(lang, 'newFolder')} onClick={onCreateFolder}>
              <FolderIcon size={13} />
            </button>
            <button className="btn-ghost" style={{ padding: 3 }} title={t(lang, 'newNotebook')} onClick={() => onCreateNotebook(null)}>
              <Plus size={13} />
            </button>
          </div>
        </div>

        {folders.map((folder) => {
          const children = notebooks.filter((nb) => nb.folderId === folder.id);
          const isActive = nav.type === 'folder' && nav.folderId === folder.id;
          return (
            <div key={folder.id}>
              <div className={`tree-row ${isActive ? 'active' : ''}`}>
                <button className="btn-ghost" style={{ padding: 2 }} onClick={() => onToggleFolderExpand(folder.id)}>
                  {folder.expanded ? <ChevronDown size={13} /> : <ChevronRight size={13} />}
                </button>
                <button
                  className="tree-row-main"
                  onClick={() => onSelectNav({ type: 'folder', folderId: folder.id })}
                >
                  {folder.expanded ? <FolderOpen size={14} /> : <FolderIcon size={14} />}
                  <span className="nav-item-label">{folder.name}</span>
                  {folder.locked && <Lock size={11} style={{ color: 'var(--meta)', flexShrink: 0 }} />}
                </button>
                <div className="tree-actions">
                  <button className="btn-ghost" style={{ padding: 3 }} title={t(lang, 'newNotebook')} onClick={() => onCreateNotebook(folder.id)}>
                    <Plus size={12} />
                  </button>
                  <button className="btn-ghost" style={{ padding: 3 }} title={folder.locked ? t(lang, 'unlock') : t(lang, 'lock')} onClick={() => onToggleFolderLock(folder.id)}>
                    {folder.locked ? <Unlock size={12} /> : <Lock size={12} />}
                  </button>
                  <button className="btn-ghost" style={{ padding: 3 }} title={t(lang, 'rename')} onClick={() => onRenameFolder(folder.id)}>
                    <Pencil size={12} />
                  </button>
                  <button className="btn-ghost" style={{ padding: 3, color: 'var(--danger)' }} title={t(lang, 'delete')} onClick={() => onDeleteFolder(folder.id)}>
                    <Trash2 size={12} />
                  </button>
                </div>
              </div>
              {folder.expanded && (
                <div className="tree-children">
                  {children.map(renderNotebookRow)}
                </div>
              )}
            </div>
          );
        })}

        {rootNotebooks.map(renderNotebookRow)}
      </div>

      <div className="sidebar-footer">
        <button className="support-btn bmac" onClick={() => openExternalUrl(BMAC_URL)}>
          <Coffee size={15} />
          <span>{t(lang, 'buyMeACoffee')}</span>
        </button>
        <button className="support-btn github" onClick={() => openExternalUrl(GITHUB_ISSUES_URL)}>
          <MessageSquarePlus size={15} />
          <span>{t(lang, 'githubFeedback')}</span>
        </button>
      </div>
    </aside>
  );
};
