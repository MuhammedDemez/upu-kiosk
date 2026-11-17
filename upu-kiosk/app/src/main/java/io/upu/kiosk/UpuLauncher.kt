package io.upu.kiosk

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.util.Log

/** upu.io HMI uygulamasını kilit modunda başlatır (Android 9+ / API 28). */
object UpuLauncher {

    fun isInstalled(ctx: Context) =
        ctx.packageManager.getLaunchIntentForPackage(BuildConfig.UPU_APP_PACKAGE) != null

    fun launch(ctx: Context, clearTask: Boolean = false): Boolean {
        val intent = ctx.packageManager.getLaunchIntentForPackage(BuildConfig.UPU_APP_PACKAGE)
            ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (clearTask) intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val options = ActivityOptions.makeBasic()
        if (PolicyManager.isDeviceOwner(ctx) && !AdminState.isPaused(ctx)) {
            options.setLockTaskEnabled(true)
        }
        return try {
            ctx.startActivity(intent, options.toBundle())
            true
        } catch (e: Exception) {
            Log.e("UpuKiosk", "upu.io başlatılamadı", e)
            false
        }
    }
}
