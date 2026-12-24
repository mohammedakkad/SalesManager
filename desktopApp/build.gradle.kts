import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

apply(from = rootProject.file("gradle/desktop-firebase-classpath.gradle"))

kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }
java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }

dependencies {
    implementation(project(":shared:core-data"))
    implementation(project(":shared:core-remote"))
    implementation(project(":shared:seller-ui"))
    implementation(project(":shared:core-pdf"))
    implementation(libs.cmp.lifecycle.viewmodel.compose)
    implementation(compose.desktop.currentOs)
    testImplementation(libs.cmp.ui.test.junit4)
    testImplementation(libs.test.mockk)
    testImplementation(libs.test.coroutines)
    testImplementation(libs.test.kotlin)
}

// The font comes from :shared:seller-ui; its licence is shown and shipped by every app.
tasks.processResources {
    from(rootProject.file("salesmanager/src/main/assets/licenses/IBMPlexSansArabic-OFL.txt")) { into("licenses") }
}

// Linux needs a UTF-8 locale for Arabic file names; Windows ignores it.
tasks.test { environment("LC_ALL", "C.UTF-8") }

// The Firebase identifiers of a desktop build come from the environment or ~/.gradle/gradle.properties, never
// from the repository. Without all four the app is built without remote access.
val firebaseValues = mapOf(
    "projectId" to "DESKTOP_FIREBASE_PROJECT_ID",
    "applicationId" to "DESKTOP_FIREBASE_APPLICATION_ID",
    "apiKey" to "DESKTOP_FIREBASE_API_KEY",
    "databaseUrl" to "DESKTOP_FIREBASE_DATABASE_URL",
).mapValues { (_, name) -> providers.gradleProperty(name).orElse(providers.environmentVariable(name)).orElse("") }

val generateFirebaseConfig by tasks.registering {
    val output = layout.buildDirectory.dir("generated/firebaseConfig")
    val providers = firebaseValues // a local copy, so the configuration cache does not capture the script
    providers.forEach { (key, value) -> inputs.property(key, value) }
    outputs.dir(output)
    doLast {
        val directory = output.get().asFile.apply { deleteRecursively(); mkdirs() }
        val values = providers.mapValues { it.value.get() }
        if (values.values.all { it.isNotBlank() }) {
            directory.resolve("firebase.properties").writeText(values.entries.joinToString("\n") { "${it.key}=${it.value}" })
        }
    }
}
sourceSets.main { resources.srcDir(generateFirebaseConfig) }

compose.desktop {
    application { mainClass = "com.trader.salesmanager.desktop.MainKt" }
}
