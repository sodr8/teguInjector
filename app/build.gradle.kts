import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.kotlin.serialization)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

android {
  namespace = "com.example"
  compileSdk = 37

  defaultConfig {
    applicationId = "com.lambda.teguinjector"
    minSdk = 37
    targetSdk = 37
    versionCode = 3
    versionName = "1.0.2"

    buildConfigField("String", "REPORT_BASE_URL", "\"\"")
    buildConfigField("String", "REPORT_APP", "\"teguinjector\"")
    buildConfigField("String", "REPORT_REPO", "\"Lambda/teguInjector\"")
    buildConfigField("String", "REPORT_KEY_ID", "\"00000000\"")
    buildConfigField("String", "REPORT_PUBLIC_KEY", "\"\"")
    buildConfigField("String", "REPORT_SIGNER", "\"\"")

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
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
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
  }

  buildFeatures {
    compose = true
    buildConfig = true
  }

  androidResources {
    localeFilters += listOf("en", "de")
  }

  packaging {
    jniLibs {
      useLegacyPackaging = false
    }
    resources {
      merges += "META-INF/xposed/**"
      excludes += "META-INF/LICENSE*"
    }
  }

  lint {
    abortOnError = false
    checkReleaseBuilds = false
    disable.addAll(listOf("PrivateApi", "DiscouragedPrivateApi"))
  }

  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = false
  }
}

kotlin {
  jvmToolchain(21)
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

val checkHookImports = tasks.register("checkHookImports") {
  group = "verification"
  description = "Fail when hook code imports the app UI or Compose or the app imports hook code"
  val sourceDir = layout.projectDirectory.dir("src/main/java/com/lambda/teguinjector")
  inputs.dir(sourceDir)
  doLast {
    val hookBans = listOf("import com.lambda.teguinjector.ui.", "import androidx.compose.", "import com.topjohnwu.")
    val appBans = listOf("import com.lambda.teguinjector.xposed.")
    val offenders =
      sourceDir.asFileTree
        .matching { include("**/*.kt") }
        .flatMap { file ->
          val bans = if ("/xposed/" in file.path) hookBans else appBans
          file
            .readLines()
            .withIndex()
            .filter { (_, line) -> bans.any { line.startsWith(it) } }
            .map { (index, line) -> "${file.name}:${index + 1}: $line" }
        }
    check(offenders.isEmpty()) { "layer import violation:\n" + offenders.joinToString("\n") }
  }
}

tasks.named("preBuild").configure { dependsOn(checkHookImports) }

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  compileOnly(libs.libxposed.api)
  implementation(libs.libxposed.service)

  implementation(platform(libs.androidx.compose.bom))
  // implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.foundation)
  // implementation(libs.androidx.compose.material.icons.core)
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
  implementation(libs.androidx.navigation3.runtime)
  implementation(libs.androidx.navigation3.ui)
  implementation(libs.kotlinx.serialization.core)
  implementation(libs.libsu.core)
  // implementation(libs.androidx.room.ktx)
  // implementation(libs.androidx.room.runtime)
  // implementation(libs.coil.compose)
  // implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  // implementation(libs.firebase.firestore)
  // implementation(libs.firebase.auth)
  // implementation(libs.androidx.credentials)
  // implementation(libs.androidx.credentials.play.services)
  // implementation(libs.googleid)
  // implementation(libs.firebase.appcheck.recaptcha)
  // implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  // implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  // implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  // implementation(libs.retrofit)

  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  // testImplementation(libs.androidx.compose.ui.test.junit4)
  // testImplementation(libs.androidx.core)
  // testImplementation(libs.androidx.junit)
  // testImplementation(libs.robolectric)
  // androidTestImplementation(platform(libs.androidx.compose.bom))
  // androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  // androidTestImplementation(libs.androidx.espresso.core)
  // androidTestImplementation(libs.androidx.junit)
  // androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  // "ksp"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)
}
