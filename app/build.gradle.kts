plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val youtubeEnabled = providers.gradleProperty("astralyYoutube").orNull == "true"

// Set only for an approved TIDAL application. Native requires a separate written
// license for non-SDK Media3 playback, processing and mixed queues.
val tidalApproval = providers.gradleProperty("astralyTidalApproval").orNull
val tidalClient = providers.gradleProperty("astralyTidalClientId").orNull.orEmpty()
val tidalEnabled = tidalApproval in listOf("catalog", "native") && tidalClient.matches(Regex("[A-Za-z0-9_-]{4,128}"))
val tidalNative = tidalEnabled && tidalApproval == "native"

android {
    namespace = "com.andrewdebug.astraly"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.andrewdebug.astraly"
        minSdk = 26
        targetSdk = 35
        versionCode = 9
        manifestPlaceholders["tidalMode"] = if (tidalNative) "native" else if (tidalEnabled) "catalog" else "off"
        manifestPlaceholders["tidalClient"] = if (tidalEnabled) "id-$tidalClient" else "off"
        manifestPlaceholders["tidalEnabled"] = tidalEnabled.toString()
        versionName = "0.0.4"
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
    if (tidalNative) implementation("androidx.media3:media3-exoplayer-dash:${libs.versions.media3.get()}")
    implementation(libs.media3.session)
    implementation(libs.media3.okhttp)
    implementation(libs.datastore)
    implementation(libs.work)
    implementation(libs.coroutines.android)
    implementation(libs.coroutines.guava)
    implementation(libs.serialization)
    implementation(libs.okhttp)
    implementation(libs.newpipe)
}
