plugins {
    id("com.android.library")
}

android {
    namespace = "com.spotify.integration"
    compileSdk = 36

    defaultConfig {
        minSdk = 26

        consumerProguardFiles("consumer-rules.pro")
    }

    testOptions {
        targetSdk = 36
    }

    lint {
        targetSdk = 36
    }

    buildTypes {
        release {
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
    }
}

dependencies {
    // Spotify SDK — local AARs - using api to expose transitive dependencies
    api(files("libs/spotify-app-remote-release-0.8.0.aar"))
    api(files("libs/spotify-auth-release-2.1.0.aar"))
    api(files("libs/gson-2.11.0.jar"))

    // OkHttp for Spotify Web API calls
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // AndroidX (minimal)
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.legacy:legacy-support-v4:1.0.0")
}
