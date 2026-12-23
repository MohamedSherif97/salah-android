plugins {
    id("com.android.application") version "8.5.2"
}

android {
    namespace = "com.mohamed.salah"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.mohamed.salah"
        minSdk = 24
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }

    // The project is flat on purpose: every folder Gradle needs is remapped to
    // a single directory, so the whole thing is easy to read and to upload.
    sourceSets["main"].manifest.srcFile("AndroidManifest.xml")
    sourceSets["main"].java.srcDirs("src")
    sourceSets["main"].assets.srcDirs("src")

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }
}
