<div align="center">

<img src="docs/images/banner.svg" alt="SparkNote Banner" width="100%" />

# SparkNote.

**Android, Windows ve Linux için Çevrimdışı, Şifreli, Kalem, Ajanda ve Google Drive Destekli Not Uygulaması**
<br />
*Offline-First, AES-256 Encrypted Android, Windows & Linux Notebook with Stylus Canvas, Detailed Agenda, Audio Studio & 12 Languages*

[![Release](https://img.shields.io/badge/Release-v0.7.0-ffdd00?style=for-the-badge&labelColor=0d0d0f)](https://github.com/conquERROR76/SparkNote/releases)
[![bykyo](https://img.shields.io/badge/bykyo-Brand%20Theme-18181d?style=for-the-badge&labelColor=0d0d0f)](https://buymeacoffee.com/bykyo)
[![Language](https://img.shields.io/badge/Languages-12%20%28TR%20%7C%20EN%20%7C%20SL%20%7C%20ES%20%7C%20ZH%20%7C%20PT%20%7C%20PT--BR%20%7C%20FR%20%7C%20HI%20%7C%20AR%20%7C%20RU%20%7C%20DE%29-ffdd00?style=for-the-badge&labelColor=0d0d0f)](#özellikler)
[![License](https://img.shields.io/badge/License-Private-18181d?style=for-the-badge&labelColor=0d0d0f)](#lisans-ve-üçüncü-parti-bileşenler)

[![Windows](https://img.shields.io/badge/Windows-x64%20Portable%20%2F%20NSIS-18181d?style=for-the-badge&logo=windows&logoColor=ffdd00&labelColor=0d0d0f)](#kurulum-ve-derleme)
[![Linux](https://img.shields.io/badge/Linux-AppImage%20%2F%20DEB%20%2F%20tar.gz-18181d?style=for-the-badge&logo=linux&logoColor=ffdd00&labelColor=0d0d0f)](#kurulum-ve-derleme)
[![Android](https://img.shields.io/badge/Android-8.0%2B%20Universal%20APK-18181d?style=for-the-badge&logo=android&logoColor=ffdd00&labelColor=0d0d0f)](https://github.com/conquERROR76/SparkNote/releases/latest)
[![Stack](https://img.shields.io/badge/Kotlin%20Compose%20%2B-Electron%20React%20TS-18181d?style=for-the-badge&logo=kotlin&logoColor=ffdd00&labelColor=0d0d0f)](#mimari)

[![Buy Me a Coffee](https://img.shields.io/badge/Buy%20Me%20a%20Coffee-Destek%20Ol%20%2F%20Support-ffdd00?style=for-the-badge&logo=buy-me-a-coffee&logoColor=ffdd00&labelColor=18181d)](https://buymeacoffee.com/bykyo)
[![Öneri / Geri Bildirim](https://img.shields.io/badge/GitHub-%C3%96neri%20%2F%20Feedback-0d0d0f?style=for-the-badge&logo=github&logoColor=ffdd00&labelColor=18181d)](https://github.com/conquERROR76/SparkNote/issues)

[İndir (Releases)](https://github.com/conquERROR76/SparkNote/releases) · [v0.7.0 Yenilikleri](#v070-yenilikleri) · [Özellikler](#özellikler) · [Ekran Görüntüleri](#ekran-görüntüleri) · [Mimari](#mimari) · [Performans](#performans) · [Kurulum ve Derleme](#kurulum-ve-derleme)

</div>

---

## v0.7.0 Yenilikleri

- **Windows & Linux Masaüstü Uygulaması (`desktop/`):** Electron + React + TypeScript + Vite tabanlı tam özellikli **SparkNote Desktop** eklendi. 3 panelli masaüstü arayüz, 9 bykyo/özel tema, zengin metin editörü, 6 kalemli vektör çizim tuvali, ses kaydedici, 8 şablon, AES-256-GCM şifreli yerel depolama ve `.spark` yedekleme/geri yükleme destekler. Windows (`portable` `.exe` & `NSIS` kurulum) ve Linux (`AppImage`, `.deb`, `.tar.gz` — `x64` & `arm64`) paketleme hazır.
- **Detaylı Ajanda & Planlayıcı (Android + Windows + Linux):** Aylık takvim ızgarası (kategori noktalı), haftalık şerit görünümü ve saatlik Günlük Akış (`06:00–23:00`) zaman bloklama modları eklendi. Etkinlik, Görev, Hatırlatıcı, Alışkanlık ve Son Tarih türleri; 4 öncelik seviyesi, 6 renkli kategori, tekrarlama kuralları (*Günlük / Hafta içi / Haftalık / Aylık*), alt görev listesi, günlük ilerleme çubuğu ve SparkNote notlarıyla doğrudan bağlantı desteği içerir.
- **12 Dil Desteği (Android + Windows + Linux):** Mevcut 5 dile (*Türkçe, İngilizce, Arapça RTL, Rusça, Almanca*) ek olarak **Slovence (`sl`), İspanyolca (`es`), Çince (`zh`), Portekizce (`pt`), Brezilya Portekizcesi (`pt-BR`), Fransızca (`fr`)** ve **Hintçe (`hi`)** eksiksiz olarak tüm uygulamalara ve dikte dil seçeneklerine eklendi.
- **v0.6.2 üzerine doğrudan kurulur**, mevcut notlar ve ayarlar korunur.

### v0.6.2 Yenilikleri

- **Kalem uzaklık / kalkış hassasiyeti ayarı:** Tablette kalemi kaldırırken harf uçlarının birbirine değmesini önleyen basınç + uzaklık (`AXIS_DISTANCE`) eşiği, kuyruk kırpma anahtarı ve Ayarlar'da canlı basınç/uzaklık göstergeli test alanı eklendi (not içi kalem paletinden de anında ayarlanabilir).
- **Gelişmiş çizim kalem paleti:** **6 kalem türü** (*Tükenmez, Dolma kalem, Fosforlu, Kurşun kalem, Kesik çizgi, Neon*), **10 renk** ve **sürekli kalınlık kaydırıcısı (`0.8–18 dp`) + canlı fırça önizlemesi** eklendi.
- **Basılı tutarak şekil düzeltme & cihaz içi AI şekil algılama:** Çizim çubuğundan açılıp kapatılabilen basılı tutarak şekil düzeltme (canlı boyutlandırma/döndürme + tek dokunuşla *Orijinal* geri alma) ve tamamen çevrimdışı çalışan **AI Şekil Algılama** (yamuk çizilen bulut, kalp, yıldız, konuşma balonu, şimşek, ev, ağaç, hilal, onay, dalga, süslü parantez, ok vb. şekilleri temiz vektöre dönüştürür) eklendi.
- **Serbest konumlu ekstra metin kutuları:** Sayfanın veya tuvalin herhangi bir yerine sürüklenebilir, genişliği ayarlanabilir, kendi hizalama/renk/punto/kalın-italik-altı çizili çubuğuna sahip şifreli metin kutuları eklendi (PDF dışa aktarımına dahil edilir).
- **Detaylı yazı biçimlendirme çubuğu (`Aa`):** Sola / ortaya / sağa / iki yana hizalama, kalın, italik, altı çizili, üstü çizili, vurgu (`==`), H1/H2/H3, alıntı, kod, punto (`12–28pt`), satır aralığı ve yazı tipi (*Sans / Serif / Kod*) eklendi.
- **Giriş arayüzüne ikinci `+` hızlı oluşturma menüsü:** Ana sarı `+` tuşunun yanına kompakt ikinci `+` düğmesi eklendi; tek dokunuşla **Tek sayfa**, **Defter oluştur** (kâğıt düzeni ve ilk sayfa seçeneğiyle), **Klasör oluştur**, **Şablondan oluştur** ve **PDF defter aç** mini menüsü açılır.
- **`.arw` ses kayıt formatı:** Ses Stüdyosu'na 48 kHz ham `.arw` kayıt formatı eklendi (yerel oynatma, paylaşım ve dışa aktarma destekli).
- **Kıvılcım balonu kararlılık düzeltmesi:** AI açıldığında ✦ balonunun nadiren görünmeme sorunu `ForegroundTracker` durum makinesi, Gemini/Asistan katman algılama, `CaptureActivity` sonrası kurtarma, 120 sn soğuk tarama ve sürüklenebilir kenar konumu ile giderildi.
- **v0.6.1 üzerine doğrudan kurulur**, mevcut notlar ve ayarlar korunur.

### v0.6.1 Yenilikleri

- **Ortalanmış logo:** Uygulama başlatıcı simgesi ve uygulama içi marka logosu optik olarak merkezlendi.
- **İsteğe bağlı ekran görüntüsü (SS) ayarı:** **Ayarlar → Hızlı yakalama** bölümüne **Ekran görüntüsü alma (SS)** anahtarı eklendi; kapatıldığında hızlı yakalama sırasında ekran görüntüsü alınmaz ve nota eklenmez, açıkken otomatik ekleme ayrıca açılıp kapatılabilir.
- **v0.6.0 üzerine doğrudan kurulur**, mevcut notlar ve ayarlar korunur.

### v0.6.0 Yenilikleri

**Dört kullanım biçimi.** İlk açılışta seçilir, Ayarlar'dan değiştirilir:

| Biçim | Ne yapar |
|---|---|
| **Kıvılcım** | Güç tuşu AI asistanını açmaya devam eder. AI açılınca kenarda ✦ düğmesi çıkar, dokununca not kartı açılır. Erişilebilirlik izni istemez. |
| **Kavşak** | Güç tuşu SparkNote'u açar. "AI'a sor" düğmesi yazdığın notu seçtiğin AI uygulamasının soru alanına gönderir. |
| **Yalnızca bildirim** | Bildirim çubuğunda sabit bir "Not yaz" satırı durur. |
| **Yalnızca not uygulaması** | Baloncuk, bildirim ve güç tuşu kullanılmaz. |

- **AI uygulaması ekle:** Tanınmayan bir AI uygulaması, yüklü uygulamalar listesinden elle eklenir.
- **Beş dil:** Türkçe, İngilizce, Arapça (sağdan sola düzen), Rusça ve Almanca.
- **Dokuz tema:** bykyo, bykyo OLED, saf OLED siyah, siyah, beyaz, lacivert, kırmızı, turkuaz ve pembe.
- **İzinler isteğe bağlı:** Her iznin ne işe yaradığı yazılıdır, izin vermeden de başlanabilir. Kapalı izinlerin etkilediği özellikler sağ üstteki sarı ünlemde listelenir.
- **Markaya göre rehber:** "i" simgesi telefonun markasını tanır, "Kısıtlanmış ayarlara izin ver" ve pil adımlarını o markaya göre gösterir.
- **Yan menü:** SparkNote başlığına dokununca soldan açılır. Google Drive bağlantısı artık buradadır.
- **Kalem anahtarı:** Kalem kullanmayanlar kalem ayarlarını tamamen gizleyebilir.
- **Küçük ekran:** Klavye açıkken yazı alanı öne çıkar.
- **Logo:** Defterin arkasındaki halka kaldırıldı.

v0.0.5 üzerine doğrudan kurulur, notlar korunur.

---

## Özellikler

| Kategori | Öne Çıkan Yetenekler |
|---|---|
| ⚡ **Hızlı Yakalama & Asistan** | Güç tuşu / dijital asistan kısayoluyla anında not açma, otomatik ekran görüntüsü ve bağlam etiketi, kilit ekranında kör yakalama, ana ekran widget'ı ve ilk açılış kurulum rehberi. |
| ✏️ **Kalem, Tuval & PDF** | Aynı sayfada zengin metin (hizalama/tipografi/vurgu) + serbest metin kutuları + vektör çizim, 6 kalem türü & 10 renk, kalem kalkış uzaklığı ayarı, basılı tutarak şekil düzeltme ve cihaz içi AI şekil algılama (bulut, kalp, yıldız…), sonsuz tuval, PDF içe aktarma ve el yazısı OCR araması. |
| 🎙️ **Ses Stüdyosu & Tekrar** | 48 kHz M4A, WAV, ARW, MP3 (yazılımsal Jump3r) ve FLAC kayıt, kayıt anında zaman damgalı not ekleme, çevrimdışı dikte, hızlandırılmış tekrar (Timelapse) ve MP4 dışa aktarma. |
| 🧠 **Üretkenlik & Organizasyon** | `[[Not Bağlantıları]]`, `☐` görev kutusu ve basılı tutarak madde işaretleri, ders çalışma kartları, 8 hazır şablon, çevrimdışı özetleyici & yazım denetimi, tek dokunuşla Sistem Alarmı ve Google Takvim etkinliği ekleme. |
| 🔒 **Güvenlik & Eşitleme** | AES-256-GCM + Android Keystore şifrelemesi, biyometrik uygulama kilidi, ayrı parolalı Gizli Kasa, şifreli dışa/içe yedekleme, QR + Wi-Fi/Bluetooth Radar ile izinli kopya paylaşımı ve Google Drive çift taraflı eşitleme. |
| 📅 **Detaylı Ajanda & Planlayıcı** | Aylık takvim ızgarası, haftalık şerit ve saatlik Günlük Akış (`06:00–23:00`), etkinlik/görev/alışkanlık/son tarih türleri, 4 öncelik seviyesi, 6 renkli kategori, tekrarlama, alt görevler, günlük ilerleme çubuğu ve not bağlantısı. |
| 🌐 **12 Dil & Dokuz Tema** | Türkçe, İngilizce, Slovence, İspanyolca, Çince, Portekizce, Brezilya Portekizcesi, Fransızca, Hintçe, Arapça (RTL), Rusça ve Almanca. Varsayılan bykyo teması `#0D0D0F` zemin ve `#FFDD00` vurgu kullanır. Android (telefon + tablet), Windows ve Linux'ta çalışır. |

---

## Ekran Görüntüleri

> Tüm ekran görüntüleri gerçek çalışan **SparkNote** Android uygulamasından alınmıştır.

<table>
  <tr>
    <td width="50%" align="center">
      <img src="docs/images/tablet-editor.png" alt="Tablet Bölünmüş Ekran Editör" width="100%" /><br />
      <sub><b>Tablet Bölünmüş Ekran & Editör</b> — Çizgili kâğıt, alt araç çubuğu ve not listesi</sub>
    </td>
    <td width="50%" align="center">
      <img src="docs/images/side-menu-drive.png" alt="Yan menü ve Google Drive" width="100%" /><br />
      <sub><b>Yan Menü & Google Drive</b> — SparkNote başlığına dokununca soldan açılır</sub>
    </td>
  </tr>
  <tr>
    <td width="50%" align="center">
      <img src="docs/images/canvas-drawing.png" alt="Kareli Kâğıtta Yazı ve Çizim" width="100%" /><br />
      <sub><b>Aynı Sayfada Yazı & Vektör Çizim</b> — Kareli tuval ve katmanlı düzenleme</sub>
    </td>
    <td width="50%" align="center">
      <img src="docs/images/audio-studio.png" alt="Ses Stüdyosu" width="100%" /><br />
      <sub><b>Ses Stüdyosu</b> — 48 kHz M4A kayıt ve canlı zaman damgalı not ekleme</sub>
    </td>
  </tr>
</table>

<p align="center">
  <img src="docs/images/phone-modes.png" alt="Kullanım biçimi seçimi" width="300" />
  <img src="docs/images/phone-home.png" alt="Telefon ana ekranı" width="300" />
</p>
<p align="center">
  <img src="docs/images/themes.png" alt="Temalar" width="100%" />
</p>

---

## Mimari

```mermaid
flowchart LR
    subgraph Giris["Giriş Noktaları"]
        Assistant["Android Asistanı<br/>(VoiceInteractionSession)"]
        Widget["Ana Ekran Widget'ı"]
        App["Telefon & Tablet UI<br/>(Jetpack Compose)"]
    end

    subgraph Cekirdek["Editör ve Modüller"]
        Editor["Zengin Metin + Vektör Tuval<br/>(PDF · Kalem · OCR · Şablonlar)"]
        Media["Ses Stüdyosu & Timelapse<br/>(M4A · WAV · MP3 · MP4)"]
        Schedule["Hızlı Alarm & Google Takvim<br/>(AlarmClock · CalendarContract)"]
    end

    subgraph Depolama["Güvenli Yerel Depolama"]
        Library["Kütüphane & Kuyruk Motoru"]
        Crypto["AES-256-GCM + Android Keystore"]
        SQLite[("SQLite + Özel Medya Alanı")]
    end

    subgraph Paylasim["Eşitleme ve Aktarım"]
        Drive["Google Drive (appDataFolder)<br/>Çift Taraflı Şifreli Eşitleme"]
        Peer["Yakındaki Cihazlar Radar<br/>(QR · Wi-Fi · Bluetooth)"]
        Backup["Şifreli Yedek (.spark)<br/>& 7 Format Dışa Aktarım"]
    end

    Assistant --> Editor
    Widget --> Library
    App --> Editor
    Editor --> Media
    Editor --> Schedule
    Editor --> Library
    Library --> Crypto
    Crypto --> SQLite
    Library --> Drive
    Library --> Peer
    Library --> Backup
```

### Katman Özeti
- **Giriş Katmanı:** `VoiceInteractionSession` üzerinden güç tuşu/asistan kısayoluyla milisaniyeler içinde açılan hızlı yakalama, ana ekran widget'ı ve telefon/tablet uyarlanabilir Jetpack Compose arayüzü.
- **Editör & Modül Katmanı:** Aynı sayfada metin, vektör kalem çizimi, PDF katmanı, el yazısı OCR araması, ses stüdyosu, hızlandırılmış tekrar (MP4) ve sistem alarmı/takvim entegrasyonu.
- **Güvenli Depolama Katmanı:** Yazarken takılmayı önleyen sıralı disk yazma kuyruğu, Android Keystore ile sarılmış anahtarlarla AES-256-GCM şifreleme ve tamamen çevrimdışı çalışan yerel SQLite veritabanı.
- **Eşitleme & Aktarım Katmanı:** Kullanıcının kendi Google Drive `appDataFolder` alanında çift taraflı parça bazlı şifreli eşitleme, yerel ağ/Bluetooth üzerinden QR destekli izinli kopya aktarımı ve taşınabilir şifreli yedekleme.

---

## Performans

Düşük bellekli cihazları (2 GB RAM) hedefleyen mimariyle gerçek emülatör ölçümleri (v0.0.5):

| Test Ortamı | Ortanca Soğuk Açılış | Bellek Kullanımı | Birim Testleri |
|---|---:|---:|---:|
| **2 GB RAM · Android 9 (API 28)** | `613 ms` | `~26 MB` | ✅ 28 / 28 |
| **8 GB RAM · Android 15 (API 35)** | `1.026 ms` | `~23 MB` | ✅ 28 / 28 |
| **Asistan Hızlı Yakalama (API 35)** | `339 ms` | — | ✅ Geçti |

---

## Kurulum ve Derleme

### Android
**Gereksinimler:** JDK 17, Android SDK 36, Android Studio (veya Gradle CLI). Minimum desteklenen sürüm **Android 8.0 (API 26)**, paket kimliği `com.bykyo.sparknote`.

```powershell
# Hata ayıklama APK'sı, birim testleri ve R8 ile küçültülmüş test APK'sı
.\gradlew.bat assembleGithubDebug testGithubDebugUnitTest assembleGithubBenchmark
```

- Geliştirme APK: `app/build/outputs/apk/github/debug/app-github-debug.apk`
- Küçültülmüş (R8) APK: `app/build/outputs/apk/github/benchmark/app-github-benchmark.apk`

### Windows & Linux Masaüstü (`desktop/`)
**Gereksinimler:** Node.js 20+, npm 10+.

```powershell
cd desktop
npm install
npm run start           # Masaüstü uygulamasını başlat
.\build-windows.ps1     # Windows Portable (.exe) ve NSIS kurulum paketi
```

```bash
cd desktop
npm install
./build-linux.sh        # Linux AppImage, .deb ve .tar.gz paketleri (x64 / arm64)
```

---

## Lisans ve Üçüncü Parti Bileşenler

- **Inter** yazı tipi: [SIL Open Font License (OFL)](INTER-LICENSE.txt)
- **Jump3r 1.0.5** (yazılımsal MP3 kodlayıcı): [LGPL 2.1+](https://www.gnu.org/licenses/old-licenses/lgpl-2.1.html) · [Kaynak Kodu](https://repo.maven.apache.org/maven2/de/sciss/jump3r/1.0.5/jump3r-1.0.5-sources.jar)

---

<div align="center">

**SparkNote** — **bykyo** tarafından sevgiyle geliştirildi.

[![Buy Me a Coffee](https://img.shields.io/badge/Buy%20Me%20a%20Coffee-bykyo-ffdd00?style=for-the-badge&logo=buy-me-a-coffee&logoColor=ffdd00&labelColor=0d0d0f)](https://buymeacoffee.com/bykyo)

</div>

---

## Marka ve Logo Hakları

**`SparkNote`** ve **`bykyo.`** marka adları, logoları, resmi uygulama ikonları ve görsel kimlik varlıkları yazılım lisanslarından bağımsızdır ve tüm hakları saklıdır (bykyo.). Değiştirilmiş dağıtımlarda resmi marka varlıkları kullanılmamalıdır. Ayrıntılar için [BRAND_NOTICE.md](BRAND_NOTICE.md) ve [TRADEMARKS.md](TRADEMARKS.md) dosyalarına bakın.


---

## Sorumluluk Reddi / Disclaimer

> [!WARNING]
> **TR — Sorumluluk Reddi:** Bu yazılım [MIT Lisansı](LICENSE) kapsamında **"OLDUĞU GİBİ" (AS IS)**, açık veya zımni herhangi bir garanti verilmeksizin sunulur. Kurulum, yapılandırma ve kullanım tamamen kullanıcının kendi sorumluluğundadır; geliştirici olası donanım/yazılım sorunları, sistem değişiklikleri, veri kaybı veya diğer zararlardan sorumlu tutulamaz.
>
> **EN — Disclaimer:** This software is provided **"AS IS"**, without warranty of any kind, express or implied, under the [MIT License](LICENSE). Use at your own risk; the author assumes no liability for any hardware/software issues, system changes, data loss, or damages arising from its use.
