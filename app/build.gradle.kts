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
        versionCode = 6
        versionName = "0.5.1-prototype"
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
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // On-device translation. Models are downloaded by ML Kit on first use
    // (~30 MB per language) and then work offline.
    implementation("com.google.mlkit:translate:17.0.3")

    // App-owned offline Mandarin speech recognition. Some phones offer
    // no zh-TW offline speech pack, so the app downloads the Vosk
    // small Chinese model once (42 MB, SHA-256 verified) into app-private
    // storage and recognizes Mandarin on-device. English listening keeps
    // using the phone's on-device recognizer.
    implementation("com.alphacephei:vosk-android:0.3.75")
    implementation("net.java.dev.jna:jna:5.18.1@aar")

    testImplementation("junit:junit:4.13.2")
}
