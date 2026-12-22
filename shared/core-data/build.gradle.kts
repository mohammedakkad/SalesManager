import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    jacoco
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
    // Compose compiler for the same class stability these entities had when :app compiled them.
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.androidx.room)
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
            api(project(":shared:core-domain")) // the repository interfaces implemented here
            api(libs.coroutines.core)
            api(libs.room.runtime)
            api(libs.androidx.datastore.core)
            implementation(libs.cmp.runtime)
        }
        androidMain.dependencies {
            api(libs.room.ktx)
            api(libs.androidx.datastore) // Context.preferencesDataStore
        }
        val desktopMain by getting
        desktopMain.dependencies { implementation(libs.androidx.sqlite.bundled) }
        // Backup format: ZIP, JSON and AES-GCM with a BouncyCastle PBKDF2 key, identical on both platforms.
        named("jvmSharedMain") {
            dependencies {
                implementation(libs.gson)
                implementation(libs.bouncycastle.bcprov)
                implementation(libs.androidx.annotation)
            }
        }
        commonTest.dependencies { implementation(libs.test.kotlin) }
    }
}

dependencies {
    add("kspAndroid", libs.room.compiler)
    add("kspDesktop", libs.room.compiler)
}

room { schemaDirectory("$projectDir/schemas") }

jacoco { toolVersion = "0.8.12" }
tasks.withType<Test>().configureEach {
    extensions.configure<JacocoTaskExtension> { isIncludeNoLocationClasses = true; excludes = listOf("jdk.internal.*") }
}

apply(from = rootProject.file("gradle/kmp-common-purity.gradle"))
