import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Release signing comes from keystore.properties locally, or from environment variables in CI.
val keystoreProps =
    Properties().apply {
        val f = rootProject.file("keystore.properties")
        if (f.exists()) f.inputStream().use { load(it) }
    }

fun signingValue(key: String): String? = keystoreProps.getProperty(key) ?: System.getenv("FOLIO_${key.uppercase()}")

android {
    namespace = "io.github.nitesh000.folio"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    // Same NDK as :llama, so release builds can strip native debug symbols.
    ndkVersion = "29.0.14206865"

    defaultConfig {
        applicationId = "io.github.nitesh000.folio"
        minSdk = 28
        targetSdk = 36
        versionCode = (System.getenv("FOLIO_VERSION_CODE") ?: "1").toInt()
        versionName = System.getenv("FOLIO_VERSION_NAME") ?: "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk { abiFilters += ABIS }
    }

    // Release builds for GitHub also come as one APK per processor type, each a few MB smaller than the
    // universal one (Play builds its own from the bundle). All share one version code, so any of them
    // updates any earlier Folio and a phone can move between them. Off by default so other builds keep a
    // single app-<type>.apk.
    splits {
        abi {
            isEnable = providers.environmentVariable("FOLIO_ABI_SPLITS").orNull == "true"
            reset()
            include(*ABIS.toTypedArray())
            isUniversalApk = true
        }
    }

    signingConfigs {
        create("release") {
            val store = signingValue("store_file")
            if (store != null) {
                storeFile = rootProject.file(store)
                storePassword = signingValue("store_password")
                keyAlias = signingValue("key_alias")
                keyPassword = signingValue("key_password")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            val release = signingConfigs.getByName("release")
            signingConfig = if (release.storeFile != null) release else signingConfigs.getByName("debug")
        }
        debug {
            applicationIdSuffix = ".debug"
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        // Readium's enums touch android.graphics at load time; stubs returning defaults are enough here.
        unitTests.isReturnDefaultValues = true
    }

    packaging {
        resources.excludes += listOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/*.kotlin_module")
        jniLibs.useLegacyPackaging = false
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = true
        warningsAsErrors = false
        disable += listOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion")
    }
}

dependencies {
    coreLibraryDesugaring(libs.desugar)
    implementation(project(":llama"))
    implementation(libs.codex.core)
    implementation(libs.codex.epub)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.icons)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.activity.compose)
    implementation(libs.appcompat)
    implementation(libs.core.ktx)
    implementation(libs.core.splashscreen)
    implementation(libs.fragment.ktx)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.navigation.compose)
    implementation(libs.work.runtime)
    // Gemini Nano through Android AICore, on phones that have it. No model in the APK.
    implementation(libs.mlkit.genai.prompt)
    implementation(libs.profileinstaller)

    implementation(libs.readium.shared)
    implementation(libs.readium.streamer)
    implementation(libs.readium.navigator)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.uiautomator)
}

/**
 * Processor types Folio ships for: 64-bit ARM (nearly every phone since 2017) and 64-bit x86 (emulators,
 * Chromebooks). 32-bit phones can't hold a Codex model in memory, so they get no build.
 */
val ABIS: List<String> get() = listOf("arm64-v8a", "x86_64")
