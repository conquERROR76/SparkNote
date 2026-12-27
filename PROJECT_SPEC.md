# SparkNote — Proje Spesifikasyonu ve Mimari Plan

> **Hedef:** Android (Telefon + Tablet) için kendini sistemin **dahili AI asistanı** olarak kaydedebilen, ışık hızında açılan, yerel-öncelikli, şifreli, çizim + metin + stüdyo ses + otomasyon destekli, üst düzey UI/UX kalitesinde yeni nesil not uygulaması.
>
> **UI/UX Rehberi:** Tasarım ve arayüz kuralları için mutlaka [UI_DESIGN_GUIDE.md](./UI_DESIGN_GUIDE.md) dosyasını uygula.

---

## 1. Marka ve Zorunlu Standartlar
- **Uygulama Adı:** SparkNote
- **Platform:** Sadece Android (Native **Kotlin + Jetpack Compose**, Telefon + Tablet Adaptive UI)
- **bykyo Renk Paleti:** `#0D0D0F` (ana zemin), `#18181D` (yüzey/kart), `#222229` (yükseltilmiş kart), `#F5F5F7` (kırık beyaz ana metin — OLED halation önler), `#FFDD00` (vurgu sarısı)
- **Çift Dil:** Varsayılan **Türkçe (TR)**, eksiksiz **İngilizce (EN)** çeviri ve uygulama içi dil değiştirici
- **Standart Butonlar:**
  - **Buy Me a Coffee:** `https://buymeacoffee.com/bykyo`
  - **GitHub Öneri / Geri Bildirim (Issues)** butonu
- **GitHub README:** Standart bykyo üst şablonu (16:9 banner, `# SparkNote.`, kalın TR + italik EN alt başlık, 3 satır `for-the-badge` rozet, hızlı navigasyon) + etkileşimli Mermaid (`flowchart LR`) mimari diyagramı.

---

## 2. Çekirdek Özellik Listesi (Tamamı Onaylı)

### A. Dahili AI Asistan Entegrasyonu (`VoiceInteractionService` + `VoiceInteractionSession`)
- Sistemin **Varsayılan uygulamalar → Asistan ve ses girişi → Dijital asistan uygulaması** listesinde görünür.
- **Güç tuşuna basılı tutma / alt köşeden kaydırma** ile hangi uygulama açık olursa olsun (Chrome, Instagram, YouTube vb.) anında yeni not sayfası açılır.
- **Açılmadan Hemen Önce Otomatik Ekran Görüntüsü Yakalama (`onHandleScreenshot`):**
  - Kullanıcı güç tuşuna bastığı an, SparkNote açılmadan hemen önce açık olan ekranın en son görüntüsünü otomatik SS alır ve doğrudan açılan notun içine yapıştırır (galeriye çöp biriktirmez).
  - **Ayarlardan açılıp kapanabilir** (`Ayarlar → Hızlı Yakalama → Otomatik Ekran Görüntüsü Ekle`).
  - Ayrıca üst/alt araç çubuğunda **manuel anlık ekran görüntüsü / ekran metni ekle tuşu** da bulunur.
- **Ekrandaki metni ve URL'yi kullan (`AssistStructure` / `AssistContent`):** Açık olan sayfanın linkini veya ekrandaki metni tek dokunuşla nota ekler.
- **Ekranda ışık yakıp söndür** ve **Ses girişi** izinlerinin tamamını destekler.
- İsteğe bağlı olarak hızlı yakalama kartının köşesinde Gemini/Google'a tek tık geçiş kısayolu.

### B. Işık Hızında Yakalama Akışı
- Güç tuşu / asistan kısayoluyla açıldığında:
  - Doğrudan yeni not sayfası açılır.
  - **Klavye otomatik olarak anında açılır.**
  - Sol üstte düzenlenebilir başlık alanı yer alır ve güç tuşuyla açılan notlarda şu formatta otomatik dolar:
    - TR: `12(Çarşamba).12(Aralık).2026 / 22.35`
    - EN: `12(Wednesday).12(December).2026 / 22.35`
- **Alt Araç Çubuğu:** Doğrudan **Kamera tuşu** (fotoğraf çek → önizle & onayla → nota ekle), ses kaydı, dikte, çizim, ekran yakalama, OCR.

### C. Obsidian + Notion + Evernote + Notopod + DrawNote + Otomasyon
- **Hiyerarşi:** Sınırsız iç içe klasör açma, klasör taşıma; her klasörde ister tekil **Sayfa**, ister çok sayfalı **Not Defteri** oluşturma.
- **Notion tarzı bloklar + DrawNote tarzı tuval:** Başlık, checklist, kod, alıntı, katlanabilir toggle, fotoğraf, ses kaydı ve serbest el çizimi aynı sayfada.
- **Obsidian gücü:** `[[Not Bağlantısı]]`, `#etiket`, yerel şeffaf veri.
- **Notopod güvenliği:** Sıfır zorunlu bulut, **AES-256-GCM** yerel şifreleme, Android Keystore, PIN / Biyometrik uygulama ve özel klasör kilidi.
- **Otomasyon:** Tetikleme kaynağına göre otomatik klasör/etiket atama, Quick Settings Tile, Widget, Share Sheet hedefi.

