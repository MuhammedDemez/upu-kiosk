import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val upuPkg: String = (project.findProperty("upuAppPackage") as String?) ?: "com.example.upuhmi"

// Release imzası: proje kökünde keystore.properties varsa kullanılır (repo'ya EKLENMEZ).
//   storeFile=/guvenli/yol/upu-kiosk.jks
//   storePassword=...
//   keyAlias=upu-kiosk
//   keyPassword=...
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "io.upu.kiosk"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.upu.kiosk"
        minSdk = 28
        targetSdk = 36
        versionCode = 5
        versionName = "1.3.1"
        buildConfigField("String", "UPU_APP_PACKAGE", "\"$upuPkg\"")
        manifestPlaceholders["upuAppPackage"] = upuPkg
    }

    signingConfigs {
        // TEST anahtarı: debug ve qa derlemeleri hep aynı anahtarla imzalanır, böylece
        // güncellemeler eskisinin üstüne kurulur ve Device Owner yetkisi silinmez.
        // SAHA/ÜRETİM için kullanmayın; release keystore.properties ile ayrı imzalanır.
        create("test") {
            storeFile = rootProject.file("keys/test-signing.jks")
            storePassword = "upumdmtest"
            keyAlias = "upu-mdm-test"
            keyPassword = "upumdmtest"
        }
        if (keystoreProps.isNotEmpty()) {
            create("release") {
                storeFile = file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            buildConfigField("boolean", "PRODUCTION", "false")
            signingConfig = signingConfigs.getByName("test")
        }
        release {
            buildConfigField("boolean", "PRODUCTION", "true")
            isMinifyEnabled = false
            if (keystoreProps.isNotEmpty()) signingConfig = signingConfigs.getByName("release")
        }
        // QR testi için: testOnly DEĞİL (QR ile kurulabilir) ama ADB kapatılmaz (PRODUCTION=false).
        create("qa") {
            initWith(getByName("release"))
            buildConfigField("boolean", "PRODUCTION", "false")
            versionNameSuffix = "-qa"
            signingConfig = signingConfigs.getByName("test")
            matchingFallbacks += listOf("release")
        }
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.05.00")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")

    // Shizuku: bilgisayarsız kurulum (tabletin kendi kablosuz hata ayıklaması üzerinden)
    val shizukuVersion = "13.1.5"
    implementation("dev.rikka.shizuku:api:$shizukuVersion")
    implementation("dev.rikka.shizuku:provider:$shizukuVersion")
}
