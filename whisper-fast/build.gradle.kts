// Native code only: the Kotlin side lives in :app (package dev.ronova.notus.link.local).
plugins {
    id("com.android.library")
}

android {
    namespace = "dev.ronova.notus.whisperfast"
    compileSdk = 35
    ndkVersion = "28.2.13676358"

    defaultConfig {
        minSdk = 26
        ndk { abiFilters += "arm64-v8a" }
        externalNativeBuild {
            cmake {
                // always optimised: an unoptimised build of the engine is unusably slow, also in debug APKs
                arguments += listOf("-DCMAKE_BUILD_TYPE=Release", "-DWHISPER_LIB=notus_whisper_fast", "-DGGML_CPU_ARM_ARCH=armv8.2-a+fp16+dotprod")
            }
        }
    }
    externalNativeBuild {
        cmake {
            path = file("../native/whisper/CMakeLists.txt")
            version = "3.31.6"
        }
    }
}
