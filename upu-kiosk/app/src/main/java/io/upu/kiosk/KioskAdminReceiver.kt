package io.upu.kiosk

import android.app.admin.DeviceAdminReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log

/** Uygulamanın Device Owner kimliği. Kilit giriş/çıkış olaylarını loglar. */
class KioskAdminReceiver : DeviceAdminReceiver() {

    override fun onEnabled(context: Context, intent: Intent) {
        Log.i(TAG, "Device admin etkin")
    }

    /** Eski kurulum akışı (Android 9) için: QR ayarlarını kaydet, HMI indirmesini başlat. */
    @Suppress("DEPRECATION")
    override fun onProfileProvisioningComplete(context: Context, intent: Intent) {
        val extras: android.os.PersistableBundle? =
            intent.getParcelableExtra(android.app.admin.DevicePolicyManager.EXTRA_PROVISIONING_ADMIN_EXTRAS_BUNDLE)
        ProvisioningConfig.saveFrom(context, extras)
        PolicyManager.applyAll(context)
        HmiInstaller.ensureInstalled(context)
        Log.i(TAG, "Kurulum tamamlandı")
    }

    override fun onLockTaskModeEntering(context: Context, intent: Intent, pkg: String) {
        Log.i(TAG, "Kilit moduna girildi: $pkg")
    }

    override fun onLockTaskModeExiting(context: Context, intent: Intent) {
        Log.i(TAG, "Kilit modundan çıkıldı")
    }

    companion object {
        const val TAG = "UpuKiosk"
        fun component(ctx: Context) = ComponentName(ctx, KioskAdminReceiver::class.java)
    }
}
