package com.mrl.pixiv.buildsrc;

import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.Enumeration;
import java.util.Map;
import java.util.TreeMap;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.Manifest;

/**
 * 独立进程字节码校验入口，使用纯 Java 编写以零外部依赖运行于 {@code java -Xverify:all} 子进程中。
 *
 * <p>逐个加载并触发链接（不执行静态初始化器 {@code <clinit>}）目标 JAR 中当前运行时可见的全部类，
 * 将发生的 {@link VerifyError} 或 {@link ClassFormatError} 按结构化格式输出到标准输出，供构建期自动修复与拦截。
 */
public final class DesktopProguardBytecodeVerifierMain {
    static final String FAIL_PREFIX = "VERIFY_FAIL\t";
    static final String SUMMARY_PREFIX = "VERIFY_SUMMARY\t";
    private static final String VERSIONS_PREFIX = "META-INF/versions/";
    private static final String CLASS_SUFFIX = ".class";

    private DesktopProguardBytecodeVerifierMain() {}

    public static void main(String[] args) throws Exception {
        if (args.length != 1) {
            System.err.println("用法：DesktopProguardBytecodeVerifierMain <jarPath>");
            System.exit(2);
        }
        File jar = new File(args[0]);
        if (!jar.isFile()) {
            System.err.println("目标 JAR 不存在：" + jar.getAbsolutePath());
            System.exit(2);
        }

        Map<String, String> classToEntry = collectLoadableClasses(jar);
        int verifiedCount = 0;
        int skippedLinkageCount = 0;
        int failureCount = 0;

        try (URLClassLoader loader = new URLClassLoader(
                new URL[]{jar.toURI().toURL()},
                ClassLoader.getPlatformClassLoader()
        )) {
            for (Map.Entry<String, String> item : classToEntry.entrySet()) {
                String className = item.getKey();
                String entryPath = item.getValue();
                try {
                    Class<?> clazz = Class.forName(className, false, loader);
                    // getDeclaredMethods 会在 HotSpot 中触发类链接与完整字节码校验，但不会执行 <clinit>。
                    clazz.getDeclaredMethods();
                    verifiedCount++;
                } catch (UnsupportedClassVersionError ignored) {
                    skippedLinkageCount++;
                } catch (VerifyError | ClassFormatError error) {
                    failureCount++;
                    System.out.println(
                            FAIL_PREFIX
                                    + entryPath
                                    + "\t"
                                    + className
                                    + "\t"
                                    + error.getClass().getName()
                                    + "\t"
                                    + sanitizeSingleLine(error.getMessage())
                    );
                } catch (LinkageError ignored) {
                    // 忽略可选平台类或未打包依赖引起的 NoClassDefFoundError 等非字节码损坏链接异常。
                    skippedLinkageCount++;
                }
            }
        }

        System.out.println(
                SUMMARY_PREFIX + verifiedCount + "\t" + skippedLinkageCount + "\t" + failureCount
        );
    }

    /**
     * 收集当前 JVM 版本下该 JAR 会实际加载的类映射（类名 -> ZIP 条目路径），支持 Multi-Release JAR。
     */
    private static Map<String, String> collectLoadableClasses(File jar) throws Exception {
        int runtimeFeature = Runtime.version().feature();
        Map<String, String> classToEntry = new TreeMap<>();
        Map<String, Integer> classVersion = new TreeMap<>();

        try (JarFile jarFile = new JarFile(jar, false)) {
            Manifest manifest = jarFile.getManifest();
            boolean isMultiRelease = manifest != null
                    && "true".equalsIgnoreCase(manifest.getMainAttributes().getValue("Multi-Release"));

            Enumeration<JarEntry> entries = jarFile.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                if (entry.isDirectory()) {
                    continue;
                }
                String name = entry.getName();
                if (!name.endsWith(CLASS_SUFFIX)) {
                    continue;
                }
                int entryVersion = 0;
                String relativeClassPath;
                if (name.startsWith("META-INF/")) {
                    if (!isMultiRelease || !name.startsWith(VERSIONS_PREFIX)) {
                        continue;
                    }
                    int slash = name.indexOf('/', VERSIONS_PREFIX.length());
                    if (slash <= VERSIONS_PREFIX.length()) {
                        continue;
                    }
                    try {
                        entryVersion = Integer.parseInt(name.substring(VERSIONS_PREFIX.length(), slash));
                    } catch (NumberFormatException ignored) {
                        continue;
                    }
                    if (entryVersion > runtimeFeature) {
                        continue;
                    }
                    relativeClassPath = name.substring(slash + 1);
                } else {
                    relativeClassPath = name;
                }

                if (relativeClassPath.equals("module-info.class")
                        || relativeClassPath.endsWith("/module-info.class")
                        || relativeClassPath.length() <= CLASS_SUFFIX.length()) {
                    continue;
                }

                String className = relativeClassPath
                        .substring(0, relativeClassPath.length() - CLASS_SUFFIX.length())
                        .replace('/', '.');
                Integer previousVersion = classVersion.get(className);
                if (previousVersion == null || entryVersion > previousVersion) {
                    classVersion.put(className, entryVersion);
                    classToEntry.put(className, name);
                }
            }
        }
        return classToEntry;
    }

    private static String sanitizeSingleLine(String message) {
        if (message == null || message.isEmpty()) {
            return "";
        }
        return message
                .replace('\t', ' ')
                .replace("\r\n", " | ")
                .replace('\n', ' ')
                .replace('\r', ' ');
    }
}
