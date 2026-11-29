# 手表端混淆规则

# 保留行号，便于崩溃定位
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# kotlinx.serialization 官方推荐规则：
# 保留 @Serializable 类的 Companion 与生成的序列化器，防止 R8 误删或重命名。
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault

-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}

# 保留序列化器构造与 write$Self 方法
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1>$serializer {
    <init>(...);
}

# Ktor / OkHttp 运行期可能反射访问的平台实现
-dontwarn org.slf4j.**
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Coil 网络层
-dontwarn coil3.network.ktor3.**
