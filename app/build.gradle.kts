import com.android.build.api.artifact.SingleArtifact
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

room {
    schemaDirectory("$projectDir/schemas")
}

// The signing key stays outside the repo. Without it everything still builds, but the release app is unsigned.
val signingFolder = File(providers.systemProperty("user.home").get(), ".tracksss-signing")
val signingText = providers.fileContents(layout.file(provider { signingFolder.resolve("signing.properties") })).asText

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

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            val schemas = layout.projectDirectory.dir("schemas")
            it.inputs.dir(schemas).withPathSensitivity(PathSensitivity.RELATIVE)
            it.systemProperty("schemas", schemas.asFile.path)
        }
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
    implementation(libs.androidx.datastore)
    implementation(libs.androidx.work)
    implementation(libs.coroutines.android)
    implementation(libs.room.ktx)
    implementation(libs.room.runtime)
    ksp(libs.room.compiler)

    testImplementation(libs.androidx.test.core)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.junit4)
    testImplementation(libs.kotlin.test.junit4)
    testImplementation(libs.robolectric)
}

/** Local sync uses TLS. Keep cleartext and Android cloud backup disabled in the merged manifest. */
abstract class CheckManifestPrivacy : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val manifest: RegularFileProperty

    @TaskAction
    fun check() {
        val text = manifest.get().asFile.readText()
        val problems =
            buildList {
                if ("android:usesCleartextTraffic=\"false\"" !in text) add("does not turn off cleartext traffic")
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
                description = "Checks that the ${variant.name} app disables cleartext traffic and cloud backup."
                manifest = variant.artifacts.get(SingleArtifact.MERGED_MANIFEST)
            }
        tasks.named("check") { dependsOn(privacyCheck) }
        // Also part of `./gradlew test`, so it can't be skipped by accident.
        tasks.matching { it.name == "test" }.configureEach { dependsOn(privacyCheck) }
    }
}
