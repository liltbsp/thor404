plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.merchdept.thor404"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.merchdept.thor404"
        // 33 (Android 13, what the Thor runs): NewPipe Extractor needs it without core library desugaring
        minSdk = 33
        targetSdk = 35
        versionCode = 192
        versionName = "0.8.11"
        // The Thor is 64-bit ARM; keeping only that ABI keeps ONNX Runtime's native library small.
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    // Release signing comes from environment variables (set by the GitHub workflow
    // or your shell). Without them, release builds fall back to the debug key.
    val ks = System.getenv("THOR_KEYSTORE")
    signingConfigs {
        if (ks != null && file(ks).exists()) {
            create("release") {
                storeFile = file(ks)
                storePassword = System.getenv("THOR_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("THOR_KEY_ALIAS")
                keyPassword = System.getenv("THOR_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    packaging {
        resources {
            // stray files from jsoup (same excludes as the NewPipe app)
            excludes += setOf("META-INF/README.md", "META-INF/CHANGES", "META-INF/COPYRIGHT")
        }
    }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }

    // Name the APK thor404_v<versionName>.apk (e.g. thor404_v1.3.apk) instead of app-release.apk.
    // Debug builds get the same name inside app/build/outputs/apk/debug/.
    // To release a new version, bump versionCode and versionName above.
    applicationVariants.all {
        val variant = this
        outputs.all {
            (this as com.android.build.gradle.internal.api.BaseVariantOutputImpl).outputFileName =
                "thor404_v${variant.versionName}.apk"
        }
    }
}

dependencies {
    // DIG: on-device HQ vocal separation (the MDX-Net model is downloaded on first use)
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.20.0")
    // DIG: YouTube audio (GPL-3.0, from JitPack); keep it current when YouTube changes things
    implementation("com.github.TeamNewPipe:NewPipeExtractor:v0.27.1")
}
