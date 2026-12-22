# Keep the Java launcher entry point and its Android-created constructor.
-keep public class ru.kwmwslsls.tsuyu.MainActivity { public <init>(); }

# Preserve names for Python interop and readable release crash traces.
-keepattributes *Annotation*,SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
