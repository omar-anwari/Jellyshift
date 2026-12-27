plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// The release workflow sets this from the tag. The code has to go up with every version or Android won't update
val releaseVersion = providers.gradleProperty("releaseVersion").getOrElse("0.1.0")
val releaseCode = releaseVersion.split(".").map { it.toIntOrNull() ?: -1 }.let { parts ->
    require(parts.size == 3 && parts.all { it in 0..99 }) { "The version has to look like 0.2.0, with every number under 100" }
    parts.fold(0) { code, part -> code * 100 + part }
}

android {
    namespace = "com.omaranwari.jellyshift"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.omaranwari.Jellyshift"
        // Android Auto only runs parked apps on Android 15 and up
        minSdk = 35
        targetSdk = 37
        versionCode = releaseCode
        versionName = releaseVersion
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources.excludes += setOf("META-INF/{AL2.0,LGPL2.1}", "META-INF/versions/9/OSGI-INF/MANIFEST.MF")
    }

    sourceSets {
        // Fakes that both the local and on-device tests use
        named("test") { kotlin.directories += "src/sharedTest/java" }
        named("androidTest") { kotlin.directories += "src/sharedTest/java" }
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            // GitHub's runners have less memory than a PC
            it.maxParallelForks = if (providers.environmentVariable("CI").isPresent) 2 else 4
            it.maxHeapSize = "2g"
        }
    }

    lint {
        warningsAsErrors = false
        abortOnError = true
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.androidx.core)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.datastore)
    // Only for asking whether the phone is connected to Android Auto
    implementation(libs.androidx.car.app)
    implementation(libs.coroutines.android)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.hls)
    implementation(libs.media3.okhttp)
    implementation(libs.media3.session)
    implementation(libs.media3.ui)
    implementation(libs.jellyfin.core)
    implementation(libs.okhttp)
    // The Jellyfin SDK needs an SLF4J provider, it logs request URLs so this one just throws everything away
    runtimeOnly(libs.slf4j.nop)
    implementation(libs.coil.compose)
    implementation(libs.coil.okhttp)

    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.serialization.json)
    testImplementation(libs.androidx.test.junit)
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.okhttp.tls)
    debugImplementation(libs.compose.ui.test.manifest)

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.coroutines.test)
    androidTestImplementation(libs.okhttp.mockwebserver)
    androidTestImplementation(libs.okhttp.tls)
}
