buildscript {
    repositories {
        google()
        mavenCentral()
    }
    dependencies {
        // AGP 9 compiles Kotlin itself (built-in Kotlin) and ships with an older Kotlin Gradle
        // plugin. Pin it to the same version as the Compose and serialization compiler plugins.
        classpath(libs.kotlin.gradle.plugin)
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.google.services) apply false
}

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

// Read by both apps (app/ and wear/), so a release gives the phone and the watch app the same version.
extra["plannerVersionName"] = appVersion.name
extra["plannerVersionCode"] = appVersion.code
