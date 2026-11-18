package io.upu.kiosk

import android.app.PendingIntent
import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.UserManager
import android.util.Log
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.HttpsURLConnection

/**
 * upu.io HMI APK'sını QR'daki adresten indirir, SHA-256'yı doğrular ve
 * Device Owner yetkisiyle operatöre sormadan kurar. Yalnızca HTTPS.
 */
object HmiInstaller {
    private const val TAG = "UpuKiosk"
    private val running = AtomicBoolean(false)
    private val executor = Executors.newSingleThreadExecutor()

    /** KioskActivity'de gösterilen durum metni. */
    @Volatile var status: String = ""
        private set

    @Volatile private var lastFailureAt = 0L
    private const val RETRY_AFTER_MS = 60_000L

    fun isRunning() = running.get()

    /** upu.io yüklü değilse ve QR'da kaynak varsa indirip kurar. Aynı anda tek iş çalışır. */
    fun ensureInstalled(ctx: Context) {
        val app = ctx.applicationContext
        if (TargetApp.isLaunchable(app, BuildConfig.UPU_APP_PACKAGE)) return
        if (!PolicyManager.isDeviceOwner(app)) return
        if (!ProvisioningConfig.hasHmiSource(app)) {
            status = "upu.io yüklü değil ve QR'da indirme adresi yok"
            return
        }
        if (System.currentTimeMillis() - lastFailureAt < RETRY_AFTER_MS) return  // hata sonrası 1 dk bekle
        if (!running.compareAndSet(false, true)) return
        executor.execute {
            try {
                run(app)
            } catch (e: Exception) {
                Log.e(TAG, "HMI kurulumu başarısız", e)
                status = "upu.io kurulamadı: ${e.message ?: e.javaClass.simpleName} (1 dk sonra tekrar denenecek)"
                lastFailureAt = System.currentTimeMillis()
                running.set(false)
            }
        }
    }

    private fun run(ctx: Context) {
        val url = ProvisioningConfig.hmiUrl(ctx)!!
        val expected = ProvisioningConfig.hmiSha256(ctx)!!
        require(url.startsWith("https://", ignoreCase = true)) { "Yalnızca HTTPS adres kabul edilir" }

        status = "upu.io indiriliyor…"
        val apk = File(ctx.cacheDir, "upu-hmi.apk")
        download(url, apk)

        status = "upu.io doğrulanıyor…"
        val actual = sha256Hex(apk)
        if (!actual.equals(expected, ignoreCase = true)) {
            apk.delete()
            throw IllegalStateException("SHA-256 tutmadı")
        }

        status = "upu.io kuruluyor…"
        install(ctx, apk)
        // Sonuç InstallResultReceiver'a gelir; running orada sıfırlanır.
    }

    private fun download(url: String, target: File) {
        var attempt = 0
        while (true) {
            attempt++
            val conn = URL(url).openConnection() as HttpURLConnection
            try {
                if (conn !is HttpsURLConnection) throw IllegalStateException("HTTPS değil")
                conn.connectTimeout = 15_000
                conn.readTimeout = 60_000
                conn.instanceFollowRedirects = true
                val code = conn.responseCode
                if (code != 200) throw IllegalStateException("HTTP $code")
                conn.inputStream.use { input -> target.outputStream().use { input.copyTo(it) } }
                Log.i(TAG, "HMI indirildi (${target.length()} bayt)")
                return
            } catch (e: Exception) {
                Log.w(TAG, "İndirme denemesi $attempt başarısız: ${e.message}")
                if (attempt >= 5) throw e
                Thread.sleep(5_000L * attempt)  // ağ henüz hazır olmayabilir
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun sha256Hex(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun install(ctx: Context, apk: File) {
        val dpm = ctx.getSystemService(DevicePolicyManager::class.java)
        val admin = KioskAdminReceiver.component(ctx)
        // Kurulumu engellememesi için geçici kaldırılır, sonuç gelince applyAll geri koyar.
        try { dpm.clearUserRestriction(admin, UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES) } catch (e: Exception) { Log.w(TAG, "Kısıtlama kaldırılamadı", e) }

        val installer = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(BuildConfig.UPU_APP_PACKAGE)
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            apk.inputStream().use { input ->
                session.openWrite("upu-hmi.apk", 0, apk.length()).use { out ->
                    input.copyTo(out)
                    session.fsync(out)
                }
            }
            val pi = PendingIntent.getBroadcast(
                ctx, sessionId,
                Intent(ctx, InstallResultReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            session.commit(pi.intentSender)
        }
    }

    internal fun onResult(ctx: Context, ok: Boolean, msg: String?) {
        running.set(false)
        File(ctx.cacheDir, "upu-hmi.apk").delete()
        status = if (ok) "" else "upu.io kurulamadı: ${msg ?: "bilinmeyen hata"}"
        if (!ok) lastFailureAt = System.currentTimeMillis()
        PolicyManager.applyAll(ctx)  // izinler, kaldırma engeli, kısıtlamalar geri
    }
}

class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val code = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
        val ok = code == PackageInstaller.STATUS_SUCCESS
        Log.i("UpuKiosk", "HMI kurulum sonucu: status=$code msg=$msg")
        if (code == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            // Device Owner'da beklenmez; olursa teknisyen yönetici menüsünden tekrar dener.
            Log.w("UpuKiosk", "Kurulum kullanıcı onayı istedi (beklenmiyordu)")
        }
        // KioskActivity'yi burada başlatmıyoruz: kurulum sihirbazı henüz bitmemiş olabilir.
        // KioskActivity upu.io yüklenene kadar durumu kendisi kontrol eder.
        HmiInstaller.onResult(ctx, ok, msg)
    }
}
