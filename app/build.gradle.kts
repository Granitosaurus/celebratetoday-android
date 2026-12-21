plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "app.celebratetoday"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.celebratetoday"
        minSdk = 26
        targetSdk = 36
        versionCode = 3
        versionName = "0.1.2"
    }

    buildTypes {
        release {
            // No git commit hash in the APK: it would differ from a build without a checkout.
            vcsInfo.include = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    // No Google-signed dependency blob or VCS info in the APK: F-Droid rejects the first, and
    // neither belongs in a build that has to come out byte for byte the same every time.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
    androidResources {
        generateLocaleConfig = false
    }

    packaging {
        // Build metadata and a debugger helper that nothing reads at run time.
        resources.excludes += setOf(
            "/kotlin/**",
            "/kotlin-tooling-metadata.json",
            "/DebugProbesKt.bin",
            "/META-INF/*.version",
            "/META-INF/com/android/build/gradle/app-metadata.properties",
        )
    }

    lint {
        // Print the findings in the CI log too, not only in the HTML report.
        textReport = true
        textOutput = file("stdout")
    }
}

// The baseline profile files AGP generates differ between JDKs, so the release APK would not
// come out the same on every machine (F-Droid rebuilds it and compares). Not worth it for
// an app this small.
tasks.configureEach {
    if (name.contains("ArtProfile")) enabled = false
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":core"))
    implementation(libs.core.ktx)
    implementation(libs.activity.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.glance.appwidget)
    implementation(libs.work.runtime)
    implementation(libs.datastore.preferences)
    implementation(libs.browserhelper)
}
