# Keep launcher services, Quick Settings tile, and Shizuku binder entry points
-keep class com.meego.launcher.service.** { *; }
-keep class rikka.shizuku.** { *; }
-dontwarn rikka.shizuku.**

# Strip verbose debug logs in release R8 builds
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
