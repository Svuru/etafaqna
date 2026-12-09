import java.net.URI

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.google.services)
}

android {
    namespace = "com.example"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.aistudio.etafaqna.rqmxkp"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
        buildConfigField("boolean", "IS_STAGING_BUILD", "false")
        val expectedFirebaseProjectId = ((project.findProperty("expectedFirebaseProjectId") as? String) ?: "").trim()
        val stagingOnlyBuild = ((project.findProperty("stagingOnly") as? String) ?: "").trim().equals("true", ignoreCase = true)
        val isStagingTaskRequested = gradle.startParameter.taskNames.any { it.contains("staging", ignoreCase = true) }
        val requireDedicatedStagingKeystore = ((project.findProperty("requireDedicatedStagingKeystore") as? String) ?: "").trim().equals("true", ignoreCase = true)
        val stagingKeystorePathProp = ((project.findProperty("stagingKeystorePath") as? String) ?: "").trim()
        if (stagingOnlyBuild || isStagingTaskRequested || expectedFirebaseProjectId.isNotEmpty()) {
            val stagingGoogleServicesFile = file("src/staging/google-services.json")
            if (!stagingGoogleServicesFile.exists()) {
                throw GradleException(
                    "STAGING SAFEGUARD: Missing app/src/staging/google-services.json for com.aistudio.etafaqna.rqmxkp.staging. Never reuse production app/google-services.json."
                )
            }
            @Suppress("UNCHECKED_CAST")
            val gsJson = groovy.json.JsonSlurper().parse(stagingGoogleServicesFile) as Map<String, Any?>
            @Suppress("UNCHECKED_CAST")
            val projectInfo = gsJson["project_info"] as? Map<String, Any?>
            val configuredProjectId = (projectInfo?.get("project_id") as? String)?.trim().orEmpty()
            if (configuredProjectId == "gen-lang-client-0790708955") {
                throw GradleException(
                    "STAGING SAFEGUARD: app/src/staging/google-services.json targets production project (gen-lang-client-0790708955). Replace it with your isolated Spark staging google-services.json."
                )
            }
            if (expectedFirebaseProjectId.isNotEmpty() && configuredProjectId != expectedFirebaseProjectId) {
                throw GradleException(
                    "FIREBASE PROJECT MISMATCH: app/src/staging/google-services.json project_id='$configuredProjectId' does not match expectedFirebaseProjectId='$expectedFirebaseProjectId'."
                )
            }
            @Suppress("UNCHECKED_CAST")
            val clients = gsJson["client"] as? List<Map<String, Any?>> ?: emptyList()
            val hasStagingClient = clients.any { client ->
                @Suppress("UNCHECKED_CAST")
                val clientInfo = client["client_info"] as? Map<String, Any?>
                @Suppress("UNCHECKED_CAST")
                val androidClientInfo = clientInfo?.get("android_client_info") as? Map<String, Any?>
                (androidClientInfo?.get("package_name") as? String)?.trim() == "com.aistudio.etafaqna.rqmxkp.staging"
            }
            if (!hasStagingClient) {
                throw GradleException(
                    "STAGING SAFEGUARD: app/src/staging/google-services.json does not contain an Android client for package_name='com.aistudio.etafaqna.rqmxkp.staging'."
                )
            }
            if (requireDedicatedStagingKeystore) {
                if (stagingKeystorePathProp.isEmpty() || !file(stagingKeystorePathProp).exists()) {
                    throw GradleException(
                        "STAGING KEYSTORE SAFEGUARD: Dedicated -PstagingKeystorePath is missing or does not exist."
                    )
                }
                if (file(stagingKeystorePathProp).name.equals("debug.keystore", ignoreCase = true)) {
                    throw GradleException(
                        "STAGING KEYSTORE SAFEGUARD: Do not use debug.keystore for dedicated staging builds; generate a separate staging keystore."
                    )
                }
            }
        }

        val secureIdRpBaseUrl = ((project.findProperty("secureIdRpBaseUrl") as? String) ?: "")
            .trim()
            .trimEnd('/')
        val secureIdRpHost = if (secureIdRpBaseUrl.isNotBlank()) {
            runCatching { URI(secureIdRpBaseUrl).host.orEmpty().lowercase() }.getOrDefault("")
        } else {
            ""
        }
        buildConfigField("String", "SECURE_ID_RP_BASE_URL", "\"$secureIdRpBaseUrl\"")
        buildConfigField("String", "SECURE_ID_RP_HOST", "\"$secureIdRpHost\"")
        manifestPlaceholders["appLinksHost"] = secureIdRpHost.ifBlank { "secureid-unconfigured.invalid" }
    }

    val stagingKeystorePath = ((project.findProperty("stagingKeystorePath") as? String) ?: "").trim()
    val stagingKeystorePassword = ((project.findProperty("stagingKeystorePassword") as? String) ?: "").trim()
    val stagingKeyAlias = ((project.findProperty("stagingKeyAlias") as? String) ?: "stagingkey").trim()
    val stagingKeyPassword = ((project.findProperty("stagingKeyPassword") as? String) ?: stagingKeystorePassword).trim()

    signingConfigs {
        create("debugConfig") {
            storeFile = file("${rootDir}/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        if (stagingKeystorePath.isNotEmpty()) {
            create("stagingConfig") {
                storeFile = file(stagingKeystorePath)
                storePassword = stagingKeystorePassword
                keyAlias = stagingKeyAlias
                keyPassword = stagingKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            signingConfig = signingConfigs.getByName("debugConfig")
        }
        create("staging") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".staging"
            versionNameSuffix = "-staging"
            matchingFallbacks += listOf("debug")
            buildConfigField("boolean", "IS_STAGING_BUILD", "true")
            if (stagingKeystorePath.isNotEmpty()) {
                signingConfig = signingConfigs.getByName("stagingConfig")
            }
        }
    }

    bundle {
        abi {
            enableSplit = true
        }
        density {
            enableSplit = true
        }
        language {
            // Preserve bundled Arabic & English strings across all configurations
            enableSplit = false
        }
    }

    packaging {
        resources {
            excludes += listOf(
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
                "META-INF/AL2.0",
                "META-INF/LGPL2.1"
            )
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

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.auth)
    implementation(libs.firebase.storage)
    implementation(libs.firebase.ai)
    implementation(libs.firebase.appcheck.recaptcha)
    implementation(libs.firebase.appcheck.debug)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services)
    implementation(libs.googleid)

    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.androidx.camera.mlkit.vision)
    implementation(libs.mlkit.face.detection)
    implementation(libs.mlkit.text.recognition)
    implementation(libs.mlkit.barcode.scanning)
    implementation(libs.androidx.biometric)
    implementation(libs.libphonenumber)
    implementation(libs.zxing.core)
    implementation(libs.tesseract4android)

    testImplementation(libs.junit)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
