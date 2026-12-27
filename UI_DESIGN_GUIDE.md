# SparkNote — UI / UX Tasarım Rehberi (2026 Standardı)

Bu rehber, **Material 3 Expressive (2025/2026)**, **OLED Dark Mode**, **Craft / Bear / Things / Notion / Obsidian** en iyi mobil-tablet UX kalıpları ve **Android Tablet Adaptive & Stylus** yönergeleri araştırılarak **bykyo** tasarım kimliğine özel hazırlanmıştır.

---

## 1. Renk Sistemi & OLED Derinlik Hiyerarşisi (bykyo Paleti)
OLED ekranlarda hem göz konforu (halation/parlama önleme) hem de premium derinlik için saf beyaz çizgilerden ve yıkanmış grilerden kaçınılır; **tonal yüzey katmanları** kullanılır:

| Rol | Hex | Kullanım |
| :--- | :--- | :--- |
| **Ana Zemin (`background`)** | `#0D0D0F` | Uygulama ana arka planı (derin obsidian, göz yormaz) |
| **Saf OLED Modu (Opsiyonel)** | `#000000` | Ayarlardan açılabilen "Saf OLED Siyah" seçeneği |
| **Yüzey / Kart (`surfaceContainer`)** | `#18181D` | Not kartları, klasör satırları, bottom sheet |
| **Yükseltilmiş Yüzey (`surfaceContainerHigh`)** | `#222229` | Aktif seçili kart, klavye üstü araç çubuğu, floating bar |
| **İnce Kenarlık (`outlineVariant`)** | `#2C2C35` | Kart sınırları ve ayırıcılar (ASLA saf beyaz çizgi yok) |
| **Ana Metin (`onSurface`)** | `#F5F5F7` | Kırık beyaz — saf `#FFFFFF`'in OLED'de yaptığı halation'ı önler |
| **İkincil Metin (`onSurfaceVariant`)** | `#9A9AA6` | Tarihler, etiketler, alt açıklamalar, ipuçları |
| **Marka Vurgusu (`primary`)** | `#FFDD00` | bykyo sarısı — ana aksiyonlar, aktif sekme, kaydet, mikrofon aktif |
| **Vurgu Üstü Metin (`onPrimary`)** | `#0D0D0F` | Sarı buton üzerindeki ikon/metin (yüksek WCAG AAA kontrast) |
| **Tehlike / Kalıcı Silme (`error`)** | `#FF453A` | Yalnızca kalıcı silme onayı ve aktif ses kayıt noktası |
| **Başarı (`success`)** | `#32D74B` | Senkron tamamlandı, şifreli kasa açık, onay |

**Kesin Yasaklar:**
- Gren / noise dokusu **ASLA yok**.
- Uyumsuz neon gökkuşağı veya rastgele AI-slop gradient **ASLA yok**.
- Saf beyaz (`#FFFFFF`) divider/çizgi **ASLA yok**.

---

## 2. Tipografi & Okuma Konforu (Craft & Bear İlhamı)
- **Font Ailesi:** Modern, temiz, yüksek okunurluklu sans-serif (**Plus Jakarta Sans** veya **Inter** başlık/UI için; kod blokları için **JetBrains Mono**).
- **Hiyerarşi:**
  - Not Başlığı (Sol üst): `24sp–26sp`, SemiBold/Bold, sıkı harf aralığı (`-0.3sp`), satır yüksekliği `32sp`.
  - Gövde Metni: `16sp`, Regular, ferah satır aralığı (`24sp` / 1.5x) — uzun okumada yormaz.
  - Tarih/Meta/Etiket: `12sp`, Medium, `#9A9AA6`.
- **Okuma Genişliği (Tablet):** Geniş tablet ekranlarında metin satırları ekranın bir ucundan öbürüne uzamaz; editör içeriği maksimum **`720.dp`** genişlikte ortalanır (Craft/Bear kalitesi).

---

## 3. Şekiller, Boşluklar ve Mikro-Etkileşimler (Material 3 Expressive + Things)
- **Köşe Yuvarlatmaları (Squircle / Expressive Shapes):**
  - Not & Klasör Kartları: `18.dp`
  - Bottom Sheet & Hızlı Yakalama Kartı: Üst köşeler `28.dp`
  - Pill Butonlar & Etiket Chipleri: `CircleShape` (`50%`)
  - Küçük İkon Butonları / Klavye Üstü Bar: `12.dp`
- **Ferah Nefes Alanı (Whitespace):**
  - Ekran kenar boşluğu: Telefon `16.dp`, Tablet `24.dp`.
  - Kart içi padding: `16.dp`.
  - Dokunma hedefleri: Her buton en az **`48.dp × 48.dp`** (tek elle ve kalemle hatasız kullanım).
- **Fizik Tabanlı Animasyonlar (Spring Physics):**
  - Doğrusal (linear) geçişler yerine Jetpack Compose `spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)` kullan.
  - Checklist işaretlerken, ses kaydı başlatırken, kartı klasöre taşırken veya Hızlı Ayıklama kartını kaydırırken hafif **Haptic Feedback** (`HapticFeedbackType.TextHandleMove` / `LongPress`) ver.

