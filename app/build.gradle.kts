plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.androidx.room)
    jacoco
}

android {
    namespace = "com.trader.core"
    compileSdk = 36
    defaultConfig {
        minSdk = 24
    }
    sourceSets.getByName("test").assets.srcDir("$projectDir/schemas")
    testOptions { unitTests.isIncludeAndroidResources = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11; targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
        
    }
}

dependencies {
    api(project(":shared:core-model"))
    api(project(":shared:core-domain"))
    api(project(":shared:core-data"))
    testImplementation(libs.test.junit)
    testImplementation(libs.test.mockk)
    testImplementation(libs.test.coroutines)
    testImplementation(libs.test.robolectric)
    testImplementation(libs.test.androidx.core)
    testImplementation(libs.test.workmanager)
    api(libs.androidx.core.ktx)
    api(libs.androidx.lifecycle.runtime)
    api(libs.androidx.lifecycle.viewmodel)
    api(libs.androidx.datastore)
    api(libs.coroutines.android)
    api(libs.coroutines.play)
    api(platform(libs.compose.bom))
    api(libs.compose.ui)
    api(libs.compose.material3)
    api(libs.compose.material.icons)
    api(libs.navigation.compose)
    api(libs.koin.android)
    api(libs.koin.compose)
    api(libs.room.runtime)
    api(libs.room.ktx)
    ksp(libs.room.compiler)
    api(platform(libs.firebase.bom))
    api(libs.firebase.database)
    api(libs.firebase.auth)
    api(libs.firebase.firestore)
    api(libs.firebase.crashlytics)
    api(libs.firebase.analytics)
    api(libs.firebase.messaging)
    api(libs.firebase.config)
    api(libs.androidx.work.runtime)
    api(libs.koin.workmanager)
    api(libs.okhttp3)
    api(libs.gson)
    api(libs.coil.compose)
    api(libs.coil.network.okhttp)
}
apply(from = rootProject.file("gradle/qa-coverage.gradle"))

room { schemaDirectory("$projectDir/schemas") }

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11) } }

// Compose compiler reports/metrics for recomposition audits: ./gradlew -PcomposeReports=true assembleDebug
if (providers.gradleProperty("composeReports").orNull == "true") {
    composeCompiler {
        reportsDestination.set(layout.buildDirectory.dir("compose_compiler"))
        metricsDestination.set(layout.buildDirectory.dir("compose_compiler"))
    }
}
