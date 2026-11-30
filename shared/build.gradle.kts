import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// The watch <-> phone protocol: Data Layer paths and the messages both sides speak. Plain
// Kotlin, so it is unit-tested on the JVM and shared verbatim by :app and :wear.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.kotlinx.serialization.json)
    testImplementation(libs.junit)
}
