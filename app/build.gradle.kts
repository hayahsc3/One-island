plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.hayahsc3.ilha"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.hayahsc3.ilha"
        minSdk = 30
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    // Keystore fixa no repositório: todo APK novo é assinado igual,
    // então dá para instalar por cima do anterior sem desinstalar.
    signingConfigs {
        create("fixed") {
            storeFile = rootProject.file("keystore/ilha.jks")
            storePassword = "ilha1234"
            keyAlias = "ilha"
            keyPassword = "ilha1234"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("fixed")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}
