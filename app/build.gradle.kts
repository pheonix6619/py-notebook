plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
    id("com.google.dagger.hilt.android")
    id("com.chaquo.python")
}

// Pass -PbundleSciLibs=false for a smaller APK with Python 3.13 + jedi only.
val bundleSciLibs = (project.findProperty("bundleSciLibs") as String?)?.toBooleanStrictOrNull() ?: true

android {
    namespace = "com.pynb.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.pynb.app"
        minSdk = 24
        targetSdk = 35
        versionCode = 4
        versionName = "1.2.0"

        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    signingConfigs {
        val keystorePath = System.getenv("PYNB_KEYSTORE_PATH")
        if (!keystorePath.isNullOrBlank()) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("PYNB_KEYSTORE_PASS")
                keyAlias = System.getenv("PYNB_KEY_ALIAS")
                keyPassword = System.getenv("PYNB_KEY_PASS")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            val releaseSigning = signingConfigs.findByName("release")
            val allowDebugSigning = (project.findProperty("allowDebugReleaseSigning") as String?)
                ?.toBooleanStrictOrNull() ?: false
            signingConfig = when {
                releaseSigning != null -> releaseSigning
                allowDebugSigning -> signingConfigs.getByName("debug")
                else -> {
                    logger.warn("PYNB_KEYSTORE_PATH is not set; building unsigned release APK.")
                    null
                }
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

chaquopy {
    defaultConfig {
        version = "3.13"

        pip {
            install("jedi==0.20.2")
            if (bundleSciLibs) {
                // Verified prebuilt Chaquopy cp313 android_24_arm64_v8a wheels:
                install("numpy==1.26.2")
                install("pandas==2.1.3")
                install("matplotlib==3.8.4")
                install("pillow==11.0.0")
            }
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.12.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material3:material3-window-size-class")
    implementation("androidx.compose.material3.adaptive:adaptive:1.2.0")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.0")
    implementation("androidx.navigation:navigation-compose:2.9.0")

    implementation("com.google.dagger:hilt-android:2.56.2")
    ksp("com.google.dagger:hilt-android-compiler:2.56.2")
    implementation("androidx.hilt:hilt-navigation-compose:1.2.0")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    testImplementation("org.json:json:20160810")
}
