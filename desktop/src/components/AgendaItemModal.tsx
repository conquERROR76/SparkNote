import React, { useState } from 'react';
import { X, Plus, Trash2, CheckSquare, Square, ExternalLink } from 'lucide-react';
import {
  AgendaCategory,
  AgendaItem,
  AgendaKind,
  AgendaPriority,
  AgendaRecurrence,
  AgendaSubtask,
  LangCode,
  Note,
  ReminderOffset
} from '../types';
import { t } from '../i18n';
import { uid } from '../data/seed';

interface AgendaItemModalProps {
  lang: LangCode;
  initialItem: AgendaItem | null;
  defaultDate: string;
  defaultLinkedNoteId?: string | null;
  defaultTitle?: string;
  notes: Note[];
  onClose: () => void;
  onSave: (item: AgendaItem) => void;
  onDelete?: (id: string) => void;
  onOpenNote?: (noteId: string) => void;
}

export const CATEGORY_COLORS: Record<AgendaCategory, string> = {
  personal: '#45E0D2',
  work: '#FFDD00',
  study: '#92B7FF',
  health: '#30D158',
  finance: '#FF9F0A',
  other: '#BF5AF2'
};

export const PRIORITY_COLORS: Record<AgendaPriority, string> = {
  low: '#9A9AA6',
  medium: '#45E0D2',
  high: '#FF9F0A',
  urgent: '#FF453A'
};

