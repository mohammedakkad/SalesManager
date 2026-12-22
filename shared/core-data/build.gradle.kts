import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
    // Compose compiler for the same class stability these entities had when :app compiled them.
    alias(libs.plugins.kotlin.compose)
}

kotlin {
    android {
        namespace = "com.trader.core.database"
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
            api(project(":shared:core-model"))
            api(libs.coroutines.core)
            api(libs.room.runtime)
            implementation(libs.cmp.runtime)
        }
        commonTest.dependencies { implementation(libs.test.kotlin) }
    }
}

apply(from = rootProject.file("gradle/kmp-common-purity.gradle"))
