package com.tsuyu.line;

import android.annotation.SuppressLint;
import android.content.Context;
import android.net.Uri;
import android.net.http.HttpEngine;
import android.os.Build;
import android.os.ext.SdkExtensions;
import androidx.media3.database.StandaloneDatabaseProvider;
import androidx.media3.datasource.*;
import androidx.media3.datasource.cache.*;
import androidx.media3.datasource.okhttp.OkHttpDataSource;
import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;
import okhttp3.Call;

public final class MediaCache {
    private static final String CHROME = Src.u(169);
    private final Context context;
    private final StandaloneDatabaseProvider database;
    private SimpleCache stream, offline;
    private volatile boolean engineChecked;
    private volatile HttpDataSource.Factory engineFactoryBase;
    private volatile String activeTransport = "okhttp";
    private volatile ExecutorService engineExecutor;

    public MediaCache(Context c) {
        context = c.getApplicationContext();
        database = new StandaloneDatabaseProvider(context);
    }

    public StandaloneDatabaseProvider database() {
        return database;
    }

    public String transportName() {
        ensureEngineChecked();
        return activeTransport;
    }

    public static String refererFor(String url) {
        if (url == null || url.isEmpty()) return Src.u(97);
        String lower = url.toLowerCase(Locale.ROOT);
        if (lower.contains(Src.u(132))) return Src.u(93);
        if (lower.contains(Src.u(124)) || lower.contains(Src.u(275)) || lower.contains(Src.u(263)) || lower.contains(Src.u(264)) || lower.contains(Src.u(265))) return Src.u(216);
        if (lower.contains(Src.u(266))) return Src.u(217);
        if (lower.contains(Src.u(94)) || lower.contains(Src.u(267)) || lower.contains(Src.u(268))) return Src.u(218);
        if (lower.contains(Src.u(277))) return Src.u(70);
        if (lower.contains(Src.u(270))) return Src.u(219);
        if (lower.contains(Src.u(125)) || lower.contains(Src.u(269))) return Src.u(15);
        if (lower.contains(Src.u(96)) || lower.contains(Src.u(112)) || lower.contains(Src.u(6)) || lower.contains(Src.u(126)) || lower.contains(Src.u(133))) return Src.u(97);
        return Src.u(97);
    }

    private static HashMap<String, String> buildHeaders(String referer) {
        HashMap<String, String> headers = new HashMap<>();
        headers.put("Accept-Language", "ru-RU,ru;q=0.9,en;q=0.5");
        headers.put("User-Agent", CHROME);
        if (referer != null && !referer.isEmpty()) {
            headers.put("Referer", referer);
            try {
                Uri u = Uri.parse(referer);
                if (u.getScheme() != null && u.getHost() != null) {
                    headers.put("Origin", u.getScheme() + "://" + u.getHost());
                }
            } catch (Exception ignored) {}
        }
        return headers;
    }

    private synchronized ExecutorService enginePool() {
        if (engineExecutor == null) {
            ThreadPoolExecutor exec = new ThreadPoolExecutor(
                    1, 4, 30L, TimeUnit.SECONDS,
                    new LinkedBlockingQueue<>(),
                    r -> {
                        Thread t = new Thread(r, "yoru-http-eng");
                        t.setDaemon(true);
                        return t;
                    }
            );
            exec.allowCoreThreadTimeOut(true);
            engineExecutor = exec;
        }
        return engineExecutor;
    }

