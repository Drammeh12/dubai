plugins {
    id("com.android.application")
}

android {
    namespace = "com.bashlucent.mira"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.bashlucent.mira"
        minSdk = 29
        targetSdk = 35
        versionCode = 3
        versionName = "0.3.0"
    }

    // Test builds are all signed with the same test key, so a new build installs over the old one.
    // A real release key will live in GitHub secrets, never in the code.
    signingConfigs {
        create("test") {
            storeFile = file("pa-test.keystore")
            storePassword = "pa-test-only"
            keyAlias = "pa-test"
            keyPassword = "pa-test-only"
        }
    }
    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("test")
            applicationIdSuffix = ".test"
        }
        // The build people install: not debuggable, so the emulator test shortcuts can't be used on it.
        getByName("release") {
            signingConfig = signingConfigs.getByName("test")
            isMinifyEnabled = false
        }
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    androidResources {
        // the wake engine's model files are read as they are
        noCompress += listOf("mdl", "fst", "int", "conf", "mat", "dubm", "ie", "stats", "txt")
    }
}

dependencies {
    // Vosk: open-source speech engine that runs on the phone, used only for the "Hey Mira" wake phrase
    implementation("com.alphacephei:vosk-android:0.3.47@aar")
    implementation("net.java.dev.jna:jna:5.13.0@aar")
    testImplementation("junit:junit:4.13.2")
}
