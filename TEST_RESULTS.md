# SparkNote v0.0.2 · 27 Aralık 2026

[APK](dist/SparkNote-v0.0.2.apk) · [Fiziksel cihaz kontrol listesi](CIHAZ_TESTI.md)

APK 2.774.480 bayt. Android 8 ve üzeri, target SDK 36. Yerel geliştirme anahtarıyla v2 imzası doğrulandı. SHA-256 özeti `1BF4E6CEA3C8CBDB80649DD639A01B5AF9F5ABDDEF0A2C40AB86C7A2CBA55BCA`.

## Bu sürümde ölçülenler

| Profil | Beş soğuk açılış (ms) | Ortanca | Son PSS |
|---|---|---:|---:|
| Lite, Android 9, 2 GB | 648, 739, 555, 598, 613 | 613 ms | 27 006 KiB |
| Ultra, Android 15, 8 GB, ilk seri | 1990, 1784, 1945, 1606, 1497 | 1784 ms | 23 735 KiB |
| Ultra, aynı oturum, ikinci seri | 1030, 1026, 1103, 983, 930 | 1026 ms | 23 071 KiB |

SwiftShader, WHPX ve paylaşılan bilgisayar kullanıldı. İlk yükleme her seride hariç tutuldu. Her denemede süreç durdurulup ana etkinlik başlatıldı. Küçük not arşivleri, farklı ekran çözünürlükleri ve sistem yükü nedeniyle gerçek cihaz sıralaması çıkarılamaz. Android 15'te asistan kısayoluyla açılan yakalama ekranı tek denemede 339 ms içinde göründü, klavye açıktı. Android 12 telefonda son metin zorla durdurma sonrasında korundu, sistem paylaşım hedefi yakalama ekranını açtı.

## Testler ve kapsam

- 11 JVM testi geçti. Çizgi kodlama, silgi, kement, Türkçe etiketler, çoklu ses zaman işaretleri ve yazılımsal MP3 dahil.
- Android 9 emülatöründe dört genel cihaz testi geçti. SQLite yazma ve okuma, 144 bin karakterden uzun Türkçe metni taşırken koruma ve arama, çizim, PDF/Markdown/HTML/DOCX/PNG/JPG/ZIP üretimi ve aynı cihaz içinde TLS aktarımı sınandı. Belge kontrolleri temel yapıyı doğrular. Her dış okuyucuda görsel uyumluluk ayrıca kontrol edilmeli.
- İki ayrı emülatörde koşullu aktarım testi ayrıca çalıştırıldı. Test, ADB tüneli üzerinden iki uygulama örneğiyle eşleşme kodlarını karşılaştırdı. Alıcıda çizimler ve özgün metin yeni kimlikle kaydedildi. Düzenlenen kopya kaynak metni değiştirmedi. Gerçek Wi-Fi keşfi, kamerayla QR ve Bluetooth doğrulanmadı.
- Geliştirme derlemesinde beyaz kareli kâğıt, çizim ve metin birlikte kaydedilip tekrar açıldı. 0.0.1 notları güncelleme sonrasında göründü. PDF ve H.264 MP4 oluşturuldu. 720 × 1280 MP4 içinde 39 kare doğrulandı. M4A ve 48 kHz MP3 üretildi. Emülatör mikrofonu kapalıydı, gerçek kayıt kalitesi değerlendirilmedi.
- Geliştirme sürümünün sınırları ve cihazda denenmesi gereken işlevler [README](README.md) ve [cihaz kontrol listesinde](CIHAZ_TESTI.md) bulunuyor. Harici medya dosyaları uygulama içi şifreleme kapsamında değildir. Fiziksel cihazlar denenene kadar hassas veri kullanma.

---

# SparkNote v0.0.1 · 27 Aralık 2026

Test APK’sı `dist/SparkNote-v0.0.1.apk`. R8 küçültmesi açık, yerel geliştirme imzası doğrulandı. SHA-256 özeti `91BD085F580360E127378C005FDE83B51B7D4A756A1CA84467697DD095CCAEFE`.

## Tablet ölçümleri

| Emülatör | Android | Ekran | Soğuk açılışlar (ms) | Ortanca | PSS |
|---|---|---|---|---:|---:|
| SparkNote_Lite, 2 GB, 2 çekirdek | 9 / API 28 | 1280 × 800 | 1421, 1264, 691, 569, 594 | 691 ms | 24 819 KiB |
| SparkNote_Ultra, 8 GB, 6 görünür çekirdek | 15 / API 35 | 2560 × 1600 | 756, 712, 708, 816, 731 | 731 ms | 20 670 KiB |

Ölçüm betiği ilk açılışı hariç tutar. Beş denemenin her birinde uygulamayı zorla durdurup Android Activity Manager TotalTime değerini okur. PSS son açılıştan sonraki tek bellek örneğidir. Cihazlarda az sayıda not vardı. İlk yükleme, büyük arşiv, kare süreleri ve yoğun medya ayrı ölçülmelidir.

İki profil de WHPX ve SwiftShader kullanır. Çözünürlük, sistem imajı, makine yükü ve çekirdek sayısı farklıdır. Bu örneklerle gerçek cihazların hız sıralaması çıkarılamaz.

## Doğrulanan akışlar

- Beş JVM testi geçti. TR/EN başlık, hatırlatıcı zamanı, klasör döngüleri, 10 bin derinliğinde ağaç ve görsel örnekleme denetlendi.
- Her iki tablet profilinde yeni not yazıldıktan hemen sonra aynı komut dizisinde uygulama zorla durduruldu. Yeniden açılışta LiteFinal987Z ve SonHarf9876Z eksiksiz bulundu.
- Geliştirme sırasında iki tablette de Android asistan tuşu olayı ile yakalama ekranı açıldı ve sistem klavyesi görüntülendi. Önceki derlemede tekil ekrana geliş süreleri 203 ve 264 ms idi. Fiziksel güç tuşu ve üretici ayarları sınanmadı.
- Android 15'te asistanın ekran görüntüsü nota eklendi. Önizleme hatası düzeltildikten sonra aynı kayıt hem kartta hem editörde açıldı.

## Kalan doğrulama

Kilit ekranı, fiziksel kamera, bildirimlerin yeniden başlatma sonrası davranışı, büyük kütüphane performansı ve gerçek cihaz testleri bekliyor. SQLite yazma işlemi tamamlanmadan sistem sonlandırılırsa son değişiklik kaybolabilir.

## Telefon testi

Android 12 / API 31, 2 GB, 1080 × 2400 emülatöründe SonUygulamalar42Y yazılıp uygulama son uygulamalardan yukarı kaydırıldı. Görev listeden çıktı. Yeniden açıldığında son Y dahil metin korundu. Bu tek yeniden açılışta TotalTime 3573 ms ölçüldü. Telefon performansı ayrıca incelenmeli.
