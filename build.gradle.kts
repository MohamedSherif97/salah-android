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
        versionCode = 13
        versionName = "1.13"
    }

    // The project is flat on purpose: every folder Gradle needs is remapped to
    // a single directory, so the whole thing is easy to read and to upload.
    sourceSets["main"].manifest.srcFile("AndroidManifest.xml")
    sourceSets["main"].java.srcDirs("src")
    sourceSets["main"].assets.srcDirs("src")

    // The sources sit in the same folder as the assets, so keep them out of
    // the package: the app needs index.html and adhan.mp3, not its own Java.
    androidResources {
        ignoreAssetsPattern = "!.svn:!.git:!.ds_store:!*.scc:.*:!CVS:!thumbs.db:!picasa.ini:!*~:*.java"
    }

    buildFeatures {
        buildConfig = true
    }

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
