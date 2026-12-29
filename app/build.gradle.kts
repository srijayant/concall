import com.android.build.api.dsl.ApkSigningConfig
import java.security.KeyStore
import java.security.MessageDigest
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// The signing key is never in the repo. Its location and passwords come from
// environment variables, or from keystore.properties (gitignored) in the repo
// root. README.md, "Signing", says how to create it.
val keystoreProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.isFile) file.inputStream().use { load(it) }
}

fun signingValue(envName: String, propertyName: String): String? =
    providers.environmentVariable(envName).orNull?.trim()?.takeIf { it.isNotEmpty() }
        ?: keystoreProperties.getProperty(propertyName)?.trim()?.takeIf { it.isNotEmpty() }

val privateKey = mapOf(
    "storeFile" to signingValue("CONCALL_KEYSTORE_FILE", "storeFile"),
    "storePassword" to signingValue("CONCALL_KEYSTORE_PASSWORD", "storePassword"),
    "keyAlias" to signingValue("CONCALL_KEY_ALIAS", "keyAlias"),
    "keyPassword" to signingValue("CONCALL_KEY_PASSWORD", "keyPassword"),
)
val missingSigningValues = privateKey.filterValues { it == null }.keys
val hasPrivateKey = missingSigningValues.isEmpty()
if (!hasPrivateKey && missingSigningValues.size < privateKey.size) {
    throw GradleException(
        "The signing key is half configured: $missingSigningValues not set. " +
            "Set all four values or none. See README.md, \"Signing\"."
    )
}

// A debug keystore was committed to this public repo for one build (0.1.4).
// Anyone can sign with it, so nothing may be signed with it again.
val burnedKeySha256 = "c906b6b243061fb626bbb04b6d1ff5242a796c7be021c3c4435f7079ab4c14ac"

fun certificateSha256(config: ApkSigningConfig): String? {
    val file = config.storeFile ?: return null
    if (!file.isFile) return null
    val store = KeyStore.getInstance(file, config.storePassword.orEmpty().toCharArray())
    val certificate = store.getCertificate(config.keyAlias)
        ?: throw GradleException("No key named \"${config.keyAlias}\" in $file.")
    return MessageDigest.getInstance("SHA-256").digest(certificate.encoded)
        .joinToString("") { "%02x".format(it) }
}

android {
    namespace = "com.aiconference.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.aiconference.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 11
        versionName = "0.2.1"
    }

    signingConfigs {
        if (hasPrivateKey) {
            create("private") {
                storeFile = rootProject.file(privateKey.getValue("storeFile")!!)
                storePassword = privateKey.getValue("storePassword")
                keyAlias = privateKey.getValue("keyAlias")
                keyPassword = privateKey.getValue("keyPassword")
            }
        }
    }

    buildTypes {
        // Without the private key, debug falls back to this machine's own
        // debug key. That build works, but cannot install over a build signed
        // with the private key.
        debug {
            if (hasPrivateKey) signingConfig = signingConfigs.getByName("private")
        }
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (hasPrivateKey) signingConfig = signingConfigs.getByName("private")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

android.buildTypes.getByName("debug").signingConfig?.let { config ->
    if (hasPrivateKey && config.storeFile?.isFile != true) {
        throw GradleException("Signing keystore not found: ${config.storeFile}")
    }
    val sha256 = runCatching { certificateSha256(config) }.getOrElse {
        if (!hasPrivateKey) return@let
        throw GradleException("Cannot read the signing keystore ${config.storeFile}: ${it.message}")
    }
    if (sha256 == burnedKeySha256) {
        throw GradleException(
            "${config.storeFile} holds the debug key that was committed to the public repo. " +
                "It must not sign anything. Delete it and create a new key (README.md, \"Signing\")."
        )
    }
    logger.lifecycle(
        if (hasPrivateKey) "Signing with the private key, certificate SHA-256 $sha256."
        else "No private signing key configured: using this machine's debug key. " +
            "This build cannot install over one signed with the private key."
    )
}

// MixingAudioManager calls AudioManager(Context), which the phone exposes and
// the SDK stub hides. Compile that one class against hidden-stubs/, then pack
// the result into the app. The stub itself is not packaged.
val hiddenStubClasses = layout.buildDirectory.dir("hidden-stubs")
val mixingClasses = layout.buildDirectory.dir("mixing-audio")
val compileHiddenStubs = tasks.register<JavaCompile>("compileHiddenStubs") {
    source = fileTree(rootProject.file("hidden-stubs"))
    classpath = files(android.bootClasspath)
    destinationDirectory.set(hiddenStubClasses)
    sourceCompatibility = "17"
    targetCompatibility = "17"
}
val compileMixingAudio = tasks.register<JavaCompile>("compileMixingAudio") {
    dependsOn(compileHiddenStubs)
    source = fileTree("src/hidden/java")
    classpath = files(hiddenStubClasses, android.bootClasspath)
    destinationDirectory.set(mixingClasses)
    sourceCompatibility = "17"
    targetCompatibility = "17"
}
val mixingAudioJar = tasks.register<Jar>("mixingAudioJar") {
    dependsOn(compileMixingAudio)
    from(mixingClasses)
    archiveFileName.set("mixing-audio.jar")
    destinationDirectory.set(layout.buildDirectory.dir("mixing-libs"))
}

dependencies {
    implementation(files(mixingAudioJar.flatMap { it.archiveFile }))
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.webkit:webkit:1.12.1")
    implementation("androidx.browser:browser:1.8.0")

    testImplementation("junit:junit:4.13.2")

    implementation("androidx.camera:camera-core:1.4.0")
    implementation("androidx.camera:camera-camera2:1.4.0")
    implementation("androidx.camera:camera-lifecycle:1.4.0")
    implementation("androidx.camera:camera-view:1.4.0")
}
