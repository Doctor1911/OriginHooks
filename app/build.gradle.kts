import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    // Enable when adding @RefineAs hidden-API stubs (adds full ASM class transform overhead)
    // alias(libs.plugins.rikka.refine)
    alias(libs.plugins.detekt)
    alias(libs.plugins.paparazzi)
}

val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.isFile) {
        keystorePropsFile.inputStream().use { load(it) }
    }
}

val isNightlyBuild: Boolean = providers.gradleProperty("originhooks.nightly")
    .map { it.equals("true", ignoreCase = true) }
    .getOrElse(false)

val gitCommitSha: String = providers.gradleProperty("originhooks.gitSha")
    .orElse(
        providers.exec {
            commandLine("git", "rev-parse", "--short=7", "HEAD")
            isIgnoreExitValue = true
        }.standardOutput.asText.map { it.trim() },
    )
    .map { raw -> raw.filter { it.isLetterOrDigit() }.take(12).ifEmpty { "local" } }
    .getOrElse("local")

val gitCommitEpochSec: Long = providers.gradleProperty("originhooks.buildEpoch")
    .orElse(
        providers.exec {
            commandLine("git", "show", "-s", "--format=%ct", "HEAD")
            isIgnoreExitValue = true
        }.standardOutput.asText.map { it.trim() },
    )
    .map { it.toLongOrNull() ?: 0L }
    .getOrElse(0L)

android {
    namespace = "com.originhooks.app"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "io.github.doctor1911.originhooks"
        minSdk = 29
        targetSdk = 35
        versionCode = 80
        versionName = "3.6.0"

        buildConfigField("Boolean", "IS_NIGHTLY_BUILD", isNightlyBuild.toString())
        buildConfigField("String", "GIT_SHA", "\"$gitCommitSha\"")
        buildConfigField("long", "GIT_COMMIT_EPOCH_SEC", "${gitCommitEpochSec}L")

        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    signingConfigs {
        create("release") {
            val storeFileName = keystoreProps.getProperty("storeFile")
            if (!storeFileName.isNullOrBlank()) {
                storeFile = rootProject.file(storeFileName)
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = if (keystorePropsFile.isFile) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "/META-INF/*.version",
                "/META-INF/androidx/**",
                "/META-INF/org/**",
                "/META-INF/kotlin-project-structure-metadata.json",
                "DebugProbesKt.bin",
                "kotlin-tooling-metadata.json",
            )
        }
    }
}

detekt {
    config.setFrom(rootProject.file("config/detekt/detekt.yml"))
    buildUponDefaultConfig = true
    ignoreFailures = false
}

dependencies {
    compileOnly(libs.libxposed.api)
    implementation(libs.libxposed.service)
    implementation(libs.dexkit)
    implementation(libs.kavaref.core)
    implementation(libs.kavaref.extension)
    implementation(libs.hiddenapibypass)
    implementation(libs.libsu.core)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.material3)

    implementation(libs.miuix.ui)
    implementation(libs.miuix.preference)
    implementation(libs.coil.compose)
    implementation(libs.coil.gif)
    implementation(libs.media3.exoplayer)
    implementation(libs.androidx.palette.ktx)

    testImplementation(libs.junit)
}
