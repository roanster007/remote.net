import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Everything specific to Fire TV. A plain JVM module that knows nothing about this app, so other apps can
// use it, and it can be run and tested without a phone.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    // api, because RemoteButton is part of this module's own API.
    api(project(":remote"))
    implementation(libs.serialization.json)

    testImplementation(libs.junit)
}

kotlin {
    explicitApi()
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
        allWarningsAsErrors = true
    }
}

// There is no Java code, but the Java target must match the Kotlin one.
tasks.withType<JavaCompile>().configureEach {
    options.release = 17
}

tasks.register<JavaExec>("discover") {
    description = "Lists the Fire TVs on this network."
    group = "application"
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass = "firetv.DiscoverCommandKt"
}
