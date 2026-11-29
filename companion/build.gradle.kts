import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

val oauthClientId: String = (project.findProperty("meghOAuthClientId") as String?) ?: ""

android {
    signingConfigs {
        // docs/ACCESS.md: release key from local.properties, kept out of the repo.
        create("release") {
            val props = Properties()
            rootProject.file("local.properties").takeIf { it.isFile }?.inputStream()?.use { props.load(it) }
            val keystore = props.getProperty("megh.keystore")
            if (keystore != null) {
                storeFile = file(keystore)
                storePassword = props.getProperty("megh.keystore.password")
                keyAlias = props.getProperty("megh.key.alias")
                keyPassword = props.getProperty("megh.key.password")
            } else {
                // No key configured: release builds for testing on your own devices.
                initWith(getByName("debug"))
            }
        }
    }
    namespace = "dev.megh.companion"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.megh.companion"
        minSdk = 28
        targetSdk = 34
        versionCode = 1
        versionName = "0.1.0-m1"
        buildConfigField("String", "OAUTH_CLIENT_ID", "\"$oauthClientId\"")
        // Required by AppAuth's manifest (RedirectUriReceiverActivity); must match
        // the scheme of AuthManager.REDIRECT_URI.
        manifestPlaceholders["appAuthRedirectScheme"] = "dev.megh.companion"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("release")
        }
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(project(":core"))
    implementation(libs.appauth)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
}
