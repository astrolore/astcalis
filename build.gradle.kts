plugins {
    id("com.android.application") version "8.7.3"
    id("org.jetbrains.kotlin.android") version "2.0.21"
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21"
}
android {
    namespace = "com.astcalis"
    compileSdk = 35
    defaultConfig { applicationId = "com.astcalis"; minSdk = 26; targetSdk = 35; versionCode = 30; versionName = "1.24" }
    signingConfigs { create("release") {
        storeFile = file("release.p12"); storeType = "PKCS12"; keyAlias = "astcalis"
        storePassword = System.getenv("KEYSTORE_PASSWORD"); keyPassword = System.getenv("KEYSTORE_PASSWORD")
    } }
    buildTypes { getByName("release") { signingConfig = signingConfigs.getByName("release"); isMinifyEnabled = false } }
    lint { checkReleaseBuilds = false }
    buildFeatures { compose = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
kotlin { jvmToolchain(17) }
dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("app.rive:rive-android:9.6.5")
    implementation("androidx.core:core:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
}
