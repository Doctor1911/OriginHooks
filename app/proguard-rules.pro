# Keep Modern Xposed (libxposed API 101) module, service, handlers, and TouchDot engine
-keep class com.originhooks.app.xposed.** { *; }
-keep class com.originhooks.app.touchdot.** { *; }
-keep class io.github.libxposed.** { *; }
-keep class org.luckypray.dexkit.** { *; }
-keep class com.originhooks.app.model.FeatureRegistry { *; }
-keep class com.originhooks.app.data.HookPreferences { *; }

-dontwarn io.github.libxposed.api.**
-dontwarn io.github.libxposed.annotation.**
-dontwarn org.luckypray.dexkit.**
-dontwarn android.os.SystemProperties
-adaptresourcefilecontents META-INF/xposed/java_init.list
