plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// The oldest Android the app runs on. One constant, so raising it is one edit.
val appMinSdk = 26

android {
    // Fakes that the unit and the device tests share.
    sourceSets {
        for (tests in listOf("test", "androidTest")) getByName(tests).kotlin.directories += "src/sharedTest/java"
    }
    namespace = "io.github.geiserx.tgarchive"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "io.github.geiserx.tgarchive"
        minSdk = appMinSdk
        targetSdk = 37

        // gradle.properties is the only source; release.yml passes the same
        // values with -P, and scripts/check-release-version.sh keeps them equal.
        versionCode = (findProperty("VERSION_CODE") as String).toInt()
        versionName = findProperty("VERSION_NAME") as String

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    dependenciesInfo {
        // F-Droid: no Google-encrypted dependency metadata block in the APK or AAB.
        includeInApk = false
        includeInBundle = false
    }

    signingConfigs {
        create("release") {
            // Set only by release.yml and the push-to-main build in ci.yml. Pull
            // request builds never see the secrets, so their release build stays
            // unsigned instead of failing.
            val storePath = System.getenv("TGA_KEYSTORE_PATH")
            val storePass = System.getenv("TGA_KEYSTORE_PASSWORD")
            val alias = System.getenv("TGA_KEY_ALIAS")
            val keyPass = System.getenv("TGA_KEY_PASSWORD")
            if (!storePath.isNullOrEmpty() && !storePass.isNullOrEmpty() &&
                !alias.isNullOrEmpty() && !keyPass.isNullOrEmpty()
            ) {
                storeFile = file(storePath)
                storePassword = storePass
                keyAlias = alias
                keyPassword = keyPass
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            val release = signingConfigs.getByName("release")
            if (release.storeFile != null) {
                signingConfig = release
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    lint {
        // Every lint warning fails the build. There is no baseline: the project
        // starts clean and stays clean.
        warningsAsErrors = true
        abortOnError = true
        // These report that a newer library or SDK exists. They would turn CI
        // red on the day an upstream release ships, with no change here.
        // Dependabot owns version bumps.
        disable += setOf(
            "GradleDependency",
            "NewerVersionAvailable",
            "AndroidGradlePluginVersion",
            "OldTargetApi",
        )
    }

    packaging {
        jniLibs {
            // Package native libraries exactly as their dependency ships them,
            // so a builder with an NDK and one without produce the same APK
            // (F-Droid reproducible builds).
            keepDebugSymbols += "**/*.so"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        allWarningsAsErrors.set(true)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material3.adaptive)
    implementation(libs.androidx.compose.material3.adaptive.layout)
    implementation(libs.androidx.compose.material3.adaptive.navigation)
    implementation(libs.androidx.compose.material3.adaptive.navigation.suite)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.appcompat)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okhttp)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.coil.gif)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.ui)
    implementation(libs.media3.ui.compose)
    implementation(libs.media3.datasource.okhttp)

    testImplementation(libs.junit4)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.okhttp.mockwebserver)
    androidTestImplementation(libs.okhttp.tls)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

tasks.withType<Test>().configureEach {
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
