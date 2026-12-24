plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.josh.translator"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.josh.translator"
        minSdk = 26
        targetSdk = 35
        versionCode = 13
        versionName = "0.7.3-prototype"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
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
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            // Never exclude META-INF/services: kotlinx-coroutines-android
            // registers its Main dispatcher factory there.
        }
        jniLibs {
            // Match android:extractNativeLibs="true" in the manifest so
            // ML Kit's libtranslate_jni.so is extracted on install.
            useLegacyPackaging = true
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    // v0.7.2: foundation-android 1.7.6 (BOM 2024.12.01) declares
    // emoji2 1.3.0; appcompat/ui-text POMs pull 1.2.0, which lacks
    // EmojiCompat.getEmojiStart/getEmojiEnd -> NoSuchMethodError on
    // text-field backspace. Pin the declared version explicitly.
    implementation("androidx.emoji2:emoji2:1.3.0")
    implementation("androidx.emoji2:emoji2-views-helper:1.3.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // On-device translation. Models are downloaded by ML Kit on first use
    // (~30 MB per language) and then work offline.
    implementation("com.google.mlkit:translate:17.0.3")

    // App-owned offline Mandarin speech recognition (v0.4). some phones
    // offers no zh-TW offline speech pack, so the app downloads the Vosk
    // small Chinese model once (42 MB, SHA-256 verified) into app-private
    // storage and recognizes Mandarin on-device. English listening keeps
    // using the phone's on-device recognizer.
    implementation("com.alphacephei:vosk-android:0.3.75")
    implementation("net.java.dev.jna:jna:5.18.1@aar")

    // Google sign-in (v0.7): Credential Manager + Google ID token,
    // exchanged via Firebase Identity Toolkit REST (see Auth.kt).
    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")

    testImplementation("junit:junit:4.13.2")
}
