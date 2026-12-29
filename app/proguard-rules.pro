# Preserve line numbers and annotations for readable crash traces and Compose/Coroutines metadata
-keepattributes SourceFile,LineNumberTable,*Annotation*,Signature,InnerClasses,EnclosingMethod
-renamesourcefileattribute SourceFile

# Entry point invoked reflectively via `/system/bin/app_process` in root mode
-keep class com.antigravity.mobile.core.TaskLayerCapture {
    public static void main(java.lang.String[]);
    *;
}
-keep class com.antigravity.mobile.core.RootVirtualDisplayDaemon {
    public static void main(java.lang.String[]);
    *;
}

# Android components referenced from Manifest / XML
-keep class com.antigravity.mobile.MainActivity { *; }
-keep class com.antigravity.mobile.LiveTaskOverlayActivity { *; }
-keep class com.antigravity.mobile.core.AgyEngineService { *; }
-keep class com.antigravity.mobile.core.AgyAccessibilityService { *; }

# Keep enums decoded via Enum.valueOf() in AppPrefs
-keepclassmembers enum com.antigravity.mobile.core.* {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Avoid R8 errors on guarded Android 16 / hidden API calls
-dontwarn android.app.Notification$ProgressStyle
-dontwarn android.app.IActivityTaskManager
-dontwarn android.os.ServiceManager
