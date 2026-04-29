plugins {
    alias(libs.plugins.android.application)
}


android {
    namespace = "com.renault.edge.reno"
    compileSdk = 36
    val sarvamApiKey = (project.findProperty("SARVAM_API_KEY") as String?) ?: ""

    defaultConfig {
        applicationId = "com.renault.edge.reno"
        minSdk = 30
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
        buildConfigField("String", "SARVAM_API_KEY", "\"$sarvamApiKey\"")

        val spotifyClientId = (project.findProperty("spotifyClientId") as String?) ?: ""
        val spotifyRedirectUri = (project.findProperty("spotifyRedirectUri") as String?) ?: ""
        val spotifyAccessToken = (project.findProperty("spotifyAccessToken") as String?) ?: ""
        buildConfigField("String", "SPOTIFY_CLIENT_ID", "\"$spotifyClientId\"")
        buildConfigField("String", "SPOTIFY_REDIRECT_URI", "\"$spotifyRedirectUri\"")
        buildConfigField("String", "SPOTIFY_ACCESS_TOKEN", "\"$spotifyAccessToken\"")

        // Manifest placeholders required by spotify-auth AAR
        val fullRedirect = spotifyRedirectUri.ifEmpty { "https://www.renault.com" }
        val schemeName = fullRedirect.substringBefore("://")
        val hostName = fullRedirect.substringAfter("://").substringBefore("/")
        manifestPlaceholders["redirectSchemeName"] = schemeName
        manifestPlaceholders["redirectHostName"] = hostName

        ndk {
            abiFilters += "arm64-v8a"
            abiFilters += "x86_64"
        }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            storeFile = rootProject.file("default.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }

    }

    buildTypes {

        debug {
            signingConfig = signingConfigs.getByName("release")
        }

        release {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        buildConfig = true
        viewBinding = true
    }
    lint {
        abortOnError = false
    }
    useLibrary("android.car")
}

dependencies {

    implementation(libs.appcompat)
    implementation(libs.material)
    implementation(libs.constraintlayout)
    implementation(libs.navigation.fragment)
    implementation(libs.navigation.ui)
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")
    implementation(libs.markwon.core)
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    // MediaPipe LLM Inference API
    implementation(libs.tasks.genai)
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.17.0")
    implementation("androidx.car.app:app:1.7.0-beta03")
    implementation("androidx.legacy:legacy-support-v4:1.0.0")

    // Plugin modules
    implementation(project(":plugin-base"))
    implementation(project(":plugin-property"))
    implementation(project(":plugin-vucs"))

    // Lottie animations for state indicators
    implementation("com.airbnb.android:lottie:6.4.0")

    /*// Spotify integration - direct AAR dependencies
    implementation(files("libs/spotify-app-remote-release-0.8.0.aar"))
    implementation(files("libs/spotify-auth-release-2.1.0.aar"))
    implementation(files("libs/gson-2.11.0.jar"))*/
    // Spotify integration module
    implementation(project(":spotify-module"))

// Use the latest version.
    //implementation(libs.mediapipe.tasks.genai)
    // Add necessary Android components
    // Testing
    testImplementation(libs.junit)
    testImplementation("org.json:json:20240303")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    androidTestImplementation(libs.ext.junit)
    androidTestImplementation(libs.espresso.core)
}
