plugins { id("com.android.application") }

android {
    namespace = "com.aamar.siptest"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.aamar.siptest"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    // Build a separate, smaller APK for each supported phone CPU.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a")
            isUniversalApk = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("org.linphone:linphone-sdk-android:5.5.47")
}
