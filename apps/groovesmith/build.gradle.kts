// Groovesmith Studio as its own app (dev.groovesmith.studio). The Studio page (modules-web/www/modules/studio) and
// the native host (:modules-host) are the same ones Xander's all-in-one build uses.
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

val buildInfo = Properties().apply { rootProject.file("version.properties").inputStream().use { load(it) } }
val buildNumber = buildInfo.getProperty("build").toInt()
base.archivesName.set("groovesmith-build-$buildNumber")

val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun cfg(key: String): String =
    (localProps.getProperty(key) ?: providers.gradleProperty(key).orNull ?: System.getenv(key.replace('.', '_').uppercase()) ?: "")

// -Pxander.label=<name> builds a renamed copy: launcher name, Studio title/About text, error text and save folders.
val label: String? = providers.gradleProperty("xander.label").orNull
val brandedWww = layout.buildDirectory.dir("branded-www")
if (label != null) {
    val brandWww = tasks.register<Sync>("brandWww") {
        from(rootProject.file("modules-web/www"))
        into(brandedWww)
        inputs.property("label", label)
        filesMatching(listOf("modules/studio/**/*.js", "modules/studio/**/*.html")) {
            filter { line -> line.replace("Groovesmith Studio", label).replace("'Groovesmith/", "'$label/").replace("Not a Groovesmith project", "Not a $label project") }
        }
    }
    tasks.matching { it.name.startsWith("merge") && it.name.endsWith("Assets") || it.name.contains("LintVital") || it.name.startsWith("generate") && it.name.endsWith("LintModel") }.configureEach { dependsOn(brandWww) }
}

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
    namespace = "dev.groovesmith.studio"
    compileSdk = 36
    defaultConfig {
        // Launcher name; -Pxander.label="Dingo Reader" (or "dingobeats") builds a renamed copy with the same package.
        manifestPlaceholders["appLabel"] = label ?: "@string/app_name"
        if (label != null) resValue("string", "studio_brand", label)
        applicationId = "dev.groovesmith.studio"
        minSdk = 26
        targetSdk = 36
        versionCode = buildNumber
        versionName = "${buildInfo.getProperty("version")} build $buildNumber"
    }
    // Only the Studio and the shared bridge script; the other web modules belong to Xander.
    sourceSets["main"].assets.srcDir(if (label == null) rootProject.file("modules-web/www") else brandedWww)
    androidResources { ignoreAssetsPatterns += listOf("model3d", "quicklook") }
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
    buildFeatures { compose = true }
    lint { abortOnError = false; checkReleaseBuilds = false }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all { it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2/") }
    }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation(project(":modules-host"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.androidx.activity.compose)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.junit)
}
