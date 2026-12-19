# 保留 Koin 生成的模块引用
-keep class com.replica.app.di.** { *; }

# JNI 桥接类名必须保持（native 侧按名字查找）
-keep class com.replica.core.mpv.MPVLib { *; }
-keep class com.replica.core.mpv.MPVLib$* { *; }
# libmpv-android 的 JNI 绑定：native 侧按类名/方法名回调 event/eventProperty/logMessage
-keep class dev.jdtech.mpv.** { *; }
-keepclasseswithmembernames class dev.jdtech.mpv.** {
    native <methods>;
}
-keepclasseswithmembernames,allowshrinking,allowoptimization class * {
    native <methods>;
}

# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-keepclassmembers class com.replica.**$$serializer { *; }
-keepclasseswithmembers class com.replica.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# ---- 第三方可选依赖的缺失类（R8 会当作错误，实际运行时不加载） ----
# net.engio.mbassy（smbj 的依赖）的 EL 表达式支持；SMB 认证不用 EL，类路径里没有 javax.el
-dontwarn javax.el.**
# smbj 的 SPNEGO/GSS 认证支持；Android 运行时没有 org.ietf.jgss
-dontwarn org.ietf.jgss.**
# jsch 与 bcprov 的一些可选依赖（OSGi / javax.naming 等）
-dontwarn org.osgi.**
-dontwarn javax.naming.**
-dontwarn javax.xml.bind.**
-dontwarn org.apache.logging.log4j.**
-dontwarn org.slf4j.**
-dontwarn org.bouncycastle.**

# 保留网络协议客户端与反射入口（协议适配的类名/构造会被按名字找）
-keep class com.replica.core.network.client.** { *; }
-keep class com.replica.core.network.model.** { *; }
# Room 生成的实现类
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao class * { *; }
# Compose 编译器生成的 composer 调用有反射/入口保护需求，保留 kotlin metadata
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations, RuntimeVisibleTypeAnnotations
