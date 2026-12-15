plugins {
    id("com.android.application")
}

// Version lives in BuildInfo.java so the Gradle and on-device (build.sh) builds always agree.
val buildInfo = file("src/main/java/app/buddy/assistant/BuildInfo.java").readText()
val appVersionName = Regex("""VERSION = "([^"]+)"""").find(buildInfo)!!.groupValues[1]
val appVersionCode = Regex("""VERSION_CODE = (\d+)""").find(buildInfo)!!.groupValues[1].toInt()

android {
    // proot for the built-in Linux ships as native libraries and must be extracted to disk to run
    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }
    namespace = "app.buddy.assistant"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.buddy.assistant"
        minSdk = 30
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName
        // ONNX Runtime (github flavor, the wake word) brings four ABIs; phones that run Buddy are arm64
        ndk.abiFilters += "arm64-v8a"
    }

    // Release signing comes from environment variables (set as GitHub Actions secrets).
    // Without them, assembleRelease produces an unsigned APK.
    val keystorePath = System.getenv("BUDDY_KEYSTORE")
    signingConfigs {
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("BUDDY_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("BUDDY_KEY_ALIAS") ?: "buddy"
                keyPassword = System.getenv("BUDDY_KEY_PASSWORD") ?: System.getenv("BUDDY_KEYSTORE_PASSWORD")
            }
        }
    }

    // github: the release on GitHub, which updates itself from GitHub releases.
    // fdroid: built and signed by F-Droid from this source; the same app without the self-updater (F-Droid updates it).
    flavorDimensions += "store"
    productFlavors {
        create("github") { dimension = "store" }
        create("fdroid") { dimension = "store" }
    }

    // The link to the Galaxy Watch app (wear/) needs Google Play services, so it is compiled into the github build only.
    // It has a folder of its own, not src/github: build.sh compiles src/github/java with javac, which has no Play
    // services, and so it would stop building the github build on the phone (it ships without the watch link).
    sourceSets.getByName("github") {
        java.srcDir("src/watchlink/java")
        res.srcDir("src/watchlink/res")
        manifest.srcFile("src/watchlink/AndroidManifest.xml")
    }

    // The "hey buddy" detector (ONNX Runtime and its models) is github-only too: the F-Droid APK and build.sh (javac, no
    // Maven) stay without a native library and without models. src/main loads the engine by name.
    sourceSets.getByName("github") {
        java.srcDir("src/wakeword/java")
        assets.srcDir("src/wakeword/assets")
    }

    // No Google-only dependency blob and no git details in the APK: F-Droid requires the first, and both keep the
    // fdroid APK the same whoever builds it (F-Droid's reproducible build compares its APK with the one on GitHub).
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            vcsInfo.include = false
            if (keystorePath != null) signingConfig = signingConfigs.getByName("release")
        }
    }

    // the formula engine (JLaTeXMath), kept as source under third_party/ (see third_party/README.md)
    sourceSets {
        getByName("main") {
            java.srcDir("../third_party/jlatexmath/java")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }

    buildFeatures {
        buildConfig = false
    }

    // JVM tests only: android.* calls return defaults (JSON comes from the real org.json below)
    testOptions {
        unitTests.isReturnDefaultValues = true
        // a failed assertion's message (OnnxWakeEngineTest puts the model's scores in it) reaches the CI log
        unitTests.all { it.testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL; events("failed") } }
    }
}

// Test-only: nothing here goes into the APK.
dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

dependencies {
    "githubImplementation"("com.google.android.gms:play-services-wearable:20.0.1")
    "githubImplementation"("com.microsoft.onnxruntime:onnxruntime-android:1.22.0")
    // the JVM build of the same version runs the real models in unit tests
    "testGithubImplementation"("com.microsoft.onnxruntime:onnxruntime:1.22.0")
}

// Both ONNX Runtime builds hold the same classes: unit tests run the JVM one, so the Android one stays off their classpath.
configurations.matching { it.name.startsWith("github") && it.name.endsWith("UnitTestRuntimeClasspath") }.configureEach {
    exclude(group = "com.microsoft.onnxruntime", module = "onnxruntime-android")
}
