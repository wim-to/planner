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

// Versioning
//  - Release builds: the release workflow passes -PappVersionName=X.Y.Z and
//    -PappVersionCode=N (N = major*10000 + minor*100 + patch).
//  - Every other build: version comes from `git describe --tags --long`, e.g.
//    1.2.0-3-gabc1234, so a dev build never looks like a release.
//    Falls back to 0.0.0-dev when there are no tags or no git.
val releaseVersionName: String? = providers.gradleProperty("appVersionName").orNull
val releaseVersionCode: String? = providers.gradleProperty("appVersionCode").orNull

fun gitDescribeVersion(): String {
    val fallback = "0.0.0-dev"
    return try {
        val result =
            providers.exec {
                commandLine("git", "describe", "--tags", "--long", "--dirty", "--match", "v[0-9]*")
                isIgnoreExitValue = true
            }
        if (result.result.get().exitValue != 0) {
            fallback
        } else {
            result.standardOutput.asText.get().trim().removePrefix("v").ifEmpty { fallback }
        }
    } catch (e: Exception) {
        // git is not installed or this is not a git checkout (e.g. a downloaded source zip).
        fallback
    }
}

data class AppVersion(val name: String, val code: Int)

val appVersion: AppVersion =
    if (releaseVersionName != null || releaseVersionCode != null) {
        require(releaseVersionName != null && releaseVersionCode != null) {
            "Pass both -PappVersionName and -PappVersionCode, or neither."
        }
        require(Regex("""\d+\.\d+\.\d+""").matches(releaseVersionName)) {
            "appVersionName must look like X.Y.Z, got '$releaseVersionName'."
        }
        val code =
            releaseVersionCode.toIntOrNull()?.takeIf { it > 0 }
                ?: error("appVersionCode must be a positive number, got '$releaseVersionCode'.")
        AppVersion(releaseVersionName, code)
    } else {
        AppVersion(gitDescribeVersion(), 1)
    }

// Release signing: only when keystore.properties exists. The release workflow
// writes it at build time and deletes it afterwards. Never commit it.
val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties =
    Properties().apply {
        if (keystorePropertiesFile.exists()) keystorePropertiesFile.inputStream().use { load(it) }
    }

android {
    namespace = appId
    compileSdk = 37

    defaultConfig {
        applicationId = appId
        // Android 8.0. Lower than the template's Android 12: see docs/decisions.md.
        minSdk = 26
        targetSdk = 37
        versionCode = appVersion.code
        versionName = appVersion.name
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
    }

    androidResources {
        localeFilters += listOf("en", "nl", "fr", "de", "es", "it")
    }

    testOptions { unitTests { isIncludeAndroidResources = true; all { it.systemProperty("roborazzi.test.record", "true"); listOf("planner.demo","planner.theme","planner.variant","shots.size","shots.out","shots.lists").forEach { k -> System.getProperty(k)?.let { v -> it.systemProperty(k, v) } };  System.getProperty("shots.tz")?.let { v -> it.systemProperty("user.timezone", v) }; it.maxHeapSize = "4g" } } }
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

    testImplementation(libs.junit)
    // LOCAL SCREENSHOT HARNESS
    testImplementation("org.robolectric:robolectric:4.16")
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.50.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.50.0")
}

// Used by the workflows to name the APK <app>-<version>.apk: ./gradlew -q :app:printApkBaseName
tasks.register("printApkBaseName") {
    val baseName = "${rootProject.name}-${appVersion.name}"
    doLast { println(baseName) }
}
