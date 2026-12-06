import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// The watch app. The Data Layer only connects it to the phone app when both have the same
// application ID and are signed with the same key (docs/decisions.md, 2026-12-06): never change it.
val appId = "to.wim.planner"

// Version: worked out once in the root build.gradle.kts, the same as the phone app's.
val appVersionName = rootProject.extra["plannerVersionName"] as String
val appVersionCode = rootProject.extra["plannerVersionCode"] as Int

// Release signing with the phone app's key: only when keystore.properties exists (release workflow).
val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties =
    Properties().apply {
        if (keystorePropertiesFile.exists()) keystorePropertiesFile.inputStream().use { load(it) }
    }

android {
    namespace = "$appId.wear"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = appId
        // Wear OS 3 (Android 11), the oldest Wear OS that Google still updates watches to.
        minSdk = 30
        targetSdk = 37
        versionCode = appVersionCode
        versionName = appVersionName
    }

    signingConfigs {
        if (keystorePropertiesFile.exists()) {
            create("release") {
                storeFile = file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            // Pairs with the phone's "Planner Dev" (to.wim.planner.debug), never with the released app.
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    // What the phone and the watch say to each other (android/shared), compiled into both apps.
    sourceSets["main"].kotlin.directories += "../shared/kotlin"

    androidResources {
        localeFilters += listOf("en", "nl", "fr", "de", "es", "it")
    }

    lint {
        abortOnError = true
        checkDependencies = true
        // Do not disable checks or add a baseline without recording why in docs/decisions.md.
    }

    dependenciesInfo {
        includeInApk = false
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.kotlinx.serialization.json)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material.icons)

    // Wear OS: Material 3 Expressive for the watch, tiles, complications, the timer on the watch face.
    implementation(libs.wear.compose.material3)
    implementation(libs.wear.compose.foundation)
    implementation(libs.wear.compose.navigation)
    implementation(libs.wear.tiles)
    implementation(libs.wear.protolayout)
    implementation(libs.wear.protolayout.material3)
    implementation(libs.wear.complications.data.source)
    implementation(libs.wear.ongoing)
    // The Data Layer to the phone app (docs/decisions.md).
    implementation(libs.play.services.wearable)
    constraints {
        // Play services brings in Fragment 1.1, which breaks registerForActivityResult (the
        // notification permission request); lint refuses it. Only its version, as in the phone app.
        implementation(libs.androidx.fragment)
    }

    testImplementation(libs.junit)
}

// Used by the workflows to name the watch APK <app>-Watch-<version>.apk: ./gradlew -q :wear:printApkBaseName
tasks.register("printApkBaseName") {
    val baseName = "${rootProject.name}-Watch-$appVersionName"
    doLast { println(baseName) }
}