### D. Akıllı Kalem (Xiaomi Smart Pen / Samsung S-Pen)
- `MotionEvent.TOOL_TYPE_STYLUS` + düşük gecikmeli çizim (`androidx.graphics:graphics-core`): basınç, eğim, hover önizleme, avuç içi reddi (palm rejection).
- **"Tuşa Bas ve Ata":** Hem standart `BUTTON_STYLUS_PRIMARY/SECONDARY` hem HyperOS/Xiaomi `KeyEvent` tuşlarına silgi, kement, renk/araç değiştir, geri al, yeni sayfa, ses başlat vb. görev atama.

### E. Stüdyo Ses Kaydı, Ücretsiz Dikte ve Harici Medya Çıktısı
- **Yüksek kaliteli dahili ses kaydı (48 kHz, gürültü azaltma seçeneği).**
- **Seçilebilir Ses Formatları:** `.wav`, `.flac`, `.m4a`, `.mp3` — hepsi desteklenir, kullanıcı ayarlardan dilediğini seçer.
- **Ücretsiz Dikte:** Android yerleşik `SpeechRecognizer` (anlık) + opsiyonel cihaz içi offline **Whisper** desteği.
- **Harici Medya Dışa Aktarma:** Not içindeki fotoğraf ve ses kayıtları tek tek veya toplu olarak harici dosya/klasör şeklinde dışa aktarılabilir (DrawNote tarzı).

### F. ibisPaint X Tarzı Optimize Not Alma Videosu (Timelapse)
- Ekran videosu çekmez; **Event-Sourced Action Log** (işlem günlüğü) kaydeder.
- Sayfaya boş boş bakılan süreler **0 byte / 0 kare** yer kaplar.
- Uygulama içi oynatıcı (1x/2x/4x/8x) + tek tık **MP4** dışa aktarma.

### G. Çöp Kutusu ve Gelişmiş Dışa Aktarma
- **Çöp Kutusu:** Silinen not/klasör önce Çöp Kutusu'na taşınır; kalıcı silerken mutlaka **1 kez ekstra onay** ister.
- **Gelişmiş Dışa Aktarma:**
  - Formatlar: **PDF** (A4/A5, dar/normal/geniş sayfa boşluğu, kalite/DPI, açık/koyu tema), **Markdown (`.md`)**, **HTML / DOCX**, **PNG / JPG**, **ZIP**.
  - Filtreler: **Fotoğrafları yok say**, **Ses kaydı ikonunu/bloklarını gizle** gibi özelleştirmeler.

### H. Hesapsız, Cihaz Klasörlü Senkronizasyon (Telefon ↔ Tablet)
- Google/hesap girişi ve bulut sunucusu yok.
- Aynı Wi-Fi'da QR kodla 1 kez eşleşme (mDNS + TLS şifreli yerel P2P).
- Her cihazın notları diğer cihazda **kendi cihaz adıyla ayrı klasör** olarak görünür (ör. `Telefonum`, `Tabletim`). Sıfır çakışma.
- **Tablet Adaptive UI:** `NavigableListDetailPaneScaffold` ile sol panelde klasör/not defteri ağacı, ortada liste, sağda geniş editör & çizim alanı.

---

## 3. Onaylanan 8 Ekstra Akıllı Özellik
1. **Bildirim Çubuğuna Sabitleme (Pin to Notification):** Acil unutmaman gereken not/listeyi tek tıkla bildirim paneline kalıcı iğneleme.
2. **Tek Tık "Unutmadan Hatırlat" (Hızlı Snooze):** Not içinden `30 dk sonra`, `Bu akşam`, `Yarın 09:00` hatırlatıcı; bildirimden `Tamamlandı` / `1 saat ertele`.
3. **Kilit Ekranından Güvenli "Kör Yakalama" (Blind Quick Capture):** Kilitliyken güç tuşuyla anında not/ses bırakabilme; ama mevcut notları göstermeme (Notopod güvenliği).
4. **Ses Kaydı ↔ Satır Zaman Damgası (Audio Sync):** Ses kaydederken yazılan satırlar/işaretler sesin tam o saniyesine bağlanır; satıra dokununca ses o saniyeden başlar.
5. **Ücretsiz & İnternetsiz OCR (Google ML Kit On-Device):** Kamerayla çekilen tahta/kitap/belge fotoğrafındaki yazıyı cihaz içinde ücretsiz metne çevirme ve aramada bulma.
6. **Gelen Kutusu (Inbox) + 30 Saniyelik "Hızlı Ayıklama" Modu:** Güç tuşuyla yakalanan notlar `Gelen Kutusu`'nda toplanır; kart kaydırır gibi hızlıca *Klasöre Taşı / Sabitle / Çöpe At*.
7. **Otomatik Bağlam Etiketi (Opsiyonel):** Güç tuşuna basıldığı an açık olan uygulama adı veya URL'yi notun altına küçük, sessiz bir kaynak etiketi olarak ekleme (ayarlardan açılıp kapanabilir).
8. **Obsidian / İkinci Beyin Tek Tık `.md` Aktarımı:** Seçilen not veya klasörü `[[bağlantı]]`, `#etiket` ve frontmatter uyumlu `.md` olarak dışa aktarma.

