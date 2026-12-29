import React, { useMemo, useState } from 'react';
import {
  ChevronLeft,
  ChevronRight,
  Plus,
  CheckCircle2,
  Circle,
  Clock,
  MapPin,
  FileText,
  CalendarDays
} from 'lucide-react';
import { AgendaItem, AgendaKind, LangCode, Note } from '../types';
import { getMonthNames, getWeekdayShortNames, t } from '../i18n';
import { todayIso } from '../data/seed';
import { CATEGORY_COLORS, PRIORITY_COLORS } from './AgendaItemModal';

interface AgendaViewProps {
  lang: LangCode;
  items: AgendaItem[];
  notes: Note[];
  onAddNew: (dateIso: string) => void;
  onEditItem: (item: AgendaItem) => void;
  onToggleComplete: (id: string) => void;
  onOpenLinkedNote: (noteId: string) => void;
}

type AgendaFilter = 'all' | AgendaKind | 'high';

function parseIso(iso: string): Date {
  const [y, m, d] = iso.split('-').map(Number);
  return new Date(y, (m || 1) - 1, d || 1);
}

function toIso(d: Date): string {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

function addDays(d: Date, n: number): Date {
  const copy = new Date(d);
  copy.setDate(copy.getDate() + n);
  return copy;
}

function matchesDate(item: AgendaItem, targetIso: string): boolean {
  if (item.date === targetIso) return true;
  if (item.recurrence === 'none') return false;
  if (targetIso < item.date) return false;
  const start = parseIso(item.date);
  const target = parseIso(targetIso);
  if (item.recurrence === 'daily') return true;
  if (item.recurrence === 'weekdays') {
    const dow = target.getDay();
    return dow >= 1 && dow <= 5;
  }
  if (item.recurrence === 'weekly') {
    return target.getDay() === start.getDay();
  }
  if (item.recurrence === 'monthly') {
    return target.getDate() === start.getDate();
  }
  return false;
}

export const AgendaView: React.FC<AgendaViewProps> = ({
  lang,
  items,
  notes,
  onAddNew,
  onEditItem,
  onToggleComplete,
  onOpenLinkedNote
}) => {
  const today = todayIso();
  const [viewMode, setViewMode] = useState<'month' | 'week' | 'day'>('month');
  const [selectedDate, setSelectedDate] = useState<string>(today);
  const [cursorMonth, setCursorMonth] = useState<{ year: number; month: number }>(() => {
    const now = new Date();
    return { year: now.getFullYear(), month: now.getMonth() };
  });
  const [filter, setFilter] = useState<AgendaFilter>('all');

  const months = getMonthNames(lang);
  const weekdays = getWeekdayShortNames(lang);

  const filteredItems = useMemo(() => {
    return items.filter((it) => {
      if (filter === 'all') return true;
      if (filter === 'high') return it.priority === 'high' || it.priority === 'urgent';
      return it.kind === filter;
    });
  }, [items, filter]);

  const itemsForDate = (iso: string) =>
    filteredItems
      .filter((it) => matchesDate(it, iso))
      .sort((a, b) => {
        if (a.allDay !== b.allDay) return a.allDay ? -1 : 1;
        return a.startTime.localeCompare(b.startTime);
      });

  // Month grid (Monday-first, 42 cells)
  const monthCells = useMemo(() => {
    const firstOfMonth = new Date(cursorMonth.year, cursorMonth.month, 1);
    const monOffset = (firstOfMonth.getDay() + 6) % 7;
    const gridStart = addDays(firstOfMonth, -monOffset);
    return Array.from({ length: 42 }, (_, i) => {
      const d = addDays(gridStart, i);
      return {
        iso: toIso(d),
        day: d.getDate(),
        inMonth: d.getMonth() === cursorMonth.month
      };
    });
  }, [cursorMonth]);

  // Week grid (Monday..Sunday containing selectedDate)
  const weekDays = useMemo(() => {
    const sel = parseIso(selectedDate);
    const monOffset = (sel.getDay() + 6) % 7;
    const monday = addDays(sel, -monOffset);
    return Array.from({ length: 7 }, (_, i) => {
      const d = addDays(monday, i);
      return { iso: toIso(d), day: d.getDate(), weekday: weekdays[i] };
    });
  }, [selectedDate, weekdays]);

  const selectedDayItems = itemsForDate(selectedDate);
  const doneCount = selectedDayItems.filter((i) => i.completed).length;
  const progressPct = selectedDayItems.length > 0 ? Math.round((doneCount / selectedDayItems.length) * 100) : 0;

  const shiftPeriod = (dir: -1 | 1) => {
    if (viewMode === 'month') {
      const d = new Date(cursorMonth.year, cursorMonth.month + dir, 1);
      setCursorMonth({ year: d.getFullYear(), month: d.getMonth() });
    } else if (viewMode === 'week') {
      const next = addDays(parseIso(selectedDate), dir * 7);
      setSelectedDate(toIso(next));
      setCursorMonth({ year: next.getFullYear(), month: next.getMonth() });
    } else {
      const next = addDays(parseIso(selectedDate), dir);
      setSelectedDate(toIso(next));
      setCursorMonth({ year: next.getFullYear(), month: next.getMonth() });
    }
  };

  const jumpToday = () => {
    const now = new Date();
    setSelectedDate(today);
    setCursorMonth({ year: now.getFullYear(), month: now.getMonth() });
  };

  const hours = Array.from({ length: 18 }, (_, i) => i + 6); // 06:00..23:00

  const renderItemCard = (it: AgendaItem) => {
    const catColor = CATEGORY_COLORS[it.category];
    const prioColor = PRIORITY_COLORS[it.priority];
    const linked = it.linkedNoteId ? notes.find((n) => n.id === it.linkedNoteId) : null;
    return (
      <div
        key={it.id}
        style={{
          background: 'var(--lift)',
          border: '1px solid var(--line)',
          borderInlineStart: `4px solid ${catColor}`,
          borderRadius: 10,
          padding: '8px 10px',
          display: 'flex',
          flexDirection: 'column',
          gap: 5,
          cursor: 'pointer',
          opacity: it.completed ? 0.62 : 1
        }}
        onClick={() => onEditItem(it)}
      >
        <div style={{ display: 'flex', alignItems: 'center', gap: 7 }}>
          <button
            className="btn-ghost"
            style={{ padding: 0, color: it.completed ? 'var(--accent)' : 'var(--meta)' }}
            onClick={(e) => {
              e.stopPropagation();
              onToggleComplete(it.id);
            }}
          >
            {it.completed ? <CheckCircle2 size={16} /> : <Circle size={16} />}
          </button>
          <span
            style={{
              fontWeight: 700,
              fontSize: 13,
              flex: 1,
              textDecoration: it.completed ? 'line-through' : 'none'
            }}
          >
            {it.title}
          </span>
          <span
            style={{
              width: 8,
              height: 8,
              borderRadius: '50%',
              background: prioColor,
              flexShrink: 0
            }}
          />
        </div>
        <div style={{ display: 'flex', alignItems: 'center', gap: 10, fontSize: 11.5, color: 'var(--meta)', flexWrap: 'wrap' }}>
          {!it.allDay && (
            <span style={{ display: 'inline-flex', alignItems: 'center', gap: 3 }}>
              <Clock size={11} />
              {it.startTime}–{it.endTime}
            </span>
          )}
          {it.location && (
            <span style={{ display: 'inline-flex', alignItems: 'center', gap: 3 }}>
              <MapPin size={11} />
              {it.location}
            </span>
          )}
          {linked && (
            <button
              className="btn-ghost"
              style={{ padding: '1px 6px', fontSize: 11, color: 'var(--accent)' }}
              onClick={(e) => {
                e.stopPropagation();
                onOpenLinkedNote(linked.id);
              }}
            >
              <FileText size={11} />
              {linked.title || t(lang, 'untitledNote')}
            </button>
          )}
        </div>
      </div>
    );
  };

  return (
    <main className="agenda-workspace">
      <div className="agenda-header">
        <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
          <CalendarDays size={22} style={{ color: 'var(--accent)' }} />
          <div>
            <div style={{ fontWeight: 800, fontSize: 17 }}>{t(lang, 'agendaTitle')}</div>
            <div style={{ fontSize: 12, color: 'var(--meta)' }}>
              {months[cursorMonth.month]} {cursorMonth.year} • {t(lang, 'agendaSubtitle')}
            </div>
          </div>
        </div>

        <div style={{ display: 'flex', alignItems: 'center', gap: 8, flexWrap: 'wrap' }}>
          <button className="btn-secondary" onClick={() => shiftPeriod(-1)}>
            <ChevronLeft size={15} />
          </button>
          <button className="btn-secondary" onClick={jumpToday}>
            {t(lang, 'today')}
          </button>
          <button className="btn-secondary" onClick={() => shiftPeriod(1)}>
            <ChevronRight size={15} />
          </button>

          <div className="segmented">
            <button className={viewMode === 'month' ? 'active' : ''} onClick={() => setViewMode('month')}>
              {t(lang, 'viewMonth')}
            </button>
            <button className={viewMode === 'week' ? 'active' : ''} onClick={() => setViewMode('week')}>
              {t(lang, 'viewWeek')}
            </button>
            <button className={viewMode === 'day' ? 'active' : ''} onClick={() => setViewMode('day')}>
              {t(lang, 'viewDay')}
            </button>
          </div>

          <button className="btn-primary" onClick={() => onAddNew(selectedDate)}>
            <Plus size={15} />
            {t(lang, 'newAgendaItem')}
          </button>
        </div>
      </div>

      {/* Filter Chips */}
      <div className="agenda-filters">
        {(
          [
            ['all', t(lang, 'filterAll')],
            ['event', t(lang, 'kindEvent')],
            ['task', t(lang, 'kindTask')],
            ['reminder', t(lang, 'kindReminder')],
            ['habit', t(lang, 'kindHabit')],
            ['deadline', t(lang, 'kindDeadline')],
            ['high', t(lang, 'filterHighPriority')]
          ] as [AgendaFilter, string][]
        ).map(([f, label]) => (
          <button key={f} className={`filter-chip ${filter === f ? 'active' : ''}`} onClick={() => setFilter(f)}>
            {label}
          </button>
        ))}
      </div>

      <div className="agenda-body">
        {/* MONTH VIEW */}
        {viewMode === 'month' && (
          <div className="month-grid-wrap">
            <div className="weekday-row">
              {weekdays.map((w) => (
                <div key={w}>{w}</div>
              ))}
            </div>
            <div className="month-grid">
              {monthCells.map((cell) => {
                const dayItems = itemsForDate(cell.iso);
                const isToday = cell.iso === today;
                const isSelected = cell.iso === selectedDate;
                return (
                  <div
                    key={cell.iso}
                    className={`month-cell ${!cell.inMonth ? 'other-month' : ''} ${isSelected ? 'selected' : ''}`}
                    onClick={() => setSelectedDate(cell.iso)}
                    onDoubleClick={() => onAddNew(cell.iso)}
                  >
                    <div className="month-cell-head">
                      <span className={`day-num-badge ${isToday ? 'today' : ''}`}>{cell.day}</span>
                      <div style={{ display: 'flex', gap: 3 }}>
                        {dayItems.slice(0, 4).map((it) => (
                          <span
                            key={it.id}
                            style={{ width: 6, height: 6, borderRadius: '50%', background: CATEGORY_COLORS[it.category] }}
                          />
                        ))}
                      </div>
                    </div>
                    {dayItems.slice(0, 3).map((it) => (
                      <div
                        key={it.id}
                        className={`agenda-pill ${it.completed ? 'done' : ''}`}
                        style={{ borderInlineStartColor: CATEGORY_COLORS[it.category] }}
                        onClick={(e) => {
                          e.stopPropagation();
                          onEditItem(it);
                        }}
                      >
                        {!it.allDay && <span style={{ color: 'var(--meta)', marginInlineEnd: 4 }}>{it.startTime}</span>}
                        {it.title}
                      </div>
                    ))}
                    {dayItems.length > 3 && (
                      <span style={{ fontSize: 10.5, color: 'var(--meta)' }}>+{dayItems.length - 3}</span>
                    )}
                  </div>
                );
              })}
            </div>
          </div>
        )}

        {/* WEEK VIEW */}
        {viewMode === 'week' && (
          <div className="week-grid">
            {weekDays.map((wd) => {
              const dayItems = itemsForDate(wd.iso);
              const isToday = wd.iso === today;
              return (
                <div key={wd.iso} className={`week-col ${isToday ? 'today' : ''}`} onClick={() => setSelectedDate(wd.iso)}>
                  <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', paddingBottom: 6, borderBottom: '1px solid var(--line)' }}>
                    <span style={{ fontWeight: 700, fontSize: 12, color: 'var(--meta)' }}>{wd.weekday}</span>
                    <span className={`day-num-badge ${isToday ? 'today' : ''}`} style={{ fontWeight: 800 }}>
                      {wd.day}
                    </span>
                  </div>
                  <div style={{ display: 'flex', flexDirection: 'column', gap: 6, flex: 1 }}>
                    {dayItems.map(renderItemCard)}
                  </div>
                  <button className="btn-ghost" style={{ width: '100%', fontSize: 11.5 }} onClick={() => onAddNew(wd.iso)}>
                    <Plus size={12} /> {t(lang, 'add')}
                  </button>
                </div>
              );
            })}
          </div>
        )}

        {/* DAY / TIMELINE VIEW */}
        {viewMode === 'day' && (
          <div className="day-timeline">
            {hours.map((h) => {
              const hh = `${String(h).padStart(2, '0')}:00`;
              const slotItems = selectedDayItems.filter((it) => !it.allDay && Number(it.startTime.split(':')[0]) === h);
              return (
                <div key={h} className="hour-row">
                  <div className="hour-label">{hh}</div>
                  <div className="hour-slot">
                    {slotItems.map(renderItemCard)}
                  </div>
                </div>
              );
            })}
          </div>
        )}

        {/* Right Side Panel: Selected Day Inspector, Progress & All-Day Tasks */}
        <aside className="agenda-side-panel">
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
            <div>
              <div style={{ fontWeight: 800, fontSize: 15 }}>{selectedDate}</div>
              <div style={{ fontSize: 12, color: 'var(--meta)' }}>{t(lang, 'dailyProgress')}</div>
            </div>
            <span style={{ fontWeight: 800, fontSize: 18, color: 'var(--accent)' }}>{progressPct}%</span>
          </div>

          <div className="progress-bar-track">
            <div className="progress-bar-fill" style={{ width: `${progressPct}%` }} />
          </div>
          <div style={{ fontSize: 11.5, color: 'var(--meta)' }}>
            {t(lang, 'completedOf', { done: doneCount, total: selectedDayItems.length })}
          </div>

          <div style={{ fontWeight: 700, fontSize: 12.5, color: 'var(--meta)', borderTop: '1px solid var(--line)', paddingTop: 10 }}>
            {t(lang, 'allDayAndTasks')}
          </div>

          <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
            {selectedDayItems.length === 0 ? (
              <div style={{ fontSize: 12.5, color: 'var(--meta)' }}>{t(lang, 'noAgendaItemsDay')}</div>
            ) : (
              selectedDayItems.map(renderItemCard)
            )}
          </div>

          <button className="btn-primary" style={{ width: '100%' }} onClick={() => onAddNew(selectedDate)}>
            <Plus size={15} />
            {t(lang, 'newAgendaItem')}
          </button>
        </aside>
      </div>
    </main>
  );
};
