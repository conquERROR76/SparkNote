import React, { useEffect, useRef, useState } from 'react';
import {
  FileEdit,
  PenTool,
  Mic,
  CalendarPlus,
  Download,
  Sun,
  Moon,
  Bold,
  Italic,
  Underline,
  Strikethrough,
  Highlighter,
  Quote,
  Code,
  CheckSquare,
  List,
  AlignLeft,
  AlignCenter,
  AlignRight,
  Printer,
  FileCode2,
  FileText,
  FileDown,
  ShieldCheck,
  LayoutTemplate
} from 'lucide-react';
import { FontFamily, LangCode, Note, Notebook, PaperStyle } from '../types';
import { t } from '../i18n';
import { DrawingCanvas } from './DrawingCanvas';
import { AudioRecorder } from './AudioRecorder';
import { exportNoteHtml, exportNoteMarkdown, exportNotePdf } from '../storage/persistence';

interface NoteEditorProps {
  lang: LangCode;
  note: Note | null;
  notebooks: Notebook[];
  onUpdateNote: (patch: Partial<Note>) => void;
  onScheduleToAgenda: (note: Note) => void;
  onOpenTemplates: () => void;
  onOpenBackupSettings: () => void;
  onToast: (msg: string) => void;
}

export const NoteEditor: React.FC<NoteEditorProps> = ({
  lang,
  note,
  notebooks,
  onUpdateNote,
  onScheduleToAgenda,
  onOpenTemplates,
  onOpenBackupSettings,
  onToast
}) => {
  const [mode, setMode] = useState<'write' | 'draw' | 'audio'>('write');
  const [exportOpen, setExportOpen] = useState(false);
  const editorRef = useRef<HTMLDivElement | null>(null);
  const lastNoteIdRef = useRef<string | null>(null);

  useEffect(() => {
    if (!note) return;
    if (editorRef.current && lastNoteIdRef.current !== note.id) {
      editorRef.current.innerHTML = note.bodyHtml;
      lastNoteIdRef.current = note.id;
    }
  }, [note?.id, mode]);

  if (!note) {
    return (
      <main className="editor-pane">
        <div className="empty-state">
          <FileEdit size={42} style={{ color: 'var(--accent)', opacity: 0.7 }} />
          <strong style={{ color: 'var(--text)', fontSize: 16 }}>{t(lang, 'noNotes')}</strong>
          <span>{t(lang, 'noNotesSub')}</span>
          <button className="btn-secondary" style={{ marginTop: 8 }} onClick={onOpenTemplates}>
            <LayoutTemplate size={15} />
            {t(lang, 'templates')}
          </button>
        </div>
      </main>
    );
  }

  const syncFromDom = () => {
    if (!editorRef.current) return;
    const html = editorRef.current.innerHTML;
    const text = editorRef.current.innerText || '';
    onUpdateNote({ bodyHtml: html, bodyText: text, updatedAt: Date.now() });
  };

  const exec = (cmd: string, value?: string) => {
    editorRef.current?.focus();
    document.execCommand(cmd, false, value);
    syncFromDom();
  };

  const insertHtml = (snippet: string) => {
    editorRef.current?.focus();
    document.execCommand('insertHTML', false, snippet);
    syncFromDom();
  };

  const wordCount = note.bodyText.trim() ? note.bodyText.trim().split(/\s+/).length : 0;

  const fontCss =
    note.fontFamily === 'serif'
      ? "Georgia, 'Times New Roman', serif"
      : note.fontFamily === 'mono'
        ? "'Cascadia Code', 'Fira Code', Consolas, monospace"
        : "'Inter', -apple-system, BlinkMacSystemFont, 'Segoe UI', sans-serif";

  return (
    <main className="editor-pane">
      {/* Top Bar */}
      <div className="editor-topbar">
        <div className="segmented">
          <button className={mode === 'write' ? 'active' : ''} onClick={() => setMode('write')}>
            <FileEdit size={13} />
            {t(lang, 'modeWrite')}
          </button>
          <button className={mode === 'draw' ? 'active' : ''} onClick={() => setMode('draw')}>
            <PenTool size={13} />
            {t(lang, 'modeDraw')}
            {note.strokes.length > 0 && ` (${note.strokes.length})`}
          </button>
          <button className={mode === 'audio' ? 'active' : ''} onClick={() => setMode('audio')}>
            <Mic size={13} />
            {t(lang, 'modeAudio')}
            {note.audios.length > 0 && ` (${note.audios.length})`}
          </button>
        </div>

        <div style={{ display: 'flex', alignItems: 'center', gap: 6, flexWrap: 'wrap' }}>
          <select
            className="fmt-select"
            value={note.notebookId || ''}
            onChange={(e) => onUpdateNote({ notebookId: e.target.value || null, updatedAt: Date.now() })}
            title={t(lang, 'moveToNotebook')}
          >
            <option value="">{t(lang, 'unfiled')}</option>
            {notebooks.map((nb) => (
              <option key={nb.id} value={nb.id}>
                {nb.name}
              </option>
            ))}
          </select>

          <select
            className="fmt-select"
            value={note.paperStyle}
            onChange={(e) => onUpdateNote({ paperStyle: e.target.value as PaperStyle })}
            title={t(lang, 'paperStyle')}
          >
            <option value="blank">{t(lang, 'paperBlank')}</option>
            <option value="ruled">{t(lang, 'paperRuled')}</option>
            <option value="grid">{t(lang, 'paperGrid')}</option>
            <option value="dot">{t(lang, 'paperDot')}</option>
          </select>

          <button
            className="btn-secondary"
            style={{ padding: '5px 9px' }}
            onClick={() => onUpdateNote({ paperTone: note.paperTone === 'dark' ? 'light' : 'dark' })}
            title={note.paperTone === 'dark' ? t(lang, 'paperLight') : t(lang, 'paperDark')}
          >
            {note.paperTone === 'dark' ? <Sun size={14} /> : <Moon size={14} />}
          </button>

          <button className="btn-secondary" onClick={() => onScheduleToAgenda(note)}>
            <CalendarPlus size={14} style={{ color: 'var(--accent)' }} />
            {t(lang, 'scheduleToAgenda')}
          </button>

          <div className="dropdown-wrap">
            <button className="btn-secondary" onClick={() => setExportOpen((o) => !o)}>
              <Download size={14} />
              {t(lang, 'exportMenu')}
            </button>
            {exportOpen && (
              <div className="dropdown-menu" onMouseLeave={() => setExportOpen(false)}>
                <button
                  className="dropdown-item"
                  onClick={async () => {
                    setExportOpen(false);
                    if (await exportNoteMarkdown(note)) onToast(t(lang, 'exportedToast'));
                  }}
                >
                  <FileText size={14} />
                  {t(lang, 'exportMarkdown')}
                </button>
                <button
                  className="dropdown-item"
                  onClick={async () => {
                    setExportOpen(false);
                    if (await exportNoteHtml(note)) onToast(t(lang, 'exportedToast'));
                  }}
                >
                  <FileCode2 size={14} />
                  {t(lang, 'exportHtml')}
                </button>
                <button
                  className="dropdown-item"
                  onClick={async () => {
                    setExportOpen(false);
                    if (await exportNotePdf(note)) onToast(t(lang, 'exportedToast'));
                  }}
                >
                  <FileDown size={14} />
                  {t(lang, 'exportPdf')}
                </button>
                <button
                  className="dropdown-item"
                  onClick={() => {
                    setExportOpen(false);
                    window.print();
                  }}
                >
                  <Printer size={14} />
                  {t(lang, 'printNote')}
                </button>
                <button
                  className="dropdown-item"
                  onClick={() => {
                    setExportOpen(false);
                    onOpenBackupSettings();
                  }}
                >
                  <ShieldCheck size={14} style={{ color: 'var(--accent)' }} />
                  {t(lang, 'exportSpark')}
                </button>
              </div>
            )}
          </div>
        </div>
      </div>

      {/* Write Mode */}
      {mode === 'write' && (
        <>
          <div className="format-bar">
            <button className="fmt-btn" title={t(lang, 'fmtH1')} onClick={() => exec('formatBlock', 'H1')}>H1</button>
            <button className="fmt-btn" title={t(lang, 'fmtH2')} onClick={() => exec('formatBlock', 'H2')}>H2</button>
            <button className="fmt-btn" title={t(lang, 'fmtH3')} onClick={() => exec('formatBlock', 'H3')}>H3</button>
            <div className="fmt-sep" />
            <button className="fmt-btn" title={t(lang, 'fmtBold')} onClick={() => exec('bold')}><Bold size={14} /></button>
            <button className="fmt-btn" title={t(lang, 'fmtItalic')} onClick={() => exec('italic')}><Italic size={14} /></button>
            <button className="fmt-btn" title={t(lang, 'fmtUnderline')} onClick={() => exec('underline')}><Underline size={14} /></button>
            <button className="fmt-btn" title={t(lang, 'fmtStrike')} onClick={() => exec('strikeThrough')}><Strikethrough size={14} /></button>
            <button
              className="fmt-btn"
              title={t(lang, 'fmtHighlight')}
              onClick={() => insertHtml(`<mark>${window.getSelection()?.toString() || 'highlight'}</mark>`)}
            >
              <Highlighter size={14} />
            </button>
            <div className="fmt-sep" />
            <button className="fmt-btn" title={t(lang, 'fmtQuote')} onClick={() => exec('formatBlock', 'BLOCKQUOTE')}><Quote size={14} /></button>
            <button
              className="fmt-btn"
              title={t(lang, 'fmtCode')}
              onClick={() => insertHtml(`<code>${window.getSelection()?.toString() || 'code'}</code>`)}
            >
              <Code size={14} />
            </button>
            <button
              className="fmt-btn"
              title={t(lang, 'fmtChecklist')}
              onClick={() => insertHtml('<p>☐ </p>')}
            >
              <CheckSquare size={14} />
            </button>
            <button className="fmt-btn" title={t(lang, 'fmtBulletList')} onClick={() => exec('insertUnorderedList')}><List size={14} /></button>
            <div className="fmt-sep" />
            <button className="fmt-btn" title={t(lang, 'fmtAlignLeft')} onClick={() => exec('justifyLeft')}><AlignLeft size={14} /></button>
            <button className="fmt-btn" title={t(lang, 'fmtAlignCenter')} onClick={() => exec('justifyCenter')}><AlignCenter size={14} /></button>
            <button className="fmt-btn" title={t(lang, 'fmtAlignRight')} onClick={() => exec('justifyRight')}><AlignRight size={14} /></button>
            <div className="fmt-sep" />
            <select
              className="fmt-select"
              value={note.fontFamily}
              onChange={(e) => onUpdateNote({ fontFamily: e.target.value as FontFamily })}
            >
              <option value="sans">{t(lang, 'fontSans')}</option>
              <option value="serif">{t(lang, 'fontSerif')}</option>
              <option value="mono">{t(lang, 'fontMono')}</option>
            </select>
            <select
              className="fmt-select"
              value={note.fontSize}
              onChange={(e) => onUpdateNote({ fontSize: Number(e.target.value) })}
            >
              {[13, 14, 15, 16, 18, 20, 22, 24].map((sz) => (
                <option key={sz} value={sz}>
                  {sz}px
                </option>
              ))}
            </select>
          </div>

          <div className="editor-canvas-wrap">
            <div
              className={`paper-sheet tone-${note.paperTone} style-${note.paperStyle}`}
              style={{ fontFamily: fontCss, fontSize: `${note.fontSize}px` }}
            >
              <input
                className="paper-title-input"
                value={note.title}
                onChange={(e) => onUpdateNote({ title: e.target.value, updatedAt: Date.now() })}
                placeholder={t(lang, 'noteTitlePlaceholder')}
              />
              <div
                ref={editorRef}
                className="paper-body-editor"
                contentEditable
                suppressContentEditableWarning
                data-placeholder={t(lang, 'noteBodyPlaceholder')}
                onInput={syncFromDom}
                onClick={(e) => {
                  // Toggle ☐ <-> ☑ when user clicks near a checkbox glyph
                  const sel = window.getSelection();
                  if (sel && sel.anchorNode && sel.anchorNode.nodeType === Node.TEXT_NODE) {
                    const txt = sel.anchorNode.textContent || '';
                    if (txt.startsWith('☐ ') && sel.anchorOffset <= 2) {
                      sel.anchorNode.textContent = txt.replace(/^☐ /, '☑ ');
                      syncFromDom();
                    } else if (txt.startsWith('☑ ') && sel.anchorOffset <= 2) {
                      sel.anchorNode.textContent = txt.replace(/^☑ /, '☐ ');
                      syncFromDom();
                    }
                  }
                  void e;
                }}
              />
            </div>
          </div>
        </>
      )}

      {/* Draw Mode */}
      {mode === 'draw' && (
        <DrawingCanvas
          lang={lang}
          noteTitle={note.title}
          strokes={note.strokes}
          paperStyle={note.paperStyle}
          paperTone={note.paperTone}
          onChangeStrokes={(strokes) => onUpdateNote({ strokes, updatedAt: Date.now() })}
          onExported={() => onToast(t(lang, 'exportedToast'))}
        />
      )}

      {/* Audio Mode */}
      {mode === 'audio' && (
        <AudioRecorder
          lang={lang}
          audios={note.audios}
          onChangeAudios={(audios) => onUpdateNote({ audios, updatedAt: Date.now() })}
        />
      )}

      <div className="editor-statusbar">
        <span>{t(lang, 'wordsCount', { n: wordCount })}</span>
        <span>{t(lang, 'savedLocally')} • {new Date(note.updatedAt).toLocaleTimeString()}</span>
      </div>
    </main>
  );
};
