# Keep AccessibilityService, NotificationListenerService, and Shizuku binder entry points
-keep class com.meego.launcher.service.** { *; }
-keep class rikka.shizuku.** { *; }
-dontwarn rikka.shizuku.**
