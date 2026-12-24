import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    jacoco
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
}

kotlin {
    android {
        namespace = "com.trader.salesmanager.pdf"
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

    sourceSets {
        commonMain.dependencies {
            api(project(":shared:core-model")) // invoices, customers and AppNumberFormat
        }
        androidMain.dependencies { implementation(libs.androidx.core.ktx) }
        named("desktopMain") { dependencies { implementation(libs.pdfbox); implementation(libs.skiko.awt) } } // ADR-0004
        // The desktop app brings the native part itself, with Compose.
        named("desktopTest") {
            kotlin.srcDir("../../testing/pdf") // PDF layout tests shared with Android (:salesmanager)
            dependencies {
                runtimeOnly(libs.jbr.api) // the app's version; Maven Central does not serve the one Skiko names
                runtimeOnly(if (System.getProperty("os.name").startsWith("Windows")) libs.skiko.windows else libs.skiko.linux)
            }
        }
        named("jvmSharedTest") { dependencies { implementation(libs.test.junit) } }
    }
}

jacoco { toolVersion = "0.8.12" }
tasks.withType<Test>().configureEach {
    inputs.file(rootProject.file("testing/pdf/layout-reference.tsv")).withPathSensitivity(PathSensitivity.RELATIVE)
    extensions.configure<JacocoTaskExtension> { isIncludeNoLocationClasses = true; excludes = listOf("jdk.internal.*") }
}

apply(from = rootProject.file("gradle/kmp-common-purity.gradle"))
