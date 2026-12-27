# SparkNote hesap servisi • v0.0.4 önizleme

Bu sürümle birlikte sunucu kodu gelir. Ortak bir üretim adresi tanımlı değildir. Hesap kullanmayan kurulumlar ağ bağlantısı olmadan çalışır.

## Çalıştırma

Node.js 24 ile harici paket kurulumu gerekmez. Proje kökünde PowerShell örneği aşağıdadır.

```powershell
node --test server/server.test.mjs
$env:SPARK_DB = "$PWD/server/spark.sqlite"
$env:SPARK_SIGNUP = "1"
$env:PORT = "8791"
node server/server.mjs
```

Servis yalnızca 127.0.0.1 üzerinden dinler. Android dağıtım paketi geçerli sertifikalı bir HTTPS uç noktası bekler. Alan adını TLS sonlandıran bir ters vekile yönlendirip bu porta ilet. Caddy örneğinde alan adını kendi adresinle değiştir.

```caddyfile
notes.example.org {
    reverse_proxy 127.0.0.1:8791
}
```

Yeni hesaplar yalnızca SPARK_SIGNUP=1 iken açılır. Özel dağıtımda kayıt sırasında erişimi ağ düzeyinde sınırla ve kayıtlar bittiğinde bu ayarı kapatıp servisi yeniden başlat. Herkese açık üretim dağıtımı için ayrı erişim ve kötüye kullanım denetimleri, ters vekilde istek boyutu, eşzamanlılık ve hız sınırı, depolama takibi, yedekleme ve güvenlik incelemesi gerekir. Büyük yüklemeler sunucuda belleğe alınır. Not başına 128 MiB, hesap başına 2 GiB sınırı vardır. SQLite verisini kalıcı diskte tut, WAL açıkken tutarlı SQLite yedeği al.

## Cihazlar

1. Ayarlar → Hesap ve veriler → SparkNote hesabı → Yeni hesap oluştur.
2. Sunucu adresini, kullanıcı adını ve en az 10 karakterli benzersiz parolayı gir. Aynı sunucuda her cihaz için aynı adı kullan. E-posta gerekmez.
3. Yerel notların hesaba eklenmesini onayla. İkinci cihazda Giriş yap seçeneğini kullan.
4. İlk girişte, ana listeye dönünce ve liste açıkken yaklaşık dakikada bir eşitleme yapılır. Ayarlarda Şimdi eşitle düğmesi de var. Uygulama kapalıyken çalışan sistem işi yoktur.
5. Çıkış yerel notları korur. Başka bir hesapla yanlışlıkla paylaşımı önlemek için kütüphane ilk sunucu ve kullanıcı adına bağlı kalır. Oturum 30 gün geçerlidir. Parola sıfırlama ve hesap silme akışları bu önizlemede yoktur.

## Veri kapsamı

Notlar, klasörler, defterler, gelen kutusu, çöp durumu, yazı, çizimler, sayfa ayarları, görseller, sesler, PDF ve kasadaki şifreli metinler taşınır. Kayıt geçmişi, bildirimler, sabitlemeler, klasör kilidi ayarları, widget ve kart çalışma durumu cihazda kalır. Klasör kilidi diğer cihazda yeniden kurulmalıdır. Hassas metinlerde ayrı parolalı kasayı kullan.

Android istemcisi verileri yüklemeden önce şifreler. Sunucu kullanıcı adını, not kimliklerini, sürümleri, silme işaretlerini ve veri boyutlarını görür. Aynı not iki cihazda değiştirilmişse yerel sürüm ayrı bir kopyaya ayrılır. Bu kopya sonraki eşitlemede yüklenir. Parolayı kaybetmek diğer cihazda erişimi engeller. Ayrıca ayrı bir parolayla çevrimdışı yedek tut.

## Yerel otomasyon

Debug uygulama kimliği com.bykyo.sparknote.dev olarak ayrılmıştır. Sadece debug sürümü 127.0.0.1 adresinde şifresiz HTTP ile test edilebilir. Emülatörlerde adb reverse tcp:8791 tcp:8791 kullanılır. SyncDeviceTest içinde aynı fixture ile sırasıyla birinci cihazda send, ikinci cihazda receive, birinci cihazda verifyReturn çalıştırılır. Testler gerçek hesap veya kullanıcı verisi gerektirmez.

