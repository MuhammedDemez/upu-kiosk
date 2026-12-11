package io.upu.kiosk

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.Log
import android.view.inputmethod.InputMethodManager
import android.webkit.WebView
import java.util.concurrent.Executors

/**
 * Kiosk kilitliyken kullanılmayan uygulamaları dondurur (beyaz liste mantığı).
 *
 * Dondurma = DevicePolicyManager.setApplicationHidden(true): uygulama verisi silinmez ama
 * kullanıcı için "kurulu değil" gibi davranır. Süreçleri kapanır, arka plan işi, bildirim,
 * alarm ve yayın alamaz; işlemci ve RAM harcamaz. Kilit kapatılınca / duraklatılınca ya da
 * kiosk kaldırılınca yalnızca BİZİM dondurduğumuz uygulamalar geri açılır.
 *
 * Neler dondurulur:
 *  - Simgesi olan (başlatılabilir) bütün uygulamalar: YouTube, Play Store, Fotoğraflar, Spotify...
 *  - Ölçümlerde arka planda RAM/işlemci kullandığı görülen bilinen servisler ([KNOWN_BACKGROUND]).
 * Neler ASLA dondurulmaz:
 *  - Beyaz liste: kiosk, kilitli uygulama (upu.io) ve yönetici menüsünden eklenenler.
 *  - Sistemin çalışması için gerekenler ([PROTECTED]), ana ekran uygulamaları, klavye,
 *    WebView sağlayıcısı, kalıcı (persistent) sistem uygulamaları.
 * Kamera ve hoparlör donanımdır, uygulama değildir; bu işlemden etkilenmez.
 */
object AppFreezer {
    private const val TAG = "UpuKiosk"
    private const val PREFS = "kiosk_freezer"
    private const val K_ENABLED = "enabled"
    private const val K_ALLOW = "allow"
    private const val K_FROZEN = "frozen"

    /** setApplicationHidden çağrıları sırayla ve ana iş parçacığı dışında yapılır. */
    private val executor = Executors.newSingleThreadExecutor()

    /** Hiçbir koşulda dokunulmayan paketler (sistem / kurulum / izin / Google altyapısı). */
    private val PROTECTED = setOf(
        "android",
        "com.android.systemui",
        "com.android.settings",
        "com.android.phone",
        "com.android.shell",
        "com.android.bluetooth",
        "com.android.nfc",
        "com.android.server.telecom",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.android.webview",
        "com.google.android.webview",
        "com.google.android.trichromelibrary",
        "com.google.android.gms",            // Play Hizmetleri: ML Kit, Firebase, konum
        "com.google.android.gsf",
        "com.google.android.ext.services",
        "com.android.documentsui",           // dosya seçici (fotoğraf/dosya yükleme)
        "com.google.android.documentsui",
        "com.android.camera2",               // sistem kamera uygulaması (upu.io kamerasını etkilemez ama dursun)
        "com.sec.android.app.camera",
        "moe.shizuku.privileged.api",        // tam kilit kurulumu
    )

    /** Önekiyle korunanlar: içerik sağlayıcılar, Samsung/Google çekirdek servisleri. */
    private val PROTECTED_PREFIXES = listOf(
        "com.android.providers.",
        "com.google.android.providers.",
        "com.google.android.overlay",
        "com.android.internal.",
        "com.samsung.android.providers.",
    )

    /**
     * Simgesi olmayan ama arka planda kaynak harcayan, dondurulması güvenli bilinen servisler.
     * SM-X210 ölçümünde RAM listesinin üst sıralarında görülenler.
     */
    private val KNOWN_BACKGROUND = setOf(
        "com.google.android.apps.tachyon",            // Google Meet (hesap + arka plan)
        "com.microsoft.appmanager",                   // Windows'a Bağlantı
        "com.samsung.android.mdx",                    // Windows'a Bağlantı servisi
        "com.samsung.android.smartsuggestions",       // Akıllı öneriler
        "com.samsung.android.app.spage",              // Samsung Free
        "com.samsung.android.bixby.agent",
        "com.samsung.android.visionintelligence",     // Bixby Vision
        "com.samsung.android.app.routines",
        "com.samsung.android.game.gamehome",
        "com.facebook.appmanager",
        "com.facebook.services",
        "com.facebook.system",
    )

