plugins { id("com.android.application") }

android {
    namespace = "io.github.machembe_09.twa"
    compileSdk = 35
    defaultConfig {
        applicationId = "io.github.machembe_09.twa"
        minSdk = 24
        targetSdk = 35
        versionCode = 100 + (System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 0)
        versionName = "2.0"
    }
    // Ufunguo wa Mac POS wa tarehe 6 Des 2026 (GitHub Secrets). Usibadilishwe, la sivyo toleo jipya halitasakinishwa juu ya la zamani.
    val store = System.getenv("KEYSTORE_FILE")
    signingConfigs {
        if (store != null) create("mac") {
            storeFile = rootProject.file(store)
            storePassword = System.getenv("KEYSTORE_PASSWORD")
            keyAlias = System.getenv("KEY_ALIAS")
            keyPassword = System.getenv("KEYSTORE_PASSWORD")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            if (store != null) signingConfig = signingConfigs.getByName("mac")
        }
    }
    lint { checkReleaseBuilds = false; abortOnError = false }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}

dependencies { implementation("com.google.androidbrowserhelper:androidbrowserhelper:2.5.0") }
