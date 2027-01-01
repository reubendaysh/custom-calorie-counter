plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val signingPassword: String? = System.getenv("SIGNING_PASSWORD")?.takeIf { it.isNotBlank() }
// Each GitHub build gets a higher number, so the phone sees it as an update.
val build = System.getenv("GITHUB_RUN_NUMBER")?.toInt() ?: 1

android {
    namespace = "com.reubendaysh.caloriecounter"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.reubendaysh.caloriecounter"
        minSdk = 29
        targetSdk = 35
        versionCode = build
        versionName = "0.$build"
    }
    signingConfigs {
        create("release") {
            if (signingPassword != null) {
                storeFile = rootProject.file("signing/app.p12")
                storeType = "PKCS12"
                storePassword = signingPassword
                keyAlias = "app"
                keyPassword = signingPassword
            }
        }
    }
    buildTypes {
        release {
            if (signingPassword != null) signingConfig = signingConfigs.getByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    // Google's barcode scanner screen. It needs no camera permission.
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
}
