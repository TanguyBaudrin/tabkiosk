import java.io.FileInputStream
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) {
        FileInputStream(keystorePropsFile).use { load(it) }
    }
}
val hasKeystore = keystorePropsFile.exists()

// Version unique : version.txt (tenu à jour par release-please). versionCode en est dérivé,
// donc toujours croissant : 0.3.4 ⇒ 304, 1.0.0 ⇒ 10000. Mineure et correctif ≤ 99.
val appVersion = rootProject.file("version.txt").readText().trim()
val appVersionCode = appVersion.split(".").map { it.toInt() }.let { (major, minor, patch) ->
    require(minor in 0..99 && patch in 0..99) { "version.txt : mineure et correctif doivent être ≤ 99 ($appVersion)" }
    major * 10_000 + minor * 100 + patch
}

android {
    namespace = "com.tanguy.tabkiosk"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.tanguy.tabkiosk"
        minSdk = 26
        targetSdk = 27
        versionCode = appVersionCode
        versionName = appVersion

        // v0.4.0: Vosk native libraries for ARM only (the Tab A); x86 emulators run without voice.
        ndk { abiFilters += listOf("armeabi-v7a", "arm64-v8a") }
    }

    packaging {
        // Compressed native libraries: smaller APK (extracted at install, API 26-27).
        jniLibs.useLegacyPackaging = true
    }

    signingConfigs {
        if (hasKeystore) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = if (hasKeystore) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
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
        buildConfig = true
    }

    testOptions {
        // Pure-logic tests only: Android stubs return defaults instead of throwing.
        unitTests.isReturnDefaultValues = true
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    implementation("org.nanohttpd:nanohttpd:2.3.1")
    implementation("org.eclipse.paho:org.eclipse.paho.client.mqttv3:1.2.5")
    // v0.4.0: offline speech recognition (Apache 2.0). JNA (Apache 2.0 / LGPL) as an AAR.
    implementation("com.alphacephei:vosk-android:0.3.75") { exclude(group = "net.java.dev.jna") }
    implementation("net.java.dev.jna:jna:5.18.1@aar")

    // JVM unit tests only (TD-001), not packaged in the APK.
    testImplementation("junit:junit:4.13.2")
}
