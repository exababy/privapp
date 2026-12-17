# Personel Listesi

Android için personel listesi uygulaması. Veriler kendi **SQL sunucunuzda**, fotoğraflar kendi
**Google Drive** hesabınızda saklanır. Uygulama bu ikisine doğrudan bağlanır; arada başka bir
sunucu yoktur. Tüm bağlantı bilgileri uygulamanın **Ayarlar** ekranından girilir.

## Özellikler

- Personel listesi: fotoğraf, isim soyisim, telefon; arama, aşağı çekip yenileme, tek dokunuşla arama
- Personel ekleme / düzenleme / silme; fotoğrafı galeriden seçme veya kamerayla çekme
- **Çalışanlar / Ayrılanlar**: işten çıkan personel silinmez; kaydındaki "İşten çıkar" düğmesiyle
  Ayrılanlar sekmesine taşınır, "Geri al" ile yeniden çalışanlara alınır
- **Kutular**: Ayarlardan forma yeni kutu ekleme, yeniden adlandırma, sıralama, silme
- **API Kuralları**: seçilen kutudaki veriyi bir API adresine gönderip yanıtı başka bir kutuya yazma
- MySQL / MariaDB, Microsoft SQL Server ve PostgreSQL desteği

## Kurulum

`app-release.apk` dosyasını telefona kopyalayıp açın (bilinmeyen kaynaklardan yüklemeye izin
vermeniz istenir). Android 8.0 ve üzeri gerekir.

### 1. SQL bağlantısı

**Ayarlar > SQL Bağlantısı** bölümünde sunucu türünü, adresi, portu, veritabanı adını, kullanıcı
adını ve parolayı girip **Kaydet ve bağlantıyı test et** düğmesine dokunun. Gerekli tablolar
kendiliğinden oluşturulur:

| Tablo | İçerik |
| --- | --- |
| `personel` | `id`, `ad_soyad`, `telefon`, `foto_id` (Drive dosya kimliği), `ayrilma_tarihi` (işten ayrılma tarihi, `yyyy-AA-gg`; çalışanlarda boş) ve eklediğiniz her kutu için bir `ek_...` kolonu |
| `personel_ayar` | Kutu tanımları ve API kuralları (JSON). Aynı veritabanına bağlanan tüm cihazlar aynı ayarları görür |

Dikkat edilecekler:

- Veritabanının önceden oluşturulmuş olması ve kullanıcının tablo oluşturma / değiştirme yetkisinin
  bulunması gerekir.
- Sunucu telefondan erişilebilir olmalıdır (uzak bağlantı izni, güvenlik duvarı, port yönlendirme).
  Paylaşımlı hosting firmalarının çoğu uzak MySQL bağlantısını varsayılan olarak kapalı tutar.
- SQL Server için "SQL Server kimlik doğrulaması" (kullanıcı adı + parola) ve TCP/IP protokolü açık
  olmalıdır. Adlandırılmış örnek için sunucu adresini `SUNUCU\ORNEK` biçiminde yazın.

### 2. Google Drive

Fotoğrafları Drive'a yükleyebilmek için bir kez Google Cloud'da kendi istemci bilgilerinizi
oluşturmanız gerekir (ücretsizdir):

1. <https://console.cloud.google.com> adresinde bir proje oluşturun.
2. **API'ler ve Hizmetler > Kitaplık** bölümünden **Google Drive API**'yi etkinleştirin.
3. **OAuth izin ekranı**nı doldurun (kullanıcı türü: Harici) ve yayın durumunu **Üretimde** yapın.
   "Test" durumunda bırakırsanız bağlantı 7 günde bir kopar.
4. **Kimlik bilgileri > Kimlik bilgisi oluştur > OAuth istemci kimliği** adımında uygulama türü
   olarak **TV'ler ve sınırlı girişli cihazlar** seçin.
5. Oluşan **istemci kimliği** ve **istemci gizli anahtarını** uygulamada
   **Ayarlar > Google Drive** bölümüne yazıp **Google hesabına bağlan** düğmesine dokunun.
