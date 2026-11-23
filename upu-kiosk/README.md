# upu-kiosk — Kiosk / Cihaz Yönetimi (v1.3.1)

## v1.3.1
- Kiosk kilidi **kapalı / duraklatılmış** iken Wi-Fi, mobil ağ, hesap ekleme, APK kurma ve USB dosya
  aktarımı serbest; tablet normal kullanılır. Kilit açılınca yasaklar geri gelir.
- Fabrika sıfırlama, güvenli mod ve yeni kullanıcı ekleme yasakları her durumda kalır.
- "Wi-Fi ağını tanımla" artık bağlantının kurulup kurulmadığını söyler.


## v1.3: Bilgisayarsız kurulum
APK'ya tablette dokunarak kurulur. **`qa/app-qa.apk`** kullanın (`debug` APK dokunarak kurulamaz).

**Hafif kiosk (hemen):** Kurulunca PIN ve uygulama seçilir; upu-kiosk ana ekran olur, seçili
uygulamayı açar, kapanınca yeniden açar. Android'in *uygulama sabitleme* özelliği + ekran kilidi
PIN'i ile operatör uygulamadan çıkamaz. Yönetici menüsü > *Hafif kiosk ayarları* adım adım anlatır.
Bu modda Wi-Fi / fabrika sıfırlama koruması yoktur.

