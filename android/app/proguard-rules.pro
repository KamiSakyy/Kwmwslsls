# Entry points are declared in the manifest; Media3 ships its own consumer rules.
# Keep the download service discoverable by Android's service manager.
-keep public class ru.kwmwslsls.tsuyu.TsuyuDownloadService extends androidx.media3.exoplayer.offline.DownloadService { *; }

# The app uses platform org.json and no reflection-based serialization.
