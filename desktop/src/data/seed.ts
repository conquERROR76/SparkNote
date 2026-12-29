import { AppState } from '../types';

export function todayIso(): string {
  const d = new Date();
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${y}-${m}-${day}`;
}

export function uid(prefix = 'id'): string {
  return `${prefix}_${Date.now().toString(36)}_${Math.random().toString(36).slice(2, 8)}`;
}

export function createInitialState(): AppState {
  const now = Date.now();
  const today = todayIso();
  const folderWorkId = 'fld_work';
  const nbProjectsId = 'nb_projects';
  const nbPersonalId = 'nb_personal';
  const welcomeNoteId = 'note_welcome';

  return {
    version: 1,
    settings: {
      theme: 'bykyo',
      lang: 'tr',
      defaultPaperStyle: 'dot',
      defaultPaperTone: 'dark',
      defaultFontFamily: 'sans',
      defaultFontSize: 16
    },
    folders: [
      {
        id: folderWorkId,
        name: 'Çalışma Alanı',
        locked: false,
        expanded: true,
        createdAt: now
      }
    ],
    notebooks: [
      {
        id: nbProjectsId,
        folderId: folderWorkId,
        name: 'Projeler',
        color: '#FFDD00',
        locked: false,
        createdAt: now
      },
      {
        id: nbPersonalId,
        folderId: null,
        name: 'Kişisel',
        color: '#45E0D2',
        locked: false,
        createdAt: now
      }
    ],
    notes: [
      {
        id: welcomeNoteId,
        title: 'SparkNote Masaüstü’ne Hoş Geldiniz',
        bodyHtml: `<h2>SparkNote Desktop — bykyo</h2>
<p>Yerel öncelikli, şifreli not alma, vektör çizim, sesli not ve <strong>Ajanda / Planlayıcı</strong> uygulamanız hazır. #sparknote #bykyo</p>
<h3>Öne Çıkan Özellikler</h3>
<p>☑ 9 farklı SparkNote teması (varsayılan <strong>bykyo</strong>)</p>
<p>☑ 12 dil desteği ve Arapça için tam RTL düzeni</p>
<p>☑ 6 kalemli vektör çizim tuvali (Tükenmez, Dolma, Fosforlu, Kurşun, Kesikli, Neon)</p>
<p>☑ Zaman damgalı sesli notlar <code>[MM:SS]</code></p>
<p>☑ Ay / Hafta / Gün görünümlü detaylı Ajanda ve not bağlantısı</p>
<p>☑ AES-256-GCM şifreli <code>.spark</code> yedekleme ve geri yükleme</p>
<blockquote>İpucu: Üst araç çubuğundaki <strong>Ajandaya Ekle</strong> butonuyla herhangi bir notu doğrudan takviminize bağlayabilirsiniz. [[Ajanda]]</blockquote>`,
        bodyText:
          'SparkNote Desktop — bykyo Yerel öncelikli, şifreli not alma, vektör çizim, sesli not ve Ajanda / Planlayıcı uygulamanız hazır. #sparknote #bykyo',
        notebookId: nbProjectsId,
        pinned: true,
        trashed: false,
        paperStyle: 'dot',
        paperTone: 'dark',
        fontFamily: 'sans',
        fontSize: 16,
        strokes: [],
        audios: [],
        createdAt: now,
        updatedAt: now
      },
      {
        id: 'note_inbox_sample',
        title: 'Hızlı Fikirler — Gelen Kutusu',
        bodyHtml: `<p>Gelen kutusu, hızlıca yakaladığınız notları daha sonra <strong>Ayıklama Modu</strong> ile defterlere dağıtmanız için tasarlandı. #fikir #inbox</p>
<p>☐ Haftalık planı gözden geçir</p>
<p>☐ Yeni proje taslağını çizim tuvalinde eskizle</p>`,
        bodyText: 'Gelen kutusu, hızlıca yakaladığınız notları daha sonra Ayıklama Modu ile defterlere dağıtmanız için tasarlandı. #fikir #inbox',
        notebookId: null,
        pinned: false,
        trashed: false,
        paperStyle: 'ruled',
        paperTone: 'dark',
        fontFamily: 'sans',
        fontSize: 16,
        strokes: [],
        audios: [],
        createdAt: now - 3600_000,
        updatedAt: now - 3600_000
      }
    ],
    agenda: [
      {
        id: 'ag_1',
        title: 'Günün Planlaması ve Odak Oturumu',
        description: 'En önemli 3 hedefi belirle ve SparkNote notlarını düzenle.',
        location: 'Çalışma Masası',
        kind: 'event',
        date: today,
        allDay: false,
        startTime: '09:30',
        endTime: '11:00',
        priority: 'high',
        category: 'work',
        recurrence: 'weekdays',
        subtasks: [
          { id: 'st_1', text: 'Gelen kutusunu ayıkla', done: true },
          { id: 'st_2', text: 'Öncelikli görevleri zaman bloklarına yerleştir', done: false }
        ],
        linkedNoteId: welcomeNoteId,
        reminderOffset: '10',
        completed: false,
        createdAt: now,
        updatedAt: now
      },
      {
        id: 'ag_2',
        title: 'Günlük Okuma Alışkanlığı (30 dk)',
        description: 'Kitap notlarını SparkNote şablonuyla kaydet.',
        location: '',
        kind: 'habit',
        date: today,
        allDay: false,
        startTime: '20:00',
        endTime: '20:30',
        priority: 'medium',
        category: 'personal',
        recurrence: 'daily',
        subtasks: [],
        linkedNoteId: null,
        reminderOffset: 'none',
        completed: false,
        createdAt: now,
        updatedAt: now
      },
      {
        id: 'ag_3',
        title: 'Şifreli .spark Yedeği Al',
        description: 'Haftalık AES-256-GCM yedeğini güvenli klasöre kaydet.',
        location: '',
        kind: 'task',
        date: today,
        allDay: true,
        startTime: '14:00',
        endTime: '15:00',
        priority: 'medium',
        category: 'personal',
        recurrence: 'weekly',
        subtasks: [],
        linkedNoteId: null,
        reminderOffset: 'none',
        completed: false,
        createdAt: now,
        updatedAt: now
      }
    ]
  };
}
