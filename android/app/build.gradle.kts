import java.util.Properties

// Подпись релиза: в GitHub Actions — переменные окружения, локально — keys/keystore.properties.
val keystoreProps = Properties().apply {
    rootProject.file("../keys/keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
fun secret(env: String, prop: String): String? = System.getenv(env) ?: keystoreProps.getProperty(prop)

// Адрес сервера для релиза: переменная IZYDAY_API_BASE (в GitHub — Settings → Variables).
val releaseApiBase = System.getenv("IZYDAY_API_BASE") ?: (findProperty("izyday.apiBase") as String?) ?: ""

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
        // в GitHub Actions версия берётся из тега v1.2.3 и номера сборки
        versionCode = System.getenv("IZYDAY_VERSION_CODE")?.toInt() ?: 1
        versionName = System.getenv("IZYDAY_VERSION_NAME") ?: "1.0.0"
    }

    signingConfigs {
        create("release") {
            secret("IZYDAY_KEYSTORE_FILE", "storeFile")?.let { storeFile = rootProject.file(it) }
            storePassword = secret("IZYDAY_KEYSTORE_PASSWORD", "storePassword")
            keyAlias = secret("IZYDAY_KEY_ALIAS", "keyAlias")
            keyPassword = storePassword // PKCS12: пароль ключа = пароль хранилища
        }
    }

    buildTypes {
        debug {
            // локальный сервер (wrangler dev) из эмулятора
            buildConfigField("String", "API_BASE", "\"http://10.0.2.2:8787\"")
            manifestPlaceholders["cleartext"] = "true"
        }
        release {
            buildConfigField("String", "API_BASE", "\"$releaseApiBase\"")
            signingConfig = signingConfigs.getByName("release")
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

// Не выпускать APK, который не знает адрес сервера или не подписан нашим ключом.
tasks.matching { it.name == "preReleaseBuild" }.configureEach {
    doFirst {
        require(releaseApiBase.startsWith("https://")) { "Не задан IZYDAY_API_BASE (адрес сервера, https://...)" }
        require(secret("IZYDAY_KEYSTORE_PASSWORD", "storePassword") != null) { "Нет ключа подписи: keys/keystore.properties или секреты GitHub" }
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

    testImplementation("junit:junit:4.13.2")
}
