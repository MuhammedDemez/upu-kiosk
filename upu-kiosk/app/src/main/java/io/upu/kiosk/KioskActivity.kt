package io.upu.kiosk

import android.app.ActivityManager
import android.app.admin.DevicePolicyManager
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Ana ekran (HOME). Kilidi başlatır ve upu.io'yu açar.
 * upu.io hangi sebeple kapanırsa kapansın bu ekran öne gelir ve geri sayımla yeniden açar.
 */
class KioskActivity : ComponentActivity() {

    private lateinit var dpm: DevicePolicyManager

    private var status by mutableStateOf("")
    private var countdown by mutableStateOf<Int?>(null)
    private var countdownJob: Job? = null
    private val cornerTaps = ArrayDeque<Long>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        dpm = getSystemService(DevicePolicyManager::class.java)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        // Geri tuşu hiçbir şey yapmaz.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {}
        })

        setContent {
            KioskScreen(
                status = status,
                countdown = countdown,
                onStartNow = { startUpuNow() },
                onCornerTap = { onCornerTap() },
            )
        }
    }

    override fun onResume() {
        super.onResume()
        if (!dpm.isDeviceOwnerApp(packageName)) {
            status = "Cihaz sahibi değil – kurulum gerekli"
            countdown = null
            return
        }
        PolicyManager.applyAll(this)

        if (AdminState.isPaused(this)) {
            val min = (AdminState.pausedRemainingMs(this) / 60_000L) + 1
            status = "Kiosk bakım için duraklatıldı (~$min dk)"
            countdown = null
            return
        }

        val am = getSystemService(ActivityManager::class.java)
        if (am.lockTaskModeState == ActivityManager.LOCK_TASK_MODE_NONE) {
            try { startLockTask() } catch (e: Exception) { Log.e(TAG, "startLockTask başarısız", e) }
        }

        // İlk kurulum: PIN belirlenmeden upu.io açılmaz.
        if (!AdminState.hasPin(this)) {
            status = "İlk kurulum: yönetici PIN'i belirleyin"
            startActivity(Intent(this, AdminActivity::class.java))
            return
        }

        if (!UpuLauncher.isInstalled(this)) {
            waitForUpuInstall()
            return
        }

        status = ""
        startCountdown(if (firstLaunchSinceBoot) 2 else 10)
    }

    /** QR kurulumundan sonra upu.io HMI indirilip kurulana kadar bekler, sonra başlatır. */
    private fun waitForUpuInstall() {
        cancelCountdown()
        HmiInstaller.ensureInstalled(this)
        countdownJob = lifecycleScope.launch {
            while (!UpuLauncher.isInstalled(this@KioskActivity)) {
                status = HmiInstaller.status.ifEmpty { "upu.io yüklü değil (${BuildConfig.UPU_APP_PACKAGE})" }
                if (!HmiInstaller.isRunning()) HmiInstaller.ensureInstalled(this@KioskActivity)
                delay(3000)
            }
            status = ""
            startCountdown(2)
        }
    }

    override fun onPause() {
        super.onPause()
        cancelCountdown()
    }

    private fun startCountdown(seconds: Int) {
        cancelCountdown()
        countdownJob = lifecycleScope.launch {
            for (s in seconds downTo 1) {
                countdown = s
                delay(1000)
            }
            countdown = null
            startUpuNow()
        }
    }

    private fun cancelCountdown() {
        countdownJob?.cancel()
        countdownJob = null
        countdown = null
    }

    private fun startUpuNow() {
        cancelCountdown()
        if (UpuLauncher.launch(this)) {
            firstLaunchSinceBoot = false
        } else {
            status = "upu.io başlatılamadı (${BuildConfig.UPU_APP_PACKAGE})"
        }
    }

    /** Gizli köşe: 3 saniye içinde 7 dokunuş → yönetici menüsü (PIN ister). */
    private fun onCornerTap() {
        val now = SystemClock.elapsedRealtime()
        while (cornerTaps.isNotEmpty() && now - cornerTaps.first() > 3000) cornerTaps.removeFirst()
        cornerTaps.addLast(now)
        if (cornerTaps.size >= 7) {
            cornerTaps.clear()
            startActivity(Intent(this, AdminActivity::class.java))
        }
    }

    companion object {
        private const val TAG = "UpuKiosk"
        /** Süreç yeniden başlarsa tekrar true olur; bu durumda kısa geri sayım kabul edilebilir. */
        @Volatile var firstLaunchSinceBoot = true
    }
}

@Composable
private fun KioskScreen(
    status: String,
    countdown: Int?,
    onStartNow: () -> Unit,
    onCornerTap: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF0E1116))
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            Text("upu.io", color = Color.White, fontSize = 72.sp, fontWeight = FontWeight.Bold)
            if (status.isNotEmpty()) {
                Text(status, color = Color(0xFFFFC857), fontSize = 22.sp, textAlign = TextAlign.Center)
            }
            if (countdown != null) {
                Text(
                    "upu.io $countdown sn içinde açılıyor",
                    color = Color(0xFFB8C1CC), fontSize = 24.sp
                )
            }
            Button(
                onClick = onStartNow,
                modifier = Modifier
                    .height(80.dp)
                    .widthIn(min = 320.dp),
            ) {
                Text("Şimdi başlat", fontSize = 26.sp)
            }
        }

        // Gizli yönetici köşesi (sol üst, 80x80 dp, görünmez).
        Box(
            Modifier
                .align(Alignment.TopStart)
                .size(80.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onCornerTap,
                )
        )
    }
}
