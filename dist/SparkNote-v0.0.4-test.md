# SparkNote v0.0.4 • Cihaz kontrolü

Mevcut uygulamayı kaldırmadan APK’yı üzerine kur. Önce önemsiz deneme notlarıyla ilerle. Yedek parolası ve kasa parolası sıfırlanamaz.

## Redmi Note 13 Pro 5G

1. Ayarlar → Hesap ve veriler → Şifreli yedekle. Dosyayı uygulamanın dışında sakla. Pad 6’ya kopyala, önce yanlış, sonra doğru parolayla aç. Yanlış parola kayıt oluşturmamalı. Doğru parolayla metin, görsel, ses, PDF ve çizimleri karşılaştır. Tekrar içe aktarma kopya oluşturur.
2. Gizli kasada özel bir metin kaydet. Uygulamadan çık, tekrar gir. Metin aramada ve widget’ta görünmemeli. Kasadaki düzenlemeler için Kaydet ve kilitle düğmesini kullan.
3. Ana ekrana Hızlı Not widget’ını ekle. Not ve görev kaydet. Son not kısayolunu kontrol et.
4. Bir notta son kelimeyi yazınca uygulamayı son kullanılanlardan kapat. Eksik harf varsa kaç harf olduğunu bildir. Geçmiş oynatıcısından önceki ana dön ve ayrıca kopya kaydet.
5. Matematik adlı not aç. İkinci bir notta [[Matematik]] yaz. İleri ve geri bağlantıyı dene.

## Xiaomi Pad 6

1. + düğmesine uzun basıp çok sayfalı PDF aç. İkinci sayfaya kalemle yaz. Yakınlaştır, tekrar aç, çizimin yerini kontrol et. Notlu PDF dışa aktarımını başka bir okuyucuda aç.
2. Boş bir notta kalemi ve sonsuz tuvali aç. İki parmakla kaydırıp yakınlaştır. Tuvalin soluna ve yukarısına çiz. Klavyeye dönüp tekrar çizime geç. Kalem gecikmesi, avuç içi ve çizgi kayması önemli.
3. Akıllı şekilleri etkinleştir. Daire, kare ve ok çizip uçta biraz bekle. El yazısıyla İstanbul yazıp büyüteçten tarat. Türkçe karakterleri kontrol et.
4. Cornell şablonuna Soru: Türkiye'nin başkenti? ve bir alt satıra Cevap: Ankara yaz. Çalışma kartını çevir. Uçak modunda uzun not özetini ve “herşey” düzeltmesini dene.

## Hesap hizmeti

Hesap ve eşitleme için yayımlanmış SparkNote HTTPS adresi gerekir. Rastgele sunucu adresi kullanma. Şu anda cihazlar arasında taşımak için şifreli yedek kullanılabilir.

## Doğrulama

- 26 JVM birim testi ve Node.js servis testi geçti.
- API 28, 2 GB, 1280×800 ve API 35, 8 GB, 2560×1600 emülatörlerinde dağıtım APK’sı v0.0.2 üstüne kuruldu ve açıldı. Önceki v0.0.3.1 ile imza aynı.
- Ayrı debug paketinde yerel servise iki cihazdan bağlantı, kayıt, oturum açma, gidiş dönüş eşitleme, çakışma kopyası ve çıkış sınandı. Örnek notta Türkçe metin, çizgi, ikili ek ve iki sayfalık PDF kullanıldı.
- Şifreli yedek geri yükleme, yanlış parola ve kesik dosyada kayıtların korunması sınandı. Bu testler fiziksel kalem gecikmesini veya gerçek internet koşullarını ölçmez.

