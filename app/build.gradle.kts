import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose.compiler)
}

android {
  namespace = "com.subplayer.app"
  // CI uses -Psubplayer.compileSdk=36 (platforms;android-37.0 has a non-standard
  // install dir name that some runners' AGP cannot resolve). Local stays on 37.
  compileSdk = (project.findProperty("subplayer.compileSdk") as String?)?.toIntOrNull() ?: 37

  defaultConfig {
    applicationId = "com.subplayer.app"
    minSdk = 26
    targetSdk = 37
    versionCode = 1
    versionName = "0.1.0"

    // The bundled MPV AAR only ships arm64-v8a, so other ABIs would add ~25MB of
    // MediaInfo natives that can never be loaded together with it.
    ndk {
      abiFilters += listOf("arm64-v8a")
    }
  }

  buildTypes {
    named("release") {
      // R8 minify + resource shrink: debug 52MB -> release ~40MB.
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(
        getDefaultProguardFile("proguard-android-optimize.txt"),
        "proguard-rules.pro",
      )
      // 自签名（debug keystore）：便于本机/CI 安装验证；正式发布需替换为发布密钥。
      signingConfig = signingConfigs.getByName("debug")
    }
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }

  buildFeatures {
    compose = true
  }

  packaging {
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
    jniLibs {
      // libmpv loads its ffmpeg siblings by name; keep them extractable.
      useLegacyPackaging = true
    }
  }
}

kotlin {
  compilerOptions {
    jvmTarget.set(JvmTarget.JVM_17)
  }
}

dependencies {
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.activity.compose)
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.ui)
  implementation(libs.androidx.ui.graphics)
  implementation(libs.androidx.ui.tooling.preview)
  implementation(libs.androidx.material3)
  implementation(libs.androidx.material.icons.extended)
  implementation(libs.media3.exoplayer)
  implementation(libs.media3.common)
  implementation(libs.okhttp)
  implementation(libs.smbj)
  implementation(libs.commons.net)
  implementation(libs.media3.session)
  implementation(libs.media3.ui)
  // MPV dual-engine: prebuilt AAR (arm64-v8a) reused from the local toolchain.
  implementation(files("libs/mpv-android-lib-v0.0.1.aar"))
  // MediaInfo technical-info page (native MediaInfoLib).
  implementation(libs.mediainfo)
  debugImplementation(libs.androidx.ui.tooling)
  testImplementation(libs.junit)
}
