import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.roborazzi)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

android {
  namespace = "com.example"
  compileSdk = 36

  defaultConfig {
    applicationId = "com.mhdsissaogo.bibliobf.com"
    minSdk = 24
    targetSdk = 36
    versionCode = 5
    versionName = "1.0.5"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

    val dotEnvMap = mutableMapOf<String, String>()
    listOf(file("${rootDir}/.env.example"), file("${rootDir}/.env")).forEach { envFile ->
      if (envFile.exists()) {
        envFile.readLines(Charsets.UTF_8).forEach { line ->
          val trimmed = line.trim()
          if (trimmed.isNotEmpty() && !trimmed.startsWith("#") && trimmed.contains("=")) {
            val idx = trimmed.indexOf('=')
            val key = trimmed.substring(0, idx).trim()
            val value = trimmed.substring(idx + 1).trim().removeSurrounding("\"").removeSurrounding("'")
            if (key.isNotEmpty()) dotEnvMap[key] = value
          }
        }
      }
    }
    fun isUsableApiKey(candidate: String?): Boolean {
      val v = candidate?.trim().orEmpty()
      val u = v.uppercase()
      return v.isNotBlank() &&
        u != "YOUR_GEMINI_API_KEY" &&
        u != "GEMINI_API_KEY_DEFAULT_VALUE" &&
        !u.startsWith("YOUR_") &&
        !u.startsWith("REPLACE_")
    }
    val rawGeminiKey = (
      System.getenv("BIBLIOBF_GEMINI_KEY")?.takeIf(::isUsableApiKey)
        ?: dotEnvMap["BIBLIOBF_GEMINI_KEY"]?.takeIf(::isUsableApiKey)
        ?: System.getenv("GEMINI_API_KEY")?.takeIf(::isUsableApiKey)
        ?: dotEnvMap["GEMINI_API_KEY"]?.takeIf(::isUsableApiKey)
        ?: dotEnvMap["BIBLIOBF_GEMINI_KEY"]
        ?: dotEnvMap["GEMINI_API_KEY"]
        ?: ""
    ).trim()
    val escapedGeminiKey = rawGeminiKey.replace("\\", "\\\\").replace("\"", "\\\"")
    buildConfigField("String", "GEMINI_API_KEY", "\"$escapedGeminiKey\"")
    val envGithubRelayUrl = (
      System.getenv("GITHUB_UPLOAD_RELAY_URL")?.takeIf { it.isNotBlank() }
        ?: dotEnvMap["GITHUB_UPLOAD_RELAY_URL"]?.takeIf { it.isNotBlank() }
        ?: "https://bibliobf-upload.anvilindustie.workers.dev"
    ).trim().replace("\\", "\\\\").replace("\"", "\\\"")
    buildConfigField("String", "GITHUB_UPLOAD_RELAY_URL", "\"$envGithubRelayUrl\"")
    val envGithubApiConfigUrl = (
      System.getenv("GITHUB_API_CONFIG_URL")?.takeIf { it.isNotBlank() }
        ?: dotEnvMap["GITHUB_API_CONFIG_URL"]?.takeIf { it.isNotBlank() }
        ?: ""
    ).trim().replace("\\", "\\\\").replace("\"", "\\\"")
    buildConfigField("String", "GITHUB_API_CONFIG_URL", "\"$envGithubApiConfigUrl\"")
    val envAdminSyncKey = (
      System.getenv("ADMIN_SYNC_KEY")?.takeIf { it.isNotBlank() }
        ?: dotEnvMap["ADMIN_SYNC_KEY"]?.takeIf { it.isNotBlank() }
        ?: ""
    ).trim().replace("\\", "\\\\").replace("\"", "\\\"")
    buildConfigField("String", "ADMIN_SYNC_KEY", "\"$envAdminSyncKey\"")
  }

  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/app/release.jks"
      val keystoreFile = file(keystorePath)
      if (keystoreFile.exists()) {
        storeFile = keystoreFile
        storePassword = System.getenv("STORE_PASSWORD") ?: ""
        keyAlias = System.getenv("KEY_ALIAS") ?: "upload"
        keyPassword = System.getenv("KEY_PASSWORD") ?: ""
      }
    }
    create("debugConfig") {
      val localDebugKeystore = file("${rootDir}/debug.keystore")
      if (localDebugKeystore.exists()) {
        storeFile = localDebugKeystore
        storePassword = "android"
        keyAlias = "androiddebugkey"
        keyPassword = "android"
      }
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      val releaseConfig = signingConfigs.findByName("release")
      if (releaseConfig != null && releaseConfig.storeFile?.exists() == true) {
        signingConfig = releaseConfig
      }
    }
    debug {
      val debugConfig = signingConfigs.findByName("debugConfig")
      if (debugConfig != null && debugConfig.storeFile?.exists() == true) {
        signingConfig = debugConfig
      }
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
    unitTests {
      isIncludeAndroidResources = true
      all {
        it.forkEvery = 1
        it.maxParallelForks = 2
        it.maxHeapSize = "1536m"
      }
    }
  }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
  lint {
    checkReleaseBuilds = false
    abortOnError = false
  }
}

java {
  toolchain {
    languageVersion = JavaLanguageVersion.of(17)
  }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
  ignoreList.add("GEMINI_API_KEY")
  ignoreList.add("GITHUB_UPLOAD_RELAY_URL")
  ignoreList.add("GITHUB_API_CONFIG_URL")
  ignoreList.add("ADMIN_SYNC_KEY")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

configurations.configureEach {
  exclude(group = "androidx.compose.material3", module = "material3-desktop")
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
  implementation("androidx.work:work-runtime-ktx:2.9.1")
  // implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.coil.compose)
  // implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  implementation(libs.firebase.appcheck.recaptcha)
  implementation(libs.firebase.firestore)
  implementation(libs.firebase.auth)
  implementation(libs.kotlinx.coroutines.android)
  // implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  // implementation(libs.retrofit)
  implementation(libs.play.services.mlkit.text.recognition)
  implementation(libs.play.services.mlkit.document.scanner)
  implementation("androidx.exifinterface:exifinterface:1.3.7")

  ksp(libs.androidx.room.compiler)
  // ksp(libs.moshi.kotlin.codegen)

  debugImplementation(libs.firebase.appcheck.debug)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)

  testImplementation(libs.junit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.robolectric)
  testImplementation(libs.roborazzi)
  testImplementation(libs.roborazzi.compose)
  testImplementation(libs.roborazzi.junit.rule)
}
