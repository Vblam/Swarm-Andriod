plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val updateRepo: String = (project.findProperty("SWARM_UPDATE_REPO") as? String)
    ?.takeIf { it.isNotBlank() }
    ?: "Vblam/Swarm-Android"

android {
    namespace = "com.swarm.browser"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.swarm.browser"
        minSdk = 26
        targetSdk = 34
        versionCode = 5
        versionName = "0.3.0"

        buildConfigField("String", "UPDATE_REPO", "\"$updateRepo\"")
    }

    buildFeatures {
        buildConfig = true
    }

    signingConfigs {
        create("swarm") {
            storeFile = file("swarm.keystore")
            storePassword = "swarmjuicer"
            keyAlias = "swarm"
            keyPassword = "swarmjuicer"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("swarm")
        }
        debug {
            isDebuggable = true
            signingConfig = signingConfigs.getByName("swarm")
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
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.webkit:webkit:1.11.0")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
}