**Tam kilit (bilgisayarsız):** Yönetici menüsü > *Tam kilit kurulumu*.
Gerekenler: Android 11+, Wi-Fi, **Shizuku** uygulaması (APK: github.com/RikkaApps/Shizuku/releases).
1. Tablette bütün hesapları kaldırın.
2. Shizuku'yu kurun. Geliştirici seçenekleri > Kablosuz hata ayıklama AÇIK.
3. Shizuku > Kablosuz hata ayıklama ile başlat > Eşleştirme kodunu girin > Başlat.
4. upu-kiosk > Yönetici menüsü > Tam kilit kurulumu > *İzin iste* > *Kurulumu tamamla*.
Bitince tam kilit (v1.2'deki her şey) devreye girer; Shizuku silinebilir, kablosuz hata ayıklama kapatılabilir.

---

# v1.2 notları

## v1.2'de yeni
- **Ad:** Uygulamanın adı `upu-kiosk` (ana ekranda ve kiosk ekranında).
- **Kilidi kapat gerçekten serbest bırakır:** Kilit kapatılınca kiosk ana ekran olmaktan çıkar,
  tabletin kendi ana ekranı, bildirim paneli ve diğer uygulamalar kullanılabilir. Yönetici yetkisi
  korunur; tekrar kilitlemek için *upu-kiosk* → *Yönetici menüsü* → PIN → *Kiosk kilidini aç*.
- **Duraklatma = 15 dk serbest kullanım:** Süre dolunca (veya tablet yeniden başlayınca) kilit
  kendiliğinden geri gelir.
- Koruma kısıtlamaları (Wi-Fi değiştirme, fabrika sıfırlama, USB dosya aktarımı, bilinmeyen
  kaynaktan kurulum) kilit kapalıyken de devam eder.

## Fabrikaya göndermeden önce
1. Tablet, `app-debug.apk` ile kurulu olmalı (ADB açık kalır, gerektiğinde uzaktan kurtarılabilir).
2. Kilitlenecek uygulamayı seçin, PIN'i belirleyin. **PIN'i ve tablet seri numarasını not edin.**
3. Pil: Ayarlar → Pil → Uygulama başlatma → upu-kiosk ve kilitli uygulama için *Manuel yönet* (Honor).
4. Fabrika Wi-Fi'ını tanımlayın (yönetici menüsü). Wi-Fi ayarları operatöre kapalıdır.
5. Tableti yeniden başlatın: kilit ekranı gelmeden kilitli uygulama açılmalı.
6. Kilitli uygulamanın uygulama içi güncellemesi varsa: bilinmeyen kaynaktan kurulum kapalı olduğu
   için **uygulama kendini güncelleyemez**. Güncellemeyi ADB ile yapın: `adb install -r <apk>`.

### PIN unutulursa (yalnızca debug sürüm, bilgisayar + kablo gerekir)
```
adb shell run-as io.upu.kiosk rm shared_prefs/kiosk_admin.xml
adb reboot
```
Tablet açılınca yeni PIN istenir. (Kilit ayarı da varsayılana, yani *açık* duruma döner.)

---

# Önceki sürüm notları (v1.1)

## v1.1'de yeni
- **Ad ve ikon:** Uygulama adı `upu-mdm`, upu logosu ikon olarak.
- **Kilitlenecek uygulamayı seçme:** Yönetici menüsü → *Kilitlenecek uygulamayı seç*. Tabletteki
  uygulamalar listelenir (Ayarlar, tarayıcılar, uygulama mağazaları listede yoktur). Tek APK her
  uygulama için kullanılır; derlemede paket adı vermek gerekmez.
- **Kiosk kilidini kapat / aç:** Tablet normal kullanıma döner ama **yönetici yetkisi silinmez**.
  Tekrar açmak için ADB gerekmez: tablette *upu-mdm* uygulamasını açın → *Yönetici menüsü* → PIN →
  *Kiosk kilidini aç*. (Kilit kapalıyken de Wi-Fi ayarları ve fabrika sıfırlama kapalı kalır.)
  Kilidi kapattıktan sonra Android "ana ekran uygulaması seçin" diye sorabilir: tabletin kendi
  ana ekranını seçip **Her zaman** deyin.
- **upu-kiosk'u tamamen kaldır:** Yalnızca cihaz iadesi/sıfırlama içindir; yetkiyi siler, tekrar
  kurulum için ADB veya QR gerekir.
- **Sabit test imzası:** `debug` ve `qa` derlemeleri `keys/test-signing.jks` ile imzalanır. Böylece
  yeni sürüm eskisinin üstüne kurulur ve yönetici yetkisi korunur:
  `adb install -r -t app-debug.apk`. Bu anahtar yalnızca TEST içindir; sahada release anahtarı kullanın.

> Uygulama kimliği (`io.upu.kiosk`) değişmedi; ADB komutları ve QR aynen geçerli.

---

# Kurulum ve test rehberi

"upu.io HMI Tablet Kiosk Modu — Geliştirme Dökümanı"na birebir uyan Android projesi.
Paket: `io.upu.kiosk` · Kotlin + Jetpack Compose · minSdk 28 · targetSdk 36

> **Altın kural:** Test tabletine önce **debug** build yükleyin. Debug build `testOnly`'dir,
> ADB'yi kapatmaz ve Device Owner ADB ile kaldırılabilir. Release build'i yalnızca
> yönetici menüsü ve "Kiosk'u tamamen kaldır" debug'da test edildikten sonra yükleyin.

---

## 0. Önce Faz 0: Honor uyumluluk testi (kod yazmadan, ~yarım gün)

Bu adım MagicOS'un Device Owner + kilit modunu desteklediğini kanıtlar. Başarısızsa hazır MDM'e dönülür.

1. Tableti fabrika ayarlarına döndürün. **Google hesabı / HONOR ID eklemeyin**, ekran kilidi koymayın.
2. Geliştirici seçenekleri → USB hata ayıklama'yı açın.
3. TestDPC APK'sını indirin: https://github.com/googlesamples/android-testdpc/releases
4. ```bash
   adb install TestDPC.apk
   adb shell dpm set-device-owner com.afwsamples.testdpc/.DeviceAdminReceiver
   ```
5. TestDPC'de **Lock task** bölümünden bir uygulamayı kilitleyin; **User restrictions** bölümünden
   `DISALLOW_CONFIG_WIFI`'ı açın. Kaydırma hareketleri, bildirim paneli, Wi-Fi ayarları test edilir.
6. Bitince TestDPC'yi kaldırın (TestDPC içinden "Remove device owner") veya fabrika sıfırlaması yapın.
   Bizim kiosk ancak cihazda **başka Device Owner yokken** kurulabilir.

---

## ★ QR ile kurulum (önerilen saha yöntemi — bilgisayar/ADB gerekmez)

Tablet fabrika ayarlarındayken karşılama ekranına **6 kez dokunulur** → QR okuyucu açılır → QR okutulur.
Tablet Wi-Fi'a bağlanır, Kiosk APK'sını indirir, **Device Owner** yapar; Kiosk da upu.io HMI APK'sını
indirip **sessizce kurar**. Teknisyen sadece yönetici PIN'ini belirler.

### A. Hazırlık (bir kez, bilgisayarda)

1. **qa** APK'sını derleyin (QR ile kurulabilir, ADB açık kalır — test tabletleri için):
   ```bash
   ./gradlew assembleQa          # app/build/outputs/apk/qa/app-qa.apk
   ```
   Sahaya gidecek son sürüm için `assembleRelease` kullanın (ADB'yi kapatır).
   > `debug` APK QR ile **kurulamaz** (testOnly olduğu için).
   > keystore.properties yoksa qa build debug anahtarıyla imzalanır. Device Owner yalnızca aynı anahtarla
   > güncellenebildiği için sahaya geçmeden önce release anahtarına geçin ve tableti yeniden kurun.

2. İki APK'yı **HTTPS** üzerinden indirilebilir bir yere koyun (şirket sunucusu, S3, GitHub Release vb.):
   - Kiosk: `app-qa.apk` (veya `app-release.apk`)
   - upu.io HMI APK'sı
   Adres tarayıcıda açıldığında doğrudan dosya inmeli (giriş sayfası, yönlendirme ekranı olmamalı).

3. QR'ı üretin:
   ```bash
   pip install "qrcode[pil]"
   cd tools
   python3 make_provisioning_qr.py \
     --kiosk-apk ../app/build/outputs/apk/qa/app-qa.apk \
     --kiosk-url https://SUNUCU/kiosk/app-qa.apk \
     --hmi-apk   /yol/upu-hmi.apk \
     --hmi-url   https://SUNUCU/hmi/upu-hmi.apk \
     --wifi-ssid KURULUM-AGI --wifi-password 'SIFRE'
   ```
   Çıktı: `provisioning_qr.png` (yazdırın veya ekranda gösterin) ve `provisioning.json`.

   - Varsayılan olarak **APK özeti** kullanılır: Kiosk APK'sı her değiştiğinde QR'ı yeniden üretin.
     Bunun yerine imza özeti için keystore parmak izini verin (QR yeni sürümlerde de geçerli kalır):
     ```bash
     keytool -list -v -keystore upu-kiosk.jks -alias upu-kiosk   # "SHA256:" satırı
     python3 make_provisioning_qr.py ... --cert-sha256 AB:CD:...:EF
     ```
   - HMI APK'sı değişince QR'ı yeniden üretin (QR içindeki SHA-256 değişir).

### B. Tablette kurulum (~5 dk)

1. Tablet fabrika ayarlarında olmalı (kutudan yeni ya da Ayarlar → Sıfırla).
2. Karşılama ("Merhaba / Başlat") ekranında **boş bir yere art arda 6 kez dokunun**.
3. QR okuyucu açılır (bazı sürümlerde önce Wi-Fi seçtirir; seçin). QR'ı okutun.
4. Tablet ağa bağlanır, Kiosk'u indirir ve "Bu cihaz kuruluşunuz tarafından yönetilecek" der → **Kabul**.
5. Sihirbazın kalan adımlarında **hesap eklemeyin**, ekran kilidi koymayın.
6. Sihirbaz bitince Kiosk açılır → **yönetici PIN'ini belirleyin**.
7. Kiosk ekranında "upu.io indiriliyor… / kuruluyor…" görünür; bitince upu.io kilitli açılır.
8. Gerekirse yönetici menüsünden **fabrika Wi-Fi ağını** tanımlayın (QR'da kurulum ağı kullandıysanız).
9. Bölüm 6'daki kabul testleri.

### Güvenlik notu (K3)

QR'daki Wi-Fi şifresi **düz metindir**; QR'ı gören biri şifreyi okuyabilir. Öneri: QR'da ayrı bir
**kurulum ağı** (misafir ağı) kullanın, fabrika ağını kurulumdan sonra yönetici menüsünden tanımlayın.
Basılı QR'ı kurulum bitince saklayın veya imha edin.

### QR çalışmazsa

| Belirti | Sebep / Çözüm |
| --- | --- |
| 6 dokunuş QR okuyucuyu açmıyor | Tablet fabrika ayarlarında değil ya da MagicOS bu yolu desteklemiyor (GMS'siz sürüm). Bu durumda Bölüm 3'teki ADB yöntemi kullanılır. Önce Faz 0'da TestDPC'nin QR'ı ile deneyin. |
| "Yönetici uygulaması indirilemedi" | Adres HTTPS değil, dosyaya doğrudan inmiyor ya da Wi-Fi bilgisi yanlış. |
| "Checksum / sağlama hatası" | QR'daki özet APK ile uyuşmuyor → APK değişti, QR'ı yeniden üretin. |
| "Yönetici uygulaması eksik veya bozuk" | `debug` APK kullanılmış (testOnly). `assembleQa` veya `assembleRelease` kullanın. |
| Kiosk açıldı ama "upu.io kurulamadı" | HMI adresi/özeti hatalı, ağ yok veya HMI farklı anahtarla imzalı eski bir sürümün üstüne kuruluyor. Logcat: `adb logcat -s UpuKiosk` (qa build). 1 dk sonra kendisi tekrar dener. |
| HMI paket adı farklı | `gradle.properties` → `upuAppPackage` HMI'nın gerçek paket adı olmalı; değiştirince APK'yı ve QR'ı yeniden üretin. |

---

## 1. Projeyi derleme

1. Android Studio'da (güncel sürüm) bu klasörü **Open** ile açın, Gradle senkronizasyonunu bekleyin.
2. `gradle.properties` içinde `upuAppPackage` değerini upu.io HMI paket adıyla değiştirin.
   - Gerçek HMI APK'sı yoksa test için tablette yüklü zararsız bir uygulama (ör. hesap makinesi):
     `adb shell pm list packages | grep -i calc`
   - **Ayarlar veya tarayıcı paketini asla yazmayın.**
3. Debug APK:
   ```bash
   ./gradlew assembleDebug
   # çıktı: app/build/outputs/apk/debug/app-debug.apk
   ```
4. Release APK (sahaya gidecek olan):
   - Bir keystore üretin ve **kasada + iki yedekli** saklayın. Bu anahtar kaybolursa tüm tabletler
     sıfırlanıp yeniden kurulmak zorunda kalır.
     ```bash
     keytool -genkeypair -v -keystore upu-kiosk.jks -alias upu-kiosk -keyalg RSA -keysize 4096 -validity 10000
     ```
   - Proje köküne `keystore.properties` (repo'ya EKLEMEYİN):
     ```
     storeFile=/guvenli/yol/upu-kiosk.jks
     storePassword=...
     keyAlias=upu-kiosk
     keyPassword=...
     ```
   - `./gradlew assembleRelease` → `app/build/outputs/apk/release/app-release.apk`

---

## 2. Emülatörde deneme (önerilen ilk adım)

Pixel Tablet, Android 16 (API 36) emülatörü. **Emülatöre Google hesabı eklemeyin.**

```bash
adb install -t app/build/outputs/apk/debug/app-debug.apk
adb shell dpm set-device-owner io.upu.kiosk/.KioskAdminReceiver
adb shell am start -n io.upu.kiosk/.KioskActivity
```

İlk açılışta yönetici PIN'i istenir. PIN belirlendikten sonra upu.io 2 sn içinde kilitli açılır.

---

## 3. Test tabletine kurulum (debug build ile)

1. Fabrika ayarları → sihirbazda Wi-Fi'yi atlayın, **hesap eklemeyin**, ekran kilidi koymayın.
2. Geliştirici seçenekleri → USB hata ayıklama açık. `adb devices` ile görün, onaylayın.
3. ```bash
   adb install <upu-hmi.apk>             # gerçek HMI (yoksa test paketi zaten yüklü)
   adb install -t app-debug.apk
   ```
4. MagicOS: Ayarlar → Pil → Uygulama başlatma → upu.io ve upu.io Kiosk için **"Manuel yönet"**, tüm anahtarlar açık.
5. ```bash
   adb shell dpm set-device-owner io.upu.kiosk/.KioskAdminReceiver
   # Beklenen: Success: Device owner set to package io.upu.kiosk
   ```
6. Kiosk'u açın → PIN belirleyin → yönetici menüsünden fabrika Wi-Fi'ını tanımlayın.

---

## 4. Kullanım

| İşlem | Nasıl |
| --- | --- |
| Yönetici menüsü | Kiosk ekranında **sol üst köşeye 3 sn içinde 7 dokunuş** → PIN |
| Hatalı PIN | 5 hatadan sonra 5 dk bekleme |
| Bakım | "Kiosk'u 15 dk duraklat" → "Ayarları aç". Süre dolunca veya yeniden başlatınca kilit geri gelir. Wi-Fi kısıtlaması duraklatmada da kalkmaz. |
| ADB (release'te) | "USB hata ayıklamayı 30 dk aç" |
| Kiosk'u kaldırma | "Kiosk'u tamamen kaldır" → Devam → `KALDIR` yaz |

---

## 5. Sık kullanılan komutlar (debug build)

```bash
adb shell dpm remove-active-admin io.upu.kiosk/.KioskAdminReceiver   # Device Owner'ı kaldır (testOnly)
adb shell am task lock stop                                          # kilitte takılınca acil çıkış
adb shell am force-stop <UPU_APP_PACKAGE>                            # upu.io çökmesini taklit et
adb logcat -s UpuKiosk                                               # kiosk logları
```

Device Owner'ı ADB ile kaldırmadan önce kaldırma engelleri yüzünden uygulama silinemez;
önce yönetici menüsünden "Kiosk'u tamamen kaldır" kullanmak en temiz yoldur.

---

## 6. Kabul testleri (dökümanın Bölüm 8'i — gerçek Honor Pad X8b'de)

- [ ] K1 Yeniden başlatınca kilit ekranı yok, upu.io kilitli açılıyor
- [ ] K2 Alt/kenar kaydırmaları upu.io'dan çıkarmıyor
- [ ] K2 Üstten kaydırma bildirim paneli / hızlı ayarları açmıyor
- [ ] K2 Güç tuşuna uzun basma kapatma menüsünü açmıyor
- [ ] K3 Wi-Fi ayarları, şifre ve paylaşım QR'ı hiçbir yoldan görülmüyor
- [ ] K4 upu.io içinden dış bağlantı tarayıcı açmıyor
- [ ] K5 Geri tuşuyla çıkınca kiosk ekranı → 10 sn sonra upu.io açılıyor
- [ ] K5 `am force-stop` sonrası aynı döngü, "Uygulama durdu" penceresi yok
- [ ] K6 Gizli köşe + PIN menüyü açıyor; 5 yanlış PIN 5 dk bekletiyor
- [ ] K6 15 dk duraklatma kilidi kaldırıyor, süre bitince geri geliyor
- [ ] K6 "Tamamen kaldır" tableti normale döndürüyor (yalnızca test tableti)
- [ ] K7 Release build'de USB dosya aktarımı ve ADB çalışmıyor
- [ ] K8 upu.io ilk açılışta izin penceresi göstermiyor
- [ ] K9 Şarjdayken 8 saat ekran kapanmıyor

---

## 7. Proje yapısı

| Dosya | Görevi |
| --- | --- |
| `KioskAdminReceiver.kt` | Device Owner kimliği, kilit giriş/çıkış logları |
| `PolicyManager.kt` | Bölüm 4.4'teki tüm politikalar; duraklatma, ADB penceresi, tamamen kaldırma |
| `KioskActivity.kt` | HOME ekranı: logo, durum, geri sayım, "Şimdi başlat", gizli köşe |
| `AdminActivity.kt` | PIN'li yönetici menüsü (Wi-Fi, duraklat, ADB, bilgi, PIN, kaldır) |
| `AdminState.kt` | PBKDF2 PIN özeti, hatalı deneme kilidi, süreler |
| `WifiConfigurator.kt` | Fabrika Wi-Fi tanımı (WPA2/WPA3); şifre saklanmaz/loglanmaz |
| `UpuLauncher.kt` | upu.io'yu `setLockTaskEnabled(true)` ile başlatma |
| `Receivers.kt` | `BootReceiver` (yedek açılış) ve `RestoreReceiver` (süre dolunca geri kilit) |
| `Provisioning.kt` | QR kurulumu: mod seçimi + politika uyumu ekranları, QR ayarlarının kaydı |
| `HmiInstaller.kt` | upu.io HMI APK'sını indirme, SHA-256 doğrulama, sessiz kurulum |
| `tools/make_provisioning_qr.py` | QR kurulum kodu üretici |

Kullanılmayan yöntemler (Bölüm 9): erişilebilirlik servisi, `SYSTEM_ALERT_WINDOW`, root, gizli API,
Device Owner'sız `startLockTask()`, izin listesinde Ayarlar/tarayıcı.

Faz 2 (sürüm kontrolüyle uzaktan güncelleme, `UpdateWorker`) bu pakette yok; ama HMI'nın ilk kurulumu
`HmiInstaller` ile yapılıyor ve aynı altyapı Faz 2'de güncelleme için kullanılabilir.
