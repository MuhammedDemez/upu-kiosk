package io.upu.kiosk

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.net.wifi.WifiConfiguration
import android.net.wifi.WifiManager
import android.os.Build
import android.os.UserManager
import android.util.Log

/**
 * Fabrika Wi-Fi ağını sisteme tanımlar. Android 10+ addNetwork() normal uygulamalara
 * kapalıdır, Device Owner için çalışır. Şifre saklanmaz, loglanmaz, gösterilmez.
 */
object WifiConfigurator {
    private const val TAG = "UpuKiosk"

    enum class Security { WPA2, WPA3 }

    @Suppress("DEPRECATION")
    fun addFactoryWifi(ctx: Context, ssid: String, password: String, security: Security): Boolean {
        val dpm = ctx.getSystemService(DevicePolicyManager::class.java)
        val admin = KioskAdminReceiver.component(ctx)
        val wm = ctx.applicationContext.getSystemService(WifiManager::class.java)

        if (!dpm.isDeviceOwnerApp(ctx.packageName)) {
            Log.e(TAG, "Wi-Fi: uygulama Device Owner değil")
            return false
        }
        // Kısıtlama ağ eklenirken geçici kaldırılır, finally'de geri konur.
        dpm.clearUserRestriction(admin, UserManager.DISALLOW_CONFIG_WIFI)
        try {
            if (!wm.isWifiEnabled) wm.isWifiEnabled = true  // DO için çalışır
            val conf = WifiConfiguration().apply {
                SSID = "\"$ssid\""
                preSharedKey = "\"$password\""
                if (security == Security.WPA3 && Build.VERSION.SDK_INT >= 30) {
                    setSecurityParams(WifiConfiguration.SECURITY_TYPE_SAE)
                }
            }
            val id = wm.addNetwork(conf)
            if (id == -1) {
                // Şifre LOGLANMAZ; yalnızca tanılama bilgisi.
                Log.e(
                    TAG, "addNetwork -1 döndü. ssidUzunluk=${ssid.length} " +
                        "güvenlik=$security wifiAçık=${wm.isWifiEnabled} sdk=${Build.VERSION.SDK_INT}"
                )
                return false
            }
            val ok = wm.enableNetwork(id, true)
            Log.i(TAG, "Wi-Fi ağı tanımlandı (id=$id, enable=$ok)")
            return ok
        } catch (e: Exception) {
            Log.e(TAG, "Wi-Fi tanımlama hatası: ${e.javaClass.simpleName}")
            return false
        } finally {
            dpm.addUserRestriction(admin, UserManager.DISALLOW_CONFIG_WIFI)
        }
    }
}