export const AgendaItemModal: React.FC<AgendaItemModalProps> = ({
  lang,
  initialItem,
  defaultDate,
  defaultLinkedNoteId = null,
  defaultTitle = '',
  notes,
  onClose,
  onSave,
  onDelete,
  onOpenNote
}) => {
  const [title, setTitle] = useState(initialItem?.title ?? defaultTitle);
  const [description, setDescription] = useState(initialItem?.description ?? '');
  const [location, setLocation] = useState(initialItem?.location ?? '');
  const [kind, setKind] = useState<AgendaKind>(initialItem?.kind ?? 'event');
  const [date, setDate] = useState(initialItem?.date ?? defaultDate);
  const [allDay, setAllDay] = useState(initialItem?.allDay ?? false);
  const [startTime, setStartTime] = useState(initialItem?.startTime ?? '09:00');
  const [endTime, setEndTime] = useState(initialItem?.endTime ?? '10:00');
  const [priority, setPriority] = useState<AgendaPriority>(initialItem?.priority ?? 'medium');
  const [category, setCategory] = useState<AgendaCategory>(initialItem?.category ?? 'work');
  const [recurrence, setRecurrence] = useState<AgendaRecurrence>(initialItem?.recurrence ?? 'none');
  const [reminderOffset, setReminderOffset] = useState<ReminderOffset>(initialItem?.reminderOffset ?? '10');
  const [linkedNoteId, setLinkedNoteId] = useState<string | null>(initialItem?.linkedNoteId ?? defaultLinkedNoteId);
  const [subtasks, setSubtasks] = useState<AgendaSubtask[]>(initialItem?.subtasks ?? []);
  const [newSubtask, setNewSubtask] = useState('');

  const addSubtask = () => {
    const txt = newSubtask.trim();
    if (!txt) return;
    setSubtasks((prev) => [...prev, { id: uid('st'), text: txt, done: false }]);
    setNewSubtask('');
  };

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!title.trim()) return;
    const now = Date.now();
    const item: AgendaItem = {
      id: initialItem?.id ?? uid('ag'),
      title: title.trim(),
      description: description.trim(),
      location: location.trim(),
      kind,
      date,
      allDay,
      startTime,
      endTime,
      priority,
      category,
      recurrence,
      subtasks,
      linkedNoteId: linkedNoteId || null,
      reminderOffset,
      completed: initialItem?.completed ?? false,
      createdAt: initialItem?.createdAt ?? now,
      updatedAt: now
    };
    onSave(item);
    onClose();
  };

  const activeNotes = notes.filter((n) => !n.trashed);

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <form className="modal-card" onClick={(e) => e.stopPropagation()} onSubmit={handleSubmit}>
        <div className="modal-header">
          <div style={{ fontWeight: 800, fontSize: 16 }}>
            {initialItem ? t(lang, 'editAgendaItem') : t(lang, 'newAgendaItem')}
          </div>
          <button type="button" className="btn-ghost" onClick={onClose}>
            <X size={18} />
          </button>
        </div>

        <div className="modal-body">
          <div className="form-field">
            <label>{t(lang, 'fieldTitle')} *</label>
            <input
              className="input"
              required
              autoFocus
              value={title}
              onChange={(e) => setTitle(e.target.value)}
            />
          </div>

          <div className="form-grid">
            <div className="form-field">
              <label>{t(lang, 'fieldKind')}</label>
              <select className="input" value={kind} onChange={(e) => setKind(e.target.value as AgendaKind)}>
                <option value="event">{t(lang, 'kindEvent')}</option>
                <option value="task">{t(lang, 'kindTask')}</option>
                <option value="reminder">{t(lang, 'kindReminder')}</option>
                <option value="habit">{t(lang, 'kindHabit')}</option>
                <option value="deadline">{t(lang, 'kindDeadline')}</option>
              </select>
            </div>

            <div className="form-field">
              <label>{t(lang, 'fieldDate')}</label>
              <input className="input" type="date" value={date} onChange={(e) => setDate(e.target.value)} />
            </div>

            <div className="form-field">
              <label>{t(lang, 'fieldPriority')}</label>
              <select className="input" value={priority} onChange={(e) => setPriority(e.target.value as AgendaPriority)}>
                <option value="low">{t(lang, 'prioLow')}</option>
                <option value="medium">{t(lang, 'prioMedium')}</option>
                <option value="high">{t(lang, 'prioHigh')}</option>
                <option value="urgent">{t(lang, 'prioUrgent')}</option>
              </select>
            </div>

            <div className="form-field">
              <label>{t(lang, 'fieldCategory')}</label>
              <select className="input" value={category} onChange={(e) => setCategory(e.target.value as AgendaCategory)}>
                <option value="personal">{t(lang, 'catPersonal')}</option>
                <option value="work">{t(lang, 'catWork')}</option>
                <option value="study">{t(lang, 'catStudy')}</option>
                <option value="health">{t(lang, 'catHealth')}</option>
                <option value="finance">{t(lang, 'catFinance')}</option>
                <option value="other">{t(lang, 'catOther')}</option>
              </select>
            </div>
          </div>

          <div style={{ display: 'flex', alignItems: 'center', gap: 14, flexWrap: 'wrap' }}>
            <label style={{ display: 'inline-flex', alignItems: 'center', gap: 6, fontSize: 13, cursor: 'pointer' }}>
              <input type="checkbox" checked={allDay} onChange={(e) => setAllDay(e.target.checked)} style={{ accentColor: 'var(--accent)' }} />
              {t(lang, 'fieldAllDay')}
            </label>

            {!allDay && (
              <>
                <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
                  <span style={{ fontSize: 12, color: 'var(--meta)' }}>{t(lang, 'fieldStartTime')}</span>
                  <input className="input" type="time" value={startTime} onChange={(e) => setStartTime(e.target.value)} />
                </div>
                <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
                  <span style={{ fontSize: 12, color: 'var(--meta)' }}>{t(lang, 'fieldEndTime')}</span>
                  <input className="input" type="time" value={endTime} onChange={(e) => setEndTime(e.target.value)} />
                </div>
              </>
            )}
          </div>

          <div className="form-grid">
            <div className="form-field">
              <label>{t(lang, 'fieldRecurrence')}</label>
              <select className="input" value={recurrence} onChange={(e) => setRecurrence(e.target.value as AgendaRecurrence)}>
                <option value="none">{t(lang, 'recNone')}</option>
                <option value="daily">{t(lang, 'recDaily')}</option>
                <option value="weekdays">{t(lang, 'recWeekdays')}</option>
                <option value="weekly">{t(lang, 'recWeekly')}</option>
                <option value="monthly">{t(lang, 'recMonthly')}</option>
              </select>
            </div>

            <div className="form-field">
              <label>{t(lang, 'fieldReminder')}</label>
              <select className="input" value={reminderOffset} onChange={(e) => setReminderOffset(e.target.value as ReminderOffset)}>
                <option value="none">{t(lang, 'remNone')}</option>
                <option value="0">{t(lang, 'remAtTime')}</option>
                <option value="10">{t(lang, 'rem10m')}</option>
                <option value="30">{t(lang, 'rem30m')}</option>
                <option value="60">{t(lang, 'rem1h')}</option>
              </select>
            </div>
          </div>

          <div className="form-field">
            <label>{t(lang, 'fieldLocation')}</label>
            <input className="input" value={location} onChange={(e) => setLocation(e.target.value)} />
          </div>

          <div className="form-field">
            <label>{t(lang, 'fieldDescription')}</label>
            <textarea className="input" rows={2} value={description} onChange={(e) => setDescription(e.target.value)} />
          </div>

          <div className="form-field">
            <label>{t(lang, 'fieldLinkedNote')}</label>
            <div style={{ display: 'flex', gap: 8 }}>
              <select
                className="input"
                style={{ flex: 1 }}
                value={linkedNoteId || ''}
                onChange={(e) => setLinkedNoteId(e.target.value || null)}
              >
                <option value="">{t(lang, 'noLinkedNote')}</option>
                {activeNotes.map((n) => (
                  <option key={n.id} value={n.id}>
                    {n.title || t(lang, 'untitledNote')}
                  </option>
                ))}
              </select>
              {linkedNoteId && onOpenNote && (
                <button
                  type="button"
                  className="btn-secondary"
                  onClick={() => {
                    onOpenNote(linkedNoteId);
                    onClose();
                  }}
                >
                  <ExternalLink size={14} />
                  {t(lang, 'openLinkedNote')}
                </button>
              )}
            </div>
          </div>

          {/* Subtasks */}
          <div className="form-field">
            <label>{t(lang, 'subtasks')}</label>
            <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
              {subtasks.map((st) => (
                <div key={st.id} style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                  <button
                    type="button"
                    className="btn-ghost"
                    style={{ padding: 2 }}
                    onClick={() =>
                      setSubtasks((prev) => prev.map((x) => (x.id === st.id ? { ...x, done: !x.done } : x)))
                    }
                  >
                    {st.done ? <CheckSquare size={15} style={{ color: 'var(--accent)' }} /> : <Square size={15} />}
                  </button>
                  <span style={{ flex: 1, textDecoration: st.done ? 'line-through' : 'none', opacity: st.done ? 0.6 : 1 }}>
                    {st.text}
                  </span>
                  <button
                    type="button"
                    className="btn-ghost"
                    style={{ padding: 3, color: 'var(--danger)' }}
                    onClick={() => setSubtasks((prev) => prev.filter((x) => x.id !== st.id))}
                  >
                    <Trash2 size={13} />
                  </button>
                </div>
              ))}
              <div style={{ display: 'flex', gap: 8 }}>
                <input
                  className="input"
                  style={{ flex: 1 }}
                  value={newSubtask}
                  onChange={(e) => setNewSubtask(e.target.value)}
                  placeholder={t(lang, 'addSubtaskPlaceholder')}
                  onKeyDown={(e) => {
                    if (e.key === 'Enter') {
                      e.preventDefault();
                      addSubtask();
                    }
                  }}
                />
                <button type="button" className="btn-secondary" onClick={addSubtask}>
                  <Plus size={14} />
                  {t(lang, 'add')}
                </button>
              </div>
            </div>
          </div>
        </div>

        <div className="modal-footer" style={{ justifyContent: 'space-between' }}>
          <div>
            {initialItem && onDelete && (
              <button
                type="button"
                className="btn-danger"
                onClick={() => {
                  onDelete(initialItem.id);
                  onClose();
                }}
              >
                <Trash2 size={14} />
                {t(lang, 'delete')}
              </button>
            )}
          </div>
          <div style={{ display: 'flex', gap: 8 }}>
            <button type="button" className="btn-secondary" onClick={onClose}>
              {t(lang, 'cancel')}
            </button>
            <button type="submit" className="btn-primary">
              {t(lang, 'save')}
            </button>
          </div>
        </div>
      </form>
    </div>
  );
};
