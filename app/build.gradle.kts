import java.net.URI

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Release signing comes from environment variables (GitHub Actions decodes the keystore secret into KEYSTORE_PATH).
// Without them (local Android Studio builds) the release build falls back to the debug key so it still installs.
val keystorePath: String? = System.getenv("KEYSTORE_PATH")

// The speech model that is built into the APK. It is downloaded once, both by GitHub Actions and by Android Studio.
// Another one can be chosen with whisperModel in gradle.properties.
val whisperModel = (findProperty("whisperModel") as String?) ?: "ggml-base-q5_1.bin"

val fetchWhisperModel = tasks.register("fetchWhisperModel") {
    val dir = file("src/main/assets/whisper")
    val target = File(dir, whisperModel)
    val url = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/$whisperModel"
    onlyIf { !target.isFile }
    doLast {
        dir.mkdirs()
        dir.listFiles()?.forEach { it.delete() }          // only one model goes into the APK
        val part = File(dir, "$whisperModel.part")
        val connection = URI(url).toURL().openConnection()
        connection.connectTimeout = 30_000
        connection.readTimeout = 60_000
        connection.getInputStream().use { input -> part.outputStream().use { input.copyTo(it) } }
        check(part.length() > 20_000_000) { "The download of $whisperModel is incomplete" }
        check(part.renameTo(target)) { "Cannot save $target" }
    }
}
tasks.named("preBuild") { dependsOn(fetchWhisperModel) }

android {
    namespace = "dev.ronova.notus.link"
    compileSdk = 35
    ndkVersion = "28.2.13676358"

    defaultConfig {
        applicationId = "dev.ronova.notus.link"
        minSdk = 26
        targetSdk = 35
        versionCode = 4
        versionName = "0.3.0"
        ndk { abiFilters += "arm64-v8a" }
    }

    signingConfigs {
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (keystorePath != null) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    androidResources {
        noCompress += "bin"          // the speech model is read straight from the APK
    }
    buildFeatures {
        compose = true
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
    packaging {
        // the CPU variants of ggml are found by scanning the native library folder, so they must be extracted
        jniLibs { useLegacyPackaging = true }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(project(":llama"))
    implementation(project(":whisper"))
    implementation(project(":whisper-fast"))

    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")

    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // QR scanner for the connection code of Notus (CameraX + ZXing; works without Google Play services)
    implementation("androidx.camera:camera-core:1.3.4")
    implementation("androidx.camera:camera-camera2:1.3.4")
    implementation("androidx.camera:camera-lifecycle:1.3.4")
    implementation("androidx.camera:camera-view:1.3.4")
    implementation("com.google.zxing:core:3.5.3")
}
