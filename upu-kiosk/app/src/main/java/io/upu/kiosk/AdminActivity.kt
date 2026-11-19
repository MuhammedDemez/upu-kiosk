package io.upu.kiosk

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.net.Inet4Address

/** PIN korumalı yönetici menüsü (Bölüm 4.7). */
class AdminActivity : ComponentActivity() {

    private enum class Screen { SET_PIN, ENTER_PIN, MENU, PICK_APP, WIFI, INFO, CHANGE_PIN, REMOVE_1, REMOVE_2 }

    private var screen by mutableStateOf(Screen.ENTER_PIN)
    private var message by mutableStateOf("")
    /** Menüdeki durum (duraklatma vb.) değişince yeniden çizmek için. */
    private var tick by mutableStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        screen = if (AdminState.hasPin(this)) Screen.ENTER_PIN else Screen.SET_PIN

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when (screen) {
                    Screen.SET_PIN -> Unit // PIN belirlenmeden çıkılamaz
                    Screen.PICK_APP, Screen.WIFI, Screen.INFO, Screen.CHANGE_PIN, Screen.REMOVE_1, Screen.REMOVE_2 -> go(Screen.MENU)
                    else -> finish()
                }
            }
        })

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .background(Color(0xFF0E1116))
                        .verticalScroll(rememberScrollState())
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    when (screen) {
                        Screen.SET_PIN -> NewPinForm("Yönetici PIN'i belirleyin") { pin ->
                            AdminState.setPin(this@AdminActivity, pin)
                            toast("PIN kaydedildi")
                            go(if (TargetApp.get(this@AdminActivity) == null) Screen.PICK_APP else Screen.MENU)
                        }
                        Screen.ENTER_PIN -> EnterPinForm()
                        Screen.MENU -> Menu()
                        Screen.PICK_APP -> PickApp()
                        Screen.WIFI -> WifiForm()
                        Screen.INFO -> DeviceInfo()
                        Screen.CHANGE_PIN -> NewPinForm("Yeni PIN") { pin ->
                            AdminState.setPin(this@AdminActivity, pin)
                            toast("PIN değiştirildi")
                            go(Screen.MENU)
                        }
                        Screen.REMOVE_1 -> RemoveStep1()
                        Screen.REMOVE_2 -> RemoveStep2()
                    }
                    if (message.isNotEmpty()) {
                        Text(message, color = Color(0xFFFFC857), fontSize = 18.sp)
                    }
                }
            }
        }
    }

    /** Menü açık bırakılmasın: ekran terk edilince kapanır, tekrar PIN gerekir. */
    override fun onStop() {
        super.onStop()
        if (screen != Screen.SET_PIN && !isChangingConfigurations) finish()
    }

    private fun go(s: Screen) { message = ""; screen = s }

    /** Kilit kapalı/duraklatılmış: tabletin kendi ana ekranına git. */
    private fun goHomeScreen() {
        finishAffinity()
        try {
            startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) { /* ana ekran yoksa sorun değil */ }
    }

    /** Kilit açıldı: kiosk ekranını aç, o da kilitleyip uygulamayı başlatır. */
    private fun openKiosk() {
        startActivity(Intent(this, KioskActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        finish()
    }
    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()

    // ---------------- PIN ----------------

    @Composable
    private fun Title(t: String) =
        Text(t, color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)

    @Composable
    private fun PinField(label: String, value: String, onChange: (String) -> Unit) {
        OutlinedTextField(
            value = value,
            onValueChange = { v -> onChange(v.filter { it.isDigit() }.take(AdminState.PIN_MAX)) },
            label = { Text(label) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth(),
        )
    }

    @Composable
    private fun NewPinForm(title: String, onSaved: (String) -> Unit) {
        var p1 by remember { mutableStateOf("") }
        var p2 by remember { mutableStateOf("") }
        Title(title)
        Text("${AdminState.PIN_MIN}–${AdminState.PIN_MAX} haneli, sadece rakam", color = Color.Gray)
        PinField("PIN", p1) { p1 = it }
        PinField("PIN (tekrar)", p2) { p2 = it }
        Button(onClick = {
            when {
                !AdminState.isValidPinFormat(p1) -> message = "PIN ${AdminState.PIN_MIN}–${AdminState.PIN_MAX} haneli olmalı"
                p1 != p2 -> message = "PIN'ler eşleşmiyor"
                else -> { onSaved(p1); p1 = ""; p2 = "" }
            }
        }) { Text("Kaydet") }
    }

    @Composable
    private fun EnterPinForm() {
        var pin by remember { mutableStateOf("") }
        Title("Yönetici girişi")
        PinField("PIN", pin) { pin = it }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = {
                when (AdminState.verifyPin(this@AdminActivity, pin)) {
                    AdminState.PinResult.OK -> go(Screen.MENU)
                    AdminState.PinResult.WRONG ->
                        message = "Hatalı PIN. Kalan deneme: ${AdminState.remainingAttempts(this@AdminActivity)}"
                    AdminState.PinResult.LOCKED -> {
                        val sec = AdminState.lockoutRemainingMs(this@AdminActivity) / 1000 + 1
                        message = "Çok fazla hatalı deneme. $sec sn bekleyin."
                    }
                }
                pin = ""
            }) { Text("Giriş") }
            OutlinedButton(onClick = { finish() }) { Text("Vazgeç") }
        }
    }

    // ---------------- Menü ----------------

    @Composable
    private fun MenuButton(text: String, danger: Boolean = false, onClick: () -> Unit) {
        Button(
            onClick = onClick,
            colors = if (danger) ButtonDefaults.buttonColors(containerColor = Color(0xFFB3261E))
            else ButtonDefaults.buttonColors(),
            modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth().height(60.dp),
        ) { Text(text, fontSize = 18.sp) }
    }

    @Composable
    private fun SectionLabel(t: String) =
        Text(t, color = Color(0xFF8B95A1), fontSize = 15.sp,
            modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(top = 8.dp))

    @Composable
    private fun Menu() {
        val ctx = this@AdminActivity
        @Suppress("UNUSED_VARIABLE") val t = tick
        val paused = AdminState.isPaused(ctx)
        val enabled = AdminState.isKioskEnabled(ctx)
        val target = TargetApp.get(ctx)
        Title("Yönetici menüsü")
        Text(
            "Kilit: " + (if (!enabled) "KAPALI" else if (paused) "duraklatıldı" else "açık") +
                "  ·  Uygulama: " + TargetApp.label(ctx, target),
            color = Color(0xFFB8C1CC), fontSize = 16.sp,
        )

        SectionLabel("KİOSK")
        MenuButton("Kilitlenecek uygulamayı seç") { go(Screen.PICK_APP) }
        if (enabled) {
            MenuButton("Kiosk kilidini kapat") {
                PolicyManager.setKioskEnabled(ctx, false)
                toast("Kiosk kilidi kapatıldı. Tablet normal kullanılabilir.")
                goHomeScreen()
            }
        } else {
            MenuButton("Kiosk kilidini aç") {
                PolicyManager.setKioskEnabled(ctx, true)
                toast("Kiosk kilidi açıldı")
                openKiosk()
            }
        }
        if (target != null) {
            MenuButton("Uygulamayı yeniden başlat") {
                if (UpuLauncher.launch(ctx, clearTask = true)) finish()
                else message = "Uygulama başlatılamadı"
            }
        }

        if (enabled) {
            SectionLabel("BAKIM")
            if (!paused) {
                MenuButton("Kiosk'u 15 dk duraklat") {
                    PolicyManager.pauseLock(ctx, 15)
                    toast("Kiosk 15 dk duraklatıldı. Süre dolunca kilit geri gelir.")
                    goHomeScreen()
                }
            } else {
                MenuButton("Duraklatmayı şimdi bitir") {
                    PolicyManager.endPauseNow(ctx)
                    openKiosk()
                }
            }
        }

        SectionLabel("CİHAZ")
        MenuButton("Wi-Fi ağını tanımla") { go(Screen.WIFI) }
        MenuButton(
            if (BuildConfig.PRODUCTION) "USB hata ayıklamayı 30 dk aç"
            else "USB hata ayıklama (debug build'de zaten açık)"
        ) {
            if (BuildConfig.PRODUCTION) {
                PolicyManager.openDebugWindow(ctx, 30)
                message = "USB hata ayıklama 30 dk açık. Geliştirici seçeneklerinden etkinleştirin."
            } else {
                message = "Debug build: ADB kısıtlaması hiç uygulanmaz."
            }
        }
        MenuButton("Cihaz bilgisi") { go(Screen.INFO) }
        MenuButton("PIN değiştir") { go(Screen.CHANGE_PIN) }

        SectionLabel("TEHLİKELİ")
        MenuButton("upu-kiosk'u tamamen kaldır", danger = true) { go(Screen.REMOVE_1) }
        OutlinedButton(onClick = { finish() }) { Text("Kapat") }
    }

    // ---------------- Uygulama seçimi ----------------

    @Composable
    private fun PickApp() {
        val ctx = this@AdminActivity
        val apps = remember { TargetApp.candidates(ctx) }
        val current = TargetApp.get(ctx)
        var query by remember { mutableStateOf("") }
        Title("Kilitlenecek uygulama")
        Text(
            "Seçtiğiniz uygulama kiosk modunda açılır. Ayarlar, tarayıcılar ve uygulama mağazaları listede yer almaz.",
            color = Color.Gray, fontSize = 15.sp,
            modifier = Modifier.widthIn(max = 560.dp),
        )
        OutlinedTextField(
            value = query, onValueChange = { query = it }, label = { Text("Ara") },
            singleLine = true, modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
        )
        val shown = apps.filter {
            query.isBlank() || it.label.contains(query, ignoreCase = true) || it.pkg.contains(query, ignoreCase = true)
        }
        if (shown.isEmpty()) Text("Uygulama bulunamadı", color = Color.Gray)
        shown.forEach { app ->
            val selected = app.pkg == current
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .widthIn(max = 560.dp).fillMaxWidth()
                    .background(
                        if (selected) Color(0xFF1F3A5F) else Color(0xFF161B22),
                        RoundedCornerShape(12.dp),
                    )
                    .clickable {
                        PolicyManager.changeTarget(ctx, app.pkg)
                        toast("${app.label} kilitlenecek")
                        go(Screen.MENU)
                    }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                val bmp = remember(app.pkg) {
                    try { app.icon?.toBitmap(96, 96)?.asImageBitmap() } catch (e: Exception) { null }
                }
                if (bmp != null) {
                    Image(bitmap = bmp, contentDescription = null, modifier = Modifier.size(44.dp))
                } else {
                    Spacer(Modifier.size(44.dp))
                }
                Column(Modifier.padding(start = 16.dp).weight(1f)) {
                    Text(app.label, color = Color.White, fontSize = 18.sp)
                    Text(app.pkg, color = Color.Gray, fontSize = 13.sp)
                }
                if (selected) Text("✓ seçili", color = Color(0xFF7CC4FF), fontSize = 15.sp)
            }
        }
        OutlinedButton(onClick = { go(Screen.MENU) }) { Text("Geri") }
    }

    // ---------------- Wi-Fi ----------------

    @Composable
    private fun WifiForm() {
        var ssid by remember { mutableStateOf("") }
        var password by remember { mutableStateOf("") }
        var sec by remember { mutableStateOf(WifiConfigurator.Security.WPA2) }
        Title("Wi-Fi ağını tanımla")
        OutlinedTextField(
            value = ssid, onValueChange = { ssid = it }, label = { Text("Ağ adı (SSID)") },
            singleLine = true, modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth(),
        )
        // Şifre hiçbir yerde gösterilmez (göster/gizle butonu bilinçli olarak yok).
        OutlinedTextField(
            value = password, onValueChange = { password = it }, label = { Text("Şifre") },
            singleLine = true, visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            WifiConfigurator.Security.entries.forEach { s ->
                RadioButton(selected = sec == s, onClick = { sec = s })
                Text(if (s == WifiConfigurator.Security.WPA2) "WPA2-Personal" else "WPA3-Personal",
                    color = Color.White, modifier = Modifier.padding(end = 20.dp))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = {
                if (ssid.isBlank() || password.length < 8) {
                    message = "SSID boş olamaz, şifre en az 8 karakter olmalı"
                } else {
                    val ok = WifiConfigurator.addFactoryWifi(this@AdminActivity, ssid.trim(), password, sec)
                    password = "" // bellekten at
                    message = if (ok) "Wi-Fi ağı tanımlandı" else "Wi-Fi tanımlanamadı (logcat: UpuKiosk)"
                }
            }) { Text("Kaydet") }
            OutlinedButton(onClick = { password = ""; go(Screen.MENU) }) { Text("Geri") }
        }
    }

    // ---------------- Cihaz bilgisi ----------------

    @SuppressLint("MissingPermission", "HardwareIds")
    @Suppress("DEPRECATION")
    @Composable
    private fun DeviceInfo() {
        val ctx = this@AdminActivity
        val serial = try { Build.getSerial() } catch (e: Exception) { "erişilemedi" }
        fun ver(pkg: String) = try {
            val pi = packageManager.getPackageInfo(pkg, 0)
            "${pi.versionName} (${pi.longVersionCode})"
        } catch (e: PackageManager.NameNotFoundException) { "yüklü değil" }
        val ip = try {
            val cm = getSystemService(ConnectivityManager::class.java)
            cm.getLinkProperties(cm.activeNetwork)?.linkAddresses
                ?.map { it.address }?.firstOrNull { it is Inet4Address }?.hostAddress ?: "-"
        } catch (e: Exception) { "-" }
        val wifiName = try {
            getSystemService(WifiManager::class.java).connectionInfo?.ssid ?: "-"
        } catch (e: Exception) { "-" }
        val lockState = when (getSystemService(ActivityManager::class.java).lockTaskModeState) {
            ActivityManager.LOCK_TASK_MODE_LOCKED -> "kilitli"
            ActivityManager.LOCK_TASK_MODE_PINNED -> "sabitlenmiş"
            else -> "yok"
        }
        val rows = listOf(
            "Model" to "${Build.MANUFACTURER} ${Build.MODEL}",
            "Android" to "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            "Seri no" to serial,
            "upu-kiosk" to ver(packageName) + if (BuildConfig.PRODUCTION) " · release" else " · debug",
            "Kilitli uygulama" to (TargetApp.get(ctx)?.let { "${TargetApp.label(ctx, it)} · $it · ${ver(it)}" } ?: "seçilmedi"),
            "Kiosk kilidi" to if (AdminState.isKioskEnabled(ctx)) "açık" else "kapalı",
            "Device Owner" to if (PolicyManager.isDeviceOwner(ctx)) "evet" else "HAYIR",
            "Kilit modu" to lockState,
            "Duraklatma" to if (AdminState.isPaused(ctx)) "açık" else "kapalı",
            "IP" to ip,
            "Wi-Fi adı" to wifiName,
        )
        Title("Cihaz bilgisi")
        rows.forEach { (k, v) ->
            Row(Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
                Text(k, color = Color.Gray, fontSize = 18.sp, modifier = Modifier.weight(0.4f))
                Text(v, color = Color.White, fontSize = 18.sp, modifier = Modifier.weight(0.6f))
            }
        }
        OutlinedButton(onClick = { go(Screen.MENU) }) { Text("Geri") }
    }

    // ---------------- Kaldırma (çift onay) ----------------

    @Composable
    private fun RemoveStep1() {
        Title("upu-kiosk'u tamamen kaldır")
        Text(
            "Tüm kısıtlamalar kalkar ve yönetici yetkisi SİLİNİR. Tekrar kurmak için bilgisayardan " +
                "(ADB) veya QR ile kurulum gerekir.\n\nSadece kilidi kapatmak istiyorsanız bunun yerine " +
                "menüdeki \"Kiosk kilidini kapat\" butonunu kullanın; yetki korunur.\n\n" +
                "Bu işlem yalnızca cihaz iadesi veya sıfırlama içindir.",
            color = Color.White, fontSize = 18.sp,
            modifier = Modifier.widthIn(max = 560.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = { go(Screen.REMOVE_2) },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB3261E)),
            ) { Text("Devam") }
            OutlinedButton(onClick = { go(Screen.MENU) }) { Text("Vazgeç") }
        }
    }

    @Composable
    private fun RemoveStep2() {
        var typed by remember { mutableStateOf("") }
        Title("Son onay")
        Text("Onaylamak için KALDIR yazın.", color = Color.White, fontSize = 18.sp)
        OutlinedTextField(value = typed, onValueChange = { typed = it }, singleLine = true)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = {
                    if (typed.trim() != "KALDIR") {
                        message = "Onay metni hatalı"
                    } else {
                        PolicyManager.removeKiosk(this@AdminActivity)
                        Toast.makeText(
                            this@AdminActivity,
                            "upu-kiosk kaldırıldı. Uygulamalar artık normal şekilde silinebilir.",
                            Toast.LENGTH_LONG,
                        ).show()
                        finishAffinity()
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB3261E)),
            ) { Text("Kaldır") }
            OutlinedButton(onClick = { go(Screen.MENU) }) { Text("Vazgeç") }
        }
    }
}
