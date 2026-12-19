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
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        // libmpv-android 自带 libc++_shared.so；与其它依赖的同名库冲突时只保留一份
        jniLibs.pickFirsts += listOf("**/libc++_shared.so")
    }
}

kotlin { jvmToolchain(17) }

dependencies {
    implementation(project(":core:common"))
    // 真实 libmpv 内核（libmpv.so + FFmpeg + libplayer JNI 桥，四种 ABI）。
    // 原先的 mpv_jni.c 空壳已移除：它只是不链接 libmpv 的占位实现。
    implementation(libs.libmpv)
    implementation(libs.kotlinx.coroutines.core)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
