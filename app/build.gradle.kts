import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

// Release signing (v0.8.0): a keystore.properties file OUTSIDE the repo (storeFile, storePassword, keyAlias,
// keyPassword), found via the Gradle property `finnish.signing` (e.g. in ~/.gradle/gradle.properties) or the env var
// FINNISH_SIGNING. Without it (CI) the release is signed with the debug key, as before. Never commit the keystore,
// the properties file or their passwords.
val releaseSigning: Properties? = (providers.gradleProperty("finnish.signing").orNull ?: System.getenv("FINNISH_SIGNING"))
    ?.let { File(it) }
    ?.takeIf { it.isFile }
    ?.let { f -> Properties().apply { f.inputStream().use { load(it) } } }
    ?.takeIf { p -> listOf("storeFile", "storePassword", "keyAlias", "keyPassword").all { !p.getProperty(it).isNullOrBlank() } }

android {
    namespace = "com.basharat.neet"
    compileSdk = 36
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "com.basharat.neet"
        minSdk = 26
        targetSdk = 35
        versionCode = 17
        versionName = "0.17.0"
        // Phone build: arm64 only. `-Ptest=true` adds x86_64 for the cloud emulator.
        ndk {
            abiFilters += "arm64-v8a"
            if (project.findProperty("test") == "true") abiFilters += "x86_64"
        }
        // Emulator test build only: lets a test fill the app with FAKE demo data (DemoSeed). Always false on the phone build.
        buildConfigField("boolean", "DEMO_SEED", (project.findProperty("test") == "true").toString())
    }

    signingConfigs {
        if (releaseSigning != null) {
            create("release") {
                storeFile = File(releaseSigning.getProperty("storeFile"))
                storePassword = releaseSigning.getProperty("storePassword")
                keyAlias = releaseSigning.getProperty("keyAlias")
                keyPassword = releaseSigning.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Release key when keystore.properties is configured (see releaseSigning above), else the debug key (CI).
            signingConfig = if (releaseSigning != null) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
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
    androidResources { noCompress += listOf("wav") }
    packaging { resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" } }
}

kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

composeCompiler {
    stabilityConfigurationFiles.add(rootProject.layout.projectDirectory.file("gradle/compose-stability.conf"))
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
    arg("room.generateKotlin", "true")
}

// Mochi main @ 12 Dec 2026 via JitPack. Swap to io.github.feice11:*:0.4.0 once published.
val mochi = "b22d6a5"

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.04.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("com.github.feice11.mochi-compose:mochi-compose:$mochi")
    implementation("com.github.feice11.mochi-compose:mochi-ios:$mochi")
    implementation("org.jetbrains.kotlinx:kotlinx-collections-immutable:0.5.2")
    // Drag-to-reorder in a LazyColumn with auto-scroll (Edit order page). Mochi's reorder has no auto-scroll.
    implementation("sh.calvin.reorderable:reorderable:3.1.0")

    // Settings (v0.4.0): Preferences DataStore, applied live app-wide.
    implementation("androidx.datastore:datastore-preferences:1.1.7")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")

    implementation("androidx.room:room-runtime:2.8.5")
    implementation("androidx.room:room-ktx:2.8.5")
    ksp("androidx.room:room-compiler:2.8.5")

    implementation("androidx.glance:glance-appwidget:1.2.0")
    implementation("androidx.work:work-runtime-ktx:2.12.0")

    implementation("androidx.profileinstaller:profileinstaller:1.4.1")

    // v0.14.0: plain JVM unit tests (scheduling helpers, widget model, reorder keys). No device needed.
    testImplementation("junit:junit:4.13.2")
}
