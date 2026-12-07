plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.markazalkitab.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.markazalkitab.app"
        minSdk = 24
        targetSdk = 35
        versionCode = 31
        versionName = "2.5.30"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "markaz1234"
            keyAlias = "markazdebug"
            keyPassword = "markaz1234"
        }
        create("release") {
            val envStorePath = System.getenv("RELEASE_STORE_FILE")
            storeFile = if (!envStorePath.isNullOrBlank()) file(envStorePath) else file("release.keystore")
            storePassword = System.getenv("RELEASE_STORE_PASSWORD") ?: "markazRelease2026!"
            keyAlias = System.getenv("RELEASE_KEY_ALIAS") ?: "markazrelease"
            keyPassword = System.getenv("RELEASE_KEY_PASSWORD") ?: "markazRelease2026!"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debug")
            isDebuggable = true
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            isDebuggable = false
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")

    // Material 3 & Compose UI
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    // WebView Asset Loader
    implementation("androidx.webkit:webkit:1.12.1")

    // Background Notification Sync & Firebase Cloud Messaging (FCM)
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-messaging")

    // Unit Tests
    testImplementation("junit:junit:4.13.2")
}

if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}
