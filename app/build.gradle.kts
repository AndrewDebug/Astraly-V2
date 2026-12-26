plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val youtubeEnabled = providers.gradleProperty("astralyYoutube").orNull == "true"

android {
    namespace = "com.andrewdebug.astraly"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.andrewdebug.astraly"
        minSdk = 26
        targetSdk = 35
        versionCode = 26
        versionName = "0.0.6"
    }

    // User APKs use a non-debuggable release variant. Local builds and
    // pull requests never need access to the distribution key.
    if (providers.environmentVariable("ASTRALY_SIGNING").orNull == "true") {
        fun required(name: String) = providers.environmentVariable(name).orNull
            ?.takeIf { it.isNotBlank() } ?: error("Missing signing setting: $name")

        val persistent = signingConfigs.create("astraly") {
            storeFile = file(required("ASTRALY_KEYSTORE_PATH")).also {
                check(it.isFile && it.length() > 0) { "Missing Astraly keystore" }
            }
            storePassword = required("ASTRALY_KEYSTORE_PASSWORD")
            keyAlias = required("ASTRALY_KEY_ALIAS")
            keyPassword = required("ASTRALY_KEY_PASSWORD")
            enableV2Signing = true
        }
        buildTypes.getByName("release") {
            signingConfig = persistent
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }
    buildFeatures { compose = true }
    sourceSets.getByName("main").java.srcDir(if (youtubeEnabled) "src/youtubeOn/java" else "src/youtubeOff/java")
    packaging.resources.excludes += setOf("META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*")
}

kotlin { jvmToolchain(17) }

dependencies {
    if (youtubeEnabled) implementation("com.google.android.gms:play-services-auth:21.3.0")
    coreLibraryDesugaring(libs.desugar)
    implementation(libs.core)
    implementation(libs.annotation)
    implementation(libs.activity)
    implementation(libs.lifecycle.runtime)
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.navigation)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.icons)
    implementation(libs.coil)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.session)
    // Public compatibility transport for repeat and shuffle on legacy sessions.
    implementation("androidx.media:media:1.7.0")
    implementation(libs.media3.okhttp)
    implementation(libs.datastore)
    implementation(libs.work)
    implementation(libs.coroutines.android)
    implementation(libs.coroutines.guava)
    implementation(libs.serialization)
    implementation(libs.okhttp)
    implementation(libs.newpipe)
}
