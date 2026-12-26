import java.security.MessageDigest
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.compose.desktop.application.tasks.AbstractJLinkTask
import org.jetbrains.compose.desktop.application.tasks.AbstractJPackageTask
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

apply(from = rootProject.file("gradle/desktop-firebase-classpath.gradle"))
apply(from = rootProject.file("gradle/desktop-packaged-jars.gradle"))

kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }
java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }

dependencies {
    implementation(project(":shared:core-data"))
    implementation(project(":shared:core-remote"))
    implementation(project(":shared:seller-ui"))
    implementation(project(":shared:core-pdf"))
    implementation(libs.cmp.lifecycle.viewmodel.compose)
    implementation(compose.desktop.currentOs)
    implementation(libs.gson)
    implementation(libs.cmp.material.icons)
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
tasks.test {
    environment("LC_ALL", "C.UTF-8")
    // The log is all that is left of a run on GitHub.
    testLogging {
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        events(org.gradle.api.tasks.testing.logging.TestLogEvent.FAILED, org.gradle.api.tasks.testing.logging.TestLogEvent.STANDARD_OUT)
    }
}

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
// The random shop runs on Windows here and on Android in :salesmanager (docs/kmp/random-shop.md).
kotlin.sourceSets.test { kotlin.srcDir(rootProject.file("testing/random-shop")) }

compose.desktop {
    application {
        mainClass = "com.trader.salesmanager.desktop.MainKt"
        // The installed jars, also for :desktopApp:run, so that what is tried out is what is shipped.
        disableDefaultConfiguration()
        dependsOn("packagedJars")
        fromFiles(layout.buildDirectory.dir("packagedJars").map { it.asFileTree })
        mainJar.set(layout.buildDirectory.file("packagedJars/desktopApp.jar"))
        nativeDistributions {
            targetFormats(TargetFormat.Msi) // the MSI itself is built by windowsInstaller below
            // Letters outside ASCII do not survive jpackage's arguments; the Arabic name is in packaging/windows/main.wxs.
            packageName = "SalesManager"
            description = "SalesManager"
            vendor = "SalesManager"
            packageVersion = libs.versions.desktopApp.get()
            // suggestRuntimeModules, plus elliptic curves for HTTPS and the Arabic names of months and days.
            modules("java.instrument", "java.naming", "java.sql", "jdk.unsupported", "jdk.crypto.ec", "jdk.localedata")
            windows { iconFile.set(file("packaging/windows/icon.ico")) }
        }
    }
}

tasks.withType<AbstractJLinkTask>().configureEach { freeArgs.add("--include-locales=ar,en") }

/** The installer. Compose's own packageMsi always passes an empty --resource-dir, so it cannot use packaging/windows. */
abstract class WindowsInstaller @Inject constructor(private val processes: ExecOperations, private val files: FileSystemOperations) : DefaultTask() {
    @get:InputDirectory abstract val application: DirectoryProperty
    @get:InputDirectory abstract val templates: DirectoryProperty
    @get:Internal abstract val wix: DirectoryProperty
    @get:Internal abstract val javaHome: Property<String>
    @get:Input abstract val version: Property<String>
    @get:Input abstract val upgradeCode: Property<String>
    @get:Classpath abstract val signer: ConfigurableFileCollection
    @get:OutputDirectory abstract val output: DirectoryProperty

    @TaskAction
    fun build() {
        files.delete { delete(output) }
        // A copy, because signing changes the program and the application image belongs to another task.
        val image = temporaryDir.resolve("SalesManager")
        files.sync { from(application.dir("SalesManager")); into(image) }
        sign(image.resolve("SalesManager.exe"))
        val jpackage = listOf("jpackage.exe", "jpackage").map { File(javaHome.get()).resolve("bin/$it") }.firstOrNull { it.isFile }
            ?: throw GradleException("No jpackage in ${javaHome.get()}")
        val path = System.getenv().keys.firstOrNull { it.equals("PATH", ignoreCase = true) } ?: "PATH" // "Path" on Windows
        processes.exec {
            environment(path, wix.get().asFile.path + File.pathSeparator + System.getenv(path).orEmpty())
            commandLine(
                jpackage.path, "--type", "msi", "--verbose",
                "--app-image", image.path,
                "--resource-dir", templates.get().asFile.path, "--dest", output.get().asFile.path,
                "--name", "SalesManager", "--description", "SalesManager", "--vendor", "SalesManager", "--app-version", version.get(),
                "--win-per-user-install", "--win-upgrade-uuid", upgradeCode.get()
            )
        }
        output.get().asFile.listFiles().orEmpty().filter { it.extension == "msi" }.forEach(::sign)
    }

    /**
     * Signs with the certificate that the environment names (docs/kmp/windows-release.md); without one the file stays unsigned.
     * The passwords go to the signing process by the name of their variable, never as an argument.
     */
    private fun sign(file: File) {
        val given = listOf("STORETYPE", "KEYSTORE", "ALIAS", "CERTFILE", "STOREPASS", "KEYPASS").filter { !System.getenv("WINDOWS_SIGN_$it").isNullOrEmpty() }
        if ("STORETYPE" !in given) return logger.lifecycle("${file.name} is not signed: WINDOWS_SIGN_STORETYPE is not set")
        val values = given.flatMap {
            val variable = "WINDOWS_SIGN_$it"
            listOf("--${it.lowercase()}", if (it.endsWith("PASS")) "env:$variable" else System.getenv(variable))
        }
        processes.javaexec {
            classpath(signer)
            mainClass.set("net.jsign.JsignCLI")
            args(values)
            // The time stamp keeps the signature valid after the certificate has expired.
            args("--alg", "SHA-256", "--tsaurl", System.getenv("WINDOWS_SIGN_TSAURL") ?: "http://timestamp.digicert.com", "--tsmode", "RFC3161")
            args("--tsretries", "5", "--tsretrywait", "10", "--name", "SalesManager", file.path)
        }
    }
}

val windowsSigner by configurations.creating
dependencies { windowsSigner(libs.jsign) }

// WiX writes the installer, and Compose downloads it without looking at what it got.
rootProject.tasks.matching { it.name == "unzipWix" }.configureEach {
    val download = gradle.gradleUserHomeDir.resolve("compose-jb/wix311.zip")
    doFirst {
        val found = MessageDigest.getInstance("SHA-256").digest(download.readBytes()).joinToString("") { "%02x".format(it) }
        if (found != "2c1888d5d1dba377fc7fa14444cf556963747ff9a0a289a3599cf09da03b9e2e") throw GradleException("$download is not WiX 3.11.2: $found")
    }
}

tasks.register<WindowsInstaller>("windowsInstaller") {
    dependsOn("createDistributable", rootProject.tasks.matching { it.name == "unzipWix" })
    val compose = tasks.named<AbstractJPackageTask>("packageMsi")
    application = layout.buildDirectory.dir("compose/binaries/main/app")
    templates = layout.projectDirectory.dir("packaging/windows")
    wix = compose.flatMap { it.wixToolsetDir }
    javaHome = compose.flatMap { it.javaHome }
    version = libs.versions.desktopApp
    // Windows recognizes updates by this value: it must never change.
    upgradeCode = "3f0d2f4e-6c0b-4e0c-9a55-2d1b7c9e8a40"
    signer.from(windowsSigner)
    output = layout.buildDirectory.dir("installer")
    // The certificate comes from the environment, which Gradle does not compare with the last run.
    outputs.upToDateWhen { false }
}
