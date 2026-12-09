# R8/ProGuard 规则 —— SubPlayer

# Media3 / ExoPlayer 保持类名（反射/序列化）
-keep class androidx.media3.** { *; }

# MPV AAR（is.xyz.mpv）—— JNI 绑定类不可混淆
-keep class is.xyz.mpv.** { *; }

# OkHttp / smbj 等反射敏感库
-dontwarn okhttp3.**
-dontwarn com.hierynomus.**
-dontwarn org.slf4j.**
-dontwarn commons-net.**
-dontwarn org.apache.commons.**

# smbj 依赖的 mbassy 事件总线引用 javax.el（运行时不用，R8 缺类）
-dontwarn javax.el.**
-dontwarn net.engio.mbassy.**
-dontwarn com.hierynomus.msdtyp.**
-dontwarn com.hierynomus.smbj.**

# JSON 序列化数据类保持
-keep class com.subplayer.app.data.** { *; }

# 通用
-keepattributes *Annotation*
-keepattributes Signature
-keepattributes SourceFile,LineNumberTable
