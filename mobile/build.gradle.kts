import java.io.FileInputStream
import java.util.Properties
import java.security.KeyStore
import java.security.cert.X509Certificate
import java.security.MessageDigest

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
}

val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.exists()) {
        load(FileInputStream(keystorePropertiesFile))
    }
}

android {
    namespace = "com.neobank.mobile"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.neobank.mobile"
        minSdk = 26
        targetSdk = 35
        versionCode = 105
        versionName = "1.0.105"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            if (keystorePropertiesFile.exists()) {
                storeFile = file(keystoreProperties.getProperty("storeFile") ?: "release.jks")
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
            enableV2Signing = true
            enableV3Signing = true
        }
    }

    buildTypes {
        debug {
            // 127.0.0.1 du téléphone = 8080 du PC grâce à « adb reverse tcp:8080 tcp:8080 »
            // (marche sur un vrai téléphone, en USB ou sans fil, comme sur l'émulateur)
            buildConfigField("String", "API_BASE_URL", "\"http://127.0.0.1:8080/\"")
        }
        release {
            // R8 : code obscurci (noms illisibles) et réduit ; ressources inutilisées retirées.
            // mapping.txt (build/outputs/mapping/release/) sert à lire les traces d'erreur : à garder pour chaque version.
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Adresse publique du gateway, en HTTPS : ./gradlew assembleRelease -PapiBaseUrl=https://api.mondomaine.ma/
            val apiBaseUrl = (findProperty("apiBaseUrl") as String?) ?: "https://api.example.com/"
            require(apiBaseUrl.startsWith("https://") && apiBaseUrl.endsWith("/")) {
                "apiBaseUrl doit commencer par https:// et finir par / (reçu : $apiBaseUrl)"
            }
            buildConfigField("String", "API_BASE_URL", "\"$apiBaseUrl\"")
        }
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
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation("com.google.android.material:material:1.12.0")

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.navigation.compose)

    implementation(libs.retrofit)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging.interceptor)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.retrofit.serialization.converter)
    implementation(libs.androidx.biometric)

    testImplementation(libs.junit)
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.tooling.preview)
}

tasks.register("printCertSha256") {
    group = "signing"
    description = "Computes and displays the SHA-256 fingerprint of the release keystore certificate."
    doLast {
        val storeFilePath = keystoreProperties.getProperty("storeFile") ?: "release.jks"
        val storePasswordStr = keystoreProperties.getProperty("storePassword") ?: ""
        val aliasStr = keystoreProperties.getProperty("keyAlias") ?: ""

        val file = rootProject.file(storeFilePath)
        if (!file.exists()) {
            println("Keystore file not found at: ${file.absolutePath}")
            return@doLast
        }

        try {
            val keyStore = KeyStore.getInstance(KeyStore.getDefaultType())
            FileInputStream(file).use { fis ->
                keyStore.load(fis, storePasswordStr.toCharArray())
            }
            val cert = keyStore.getCertificate(aliasStr) as? X509Certificate
            if (cert != null) {
                val digest = MessageDigest.getInstance("SHA-256")
                val sha256Bytes = digest.digest(cert.encoded)
                val fingerprint = sha256Bytes.joinToString(":") { "%02X".format(it) }
                println("=== Release Keystore Certificate SHA-256 Fingerprint ===")
                println("Keystore: ${file.absolutePath}")
                println("Alias: $aliasStr")
                println("SHA-256: $fingerprint")
                println("=========================================================")
            } else {
                println("Certificate not found for alias '$aliasStr' in ${file.absolutePath}")
            }
        } catch (e: Exception) {
            println("Error reading keystore: ${e.message}")
            e.printStackTrace()
        }
    }
}
