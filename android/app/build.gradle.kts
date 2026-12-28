import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    // Reads app/google-services.json (Firebase project planner-wim, for the timer notifications
    // pushed from Windows and the website; see docs/decisions.md). That file holds no secrets.
    alias(libs.plugins.google.services)
}

// App identity: the only place to change the package / application ID. Phones treat a
// different ID as a different app (no update, no data carried over), so never change it
// once Planner is released (see docs/decisions.md).
val appId = "to.wim.planner"

// Version: worked out once in the root build.gradle.kts, the same for the phone and the watch app.
val appVersionName = rootProject.extra["plannerVersionName"] as String
val appVersionCode = rootProject.extra["plannerVersionCode"] as Int

// Release signing: only when keystore.properties exists. The release workflow
// writes it at build time and deletes it afterwards. Never commit it.
val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties =
    Properties().apply {
        if (keystorePropertiesFile.exists()) keystorePropertiesFile.inputStream().use { load(it) }
    }

android {
    namespace = appId
    // 37.2: Compose 1.13 (Material3 1.5.0, Material 3 Expressive) needs at least 37.1.
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = appId
        // Android 8.0. Lower than the template's Android 12: see docs/decisions.md.
        minSdk = 26
        targetSdk = 37
        versionCode = appVersionCode
        versionName = appVersionName
        // The app link every sign-in (Google, Notion, ClickUp) comes back on
        // (AndroidManifest.xml, worker/src/oauth.js APP_LINKS).
        manifestPlaceholders["authScheme"] = "planner"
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
            // Lets a pull request's debug APK be installed next to the released app, as
            // "Planner Dev" (src/debug/res), with its own settings and sign-ins.
            applicationIdSuffix = ".debug"
            // This test build is about how smooth zooming feels: Android runs a debuggable app much slower.
            isDebuggable = false
            // Its own sign-in link, so signing in on the Dev build never opens the released app.
            manifestPlaceholders["authScheme"] = "planner-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        // BuildConfig.DEBUG keeps the emulator tests' demo mode out of release builds (PlannerApp).
        buildConfig = true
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
        // Not needed outside Google Play; keeps the APK free of an encrypted dependency blob.
        includeInApk = false
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.security.crypto)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.graphics.shapes)
    implementation(libs.androidx.compose.material.icons)

    // Home-screen widgets (Vandaag, Volgende, Taken, Timer, Week): see docs/decisions.md.
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)

    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)

    // Push messages from the Planner server: a timer started on Windows or the website shows its
    // notification here (notify/TimerPushService.kt). Only Cloud Messaging; analytics is off.
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.messaging)
    constraints {
        // Firebase (Play services) brings in Fragment 1.1, which breaks registerForActivityResult
        // (the notification permission request); lint refuses it. Not a new library: only its version.
        implementation(libs.androidx.fragment)
    }

    // The watch app (wear/): the Data Layer between phone and watch, see docs/decisions.md.
    implementation(libs.play.services.wearable)

    // Signing in with a Google account on the phone without the browser (one tap, Wim 2026-12-18):
    // Google Play services' AuthorizationClient hands a code for the Planner server, see docs/decisions.md.
    implementation(libs.play.services.auth)

    // Health Connect: a routine linked to workouts, steps, water, mindfulness or sleep ticks
    // itself off (health/HealthSync.kt). Read only, see docs/decisions.md and PRIVACY.md.
    implementation(libs.androidx.health.connect.client)

    testImplementation(libs.junit)
}

// Used by the workflows to name the APK <app>-<version>.apk: ./gradlew -q :app:printApkBaseName
tasks.register("printApkBaseName") {
    val baseName = "${rootProject.name}-$appVersionName"
    doLast { println(baseName) }
}
