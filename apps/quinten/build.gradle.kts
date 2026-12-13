// Quinten Reader as its own app (app.quinten). The reader itself is the :quinten:app library, shared unchanged
// with Xander's all-in-one build; this module only adds the launcher entry, "Open with" and app settings.
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

val buildInfo = Properties().apply { rootProject.file("version.properties").inputStream().use { load(it) } }
val buildNumber = buildInfo.getProperty("build").toInt()
base.archivesName.set("quinten-build-$buildNumber")

val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun cfg(key: String): String =
    (localProps.getProperty(key) ?: providers.gradleProperty(key).orNull ?: System.getenv(key.replace('.', '_').uppercase()) ?: "")

android {
    // Release signing with your upload key, from local.properties (never committed) or the environment:
    //   xander.keystore=/path/upload.jks  xander.keystorePassword=...  xander.keyAlias=...  xander.keyPassword=...
    // Without it, release builds are signed with the debug key: fine for sideloading, not accepted by Play.
    signingConfigs {
        if (cfg("xander.keystore").isNotBlank()) create("upload") {
            storeFile = file(cfg("xander.keystore")); storePassword = cfg("xander.keystorePassword")
            keyAlias = cfg("xander.keyAlias"); keyPassword = cfg("xander.keyPassword")
        }
    }
    namespace = "app.quinten.standalone"
    compileSdk = 36
    defaultConfig {
        // Launcher name; -Pxander.label="Dingo Reader" (or "dingobeats") builds a renamed copy with the same package.
        manifestPlaceholders["appLabel"] = providers.gradleProperty("xander.label").orNull ?: "@string/quinten_app_name"
        applicationId = "app.quinten"
        minSdk = 26
        targetSdk = 36
        versionCode = buildNumber
        versionName = "${buildInfo.getProperty("version")} build $buildNumber"
        val abi = providers.gradleProperty("xander.abi").orNull
        ndk { abiFilters += abi?.split(',') ?: listOf("arm64-v8a", "armeabi-v7a") }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("upload") ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging {
        resources {
            excludes += setOf("META-INF/*.md", "META-INF/versions/9/OSGI-INF/MANIFEST.MF", "META-INF/DEPENDENCIES", "org/bouncycastle/pqc/**")
        }
        jniLibs { pickFirsts += "**/libc++_shared.so" }
    }
    lint { abortOnError = false; checkReleaseBuilds = false }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all { it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2/") }
    }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation(project(":quinten:app"))
    implementation(libs.androidx.core.ktx)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}
