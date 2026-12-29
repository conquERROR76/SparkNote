export type ThemeId =
  | 'bykyo'
  | 'bykyo_oled'
  | 'oled'
  | 'black'
  | 'white'
  | 'navy'
  | 'red'
  | 'turquoise'
  | 'pink';

export type LangCode =
  | 'tr'
  | 'en'
  | 'ar'
  | 'ru'
  | 'de'
  | 'sl'
  | 'es'
  | 'zh'
  | 'pt'
  | 'pt-BR'
  | 'fr'
  | 'hi';

export type PaperStyle = 'blank' | 'ruled' | 'grid' | 'dot';
export type PaperTone = 'dark' | 'light';
export type FontFamily = 'sans' | 'serif' | 'mono';

export type PenType = 'ballpoint' | 'fountain' | 'highlighter' | 'pencil' | 'dashed' | 'neon';

export interface StrokePoint {
  x: number;
  y: number;
  p?: number;
}

export interface DrawingStroke {
  id: string;
  pen: PenType;
  color: string;
  width: number;
  points: StrokePoint[];
}

export interface AudioMarker {
  id: string;
  timeSec: number;
  label: string;
}

export interface AudioAttachment {
  id: string;
  name: string;
  dataUrl: string;
  durationSec: number;
  createdAt: number;
  markers: AudioMarker[];
}

export interface Note {
  id: string;
  title: string;
  bodyHtml: string;
  bodyText: string;
  notebookId: string | null; // null = Inbox
  pinned: boolean;
  trashed: boolean;
  trashedAt?: number;
  paperStyle: PaperStyle;
  paperTone: PaperTone;
  fontFamily: FontFamily;
  fontSize: number;
  strokes: DrawingStroke[];
  audios: AudioAttachment[];
  createdAt: number;
  updatedAt: number;
}

export interface Folder {
  id: string;
  name: string;
  locked: boolean;
  expanded: boolean;
  createdAt: number;
}

export interface Notebook {
  id: string;
  folderId: string | null;
  name: string;
  color: string;
  locked: boolean;
  createdAt: number;
}

export type AgendaKind = 'event' | 'task' | 'reminder' | 'habit' | 'deadline';
export type AgendaPriority = 'low' | 'medium' | 'high' | 'urgent';
export type AgendaCategory = 'personal' | 'work' | 'study' | 'health' | 'finance' | 'other';
export type AgendaRecurrence = 'none' | 'daily' | 'weekdays' | 'weekly' | 'monthly';
export type ReminderOffset = 'none' | '0' | '10' | '30' | '60';

export interface AgendaSubtask {
  id: string;
  text: string;
  done: boolean;
}

export interface AgendaItem {
  id: string;
  title: string;
  description: string;
  location: string;
  kind: AgendaKind;
  date: string; // YYYY-MM-DD
  allDay: boolean;
  startTime: string; // HH:MM
  endTime: string; // HH:MM
  priority: AgendaPriority;
  category: AgendaCategory;
  recurrence: AgendaRecurrence;
  subtasks: AgendaSubtask[];
  linkedNoteId: string | null;
  reminderOffset: ReminderOffset;
  completed: boolean;
  notifiedKey?: string;
  createdAt: number;
  updatedAt: number;
}

export type NavSection =
  | { type: 'all' }
  | { type: 'inbox' }
  | { type: 'pinned' }
  | { type: 'voice' }
  | { type: 'agenda' }
  | { type: 'trash' }
  | { type: 'notebook'; notebookId: string }
  | { type: 'folder'; folderId: string };

export interface AppSettings {
  theme: ThemeId;
  lang: LangCode;
  defaultPaperStyle: PaperStyle;
  defaultPaperTone: PaperTone;
  defaultFontFamily: FontFamily;
  defaultFontSize: number;
}

export interface AppState {
  version: number;
  notes: Note[];
  folders: Folder[];
  notebooks: Notebook[];
  agenda: AgendaItem[];
  settings: AppSettings;
}

export interface SparkDesktopBridge {
  isElectron: true;
  loadVault: () => Promise<{ ok: boolean; data?: string | null; error?: string }>;
  saveVault: (json: string) => Promise<{ ok: boolean; error?: string }>;
  exportSpark: (payload: { json: string; passphrase: string; defaultName?: string }) => Promise<{ ok: boolean; filePath?: string; canceled?: boolean; error?: string }>;
  importSpark: (payload: { passphrase: string }) => Promise<{ ok: boolean; data?: string; filePath?: string; canceled?: boolean; error?: string }>;
  saveTextFile: (payload: { content: string; defaultName: string; ext: string; filterName: string }) => Promise<{ ok: boolean; filePath?: string; canceled?: boolean; error?: string }>;
  savePngFile: (payload: { dataUrl: string; defaultName: string }) => Promise<{ ok: boolean; filePath?: string; canceled?: boolean; error?: string }>;
  exportPdf: (payload: { html: string; defaultName: string }) => Promise<{ ok: boolean; filePath?: string; canceled?: boolean; error?: string }>;
  openExternal: (url: string) => Promise<{ ok: boolean }>;
  notify: (payload: { title: string; body: string }) => Promise<{ ok: boolean }>;
  getAppInfo: () => Promise<{ version: string; platform: string; userData: string }>;
}

declare global {
  interface Window {
    sparkDesktop?: SparkDesktopBridge;
  }
}
