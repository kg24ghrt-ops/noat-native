plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "dev.paperlab.noatnative"
    compileSdk = 36
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "dev.paperlab.noatnative"
        minSdk = 24
        targetSdk = 36

        val buildNumber = (project.findProperty("buildNumber") as? String)?.toInt() ?: 33
        versionCode = buildNumber
        versionName = "1.16.0"

        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    signingConfigs {
        val keystorePath = System.getenv("RELEASE_KEYSTORE_PATH")

        if (keystorePath != null && file(keystorePath).exists()) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("RELEASE_STORE_PASSWORD")
                keyAlias = System.getenv("RELEASE_KEY_ALIAS")
                keyPassword = System.getenv("RELEASE_KEY_PASSWORD")
            }
        }

    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.findByName("debug")
        }

        release {
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.findByName("debug")
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation("org.apache.commons:commons-math3:3.6.1")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.13.0")

    // jlatexmath-android 0.2.0 (GPL v2 with classpath exception) — typesets LaTeX
    // formulas onto an Android Canvas. Only MathEngine touches this library.
    // Its greek/cyrillic font artifacts are intentionally NOT added.
    implementation("ru.noties:jlatexmath-android:0.2.0")

    // Low-latency live-stroke rendering (F2).
    // androidx.graphics:graphics-core — LowLatencyCanvasView for front-buffered live ink (API 29+).
    implementation("androidx.graphics:graphics-core:1.0.4")
    // androidx.input:input-motionprediction — MotionEventPredictor for live-stroke prediction.
    implementation("androidx.input:input-motionprediction:1.0.0")

    testImplementation("junit:junit:4.13.2")
}
