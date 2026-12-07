plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "dev.ehssan.ehssanslist"
    compileSdk = 34

    defaultConfig {
        applicationId = "dev.ehssan.ehssanslist"
        minSdk = 29
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }

    signingConfigs {
        getByName("debug") {
            // Committed on purpose: a debug-only key (never used for the Play Store release),
            // kept fixed so every build — local or CI — has the same SHA-1 fingerprint. That
            // fingerprint is what you register once in Google Cloud Console's Android OAuth
            // client; if it changed every build, Google Sign-In would break on every new APK.
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debug")
        }
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        viewBinding = false
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.9.0")
    implementation("com.google.android.material:material:1.12.0")
    // Google Sign-In, used only to get an OAuth token with the Blogger scope.
    implementation("com.google.android.gms:play-services-auth:21.2.0")
    // Poster + trailer thumbnail loading. Small, Kotlin-first, no big transitive footprint.
    implementation("io.coil-kt:coil:2.6.0")
}
