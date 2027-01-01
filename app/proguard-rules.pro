# Keep Modern Xposed (libxposed API 101) module, service, handlers, and TouchDot engine
-keep class com.originhooks.app.xposed.** { *; }
-keep class com.originhooks.app.touchdot.** { *; }
-keep class com.originhooks.app.fingerprinticon.** { *; }
-keep class io.github.libxposed.** { *; }
-keep class org.luckypray.dexkit.** { *; }
-keep class com.originhooks.app.model.FeatureRegistry { *; }
-keep class com.originhooks.app.data.HookPreferences { *; }

-dontwarn io.github.libxposed.api.**
-dontwarn io.github.libxposed.annotation.**
-dontwarn org.luckypray.dexkit.**
-dontwarn android.os.SystemProperties
-dontwarn dev.rikka.tools.refine.**
-dontwarn org.lsposed.hiddenapibypass.**
-dontwarn com.highcapable.kavaref.**
-keep class org.lsposed.hiddenapibypass.** { *; }
-keep class dev.rikka.tools.refine.** { *; }
-adaptresourcefilecontents META-INF/xposed/java_init.list
