// Copyright (c) 2021 LG Electronics Inc.
// SPDX-License-Identifier: LicenseRef-LGE-Proprietary

plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.alliance.car.kitchensink.vhal.vucs"
    compileSdk = 36

    defaultConfig {
        minSdk = 29
        
        consumerProguardFiles("consumer-rules.pro")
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
}

dependencies {
    implementation(fileTree(mapOf("dir" to "libs", "include" to listOf("*.jar"))))
    implementation(libs.appcompat)
    implementation(project(":plugin-base"))
}
