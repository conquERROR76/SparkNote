import React, { useEffect, useMemo, useRef, useState } from 'react';
import { AgendaItem, AppState, LangCode, NavSection, Note, ThemeId } from './types';
import { applyThemeToDom } from './themes';
import { isRtl, t } from './i18n';
import { createInitialState, todayIso, uid } from './data/seed';
import { loadAppState, saveAppState, showDesktopNotification } from './storage/persistence';
import { NoteTemplate } from './data/templates';
import { Sidebar } from './components/Sidebar';
import { NoteList } from './components/NoteList';
import { NoteEditor } from './components/NoteEditor';
import { AgendaView } from './components/AgendaView';
import { AgendaItemModal } from './components/AgendaItemModal';
import { TemplatesModal } from './components/TemplatesModal';
import { SettingsModal } from './components/SettingsModal';

const NOTEBOOK_COLORS = ['#FFDD00', '#45E0D2', '#92B7FF', '#FF8FC8', '#30D158', '#FF9F0A'];

export const App: React.FC = () => {
  const [state, setState] = useState<AppState>(() => createInitialState());
  const [loaded, setLoaded] = useState(false);
  const [nav, setNav] = useState<NavSection>({ type: 'all' });
  const [selectedNoteId, setSelectedNoteId] = useState<string | null>(null);
  const [searchQuery, setSearchQuery] = useState('');
  const [showTemplates, setShowTemplates] = useState(false);
  const [showSettings, setShowSettings] = useState(false);
  const [agendaModal, setAgendaModal] = useState<{
    item: AgendaItem | null;
    defaultDate: string;
    linkedNoteId?: string | null;
    defaultTitle?: string;
  } | null>(null);
  const [toast, setToast] = useState<string | null>(null);

  const saveTimerRef = useRef<number | null>(null);
  const notifiedSetRef = useRef<Set<string>>(new Set());

  const lang = state.settings.lang;

  const showToast = (msg: string) => {
    setToast(msg);
    window.setTimeout(() => setToast((cur) => (cur === msg ? null : cur)), 2600);
  };

  // Initial load from Electron encrypted vault or localStorage
  useEffect(() => {
    loadAppState().then((s) => {
      setState(s);
      const firstNote = s.notes.find((n) => !n.trashed);
      setSelectedNoteId(firstNote?.id ?? null);
      setLoaded(true);
    });
  }, []);

  // Apply Theme & RTL/Dir
  useEffect(() => {
    applyThemeToDom(state.settings.theme);
    document.documentElement.dir = isRtl(state.settings.lang) ? 'rtl' : 'ltr';
    document.documentElement.lang = state.settings.lang;
  }, [state.settings.theme, state.settings.lang]);

  // Debounced auto-save
  useEffect(() => {
    if (!loaded) return;
    if (saveTimerRef.current) window.clearTimeout(saveTimerRef.current);
    saveTimerRef.current = window.setTimeout(() => {
      saveAppState(state);
    }, 350);
    return () => {
      if (saveTimerRef.current) window.clearTimeout(saveTimerRef.current);
    };
  }, [state, loaded]);

  // Agenda reminder desktop notification ticker (checks every 30s)
  useEffect(() => {
    const checkReminders = () => {
      const now = new Date();
      const today = todayIso();
      const nowMin = now.getHours() * 60 + now.getMinutes();

      state.agenda.forEach((item) => {
        if (item.completed || item.allDay || item.reminderOffset === 'none') return;
        if (item.date !== today) return;
        const [hh, mm] = item.startTime.split(':').map(Number);
        const startMin = (hh || 0) * 60 + (mm || 0);
        const offset = Number(item.reminderOffset);
        const triggerMin = startMin - offset;
        const key = `${item.id}_${today}_${triggerMin}`;
        if (nowMin >= triggerMin && nowMin <= triggerMin + 1 && !notifiedSetRef.current.has(key)) {
          notifiedSetRef.current.add(key);
          showDesktopNotification(`SparkNote • ${item.title}`, `${item.startTime} — ${item.description || t(lang, 'navAgenda')}`);
        }
      });
    };
    const id = window.setInterval(checkReminders, 30_000);
    checkReminders();
    return () => window.clearInterval(id);
  }, [state.agenda, lang]);

  // Filtered notes for current nav section
  const visibleNotes = useMemo(() => {
    const active = state.notes.filter((n) => !n.trashed);
    switch (nav.type) {
      case 'all':
        return active;
      case 'inbox':
        return active.filter((n) => !n.notebookId);
      case 'pinned':
        return active.filter((n) => n.pinned);
      case 'voice':
        return active.filter((n) => n.audios.length > 0);
      case 'trash':
        return state.notes.filter((n) => n.trashed);
      case 'notebook':
        return active.filter((n) => n.notebookId === nav.notebookId);
      case 'folder': {
        const nbIds = new Set(state.notebooks.filter((b) => b.folderId === nav.folderId).map((b) => b.id));
        return active.filter((n) => n.notebookId && nbIds.has(n.notebookId));
      }
      default:
        return active;
    }
  }, [state.notes, state.notebooks, nav]);

  const sectionTitle = useMemo(() => {
    switch (nav.type) {
      case 'all': return t(lang, 'navAllNotes');
      case 'inbox': return t(lang, 'navInbox');
      case 'pinned': return t(lang, 'navPinned');
      case 'voice': return t(lang, 'navVoice');
      case 'agenda': return t(lang, 'navAgenda');
      case 'trash': return t(lang, 'navTrash');
      case 'notebook': return state.notebooks.find((b) => b.id === nav.notebookId)?.name || t(lang, 'navAllNotes');
      case 'folder': return state.folders.find((f) => f.id === nav.folderId)?.name || t(lang, 'navAllNotes');
    }
  }, [nav, lang, state.notebooks, state.folders]);

  const selectedNote = useMemo(
    () => state.notes.find((n) => n.id === selectedNoteId) ?? visibleNotes[0] ?? null,
    [state.notes, selectedNoteId, visibleNotes]
  );

  const createNote = (overrides?: Partial<Note>) => {
    const now = Date.now();
    const targetNb = nav.type === 'notebook' ? nav.notebookId : null;
    const note: Note = {
      id: uid('note'),
      title: '',
      bodyHtml: '',
      bodyText: '',
      notebookId: targetNb,
      pinned: nav.type === 'pinned',
      trashed: false,
      paperStyle: state.settings.defaultPaperStyle,
      paperTone: state.settings.defaultPaperTone,
      fontFamily: state.settings.defaultFontFamily,
      fontSize: state.settings.defaultFontSize,
      strokes: [],
      audios: [],
      createdAt: now,
      updatedAt: now,
      ...overrides
    };
    setState((s) => ({ ...s, notes: [note, ...s.notes] }));
    setSelectedNoteId(note.id);
    if (nav.type === 'agenda' || nav.type === 'trash') {
      setNav({ type: 'all' });
    }
  };

  const handlePickTemplate = (tpl: NoteTemplate) => {
    const { title, bodyHtml } = tpl.buildContent(lang);
    const tmp = document.createElement('div');
    tmp.innerHTML = bodyHtml;
    createNote({ title, bodyHtml, bodyText: tmp.innerText || '' });
  };

  const updateNote = (id: string, patch: Partial<Note>) => {
    setState((s) => ({
      ...s,
      notes: s.notes.map((n) => (n.id === id ? { ...n, ...patch } : n))
    }));
  };

  const handleCreateFolder = () => {
    const name = window.prompt(t(lang, 'folderNamePrompt'));
    if (!name || !name.trim()) return;
    setState((s) => ({
      ...s,
      folders: [...s.folders, { id: uid('fld'), name: name.trim(), locked: false, expanded: true, createdAt: Date.now() }]
    }));
  };

  const handleRenameFolder = (id: string) => {
    const f = state.folders.find((x) => x.id === id);
    if (!f) return;
    if (f.locked) { showToast(t(lang, 'lockedNotice')); return; }
    const name = window.prompt(t(lang, 'folderNamePrompt'), f.name);
    if (!name || !name.trim()) return;
    setState((s) => ({ ...s, folders: s.folders.map((x) => (x.id === id ? { ...x, name: name.trim() } : x)) }));
  };

  const handleDeleteFolder = (id: string) => {
    const f = state.folders.find((x) => x.id === id);
    if (!f) return;
    if (f.locked) { showToast(t(lang, 'lockedNotice')); return; }
    setState((s) => ({
      ...s,
      folders: s.folders.filter((x) => x.id !== id),
      notebooks: s.notebooks.map((nb) => (nb.folderId === id ? { ...nb, folderId: null } : nb))
    }));
  };

  const handleCreateNotebook = (folderId: string | null) => {
    const name = window.prompt(t(lang, 'notebookNamePrompt'));
    if (!name || !name.trim()) return;
    const color = NOTEBOOK_COLORS[state.notebooks.length % NOTEBOOK_COLORS.length];
    const nb = { id: uid('nb'), folderId, name: name.trim(), color, locked: false, createdAt: Date.now() };
    setState((s) => ({ ...s, notebooks: [...s.notebooks, nb] }));
    setNav({ type: 'notebook', notebookId: nb.id });
  };

  const handleRenameNotebook = (id: string) => {
    const nb = state.notebooks.find((x) => x.id === id);
    if (!nb) return;
    if (nb.locked) { showToast(t(lang, 'lockedNotice')); return; }
    const name = window.prompt(t(lang, 'notebookNamePrompt'), nb.name);
    if (!name || !name.trim()) return;
    setState((s) => ({ ...s, notebooks: s.notebooks.map((x) => (x.id === id ? { ...x, name: name.trim() } : x)) }));
  };

  const handleDeleteNotebook = (id: string) => {
    const nb = state.notebooks.find((x) => x.id === id);
    if (!nb) return;
    if (nb.locked) { showToast(t(lang, 'lockedNotice')); return; }
    setState((s) => ({
      ...s,
      notebooks: s.notebooks.filter((x) => x.id !== id),
      notes: s.notes.map((n) => (n.notebookId === id ? { ...n, notebookId: null } : n))
    }));
    if (nav.type === 'notebook' && nav.notebookId === id) setNav({ type: 'all' });
  };

  const agendaTodayCount = useMemo(() => {
    const today = todayIso();
    return state.agenda.filter((a) => !a.completed && a.date === today).length;
  }, [state.agenda]);

  const handleSaveAgendaItem = (item: AgendaItem) => {
    setState((s) => {
      const exists = s.agenda.some((a) => a.id === item.id);
      return {
        ...s,
        agenda: exists ? s.agenda.map((a) => (a.id === item.id ? item : a)) : [item, ...s.agenda]
      };
    });
    showToast(t(lang, 'scheduledToast'));
  };

  return (
    <div className="app-shell">
      <Sidebar
        lang={lang}
        nav={nav}
        onSelectNav={setNav}
        notes={state.notes}
        folders={state.folders}
        notebooks={state.notebooks}
        agendaTodayCount={agendaTodayCount}
        onCreateNote={() => createNote()}
        onOpenTemplates={() => setShowTemplates(true)}
        onOpenSettings={() => setShowSettings(true)}
        onCreateFolder={handleCreateFolder}
        onRenameFolder={handleRenameFolder}
        onDeleteFolder={handleDeleteFolder}
        onToggleFolderLock={(id) =>
          setState((s) => ({ ...s, folders: s.folders.map((f) => (f.id === id ? { ...f, locked: !f.locked } : f)) }))
        }
        onToggleFolderExpand={(id) =>
          setState((s) => ({ ...s, folders: s.folders.map((f) => (f.id === id ? { ...f, expanded: !f.expanded } : f)) }))
        }
        onCreateNotebook={handleCreateNotebook}
        onRenameNotebook={handleRenameNotebook}
        onDeleteNotebook={handleDeleteNotebook}
        onToggleNotebookLock={(id) =>
          setState((s) => ({ ...s, notebooks: s.notebooks.map((b) => (b.id === id ? { ...b, locked: !b.locked } : b)) }))
        }
      />

      {nav.type === 'agenda' ? (
        <AgendaView
          lang={lang}
          items={state.agenda}
          notes={state.notes}
          onAddNew={(dateIso) => setAgendaModal({ item: null, defaultDate: dateIso })}
          onEditItem={(item) => setAgendaModal({ item, defaultDate: item.date })}
          onToggleComplete={(id) =>
            setState((s) => ({
              ...s,
              agenda: s.agenda.map((a) => (a.id === id ? { ...a, completed: !a.completed, updatedAt: Date.now() } : a))
            }))
          }
          onOpenLinkedNote={(noteId) => {
            setNav({ type: 'all' });
            setSelectedNoteId(noteId);
          }}
        />
      ) : (
        <>
          <NoteList
            lang={lang}
            nav={nav}
            sectionTitle={sectionTitle}
            notes={visibleNotes}
            notebooks={state.notebooks}
            selectedNoteId={selectedNote?.id ?? null}
            searchQuery={searchQuery}
            onSearchChange={setSearchQuery}
            onSelectNote={setSelectedNoteId}
            onTogglePin={(id) => {
              const target = state.notes.find((n) => n.id === id);
              if (target) updateNote(id, { pinned: !target.pinned });
            }}
            onMoveNote={(id, notebookId) => updateNote(id, { notebookId })}
            onTrashNote={(id) => updateNote(id, { trashed: true, trashedAt: Date.now() })}
            onRestoreNote={(id) => updateNote(id, { trashed: false, trashedAt: undefined })}
            onPurgeNote={(id) => setState((s) => ({ ...s, notes: s.notes.filter((n) => n.id !== id) }))}
            onEmptyTrash={() => setState((s) => ({ ...s, notes: s.notes.filter((n) => !n.trashed) }))}
          />

          <NoteEditor
            lang={lang}
            note={selectedNote}
            notebooks={state.notebooks}
            onUpdateNote={(patch) => {
              if (selectedNote) updateNote(selectedNote.id, patch);
            }}
            onScheduleToAgenda={(note) =>
              setAgendaModal({
                item: null,
                defaultDate: todayIso(),
                linkedNoteId: note.id,
                defaultTitle: note.title || t(lang, 'untitledNote')
              })
            }
            onOpenTemplates={() => setShowTemplates(true)}
            onOpenBackupSettings={() => setShowSettings(true)}
            onToast={showToast}
          />
        </>
      )}

      {showTemplates && (
        <TemplatesModal lang={lang} onClose={() => setShowTemplates(false)} onPickTemplate={handlePickTemplate} />
      )}

      {showSettings && (
        <SettingsModal
          state={state}
          onClose={() => setShowSettings(false)}
          onSelectTheme={(theme: ThemeId) => setState((s) => ({ ...s, settings: { ...s.settings, theme } }))}
          onSelectLang={(nextLang: LangCode) => setState((s) => ({ ...s, settings: { ...s.settings, lang: nextLang } }))}
          onRestoreState={(next) => {
            setState(next);
            setSelectedNoteId(next.notes.find((n) => !n.trashed)?.id ?? null);
          }}
        />
      )}

      {agendaModal && (
        <AgendaItemModal
          lang={lang}
          initialItem={agendaModal.item}
          defaultDate={agendaModal.defaultDate}
          defaultLinkedNoteId={agendaModal.linkedNoteId}
          defaultTitle={agendaModal.defaultTitle}
          notes={state.notes}
          onClose={() => setAgendaModal(null)}
          onSave={handleSaveAgendaItem}
          onDelete={(id) => setState((s) => ({ ...s, agenda: s.agenda.filter((a) => a.id !== id) }))}
          onOpenNote={(noteId) => {
            setNav({ type: 'all' });
            setSelectedNoteId(noteId);
          }}
        />
      )}

      {toast && <div className="toast">{toast}</div>}
    </div>
  );
};

export default App;
