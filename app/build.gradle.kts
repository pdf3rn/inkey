import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Release signing: uses the keystore described by environment variables when they
// exist (CI secrets), otherwise the shared development keystore in app/signing so
// that every build can be installed over the previous one.
val signingProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun signingValue(env: String, prop: String): String? =
    System.getenv(env)?.takeIf { it.isNotBlank() } ?: signingProps.getProperty(prop)

android {
    namespace = "dev.pdf3rn.inkey"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.pdf3rn.inkey"
        minSdk = 26
        targetSdk = 34
        versionCode = 4
        versionName = "0.1.3"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            val storePath = signingValue("INKEY_KEYSTORE_PATH", "storeFile")
            if (storePath != null) {
                storeFile = file(storePath)
                storePassword = signingValue("INKEY_KEYSTORE_PASSWORD", "storePassword")
                keyAlias = signingValue("INKEY_KEY_ALIAS", "keyAlias")
                keyPassword = signingValue("INKEY_KEY_PASSWORD", "keyPassword")
            } else {
                storeFile = file("signing/inkey-dev.keystore")
                storePassword = "inkey-dev"
                keyAlias = "inkey-dev"
                keyPassword = "inkey-dev"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("release")
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        buildConfig = true
    }
    androidResources {
        noCompress += "txt"
    }
    lint {
        abortOnError = true
        checkReleaseBuilds = true
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
