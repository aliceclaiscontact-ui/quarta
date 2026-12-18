plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val cloudinaryCloudName = providers.gradleProperty("CLOUDINARY_CLOUD_NAME")
    .orElse(providers.environmentVariable("CLOUDINARY_CLOUD_NAME"))
    .map { it.trim() }
    .filter { it.isNotEmpty() }
    .getOrElse("zh45brf2")
val cloudinaryUploadPreset = providers.gradleProperty("CLOUDINARY_UPLOAD_PRESET")
    .orElse(providers.environmentVariable("CLOUDINARY_UPLOAD_PRESET"))
    .getOrElse("quartamedia")

android {
    namespace = "com.quarta.app"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.quarta.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
        buildConfigField("String", "CLOUDINARY_CLOUD_NAME", "\"$cloudinaryCloudName\"")
        buildConfigField("String", "CLOUDINARY_UPLOAD_PRESET", "\"$cloudinaryUploadPreset\"")
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-database")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
}

// Firebase Android configuration is supplied locally as app/google-services.json.
// Keep CI compilation possible before the project owner adds that private project file.
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}
