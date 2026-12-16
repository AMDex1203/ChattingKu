plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.gms.google-services")
}
android {
    namespace = "com.chattingku"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.chattingku"
        minSdk = 24
        targetSdk = 35
        val build = System.getenv("GITHUB_RUN_NUMBER") ?: "1"
        versionCode = build.toInt()
        versionName = "1.0.$build"
        // Saklar mode debug: variabel lingkungan ENABLE_LOG_DEBUG, atau -P / gradle.properties (bawaan false)
        val logDebug = (System.getenv("ENABLE_LOG_DEBUG") ?: project.findProperty("ENABLE_LOG_DEBUG")?.toString() ?: "false")
            .trim().toBoolean()
        buildConfigField("boolean", "ENABLE_LOG_DEBUG", logDebug.toString())
        buildConfigField("String", "REPO", "\"${System.getenv("GITHUB_REPOSITORY") ?: ""}\"")
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    val keyPass = System.getenv("KEYSTORE_PASSWORD")
    if (!keyPass.isNullOrEmpty()) {
        signingConfigs.create("release") {
            storeFile = file("release.p12")
            storeType = "pkcs12"
            storePassword = keyPass
            keyAlias = "chattingku"
            keyPassword = keyPass
        }
        buildTypes.getByName("release") { signingConfig = signingConfigs.getByName("release") }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.media3:media3-transformer:1.5.1")
    implementation("androidx.media3:media3-effect:1.5.1")
    implementation("androidx.media3:media3-common:1.5.1")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")
    implementation("com.google.firebase:firebase-messaging")
}
