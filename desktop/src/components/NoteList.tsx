import React, { useMemo, useState } from 'react';
import {
  Search,
  Pin,
  Trash2,
  RotateCcw,
  Mic,
  PenTool,
  Filter,
  FolderInput,
  X
} from 'lucide-react';
import { LangCode, NavSection, Note, Notebook } from '../types';
import { t } from '../i18n';

interface NoteListProps {
  lang: LangCode;
  nav: NavSection;
  sectionTitle: string;
  notes: Note[];
  notebooks: Notebook[];
  selectedNoteId: string | null;
  searchQuery: string;
  onSearchChange: (q: string) => void;
  onSelectNote: (id: string) => void;
  onTogglePin: (id: string) => void;
  onMoveNote: (id: string, notebookId: string | null) => void;
  onTrashNote: (id: string) => void;
  onRestoreNote: (id: string) => void;
  onPurgeNote: (id: string) => void;
  onEmptyTrash: () => void;
}

function extractTags(text: string): string[] {
  const matches = text.match(/#[\w\u00C0-\u024F\u0400-\u04FF\u0600-\u06FF-]+/g) || [];
  return Array.from(new Set(matches)).slice(0, 4);
}

export const NoteList: React.FC<NoteListProps> = ({
  lang,
  nav,
  sectionTitle,
  notes,
  notebooks,
  selectedNoteId,
  searchQuery,
  onSearchChange,
  onSelectNote,
  onTogglePin,
  onMoveNote,
  onTrashNote,
  onRestoreNote,
  onPurgeNote,
  onEmptyTrash
}) => {
  const [triageActive, setTriageActive] = useState(false);

  const filteredNotes = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    return notes
      .filter((n) => {
        if (!q) return true;
        return (
          n.title.toLowerCase().includes(q) ||
          n.bodyText.toLowerCase().includes(q) ||
          n.bodyHtml.toLowerCase().includes(q)
        );
      })
      .sort((a, b) => {
        if (a.pinned !== b.pinned) return a.pinned ? -1 : 1;
        return b.updatedAt - a.updatedAt;
      });
  }, [notes, searchQuery]);

  const isInbox = nav.type === 'inbox';
  const isTrash = nav.type === 'trash';

  return (
    <section className="notelist-pane">
      <div className="notelist-header">
        <div className="notelist-title-row">
          <h2 className="notelist-title">{sectionTitle}</h2>
          <span className="nav-badge">{t(lang, 'notesCount', { n: filteredNotes.length })}</span>
        </div>

        <div className="search-box">
          <Search size={14} style={{ color: 'var(--meta)', flexShrink: 0 }} />
          <input
            value={searchQuery}
            onChange={(e) => onSearchChange(e.target.value)}
            placeholder={t(lang, 'searchPlaceholder')}
          />
          {searchQuery && (
            <button className="btn-ghost" style={{ padding: 2 }} onClick={() => onSearchChange('')}>
              <X size={13} />
            </button>
          )}
        </div>

        {isInbox && filteredNotes.length > 0 && (
          <button
            className={triageActive ? 'btn-primary' : 'btn-secondary'}
            style={{ width: '100%' }}
            onClick={() => setTriageActive((v) => !v)}
          >
            <Filter size={14} />
            {t(lang, 'triageMode')}
          </button>
        )}

        {isTrash && filteredNotes.length > 0 && (
          <button className="btn-danger" style={{ width: '100%' }} onClick={onEmptyTrash}>
            <Trash2 size={14} />
            {t(lang, 'emptyTrash')}
          </button>
        )}
      </div>

      {isInbox && triageActive && (
        <div style={{ padding: '8px 12px', background: 'var(--lift)', borderBottom: '1px solid var(--line)', fontSize: 11.5, color: 'var(--meta)' }}>
          {t(lang, 'triageHint')}
        </div>
      )}

      <div className="notelist-scroll">
        {filteredNotes.length === 0 ? (
          <div className="empty-state">
            <strong style={{ color: 'var(--text)' }}>{t(lang, 'noNotes')}</strong>
            <span style={{ fontSize: 12 }}>{t(lang, 'noNotesSub')}</span>
          </div>
        ) : (
          filteredNotes.map((note) => {
            const tags = extractTags(`${note.title} ${note.bodyText}`);
            const nb = notebooks.find((b) => b.id === note.notebookId);
            const active = note.id === selectedNoteId;
            return (
              <div
                key={note.id}
                className={`note-card ${active ? 'active' : ''}`}
                onClick={() => onSelectNote(note.id)}
              >
                <div className="note-card-top">
                  <div className="note-card-title">
                    {note.title.trim() || t(lang, 'untitledNote')}
                  </div>
                  {note.pinned && <Pin size={13} style={{ color: 'var(--accent)', flexShrink: 0 }} />}
                </div>

                {note.bodyText.trim() && (
                  <div className="note-card-preview">{note.bodyText.trim()}</div>
                )}

                <div className="note-card-badges">
                  {nb && (
                    <span className="nav-badge" style={{ display: 'inline-flex', alignItems: 'center', gap: 4 }}>
                      <span className="nb-dot" style={{ background: nb.color, width: 6, height: 6 }} />
                      {nb.name}
                    </span>
                  )}
                  {note.strokes.length > 0 && (
                    <span className="nav-badge" title={t(lang, 'modeDraw')}>
                      <PenTool size={10} />
                    </span>
                  )}
                  {note.audios.length > 0 && (
                    <span className="nav-badge" title={t(lang, 'modeAudio')}>
                      <Mic size={10} /> {note.audios.length}
                    </span>
                  )}
                  {tags.map((tg) => (
                    <span key={tg} className="tag-pill">
                      {tg}
                    </span>
                  ))}
                </div>

                <div className="note-card-meta">
                  <span>{new Date(note.updatedAt).toLocaleDateString()}</span>
                  <div className="note-card-actions" onClick={(e) => e.stopPropagation()}>
                    {!isTrash ? (
                      <>
                        <button
                          className="btn-ghost"
                          style={{ padding: 3 }}
                          title={note.pinned ? t(lang, 'unpin') : t(lang, 'pin')}
                          onClick={() => onTogglePin(note.id)}
                        >
                          <Pin size={12} style={{ color: note.pinned ? 'var(--accent)' : undefined }} />
                        </button>
                        <button
                          className="btn-ghost"
                          style={{ padding: 3, color: 'var(--danger)' }}
                          title={t(lang, 'moveToTrash')}
                          onClick={() => onTrashNote(note.id)}
                        >
                          <Trash2 size={12} />
                        </button>
                      </>
                    ) : (
                      <>
                        <button
                          className="btn-ghost"
                          style={{ padding: 3, color: 'var(--accent)' }}
                          title={t(lang, 'restore')}
                          onClick={() => onRestoreNote(note.id)}
                        >
                          <RotateCcw size={12} />
                        </button>
                        <button
                          className="btn-ghost"
                          style={{ padding: 3, color: 'var(--danger)' }}
                          title={t(lang, 'purgeForever')}
                          onClick={() => onPurgeNote(note.id)}
                        >
                          <Trash2 size={12} />
                        </button>
                      </>
                    )}
                  </div>
                </div>

                {isInbox && triageActive && !isTrash && (
                  <div
                    style={{ display: 'flex', gap: 6, marginTop: 4, alignItems: 'center' }}
                    onClick={(e) => e.stopPropagation()}
                  >
                    <FolderInput size={13} style={{ color: 'var(--accent)', flexShrink: 0 }} />
                    <select
                      className="fmt-select"
                      style={{ flex: 1 }}
                      defaultValue=""
                      onChange={(e) => {
                        if (e.target.value) onMoveNote(note.id, e.target.value);
                      }}
                    >
                      <option value="" disabled>
                        {t(lang, 'triageMoveTo')}...
                      </option>
                      {notebooks.map((b) => (
                        <option key={b.id} value={b.id}>
                          {b.name}
                        </option>
                      ))}
                    </select>
                  </div>
                )}
              </div>
            );
          })
        )}
      </div>
    </section>
  );
};
