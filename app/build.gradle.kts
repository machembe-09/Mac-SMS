import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "tz.mac.sms"
    compileSdk = 35

    defaultConfig {
        applicationId = "tz.mac.sms"
        minSdk = 23
        targetSdk = 35
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = (System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 0) + 2
        versionName = "2.5"
    }

    // Ufunguo wa kusaini: kutoka keystore.properties (kompyuta yako) au GitHub Secrets.
    // Ufunguo uleule lazima utumike kila mara, la sivyo toleo jipya halitasakinishwa juu ya la zamani.
    val keyProps = Properties().apply {
        val f = rootProject.file("keystore.properties")
        if (f.exists()) f.inputStream().use { load(it) }
    }
    val storePath = keyProps.getProperty("storeFile") ?: System.getenv("KEYSTORE_FILE")
    val hasKey = storePath != null && rootProject.file(storePath).exists()

    signingConfigs {
        if (hasKey) {
            create("mac") {
                storeFile = rootProject.file(storePath!!)
                storePassword = keyProps.getProperty("storePassword") ?: System.getenv("KEYSTORE_PASSWORD")
                keyAlias = keyProps.getProperty("keyAlias") ?: System.getenv("KEY_ALIAS") ?: "macsms"
                keyPassword = keyProps.getProperty("keyPassword") ?: System.getenv("KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            // R8: app ndogo na inayoanza haraka zaidi
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (hasKey) signingConfig = signingConfigs.getByName("mac")
        }
        debug {
            if (hasKey) signingConfig = signingConfigs.getByName("mac")
        }
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.preference:preference-ktx:1.2.1")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}
