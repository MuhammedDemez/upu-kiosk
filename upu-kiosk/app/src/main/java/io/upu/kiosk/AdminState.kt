package io.upu.kiosk

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * PIN özeti, hatalı deneme sayacı, duraklatma ve hata ayıklama süreleri.
 * PIN düz metin tutulmaz: PBKDF2WithHmacSHA256 + rastgele salt.
 */
object AdminState {
    private const val PREFS = "kiosk_admin"
    private const val K_HASH = "pin_hash"
    private const val K_SALT = "pin_salt"
    private const val K_FAILS = "pin_fails"
    private const val K_LOCKOUT_UNTIL = "pin_lockout_until"
    private const val K_PAUSED_UNTIL = "paused_until"
    private const val K_DEBUG_UNTIL = "debug_until"
    private const val K_KIOSK_ENABLED = "kiosk_enabled"

    private const val ITERATIONS = 120_000
    private const val KEY_BITS = 256
    const val MAX_FAILS = 5
    const val LOCKOUT_MS = 5 * 60_000L
    const val PIN_MIN = 4
    const val PIN_MAX = 12

    enum class PinResult { OK, WRONG, LOCKED }

    private fun p(ctx: Context): SharedPreferences =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun now() = System.currentTimeMillis()

    // ---------- PIN ----------

    fun hasPin(ctx: Context) = p(ctx).contains(K_HASH)

    fun isValidPinFormat(pin: String) =
        pin.length in PIN_MIN..PIN_MAX && pin.all { it.isDigit() }

    fun setPin(ctx: Context, pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = pbkdf2(pin, salt)
        p(ctx).edit()
            .putString(K_SALT, b64(salt))
            .putString(K_HASH, b64(hash))
            .putInt(K_FAILS, 0)
            .putLong(K_LOCKOUT_UNTIL, 0)
            .apply()
    }

    fun lockoutRemainingMs(ctx: Context): Long =
        (p(ctx).getLong(K_LOCKOUT_UNTIL, 0) - now()).coerceAtLeast(0)

    fun verifyPin(ctx: Context, pin: String): PinResult {
        if (lockoutRemainingMs(ctx) > 0) return PinResult.LOCKED
        val prefs = p(ctx)
        val salt = prefs.getString(K_SALT, null)?.let { unb64(it) } ?: return PinResult.WRONG
        val stored = prefs.getString(K_HASH, null)?.let { unb64(it) } ?: return PinResult.WRONG
        if (MessageDigest.isEqual(stored, pbkdf2(pin, salt))) {
            prefs.edit().putInt(K_FAILS, 0).apply()
            return PinResult.OK
        }
        val fails = prefs.getInt(K_FAILS, 0) + 1
        return if (fails >= MAX_FAILS) {
            prefs.edit().putInt(K_FAILS, 0).putLong(K_LOCKOUT_UNTIL, now() + LOCKOUT_MS).apply()
            PinResult.LOCKED
        } else {
            prefs.edit().putInt(K_FAILS, fails).apply()
            PinResult.WRONG
        }
    }

    fun remainingAttempts(ctx: Context) = MAX_FAILS - p(ctx).getInt(K_FAILS, 0)

    // ---------- Duraklatma ----------

    fun isPaused(ctx: Context) = p(ctx).getLong(K_PAUSED_UNTIL, 0) > now()
    fun pausedRemainingMs(ctx: Context) =
        (p(ctx).getLong(K_PAUSED_UNTIL, 0) - now()).coerceAtLeast(0)
    fun setPausedUntil(ctx: Context, until: Long) = p(ctx).edit().putLong(K_PAUSED_UNTIL, until).apply()
    fun clearPause(ctx: Context) = p(ctx).edit().remove(K_PAUSED_UNTIL).apply()

    // ---------- USB hata ayıklama penceresi ----------

    fun isDebugWindowOpen(ctx: Context) = p(ctx).getLong(K_DEBUG_UNTIL, 0) > now()
    fun setDebugUntil(ctx: Context, until: Long) = p(ctx).edit().putLong(K_DEBUG_UNTIL, until).apply()
    fun clearDebug(ctx: Context) = p(ctx).edit().remove(K_DEBUG_UNTIL).apply()

    // ---------- Kiosk kilidi açık/kapalı (kalıcı, yetki korunur) ----------

    fun isKioskEnabled(ctx: Context) = p(ctx).getBoolean(K_KIOSK_ENABLED, true)
    fun setKioskEnabled(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean(K_KIOSK_ENABLED, on).apply()

    fun clearAll(ctx: Context) = p(ctx).edit().clear().apply()

    // ---------- yardımcılar ----------

    private fun pbkdf2(pin: String, salt: ByteArray): ByteArray {
        val chars = pin.toCharArray()
        val spec = PBEKeySpec(chars, salt, ITERATIONS, KEY_BITS)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
            chars.fill('\u0000')
        }
    }

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
    private fun unb64(s: String) = Base64.decode(s, Base64.NO_WRAP)
}
