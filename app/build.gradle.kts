import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.google.devtools.ksp)
    alias(libs.plugins.secrets)
    alias(libs.plugins.google.services)
    alias(libs.plugins.spotless)
}

android {
    namespace = "com.example"
    compileSdk { version = release(36) { minorApiLevel = 1 } }

    defaultConfig {
        applicationId = "com.aistudio.atomstrike.xrqvkn"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        val envProps =
            Properties().apply {
                rootProject
                    .file(".env.example")
                    .takeIf { it.exists() }
                    ?.inputStream()
                    ?.use { load(it) }
                rootProject
                    .file(".env")
                    .takeIf { it.exists() }
                    ?.inputStream()
                    ?.use { load(it) }
            }
        manifestPlaceholders["ADMOB_APP_ID"] =
            envProps.getProperty("ADMOB_APP_ID")?.trim().orEmpty()
    }

    // Do not remove or modify these signingConfigs. They are necessary for building, installing,
    // and updating Android apps in AI Studio.
    signingConfigs {
        create("release") {
            val keystorePath = System.getenv("KEYSTORE_PATH") ?: "$rootDir/my-upload-key.jks"
            storeFile = file(keystorePath)
            storePassword = System.getenv("STORE_PASSWORD")
            keyAlias = "upload"
            keyPassword = System.getenv("KEY_PASSWORD")
        }
        create("debugConfig") {
            storeFile = file("$rootDir/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isCrunchPngs = false
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
            // AI Studio.
            signingConfig = signingConfigs.getByName("release")
        }
        debug {
            // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
            // AI Studio.
            signingConfig = signingConfigs.getByName("debugConfig")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.maxHeapSize = "1536m"
                it.forkEvery = 1
                it.maxParallelForks = (Runtime.getRuntime().availableProcessors() / 2).coerceAtLeast(1)
                it.systemProperty(
                    "robolectric.dependency.repo.url",
                    "https://maven-central.storage-download.googleapis.com/maven2",
                )
                it.systemProperty("robolectric.dependency.repo.id", "google-maven-central-mirror")
            }
        }
    }
    dependenciesInfo {
        includeInApk = false
        includeInBundle = true
    }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
    propertiesFileName = ".env"
    defaultPropertiesFileName = ".env.example"
    ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

val verifyReleaseMonetizationConfig =
    tasks.register("verifyReleaseMonetizationConfig") {
        group = "verification"
        description = "Fails release builds if test AdMob IDs or placeholder Firebase credentials remain."
        val envFile = rootProject.file(".env")
        val envExampleFile = rootProject.file(".env.example")
        val releaseGoogleServicesFile = project.file("src/release/google-services.json")
        val mergedManifestFile =
            layout.buildDirectory.file(
                "intermediates/merged_manifest/release/processReleaseMainManifest/AndroidManifest.xml",
            )

        doLast {
            val testAdMobPrefix = "ca-app-pub-3940256099942544"
            val placeholderFirebaseMarkers =
                listOf(
                    "atom-strike-dev",
                    "atomstrikewebclientplaceholder",
                    "AIzaSyAtomStrikeDevPlaceholderKey",
                )
            val errors = mutableListOf<String>()

            val props = Properties()
            if (envExampleFile.exists()) {
                envExampleFile.inputStream().use { props.load(it) }
            }
            if (envFile.exists()) {
                envFile.inputStream().use { props.load(it) }
            }
            val requiredAdMobKeys =
                listOf(
                    "ADMOB_APP_ID",
                    "ADMOB_REWARDED_REVIVE_AD_UNIT_ID",
                    "ADMOB_REWARDED_DOUBLE_CORES_AD_UNIT_ID",
                    "ADMOB_REWARDED_REROLL_AD_UNIT_ID",
                )
            for (key in requiredAdMobKeys) {
                val value = props.getProperty(key)?.trim().orEmpty()
                if (value.isBlank()) {
                    errors.add("Missing $key in .env for release build.")
                } else if (value.contains(testAdMobPrefix)) {
                    errors.add(
                        "$key still contains Google test AdMob ID ($value). Configure production AdMob IDs in .env.",
                    )
                }
            }

            if (!releaseGoogleServicesFile.exists()) {
                errors.add(
                    "Missing ${releaseGoogleServicesFile.path}. Provide a production Firebase google-services.json for release builds.",
                )
            } else {
                val googleServicesJson = releaseGoogleServicesFile.readText()
                for (marker in placeholderFirebaseMarkers) {
                    if (googleServicesJson.contains(marker, ignoreCase = true)) {
                        errors.add(
                            "app/src/release/google-services.json contains placeholder Firebase value '$marker'.",
                        )
                    }
                }
            }

            val manifest = mergedManifestFile.get().asFile
            if (manifest.exists() && manifest.readText().contains(testAdMobPrefix)) {
                errors.add(
                    "Merged release AndroidManifest.xml contains Google test AdMob ID ($testAdMobPrefix).",
                )
            }

            if (errors.isNotEmpty()) {
                throw GradleException(
                    "Release monetization configuration check failed:\n - " + errors.joinToString("\n - "),
                )
            }
        }
    }

tasks
    .matching {
        it.name == "preReleaseBuild" || it.name == "assembleRelease" || it.name == "bundleRelease"
    }.configureEach {
        dependsOn(verifyReleaseMonetizationConfig)
    }

spotless {
    kotlin {
        target("src/**/*.kt")
        ktlint().setEditorConfigPath(rootProject.file(".editorconfig"))
    }
    kotlinGradle {
        target("*.kts")
        ktlint().setEditorConfigPath(rootProject.file(".editorconfig"))
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(platform(libs.firebase.bom))
    // implementation(libs.accompanist.permissions)
    implementation(libs.androidx.activity.compose)
    // implementation(libs.androidx.camera.camera2)
    // implementation(libs.androidx.camera.core)
    // implementation(libs.androidx.camera.lifecycle)
    // implementation(libs.androidx.camera.view)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    // implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    // implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.room.ktx)
    implementation(libs.androidx.room.runtime)
    // implementation(libs.coil.compose)
    // implementation(libs.converter.moshi)
    // implementation(libs.firebase.ai)
    // Firebase Firestore, Auth, Credential Manager, App Check, Remote Config, and Functions:
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.auth)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services)
    implementation(libs.googleid)
    implementation(libs.firebase.appcheck.playintegrity)
    implementation(libs.firebase.appcheck.recaptcha)
    implementation(libs.firebase.appcheck.debug)
    implementation(libs.firebase.config)
    implementation(libs.firebase.functions)
    implementation(libs.kotlinx.coroutines.play.services)
    // Google Play Billing v7 & AdMob Mediation:
    implementation(libs.billing.ktx)
    implementation(libs.play.services.ads)
    implementation(libs.mediation.applovin)
    implementation(libs.mediation.unity)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.core)
    // implementation(libs.logging.interceptor)
    // implementation(libs.moshi.kotlin)
    // implementation(libs.okhttp)
    // implementation(libs.play.services.location)
    // implementation(libs.retrofit)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.androidx.core)
    testImplementation(libs.androidx.junit)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.runner)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
    "ksp"(libs.androidx.room.compiler)
    // "ksp"(libs.moshi.kotlin.codegen)
}
