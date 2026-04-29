// Copyright (c) 2021 LG Electronics Inc.
// SPDX-License-Identifier: LicenseRef-LGE-Proprietary

plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.alliance.car.kitchensink.vhal.property"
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
    // Vehicle HAL AIDL and HIDL interfaces
    compileOnly(files("libs/android.hardware.automotive.vehicle-V2-java.jar"))
    compileOnly(files("libs/android.hardware.automotive.vehicle-V2.0-java.jar"))
    compileOnly(files("libs/android.hardware.automotive.vehicle.property-V2-java.jar"))
    compileOnly(files("libs/vendor.alliance.hardware.automotive.vehicle.property-V1-java.jar"))
    
    // HIDL base library
    compileOnly(files("libs/android.hidl.base-V1.0-java.jar"))
    
    // Android Car library and framework (compile-only since these are provided at runtime)
    compileOnly(files("libs/android.car.jar"))
    compileOnly(files("libs/framework.jar"))

    implementation(libs.appcompat)
    implementation(project(":plugin-base"))
}
