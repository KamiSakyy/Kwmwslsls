# Android entry points and services: retain the constructors/fields Android can instantiate.
-keep public class ru.kwmwslsls.tsuyu.TsuyuDownloadService extends androidx.media3.exoplayer.offline.DownloadService { *; }
-keep public class ru.kwmwslsls.tsuyu.MainActivity extends androidx.appcompat.app.AppCompatActivity { *; }
-keep public class ru.kwmwslsls.tsuyu.DetailActivity extends androidx.appcompat.app.AppCompatActivity { *; }
-keep public class ru.kwmwslsls.tsuyu.PlayerActivity extends androidx.appcompat.app.AppCompatActivity { *; }
-keep public class ru.kwmwslsls.tsuyu.RoomActivity extends androidx.appcompat.app.AppCompatActivity { *; }

# The WebView calls Java methods by name, including in release builds.
-keepattributes *Annotation*
-keepclassmembers class * { @android.webkit.JavascriptInterface <methods>; }
-keep public class ru.kwmwslsls.tsuyu.PlayerActivity$StreamBridge { public <methods>; }

# XML LayoutInflater instantiates this custom view and its constructors.
-keep public class ru.kwmwslsls.tsuyu.VideoSurface { public <init>(android.content.Context); public <init>(android.content.Context, android.util.AttributeSet); public <init>(android.content.Context, android.util.AttributeSet, int); }

# Keep Media3 factories and downloaders instantiated reflectively by DefaultMediaSourceFactory / DefaultDownloaderFactory.
-keep class androidx.media3.exoplayer.hls.HlsMediaSource$Factory { <init>(...); }
-keep class androidx.media3.exoplayer.dash.DashMediaSource$Factory { <init>(...); }
-keep class androidx.media3.exoplayer.source.ProgressiveMediaSource$Factory { <init>(...); }
-keep class androidx.media3.exoplayer.hls.offline.HlsDownloader { <init>(...); }
-keep class androidx.media3.exoplayer.dash.offline.DashDownloader { <init>(...); }

# Media3, Material, Glide and OkHttp provide their own consumer rules. Keep useful
# crash stack traces without keeping entire application models or external libraries.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
