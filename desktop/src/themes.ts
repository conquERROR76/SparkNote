import { ThemeId } from './types';

export interface ThemePalette {
  id: ThemeId;
  background: string;
  card: string;
  lift: string;
  line: string;
  text: string;
  meta: string;
  accent: string;
  onAccent: string;
  danger: string;
  warning: string;
  light: boolean;
}

// Exact match with app/src/main/java/com/bykyo/sparknote/Theme.kt
export const THEMES: ThemePalette[] = [
  {
    id: 'bykyo',
    background: '#0D0D0F',
    card: '#18181D',
    lift: '#222229',
    line: '#2C2C35',
    text: '#F5F5F7',
    meta: '#9A9AA6',
    accent: '#FFDD00',
    onAccent: '#0D0D0F',
    danger: '#FF453A',
    warning: '#FFD60A',
    light: false
  },
  {
    id: 'bykyo_oled',
    background: '#000000',
    card: '#0F0F12',
    lift: '#1B1B21',
    line: '#2A2A32',
    text: '#F5F5F7',
    meta: '#9A9AA6',
    accent: '#FFDD00',
    onAccent: '#0D0D0F',
    danger: '#FF453A',
    warning: '#FFD60A',
    light: false
  },
  {
    id: 'oled',
    background: '#000000',
    card: '#0C0C0C',
    lift: '#1C1C1C',
    line: '#303030',
    text: '#CFCFD3',
    meta: '#96969B',
    accent: '#FFFFFF',
    onAccent: '#000000',
    danger: '#FF453A',
    warning: '#FFD60A',
    light: false
  },
  {
    id: 'black',
    background: '#121212',
    card: '#1D1D1D',
    lift: '#292929',
    line: '#393939',
    text: '#ECECEC',
    meta: '#A6A6A6',
    accent: '#9CC3FF',
    onAccent: '#0B1A2E',
    danger: '#FF453A',
    warning: '#FFD60A',
    light: false
  },
  {
    id: 'white',
    background: '#FFFFFF',
    card: '#F3F3F6',
    lift: '#E6E6EB',
    line: '#D0D0D8',
    text: '#17171B',
    meta: '#5C5C68',
    accent: '#B45309',
    onAccent: '#FFFFFF',
    danger: '#C62828',
    warning: '#D97706',
    light: true
  },
  {
    id: 'navy',
    background: '#0A1328',
    card: '#121F40',
    lift: '#1C2C56',
    line: '#2C3F70',
    text: '#EEF3FF',
    meta: '#A1B1D6',
    accent: '#92B7FF',
    onAccent: '#0A1328',
    danger: '#FF453A',
    warning: '#FFD60A',
    light: false
  },
  {
    id: 'red',
    background: '#1C0709',
    card: '#2B0E11',
    lift: '#3F171C',
    line: '#5E282F',
    text: '#FFF1F0',
    meta: '#D3A7A7',
    accent: '#FFA8A0',
    onAccent: '#2B0508',
    danger: '#FF6257',
    warning: '#FFE9DC',
    light: false
  },
  {
    id: 'turquoise',
    background: '#04191B',
    card: '#0B282B',
    lift: '#14393D',
    line: '#225054',
    text: '#EBFBFB',
    meta: '#97BDBF',
    accent: '#45E0D2',
    onAccent: '#00201D',
    danger: '#FF453A',
    warning: '#FFD60A',
    light: false
  },
  {
    id: 'pink',
    background: '#1E0A16',
    card: '#2E1222',
    lift: '#421D34',
    line: '#60304D',
    text: '#FFF0F7',
    meta: '#D4A5BF',
    accent: '#FF8FC8',
    onAccent: '#3A0A23',
    danger: '#FF453A',
    warning: '#FFD60A',
    light: false
  }
];

export function getTheme(id: ThemeId): ThemePalette {
  return THEMES.find((t) => t.id === id) ?? THEMES[0];
}

export function applyThemeToDom(id: ThemeId): void {
  const t = getTheme(id);
  const root = document.documentElement;
  root.style.setProperty('--bg', t.background);
  root.style.setProperty('--card', t.card);
  root.style.setProperty('--lift', t.lift);
  root.style.setProperty('--line', t.line);
  root.style.setProperty('--text', t.text);
  root.style.setProperty('--meta', t.meta);
  root.style.setProperty('--accent', t.accent);
  root.style.setProperty('--on-accent', t.onAccent);
  root.style.setProperty('--danger', t.danger);
  root.style.setProperty('--warning', t.warning);
  root.dataset.theme = t.id;
  root.dataset.light = t.light ? 'true' : 'false';
}
