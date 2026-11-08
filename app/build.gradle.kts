import java.io.File
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

fun resolveMapboxToken(): String {
    val envFile = File("C:/Users/aadel/.env")
    if (envFile.exists()) {
        val lines = envFile.readLines()
        for (key in listOf("MAPBOX_TOKEN_PK=", "MAPBOX_PUBLIC_TOKEN=", "MAPBOX_TOKEN=")) {
            for (line in lines) {
                val trimmed = line.trim()
                if (trimmed.startsWith(key)) {
                    return trimmed
                        .substringAfter(key)
                        .trim()
                        .removeSurrounding("\"")
                        .removeSurrounding("'")
                }
            }
        }
    }
    val localProps = File(rootDir, "local.properties")
    if (localProps.exists()) {
        val props = Properties().apply { load(localProps.inputStream()) }
        props.getProperty("MAPBOX_TOKEN_PK")?.let { return it }
        props.getProperty("MAPBOX_TOKEN")?.let { return it }
    }
    return System.getenv("MAPBOX_TOKEN_PK") ?: System.getenv("MAPBOX_TOKEN") ?: ""
}

val mapboxToken = resolveMapboxToken()

android {
    namespace = "com.fogofwar.explorer"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.fogofwar.explorer"
        minSdk = 34
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        resValue("string", "mapbox_access_token", mapboxToken)
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("debug")
        }
        debug {
            applicationIdSuffix = ""
            isDebuggable = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
        jniLibs {
            useLegacyPackaging = false
        }
    }
}

ksp {
    arg("room.generateKotlin", "true")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)

    // Mapbox Maps SDK v11 (Compose) & Spatial Indexing
    implementation(libs.mapbox.maps.android)
    implementation(libs.mapbox.maps.compose)
    implementation(libs.uber.h3)

    // Room Database
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // Play Services Location
    implementation(libs.play.services.location)
    implementation(libs.google.gson)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
