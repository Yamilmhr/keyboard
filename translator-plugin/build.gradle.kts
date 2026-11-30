plugins { id("com.android.application") }
android {
    namespace = "org.heliboard.plugin.translator"
    compileSdk = 37
    defaultConfig { applicationId = "org.heliboard.plugin.translator"; minSdk = 21; targetSdk = 37; versionCode = 1; versionName = "1.0" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
dependencies {
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.mlkit:translate:17.0.3")
}
