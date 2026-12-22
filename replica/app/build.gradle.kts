plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.replica.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.replica.subplayer"
        minSdk = 32
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        // ABI：defaultConfig 保留双 ABI（x86_64 供模拟器验证）；
        // release 变体通过下方 androidComponents 的 packaging 排除 x86_64 .so。
        // 用 variant API 而非 task 名判断——后者在同时构建 debug+release 时会污染 debug。
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
        // 保留 NetworkStreamingProvider 的 authority 常量来源
        resValue("string", "network_streaming_authority", "com.replica.subplayer.networkstreaming")
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            // 体积治理：R8 压缩 + 资源缩减；ABI 裁剪在 defaultConfig（见上）。
            // x86_64 原生库（约 28 MB）仅用于模拟器验证，保留在 debug 包里。
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources.excludes += setOf(
            "/META-INF/{AL2.0,LGPL2.1}",
            // jsch 与 bcprov 都带 OSGi 清单（跨 multi-release 版本目录），整体排除
            "/META-INF/OSGI-INF/**",
            "/META-INF/versions/**/OSGI-INF/**",
        )
    }
}

kotlin { jvmToolchain(17) }

// release 只打 arm64-v8a（真机 ABI）：x86_64 原生库约 28 MB，仅模拟器验证需要。
// 按 variant 隔离，debug 始终保留双 ABI，互不污染。
androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        variant.packaging.jniLibs.excludes.add("**/x86_64/*.so")
    }
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:data"))
    implementation(project(":core:network"))
    implementation(project(":core:download"))
    implementation(project(":core:subtitle"))
    implementation(project(":core:ai"))
    implementation(project(":core:mpv"))
    implementation(project(":core:danmu"))
    implementation(libs.camerax.core)
    implementation(libs.camerax.camera2)
    implementation(libs.camerax.lifecycle)
    implementation(libs.camerax.preview)
    implementation(libs.zxing.core)
    // 端侧 ASR：sherpa-onnx（JNI + static onnxruntime）与 tar.bz2 模型包解压
    implementation("k2-fsa.sherpa:sherpa-onnx-static-link-onnxruntime:${libs.versions.sherpaOnnx.get()}@aar")
    implementation(libs.commons.compress)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime.ktx)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    debugImplementation(libs.androidx.compose.ui.tooling.preview)

    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.media3.ui)

    implementation(libs.koin.android)
    implementation(libs.koin.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp.core)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}
