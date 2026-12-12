plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "io.github.suqi8.coui.kmp.ui"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    buildFeatures {
        compose = true
    }

    lint {
        abortOnError = false
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    api(libs.androidx.compose.ui)
    api(libs.androidx.compose.ui.graphics)
    api("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3:1.5.0-alpha15")
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation("androidx.navigationevent:navigationevent-compose:1.0.2")
    implementation("com.google.android.material:material:1.13.0")
}
