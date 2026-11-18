package io.upu.kiosk

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri

/**
 * Kiosk'un kilitleyeceği uygulama. Yönetici menüsünden seçilir ve saklanır.
 * Seçim yapılmamışsa derlemedeki varsayılan paket (BuildConfig.UPU_APP_PACKAGE)
 * tablette yüklüyse o kullanılır.
 */
object TargetApp {
    private const val PREFS = "kiosk_target"
    private const val KEY = "package"

    data class Entry(val pkg: String, val label: String, val icon: Drawable?)

    /** Kiosk'ta asla kilitlenmeyecek paketler (Bölüm 9: Ayarlar, tarayıcı, mağaza, yükleyici). */
    private val BLOCKED = setOf(
        "com.android.settings",
        "com.android.vending",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.sec.android.app.samsungapps",
        "com.hihonor.appmarket",
        "com.huawei.appmarket",
    )

    private fun p(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Şu an kilitlenecek paket; yoksa null. */
    fun get(ctx: Context): String? {
        val chosen = p(ctx).getString(KEY, null)
        if (!chosen.isNullOrBlank()) return chosen
        val def = BuildConfig.UPU_APP_PACKAGE
        return def.takeIf { isLaunchable(ctx, it) }
    }

    fun set(ctx: Context, pkg: String) = p(ctx).edit().putString(KEY, pkg).apply()
    fun clear(ctx: Context) = p(ctx).edit().clear().apply()

    fun isLaunchable(ctx: Context, pkg: String) =
        ctx.packageManager.getLaunchIntentForPackage(pkg) != null

    fun label(ctx: Context, pkg: String?): String {
        if (pkg == null) return "seçilmedi"
        return try {
            val ai = ctx.packageManager.getApplicationInfo(pkg, 0)
            ctx.packageManager.getApplicationLabel(ai).toString()
        } catch (e: PackageManager.NameNotFoundException) {
            "$pkg (yüklü değil)"
        }
    }

    private fun browsers(ctx: Context): Set<String> {
        val i = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.example.com"))
            .addCategory(Intent.CATEGORY_BROWSABLE)
        return ctx.packageManager.queryIntentActivities(i, PackageManager.MATCH_ALL)
            .map { it.activityInfo.packageName }.toSet()
    }

    /** Yönetici menüsünde listelenecek, seçilebilir uygulamalar (alfabetik). */
    fun candidates(ctx: Context): List<Entry> {
        val pm = ctx.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val excluded = BLOCKED + browsers(ctx) + ctx.packageName
        return pm.queryIntentActivities(launcher, 0)
            .map { it.activityInfo.packageName to it }
            .distinctBy { it.first }
            .filter { (pkg, _) -> pkg !in excluded }
            .map { (pkg, ri) ->
                Entry(
                    pkg = pkg,
                    label = ri.loadLabel(pm).toString(),
                    icon = try { ri.loadIcon(pm) } catch (e: Exception) { null },
                )
            }
            .sortedBy { it.label.lowercase() }
    }
}
