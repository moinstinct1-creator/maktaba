pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
    resolutionStrategy {
        eachPlugin {
            // KSP is resolved as a plain module from Maven Central instead of through its
            // plugin marker, which a cold runner failed to find even though it is published.
            if (requested.id.id == "com.google.devtools.ksp") {
                useModule("com.google.devtools.ksp:symbol-processing-gradle-plugin:${requested.version}")
            }
        }
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // Tesseract4Android is published on JitPack, not on Maven Central: the coordinates from the
        // README resolve to 404 there and to a 12.24 MiB AAR here.
        maven { url = uri("https://jitpack.io") }
    }
}
rootProject.name = "Maktaba"
include(":app")
