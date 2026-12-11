# upu-kiosk

Android kiosk / cihaz yönetimi (MDM) uygulaması. Fabrika tabletlerinde **upu.io makine uygulamasını**
(`com.upu.machine.app`) kilitli çalıştırır. Kotlin + Jetpack Compose, paket `io.upu.kiosk`,
minSdk 28 / targetSdk 36. Ayrıntılı kullanım ve kurulum rehberi: [upu-kiosk/README.md](upu-kiosk/README.md).

> Gradle projesi depo kökünde değil, **`upu-kiosk/`** alt klasöründe. Komutları orada çalıştır.

## Kurallar

- **upu-machine-app'e dokunma.** Ayrı bir depo (`~/Desktop/project/upu-github/upu-machine-app`).
  Kiosk işinde orada dosya değiştirme. Okumak serbest.
- **Geri alınamaz cihaz işlemlerini sormadan yapma:** tabletteki hesapları silme, fabrika sıfırlama,
  Device Owner kaldırma, release imzalı APK kurma (ADB'yi kapatır).
- Tablette her zaman önce **debug** APK kullan. Debug `testOnly`'dir; Device Owner ADB ile kaldırılabilir.
- Yönetici PIN'ini kullanıcı belirler. PIN'i sen koyma, değiştirme, loglama.
- Kullanıcıyla Türkçe konuş. Kod yorumları Türkçe.

## Derleme ve kurulum

```bash
cd upu-kiosk
export JAVA_HOME=$(ls -d ~/Library/Java/JavaVirtualMachines/jdk-17*/Contents/Home | head -1)
export ANDROID_HOME=~/Library/Android/sdk
./gradlew --no-daemon -PupuAppPackage=com.upu.machine.app assembleDebug assembleQa
# debug: app/build/outputs/apk/debug/app-debug.apk  (ADB ile, -t gerekir)
# qa:    app/build/outputs/apk/qa/app-qa.apk        (tablette dokunarak / QR ile)

ADB=~/Library/Android/sdk/platform-tools/adb
$ADB -s <seri> install -r -t app/build/outputs/apk/debug/app-debug.apk
$ADB -s <seri> shell dpm set-device-owner io.upu.kiosk/.KioskAdminReceiver   # hesap yokken
$ADB -s <seri> logcat -s UpuKiosk
```

- `gradle.properties` içindeki `upuAppPackage` varsayılanı `com.example.upuhmi`. Derlerken
  `-PupuAppPackage=com.upu.machine.app` ver (kilitlenecek uygulama yönetici menüsünden de seçilebilir).
- Device Owner olan uygulama `am force-stop` ile durdurulamaz. Test için süreci
  `adb shell run-as io.upu.kiosk kill <pid>` ile öldür.
- Device Owner'ı ancak tabletteki **bütün hesaplar silinmişken** atayabilirsin (`dumpsys account`).
- Emülatör: AVD `UpuTablet` (Pixel Tablet, Android 35). Device Owner testini önce orada yap, bitince
  `dpm remove-active-admin` + `uninstall` ile emülatörü temizle.

## Mimari

| Dosya | Görevi |
| --- | --- |
| `PolicyManager.kt` | Bütün politikalar. `applyAll()` her açılışta ve durum değişince çağrılır; idempotent olmalı. |
| `AppFreezer.kt` | Kilitliyken beyaz listede olmayan uygulamaları dondurur (aşağıya bak). |
| `KioskActivity.kt` | HOME ekranı; `onResume`'da `applyAll` + kilit + hedef uygulamayı başlatma. |
| `AdminActivity.kt` | PIN'li yönetici menüsü (Compose). Ekranlar `Screen` enum'unda. |
| `AdminState.kt` | PIN özeti (PBKDF2), duraklatma / debug süreleri, kilit açık-kapalı. |
| `TargetApp.kt` | Kilitlenecek uygulamanın seçimi. |
| `UpuLauncher.kt` | Hedef uygulamayı lock task modunda başlatır. |
| `Receivers.kt` | Açılışta ve süre dolunca politikaları yeniden uygular. |
| `HmiInstaller.kt`, `Provisioning.kt`, `ShizukuSetup.kt` | QR kurulumu, sessiz HMI kurulumu, bilgisayarsız Device Owner. |

Kilit durumu: `locked = AdminState.isKioskEnabled && !AdminState.isPaused`. Kilit kapalıyken /
duraklatmada tablet normal kullanılır; Wi-Fi vb. korumalar kalkar, sıfırlama koruması kalır.

### Uygulama dondurma (AppFreezer, v1.4.0)

- **Amaç:** Tablette yalnızca upu.io çalışsın; diğer uygulamalar işlemci ve RAM harcamasın.
- **Yöntem:** `DevicePolicyManager.setApplicationHidden(true)`. Veri silinmez; uygulama "kurulu değil"
  gibi davranır, süreci kapanır, arka plan işi ve bildirim alamaz.
- **Kapsam:** simgesi olan (LAUNCHER) bütün uygulamalar ve `KNOWN_BACKGROUND` listesindeki servisler.
- **Kilit kalkınca:** yalnızca bizim dondurduklarımız (`kiosk_freezer` prefs → `frozen`) geri açılır.
  `removeKiosk()` Device Owner'ı bırakmadan önce `unfreezeAllNow()` ile hepsini açar.
- **Asla dondurulmayanlar:**
  - kiosk, hedef uygulama ve beyaz liste (`allow`),
  - `PROTECTED` / `PROTECTED_PREFIXES`,
  - HOME uygulamaları, klavyeler ve etkin WebView sağlayıcısı,
  - `FLAG_PERSISTENT` olan uygulamalar.
- **Bunları koruma listesinden çıkarma:**
  - WebView: upu.io PDF ve Word'ü WebView'da açıyor.
  - `com.google.android.gms`: ML Kit ve Firebase için gerekli.
  - Ayarlar ve klavye: bakım sırasında lazım.
- **Kamera ve hoparlör:** donanımdır, dondurmadan etkilenmez.
- **İş parçacığı:** `setApplicationHidden` çağrıları tek iş parçacıklı executor'da sırayla yapılır.
  Ana iş parçacığında çalıştırma.
- **Yönetici menüsü:** PERFORMANS bölümünde dondurmayı aç/kapat düğmesi ve "İzin verilen uygulamalar"
  (beyaz liste) ekranı var.

## Test tableti

- Samsung Galaxy Tab A9+ (SM-X210), Android 16, Snapdragon 695, 8 GB RAM.
- 2026-12-11 itibarıyla:
  - upu-kiosk v1.4.0 **debug** kurulu ve **Device Owner**.
  - 44 uygulama donduruldu.
  - Hesap yok.
- Dondurmadan önceki ölçüm:
  - Boştayken toplam işlemci kullanımı ~%5–8 (8 çekirdek).
  - Bluetooth ~%5–7 kullanıyordu; dondurulamaz, Ayarlar'dan kapatılmalı.
  - Arka plan uygulamalarının asıl yükü RAM'deydi (~1–1.5 GB).
- Planlanan sonraki işler:
  - Personel var/yok algılaması (ML Kit yüz algılama, 2–3 sn aralık) ve alarm. Bu iş upu-machine-app
    tarafında yapılacak; kiosk sadece kamera, ses ve izinleri açık tutar.
  - Gerekirse Wi-Fi IP kameradan anlık görüntü (`/snapshot.jpg`).
