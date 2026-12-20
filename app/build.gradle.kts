import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}

val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}

fun propOrEnv(name: String, default: String = ""): String {
    return (project.findProperty(name) as? String)
        ?: localProps.getProperty(name)
        ?: System.getenv(name)
        ?: default
}

fun String.escapeForBuildConfig(): String =
    this.replace("\\", "\\\\").replace("\"", "\\\"")

val releaseKeystoreFile = propOrEnv("ELDERADIO_KEYSTORE_FILE")
val releaseKeystorePassword = propOrEnv("ELDERADIO_KEYSTORE_PASSWORD")
val releaseKeyAlias = propOrEnv("ELDERADIO_KEY_ALIAS")
val releaseKeyPassword = propOrEnv("ELDERADIO_KEY_PASSWORD")
val hasReleaseSigning = releaseKeystoreFile.isNotBlank() &&
    releaseKeystorePassword.isNotBlank() &&
    releaseKeyAlias.isNotBlank() &&
    releaseKeyPassword.isNotBlank() &&
    rootProject.file(releaseKeystoreFile).exists()

android {
    namespace = "com.elderadio.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.elderadio.app"
        minSdk = 26
        targetSdk = 35
        versionCode = propOrEnv("ELDERADIO_VERSION_CODE", "1040001").toIntOrNull() ?: 1040001
        versionName = propOrEnv("ELDERADIO_VERSION_NAME", "1.4.0-beta.1")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField(
            "String",
            "DEFAULT_DRIVE_FOLDER_ID",
            "\"${propOrEnv("ELDERADIO_DRIVE_FOLDER_ID", "").escapeForBuildConfig()}\""
        )
        buildConfigField(
            "String",
            "DEFAULT_DRIVE_API_KEY",
            "\"${propOrEnv("ELDERADIO_DRIVE_API_KEY", "").escapeForBuildConfig()}\""
        )
        buildConfigField(
            "String",
            "DEFAULT_GITHUB_REPO",
            "\"${propOrEnv("ELDERADIO_GITHUB_REPO", "maxb-git/EldeRadio").escapeForBuildConfig()}\""
        )
        buildConfigField(
            "String",
            "DEFAULT_CONTROL_CENTRE_URL",
            "\"${propOrEnv("ELDERADIO_CONTROL_CENTRE_URL", "").escapeForBuildConfig()}\""
        )
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = rootProject.file(releaseKeystoreFile)
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")

    // Jetpack Compose UI
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    // Media3 (ExoPlayer + MediaSession for reliable background audio & controls)
    val media3Version = "1.5.1"
    implementation("androidx.media3:media3-exoplayer:$media3Version")
    implementation("androidx.media3:media3-session:$media3Version")
    implementation("androidx.media3:media3-common:$media3Version")

    // Room database for library, chapters, and exact playback position
    val roomVersion = "2.6.1"
    implementation("androidx.room:room-runtime:$roomVersion")
    implementation("androidx.room:room-ktx:$roomVersion")
    ksp("androidx.room:room-compiler:$roomVersion")

    // Preferences DataStore for Caregiver Settings
    implementation("androidx.datastore:datastore-preferences:1.1.1")

    // WorkManager for daily Google Drive sync & update checks
    implementation("androidx.work:work-runtime-ktx:2.10.0")

    // Networking & JSON
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")

    // Cover art image loading
    implementation("io.coil-kt:coil-compose:2.7.0")

    // Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-guava:1.9.0")

    // Unit testing
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
}
