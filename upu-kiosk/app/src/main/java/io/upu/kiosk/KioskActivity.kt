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
import androidx.compose.foundation.Image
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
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
    private var targetLabel by mutableStateOf("")
    private var lockOff by mutableStateOf(false)
    /** Device Owner yok: hafif kiosk (kilit yok; ana ekran + otomatik açma + Android sabitleme). */
    private var softMode by mutableStateOf(false)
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
                targetLabel = targetLabel,
                lockOff = lockOff,
                softMode = softMode,
                onStartNow = { startUpuNow() },
                onCornerTap = { onCornerTap() },
                onOpenAdmin = { startActivity(Intent(this, AdminActivity::class.java)) },
            )
        }
    }

    override fun onResume() {
        super.onResume()
        lockOff = false
        softMode = false
        if (!dpm.isDeviceOwnerApp(packageName)) {
            resumeSoftMode()
            return
        }
        PolicyManager.applyAll(this)
        val target = TargetApp.get(this)
        targetLabel = if (target != null) TargetApp.label(this, target) else ""

        if (!AdminState.isKioskEnabled(this)) {
            // Kilit kapalı: yetki duruyor, tablet normal kullanılıyor.
            try { stopLockTask() } catch (e: Exception) { /* zaten kilitli değil */ }
            lockOff = true
            status = "Kiosk kilidi kapalı. Açmak için yönetici menüsüne girin."
            countdown = null
            return
        }

        if (AdminState.isPaused(this)) {
            val min = (AdminState.pausedRemainingMs(this) / 60_000L) + 1
            lockOff = true
            status = "Kiosk duraklatıldı (~$min dk). Tablet normal kullanılabilir;\nsüre dolunca kilit kendiliğinden geri gelir."
            countdown = null
            return
        }

        val am = getSystemService(ActivityManager::class.java)
        if (am.lockTaskModeState == ActivityManager.LOCK_TASK_MODE_NONE) {
            try { startLockTask() } catch (e: Exception) { Log.e(TAG, "startLockTask başarısız", e) }
        }

        // İlk kurulum: PIN belirlenmeden hiçbir uygulama açılmaz.
        if (!AdminState.hasPin(this)) {
            status = "İlk kurulum: yönetici PIN'i belirleyin"
            startActivity(Intent(this, AdminActivity::class.java))
            return
        }

        if (target == null) {
            if (ProvisioningConfig.hasHmiSource(this)) {
                waitForUpuInstall()  // QR kurulumu: HMI indiriliyor
            } else {
                status = "Kilitlenecek uygulama seçilmedi.\nSol üst köşeye 7 kez dokunup yönetici menüsünden seçin."
                countdown = null
            }
            return
        }

        if (!UpuLauncher.isInstalled(this)) {
            status = "Seçili uygulama yüklü değil: $targetLabel"
            countdown = null
            return
        }

        status = ""
        startCountdown(if (firstLaunchSinceBoot) 2 else 10)
    }

    /**
     * Hafif kiosk: tam kilit (Device Owner) kurulmamışken. Kilitleyemez ama ana ekran olur,
     * seçili uygulamayı açar ve kapanınca yeniden açar. Android'in "uygulama sabitleme"
     * özelliğiyle birlikte kullanılır. Tam kilide geçiş: Yönetici menüsü > Tam kilit kurulumu.
     */
    private fun resumeSoftMode() {
        softMode = true
        val target = TargetApp.get(this)
        targetLabel = if (target != null) TargetApp.label(this, target) else ""
        if (!AdminState.hasPin(this)) {
            status = "İlk kurulum: yönetici PIN'ini belirleyin"
            startActivity(Intent(this, AdminActivity::class.java))
            return
        }
        if (target == null) {
            status = "Hafif kiosk modu.\nKilitlenecek uygulamayı yönetici menüsünden seçin."
            countdown = null
            return
        }
        if (!UpuLauncher.isInstalled(this)) {
            status = "Seçili uygulama yüklü değil: $targetLabel"
            countdown = null
            return
        }
        status = "Hafif kiosk modu · Tam kilit için: Yönetici menüsü > Tam kilit kurulumu"
        startCountdown(if (firstLaunchSinceBoot) 3 else 10)
    }

    /** QR kurulumundan sonra HMI indirilip kurulana kadar bekler, sonra başlatır. */
    private fun waitForUpuInstall() {
        cancelCountdown()
        HmiInstaller.ensureInstalled(this)
        countdownJob = lifecycleScope.launch {
            while (!UpuLauncher.isInstalled(this@KioskActivity)) {
                status = HmiInstaller.status.ifEmpty { "Uygulama indiriliyor…" }
                if (!HmiInstaller.isRunning()) HmiInstaller.ensureInstalled(this@KioskActivity)
                delay(3000)
            }
            targetLabel = TargetApp.label(this@KioskActivity, TargetApp.get(this@KioskActivity))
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
            status = "Uygulama başlatılamadı: $targetLabel"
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
    targetLabel: String,
    lockOff: Boolean,
    softMode: Boolean,
    onStartNow: () -> Unit,
    onCornerTap: () -> Unit,
    onOpenAdmin: () -> Unit,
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
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Image(
                painter = painterResource(R.drawable.upu_logo_white),
                contentDescription = "upu",
                modifier = Modifier.size(96.dp),
            )
            Text(stringResource(R.string.app_name), color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.Bold)
            if (targetLabel.isNotEmpty() && !lockOff) {
                Text("Kilitli uygulama: $targetLabel", color = Color(0xFF8B95A1), fontSize = 18.sp)
            }
            if (status.isNotEmpty()) {
                Text(status, color = Color(0xFFFFC857), fontSize = 22.sp, textAlign = TextAlign.Center)
            }
            if (countdown != null) {
                Text(
                    "$targetLabel $countdown sn içinde açılıyor",
                    color = Color(0xFFB8C1CC), fontSize = 24.sp
                )
            }
            if (lockOff) {
                Button(
                    onClick = onOpenAdmin,
                    modifier = Modifier.height(72.dp).widthIn(min = 320.dp),
                ) { Text("Yönetici menüsü", fontSize = 24.sp) }
            } else if (targetLabel.isNotEmpty()) {
                Button(
                    onClick = onStartNow,
                    modifier = Modifier.height(80.dp).widthIn(min = 320.dp),
                ) { Text("Şimdi başlat", fontSize = 26.sp) }
            }
            if (softMode) {
                OutlinedButton(
                    onClick = onOpenAdmin,
                    modifier = Modifier.height(60.dp).widthIn(min = 320.dp),
                ) { Text("Yönetici menüsü", fontSize = 20.sp) }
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
