import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "app.maktaba.reader"
    compileSdk = 37

    defaultConfig {
        applicationId = "app.maktaba.reader"
        minSdk = 26
        targetSdk = 36
        versionCode = 151
        versionName = "0.3.134-beta"
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    signingConfigs {
        create("release") {
            val path = System.getenv("MAKTABA_KEYSTORE")
            if (path != null) {
                storeFile = file(path)
                storePassword = System.getenv("MAKTABA_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("MAKTABA_KEY_ALIAS")
                keyPassword = System.getenv("MAKTABA_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (System.getenv("MAKTABA_KEYSTORE") != null)
                signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
        debug {
            applicationIdSuffix = ".debug"
        }
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            // The note layer's own test is a Compose test: it needs the app's resources and a
            // manifest with an activity in it, which is what the test manifest brings.
            isIncludeAndroidResources = true
        }
    }

    packaging {
        resources { excludes += listOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/*.kotlin_module") }
        // The native libraries are stored compressed in the file and unpacked when the app is
        // installed. Stored, they were 26.9 MB of the 33.4 MB he downloaded, and the same code
        // compresses to 10.2 MB: the file he fetches on his data is 16.8 MB smaller, and the phone
        // pays about 27 MB of its own storage once, at install.
        jniLibs { useLegacyPackaging = true }
    }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

configurations.configureEach {
    // Readium 3.4.0 pulls AndroidX versions that demand AGP 9. This branch keeps the app on
    // AGP 8.13, so pin the AndroidX generations the rest of the app is built against.
    resolutionStrategy.eachDependency {
        if (requested.group == "androidx.core" && requested.name in setOf("core", "core-ktx")) {
            useVersion("1.16.0")
        }
        if (requested.group == "androidx.lifecycle" && requested.name.startsWith("lifecycle-")) {
            useVersion("2.8.7")
        }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.04.01"))
    // «النصّاص»: the recogniser. JitPack, version 4.8.0 as settled; the arm64 native it carries is
    // about 7.17 MiB, the rest of the AAR's 12.24 MiB is the other architectures we do not ship.
    implementation("cz.adaptech.tesseract4android:tesseract4android:4.8.0")
    // «وارقة»: the second recogniser runs its ONNX models here, on the phone, with no service
    // behind it. The arm64 library it brings is about 19 MiB — the price of a second engine that
    // works with the phone in airplane mode, and the reason its models are not in the app too.
    // 1.23.2 is the version whose native library is aligned for 16 KiB pages, which Android 15 and
    // later require; the smaller "mobile" build is aligned for 4 KiB and is left out for that.
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.23.2")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.room:room-runtime:2.7.1")
    implementation("androidx.room:room-ktx:2.7.1")
    ksp("androidx.room:room-compiler:2.7.1")
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    // CBR: a comic in a RAR. Pure Java, so it costs a few hundred kilobytes, not a native library.
    implementation("com.github.junrar:junrar:7.5.5")
    // junrar logs through slf4j and brings the API without a binding; the no-op binding keeps the
    // class R8 looks for present, so the release build has nothing missing and nothing to print.
    runtimeOnly("org.slf4j:slf4j-nop:1.7.36")
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("androidx.fragment:fragment-ktx:1.9.0")
    implementation("org.readium.kotlin-toolkit:readium-shared:3.4.0")
    implementation("org.readium.kotlin-toolkit:readium-streamer:3.4.0")
    implementation("org.readium.kotlin-toolkit:readium-navigator:3.4.0")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")

    // Tests: the note box's arithmetic, and the one behaviour a log cannot show — that the layer a
    // note is drawn on takes the drag before the page's own scroll does.
    testImplementation("junit:junit:4.13.2")
    testImplementation(platform("androidx.compose:compose-bom:2025.04.01"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("org.robolectric:robolectric:4.14.1")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

// Room writes the schema it expects for each version here, so a migration can be written against
// exactly what Room checks at open time instead of against a guess.
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}
