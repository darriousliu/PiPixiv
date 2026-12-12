# Add project specific ProGuard rules here.
# Conscrypt 反射读取此策略；丢失该方法会导致 ECH 未启用。
-keep,allowoptimization class com.mrl.pixiv.common.network.PixivEchTrustManager {
    public org.conscrypt.NetworkSecurityPolicy getNetworkSecurityPolicy();
}
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.kts.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile

-assumenosideeffects public class androidx.compose.runtime.ComposerKt {

   boolean isTraceInProgress();

   void traceEventStart(int,int,int,java.lang.String);

   void traceEventEnd();

}

-keep class de.jensklingenberg.ktorfit.** { *; }
-keepclassmembers class de.jensklingenberg.ktorfit.** { *; }

-keep class com.mrl.pixiv.common.network.ApiClient
-keep class com.mrl.pixiv.common.network.AuthClient
-keep class com.mrl.pixiv.common.network.ImageClient
-keep class com.mrl.pixiv.common.network.WebClient

# 规避 Compose Foundation 1.13.x 多列瀑布流 CacheWindow 在数据集缩容后的越界崩溃（PIPIXIV-3S）
-assumevalues class androidx.compose.foundation.ComposeFoundationFlags {
    public static boolean isUsingCacheWindowInStaggeredGrids return false;
}

# JNI 按完整类名和方法名绑定本地漫画识别入口。
-keep class com.mrl.pixiv.common.repository.manga.MangaOrt { native <methods>; }

# FOSS 变体使用官方 ONNX Runtime Java API；libonnxruntime4j_jni.so 会通过 JNI FindClass 反射构造结果、元数据与异常等类型，保留该包及其成员以避免 R8 混淆或裁剪。
-keep class ai.onnxruntime.** { *; }
