import React from 'react';
import { X, LayoutTemplate, Users, Sun, GraduationCap, Rocket, CheckSquare, Calendar, BookOpen, Zap } from 'lucide-react';
import { LangCode } from '../types';
import { t } from '../i18n';
import { NOTE_TEMPLATES, NoteTemplate } from '../data/templates';

interface TemplatesModalProps {
  lang: LangCode;
  onClose: () => void;
  onPickTemplate: (tpl: NoteTemplate) => void;
}

function renderIcon(name: string) {
  switch (name) {
    case 'users': return <Users size={18} />;
    case 'sun': return <Sun size={18} />;
    case 'graduation': return <GraduationCap size={18} />;
    case 'rocket': return <Rocket size={18} />;
    case 'check': return <CheckSquare size={18} />;
    case 'calendar': return <Calendar size={18} />;
    case 'book': return <BookOpen size={18} />;
    default: return <Zap size={18} />;
  }
}

export const TemplatesModal: React.FC<TemplatesModalProps> = ({ lang, onClose, onPickTemplate }) => {
  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div className="modal-card" onClick={(e) => e.stopPropagation()}>
        <div className="modal-header">
          <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
            <LayoutTemplate size={19} style={{ color: 'var(--accent)' }} />
            <div>
              <div style={{ fontWeight: 800, fontSize: 16 }}>{t(lang, 'templatesTitle')}</div>
              <div style={{ fontSize: 12, color: 'var(--meta)' }}>{t(lang, 'templatesSubtitle')}</div>
            </div>
          </div>
          <button className="btn-ghost" onClick={onClose}>
            <X size={18} />
          </button>
        </div>

        <div className="modal-body">
          <div className="template-grid">
            {NOTE_TEMPLATES.map((tpl) => (
              <button
                key={tpl.id}
                className="template-card"
                onClick={() => {
                  onPickTemplate(tpl);
                  onClose();
                }}
              >
                <div style={{ display: 'flex', alignItems: 'center', gap: 8, color: 'var(--accent)', fontWeight: 700 }}>
                  {renderIcon(tpl.icon)}
                  <span style={{ color: 'var(--text)' }}>{t(lang, tpl.titleKey)}</span>
                </div>
                <div style={{ fontSize: 12, color: 'var(--meta)' }}>{t(lang, tpl.descKey)}</div>
              </button>
            ))}
          </div>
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
