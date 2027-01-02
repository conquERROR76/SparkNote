import java.util.Properties

plugins {
    id("com.android.application") version "9.5.3"
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.10"
}

// Upload key for Google Play, read from the git-ignored local.properties.
// Play App Signing re-signs the APKs that users receive.
val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
val playStoreFile = localProps.getProperty("SPARKNOTE_PLAY_STORE_FILE")?.let { file(it) }?.takeIf { it.exists() }

android {
    namespace = "com.bykyo.sparknote"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.bykyo.sparknote"
        minSdk = 26
        targetSdk = 36
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = 10
        versionName = "0.7.0"
    }
    signingConfigs {
        if (playStoreFile != null) create("playUpload") {
            storeFile = playStoreFile
            storePassword = localProps.getProperty("SPARKNOTE_PLAY_STORE_PASSWORD")
            keyAlias = localProps.getProperty("SPARKNOTE_PLAY_KEY_ALIAS")
            keyPassword = localProps.getProperty("SPARKNOTE_PLAY_KEY_PASSWORD")
        }
    }
    // github: APK published on GitHub Releases (benchmark build type, unchanged signature).
    // playStore: signed AAB for Google Play (bundlePlayStoreRelease).
    // The key is set on the flavor so that the benchmark build type keeps its own signature.
    flavorDimensions += "distribution"
    productFlavors {
        create("github") {
            dimension = "distribution"
            isDefault = true
        }
        create("playStore") {
            dimension = "distribution"
            signingConfig = signingConfigs.findByName("playUpload")
        }
    }
    buildTypes {
        getByName("debug") { applicationIdSuffix = ".dev" }
        getByName("release") {
            isDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "benchmark.pro")
        }
        create("benchmark") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "benchmark.pro")
            matchingFallbacks += "release"
        }
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
dependencies {
    implementation("com.google.android.gms:play-services-auth:22.0.0")
    implementation(platform("androidx.compose:compose-bom:2026.02.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    implementation("androidx.activity:activity-compose:1.8.0")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("com.google.android.gms:play-services-mlkit-text-recognition:19.0.2")
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
    implementation("com.google.zxing:core:3.5.3")
    implementation("de.sciss:jump3r:1.0.5")
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test:runner:1.5.2")
    testImplementation("junit:junit:4.13.2")
}