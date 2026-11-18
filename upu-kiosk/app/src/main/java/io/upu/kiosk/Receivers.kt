package io.upu.kiosk

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Yedek mekanizma: açılışta KioskActivity'yi başlatır. Asıl mekanizma HOME olmaktır.
 * Yeniden başlatma duraklatmayı ve hata ayıklama penceresini sıfırlar (Bölüm 4.5).
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        Log.i("UpuKiosk", "Açılış alındı")
        AdminState.clearPause(ctx)
        AdminState.clearDebug(ctx)
        PolicyManager.applyAll(ctx)
        if (!AdminState.isKioskEnabled(ctx)) return  // kilit kapalı: tablet normal açılır
        ctx.startActivity(
            Intent(ctx, KioskActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

/** Duraklatma veya USB hata ayıklama süresi dolunca politikaları geri uygular. */
class RestoreReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val pauseEnd = PolicyManager.isPauseEndAction(intent.action)
        if (pauseEnd) AdminState.clearPause(ctx)
        if (PolicyManager.isDebugEndAction(intent.action)) AdminState.clearDebug(ctx)
        PolicyManager.applyAll(ctx)
        Log.i("UpuKiosk", "Politikalar geri uygulandı (${intent.action})")
        if (pauseEnd && AdminState.isKioskEnabled(ctx)) {
            ctx.startActivity(
                Intent(ctx, KioskActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}
