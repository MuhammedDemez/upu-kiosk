package io.upu.kiosk

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.UserManager
import android.provider.Settings
import android.util.Log

/**
 * Dökümanın Bölüm 4.4'teki tüm politikaları uygular.
 * Her açılışta tekrar çağrılır; sonucu her seferinde aynıdır (idempotent).
 * Root, erişilebilirlik servisi, ekran kaplaması veya gizli API KULLANILMAZ.
 */
object PolicyManager {
    private const val TAG = "UpuKiosk"

    /**
     * upu.io'ya operatöre sorulmadan verilecek izinler.
     * Yalnızca upu.io'nun manifestinde istediği izinler verilir; diğerleri atlanır.
     */
    val UPU_PERMISSIONS = listOf(
        Manifest.permission.CAMERA,
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION,
        Manifest.permission.RECORD_AUDIO,
        Manifest.permission.READ_EXTERNAL_STORAGE,
        "android.permission.POST_NOTIFICATIONS",      // API 33+
        "android.permission.READ_MEDIA_IMAGES",       // API 33+
        "android.permission.BLUETOOTH_CONNECT",       // API 31+
        "android.permission.BLUETOOTH_SCAN",          // API 31+
        "android.permission.NEARBY_WIFI_DEVICES",     // API 33+
    )

    /** Her durumda (kilit kapalıyken de) geçerli korumalar. */
    private val ALWAYS_RESTRICTIONS = listOf(
        UserManager.DISALLOW_FACTORY_RESET,
        UserManager.DISALLOW_SAFE_BOOT,
        UserManager.DISALLOW_ADD_USER,
        UserManager.DISALLOW_SYSTEM_ERROR_DIALOGS,
    )

    /**
     * Yalnızca kiosk kilitliyken geçerli kısıtlamalar. Kilit kapalı / duraklatılmışken kalkar;
     * tablet Wi-Fi, hesap ekleme, APK kurma ve dosya aktarımı için normal kullanılabilir.
     */
    private val LOCKED_RESTRICTIONS: List<String>
        get() = listOfNotNull(
            UserManager.DISALLOW_CONFIG_WIFI,
            UserManager.DISALLOW_CONFIG_MOBILE_NETWORKS,
            UserManager.DISALLOW_CONFIG_TETHERING,
            UserManager.DISALLOW_NETWORK_RESET,
            UserManager.DISALLOW_AIRPLANE_MODE,
            UserManager.DISALLOW_MODIFY_ACCOUNTS,
            UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES,
            UserManager.DISALLOW_USB_FILE_TRANSFER,
            UserManager.DISALLOW_MOUNT_PHYSICAL_MEDIA,
            if (Build.VERSION.SDK_INT >= 33) UserManager.DISALLOW_SHARING_ADMIN_CONFIGURED_WIFI else null,
        )

    private const val ACTION_PAUSE_END = "io.upu.kiosk.PAUSE_END"
    private const val ACTION_DEBUG_END = "io.upu.kiosk.DEBUG_END"

    private fun dpm(ctx: Context) = ctx.getSystemService(DevicePolicyManager::class.java)
    private fun admin(ctx: Context) = KioskAdminReceiver.component(ctx)

    fun isDeviceOwner(ctx: Context) = dpm(ctx).isDeviceOwnerApp(ctx.packageName)

    /** Kiosk + seçili uygulama (seçim yoksa yalnızca kiosk). */
    fun lockPackages(ctx: Context): Array<String> =
        listOfNotNull(ctx.packageName, TargetApp.get(ctx)).distinct().toTypedArray()

    fun applyAll(ctx: Context) {
        val dpm = dpm(ctx)
        val admin = admin(ctx)
        if (!dpm.isDeviceOwnerApp(ctx.packageName)) return  // DO değilse dokunma
        val pkgs = lockPackages(ctx)
        val enabled = AdminState.isKioskEnabled(ctx)

        // Kilit kapalıysa veya duraklatmadaysa tablet normal kullanılır: kilit kalkar,
        // kiosk ana ekran olmaktan çıkar, bildirim paneli açılır.
        // Wi-Fi, sıfırlama vb. koruma kısıtlamaları her durumda uygulanır.
        val locked = enabled && !AdminState.isPaused(ctx)
        val lockList = if (locked) pkgs else emptyArray<String>()
        safe("setLockTaskPackages") { dpm.setLockTaskPackages(admin, lockList) }
        safe("setLockTaskFeatures") {
            dpm.setLockTaskFeatures(admin, DevicePolicyManager.LOCK_TASK_FEATURE_SYSTEM_INFO)
        }
        setHomeAliasEnabled(ctx, locked)
        if (locked) {
            safe("persistentHome") {
                val home = IntentFilter(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_HOME)
                    addCategory(Intent.CATEGORY_DEFAULT)
                }
                dpm.addPersistentPreferredActivity(admin, home, homeAlias(ctx))
            }
        } else {
            safe("clearHome") { dpm.clearPackagePersistentPreferredActivities(admin, ctx.packageName) }
        }
        safe("setKeyguardDisabled") { dpm.setKeyguardDisabled(admin, locked) }
        safe("setStatusBarDisabled") { dpm.setStatusBarDisabled(admin, locked) }

