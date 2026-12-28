plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.room)
}

android {
    namespace = "com.abaga129.tekisuto"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.abaga129.tekisuto"
        minSdk = 33
        targetSdk = 36
        versionCode = 21
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "DB_NAME_SUFFIX", "\"\"")

        ndk {
            abiFilters += listOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64")
        }
    }

    // Release signing comes from the environment (GitHub secrets in CI), never from the repo.
    // Without TEKISUTO_KEYSTORE the release build is left unsigned.
    val keystore = providers.environmentVariable("TEKISUTO_KEYSTORE").orNull
    signingConfigs {
        if (keystore != null) {
            create("release") {
                storeFile = file(keystore)
                storePassword = providers.environmentVariable("TEKISUTO_KEYSTORE_PASSWORD").get()
                keyAlias = providers.environmentVariable("TEKISUTO_KEY_ALIAS").get()
                keyPassword = providers.environmentVariable("TEKISUTO_KEY_PASSWORD").get()
            }
        }
    }

    buildTypes {
        release {
            if (keystore != null) signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            buildConfigField("String", "DB_NAME_SUFFIX", "\"_debug\"")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
    }

    packaging {
        resources {
            // Kuromoji and Jieba ship conflicting META-INF files.
            excludes += listOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "/META-INF/CONTRIBUTORS.md",
                "/META-INF/LICENSE.md",
                "/META-INF/NOTICE.md",
                "/META-INF/LICENSE",
                "/META-INF/NOTICE",
                "/META-INF/DEPENDENCIES",
            )
        }
    }

    testOptions {
        // Lets plain JVM tests call android.util.Log without Robolectric.
        unitTests.isReturnDefaultValues = true
        // Instrumented tests: no animations, so Espresso and UiAutomator don't race transitions.
        animationsDisabled = true
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
        // Checks shipped in a dependency's lint jar that don't apply to this app.
        disable += setOf("DirectDateInstantiation", "DirectSystemCurrentTimeMillisUsage", "DuplicateCrowdInStrings")
    }
}

room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs)

    constraints {
        // Room's migration test helper needs a newer kotlinx-serialization than Room pulls in,
        // and the test APK must use the app's version.
        implementation(libs.kotlinx.serialization.core)
    }

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.recyclerview)
    implementation(libs.androidx.preference.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.livedata.ktx)
    implementation(libs.androidx.lifecycle.service)
    implementation(libs.androidx.emoji2.bundled)
    implementation(libs.material)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)

    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)

    implementation(libs.mlkit.text.recognition)
    implementation(libs.mlkit.text.recognition.chinese)
    implementation(libs.mlkit.text.recognition.devanagari)
    implementation(libs.mlkit.text.recognition.japanese)
    implementation(libs.mlkit.text.recognition.korean)
    implementation(libs.mlkit.translate)
    implementation(libs.mlkit.language.id)
    implementation(libs.tesseract4android)

    implementation(libs.kuromoji.ipadic)
    implementation(libs.jieba.analysis)

    implementation(libs.ankidroid.api)
    implementation(libs.ucrop)
    implementation(libs.azure.speech)

    implementation(libs.moshi)
    implementation(libs.moshi.kotlin)
    ksp(libs.moshi.kotlin.codegen)
    implementation(libs.gson)
    implementation(libs.commons.compress)
    implementation(libs.xz)

    testImplementation(libs.junit)
    testImplementation(libs.json)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.rules)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(libs.androidx.test.espresso.intents)
    androidTestImplementation(libs.androidx.test.espresso.contrib)
    androidTestImplementation(libs.androidx.test.uiautomator)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.room.testing)
}