---

## 4. Ekran Bazlı En İyi UX Kalıpları

### A. Güç Tuşu Hızlı Yakalama Ekranı (`VoiceInteractionSession` Overlay)
- Ekranın altından akıcı bir **Bottom Sheet** (veya tam ekrana tek kaydırmayla genişleyen sheet) olarak milisaniyeler içinde açılır.
- **Üst Satır:** Sol üstte doğrudan düzenlenebilir başlık (`12(Çarşamba).12(Aralık).2026 / 22.35`), sağ üstte:
  - Pin (Bildirime Sabitle)
  - Hatırlatıcı (Tek tık Snooze)
  - Tam Ekran / Kaydet-Kapat
- **Anında Klavye:** Sayfa açıldığı milisaniyede imleç metin alanında, klavye açık.
- **Otomatik SS Önizleme Bandı:** Ayar açıksa, açılmadan hemen önce alınan ekran görüntüsü metnin altında şık, küçük bir önizleme kartı olarak durur (tek tıkla büyüt veya `×` ile kaldır).
- **Klavye Üstü Akıllı Araç Çubuğu (Bear/Notion İlhamı):** Klavyenin hemen üstüne yapışan, yatay kaydırılabilir `#222229` pill bar:
  - 📷 **Kamera** (çek → onayla → ekle)
  - 🎙️ **Ses Kaydı** (WAV/FLAC/M4A/MP3)
  - 🗣️ **Ücretsiz Dikte**
  - ✏️ **Çizim Tuvali**
  - 📸 **Ekran Görüntüsü / Metin Al**
  - ☑️ **Checklist / Başlık / `[[Link]]` / `#Etiket`**

### B. Ana Ekran & Klasör/Not Defteri Gezintisi
- **Üstte:** Temiz arama çubuğu (Command Palette + anlık tam metin/etiket/OCR araması) + sağda `Gelen Kutusu (N)` rozeti + Ayarlar ikonu.
- **Özel Akıllı Bölümler (Üstte Yatay Pill'ler):** `Tümü`, `Gelen Kutusu`, `Sabitlenenler`, `Sesli Notlar`, `Cihazlar (P2P)`, `Çöp Kutusu`.
- **Klasör ve Not Defteri Kartları:** Klasörler ince sarı vurgu ikonuyla, Not Defterleri kapak şeridiyle, Tekil Sayfalar ilk 2 satır + küçük medya önizlemesiyle (fotoğraf/ses/çizim rozeti) net ayrışır.
- **Magic FAB (Things İlhamı):** Sağ altta `#FFDD00` vurgu sarısı `+` butonu: Tek dokunuş → Yeni Not; Basılı tut → Hızlı menü (Yeni Not Defteri / Yeni Klasör / Sesli Not / Çizim).

### C. Tablet Adaptive Layout (`WindowSizeClass` + Canonical Layouts)
- **Compact (`< 600.dp` — Telefon):** Tek panel + akıcı geçişler + alt/klavye üstü araç çubuğu.
- **Medium (`600.dp – 839.dp` — Küçük Tablet / Yatay Telefon):** 2 kolon (`NavigableListDetailPaneScaffold`: Klasör/Liste + Editör).
- **Expanded (`≥ 840.dp` — Tablet):** Craft tarzı **3 Kolon** (Daraltılabilir Klasör/Cihazlar Ağacı → Not Listesi → Geniş Editör & Çizim Tuvali).
- **Stylus Ergonomisi:**
  - Çizim araç çubuğu **sürüklenip sol / sağ / alt kenara sabitlenebilir** (sağlak ve solak kullanım için).
  - Kalem ekrana yaklaşınca **hover önizleme** (fırça/silgi çapı halkası).
  - `androidx.graphics:graphics-core` ile sıfır gecikmeli dijital mürekkep + tam palm rejection.

### D. Alt / Ayarlar Standart Alanı (bykyo)
- Ayarlar ekranında en üstte şık bir **SparkNote / bykyo** başlık kartı, altında temiz gruplanmış bölümler:
  1. **AI Asistan & Hızlı Yakalama** (Varsayılan asistan durumu, Otomatik SS aç/kapa, Bağlam etiketi aç/kapa, Kilit ekranı kör yakalama, HyperOS pil/otomatik başlatma kısayolu)
  2. **Ses & Dikte** (Format seçimi: `WAV / FLAC / M4A / MP3`, Kalite, Gürültü azaltma, Dikte motoru)
  3. **Kalem & Tuval** (Tuşa Bas ve Ata, Palm Rejection, Araç çubuğu konumu)
  4. **Güvenlik (Notopod)** (AES-256-GCM şifreleme, Biyometrik/PIN kilit)
  5. **Cihazlar Arası Senkron (Hesapsız)** (QR ile eşleştir, cihaz adı)
  6. **Görünüm & Dil** (bykyo Koyu / Saf OLED Siyah / Açık, **TR | EN** dil değiştirici)
  7. **Destek & Geri Bildirim** — **Buy Me a Coffee** (`buymeacoffee.com/bykyo`) + **GitHub Öneri / Geri Bildirim (Issues)** butonları.
