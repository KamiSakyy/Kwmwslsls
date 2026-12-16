package ru.kwmwslsls.tsuyu;

import android.content.Context;
import android.net.Uri;

import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.database.StandaloneDatabaseProvider;
import androidx.media3.datasource.cache.CacheDataSource;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.cache.Cache;
import androidx.media3.datasource.cache.NoOpCacheEvictor;
import androidx.media3.datasource.cache.SimpleCache;
import androidx.media3.exoplayer.offline.Download;
import androidx.media3.exoplayer.offline.DownloadCursor;
import androidx.media3.exoplayer.offline.DownloadManager;
import androidx.media3.exoplayer.offline.DownloadRequest;

import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class DownloadCenter {
    private static final String CACHE_DIR = "offline_media3";
    private static volatile DownloadManager manager;
    private static volatile Cache cache;
    private static volatile DataSource.Factory playerDataSource;
    private static StandaloneDatabaseProvider databaseProvider;
    private static final ExecutorService DOWNLOAD_EXECUTOR = Executors.newFixedThreadPool(2);

    private DownloadCenter() { }

    public static synchronized DownloadManager manager(Context context) {
        if (manager != null) return manager;
        Context app = context.getApplicationContext();
        databaseProvider = new StandaloneDatabaseProvider(app);
        cache = new SimpleCache(new File(app.getFilesDir(), CACHE_DIR), new NoOpCacheEvictor(), databaseProvider);
        DefaultHttpDataSource.Factory upstream = httpFactory();
        manager = new DownloadManager(app, databaseProvider, cache, upstream, DOWNLOAD_EXECUTOR);
        manager.setMaxParallelDownloads(2);
        manager.setMinRetryCount(3);
        manager.resumeDownloads();
        return manager;
    }

    public static DataSource.Factory playerDataSource(Context context) {
        manager(context);
        if (playerDataSource == null) {
            synchronized (DownloadCenter.class) {
                if (playerDataSource == null) {
                    playerDataSource = new CacheDataSource.Factory()
                            .setCache(cache)
                            .setUpstreamDataSourceFactory(new DefaultDataSource.Factory(context.getApplicationContext(), httpFactory()))
                            .setCacheWriteDataSinkFactory(null)
                            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR);
                }
            }
        }
        return playerDataSource;
    }

    public static DownloadRequest buildRequest(Title title, String url, int season, int episode) throws Exception {
        if (!isDirectMediaUrl(url)) throw new IllegalArgumentException("Источник не отдаёт прямой MP4/HLS-файл");
        String id = "tsuyu-" + sha256(title.stableKey() + "|" + season + "|" + episode + "|" + url).substring(0, 32);
        String lower = url.toLowerCase();
        String mime = lower.contains(".m3u8") ? MimeTypes.APPLICATION_M3U8
                : lower.contains(".mpd") ? MimeTypes.APPLICATION_MPD : MimeTypes.VIDEO_MP4;
        JSONObject metadata = new JSONObject();
        metadata.put("title", title.title);
        metadata.put("titleJson", title.toJson().toString());
        metadata.put("season", season);
        metadata.put("episode", episode);
        return new DownloadRequest.Builder(id, Uri.parse(url))
                .setMimeType(mime)
                .setData(metadata.toString().getBytes(StandardCharsets.UTF_8))
                .build();
    }

    public static void enqueue(Context context, Title title, String url, int season, int episode) throws Exception {
        DownloadRequest request = buildRequest(title, url, season, episode);
        androidx.media3.exoplayer.offline.DownloadService.sendAddDownload(
                context, TsuyuDownloadService.class, request, false);
    }

    public static boolean isDirectMediaUrl(String raw) {
        if (raw == null || raw.trim().isEmpty()) return false;
        Uri uri = Uri.parse(raw);
        if (!"https".equalsIgnoreCase(uri.getScheme())) return false;
        String path = uri.getPath() == null ? "" : uri.getPath().toLowerCase();
        return path.endsWith(".mp4") || path.endsWith(".m3u8") || path.endsWith(".mpd")
                || path.endsWith(".m4v") || path.endsWith(".webm") || path.endsWith(".mkv");
    }

    public static List<Download> all(Context context) {
        List<Download> out = new ArrayList<>();
        DownloadCursor cursor = null;
        try {
            cursor = manager(context).getDownloadIndex().getDownloads();
            while (cursor.moveToNext()) out.add(cursor.getDownload());
        } catch (Exception ignored) {
        } finally {
            if (cursor != null) cursor.close();
        }
        return out;
    }

    public static void remove(Context context, String id) {
        androidx.media3.exoplayer.offline.DownloadService.sendRemoveDownload(
                context, TsuyuDownloadService.class, id, false);
    }

    public static String savedTitle(Download download) {
        try {
            JSONObject data = new JSONObject(new String(download.request.data, StandardCharsets.UTF_8));
            return data.optString("title", "Видео");
        } catch (Exception ignored) { return "Видео"; }
    }

    public static Title savedTitleModel(Download download) {
        try {
            JSONObject data = new JSONObject(new String(download.request.data, StandardCharsets.UTF_8));
            return Title.fromJson(new JSONObject(data.optString("titleJson", "{}")));
        } catch (Exception ignored) {
            Title fallback = new Title();
            fallback.title = savedTitle(download);
            return fallback;
        }
    }

    public static int savedSeason(Download download) {
        try { return new JSONObject(new String(download.request.data, StandardCharsets.UTF_8)).optInt("season", 1); }
        catch (Exception ignored) { return 1; }
    }

    public static int savedEpisode(Download download) {
        try { return new JSONObject(new String(download.request.data, StandardCharsets.UTF_8)).optInt("episode", 1); }
        catch (Exception ignored) { return 1; }
    }

    public static String formatState(Download download) {
        if (download.state == Download.STATE_COMPLETED) return "Загружено · офлайн";
        if (download.state == Download.STATE_DOWNLOADING) {
            float percent = download.getPercentDownloaded();
            return percent == C.PERCENTAGE_UNSET ? "Загрузка" : "Загрузка · " + Math.round(percent) + "%";
        }
        if (download.state == Download.STATE_QUEUED) return "В очереди";
        if (download.state == Download.STATE_FAILED) return "Не удалось загрузить";
        if (download.state == Download.STATE_REMOVING) return "Удаление";
        return "Ожидание";
    }

    private static DefaultHttpDataSource.Factory httpFactory() {
        return new DefaultHttpDataSource.Factory()
                .setUserAgent("TSUYU Android/1.0")
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(12000)
                .setReadTimeoutMs(18000);
    }

    private static String sha256(String value) throws Exception {
        byte[] bytes = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        StringBuilder out = new StringBuilder();
        for (byte b : bytes) out.append(String.format(java.util.Locale.ROOT, "%02x", b));
        return out.toString();
    }
}
