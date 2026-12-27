<div align="center">

<img src="docs/images/banner.svg" alt="SparkNote Banner" width="100%" />

# SparkNote.

**Android Telefon ve Tabletler için Çevrimdışı, Şifreli, Kalem ve Google Drive Destekli Not Uygulaması**
<br />
*Offline-First, AES-256 Encrypted Android Notebook with Stylus Canvas, Audio Studio & Google Drive Sync*

[![Release](https://img.shields.io/badge/Release-v0.0.5-ffdd00?style=for-the-badge&labelColor=0d0d0f)](https://github.com/conquERROR76/SparkNote/releases)
[![bykyo](https://img.shields.io/badge/bykyo-Brand%20Theme-18181d?style=for-the-badge&labelColor=0d0d0f)](https://buymeacoffee.com/bykyo)
[![Language](https://img.shields.io/badge/Language-TR%20%7C%20EN-ffdd00?style=for-the-badge&labelColor=0d0d0f)](#özellikler)
[![License](https://img.shields.io/badge/License-Private%20Preview-18181d?style=for-the-badge&labelColor=0d0d0f)](#lisans-ve-üçüncü-parti-bileşenler)

[![Android](https://img.shields.io/badge/Android-8.0%2B%20Universal%20APK-18181d?style=for-the-badge&logo=android&logoColor=ffdd00&labelColor=0d0d0f)](https://github.com/conquERROR76/SparkNote/releases/latest)
[![Kotlin + Compose](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-18181d?style=for-the-badge&logo=kotlin&logoColor=ffdd00&labelColor=0d0d0f)](#mimari)
[![Encryption](https://img.shields.io/badge/AES--256--GCM-SQLite%20%2B%20Drive-18181d?style=for-the-badge&logo=googledrive&logoColor=ffdd00&labelColor=0d0d0f)](#v005-yenilikleri)

[![Buy Me a Coffee](https://img.shields.io/badge/Buy%20Me%20a%20Coffee-Destek%20Ol%20%2F%20Support-ffdd00?style=for-the-badge&logo=buy-me-a-coffee&logoColor=ffdd00&labelColor=18181d)](https://buymeacoffee.com/bykyo)
[![Öneri / Geri Bildirim](https://img.shields.io/badge/GitHub-%C3%96neri%20%2F%20Feedback-0d0d0f?style=for-the-badge&logo=github&logoColor=ffdd00&labelColor=18181d)](https://github.com/conquERROR76/SparkNote/issues)

[İndir (Releases)](https://github.com/conquERROR76/SparkNote/releases) · [v0.0.5 Yenilikleri](#v005-yenilikleri) · [Özellikler](#özellikler) · [Ekran Görüntüleri](#ekran-görüntüleri) · [Mimari](#mimari) · [Performans](#performans) · [Kurulum ve Derleme](#kurulum-ve-derleme)

</div>

---

## v0.0.5 Yenilikleri

**SparkNote v0.0.5**, aylık **0 TL** sunucu maliyetiyle her kullanıcının kendi Google Drive alanını kullanan **çift taraflı, uçtan uca şifreli eşitleme** sistemini getirir:

- **Google Drive `appDataFolder` Eşitlemesi:** Yalnızca SparkNote'a ait gizli uygulama klasörüne erişir; kişisel Drive dosyalarını listelemez, değiştirmez veya silmez.
- **Güvenli Çift Taraflı Birleştirme:** İlk bağlantıda cihazdaki notlar silinmez; hem cihazdaki notlar Drive'a yüklenir hem Drive'daki notlar cihaza indirilir.
- **Ayrı Eşitleme Parolası (AES-256-GCM):** Notlar, çizimler ve büyük ekler (1 MB'lık şifreli parçalar halinde) Google parolasından bağımsız bir parolayla cihazda şifrelenir.
- **Çakışma ve Bozulma Koruması:** İki cihaz aynı notu çevrimdışı düzenlediğinde iki sürüm de korunur; bozuk veriler veya farklı Google hesapları mevcut notların üzerine yazılmaz.
- **Kurulum ve Test Rehberi:** Tek seferlik Google Cloud OAuth kurulumu ve cihaz testi için [SparkNote-v0.0.5-Drive.md](dist/SparkNote-v0.0.5-Drive.md) dosyasına bakabilirsin.

---

## Özellikler

| Kategori | Öne Çıkan Yetenekler |
|---|---|
| ⚡ **Hızlı Yakalama & Asistan** | Güç tuşu / dijital asistan kısayoluyla anında not açma, otomatik ekran görüntüsü ve bağlam etiketi, kilit ekranında kör yakalama, ana ekran widget'ı ve ilk açılış kurulum rehberi. |
| ✏️ **Kalem, Tuval & PDF** | Aynı sayfada metin + vektör çizim, kareli/çizgili/noktalı ve koyu/açık kâğıtlar, sonsuz tuval, akıllı şekil düzeltme, PDF içe aktarma ve üzerine çizim, el yazısı OCR araması, bağlı kalem tanıma (Xiaomi Smart Pen, Focus Pen, S Pen, M-Pencil vb.) ve tuş atama. |
| 🎙️ **Ses Stüdyosu & Tekrar** | 48 kHz M4A, WAV, MP3 (yazılımsal Jump3r) ve FLAC kayıt, kayıt anında zaman damgalı not ekleme, çevrimdışı dikte, hızlandırılmış tekrar (Timelapse) ve MP4 dışa aktarma. |
| 🧠 **Üretkenlik & Organizasyon** | `[[Not Bağlantıları]]`, `☐` görev kutusu ve basılı tutarak madde işaretleri, ders çalışma kartları, 8 hazır şablon, çevrimdışı özetleyici & yazım denetimi, tek dokunuşla Sistem Alarmı ve Google Takvim etkinliği ekleme. |
| 🔒 **Güvenlik & Eşitleme** | AES-256-GCM + Android Keystore şifrelemesi, biyometrik uygulama kilidi, ayrı parolalı Gizli Kasa, şifreli dışa/içe yedekleme, QR + Wi-Fi/Bluetooth Radar ile izinli kopya paylaşımı ve Google Drive çift taraflı eşitleme. |
| 🌐 **Çift Dil & bykyo Tasarımı** | Varsayılan Türkçe ve tam İngilizce (TR / EN) dil desteği, `#0D0D0F` koyu zemin ve `#FFDD00` vurgu sarısı ile telefon ve tablet (bölünmüş ekran) uyumlu arayüz. |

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
      <img src="docs/images/settings-drive.png" alt="v0.0.5 Ayarlar ve Google Drive" width="100%" /><br />
      <sub><b>v0.0.5 Ayarlar & Google Drive</b> — Drive eşitleme, şifreli yedekleme ve gizli kasa</sub>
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

<details>
<summary><b>Telefon Ana Ekranı (Mobil Görünüm)</b></summary>
<p align="center">
  <img src="docs/images/phone-home.png" alt="Telefon Ana Ekranı" width="340" />
</p>
</details>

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

Düşük bellekli cihazları (2 GB RAM) hedefleyen mimariyle gerçek emülatör ölçümleri:

| Test Ortamı | Ortanca Soğuk Açılış | Bellek Kullanımı | Birim Testleri |
|---|---:|---:|---:|
| **2 GB RAM · Android 9 (API 28)** | `613 ms` | `~26 MB` | ✅ 28 / 28 |
| **8 GB RAM · Android 15 (API 35)** | `1.026 ms` | `~23 MB` | ✅ 28 / 28 |
| **Asistan Hızlı Yakalama (API 35)** | `339 ms` | — | ✅ Geçti |

Ayrıntılı test raporları ve cihaz doğrulama listesi: [TEST_RESULTS.md](TEST_RESULTS.md) · [CIHAZ_TESTI.md](CIHAZ_TESTI.md) · [PROJECT_SPEC.md](PROJECT_SPEC.md) · [UI_DESIGN_GUIDE.md](UI_DESIGN_GUIDE.md)

---

## Kurulum ve Derleme

**Gereksinimler:** JDK 17, Android SDK 36, Android Studio (veya Gradle CLI). Minimum desteklenen sürüm **Android 8.0 (API 26)**, paket kimliği `com.bykyo.sparknote`.

```powershell
# Hata ayıklama APK'sı, birim testleri ve R8 ile küçültülmüş test APK'sı
.\gradlew.bat assembleDebug testDebugUnitTest assembleBenchmark
```

- Geliştirme APK: `app/build/outputs/apk/debug/app-debug.apk`
- Küçültülmüş (R8) APK: `app/build/outputs/apk/benchmark/app-benchmark.apk`
- Soğuk açılış performans ölçümü:
  ```powershell
  .\Measure-Startup.ps1 -Serial <cihaz-seri-no> -Runs 5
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
