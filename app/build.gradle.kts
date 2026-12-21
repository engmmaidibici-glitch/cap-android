plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val runNumber = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()

android {
    namespace = "ci.aidibi.cap"
    compileSdk = 34

    defaultConfig {
        applicationId = "ci.aidibi.cap"
        minSdk = 29
        targetSdk = 34
        versionCode = runNumber
        versionName = "1.0"
    }

    // Personal signing key kept in the repo so every new build installs over the previous one.
    signingConfigs {
        create("mine") {
            storeFile = file("cap.jks")
            storePassword = "capcap"
            keyAlias = "cap"
            keyPassword = "capcap"
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("mine")
        }
        getByName("debug") {
            signingConfig = signingConfigs.getByName("mine")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

// A failing test prints its assertion message in the build log.
tasks.withType<Test>().configureEach {
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        showStandardStreams = false
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
