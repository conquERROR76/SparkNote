import { LangCode } from '../types';
import { CORE_TRANSLATIONS, TranslationMap } from './core';
import { EXTENDED_TRANSLATIONS } from './extended';

export interface LanguageMeta {
  code: LangCode;
  nativeName: string;
  rtl?: boolean;
}

export const LANGUAGES: LanguageMeta[] = [
  { code: 'tr', nativeName: 'Türkçe' },
  { code: 'en', nativeName: 'English' },
  { code: 'ar', nativeName: 'العربية', rtl: true },
  { code: 'ru', nativeName: 'Русский' },
  { code: 'de', nativeName: 'Deutsch' },
  { code: 'sl', nativeName: 'Slovenščina' },
  { code: 'es', nativeName: 'Español' },
  { code: 'zh', nativeName: '中文' },
  { code: 'pt', nativeName: 'Português' },
  { code: 'pt-BR', nativeName: 'Português (Brasil)' },
  { code: 'fr', nativeName: 'Français' },
  { code: 'hi', nativeName: 'हिन्दी' }
];

const ALL_TRANSLATIONS: Record<LangCode, TranslationMap> = {
  ...CORE_TRANSLATIONS,
  ...EXTENDED_TRANSLATIONS
};

export type TranslationKey = keyof TranslationMap;

export function isRtl(lang: LangCode): boolean {
  return lang === 'ar';
}

export function t(lang: LangCode, key: TranslationKey, vars?: Record<string, string | number>): string {
  const dict = ALL_TRANSLATIONS[lang] ?? ALL_TRANSLATIONS.tr;
  let str = dict[key] ?? ALL_TRANSLATIONS.en[key] ?? String(key);
  if (vars) {
    for (const [k, v] of Object.entries(vars)) {
      str = str.replace(new RegExp(`\\{${k}\\}`, 'g'), String(v));
    }
  }
  return str;
}

export function getMonthNames(lang: LangCode): string[] {
  return t(lang, 'calMonths').split('|');
}

export function getWeekdayShortNames(lang: LangCode): string[] {
  // Monday-first: Mon..Sun
  return t(lang, 'calWeekdaysShort').split('|');
}
