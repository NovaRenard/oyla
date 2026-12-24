import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

fun configuredUrl(name: String, fallback: String): String =
    providers.gradleProperty(name).orNull
        ?: localProperties.getProperty(name)
        ?: fallback

android {
    namespace = "kz.oyla.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "kz.oyla.app"
        minSdk = 28
        targetSdk = 36
        versionCode = 11
        versionName = "2.5.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Release key lives outside git (.signing/, passwords in local.properties).
    val releaseStoreFile = localProperties.getProperty("OYLA_RELEASE_STORE_FILE")
    signingConfigs {
        if (releaseStoreFile != null) create("release") {
            storeFile = rootProject.file(releaseStoreFile)
            storePassword = localProperties.getProperty("OYLA_RELEASE_STORE_PASSWORD")
            keyAlias = localProperties.getProperty("OYLA_RELEASE_KEY_ALIAS")
            keyPassword = localProperties.getProperty("OYLA_RELEASE_KEY_PASSWORD")
        }
    }

    buildTypes {
        debug {
            // Installs next to the release build on the test tablet.
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            buildConfigField(
                "String",
                "API_BASE_URL",
                "\"${configuredUrl("OYLA_API_BASE_URL", "http://localhost:8080")}\""
            )
            buildConfigField(
                "String",
                "WS_BASE_URL",
                "\"${configuredUrl("OYLA_WS_BASE_URL", "ws://localhost:8080")}\""
            )
            // Empty: a debug build does not look for updates.
            buildConfigField("String", "UPDATE_URL", "\"${configuredUrl("OYLA_UPDATE_URL", "")}\"")
        }
        release {
            if (releaseStoreFile != null) signingConfig = signingConfigs.getByName("release")
            buildConfigField("String", "API_BASE_URL", "\"https://oyla.saadsarbas.com\"")
            buildConfigField("String", "WS_BASE_URL", "\"wss://oyla.saadsarbas.com\"")
            buildConfigField("String", "UPDATE_URL", "\"https://oyla.saadsarbas.com/download/oyla.json\"")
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
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.coil.compose)
    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.client.websockets)
    implementation(libs.ktor.serialization.kotlinx.json)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
