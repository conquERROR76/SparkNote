import React, { useState } from 'react';
import { X, Palette, Globe, ShieldCheck, Info, Coffee, MessageSquarePlus, Download, Upload, Check } from 'lucide-react';
import { AppState, LangCode, ThemeId } from '../types';
import { THEMES } from '../themes';
import { LANGUAGES, t, TranslationKey } from '../i18n';
import { exportSparkVault, importSparkVault, openExternalUrl } from '../storage/persistence';
import { BrandLogo } from './BrandLogo';
import { BMAC_URL, GITHUB_ISSUES_URL } from './Sidebar';

interface SettingsModalProps {
  state: AppState;
  onClose: () => void;
  onSelectTheme: (theme: ThemeId) => void;
  onSelectLang: (lang: LangCode) => void;
  onRestoreState: (next: AppState) => void;
}

const THEME_LABEL_KEYS: Record<ThemeId, TranslationKey> = {
  bykyo: 'themeBykyo',
  bykyo_oled: 'themeBykyoOled',
  oled: 'themeOled',
  black: 'themeBlack',
  white: 'themeWhite',
  navy: 'themeNavy',
  red: 'themeRed',
  turquoise: 'themeTurquoise',
  pink: 'themePink'
};

export const SettingsModal: React.FC<SettingsModalProps> = ({
  state,
  onClose,
  onSelectTheme,
  onSelectLang,
  onRestoreState
}) => {
  const lang = state.settings.lang;
  const [tab, setTab] = useState<'appearance' | 'language' | 'backup' | 'about'>('appearance');
  const [passphrase, setPassphrase] = useState('');
  const [statusMsg, setStatusMsg] = useState<{ type: 'ok' | 'err'; text: string } | null>(null);

  const handleExport = async () => {
    if (passphrase.trim().length < 4) {
      setStatusMsg({ type: 'err', text: t(lang, 'passphraseRequired') });
      return;
    }
    const res = await exportSparkVault(state, passphrase.trim());
    if (res.canceled) return;
    if (res.ok) {
      setStatusMsg({ type: 'ok', text: t(lang, 'backupSuccess') });
    } else {
      setStatusMsg({ type: 'err', text: `${t(lang, 'backupError')} (${res.error || ''})` });
    }
  };

  const handleImport = async () => {
    if (passphrase.trim().length < 4) {
      setStatusMsg({ type: 'err', text: t(lang, 'passphraseRequired') });
      return;
    }
    const res = await importSparkVault(passphrase.trim());
    if (res.canceled) return;
    if (res.ok && res.state) {
      onRestoreState(res.state);
      setStatusMsg({ type: 'ok', text: t(lang, 'restoreSuccess') });
    } else {
      setStatusMsg({ type: 'err', text: `${t(lang, 'backupError')} (${res.error || ''})` });
    }
  };

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div className="modal-card" style={{ maxWidth: 740 }} onClick={(e) => e.stopPropagation()}>
        <div className="modal-header">
          <div style={{ fontWeight: 800, fontSize: 16 }}>{t(lang, 'settingsTitle')}</div>
          <button className="btn-ghost" onClick={onClose}>
            <X size={18} />
          </button>
        </div>

        <div style={{ display: 'flex', gap: 6, padding: '10px 20px', borderBottom: '1px solid var(--line)', flexWrap: 'wrap' }}>
          <button className={`filter-chip ${tab === 'appearance' ? 'active' : ''}`} onClick={() => setTab('appearance')}>
            <Palette size={13} style={{ verticalAlign: -2, marginInlineEnd: 5 }} />
            {t(lang, 'tabAppearance')}
          </button>
          <button className={`filter-chip ${tab === 'language' ? 'active' : ''}`} onClick={() => setTab('language')}>
            <Globe size={13} style={{ verticalAlign: -2, marginInlineEnd: 5 }} />
            {t(lang, 'tabLanguage')}
          </button>
          <button className={`filter-chip ${tab === 'backup' ? 'active' : ''}`} onClick={() => setTab('backup')}>
            <ShieldCheck size={13} style={{ verticalAlign: -2, marginInlineEnd: 5 }} />
            {t(lang, 'tabBackup')}
          </button>
          <button className={`filter-chip ${tab === 'about' ? 'active' : ''}`} onClick={() => setTab('about')}>
            <Info size={13} style={{ verticalAlign: -2, marginInlineEnd: 5 }} />
            {t(lang, 'tabAbout')}
          </button>
        </div>

        <div className="modal-body">
          {tab === 'appearance' && (
            <>
              <div style={{ fontWeight: 700, fontSize: 13 }}>{t(lang, 'selectTheme')}</div>
              <div className="theme-grid">
                {THEMES.map((th) => {
                  const active = state.settings.theme === th.id;
                  return (
                    <button
                      key={th.id}
                      className={`theme-card ${active ? 'active' : ''}`}
                      style={{ background: th.background, color: th.text }}
                      onClick={() => onSelectTheme(th.id)}
                    >
                      <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', width: '100%' }}>
                        <span style={{ fontWeight: 700, fontSize: 13 }}>{t(lang, THEME_LABEL_KEYS[th.id])}</span>
                        {active && <Check size={15} style={{ color: th.accent }} />}
                      </div>
                      <div style={{ display: 'flex', gap: 6 }}>
                        <span style={{ width: 20, height: 12, borderRadius: 4, background: th.card, border: `1px solid ${th.line}` }} />
                        <span style={{ width: 20, height: 12, borderRadius: 4, background: th.lift }} />
                        <span style={{ width: 28, height: 12, borderRadius: 4, background: th.accent }} />
                      </div>
                    </button>
                  );
                })}
              </div>
            </>
          )}

          {tab === 'language' && (
            <>
              <div style={{ fontWeight: 700, fontSize: 13 }}>{t(lang, 'selectLanguage')}</div>
              <div className="theme-grid">
                {LANGUAGES.map((l) => {
                  const active = state.settings.lang === l.code;
                  return (
                    <button
                      key={l.code}
                      className={`theme-card ${active ? 'active' : ''}`}
                      style={{ background: 'var(--bg)' }}
                      onClick={() => onSelectLang(l.code)}
                    >
                      <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', width: '100%' }}>
                        <span style={{ fontWeight: 700 }}>{l.nativeName}</span>
                        {active && <Check size={15} style={{ color: 'var(--accent)' }} />}
                      </div>
                      <span style={{ fontSize: 11, color: 'var(--meta)' }}>
                        {l.code.toUpperCase()} {l.rtl ? '• RTL' : ''}
                      </span>
                    </button>
                  );
                })}
              </div>
            </>
          )}

          {tab === 'backup' && (
            <div style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
              <div style={{ fontWeight: 800, fontSize: 15, display: 'flex', alignItems: 'center', gap: 8 }}>
                <ShieldCheck size={18} style={{ color: 'var(--accent)' }} />
                {t(lang, 'encryptedBackupTitle')}
              </div>
              <p style={{ margin: 0, color: 'var(--meta)', fontSize: 13 }}>{t(lang, 'encryptedBackupDesc')}</p>

              <input
                type="password"
                className="input"
                value={passphrase}
                onChange={(e) => setPassphrase(e.target.value)}
                placeholder={t(lang, 'passphrasePlaceholder')}
              />

              <div style={{ display: 'flex', gap: 10, flexWrap: 'wrap' }}>
                <button className="btn-primary" onClick={handleExport}>
                  <Download size={15} />
                  {t(lang, 'exportSparkBtn')}
                </button>
                <button className="btn-secondary" onClick={handleImport}>
                  <Upload size={15} />
                  {t(lang, 'importSparkBtn')}
                </button>
              </div>

              {statusMsg && (
                <div
                  style={{
                    padding: '10px 12px',
                    borderRadius: 8,
                    fontSize: 12.5,
                    fontWeight: 600,
                    background: statusMsg.type === 'ok' ? 'color-mix(in srgb, var(--accent) 16%, transparent)' : 'color-mix(in srgb, var(--danger) 16%, transparent)',
                    color: statusMsg.type === 'ok' ? 'var(--accent)' : 'var(--danger)'
                  }}
                >
                  {statusMsg.text}
                </div>
              )}
            </div>
          )}

          {tab === 'about' && (
            <div style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
              <BrandLogo size={38} />
              <p style={{ margin: 0, color: 'var(--meta)', lineHeight: 1.6 }}>{t(lang, 'aboutDesc')}</p>
              <div className="nav-badge" style={{ width: 'fit-content', padding: '5px 10px' }}>
                {window.sparkDesktop?.isElectron ? t(lang, 'vaultStatusElectron') : t(lang, 'vaultStatusBrowser')}
              </div>
              <div style={{ display: 'flex', gap: 10, flexWrap: 'wrap', marginTop: 6 }}>
                <button className="support-btn bmac" style={{ width: 'auto', padding: '9px 16px' }} onClick={() => openExternalUrl(BMAC_URL)}>
                  <Coffee size={16} />
                  {t(lang, 'buyMeACoffee')}
                </button>
                <button className="support-btn github" style={{ width: 'auto', padding: '9px 16px' }} onClick={() => openExternalUrl(GITHUB_ISSUES_URL)}>
                  <MessageSquarePlus size={16} />
                  {t(lang, 'githubFeedback')}
                </button>
              </div>
            </div>
          )}
        </div>

        <div className="modal-footer">
          <button className="btn-secondary" onClick={onClose}>
            {t(lang, 'close')}
          </button>
        </div>
      </div>
    </div>
  );
};
