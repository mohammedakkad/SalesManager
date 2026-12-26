import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    jacoco
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
}

kotlin {
    android {
        namespace = "com.trader.core.remote"
        compileSdk = 36
        minSdk = 24
        compilerOptions { jvmTarget.set(JvmTarget.JVM_11) }
        withHostTest {}
    }
    jvm("desktop") {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_11) }
    }

    // commonMain -> jvmSharedMain -> { androidMain, desktopMain }, and the same for tests (ADR-0001).
    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    applyDefaultHierarchyTemplate {
        common {
            group("jvmShared") {
                withCompilations { it.target.name == "android" }
                withJvm()
            }
        }
    }

    // One Firebase implementation in jvmShared (ADR-0002): Google's SDK on Android, and on desktop
    // firebase-java-sdk, which offers the same com.google.firebase.* classes.
    sourceSets {
        commonTest.dependencies { implementation(libs.test.kotlin) }
        named("desktopTest") {
            kotlin.srcDir(rootProject.file("testing/random-shop")) // docs/kmp/random-shop.md
            dependencies { implementation(libs.test.mockk) }
        }
        commonMain.dependencies {
            api(project(":shared:core-domain"))
            api(project(":shared:core-data"))
        }
        named("jvmSharedMain") {
            dependencies {
                api(libs.koin.core) // sellerDataModule
                implementation(libs.gson)
            }
        }
        androidMain.dependencies {
            api(project.dependencies.platform(libs.firebase.bom))
            api(libs.firebase.database)
            api(libs.firebase.firestore)
            implementation(libs.coroutines.play)
        }
        named("desktopMain") {
            dependencies {
                api(libs.firebase.java.sdk)
                // The real classes, in place of the stubs removed from firebase-java-sdk (gradle/desktop-firebase-classpath.gradle).
                implementation(libs.androidx.savedstate)
                implementation(libs.coroutines.swing) // the SDK needs a Main dispatcher
                // Only the Task.await() bridge: the Task classes themselves come from firebase-java-sdk.
                implementation(libs.coroutines.play.get().toString()) { isTransitive = false }
            }
        }
    }
}

apply(from = rootProject.file("gradle/desktop-firebase-classpath.gradle"))

jacoco { toolVersion = "0.8.12" }
tasks.withType<Test>().configureEach {
    extensions.configure<JacocoTaskExtension> { isIncludeNoLocationClasses = true; excludes = listOf("jdk.internal.*") }
}

// Contract tests need the Firebase emulators, so they are a task of their own:
// firebase emulators:exec --project demo-contract --config shared/core-remote/emulator/firebase.json "<gradle> :shared:core-remote:firebaseContractTest"
val contractTests = "**/contract/**"
tasks.named<Test>("desktopTest") {
    exclude(contractTests)
    failOnNoDiscoveredTests = false
}
tasks.register<Test>("firebaseContractTest") {
    group = "verification"
    description = "Runs the remote classes on the desktop JVM against the Firebase emulators."
    val desktopTest = tasks.named<Test>("desktopTest").get()
    testClassesDirs = desktopTest.testClassesDirs
    classpath = desktopTest.classpath
    include(contractTests)
    forkEvery = 1 // one SDK per test class: its cache and connection state would leak between classes
    outputs.upToDateWhen { false }
    // The log is all that is left of a run on GitHub: it has to say what was missing.
    testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}

apply(from = rootProject.file("gradle/kmp-common-purity.gradle"))
