buildscript {
    repositories { google() }
    // AGP 8.10's bundled R8 cannot read Kotlin 2.3 metadata; this one can.
    dependencies { classpath("com.android.tools:r8:8.13.23") }
}
plugins {
    id("com.android.application") version "8.10.1" apply false
    id("org.jetbrains.kotlin.android") version "2.3.20" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.3.20" apply false
}
