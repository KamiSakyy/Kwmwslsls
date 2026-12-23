-keep public class app.circlestudio.creator.MainActivity { public <init>(); }
-keep public class app.circlestudio.creator.RoundFileProvider { public <init>(); }
-keepattributes *Annotation*,SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
# Okio references the optional JSR-305 annotation API only for nullability metadata.
-dontwarn javax.annotation.**

# MP4 boxes used by Telegram's MP4Builder.
-keep class com.coremedia.** { *; }
-keep class com.googlecode.mp4parser.** { *; }
-keep class com.mp4parser.** { *; }
-dontwarn com.coremedia.**
-dontwarn com.googlecode.mp4parser.**
-dontwarn com.mp4parser.**
-dontwarn org.aspectj.**
# Entry point of the emulator export check.
-keep class app.circlestudio.creator.CircleComposer { *; }
-keep interface app.circlestudio.creator.CircleComposer$Progress { *; }
