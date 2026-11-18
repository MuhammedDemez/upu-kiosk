package io.upu.kiosk

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.util.Log

/** Seçili uygulamayı kilit modunda başlatır (Android 9+ / API 28). */
object UpuLauncher {

    fun isInstalled(ctx: Context): Boolean {
        val pkg = TargetApp.get(ctx) ?: return false
        return ctx.packageManager.getLaunchIntentForPackage(pkg) != null
    }

    fun launch(ctx: Context, clearTask: Boolean = false): Boolean {
        val pkg = TargetApp.get(ctx) ?: return false
        val intent = ctx.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (clearTask) intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val options = ActivityOptions.makeBasic()
        if (PolicyManager.isDeviceOwner(ctx) && AdminState.isKioskEnabled(ctx) && !AdminState.isPaused(ctx)) {
            options.setLockTaskEnabled(true)
        }
        return try {
            ctx.startActivity(intent, options.toBundle())
            true
        } catch (e: Exception) {
            Log.e("UpuKiosk", "$pkg başlatılamadı", e)
            false
        }
    }
}
