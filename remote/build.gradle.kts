import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Brand-neutral remote logic. Must not depend on :firetv or any other TV module.
plugins {
    alias(libs.plugins.kotlin.jvm)
}

dependencies {
    testImplementation(libs.junit)
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
        allWarningsAsErrors = true
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.release = 17
}
