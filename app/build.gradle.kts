import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}

val rawApiId = localProperties.getProperty("TELEGRAM_API_ID")?.trim()?.takeIf { it.isNotEmpty() }
    ?: System.getenv("TELEGRAM_API_ID")?.trim()
val rawApiHash = localProperties.getProperty("TELEGRAM_API_HASH")?.trim()?.takeIf { it.isNotEmpty() }
    ?: System.getenv("TELEGRAM_API_HASH")?.trim()

val telegramApiId: Int = rawApiId?.toIntOrNull()?.takeIf { it > 0 } ?: 0
val hasRealApiHash: Boolean = !rawApiHash.isNullOrBlank() &&
    rawApiHash != "your_api_hash_here" &&
    rawApiHash != "debug_dummy_hash"
val telegramApiHash: String = if (hasRealApiHash) rawApiHash!! else "debug_dummy_hash"
val missingReleaseCredentials: Boolean = telegramApiId <= 0 || !hasRealApiHash

android {
    namespace = "com.tgspamshield"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.tgspamshield"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField("int", "TELEGRAM_API_ID", "$telegramApiId")
        buildConfigField(
            "String",
            "TELEGRAM_API_HASH",
            "\"${telegramApiHash.replace("\\", "\\\\").replace("\"", "\\\"")}\""
        )
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.systemProperty(
                    "robolectric.dependency.repo.url",
                    "https://maven-central.storage-download.googleapis.com/maven2/"
                )
                it.systemProperty("robolectric.dependency.repo.id", "mavenCentralMirror")
            }
        }
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

tasks.matching { it.name.contains("Release") }.configureEach {
    doFirst {
        if (missingReleaseCredentials) {
            throw GradleException(
                "Missing valid TELEGRAM_API_ID and TELEGRAM_API_HASH for release build. " +
                    "Set real values in local.properties or TELEGRAM_API_ID / TELEGRAM_API_HASH environment variables."
            )
        }
    }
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
    implementation(libs.androidx.compose.material3)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.datastore.preferences)

    testImplementation(libs.junit)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core.ktx)

    val localTdLibAars = fileTree("libs") { include("*.aar") }
    if (!localTdLibAars.isEmpty) {
        implementation(localTdLibAars)
    } else {
        implementation(libs.tdlib)
    }
}
