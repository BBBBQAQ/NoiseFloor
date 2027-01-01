-keepattributes *Annotation*

# 保留行号并统一源文件名，交付包开启 R8 后崩溃堆栈仍可读（配合 outputs/mapping/debug/mapping.txt 还原类名）
-renamesourcefileattribute SourceFile
-keepattributes SourceFile,LineNumberTable

# kotlinx-coroutines 通过反射查找 MainDispatcherFactory / 调试代理，保留 ServiceLoader 与工厂实现
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keepclassmembers class kotlinx.coroutines.** {
    volatile <fields>;
}
-dontwarn kotlinx.coroutines.**