        ALWAYS_RESTRICTIONS.forEach { safe("restriction $it") { dpm.addUserRestriction(admin, it) } }
        if (locked) {
            LOCKED_RESTRICTIONS.forEach { safe("restriction $it") { dpm.addUserRestriction(admin, it) } }
        } else {
            LOCKED_RESTRICTIONS.forEach { safe("clear $it") { dpm.clearUserRestriction(admin, it) } }
        }

        // ADB: sadece üretimde ve teknisyen geçici açmamışsa kapat. Debug build'de ASLA.
        if (BuildConfig.PRODUCTION && !AdminState.isDebugWindowOpen(ctx))
            safe("disallowDebugging") { dpm.addUserRestriction(admin, UserManager.DISALLOW_DEBUGGING_FEATURES) }
        else
            safe("allowDebugging") { dpm.clearUserRestriction(admin, UserManager.DISALLOW_DEBUGGING_FEATURES) }

        pkgs.forEach { pkg -> safe("uninstallBlocked $pkg") { dpm.setUninstallBlocked(admin, pkg, true) } }
        if (Build.VERSION.SDK_INT >= 30)
            safe("userControlDisabled") { dpm.setUserControlDisabledPackages(admin, pkgs.toList()) }

        grantTargetPermissions(ctx)

        safe("stayOnWhilePlugged") {
            dpm.setGlobalSetting(admin, Settings.Global.STAY_ON_WHILE_PLUGGED_IN, if (locked) "7" else "0")
        }

