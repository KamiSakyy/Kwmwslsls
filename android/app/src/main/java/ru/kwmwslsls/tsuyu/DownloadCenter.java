package ru.kwmwslsls.tsuyu;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.StatFs;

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
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public final class DownloadCenter {
    private static final String CACHE_DIR = "offline_media3";
    public static final long MAX_OFFLINE_STORAGE_BYTES = 4L * 1024L * 1024L * 1024L;
    private static volatile DownloadManager manager;
    private static volatile Cache cache;
    private static volatile DataSource.Factory playerDataSource;
    private static volatile Handler cachePolicyHandler;
    private static StandaloneDatabaseProvider databaseProvider;
    private static final LinkedHashMap<String, Download> DOWNLOAD_SNAPSHOT = new LinkedHashMap<>();
    private static final LinkedHashMap<String, Long> CACHE_REMOVALS_PENDING = new LinkedHashMap<>();
    private static final ExecutorService DOWNLOAD_EXECUTOR = Executors.newFixedThreadPool(2);
    private static final ExecutorService CACHE_POLICY_EXECUTOR = Executors.newSingleThreadExecutor();
    private static final AtomicBoolean CACHE_TRIM_SCHEDULED = new AtomicBoolean();
    private static final DownloadManager.Listener CACHE_POLICY_LISTENER = new DownloadManager.Listener() {
        @Override public void onInitialized(DownloadManager downloadManager) {
            refreshDownloadSnapshot(downloadManager);
            scheduleCacheLimitEnforcement(downloadManager);
        }
        @Override public void onDownloadChanged(DownloadManager downloadManager, Download download, Exception error) {
            synchronized (DOWNLOAD_SNAPSHOT) {
                DOWNLOAD_SNAPSHOT.put(download.request.id, download);
            }
            scheduleCacheLimitEnforcement(downloadManager);
        }
        @Override public void onDownloadRemoved(DownloadManager downloadManager, Download download) {
            synchronized (DOWNLOAD_SNAPSHOT) {
                DOWNLOAD_SNAPSHOT.remove(download.request.id);
            }
            synchronized (CACHE_REMOVALS_PENDING) {
                CACHE_REMOVALS_PENDING.remove(download.request.id);
            }
            scheduleCacheLimitEnforcement(downloadManager);
        }
    };

    private DownloadCenter() { }

    public static synchronized DownloadManager manager(Context context) {
        if (manager != null) return manager;
        Context app = context.getApplicationContext();
        databaseProvider = new StandaloneDatabaseProvider(app);
        // Keep this durable store free of span-level LRU eviction: that can leave a completed
        // DownloadIndex entry pointing at missing media. Instead, enforce the 4 GiB policy by
        // removing whole oldest downloads through DownloadManager when the quota is exceeded.
        // The player datasource is read-only; only explicit offline requests write to this cache.
        cache = new SimpleCache(new File(app.getFilesDir(), CACHE_DIR), new NoOpCacheEvictor(), databaseProvider);
        DefaultHttpDataSource.Factory upstream = httpFactory();
        manager = new DownloadManager(app, databaseProvider, cache, upstream, DOWNLOAD_EXECUTOR);
        cachePolicyHandler = new Handler(manager.getApplicationLooper());
        manager.setMaxParallelDownloads(1);
        manager.setMinRetryCount(3);
        manager.addListener(CACHE_POLICY_LISTENER);
        if (manager.isInitialized()) refreshDownloadSnapshot(manager);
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
        StreamSniffer.Stream stream = StreamSniffer.inspect(url);
        if (stream == null) throw new IllegalArgumentException("Источник не отдаёт прямую MP4/HLS/DASH-ссылку");
        String id = "tsuyu-" + sha256(title.stableKey() + "|" + season + "|" + episode + "|" + url).substring(0, 32);
        String mime = stream.type == StreamSniffer.Type.HLS ? MimeTypes.APPLICATION_M3U8
                : stream.type == StreamSniffer.Type.DASH ? MimeTypes.APPLICATION_MPD : MimeTypes.VIDEO_MP4;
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
        return StreamSniffer.inspect(raw) != null;
    }

    public static long cacheBytes(Context context) {
        manager(context);
        return currentCacheBytes();
    }

    private static long currentCacheBytes() {
        Cache current = cache;
        return current == null ? 0L : Math.max(0L, current.getCacheSpace());
    }

    private static void refreshDownloadSnapshot(DownloadManager owner) {
        List<Download> loaded = new ArrayList<>();
        DownloadCursor cursor = null;
        try {
            cursor = owner.getDownloadIndex().getDownloads();
            while (cursor.moveToNext()) loaded.add(cursor.getDownload());
        } catch (Exception ignored) {
        } finally {
            if (cursor != null) cursor.close();
        }
        synchronized (DOWNLOAD_SNAPSHOT) {
            DOWNLOAD_SNAPSHOT.clear();
            for (Download item : loaded) DOWNLOAD_SNAPSHOT.put(item.request.id, item);
        }
    }

    private static void clearPendingCacheRemovals(List<String> ids) {
        synchronized (CACHE_REMOVALS_PENDING) {
            for (String id : ids) CACHE_REMOVALS_PENDING.remove(id);
        }
    }

    private static void scheduleCacheLimitEnforcement(DownloadManager owner) {
        if (currentCacheBytes() <= MAX_OFFLINE_STORAGE_BYTES
                || !CACHE_TRIM_SCHEDULED.compareAndSet(false, true)) return;
        try {
            CACHE_POLICY_EXECUTOR.execute(() -> {
                try {
                    List<Download> entries;
                    synchronized (DOWNLOAD_SNAPSHOT) {
                        entries = new ArrayList<>(DOWNLOAD_SNAPSHOT.values());
                    }
                    entries.sort(Comparator.comparingLong((Download item) -> item.updateTimeMs));
                    long pendingBytes = 0L;
                    synchronized (CACHE_REMOVALS_PENDING) {
                        for (long bytes : CACHE_REMOVALS_PENDING.values()) pendingBytes += Math.max(0L, bytes);
                    }
                    long projectedBytes = Math.max(0L, currentCacheBytes() - pendingBytes);
                    List<String> removeIds = new ArrayList<>();
                    for (Download item : entries) {
                        if (projectedBytes <= MAX_OFFLINE_STORAGE_BYTES) break;
                        if (item.state != Download.STATE_COMPLETED && item.state != Download.STATE_FAILED) continue;
                        long bytes = Math.max(0L, item.getBytesDownloaded());
                        if (bytes == 0L) continue;
                        synchronized (CACHE_REMOVALS_PENDING) {
                            if (CACHE_REMOVALS_PENDING.containsKey(item.request.id)) continue;
                            CACHE_REMOVALS_PENDING.put(item.request.id, bytes);
                        }
                        removeIds.add(item.request.id);
                        projectedBytes = Math.max(0L, projectedBytes - bytes);
                    }
                    if (projectedBytes > MAX_OFFLINE_STORAGE_BYTES) {
                        for (Download item : entries) {
                            if (projectedBytes <= MAX_OFFLINE_STORAGE_BYTES) break;
                            if (item.state != Download.STATE_DOWNLOADING && item.state != Download.STATE_STOPPED) continue;
                            long bytes = Math.max(0L, item.getBytesDownloaded());
                            if (bytes == 0L) continue;
                            synchronized (CACHE_REMOVALS_PENDING) {
                                if (CACHE_REMOVALS_PENDING.containsKey(item.request.id)) continue;
                                CACHE_REMOVALS_PENDING.put(item.request.id, bytes);
                            }
                            removeIds.add(item.request.id);
                            projectedBytes = Math.max(0L, projectedBytes - bytes);
                        }
                    }
                    Handler applicationHandler = cachePolicyHandler;
                    if (applicationHandler == null) {
                        clearPendingCacheRemovals(removeIds);
                        CACHE_TRIM_SCHEDULED.set(false);
                        return;
                    }
                    boolean posted = applicationHandler.post(() -> {
                        try {
                            if (manager != owner) {
                                clearPendingCacheRemovals(removeIds);
                                return;
                            }
                            for (String id : removeIds) owner.removeDownload(id);
                        } catch (RuntimeException ignored) {
                            clearPendingCacheRemovals(removeIds);
                        } finally {
                            CACHE_TRIM_SCHEDULED.set(false);
                        }
                    });
                    if (!posted) {
                        clearPendingCacheRemovals(removeIds);
                        CACHE_TRIM_SCHEDULED.set(false);
                    }
                } catch (RuntimeException ignored) {
                    CACHE_TRIM_SCHEDULED.set(false);
                }
            });
        } catch (RuntimeException ignored) {
            CACHE_TRIM_SCHEDULED.set(false);
        }
    }

    public static long availableBytes(Context context) {
        return new StatFs(context.getApplicationContext().getFilesDir().getAbsolutePath()).getAvailableBytes();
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
