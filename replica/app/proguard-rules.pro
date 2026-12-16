# 保留 Koin 生成的模块引用
-keep class com.replica.app.di.** { *; }

# JNI 桥接类名必须保持（native 侧按名字查找）
-keep class com.replica.core.mpv.MPVLib { *; }
-keep class com.replica.core.mpv.MPVLib$* { *; }
-keepclasseswithmembernames,allowshrinking,allowoptimization class * {
    native <methods>;
}

# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-keepclassmembers class com.replica.**$$serializer { *; }
-keepclasseswithmembers class com.replica.** {
    kotlinx.serialization.KSerializer serializer(...);
}
