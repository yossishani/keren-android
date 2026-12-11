// Same toolchain as yossishani/android-app (AGP, Kotlin, Compose): one Gradle cache, known to build on this PC.
plugins {
    id("com.android.application") version "9.5.3" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.5.0" apply false
}
