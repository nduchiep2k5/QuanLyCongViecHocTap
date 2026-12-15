plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.ksp)
    id("com.google.gms.google-services")
}

android {
    namespace = "com.example.quanlycongviechoctap"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.quanlycongviechoctap"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "AI_BASE_URL", "\"https://api.example.invalid\"")
        buildConfigField("String", "AUTH_EMULATOR_HOST", "\"\"")
        buildConfigField("int", "AUTH_EMULATOR_PORT", "9099")
    }

    buildFeatures { buildConfig = true }

    buildTypes {
        debug {
            val aiBaseUrl = providers.gradleProperty("aiBaseUrl")
                .orElse("http://127.0.0.1:8000")
                .get()
            buildConfigField(
                "String",
                "AI_BASE_URL",
                "\"${aiBaseUrl.replace("\\", "\\\\").replace("\"", "\\\"")}\""
            )
            val authEmulatorHost = providers.gradleProperty("firebaseAuthEmulatorHost")
                .orElse("")
                .get()
            buildConfigField(
                "String",
                "AUTH_EMULATOR_HOST",
                "\"${authEmulatorHost.replace("\\", "\\\\").replace("\"", "\\\"")}\""
            )
            val authEmulatorPort = providers.gradleProperty("firebaseAuthEmulatorPort")
                .orElse("9099")
                .get()
                .toInt()
            buildConfigField("int", "AUTH_EMULATOR_PORT", authEmulatorPort.toString())
            manifestPlaceholders["usesCleartextTraffic"] = "true"
        }
        release {
            val releaseAiBaseUrl = providers.gradleProperty("releaseAiBaseUrl")
                .orElse("https://api.example.invalid")
                .get()
            require(releaseAiBaseUrl.startsWith("https://", ignoreCase = true)) {
                "releaseAiBaseUrl must use HTTPS"
            }
            buildConfigField(
                "String",
                "AI_BASE_URL",
                "\"${releaseAiBaseUrl.replace("\\", "\\\\").replace("\"", "\\\"")}\""
            )
            manifestPlaceholders["usesCleartextTraffic"] = "false"
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.material)
    implementation("androidx.work:work-runtime-ktx:2.12.0")

    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.messaging)

    ksp(libs.androidx.room.compiler)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation("androidx.work:work-testing:2.12.0")
}
