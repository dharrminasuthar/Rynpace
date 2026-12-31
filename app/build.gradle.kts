import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy
import java.io.File
import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

val keystoreProps = Properties().apply {
  val propsFile = rootProject.file("keystore.properties")
  if (propsFile.isFile) {
    propsFile.inputStream().use { load(it) }
  }
}

val resolvedKeystorePath = System.getenv("KEYSTORE_PATH")
  ?: keystoreProps.getProperty("storeFile")
  ?: "${rootDir}/my-upload-key.jks"
val resolvedStorePassword = System.getenv("STORE_PASSWORD")
  ?: keystoreProps.getProperty("storePassword")
val resolvedKeyAlias = System.getenv("KEY_ALIAS")
  ?: keystoreProps.getProperty("keyAlias")
  ?: "upload"
val resolvedKeyPassword = System.getenv("KEY_PASSWORD")
  ?: keystoreProps.getProperty("keyPassword")
val hasReleaseSigningMaterial = file(resolvedKeystorePath).isFile &&
  !resolvedStorePassword.isNullOrBlank() &&
  !resolvedKeyPassword.isNullOrBlank()
val localDebugKeystore = file("${rootDir}/debug.keystore")

android {
  namespace = "app.rynpace.github"
  compileSdk { version = release(37) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "app.rynpace.fitness"
    minSdk = 29
    targetSdk = 37
    versionCode = 2
    versionName = "1.2.0"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  val hasAndroidNdk = !System.getenv("ANDROID_NDK_HOME").isNullOrBlank() ||
    !System.getenv("ANDROID_NDK_ROOT").isNullOrBlank() ||
    file("${System.getenv("ANDROID_HOME") ?: ""}/ndk").listFiles()?.isNotEmpty() == true

  signingConfigs {
    create("release") {
      storeFile = file(resolvedKeystorePath)
      storePassword = resolvedStorePassword
      keyAlias = resolvedKeyAlias
      keyPassword = resolvedKeyPassword
    }
    create("debugConfig") {
      storeFile = localDebugKeystore
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  val resolvedDebugSigning = if (localDebugKeystore.isFile) {
    signingConfigs.getByName("debugConfig")
  } else {
    // AGP auto-generates ~/.android/debug.keystore cleanly with full Gradle configuration-cache support.
    signingConfigs.getByName("debug")
  }

  buildTypes {
    release {
      isCrunchPngs = true
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      if (hasAndroidNdk) {
        ndk {
          debugSymbolLevel = "SYMBOL_TABLE"
        }
      }
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      signingConfig = resolvedDebugSigning
    }
    create("beta") {
      initWith(getByName("debug"))
      applicationIdSuffix = ".beta"
      versionNameSuffix = "-beta"
      matchingFallbacks += "debug"
    }
    // Self-buildable optimized release package that installs side-by-side with official Rynpace.
    // Uses your own keystore.properties/env signing if provided, or falls back to local debug signing.
    create("community") {
      initWith(getByName("release"))
      applicationIdSuffix = ".community"
      versionNameSuffix = "-community"
      matchingFallbacks += listOf("release", "debug")
      signingConfig = if (hasReleaseSigningMaterial) {
        signingConfigs.getByName("release")
      } else {
        resolvedDebugSigning
      }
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
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

ksp {
  arg("room.schemaLocation", "$projectDir/schemas")
  arg("room.incremental", "true")
  arg("room.generateKotlin", "true")
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

dependencies {
  implementation(project(":shared"))
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.camera.camera2)
  implementation(libs.androidx.camera.core)
  implementation(libs.androidx.camera.lifecycle)
  implementation(libs.androidx.camera.view)
  implementation(libs.mlkit.barcode.scanning)
  implementation(libs.mlkit.text.recognition)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.exifinterface)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.coil.compose)
  implementation(libs.androidx.health.connect)
  implementation(libs.converter.moshi)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.okhttp)
  implementation(libs.retrofit)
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
  "ksp"(libs.moshi.kotlin.codegen)
}
