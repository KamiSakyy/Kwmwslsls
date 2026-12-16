package ru.kwmwslsls.tsuyu;

import android.content.Context;
import android.net.Uri;
import android.webkit.CookieManager;

import androidx.media3.common.C;
import androidx.media3.database.StandaloneDatabaseProvider;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.cache.Cache;
import androidx.media3.datasource.cache.CacheDataSource;
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor;
import androidx.media3.datasource.cache.SimpleCache;
import androidx.media3.datasource.okhttp.OkHttpDataSource;
import androidx.media3.exoplayer.offline.Download;
import androidx.media3.exoplayer.offline.DownloadCursor;
import androidx.media3.exoplayer.offline.DownloadManager;
import androidx.media3.exoplayer.offline.DownloadRequest;
import androidx.media3.exoplayer.offline.DownloadService;

import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;

public final class DownloadCenter {
    private static final String CACHE_DIR = "offline_media3";
    private static final long CACHE_LIMIT = 4L * 1024 * 1024 * 1024;
    public static final int STOP_REASON_PAUSED = 1;
    private static final String USER_AGENT = DirectApis.MOBILE_CHROME_UA;
    private static final Map<String, Map<String, String>> HEADERS_BY_HOST = new ConcurrentHashMap<>();
    private static final Map<String, Map<String, String>> HEADERS_BY_URL = new ConcurrentHashMap<>();
    private static volatile Map<String, String> activeSessionHeaders = new LinkedHashMap<>();
    private static volatile DownloadManager manager;
    private static volatile Cache cache;
    private static volatile DataSource.Factory playerDataSource;
    private static volatile DataSource.Factory offlineDataSource;
    private static volatile OkHttpClient client;
    private static StandaloneDatabaseProvider databaseProvider;
    private static final ExecutorService DOWNLOAD_EXECUTOR = Executors.newFixedThreadPool(2);

    private DownloadCenter() { }

    public static synchronized DownloadManager manager(Context context) {
        if (manager != null) return manager;
        Context app = context.getApplicationContext();
        databaseProvider = new StandaloneDatabaseProvider(app);
        cache = new SimpleCache(new File(app.getFilesDir(), CACHE_DIR), new LeastRecentlyUsedCacheEvictor(CACHE_LIMIT), databaseProvider);
        manager = new DownloadManager(app, databaseProvider, cache, httpFactory(), DOWNLOAD_EXECUTOR);
        manager.setMaxParallelDownloads(2);
        manager.setMinRetryCount(3);
        manager.resumeDownloads();
        restoreHeaders();
        return manager;
    }

    public static DataSource.Factory playerDataSource(Context context) { return playerDataSource(context, false); }

