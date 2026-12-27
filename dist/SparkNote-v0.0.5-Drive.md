# SparkNote v0.0.5 • Google Drive kurulumu ve test

## Bir kez yapılacak Google Cloud ayarları

Bu önizleme için Google Cloud projesi oluşturma veya yapılandırma yetkisi gerekiyor. Bunu yalnızca uygulama sahibi yapar. Kullanıcıların kendi Cloud projelerini açması gerekmez.

1. [Google Cloud Console](https://console.cloud.google.com/projectcreate) içinde SparkNote için kalıcı bir proje seç veya oluştur. Başka uygulamalarla ortak izin kullanma. [Google Drive API](https://console.cloud.google.com/apis/library/drive.googleapis.com) sayfasından API’yi etkinleştir.
2. [Google Auth Platform](https://console.cloud.google.com/auth/overview) bölümünde uygulama adını SparkNote olarak gir ve destek iletişimini ayarla. [Audience](https://console.cloud.google.com/auth/audience) bölümünde kişisel hesaplar için External seç. Testing durumunda deneyeceğin Google hesabını test kullanıcılarına ekle.
3. [Data Access](https://console.cloud.google.com/auth/scopes) üzerinden yalnızca https://www.googleapis.com/auth/drive.appdata kapsamını ekle. Tam Drive izni verme.
4. [Clients](https://console.cloud.google.com/auth/clients) bölümünde Android türünde OAuth istemcisi oluştur. Paket adı ve SHA-1 aşağıda. Bu değerler yayımlanan önizleme APK’sına ait.

```text
com.bykyo.sparknote
AA:06:03:A7:E2:59:49:4B:C8:EE:99:A6:47:6E:4B:89:8A:54:98:69
```

Google yetkilendirmesi paket ve imzayla eşleşir. Web istemcisi, servis hesabı, özel anahtar veya Google parolası gerekmiyor. Play imzasına geçilirse aynı Cloud projesinde yeni SHA-1 için Android istemcisi tanımlanmalı. Debug paketinin sonunda .dev bulunur ve ayrı bir kayda ihtiyaç duyar.

## Redmi ve Pad 6 ile deneme

- Uygulamayı kaldırmadan güncelle. İki cihazdan ayrı ayrı Ayarlar → Şifreli yedekle ile yedek al. Deneme için öncelikle ayrı bir Google test hesabı ve örnek notlar kullan. Bağlantıyı onayladığında gerçek kütüphanedeki tüm notların da şifrelenerek o hesaba ekleneceğini unutma.
- Çevrimdışıyken telefonda Telefon A ve tablette Tablet B notunu hazırla. İki ayrı cihaza aynı başlıkta farklı içerikli birer not da ekle.
- İlk cihazda Ayarlar → Hesap ve veriler → Google Drive’a bağlan. Google onay ekranında yalnızca uygulamanın kendi verilerine erişim beklenir. Normal Drive dosyalarına geniş erişim istenirse vazgeç.
- Hesabı ve iki taraftaki kayıt sayılarını kontrol et. Yeni, uzun ve benzersiz bir eşitleme parolası belirle. Parolayı güvenli yerde sakla. Google parolanı girme. Birleştir ve otomatik eşitle düğmesine bas, tamamlanma bilgisini bekle.
- İkinci cihazda aynı Google hesabını seçip aynı eşitleme parolasını gir. İlk cihazda Şimdi eşitle’ye dokun. İki not ve iki ayrı aynı başlıklı kayıt iki cihazda da olmalı.
- Ortak bir notu uçak modunda iki cihazda farklı düzenle. İnterneti açıp iki tarafta eşitle ve ilk cihazı tekrar eşitle. İki sürümden biri çakışma kopyası olarak görünmeli. Üçüncü eşitlemede yeni kopya oluşmamalı.
- PDF’ye çizim ekle, ses ve fotoğraf aktarımını dene. Büyük ek aktarımı sırasında internet kesilirse bağlantı gelince yeniden eşitle.
- Bağlantıyı kes. Cihazda notlar kalmalı. Google erişimini tamamen iptal etmek için ayrıca Google Hesabı bağlantı ayarlarını kullan.

## Sınırlar

- Yalnızca SparkNote’un gizli uygulama alanı kullanılır. Normal Drive klasörlerindeki PDF, Dokümanlar veya diğer notlar otomatik olarak içe aktarılmaz. Sürümler ve ekler şifrelenir. Drive dosya boyutlarını, kayıt kimliklerini, sürüm ilişkilerini ve zamanlarını görebilir.
- Otomatik eşitleme kütüphane ön plandayken yaklaşık dakikada bir çalışır. Düzenleyici açıkken veya uygulama kapalıyken sürekli çalışmaz. Ayarlar üzerinden elle tetiklenebilir.
- Bağlantı kesilince bu cihazdaki eşitleme anahtarı kaldırılır, kütüphane aynı Google hesabına bağlı kalır. Parola kurtarma yoktur. İlk eşitleme bitmeden ikinci cihazda yeni bir kasa oluşturma.
- Klasörler, defterler, gelen kutusu, çöp durumu, gizli kasa metinleri, çizimler, PDF, görseller ve sesler taşınır. Kilit, hatırlatıcı, işlem geçmişi, kart ilerlemesi ve widget ayarları cihazda kalır.
- Drive’da kalıcı silme yapılmaz. Çöpe taşıma ve geri alma eşitlenir. Çöpü boşaltmak diğer cihazlardaki dosyaları kalıcı olarak silmez. Eski sürümler ve tamamlanmamış aktarım parçaları kota kullanabilir. Drive ayrı bir çevrimdışı yedeğin yerini tutmaz.
- Hesap sunucusu ve Drive aynı anda açık tutulmaz. Birini kullanmak için diğerinden çıkış yap. Bu sürüm çok kullanıcılı canlı ortak düzenleme sağlamaz.

[Android yetkilendirmesi](https://developer.android.com/identity/authorization) · [Uygulama veri klasörü](https://developers.google.com/workspace/drive/api/guides/appdata) · [OAuth kurulumu](https://developers.google.com/workspace/guides/configure-oauth-consent)


## Doğrulama durumu

28 birim testi geçti. İki emülatörde ayrı yerel veritabanları ve sahte uygulama alanıyla birleştirme, çakışma, tekrar eşitleme, yanlış parola, farklı hesap, büyük ek ve bozuk parça senaryoları geçti. APK v0.0.4 ile aynı imzayı taşıyor. API 28 emülatöründe eski Play Hizmetleri için uyarı doğrulandı. API 35 emülatöründe Google hesap ekleme ekranı “Something went wrong” hatası verdi. Gerçek hesapta izin verme, yükleme ve indirme doğrulanmadı.
