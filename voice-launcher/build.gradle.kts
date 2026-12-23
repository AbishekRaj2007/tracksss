import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

// The signing key stays outside the repo. Without it everything still builds, but the release app is unsigned.
val signingFolder = File(providers.systemProperty("user.home").get(), ".tracksss-signing")
val signingText = providers.fileContents(layout.file(provider { signingFolder.resolve("signing.properties") })).asText

android {
    namespace = "app.tracksss.voice"
    compileSdk {
        version =
            release(libs.versions.compileSdk.get().toInt()) {
                minorApiLevel = libs.versions.compileSdkMinor.get().toInt()
            }
    }

    defaultConfig {
        applicationId = "app.tracksss.voice"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = 1
        versionName = "0.1.0"
    }

    signingConfigs {
        signingText.orNull?.let { text ->
            val key = Properties().apply { load(text.reader()) }
            create("release") {
                storeFile = signingFolder.resolve(key.getProperty("storeFile"))
                storePassword = key.getProperty("password")
                keyAlias = key.getProperty("keyAlias")
                keyPassword = key.getProperty("password")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
        }
    }
}
