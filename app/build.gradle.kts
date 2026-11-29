plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.vidasaludable.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.vidasaludable.app"
        minSdk = 26
        targetSdk = 35
        buildConfigField("String", "UPDATE_REPO", "\"Mikeebox26/vida-saludable\"")
        // En GitHub Actions la versión es el número de compilación, así el actualizador sabe cuál es más nueva.
        val run = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionCode = run
        versionName = "0.2.$run"
    }

    signingConfigs {
        // Llave fija para que cada APK nuevo se instale encima del anterior sin desinstalar.
        getByName("debug") {
            storeFile = rootProject.file("keystore/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    buildFeatures { buildConfig = true }

    // El detector de fotos se lee directo del APK: no se debe comprimir.
    androidResources { noCompress += "tflite" }
}

dependencies {
    // Cerebro compartido con la versión de computador (filtro, búsquedas sexuales, frases, temas).
    implementation(project(":core"))
    // Detector de fotos sexuales dentro del teléfono (sin internet).
    implementation("org.tensorflow:tensorflow-lite:2.16.1")
}
