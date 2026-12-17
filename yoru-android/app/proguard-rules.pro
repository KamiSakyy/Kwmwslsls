# Tsuyu ProGuard / R8 Hardening Configuration
-optimizationpasses 5
-mergeinterfacesaggressively
-dontusemixedcaseclassnames
-allowaccessmodification
-renamesourcefileattribute ''
-keepattributes !SourceFile,!LineNumberTable,!LocalVariableTable,!LocalVariableTypeTable,!MethodParameters,!Signature,!Deprecated,!EnclosingMethod,!InnerClasses

# Package hierarchy flattening & class repackaging into package 'a'
-repackageclasses 'a'
-flattenpackagehierarchy 'a'
-overloadaggressively
-dontpreverify

# SSL Pinning preservation
-keep class okhttp3.CertificatePinner { *; }
-keepclassmembers class okhttp3.CertificatePinner$Builder {
    public okhttp3.CertificatePinner$Builder add(java.lang.String, java.lang.String[]);
    public okhttp3.CertificatePinner build();
}

# Strip all logging and standard output calls
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int e(...);
    public static int wtf(...);
    public static java.lang.String getStackTraceString(java.lang.Throwable);
}
-assumenosideeffects class java.lang.System {
    public static final java.io.PrintStream out;
    public static final java.io.PrintStream err;
}
-assumenosideeffects class java.io.PrintStream {
    public void println(...);
    public void print(...);
    public void printf(...);
    public java.io.PrintStream format(...);
}
-assumenosideeffects class java.lang.Throwable {
    public void printStackTrace();
}

# Native bridge and JNI entry points
-keep class com.tsuyu.line.ImgProc {
    public static native java.lang.String[] table();
}
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}

# Webview JavascriptInterface bindings
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Keep exception classes for runtime type safety
-keepclassmembers class * extends java.lang.Throwable { *; }

# Keep XML-inflated views, CoordinatorLayout behaviors, Material inflater, and ViewBinding
-keep class * extends androidx.coordinatorlayout.widget.CoordinatorLayout$Behavior { *; }
-keep class com.google.android.material.theme.MaterialComponentsViewInflater { *; }
-keep class com.tsuyu.line.ShimmerView { *; }
-keep class com.tsuyu.line.Ui$Icon { *; }
-keep class com.tsuyu.line.Anime4KGLSurfaceView { *; }
-keep class com.tsuyu.line.databinding.** { *; }
-keepclassmembers class * extends android.view.View {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
}

# Suppress harmless warnings for optional third-party integrations
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn org.json.**
-dontwarn org.jsoup.**
-dontwarn androidx.**
-dontwarn com.google.android.material.**
-dontwarn com.google.errorprone.**
-dontwarn kotlin.**
-dontwarn javax.annotation.**
-dontwarn java.net.http.**
-dontwarn org.brotli.**
