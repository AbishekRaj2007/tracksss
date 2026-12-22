import com.android.build.api.artifact.SingleArtifact

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "app.tracksss"
    compileSdk {
        version =
            release(libs.versions.compileSdk.get().toInt()) {
                minorApiLevel = libs.versions.compileSdkMinor.get().toInt()
            }
    }

    defaultConfig {
        applicationId = "app.tracksss"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = 1
        versionName = "0.1.0"
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        warningsAsErrors = true
        abortOnError = true
        // New releases shouldn't break the build; versions are updated on purpose.
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion", "OldTargetApi")
    }
}

dependencies {
    implementation(project(":core"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.androidx.activity.compose)
}

/** Fails if the final manifest, including everything libraries add, could send data off the phone. */
abstract class CheckManifestPrivacy : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val manifest: RegularFileProperty

    @TaskAction
    fun check() {
        val text = manifest.get().asFile.readText()
        val problems =
            buildList {
                if ("\"android.permission.INTERNET\"" in text) add("requests the INTERNET permission")
                if ("android:allowBackup=\"false\"" !in text) add("does not turn off Android backup")
            }
        if (problems.isNotEmpty()) throw GradleException("The merged manifest ${problems.joinToString(" and ")}.")
    }
}

androidComponents {
    onVariants { variant ->
        val name = variant.name.replaceFirstChar { it.uppercase() }
        val privacyCheck =
            tasks.register<CheckManifestPrivacy>("check${name}ManifestPrivacy") {
                group = "verification"
                description = "Checks that the ${variant.name} app cannot use the internet or cloud backup."
                manifest = variant.artifacts.get(SingleArtifact.MERGED_MANIFEST)
            }
        tasks.named("check") { dependsOn(privacyCheck) }
        // Also part of `./gradlew test`, so it can't be skipped by accident.
        tasks.matching { it.name == "test" }.configureEach { dependsOn(privacyCheck) }
    }
}
