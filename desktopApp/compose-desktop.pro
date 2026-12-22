-ignorewarnings
-keepattributes SourceFile,LineNumberTable,SourceDebugExtension
-allowaccessmodification
-repackageclasses

-keep class de.jensklingenberg.ktorfit.** { *; }
-keepclassmembers class de.jensklingenberg.ktorfit.** { *; }

-keep class com.mrl.pixiv.common.network.ApiClient
-keep class com.mrl.pixiv.common.network.AuthClient
-keep class com.mrl.pixiv.common.network.ImageClient
-keep class com.mrl.pixiv.common.network.WebClient

-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

-keepclassmembers interface com.ctrip.flight.mmkv.MMKVInternalLog { *; }

# androidx sqlite
-keep class androidx.sqlite.SQLiteException
-keep class androidx.sqlite.driver.bundled.** { *; }

# JNA
-keep class com.sun.jna.* { *; }
-keep class * extends com.sun.jna.* { *; }
-keepclassmembers class * extends com.sun.jna.* { public *; }

# FileKit's XDG portal uses D-Bus proxy interfaces. Their methods are wire
# protocol names, and dbus-java rejects interfaces repackaged into the root.
-keep interface * extends org.freedesktop.dbus.interfaces.DBusInterface {
    public <methods>;
}
-keep interface org.freedesktop.dbus.interfaces.DBusInterface {
    public <methods>;
}
# FileKit locates these public signal handlers by name, including inherited ones.
-keepclassmembers class org.freedesktop.dbus.connections.** {
    java.lang.AutoCloseable addGenericSigHandler(org.freedesktop.dbus.matchrules.DBusMatchRule, org.freedesktop.dbus.interfaces.DBusSigHandler);
    java.lang.AutoCloseable addSigHandler(org.freedesktop.dbus.matchrules.DBusMatchRule, org.freedesktop.dbus.interfaces.DBusSigHandler);
}
# dbus-java 通过 ServiceLoader 按全限定名加载传输提供者（如 NativeTransportProvider），
# 在开启混淆与 -repackageclasses 时必须保留 SPI 接口名与实现类无参构造函数（PIPIXIV-4J）。
-keep interface org.freedesktop.dbus.spi.transport.ITransportProvider { *; }
-keep class * implements org.freedesktop.dbus.spi.transport.ITransportProvider {
    public <init>();
}
# dbus-java 反射读取 Struct/Tuple（如 FileKit XDG 文件过滤器的 Pair）的 @Position 字段与构造函数，
# 并通过 Class.forName、注解反射与 getEnclosingClass()/getSimpleName() 构造和匹配 DBusSignal 及 org.freedesktop.dbus.errors 异常类型。
-keep class org.freedesktop.dbus.annotations.** { *; }
-keep class * extends org.freedesktop.dbus.Container {
    <init>(...);
    @org.freedesktop.dbus.annotations.Position <fields>;
}
-keep class * extends org.freedesktop.dbus.messages.DBusSignal {
    <init>(...);
    public <fields>;
}
-keep class org.freedesktop.dbus.errors.** {
    public <init>(...);
}
# DBusConnection.connectImpl() 通过 DBusMatchRuleBuilder.withType(DBus.NameAcquired.class) 调用
# getEnclosingClass() 与 getSimpleName()；缺少 InnerClasses/EnclosingMethod 会抛出 DBusException，
# 导致 FileKit 误判 XDG Portal 不可用并回退到不支持 Wayland 父窗口的 AWT 对话框（PIPIXIV-4K）。
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault,Signature,InnerClasses,EnclosingMethod

# -printmapping mappings-desktop-currentOS.txt

-printconfiguration build/compose/binaries/main-release/proguard/configuration.txt
-printmapping build/compose/binaries/main-release/proguard/mapping.txt
-printseeds build/compose/binaries/main-release/proguard/seeds.txt
-printusage build/compose/binaries/main-release/proguard/usage.txt
# Conscrypt 反射读取此策略；丢失该方法会导致 ECH 未启用。
-keep class org.conscrypt.** { *; }
-keep,allowoptimization class com.mrl.pixiv.common.network.PixivEchTrustManager {
    public org.conscrypt.NetworkSecurityPolicy getNetworkSecurityPolicy();
}

# 桌面端使用 ONNX Runtime Java API；原生 JNI 库会通过 FindClass 反射构造结果、元数据与异常等类型，保留该包及其成员以避免 ProGuard 混淆或裁剪。
-keep class ai.onnxruntime.** { *; }