        // v1.4.0'da dondurulmuş uygulamalar kaldıysa geri aç (özellik kaldırıldı)
        AppFreezer.unfreezeLeftovers(ctx)
    }

    private fun homeAlias(ctx: Context) = ComponentName(ctx.packageName, "${ctx.packageName}.KioskHome")

    /** Kiosk'un ana ekran (HOME) kaydını açar/kapatır. Kapalıyken tabletin kendi ana ekranı kullanılır. */
    fun setHomeAliasEnabled(ctx: Context, on: Boolean) = safe("homeAlias $on") {
        ctx.packageManager.setComponentEnabledSetting(
            homeAlias(ctx),
            if (on) android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            else android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            android.content.pm.PackageManager.DONT_KILL_APP,
        )
    }

    /** Kilitlenecek uygulamayı değiştirir; eski uygulamanın kaldırma engelini kaldırır. */
    fun changeTarget(ctx: Context, newPkg: String) {
        val old = TargetApp.get(ctx)
        if (old != null && old != newPkg && isDeviceOwner(ctx)) {
            safe("unblock $old") { dpm(ctx).setUninstallBlocked(admin(ctx), old, false) }
        }
        TargetApp.set(ctx, newPkg)
        applyAll(ctx)
        Log.i(TAG, "Kilitlenecek uygulama: $newPkg")
    }

    /** Kiosk kilidini kalıcı olarak açar/kapatır. Device Owner yetkisi KORUNUR. */
    fun setKioskEnabled(ctx: Context, enabled: Boolean) {
        AdminState.setKioskEnabled(ctx, enabled)
        if (enabled) AdminState.clearPause(ctx)
        applyAll(ctx)
        Log.i(TAG, "Kiosk kilidi " + if (enabled) "açıldı" else "kapatıldı (yetki korunuyor)")
    }

    private fun grantTargetPermissions(ctx: Context) {
        val dpm = dpm(ctx)
        val admin = admin(ctx)
        val target = TargetApp.get(ctx) ?: return
        val requested: Set<String> = try {
            ctx.packageManager
                .getPackageInfo(target, PackageManager.GET_PERMISSIONS)
                .requestedPermissions?.toSet() ?: emptySet()
        } catch (e: PackageManager.NameNotFoundException) {
            Log.w(TAG, "$target yüklü değil, izin verme atlandı")
            return
        }
        UPU_PERMISSIONS.filter { it in requested }.forEach { perm ->
            safe("grant $perm") {
                val ok = dpm.setPermissionGrantState(
                    admin, target, perm,
                    DevicePolicyManager.PERMISSION_GRANT_STATE_GRANTED
                )
                if (!ok) Log.w(TAG, "İzin verilemedi (kurulumda elle verin): $perm")
            }
        }
    }

    // ---------- Yönetici işlemleri ----------

    /** Kilidi [minutes] dakika kaldırır; tablet normal kullanılır. Wi-Fi vb. kısıtlamalar kalkmaz. */
    fun pauseLock(ctx: Context, minutes: Int) {
        val until = System.currentTimeMillis() + minutes * 60_000L
        AdminState.setPausedUntil(ctx, until)
        applyAll(ctx)  // kilit kalkar, tabletin kendi ana ekranı ve bildirim paneli açılır
        scheduleRestore(ctx, ACTION_PAUSE_END, until, 1)
        Log.i(TAG, "Kiosk $minutes dk duraklatıldı")
    }

    fun endPauseNow(ctx: Context) {
        AdminState.clearPause(ctx)
        applyAll(ctx)
    }

    /** USB hata ayıklamayı [minutes] dakika açar (yalnızca release'te anlamlı). */
    fun openDebugWindow(ctx: Context, minutes: Int) {
        val until = System.currentTimeMillis() + minutes * 60_000L
        AdminState.setDebugUntil(ctx, until)
        safe("allowDebugging") {
            dpm(ctx).clearUserRestriction(admin(ctx), UserManager.DISALLOW_DEBUGGING_FEATURES)
        }
        scheduleRestore(ctx, ACTION_DEBUG_END, until, 2)
        Log.i(TAG, "USB hata ayıklama $minutes dk açıldı")
    }

    private fun scheduleRestore(ctx: Context, action: String, at: Long, requestCode: Int) {
        val pi = PendingIntent.getBroadcast(
            ctx, requestCode,
            Intent(ctx, RestoreReceiver::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        ctx.getSystemService(AlarmManager::class.java)
            .setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    fun isPauseEndAction(action: String?) = action == ACTION_PAUSE_END
    fun isDebugEndAction(action: String?) = action == ACTION_DEBUG_END

    /**
     * Kiosk'u tamamen kaldırır: tüm kısıtlamalar temizlenir, kalıcı HOME tercihi silinir,
     * kaldırma engelleri kalkar, en son Device Owner bırakılır.
     */
    @Suppress("DEPRECATION")
    fun removeKiosk(ctx: Context) {
        val dpm = dpm(ctx)
        val admin = admin(ctx)
        val pkgs = lockPackages(ctx)

        // Yetki bırakılmadan önce eski dondurulmuş uygulamalar geri açılmalı, yoksa gizli kalırlar
        AppFreezer.unfreezeLeftoversNow(ctx)
        safe("lockTaskPackages") { dpm.setLockTaskPackages(admin, emptyArray<String>()) }
        safe("lockTaskFeatures") { dpm.setLockTaskFeatures(admin, DevicePolicyManager.LOCK_TASK_FEATURE_NONE) }
        val all = ALWAYS_RESTRICTIONS + LOCKED_RESTRICTIONS + UserManager.DISALLOW_DEBUGGING_FEATURES
        all.forEach { safe("clear $it") { dpm.clearUserRestriction(admin, it) } }
        safe("clearHome") { dpm.clearPackagePersistentPreferredActivities(admin, ctx.packageName) }
        setHomeAliasEnabled(ctx, false)  // tabletin kendi ana ekranı geri gelsin
        safe("keyguard") { dpm.setKeyguardDisabled(admin, false) }
        safe("statusBar") { dpm.setStatusBarDisabled(admin, false) }
        pkgs.forEach { pkg -> safe("unblock $pkg") { dpm.setUninstallBlocked(admin, pkg, false) } }
        if (Build.VERSION.SDK_INT >= 30)
            safe("userControl") { dpm.setUserControlDisabledPackages(admin, emptyList()) }
        safe("stayOn") { dpm.setGlobalSetting(admin, Settings.Global.STAY_ON_WHILE_PLUGGED_IN, "0") }
        AdminState.clearAll(ctx)
        TargetApp.clear(ctx)
        safe("clearDeviceOwner") { dpm.clearDeviceOwnerApp(ctx.packageName) }
        Log.i(TAG, "Kiosk tamamen kaldırıldı")
    }

    private inline fun safe(what: String, block: () -> Unit) {
        try { block() } catch (e: Exception) { Log.e(TAG, "Politika başarısız: $what", e) }
    }
}