    private fun p(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun dpm(ctx: Context) = ctx.getSystemService(DevicePolicyManager::class.java)

    // ---------- Ayarlar ----------

    fun isEnabled(ctx: Context) = p(ctx).getBoolean(K_ENABLED, true)

    fun setEnabled(ctx: Context, on: Boolean) {
        p(ctx).edit().putBoolean(K_ENABLED, on).apply()
        PolicyManager.applyAll(ctx)
    }

    /** Yönetici menüsünden eklenen, dondurulmayacak uygulamalar. */
    fun allowList(ctx: Context): Set<String> = p(ctx).getStringSet(K_ALLOW, emptySet())!!.toSet()

    fun setAllowed(ctx: Context, pkg: String, allowed: Boolean) {
        val next = allowList(ctx).toMutableSet().apply { if (allowed) add(pkg) else remove(pkg) }
        p(ctx).edit().putStringSet(K_ALLOW, next).apply()
        PolicyManager.applyAll(ctx)
    }

    /** Şu an bizim tarafımızdan dondurulmuş paketler. */
    fun frozen(ctx: Context): Set<String> = p(ctx).getStringSet(K_FROZEN, emptySet())!!.toSet()

    private fun saveFrozen(ctx: Context, set: Set<String>) =
        p(ctx).edit().putStringSet(K_FROZEN, set).apply()

    // ---------- Uygulama ----------

    /**
     * Kilit durumuna göre dondurur ya da çözer. [PolicyManager.applyAll] her çağrıldığında çalışır;
     * sonucu her seferinde aynıdır (idempotent).
     */
    fun apply(ctx: Context, locked: Boolean) {
        val app = ctx.applicationContext
        executor.execute {
            try {
                if (!PolicyManager.isDeviceOwner(app)) return@execute
                if (locked && isEnabled(app)) freeze(app) else unfreezeAll(app)
            } catch (e: Exception) {
                Log.e(TAG, "Uygulama dondurma başarısız", e)
            }
        }
    }

    /**
     * Kiosk kaldırılırken: Device Owner bırakılmadan ÖNCE çağrılır ve bitmesi beklenir.
     * Aynı sıra (executor) kullanılır ki kuyrukta bekleyen bir dondurma sonradan yeniden gizlemesin.
     */
    fun unfreezeAllNow(ctx: Context) {
        try {
            executor.submit { unfreezeAll(ctx.applicationContext) }.get()
        } catch (e: Exception) {
            Log.e(TAG, "Uygulamalar geri açılamadı", e)
        }
    }

    private fun freeze(ctx: Context) {
        val dpm = dpm(ctx)
        val admin = KioskAdminReceiver.component(ctx)
        val keep = keepSet(ctx)
        val frozen = frozen(ctx).toMutableSet()

        // Beyaz listeye sonradan eklenenleri geri aç
        frozen.filter { it in keep }.forEach { pkg ->
            if (setHidden(dpm, admin, pkg, false)) frozen.remove(pkg)
        }

        var count = 0
        candidates(ctx).filter { it !in keep && it !in frozen }.forEach { pkg ->
            if (setHidden(dpm, admin, pkg, true)) {
                frozen.add(pkg)
                count++
            }
        }
        saveFrozen(ctx, frozen)
        Log.i(TAG, "Dondurma: $count yeni, toplam ${frozen.size} uygulama donduruldu")
    }

    private fun unfreezeAll(ctx: Context) {
        val frozen = frozen(ctx)
        if (frozen.isEmpty()) return
        val dpm = dpm(ctx)
        val admin = KioskAdminReceiver.component(ctx)
        val remaining = frozen.filterNot { setHidden(dpm, admin, it, false) }.toSet()
        saveFrozen(ctx, remaining)
        Log.i(TAG, "Dondurma kaldırıldı: ${frozen.size - remaining.size} uygulama geri açıldı")
    }

    private fun setHidden(
        dpm: DevicePolicyManager,
        admin: android.content.ComponentName,
        pkg: String,
        hidden: Boolean,
    ): Boolean = try {
        // Android kritik paketleri (varsayılan arama, kurulum doğrulayıcı vb.) kendisi reddeder → false
        val ok = dpm.setApplicationHidden(admin, pkg, hidden)
        if (!ok && !hidden) {
            // Zaten görünür (ör. kullanıcı kaldırmış): listeden düşürmek için başarılı say
            !dpm.isApplicationHidden(admin, pkg)
        } else ok
    } catch (e: Exception) {
        Log.w(TAG, "${if (hidden) "Dondurulamadı" else "Açılamadı"}: $pkg (${e.message})")
        false
    }

    /** Dondurulmayacak paketler: beyaz liste + sistem için gerekenler. */
    fun keepSet(ctx: Context): Set<String> {
        val pm = ctx.packageManager
        val keep = mutableSetOf(ctx.packageName)
        TargetApp.get(ctx)?.let { keep += it }
        keep += BuildConfig.UPU_APP_PACKAGE
        keep += allowList(ctx)
        keep += PROTECTED

        // Ana ekran uygulamaları (kilit kapanınca tabletin kendi ana ekranı lazım)
        safe {
            val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            pm.queryIntentActivities(home, PackageManager.MATCH_ALL)
                .forEach { keep += it.activityInfo.packageName }
        }
        // Klavyeler
        safe {
            ctx.getSystemService(InputMethodManager::class.java).inputMethodList
                .forEach { keep += it.packageName }
        }
        // Etkin WebView sağlayıcısı (Chrome olabilir; upu.io PDF/Word görüntüleyicisi kullanır)
        safe { WebView.getCurrentWebViewPackage()?.packageName?.let { keep += it } }
        return keep
    }

    private fun isProtected(pkg: String, ai: ApplicationInfo?): Boolean {
        if (pkg in PROTECTED) return true
        if (PROTECTED_PREFIXES.any { pkg.startsWith(it) }) return true
        if (ai != null && (ai.flags and ApplicationInfo.FLAG_PERSISTENT) != 0) return true
        return false
    }

    /** Dondurulmaya aday paketler (beyaz liste ayrıca düşülür). */
    private fun candidates(ctx: Context): Set<String> {
        val pm = ctx.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val launchable = pm.queryIntentActivities(launcher, PackageManager.MATCH_ALL)
            .map { it.activityInfo.packageName }
        val installed = installedPackages(pm)
        return (launchable + KNOWN_BACKGROUND.filter { it in installed })
            .toSet()
            .filterNot { pkg -> isProtected(pkg, appInfo(pm, pkg)) }
            .toSet()
    }

    private fun installedPackages(pm: PackageManager): Set<String> =
        pm.getInstalledApplications(0).map { it.packageName }.toSet()

    private fun appInfo(pm: PackageManager, pkg: String): ApplicationInfo? = try {
        if (Build.VERSION.SDK_INT >= 33)
            pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(PackageManager.MATCH_UNINSTALLED_PACKAGES.toLong()))
        else
            @Suppress("DEPRECATION") pm.getApplicationInfo(pkg, PackageManager.MATCH_UNINSTALLED_PACKAGES)
    } catch (e: PackageManager.NameNotFoundException) { null }

    // ---------- Yönetici menüsü listesi ----------

    data class Entry(val pkg: String, val label: String, val icon: Drawable?, val frozen: Boolean, val allowed: Boolean)

    /** Beyaz liste ekranında gösterilecek uygulamalar: adaylar + şu an donmuş olanlar. */
    fun entries(ctx: Context): List<Entry> {
        val pm = ctx.packageManager
        val frozen = frozen(ctx)
        val allow = allowList(ctx)
        val fixed = setOf(ctx.packageName, TargetApp.get(ctx))
        return (candidates(ctx) + frozen + allow)
            .filter { it !in fixed }
            .mapNotNull { pkg ->
                val ai = appInfo(pm, pkg) ?: return@mapNotNull null
                Entry(
                    pkg = pkg,
                    label = pm.getApplicationLabel(ai).toString(),
                    icon = try { pm.getApplicationIcon(ai) } catch (e: Exception) { null },
                    frozen = pkg in frozen,
                    allowed = pkg in allow,
                )
            }
            .sortedWith(compareBy({ !it.allowed }, { it.label.lowercase() }))
    }

    private inline fun safe(block: () -> Unit) {
        try { block() } catch (e: Exception) { Log.w(TAG, "AppFreezer: ${e.message}") }
    }
}
