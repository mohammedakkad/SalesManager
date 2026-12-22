import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }
java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }

dependencies {
    implementation(project(":shared:core-data"))
    implementation(compose.desktop.currentOs)
    implementation(libs.cmp.material3)
    testImplementation(libs.test.kotlin)
}

// One copy of the fonts and their licence: taken from the Android app until K5.2 moves them to shared resources.
tasks.processResources {
    from(rootProject.file("salesmanager/src/main/res/font")) {
        include("ibm_plex_sans_arabic_*.ttf")
        into("font")
    }
    from(rootProject.file("salesmanager/src/main/assets/licenses/IBMPlexSansArabic-OFL.txt")) { into("licenses") }
}

compose.desktop {
    application { mainClass = "com.trader.salesmanager.desktop.MainKt" }
}
