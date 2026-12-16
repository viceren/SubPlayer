plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
    namespace = "com.replica.core.mpv"
    compileSdk = 36

    defaultConfig {
        minSdk = 32
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // 需要 NDK/CMake 时加 -PnativeBuild；本机缺 NDK，默认不编译 C/C++。
    if (project.hasProperty("nativeBuild")) {
        externalNativeBuild {
            cmake { path = file("src/main/cpp/CMakeLists.txt") }
        }
    }
}

kotlin { jvmToolchain(17) }

dependencies {
    implementation(project(":core:common"))
    implementation(libs.kotlinx.coroutines.core)
    testImplementation(libs.junit)
}
