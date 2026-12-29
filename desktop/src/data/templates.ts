import { LangCode } from '../types';
import { t, TranslationKey } from '../i18n';

export interface NoteTemplate {
  id: string;
  titleKey: TranslationKey;
  descKey: TranslationKey;
  icon: string;
  buildContent: (lang: LangCode) => { title: string; bodyHtml: string };
}

function todayStr(): string {
  return new Date().toISOString().slice(0, 10);
}

export const NOTE_TEMPLATES: NoteTemplate[] = [
  {
    id: 'meeting',
    titleKey: 'tplMeeting',
    descKey: 'tplMeetingDesc',
    icon: 'users',
    buildContent: (lang) => ({
      title: `${t(lang, 'tplMeeting')} — ${todayStr()}`,
      bodyHtml: `<h2>${t(lang, 'tplMeeting')}</h2>
<p><strong>${t(lang, 'fieldDate')}:</strong> ${todayStr()} &nbsp;|&nbsp; #meeting</p>
<h3>1. Agenda</h3>
<ul><li>Topic 1</li><li>Topic 2</li></ul>
<h3>2. Decisions</h3>
<blockquote>Key decisions agreed during the session.</blockquote>
<h3>3. Action Items</h3>
<p>☐ Action 1 — Owner</p>
<p>☐ Action 2 — Owner</p>`
    })
  },
  {
    id: 'daily',
    titleKey: 'tplDaily',
    descKey: 'tplDailyDesc',
    icon: 'sun',
    buildContent: (lang) => ({
      title: `${t(lang, 'tplDaily')} — ${todayStr()}`,
      bodyHtml: `<h2>${todayStr()}</h2>
<p>#daily #journal</p>
<h3>Top 3 Priorities</h3>
<p>☐ Priority 1</p>
<p>☐ Priority 2</p>
<p>☐ Priority 3</p>
<h3>Notes &amp; Reflections</h3>
<p>What went well today?</p>
<h3>Gratitude</h3>
<ul><li>...</li></ul>`
    })
  },
  {
    id: 'cornell',
    titleKey: 'tplCornell',
    descKey: 'tplCornellDesc',
    icon: 'graduation',
    buildContent: (lang) => ({
      title: `${t(lang, 'tplCornell')} — ${todayStr()}`,
      bodyHtml: `<h2>${t(lang, 'tplCornell')}</h2>
<p>#study #cornell</p>
<h3>Key Cues &amp; Questions</h3>
<ul><li>Core concept 1?</li><li>How does it connect to [[Related Topic]]?</li></ul>
<h3>Detailed Notes</h3>
<p>Write main lecture or reading notes here...</p>
<h3>Summary</h3>
<blockquote>Distill the key takeaway in 2–3 sentences.</blockquote>`
    })
  },
  {
    id: 'project',
    titleKey: 'tplProject',
    descKey: 'tplProjectDesc',
    icon: 'rocket',
    buildContent: (lang) => ({
      title: `${t(lang, 'tplProject')}`,
      bodyHtml: `<h2>${t(lang, 'tplProject')}</h2>
<p>#project #planning</p>
<h3>Objective</h3>
<p>Define the clear outcome and success criteria.</p>
<h3>Milestones</h3>
<p>☐ Phase 1 — Discovery &amp; Spec</p>
<p>☐ Phase 2 — Implementation</p>
<p>☐ Phase 3 — Verification &amp; Launch</p>
<h3>Risks &amp; Mitigations</h3>
<ul><li>Risk 1 → Mitigation</li></ul>`
    })
  },
  {
    id: 'checklist',
    titleKey: 'tplChecklist',
    descKey: 'tplChecklistDesc',
    icon: 'check',
    buildContent: (lang) => ({
      title: `${t(lang, 'tplChecklist')}`,
      bodyHtml: `<h2>${t(lang, 'tplChecklist')}</h2>
<p>#checklist</p>
<p>☐ Step 1</p>
<p>☐ Step 2</p>
<p>☐ Step 3</p>
<p>☐ Step 4</p>`
    })
  },
  {
    id: 'weekly',
    titleKey: 'tplWeekly',
    descKey: 'tplWeeklyDesc',
    icon: 'calendar',
    buildContent: (lang) => ({
      title: `${t(lang, 'tplWeekly')} — ${todayStr()}`,
      bodyHtml: `<h2>${t(lang, 'tplWeekly')}</h2>
<p>#weekly #review</p>
<h3>Wins This Week</h3>
<ul><li>Win 1</li><li>Win 2</li></ul>
<h3>Lessons Learned</h3>
<blockquote>What would I do differently next week?</blockquote>
<h3>Next Week Focus</h3>
<p>☐ Key goal 1</p>
<p>☐ Key goal 2</p>`
    })
  },
  {
    id: 'book',
    titleKey: 'tplBook',
    descKey: 'tplBookDesc',
    icon: 'book',
    buildContent: (lang) => ({
      title: `${t(lang, 'tplBook')}`,
      bodyHtml: `<h2>${t(lang, 'tplBook')}</h2>
<p>#reading #books</p>
<h3>Key Ideas</h3>
<ul><li>Core thesis</li><li>Supporting arguments</li></ul>
<h3>Favorite Quotes</h3>
<blockquote>"Insert memorable quote here."</blockquote>
<h3>Personal Reflections</h3>
<p>How does this apply to my work or life?</p>`
    })
  },
  {
    id: 'quick',
    titleKey: 'tplQuick',
    descKey: 'tplQuickDesc',
    icon: 'zap',
    buildContent: (lang) => ({
      title: `${t(lang, 'tplQuick')} — ${todayStr()}`,
      bodyHtml: `<p>#idea #inbox</p><p>Capture thoughts immediately...</p>`
    })
  }
];
