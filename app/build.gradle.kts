plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.mkmodz.ultradialer"
    compileSdk = 34

    signingConfigs {
        create("mk") {
            storeFile = file("mkmodz.jks")
            storePassword = "mkmodz123"
            keyAlias = "mkmodz"
            keyPassword = "mkmodz123"
        }
    }

    defaultConfig {
        applicationId = "com.mkmodz.ultradialer"
        minSdk = 26
        targetSdk = 34
        versionCode = 338
        versionName = "3.38"
    }

    buildTypes {
        // Both APKs are the FULL build (nothing stripped, about 18 MB). They are not debuggable, which keeps typing
        // and scrolling fast without removing any code or resources.
        debug {
            signingConfig = signingConfigs.getByName("mk")
            isDebuggable = false
            isMinifyEnabled = false
            isShrinkResources = false
        }
        release {
            signingConfig = signingConfigs.getByName("mk")
            isDebuggable = false
            isMinifyEnabled = false
            isShrinkResources = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }
    packaging { resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" } }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.3")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("io.coil-kt:coil-compose:2.6.0")
    // installs the precompiled Compose profile on first launch: removes first-scroll jank in release builds
    implementation("androidx.profileinstaller:profileinstaller:1.3.1")
    implementation("androidx.media3:media3-exoplayer:1.3.1")
    implementation("androidx.media3:media3-ui:1.3.1")
}
