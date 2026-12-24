import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

val oauthClientId: String = (project.findProperty("meghOAuthClientId") as String?) ?: ""

// The web client behind Megh's sign-in page (site/link.html). The TV swaps
// the page's code for tokens itself, so it needs the secret; forks bring
// their own, so both live in local.properties rather than the repo.
val localProps = Properties().apply {
    rootProject.file("local.properties").takeIf { it.isFile }?.inputStream()?.use { load(it) }
}
val webClientId: String = localProps.getProperty("megh.webClientId") ?: ""
val webClientSecret: String = localProps.getProperty("megh.webClientSecret") ?: ""
// TMDb API Read Access Token for posters and details; without one, Megh shows Drive's own names.
val tmdbToken: String = localProps.getProperty("megh.tmdbToken") ?: ""

// Keep a side-by-side device test out of tv-install.ps1's normal upgrade path.
val browseTestApp = providers.gradleProperty("browseTestApp").orNull?.toBooleanStrict() ?: false
if (browseTestApp) layout.buildDirectory.set(file("build/preview"))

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
    namespace = "dev.megh.tv"
    // 36: required by libmpv-android's AAR metadata.
    compileSdk = 36

    defaultConfig {
        applicationId = providers.gradleProperty("meghApplicationId").orNull ?: "dev.megh.cinema"
        // 25 = Fire OS 6 (Fire TV Stick 4K 2018 and similar). libmpv needs 26:
        // the manifest overrides its minSdk and MpvEngine.isSupported gates it.
        minSdk = 25
        targetSdk = 34
        // Raise on every build given to others: Fire TV only re-reads the icon when it changes.
        versionCode = providers.gradleProperty("meghVersionCode").orNull?.toInt() ?: 19
        manifestPlaceholders["meghLabel"] = if (browseTestApp) "Megh Preview" else "@string/app_name"
        if (browseTestApp) {
            applicationIdSuffix = ".browsetest"
        }
        versionName = "0.1.0-m2"
        buildConfigField("String", "OAUTH_CLIENT_ID", "\"$oauthClientId\"")
        buildConfigField("String", "WEB_CLIENT_ID", "\"$webClientId\"")
        buildConfigField("String", "WEB_CLIENT_SECRET", "\"$webClientSecret\"")
        buildConfigField("String", "TMDB_TOKEN", "\"$tmdbToken\"")
        // The sign-in page and the relay it hands the code over by; forks host their own page.
        val linkUrl = project.findProperty("meghLinkUrl") ?: "https://sh0013.github.io/megh/link"
        buildConfigField("String", "LINK_URL", "\"$linkUrl\"")
        // Google sends the code back here; site/link.html uses the same address.
        buildConfigField("String", "LINK_REDIRECT", "\"$linkUrl.html\"")
        buildConfigField("String", "RELAY_URL", "\"${project.findProperty("meghRelayUrl") ?: "https://ntfy.sh"}\"")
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

    testOptions.unitTests {
        isIncludeAndroidResources = true
        all { it.systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2") }
    }

    // libmpv + FFmpeg are ~35 MB of native code per ABI: one APK per ABI
    // instead of a 140 MB universal APK. Fire TV sticks are armeabi-v7a;
    // x86_64 is for the emulator.
    splits {
        abi {
            isEnable = true
            reset()
            include("armeabi-v7a", "arm64-v8a", "x86_64")
            isUniversalApk = false
        }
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
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.ui)
    implementation(libs.media3.datasource.okhttp)
    implementation(libs.media3.ffmpeg.decoder)
    implementation(libs.libmpv)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.tv.material)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.coil.compose)
    implementation(libs.zxing.core)
    implementation(libs.okhttp)
    implementation(libs.security.crypto)
    implementation(libs.nanohttpd)
    implementation(libs.coil)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    testImplementation("org.robolectric:robolectric:4.15.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