6. Uygulama bir kod gösterir. **Kodu kopyala ve Google'ı aç** düğmesiyle açılan sayfaya kodu
   yapıştırın, hesabınızı seçip izin verin ve uygulamaya dönün.

Uygulama yalnızca kendi yüklediği dosyalara erişir (`drive.file` izni); Drive'ınızdaki diğer
dosyaları göremez. Fotoğraflar `Personel Fotograflari` klasörüne yüklenir. Fotoğrafları birden çok
cihazda görmek için tüm cihazlarda aynı istemci bilgileri ve aynı Google hesabı ile bağlanın.

### 3. Kutular

**Ayarlar > Kutular** bölümünden forma yeni kutular (örneğin Departman, Görev, E-posta)
ekleyebilirsiniz. Fotoğraf, İsim Soyisim ve Telefon kutuları sabittir. Bir kutuyu silmek, o
kutuya yazılmış tüm verileri de siler.

### 4. API Kuralları

**Ayarlar > API Kuralları** bölümünde her kural için şunları seçersiniz:

1. **Kaynak kutu** – hangi kutudaki veri kullanılacak. Bu değer adreste, başlıklarda ve gövdede
   `{deger}` yazan yere konur.
2. **API** – metot, adres, isteğe bağlı başlıklar (örneğin `Authorization: Bearer ANAHTAR`) ve gövde.
3. **Hedef kutular** – yanıtın yazılacağı kutu ya da kutular. Yanıt JSON ise içinden alınacak alanı
   `data.ad`, `data[0].ad` veya `sonuclar[0].deger` biçiminde yazabilirsiniz; boş bırakılırsa yanıtın
   tamamı yazılır. Alan bir nesneyi gösteriyorsa (örneğin yalnızca `data`) içindeki tüm alanlar
   tek kutuya alt alta `AD = değer` satırları olarak yazılır. Birkaç alanı aynı satırda birleştirmek
   için alanları süslü parantezle yazın: `{data.ADI} / {data.SOYADI}` → `MEHMET / GÜLER` (aradaki
   metin olduğu gibi kalır). **Kutu ekle** ile aynı kurala başka satırlar ekleyerek tek istekle yanıtın farklı
   alanlarını farklı kutulara yazdırabilirsiniz. Seçilen alanlardan biri yanıtta yoksa kural hata
   verir ve hiçbir kutuya yazmaz.

Diğer kutuların değerleri de `{ad_soyad}`, `{telefon}`, `{ek_...}` yer tutucuları ile
kullanılabilir. Kural ekranındaki **Test et** düğmesi kuralı kaydetmeden dener.
Test sonucunda yanıttaki alanlar listelenir; bir alana dokunup yazılacağı kutuyu seçerseniz
hedef satırı kendiliğinden doldurulur, alan yolunu elle yazmanız gerekmez. Dolu bir kutu
seçildiğinde alanı yanına (aynı satıra) eklemek ya da yerine yazmak sorulur.

Kurallar üç şekilde çalışır:

- Personel formunda **API işlemleri** altındaki düğme ile,
- "Kaydederken otomatik çalıştır" açıksa, personel kaydedilirken boş hedef kutusu varsa kendiliğinden
  (dolu kutulara dokunmaz),
- Kural listesindeki ▶ düğmesi ile tüm personel için toplu olarak.

## Geliştirme

```
./gradlew assembleRelease        # app/build/outputs/apk/release/app-release.apk
./gradlew testDebugUnitTest      # birim testleri
```

Veritabanı testleri gerçek bir sunucuya karşı çalışır; sunucu bilgisi verilmezse atlanır:

```
PRIVAPP_TEST_MYSQL="host:port:veritabani:kullanici:parola" \
PRIVAPP_TEST_POSTGRES="host:port:veritabani:kullanici:parola" \
PRIVAPP_TEST_MSSQL="host:port:veritabani:kullanici:parola" ./gradlew testDebugUnitTest
```

APK, depodaki `signing/privapp.jks` anahtarı ile imzalanır; böylece her derleme önceki sürümün
üzerine güncelleme olarak kurulabilir. Kendi anahtarınızı kullanmak için kök dizine
`keystore.properties` dosyası koyun (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`).
