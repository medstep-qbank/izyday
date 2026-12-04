// Публичный ключ для проверки лицензий: в CI — переменная IZYDAY_PUBLIC_KEY, локально — keys/public.txt.
// Debug-сборка берёт ключ локального сервера (server/.dev.pubkey).
fun keyFile(path: String) = rootProject.file(path).takeIf { it.exists() }?.readText()?.trim()
val releasePublicKey = System.getenv("IZYDAY_PUBLIC_KEY") ?: keyFile("../keys/public.txt") ?: ""
val debugPublicKey = keyFile("../server/.dev.pubkey") ?: ""

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}

android {
    namespace = "app.izyday"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "app.izyday"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0.0"
    }

    buildTypes {
        debug {
            // локальный сервер (wrangler dev) из эмулятора
            buildConfigField("String", "API_BASE", "\"http://10.0.2.2:8787\"")
            buildConfigField("String", "PUBLIC_KEY", "\"$debugPublicKey\"")
            manifestPlaceholders["cleartext"] = "true"
        }
        release {
            // заменить на адрес Worker после деплоя
            buildConfigField("String", "API_BASE", "\"https://izyday-api.example.workers.dev\"")
            // без ключа все лицензии считаются недействительными — приложение заблокируется, а не откроется бесплатно
            buildConfigField("String", "PUBLIC_KEY", "\"$releasePublicKey\"")
            manifestPlaceholders["cleartext"] = "false"
            isMinifyEnabled = false
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(composeBom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.core:core-ktx:1.19.1")

    implementation("androidx.room:room-runtime:2.8.5")
    implementation("androidx.room:room-ktx:2.8.5")
    ksp("androidx.room:room-compiler:2.8.5")
    implementation("androidx.work:work-runtime-ktx:2.12.0")
    implementation("androidx.glance:glance-appwidget:1.2.0")
    implementation("androidx.datastore:datastore-preferences:1.3.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    implementation("com.google.crypto.tink:tink-android:1.24.0") // Ed25519 на Android 8+ (встроенный есть только с 13)

    testImplementation("junit:junit:4.13.2")
}
