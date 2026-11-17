package io.upu.kiosk

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.PersistableBundle
import android.util.Log

/**
 * QR kurulumundan gelen ayarlar (PROVISIONING_ADMIN_EXTRAS_BUNDLE).
 * QR'daki anahtarlar:
 *   upu_hmi_apk_url    : upu.io HMI APK'sının HTTPS adresi
 *   upu_hmi_apk_sha256 : APK dosyasının SHA-256 özeti (hex, 64 karakter)
 */
object ProvisioningConfig {
    private const val PREFS = "kiosk_provisioning"
    const val KEY_HMI_URL = "upu_hmi_apk_url"
    const val KEY_HMI_SHA256 = "upu_hmi_apk_sha256"

    private fun p(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun saveFrom(ctx: Context, extras: PersistableBundle?) {
        if (extras == null) return
        val url = extras.getString(KEY_HMI_URL)
        val sha = extras.getString(KEY_HMI_SHA256)
        p(ctx).edit().apply {
            if (!url.isNullOrBlank()) putString(KEY_HMI_URL, url.trim())
            if (!sha.isNullOrBlank()) putString(KEY_HMI_SHA256, sha.trim().lowercase())
        }.apply()
        Log.i("UpuKiosk", "QR ayarları kaydedildi (hmiUrl=${!url.isNullOrBlank()}, sha=${!sha.isNullOrBlank()})")
    }

    fun hmiUrl(ctx: Context): String? = p(ctx).getString(KEY_HMI_URL, null)
    fun hmiSha256(ctx: Context): String? = p(ctx).getString(KEY_HMI_SHA256, null)
    fun hasHmiSource(ctx: Context) = !hmiUrl(ctx).isNullOrBlank() && !hmiSha256(ctx).isNullOrBlank()
}

@Suppress("DEPRECATION")
private fun Intent.adminExtras(): PersistableBundle? =
    if (Build.VERSION.SDK_INT >= 33)
        getParcelableExtra(DevicePolicyManager.EXTRA_PROVISIONING_ADMIN_EXTRAS_BUNDLE, PersistableBundle::class.java)
    else
        getParcelableExtra(DevicePolicyManager.EXTRA_PROVISIONING_ADMIN_EXTRAS_BUNDLE)

/** Kurulum sihirbazı hangi modu istediğimizi sorar: tam yönetilen cihaz (Device Owner). */
class ProvisioningModeActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ProvisioningConfig.saveFrom(this, intent.adminExtras())
        val result = Intent().putExtra(
            DevicePolicyManager.EXTRA_PROVISIONING_MODE,
            DevicePolicyManager.PROVISIONING_MODE_FULLY_MANAGED_DEVICE,
        )
        setResult(RESULT_OK, result)
        finish()
    }
}

/**
 * Device Owner atandıktan sonra, sihirbaz bitmeden çağrılır.
 * Politikalar uygulanır (HOME = Kiosk dahil) ve upu.io HMI indirmesi başlatılır.
 * Kilit (startLockTask) burada başlatılmaz; sihirbaz bitince KioskActivity başlatır.
 */
class PolicyComplianceActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ProvisioningConfig.saveFrom(this, intent.adminExtras())
        PolicyManager.applyAll(this)
        HmiInstaller.ensureInstalled(applicationContext)
        setResult(RESULT_OK)
        finish()
    }
}
