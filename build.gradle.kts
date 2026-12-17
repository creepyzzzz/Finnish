plugins {
    id("com.android.application") version "8.13.2" apply false
    id("org.jetbrains.kotlin.android") version "2.3.0" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0" apply false
    id("com.google.devtools.ksp") version "2.3.15" apply false
    // Test only: JVM screenshots for the README (Robolectric + Roborazzi). Not part of the app.
    id("io.github.takahirom.roborazzi") version "1.82.0" apply false
}
