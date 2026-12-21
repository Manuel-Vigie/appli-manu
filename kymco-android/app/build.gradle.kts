plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "fr.kymco"
    compileSdk = 35

    defaultConfig {
        applicationId = "fr.kymco.cv3"
        minSdk = 26
        // 34 et non 35 : évite l'affichage « bord à bord » imposé par Android 15, inutile pour cet écran simple.
        targetSdk = 34
        versionCode = 38
        versionName = "0.38.0"
    }

    // Même clé de signature partagée et publique que les autres applis du dépôt : une nouvelle version s'installe par-dessus l'ancienne.
    signingConfigs {
        create("shared") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("shared")
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("shared")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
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
    // Aucune bibliothèque : seulement Android et Kotlin. Les tests ne regardent que la logique des messages.
    testImplementation("junit:junit:4.13.2")
}
