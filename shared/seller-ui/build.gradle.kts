import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    jacoco
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
    // UI state classes are screen parameters: the Compose compiler keeps their stability, as in :salesmanager.
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

kotlin {
    android {
        namespace = "com.trader.salesmanager.sharedui"
        compileSdk = 36
        minSdk = 24
        compilerOptions { jvmTarget.set(JvmTarget.JVM_11) }
        androidResources { enable = true } // packages the Compose resources as assets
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
            api(project(":shared:core-domain")) // view models see repository interfaces only, never core-data
            api(libs.androidx.lifecycle.viewmodel.core)
            api(libs.androidx.lifecycle.viewmodel.savedstate)
            api(libs.coroutines.core)
            implementation(libs.cmp.runtime)
            api(libs.cmp.ui)
            api(libs.cmp.foundation) // material3 alone would bring an older foundation
            api(libs.cmp.material3)
            api(libs.cmp.components.resources)
            implementation(libs.cmp.material.icons)
            implementation(libs.cmp.navigation.compose)
            implementation(libs.cmp.lifecycle.runtime.compose)
            implementation(libs.cmp.lifecycle.viewmodel.compose) // the owner of a form over a page
        }
        androidMain.dependencies { implementation(libs.androidx.activity.compose) } // the system back action
        named("jvmSharedMain") {
            dependencies {
                api(project(":shared:core-pdf")) // the monthly report hands its figures to the PDF
                implementation(libs.gson) // the invoice draft passed between screens
            }
        }
        named("jvmSharedTest") {
            dependencies {
                implementation(libs.test.junit)
                implementation(libs.test.mockk)
                implementation(libs.test.coroutines)
            }
        }
    }
}

compose.resources {
    packageOfResClass = "com.trader.salesmanager.sharedui.resources"
    publicResClass = true // the screens that still live in :salesmanager use the same strings
}

jacoco { toolVersion = "0.8.12" }
tasks.withType<Test>().configureEach {
    extensions.configure<JacocoTaskExtension> { isIncludeNoLocationClasses = true; excludes = listOf("jdk.internal.*") }
}

apply(from = rootProject.file("gradle/kmp-common-purity.gradle"))
