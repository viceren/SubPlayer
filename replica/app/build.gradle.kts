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
        // 打包 ABI：真机 arm64-v8a + 模拟器 x86_64（mpv 原生库覆盖四种，这里裁掉 32 位）
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
        // 保留 NetworkStreamingProvider 的 authority 常量来源
        resValue("string", "network_streaming_authority", "com.replica.subplayer.networkstreaming")
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            // 体积治理：R8 压缩 + 资源缩减 + 不做全量 ABI 拆分（仅 arm64-v8a 项目偏好）
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    buildFeatures { compose = true }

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

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:data"))
    implementation(project(":core:network"))
    implementation(project(":core:download"))
    implementation(project(":core:subtitle"))
    implementation(project(":core:ai"))
    implementation(project(":core:mpv"))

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