---

## 4. Geliştirme Fazları
1. **Faz 1 — Çekirdek + AI Asistan + Premium UI İskeleti:** Gradle/Compose (Material 3 Expressive + bykyo OLED tema), TR/EN, `VoiceInteractionService` (güç tuşuyla açılış, otomatik tarih-saat başlık, anında klavye, ayarlardan açılıp kapanabilen otomatik SS + manuel SS tuşu, bağlam etiketi, kilit ekranı kör yakalama), klasör/sayfa/not defteri ağacı, Gelen Kutusu + Hızlı Ayıklama, Çöp Kutusu (+1 onay), kamera tuşu, bildirim sabitleme + hızlı hatırlatıcı.
2. **Faz 2 — Zengin Editör + Çizim + Akıllı Kalem + OCR:** Blok editör + DrawNote tuvali (`graphics-core` low-latency), stylus basınç/eğim/hover/palm rejection + "Tuşa Bas ve Ata", `[[bağlantı]]` & `#etiket`, ücretsiz offline ML Kit OCR.
3. **Faz 3 — Stüdyo Ses (WAV/FLAC/M4A/MP3) + Audio Sync + Ücretsiz Dikte + Harici Medya Çıktısı.**
4. **Faz 4 — ibisPaint Timelapse (Event-Sourced + MP4) + Gelişmiş Filtreli Dışa Aktarma (PDF/MD/HTML/DOCX/PNG/ZIP + Obsidian `.md`).**
5. **Faz 5 — Notopod Güvenliği (AES-256-GCM + Biyometrik) + Hesapsız Wi-Fi Klasör Senkronu + Tablet 3-Kolon UI Cilası.**

---

## 5. Test Ortamı
- Android Studio + SDK (`%LOCALAPPDATA%\Android\Sdk`)
- Mevcut telefon emülatörleri (`Pixel_8_Pro`, `Medium_Phone`, `Small_Phone` vb.) + eklenecek Tablet emülatörü üzerinde her fazda build ve canlı görsel/işlevsel doğrulama.


## 6. Ek gereksinimler ve kabul ölçütleri

### Faz 1 · Yazarken kurtarma
- Kaydet düğmesine basmak gerekmez. Her değişiklik gecikmeden yerel kalıcı kayıt kuyruğuna alınır. Yazma işi arayüzü bekletmez.
- Uygulama arka plana alınırken, editör kapanırken ve odağını kaybederken bekleyen son durum da kaydedilir.
- Kabul testi olarak hızla metin gir, son uygulamalardan kapat ve tekrar aç. Başlık, gövde ve Türkçe karakterler son tamamlanmış yazmaya kadar korunmalıdır. Süreç sonlandırma ve depolama hatası ayrıca sınanır.

### Faz 5 · İzinli yerel ortak çalışma
- Kişinin kendi cihazları arasındaki eşitleme ayrı kalır. İki farklı kullanıcı aynı Wi-Fi ağı veya Bluetooth üzerinden karşılıklı onayla eşleşebilir.
- Her iki yönde erişim ayrı verilir. Kullanıcı yalnız izin verdiği notları veya defterleri gösterir. Okuma, kopya üzerinde düzenleme ve erişimi geri alma ayrı denetimlerdir.
- Özgün not her zaman sahibinde değişmeden kalır. Katılımcının değişikliği yeni bir kimlikle ayrı not olarak kaydedilir. Kaynak kimliği, kaynak sürümü, düzenleyen cihaz ve zaman saklanır. Eşzamanlı düzenlemeler birbirinin üstüne yazılmaz.
- Aktarım sırasında bağlantı kesilirse özgün not ve önceki kopyalar korunur. İzin iptali yeni erişimi durdurur. Daha önce alınmış kopyalar kendiliğinden silinmez.

### Sonraki işler · İnternet üzerinden ortak sayfa ve defter
- Davet veya paylaşım bağlantısıyla bir sayfayı ya da tüm defteri internet üzerinden birden fazla kişi düzenleyebilir. İsteğe bağlı bağlantıya sahip herkes düzenleyebilir modu açıkça etkinleştirilir.
- Paylaşım kapalı başlar. Okuma ve düzenleme rolleri, bağlantı iptali, sürüm geçmişi, geri yükleme, çevrimdışı değişiklikler ve çakışma çözümü birlikte tasarlanır.
- Kalıcı erişim ve eşzamanlı düzenleme için sunucu veya yönetilen eşitleme hizmeti, maliyet ve veri gizliliği değerlendirmesi gerekir. İsteğe bağlı Google girişi aynı aşamada değerlendirilir. Yerel kullanım için hesap gerekmez.