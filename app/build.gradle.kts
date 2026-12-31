plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "com.example.cast"
    compileSdk = 34
    defaultConfig { applicationId = "com.example.cast"; minSdk = 21; targetSdk = 34; versionCode = System.getenv("GITHUB_RUN_NUMBER")?.toInt()?.plus(10) ?: 4; versionName = "0.4"
        buildConfigField("String", "REPO", "\"${System.getenv("GITHUB_REPOSITORY") ?: ""}\"") }
    buildFeatures { buildConfig = true }
    val pass = System.getenv("KEYSTORE_PASSWORD")
    if (!pass.isNullOrEmpty()) signingConfigs.getByName("debug") {
        storeFile = rootProject.file("release.p12"); storeType = "pkcs12"
        storePassword = pass; keyAlias = "cast"; keyPassword = pass
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("androidx.activity:activity-ktx:1.9.2")
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")
    implementation("org.nanohttpd:nanohttpd:2.3.1")
}