    public static DataSource.Factory playerDataSource(Context context, boolean offline) {
        if (offline) {
            manager(context);
            if (offlineDataSource == null) synchronized (DownloadCenter.class) {
                if (offlineDataSource == null) offlineDataSource = new CacheDataSource.Factory()
                        .setCache(cache).setCacheWriteDataSinkFactory(null).setUpstreamDataSourceFactory(null);
            }
            return offlineDataSource;
        }
        try {
            manager(context);
            if (playerDataSource == null) synchronized (DownloadCenter.class) {
                if (playerDataSource == null) playerDataSource = new CacheDataSource.Factory()
                        .setCache(cache).setCacheWriteDataSinkFactory(null)
                        .setUpstreamDataSourceFactory(new DefaultDataSource.Factory(context.getApplicationContext(), httpFactory()))
                        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR);
            }
            return playerDataSource;
        } catch (Throwable ignored) {
            return new DefaultDataSource.Factory(context.getApplicationContext(), httpFactory());
        }
    }

    public static DownloadRequest buildRequest(Title title, String url, int season, int episode) throws Exception {
        return buildRequest(title, url, season, episode, null);
    }

    public static DownloadRequest buildRequest(Title title, String rawUrl, int season, int episode,
                                                StreamSniffer.Candidate candidate) throws Exception {
        String url = StreamUrl.mediaUrl(rawUrl, candidate == null ? "" : candidate.mime);
        StreamUrl.Kind kind = StreamUrl.kind(url, candidate == null ? "" : candidate.mime);
        if (!StreamUrl.downloadable(kind)) throw new IllegalArgumentException("Источник не отдаёт прямой MP4/HLS/DASH-файл");
        String id = "tsuyu-" + sha256(title.stableKey() + "|" + season + "|" + episode + "|" + url).substring(0, 32);
        JSONObject metadata = new JSONObject();
        metadata.put("title", title.title);
        metadata.put("titleJson", title.toCompactJson().toString());
        metadata.put("season", season);
        metadata.put("episode", episode);
        metadata.put("mime", StreamUrl.mime(kind));
        Map<String, String> headers = candidate == null ? headersFor(url) : candidate.headers();
        if (headers != null) for (Map.Entry<String, String> entry : headers.entrySet()) metadata.put(entry.getKey(), entry.getValue());
        registerHeaders(url, headers);
        return new DownloadRequest.Builder(id, Uri.parse(url))
                .setMimeType(StreamUrl.mime(kind))
                .setData(metadata.toString().getBytes(StandardCharsets.UTF_8))
                .build();
    }

    public static void enqueue(Context context, Title title, String url, int season, int episode) throws Exception {
        enqueue(context, title, url, season, episode, null);
    }

    public static void enqueue(Context context, Title title, String url, int season, int episode,
                              StreamSniffer.Candidate candidate) throws Exception {
        DownloadRequest request = buildRequest(title, url, season, episode, candidate);
        DownloadService.sendAddDownload(context, TsuyuDownloadService.class, request, true);
    }

    public static void registerHeaders(String url, Map<String, String> headers) {
        if (headers == null || headers.isEmpty()) return;
        String normalized = StreamUrl.normalize(url);
        if (normalized.isEmpty()) return;
        Map<String, String> safe = new LinkedHashMap<>();
        for (String name : new String[]{"Referer", "Origin", "User-Agent"}) {
            String value = StreamSniffer.header(headers, name);
            if (!value.trim().isEmpty()) safe.put(name, value);
        }
        if (safe.isEmpty()) return;
        HEADERS_BY_URL.put(normalized, safe);
        String host = StreamUrl.host(normalized);
        if (!host.isEmpty()) HEADERS_BY_HOST.put(host, safe);
        activeSessionHeaders = safe;
    }

    public static void setActiveSessionHeaders(Map<String, String> headers) {
        if (headers == null || headers.isEmpty()) return;
        Map<String, String> safe = new LinkedHashMap<>();
        for (String name : new String[]{"Referer", "Origin", "User-Agent"}) {
            String value = StreamSniffer.header(headers, name);
            if (!value.trim().isEmpty()) safe.put(name, value);
        }
        if (!safe.isEmpty()) activeSessionHeaders = safe;
    }

    public static Map<String, String> headersFor(String url) {
        Map<String, String> headers = HEADERS_BY_URL.get(StreamUrl.normalize(url));
        if (headers != null) return headers;
        headers = HEADERS_BY_HOST.get(StreamUrl.host(url));
        if (headers != null) return headers;
        return new LinkedHashMap<>(activeSessionHeaders);
    }

    public static boolean isDirectMediaUrl(String raw) { return StreamUrl.isDirect(raw); }

    public static List<Download> all(Context context) {
        List<Download> out = new ArrayList<>();
        DownloadCursor cursor = null;
        try {
            cursor = manager(context).getDownloadIndex().getDownloads();
            while (cursor.moveToNext()) out.add(cursor.getDownload());
        } catch (Exception ignored) { } finally { if (cursor != null) cursor.close(); }
        return out;
    }

    public static void remove(Context context, String id) {
        DownloadService.sendRemoveDownload(context, TsuyuDownloadService.class, id, false);
    }

    public static void toggle(Context context, Download download) {
        if (download.state == Download.STATE_FAILED) {
            DownloadService.sendAddDownload(context, TsuyuDownloadService.class, download.request, true);
        } else {
            int reason = download.state == Download.STATE_STOPPED ? Download.STOP_REASON_NONE : STOP_REASON_PAUSED;
            DownloadService.sendSetStopReason(context, TsuyuDownloadService.class, download.request.id, reason, reason == Download.STOP_REASON_NONE);
        }
    }

    public static String savedTitle(Download download) {
        try { return new JSONObject(new String(download.request.data, StandardCharsets.UTF_8)).optString("title", "Видео"); }
        catch (Exception ignored) { return "Видео"; }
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

    public static String savedMime(Download download) {
        try { return new JSONObject(new String(download.request.data, StandardCharsets.UTF_8)).optString("mime", ""); }
        catch (Exception ignored) { return ""; }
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
        if (download.state == Download.STATE_STOPPED) return "На паузе";
        return "Ожидание";
    }

    public static String formatBytes(long bytes) {
        if (bytes <= 0) return "";
        if (bytes >= 1024L * 1024 * 1024) return String.format(Locale.ROOT, "%.1f ГБ", bytes / (1024d * 1024 * 1024));
        if (bytes >= 1024L * 1024) return String.format(Locale.ROOT, "%.1f МБ", bytes / (1024d * 1024));
        return String.format(Locale.ROOT, "%.0f КБ", bytes / 1024d);
    }

    private static DataSource.Factory httpFactory() {
        if (client == null) synchronized (DownloadCenter.class) {
            if (client == null) client = new OkHttpClient.Builder()
                    .connectTimeout(12, TimeUnit.SECONDS).readTimeout(18, TimeUnit.SECONDS)
                    .followRedirects(true).followSslRedirects(false).retryOnConnectionFailure(true)
                    .addInterceptor(chain -> {
                        Request original = chain.request();
                        if (!"https".equalsIgnoreCase(original.url().scheme())) throw new IOException("HTTPS required");
                        Request.Builder request = original.newBuilder();
                        Map<String, String> headers = headersFor(original.url().toString());
                        for (Map.Entry<String, String> entry : headers.entrySet()) {
                            if (original.header(entry.getKey()) == null) request.header(entry.getKey(), entry.getValue());
                        }
                        if (original.header("User-Agent") == null) request.header("User-Agent", USER_AGENT);
                        if (original.header("Cookie") == null) {
                            try {
                                String cookie = CookieManager.getInstance().getCookie(original.url().toString());
                                if (cookie != null && !cookie.trim().isEmpty()) request.header("Cookie", cookie);
                            } catch (Throwable ignored) { }
                        }
                        return chain.proceed(request.build());
                    }).build();
        }
        return new OkHttpDataSource.Factory(client);
    }

    private static void restoreHeaders() {
        DownloadCursor cursor = null;
        try {
            cursor = manager.getDownloadIndex().getDownloads();
            while (cursor.moveToNext()) {
                Download download = cursor.getDownload();
                JSONObject data = new JSONObject(new String(download.request.data, StandardCharsets.UTF_8));
                Map<String, String> headers = new LinkedHashMap<>();
                for (String name : new String[]{"Referer", "Origin", "User-Agent"}) {
                    String value = data.optString(name, "");
                    if (!value.isEmpty()) headers.put(name, value);
                }
                registerHeaders(download.request.uri.toString(), headers);
            }
        } catch (Exception ignored) { } finally { if (cursor != null) cursor.close(); }
    }

    private static String sha256(String value) throws Exception {
        byte[] bytes = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        StringBuilder out = new StringBuilder();
        for (byte b : bytes) out.append(String.format(Locale.ROOT, "%02x", b));
        return out.toString();
    }
}
