plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "id.danzku.motionstudio"
    compileSdk = 35

    defaultConfig {
        applicationId = "id.danzku.motionstudio"
        minSdk = 26
        targetSdk = 35
        versionCode = 28
        versionName = "0.10.9"

        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }
}

dependencies {
    // GPL build is required for the libx264/libx265 software fallback.
    implementation("dev.ffmpegkit-maintained:ffmpeg-kit-full-gpl:8.1.7")

    // FFmpegKit calls SmartException from FFmpegKitConfig during startup.
    // The maintained 8.1.7 AAR does not expose this as a transitive dependency.
    implementation("com.arthenica:smart-exception-java:0.2.1")
}
