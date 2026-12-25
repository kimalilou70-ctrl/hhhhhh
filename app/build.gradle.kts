plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "dz.rythme4x4"
    compileSdk = 35
    defaultConfig { applicationId = "dz.rythme4x4"; minSdk = 26; targetSdk = 35; versionCode = 3; versionName = "1.2" }
    signingConfigs { getByName("debug") { storeFile = file("app.keystore"); storePassword = "rythme4x4"; keyAlias = "app"; keyPassword = "rythme4x4" } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
