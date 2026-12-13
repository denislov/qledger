plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt.plugin)
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

android {
    namespace = "com.qmgrjx.ledger.feature.automation"
    compileSdk = 35
    defaultConfig { minSdk = 31 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
}

dependencies {
    implementation(projects.core.model)
    implementation(projects.core.domain)
    implementation(projects.core.datastore)
    implementation(projects.core.capture)
    implementation(projects.core.capturePrivileged)
    implementation(projects.core.security)
    implementation(projects.core.ui)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    // The import copy under ImportWording.kt is pure Kotlin on purpose: its sentences are the
    // part of this feature that has actually been wrong before (a count that referred to a
    // truncated list, a button that priced one set of rows and re-ran another), and a sentence can
    // be tested without a ViewModel, a database or a Compose host.
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
