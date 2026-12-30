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

# Keep com.github.mwiede:jsch (com.jcraft.jsch.*): ciphers/KEX/signatures/userauth are
# instantiated reflectively via Class.forName(JSch.getConfig(...)), so R8 cannot trace them.
-keep class com.jcraft.jsch.** { *; }
# BouncyCastle backs JSch's Ed25519 / X25519 / ChaCha20 (com.jcraft.jsch.bc.*) on Android,
# where the JDK15+ jce EdDSA path is unavailable. Keep lightweight crypto params & engines.
-keep class org.bouncycastle.crypto.** { *; }
-keep class org.bouncycastle.math.ec.rfc7748.** { *; }
-keep class org.bouncycastle.math.ec.rfc8032.** { *; }
# Optional JSch logger bridges (not shipped)
-dontwarn org.apache.logging.log4j.**
-dontwarn org.slf4j.**
-dontwarn com.jcraft.jsch.bc.**
-dontwarn com.jcraft.jsch.jgss.**
-dontwarn com.jcraft.jsch.juz.**
-dontwarn com.jcraft.jsch.jzlib.**
-dontwarn org.bouncycastle.jsse.**
-dontwarn org.bouncycastle.pqc.**
-dontwarn org.ietf.jgss.**
-dontwarn com.jcraft.jzlib.**
-dontwarn com.sun.jna.**
-dontwarn org.newsclub.net.unix.**
-dontwarn javax.security.auth.kerberos.**
-dontwarn java.lang.invoke.MethodHandles**