    private void ensureEngineChecked() {
        if (engineChecked) return;
        synchronized (this) {
            if (engineChecked) return;
            engineChecked = true;
            try {
                if (Build.VERSION.SDK_INT >= 30 && SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S) >= 7) {
                    HttpDataSource.Factory built = HttpEngineFactoryHelper.create(context, enginePool(), CHROME);
                    if (built != null) {
                        engineFactoryBase = built;
                        activeTransport = "httpengine";
                        return;
                    }
                }
            } catch (Throwable ignored) {}
            activeTransport = "okhttp";
        }
    }

    @SuppressLint("NewApi")
    private static final class HttpEngineFactoryHelper {
        static HttpDataSource.Factory create(Context ctx, Executor exec, String ua) {
            HttpEngine engine = new HttpEngine.Builder(ctx)
                    .setEnableHttp2(true)
                    .setEnableQuic(true)
                    .setEnableBrotli(true)
                    .setEnableHttpCache(HttpEngine.Builder.HTTP_CACHE_DISABLED, 0)
                    .setUserAgent(ua)
                    .build();
            return new HttpEngineDataSource.Factory(engine, exec)
                    .setConnectionTimeoutMs(8000)
                    .setReadTimeoutMs(15000)
                    .setResetTimeoutOnRedirects(true);
        }
    }

    public HttpDataSource.Factory http() {
        return httpFor(Src.u(97));
    }

    public HttpDataSource.Factory httpFor(String referer) {
        HashMap<String, String> headers = buildHeaders(referer);
        ensureEngineChecked();
        HttpDataSource.Factory eng = engineFactoryBase;
        if (eng != null) {
            return new HeaderHttpDataSourceFactory(eng, headers);
        }
        try {
            return new OkHttpDataSource.Factory((Call.Factory) Net.mediaClient())
                    .setUserAgent(CHROME)
                    .setDefaultRequestProperties(headers);
        } catch (Throwable ignored) {
            return legacyHttpFor(referer);
        }
    }

    public DefaultHttpDataSource.Factory legacyHttpFor(String referer) {
        DefaultHttpDataSource.Factory factory = new DefaultHttpDataSource.Factory()
                .setUserAgent(CHROME)
                .setConnectTimeoutMs(8000)
                .setReadTimeoutMs(15000)
                .setAllowCrossProtocolRedirects(true);
        factory.setDefaultRequestProperties(buildHeaders(referer));
        return factory;
    }

    private static final class HeaderHttpDataSourceFactory implements HttpDataSource.Factory {
        private final HttpDataSource.Factory delegate;
        private volatile Map<String, String> headers;

        HeaderHttpDataSourceFactory(HttpDataSource.Factory delegate, Map<String, String> headers) {
            this.delegate = delegate;
            this.headers = new HashMap<>(headers);
        }

        @Override
        public HttpDataSource createDataSource() {
            HttpDataSource ds = delegate.createDataSource();
            Map<String, String> snapshot = headers;
            for (Map.Entry<String, String> entry : snapshot.entrySet()) {
                ds.setRequestProperty(entry.getKey(), entry.getValue());
            }
            return ds;
        }

        @Override
        public HttpDataSource.Factory setDefaultRequestProperties(Map<String, String> defaultRequestProperties) {
            this.headers = new HashMap<>(defaultRequestProperties);
            return this;
        }
    }

    public DataSource.Factory dynamicHttpFactory(String fallbackReferer) {
        final String genericRef = Src.u(97);
        return () -> new DataSource() {
            private final ArrayList<TransferListener> listeners = new ArrayList<>();
            private DataSource delegate;

            @Override
            public void addTransferListener(TransferListener transferListener) {
                if (transferListener == null) return;
                listeners.add(transferListener);
                if (delegate != null) delegate.addTransferListener(transferListener);
            }

            @Override
            public long open(DataSpec dataSpec) throws IOException {
                String uriStr = dataSpec.uri != null ? dataSpec.uri.toString() : "";
                String ref = refererFor(uriStr);
                if (genericRef.equals(ref) && fallbackReferer != null && !fallbackReferer.isEmpty()) {
                    ref = fallbackReferer;
                }
                delegate = httpFor(ref).createDataSource();
                for (TransferListener l : listeners) delegate.addTransferListener(l);
                return delegate.open(dataSpec);
            }

            @Override
            public int read(byte[] buffer, int offset, int length) throws IOException {
                return delegate == null ? -1 : delegate.read(buffer, offset, length);
            }

            @Override
            public Uri getUri() {
                return delegate == null ? null : delegate.getUri();
            }

            @Override
            public Map<String, List<String>> getResponseHeaders() {
                return delegate == null ? Collections.emptyMap() : delegate.getResponseHeaders();
            }

            @Override
            public void close() throws IOException {
                if (delegate != null) {
                    try { delegate.close(); } finally { delegate = null; }
                }
            }
        };
    }

    public synchronized SimpleCache offline() {
        if (offline == null) {
            offline = new SimpleCache(new File(context.getFilesDir(), "offline-media"), new NoOpCacheEvictor(), database);
        }
        return offline;
    }

    public synchronized SimpleCache temporary() {
        if (stream == null) {
            try {
                stream = new SimpleCache(new File(context.getCacheDir(), "video"), new LeastRecentlyUsedCacheEvictor(256L * 1024 * 1024), database);
            } catch (Throwable t) {
                return null;
            }
        }
        return stream;
    }

    public DataSource.Factory upstreamFactoryFor(String url) {
        return new DefaultDataSource.Factory(context, dynamicHttpFactory(refererFor(url)));
    }

    public DataSource.Factory onlineFactory() {
        return onlineFactoryFor("");
    }

    public DataSource.Factory onlineFactoryFor(String url) {
        DataSource.Factory upstream = upstreamFactoryFor(url);
        SimpleCache c = temporary();
        if (c == null) {
            return upstream;
        }
        return new CacheDataSource.Factory()
                .setCache(c)
                .setUpstreamDataSourceFactory(upstream)
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR);
    }

    public CacheDataSource.Factory offlineFactory() {
        return new CacheDataSource.Factory()
                .setCache(offline())
                .setUpstreamDataSourceFactory(null)
                .setFlags(CacheDataSource.FLAG_BLOCK_ON_CACHE);
    }

    public synchronized long offlineBytes() {
        return offline().getCacheSpace();
    }

    public synchronized void clearVideoCache() {
        PlaybackEngine.cancelAllPreCache();
        if (stream != null) {
            stream.release();
            stream = null;
        }
        erase(new File(context.getCacheDir(), "video"));
    }

    public static long size(File f) {
        if (!f.exists()) return 0;
        if (f.isFile()) return f.length();
        long n = 0;
        File[] children = f.listFiles();
        if (children != null) for (File x : children) n += size(x);
        return n;
    }

    public static void erase(File f) {
        if (!f.exists()) return;
        if (f.isDirectory()) {
            File[] children = f.listFiles();
            if (children != null) for (File x : children) erase(x);
        }
        f.delete();
    }

    public long temporaryBytes() {
        long n = size(context.getCacheDir());
        File web = new File(context.getDataDir(), "app_webview/Default");
        for (String path : new String[]{"Cache", "HTTP Cache", "Code Cache", "GPUCache"}) {
            n += size(new File(web, path));
        }
        return n;
    }

    public void clearTemporary() {
        clearVideoCache();
        File[] kids = context.getCacheDir().listFiles();
        if (kids != null) for (File f : kids) erase(f);
        File web = new File(context.getDataDir(), "app_webview/Default");
        for (String path : new String[]{"Cache", "HTTP Cache", "Code Cache", "GPUCache"}) {
            erase(new File(web, path));
        }
    }
}
