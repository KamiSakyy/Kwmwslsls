-keep public class app.circlestudio.creator.MainActivity { public <init>(); }
-keep public class app.circlestudio.creator.RoundFileProvider { public <init>(); }
-keepattributes *Annotation*,SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
# Okio references the optional JSR-305 annotation API only for nullability metadata.
-dontwarn javax.annotation.**
