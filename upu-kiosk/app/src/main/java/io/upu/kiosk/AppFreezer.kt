package io.upu.kiosk

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.util.Log
import java.util.concurrent.Executors

/**
 * Uygulama dondurma özelliği (v1.4.0) kaldırıldı. Bu sınıf yalnızca temizlik yapar:
 * v1.4.0'ın setApplicationHidden ile gizlediği uygulamaları (`kiosk_freezer` → `frozen`)
 * geri açar ve kaydı siler. Liste boşalınca hiçbir şey yapmaz.
 */
object AppFreezer {
    private const val TAG = "UpuKiosk"
    private const val PREFS = "kiosk_freezer"
    private const val K_FROZEN = "frozen"

    /** setApplicationHidden çağrıları sırayla ve ana iş parçacığı dışında yapılır. */
    private val executor = Executors.newSingleThreadExecutor()

    /** [PolicyManager.applyAll] içinden: arka planda geri açar. */
    fun unfreezeLeftovers(ctx: Context) {
        val app = ctx.applicationContext
        if (frozen(app).isEmpty()) return
        executor.execute { unfreeze(app) }
    }

    /** Kiosk kaldırılırken: Device Owner bırakılmadan ÖNCE çağrılır ve bitmesi beklenir. */
    fun unfreezeLeftoversNow(ctx: Context) {
        try {
            executor.submit { unfreeze(ctx.applicationContext) }.get()
        } catch (e: Exception) {
            Log.e(TAG, "Uygulamalar geri açılamadı", e)
        }
    }

    private fun unfreeze(ctx: Context) {
        try {
            val frozen = frozen(ctx)
            if (frozen.isEmpty() || !PolicyManager.isDeviceOwner(ctx)) return
            val dpm = ctx.getSystemService(DevicePolicyManager::class.java)
            val admin = KioskAdminReceiver.component(ctx)
            val remaining = frozen.filterNot { pkg ->
                try {
                    dpm.setApplicationHidden(admin, pkg, false) || !dpm.isApplicationHidden(admin, pkg)
                } catch (e: Exception) {
                    // Paket artık yok vb.: listeden düşür
                    Log.w(TAG, "Açılamadı: $pkg (${e.message})")
                    true
                }
            }.toSet()
            prefs(ctx).edit().putStringSet(K_FROZEN, remaining).apply()
            Log.i(TAG, "Eski dondurma temizlendi: ${frozen.size - remaining.size} uygulama geri açıldı")
        } catch (e: Exception) {
            Log.e(TAG, "Dondurma temizliği başarısız", e)
        }
    }

    private fun frozen(ctx: Context): Set<String> =
        prefs(ctx).getStringSet(K_FROZEN, emptySet())!!.toSet()

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
