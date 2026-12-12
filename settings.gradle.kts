pluginManagement {
    repositories {
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
        maven("https://jitpack.io")
    }
    // Quinten (quinten/) keeps its own library list, aligned with Xander's versions.
    versionCatalogs { create("qlibs") {
        from(files("quinten/libs.versions.toml"))
        // JitPack has no artifacts for Tesseract4Android 4.9.0 (its build failed there); 4.8.0 is the newest that resolves.
        version("tesseract", "4.8.0")
    } }
}
rootProject.name = "XanderFiles"
include(":app")
include(":modules-host")

// Quinten e-reader (vendored from wingledingle/Quinten): its modules build as part of Xander.
for (m in listOf("core:model", "core:formats", "core:analysis", "core:speech", "android:data", "android:render", "android:pdf", "android:ocr", "app")) {
    include(":quinten:$m")
    project(":quinten:$m").projectDir = file("quinten/${m.replace(':', '/')}")
}

// Standalone apps built from the same code (see apps/README.md).
include(":apps:quinten")
include(":apps:oleander")
include(":apps:groovesmith")
