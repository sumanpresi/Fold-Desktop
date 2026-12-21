plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}

val releaseKeystorePath: String? = System.getenv("FOLDDESK_KEYSTORE_PATH")
val releaseKeystorePassword: String? = System.getenv("FOLDDESK_KEYSTORE_PASSWORD")
val releaseKeyAlias: String? = System.getenv("FOLDDESK_KEY_ALIAS")
val releaseKeyPassword: String? = System.getenv("FOLDDESK_KEY_PASSWORD")
val hasReleaseSigning: Boolean = !releaseKeystorePath.isNullOrBlank() &&
    file(releaseKeystorePath).exists() &&
    !releaseKeystorePassword.isNullOrBlank() &&
    !releaseKeyAlias.isNullOrBlank() &&
    !releaseKeyPassword.isNullOrBlank()
val hasLocalDebugKey: Boolean = file("local-debug.jks").exists()

android {
    namespace = "com.folddesk.os"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.folddesk.os"
        minSdk = 29
        targetSdk = 35
        // CI passes its run number so every APK is a newer version than the last.
        versionCode = (System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 0) + 100
        versionName = "1.23.0"
        buildConfigField("String", "BUILD_LABEL", "\"build ${System.getenv("GITHUB_RUN_NUMBER") ?: "local"}\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        // Optional personal debug key, never committed (*.jks is git-ignored): put your own keystore at
        // app/local-debug.jks so your debug APKs install over each other. Without it Gradle uses this machine's
        // standard Android debug key. The old shared key (app/folddesk-shared-debug.jks, public password) was
        // removed in v1.22.1 because anyone could sign a fake update with it.
        if (hasLocalDebugKey) {
            create("localDebug") {
                storeFile = file("local-debug.jks")
                storePassword = System.getenv("FOLDDESK_DEBUG_KEYSTORE_PASSWORD") ?: "android"
                keyAlias = System.getenv("FOLDDESK_DEBUG_KEY_ALIAS") ?: "androiddebugkey"
                keyPassword = System.getenv("FOLDDESK_DEBUG_KEY_PASSWORD") ?: "android"
            }
        }
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(releaseKeystorePath!!)
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            versionNameSuffix = "-debug"
            if (hasLocalDebugKey) signingConfig = signingConfigs.getByName("localDebug")
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Public releases are signed only with the private key from CI secrets (v1.20.1+). Without secrets the
            // release APK is unsigned and CI does not publish it.
            signingConfig = if (hasReleaseSigning) signingConfigs.getByName("release") else null
        }
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.testLogging {
                    events("failed")
                    exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
                    showStandardStreams = false
                }
            }
        }
    }

    lint {
        // Quality gate: lint errors fail the build, so no release is published with them.
        abortOnError = true
        checkReleaseBuilds = true
        htmlReport = true
        // Text reports land in build/reports/lint-results-<variant>.txt (debug and release separately).
        textReport = true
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

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

// conscrypt-android has only Android native code: on the JVM it shadows Robolectric's own Conscrypt and every
// Robolectric test fails with "no conscrypt_jni". Unit tests don't need it (Eject without Shizuku runs only on a phone).
configurations.matching { it.name.startsWith("test") && it.name.endsWith("RuntimeClasspath") }.configureEach {
    exclude(group = "org.conscrypt", module = "conscrypt-android")
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.03")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.activity:activity-compose:1.9.2")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    // Foldable & large-screen runtime metrics
    implementation("androidx.window:window:1.3.0")

    // Storage Access Framework document tree support
    implementation("androidx.documentfile:documentfile:1.0.1")

    // Local-first Room database
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    // Preferences DataStore
    implementation("androidx.datastore:datastore-preferences:1.1.1")

    // Encrypted local token/settings storage
    implementation("androidx.security:security-crypto:1.1.0-alpha06")

    // Chrome Custom Tabs for secure external OAuth / web apps
    implementation("androidx.browser:browser:1.8.0")

    // Serialization & Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    // Google Drive in File Explorer: Google's on-device sign-in (Identity Services) + coroutine await
    implementation("com.google.android.gms:play-services-auth:21.2.0")
    // Shizuku (ported from FoldFiles): when the user runs the free Shizuku app, FoldDesk ejects USB drives itself
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    // Eject without Shizuku: FoldDesk's own ADB client over Wireless debugging (LibADB Android, Apache-2.0 option),
    // Conscrypt for its TLS 1.3, and BouncyCastle to make FoldDesk's ADB certificate.
    implementation("com.github.MuntashirAkon:libadb-android:3.1.1")
    implementation("org.conscrypt:conscrypt-android:2.5.3")
    implementation("org.bouncycastle:bcprov-jdk15to18:1.80")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.8.1")

    // Unit testing
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
    testImplementation("org.robolectric:robolectric:4.13")
    testImplementation(composeBom)
    testImplementation("androidx.compose.ui:ui-test-junit4")

    // Instrumented UI testing
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
