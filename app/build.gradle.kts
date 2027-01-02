import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

// The key lives outside the project (see README, "Signing"). Without it a release build is unsigned.
val signingFile = File(
    providers.gradleProperty("seenly.signing").orNull
        ?: "${System.getProperty("user.home")}/Seenly-signing/signing.properties",
)

// Following what other apps play needs notification access, and Play Protect blocks a downloaded app
// that can ask for it. So it is only built in with -Pseenly.tracking=true (see README, "Tracking").
val tracking = providers.gradleProperty("seenly.tracking").orNull == "true"

android {
    namespace = "com.seenly.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.seenly.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 13
        versionName = "1.7.4"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables { useSupportLibrary = true }
        // The account server. Empty until it is online; the Account page is then left out.
        buildConfigField("String", "CLOUD_URL", "\"${providers.gradleProperty("seenly.cloud").orNull.orEmpty()}\"")
        buildConfigField("boolean", "TRACKING", "$tracking")
    }

    signingConfigs {
        if (signingFile.isFile) {
            val signing = Properties().apply { signingFile.inputStream().use(::load) }
            create("release") {
                storeFile = signingFile.resolveSibling(signing.getProperty("storeFile"))
                keyAlias = signing.getProperty("keyAlias")
                storePassword = signing.getProperty("password")
                keyPassword = signing.getProperty("password")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    bundle {
        language {
            // Bundle every language. The in-app language switch must work
            // offline and without Play Core language-download calls.
            enableSplit = false
        }
    }

    packaging {
        resources.excludes += setOf(
            "/META-INF/{AL2.0,LGPL2.1}",
            "/META-INF/DEPENDENCIES",
        )
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
        }
    }

    sourceSets {
        // MigrationTestHelper reads schemas from the app assets under Robolectric.
        // Keep them debug-only so release artifacts stay clean.
        getByName("debug").assets.srcDir("$projectDir/schemas")
        if (tracking) {
            for (type in listOf("debug", "release")) getByName(type).manifest.srcFile("src/withTracking/AndroidManifest.xml")
        }
    }

    lint {
        // The app is built offline-friendly; keep lint from failing the build on
        // stylistic issues but still surface them in the report.
        abortOnError = true
        warningsAsErrors = false
        checkDependencies = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
        freeCompilerArgs.add("-Xjvm-default=all")
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    // Core AndroidX
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.compose)
    implementation(libs.lifecycle.runtime.ktx)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)

    // Compose
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)

    // Navigation
    implementation(libs.navigation.compose)

    // Persistence
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.datastore.preferences)

    // Background work
    implementation(libs.work.runtime.ktx)

    // The player for downloaded episodes
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.ui)

    // Images
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)

    // Networking
    implementation(libs.retrofit)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    // Unit tests (JVM + Robolectric)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.room.testing)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)

    // Instrumented tests (run on a device / emulator when available)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
}
