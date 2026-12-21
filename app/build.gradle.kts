import java.net.URI

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.example.weather_app"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.weather_app"
        minSdk = 30
        targetSdk = 37
        versionCode = 3
        versionName = "1.0.2"
        val adviceUrl = providers.gradleProperty("ADVICE_API_URL")
            .orElse("http://127.0.0.1:8787/api/v1/advice").get()
        buildConfigField("String", "ADVICE_API_URL", "\"${adviceUrl.replace("\\", "\\\\").replace("\"", "\\\"")}\"")
        val imageServiceUrl = providers.gradleProperty("IMAGE_SERVICE_URL")
            .orElse("").get().trim().trimEnd('/')
        if (imageServiceUrl.isNotEmpty()) {
            val uri = URI(imageServiceUrl)
            require(
                uri.scheme == "https" && !uri.host.isNullOrBlank() &&
                    uri.rawUserInfo == null && uri.rawPath.isNullOrEmpty() &&
                    uri.rawQuery == null && uri.rawFragment == null &&
                    (uri.port == -1 || uri.port in 1..65535)
            ) { "IMAGE_SERVICE_URL must be a root HTTPS address" }
        }
        buildConfigField("String", "IMAGE_SERVICE_URL", "\"$imageServiceUrl\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            optimization {
                enable = false
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
