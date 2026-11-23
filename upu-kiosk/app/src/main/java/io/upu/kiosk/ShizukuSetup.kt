package io.upu.kiosk

import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import rikka.shizuku.Shizuku

/**
 * Bilgisayarsız tam kilit kurulumu.
 *
 * Shizuku, tabletin kendi "Kablosuz hata ayıklama" özelliğiyle başlatıldığında
 * bilgisayardaki `adb shell` ile aynı yetkiye sahip olur. upu-kiosk bu yetkiyle
 * `dpm set-device-owner` komutunu tabletin içinden çalıştırır.
 */
object ShizukuSetup {
    private const val TAG = "UpuKiosk"
    const val SHIZUKU_PKG = "moe.shizuku.privileged.api"
    const val PERMISSION_REQUEST_CODE = 4711

    enum class State { NOT_INSTALLED, NOT_RUNNING, NO_PERMISSION, READY }

    data class Result(val ok: Boolean, val message: String)

    fun isInstalled(ctx: Context) = try {
        ctx.packageManager.getPackageInfo(SHIZUKU_PKG, 0); true
    } catch (e: PackageManager.NameNotFoundException) { false }

    fun state(ctx: Context): State {
        if (!isInstalled(ctx)) return State.NOT_INSTALLED
        val alive = try { Shizuku.pingBinder() } catch (e: Throwable) { false }
        if (!alive) return State.NOT_RUNNING
        val granted = try {
            !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (e: Throwable) { false }
        return if (granted) State.READY else State.NO_PERMISSION
    }

    fun requestPermission() {
        try { Shizuku.requestPermission(PERMISSION_REQUEST_CODE) }
        catch (e: Throwable) { Log.e(TAG, "Shizuku izni istenemedi", e) }
    }

    fun openShizukuApp(ctx: Context): Boolean {
        val i = ctx.packageManager.getLaunchIntentForPackage(SHIZUKU_PKG) ?: return false
        i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        return try { ctx.startActivity(i); true } catch (e: Exception) { false }
    }

    /** Shizuku üzerinden kabuk komutu çalıştırır (adb shell ile aynı yetki). */
    private fun exec(cmd: String): Pair<Int, String> {
        // Shizuku 13'te newProcess gizli; yansıma ile çağrılır.
        val m = Shizuku::class.java.getDeclaredMethod(
            "newProcess",
            Array<String>::class.java,
            Array<String>::class.java,
            String::class.java,
        )
        m.isAccessible = true
        val p = m.invoke(null, arrayOf("sh", "-c", cmd), null, null) as Process
        val out = p.inputStream.bufferedReader().readText()
        val err = p.errorStream.bufferedReader().readText()
        val code = p.waitFor()
        Log.i(TAG, "shizuku> $cmd  [exit=$code]")
        return code to (out + err).trim()
    }

    private fun accountLines(): List<String> =
        exec("dumpsys account").second.lines().map { it.trim() }.filter { it.startsWith("Account {") }

    /**
     * upu-kiosk'u Device Owner yapar. Arka plan iş parçacığında çağrılmalı.
     * Google Meet'in kendiliğinden oluşturduğu hesabı temizler; başka hesap varsa durur.
     */
    fun becomeDeviceOwner(ctx: Context): Result {
        if (PolicyManager.isDeviceOwner(ctx)) return Result(true, "Zaten tam kilit kurulu.")
        if (state(ctx) != State.READY) return Result(false, "Shizuku hazır değil.")
        return try {
            var accounts = accountLines()
            if (accounts.any { it.contains("com.google.android.apps.tachyon") }) {
                exec("pm clear com.google.android.apps.tachyon")
                accounts = accountLines()
            }
            if (accounts.isNotEmpty()) {
                return Result(
                    false,
                    "Tablette hâlâ hesap var. Ayarlar > Hesaplar bölümünden hepsini kaldırın:\n" +
                        accounts.joinToString("\n") { it.removePrefix("Account ") },
                )
            }
            val admin = "${ctx.packageName}/.KioskAdminReceiver"
            val (_, out) = exec("dpm set-device-owner $admin")
            if (PolicyManager.isDeviceOwner(ctx)) {
                PolicyManager.applyAll(ctx)
                Result(true, "Tam kilit kuruldu.")
            } else {
                val hint = when {
                    out.contains("several users", true) || out.contains("multiple users", true) ->
                        "\n\nİkinci kullanıcı, misafir, Güvenli Klasör veya Uygulama İkizi açık olabilir; kapatıp tekrar deneyin."
                    out.contains("accounts", true) ->
                        "\n\nTablette hâlâ bir hesap var; Ayarlar > Hesaplar'dan kaldırın."
                    out.contains("already", true) && out.contains("owner", true) ->
                        "\n\nTablette başka bir yönetim uygulaması var."
                    else -> ""
                }
                Result(false, "Kurulamadı:\n$out$hint")
            }
        } catch (e: Throwable) {
            Log.e(TAG, "Shizuku ile kurulum hatası", e)
            Result(false, "Kurulamadı: ${e.javaClass.simpleName} ${e.message ?: ""}")
        }
    }
}
