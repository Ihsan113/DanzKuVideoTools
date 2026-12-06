plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "id.danzku.motionstudio"
    compileSdk = 35

    buildFeatures {
        buildConfig = true
    }

    defaultConfig {
        applicationId = "id.danzku.motionstudio"
        minSdk = 26
        targetSdk = 35
        versionCode = 54
        versionName = "0.11.25"

        val licenseUrl = (System.getenv("DANZKU_LICENSE_URL") ?: "https://danzku.betterseed.my.id").trim().trimEnd('/')
        val waNumber = (System.getenv("DANZKU_WA_NUMBER") ?: "6283174042483").trim()
        val expectedSha1 = (System.getenv("DANZKU_APK_SHA1") ?: "63:97:5E:EC:FE:03:46:C6:EC:2D:83:FB:3D:3B:86:9E:82:48:CA:DA").trim()

        buildConfigField("String", "LICENSE_API_BASE_URL", "\"$licenseUrl\"")
        buildConfigField("String", "WHATSAPP_ADMIN_NUMBER", "\"$waNumber\"")
        buildConfigField("String", "EXPECTED_APK_SHA1", "\"$expectedSha1\"")

        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    signingConfigs {
        create("release") {
            val ksPath = System.getenv("KEYSTORE_PATH")
            if (!ksPath.isNullOrBlank() && file(ksPath).exists()) {
                storeFile = file(ksPath)
                storePassword = System.getenv("KEYSTORE_PASSWORD") ?: ""
                keyAlias = System.getenv("KEY_ALIAS") ?: "danzku"
                keyPassword = System.getenv("KEY_PASSWORD") ?: ""
            }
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
            val ksPath = System.getenv("KEYSTORE_PATH")
            if (!ksPath.isNullOrBlank() && file(ksPath).exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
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
