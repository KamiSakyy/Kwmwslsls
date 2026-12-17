package com.tsuyu.line;

import android.net.Uri;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.URL;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import okhttp3.*;
import okhttp3.brotli.BrotliInterceptor;

public final class Net {
    static final String BG = "yoru-bg";
    static final String FG = "yoru-fg";
    private static final Dispatcher DISPATCHER;
    private static final Dispatcher MEDIA_DISPATCHER;
    private static final Dispatcher IMAGE_DISPATCHER;
    private static final ConnectionPool POOL = new ConnectionPool(24, 5L, TimeUnit.MINUTES);
    private static final FastDns DNS = new FastDns();
    private static final OkHttpClient CORE;
    private static final OkHttpClient BASE;
    private static final OkHttpClient MEDIA;
    private static final OkHttpClient IMAGE;
    private static final OkHttpClient LIVE;
    private static final ConcurrentHashMap<String, OkHttpClient> CLIENTS = new ConcurrentHashMap<>();
    private static final ThreadLocal<Boolean> BG_FLAG = new ThreadLocal<>();
    private static volatile String focusScreen = "";
    private static volatile Cache diskCache;

    public static final class FastDns implements Dns {
        private static final ConcurrentHashMap<String, DnsEntry> CACHE = new ConcurrentHashMap<>();
        private static final long TTL = 30L * 60L * 1000L;
        private static final Object DISK_LOCK = new Object();
        private static final Set<String> REFRESHING = ConcurrentHashMap.newKeySet();
        private static volatile boolean diskLoaded;

        static final class DnsEntry {
            final List<InetAddress> addresses;
            final long expiresAt;
            DnsEntry(List<InetAddress> addresses, long expiresAt) {
                this.addresses = addresses;
                this.expiresAt = expiresAt;
            }
        }

        private static void ensureDiskLoaded() {
            if (diskLoaded) return;
            synchronized (DISK_LOCK) {
                if (diskLoaded) return;
                diskLoaded = true;
                try {
                    App app = App.app();
                    if (app == null || app.getCacheDir() == null) return;
                    File f = new File(app.getCacheDir(), "dns_cache.properties");
                    if (!f.exists()) return;
                    Properties p = new Properties();
                    try (FileInputStream fis = new FileInputStream(f)) {
                        p.load(fis);
                    }
                    for (String host : p.stringPropertyNames()) {
                        String raw = p.getProperty(host, "");
                        if (raw.isEmpty()) continue;
                        String[] parts = raw.split("\\|", 2);
                        if (parts.length < 2) continue;
                        long exp = 0;
                        try { exp = Long.parseLong(parts[1]); } catch (Exception ignored) {}
                        String[] ips = parts[0].split(",");
                        ArrayList<InetAddress> addrs = new ArrayList<>();
                        for (String ipStr : ips) {
                            ipStr = ipStr.trim();
                            if (ipStr.isEmpty()) continue;
                            try {
                                byte[] bytes = InetAddress.getByName(ipStr).getAddress();
                                addrs.add(InetAddress.getByAddress(host, bytes));
                            } catch (Exception ignored) {}
                        }
                        if (!addrs.isEmpty()) {
                            CACHE.put(host, new DnsEntry(addrs, exp));
                        }
                    }
                } catch (Exception ignored) {}
            }
        }

        private static void persistToDisk() {
            App app = App.app();
            if (app == null || app.discovery == null || app.getCacheDir() == null) return;
            app.discovery.execute(() -> {
                synchronized (DISK_LOCK) {
                    try {
                        File dir = app.getCacheDir();
                        if (dir == null) return;
                        if (!dir.exists()) dir.mkdirs();
                        File f = new File(dir, "dns_cache.properties");
                        File tmp = new File(dir, "dns_cache.properties.tmp");
                        Properties p = new Properties();
                        for (Map.Entry<String, DnsEntry> entry : CACHE.entrySet()) {
                            StringBuilder sb = new StringBuilder();
                            for (InetAddress addr : entry.getValue().addresses) {
                                if (sb.length() > 0) sb.append(',');
                                sb.append(addr.getHostAddress());
                            }
                            sb.append('|').append(entry.getValue().expiresAt);
                            p.setProperty(entry.getKey(), sb.toString());
                        }
                        try (FileOutputStream fos = new FileOutputStream(tmp)) {
                            p.store(fos, null);
                            fos.getFD().sync();
                        }
                        if (!tmp.renameTo(f)) {
                            f.delete();
                            tmp.renameTo(f);
                        }
                    } catch (Exception ignored) {}
                }
            });
        }

        private static void triggerAsyncRefresh(String hostname) {
            if (!REFRESHING.add(hostname)) return;
            App app = App.app();
            if (app != null && app.discovery != null) {
                app.discovery.execute(() -> {
                    try {
                        List<InetAddress> addresses = Arrays.asList(InetAddress.getAllByName(hostname));
                        if (!addresses.isEmpty()) {
                            CACHE.put(hostname, new DnsEntry(addresses, System.currentTimeMillis() + TTL));
                            persistToDisk();
                        }
                    } catch (Exception ignored) {
                    } finally {
                        REFRESHING.remove(hostname);
                    }
                });
            } else {
                REFRESHING.remove(hostname);
            }
        }

        @Override
        public List<InetAddress> lookup(String hostname) throws UnknownHostException {
            if (hostname == null) throw new UnknownHostException("hostname == null");
            ensureDiskLoaded();
            long now = System.currentTimeMillis();
            DnsEntry entry = CACHE.get(hostname);
            if (entry != null && now < entry.expiresAt) {
                return entry.addresses;
            }
            if (entry != null && !entry.addresses.isEmpty()) {
                triggerAsyncRefresh(hostname);
                return entry.addresses;
            }
            try {
                List<InetAddress> addresses = Arrays.asList(InetAddress.getAllByName(hostname));
                if (!addresses.isEmpty()) {
                    CACHE.put(hostname, new DnsEntry(addresses, now + TTL));
                    persistToDisk();
                    return addresses;
                }
            } catch (Exception e) {
                if (entry != null && !entry.addresses.isEmpty()) {
                    return entry.addresses;
                }
                if (e instanceof UnknownHostException) throw (UnknownHostException) e;
                UnknownHostException uhe = new UnknownHostException("DNS lookup failed: " + hostname);
                uhe.initCause(e);
                throw uhe;
            }
            throw new UnknownHostException("No address found for " + hostname);
        }

        public static void prewarm(String... hosts) {
            if (hosts == null) return;
            ensureDiskLoaded();
            for (String h : hosts) {
                if (h == null || h.isEmpty()) continue;
                DnsEntry entry = CACHE.get(h);
                if (entry != null && System.currentTimeMillis() < entry.expiresAt) continue;
                App app = App.app();
                if (app != null && app.io != null) {
                    app.io.execute(() -> {
                        try {
                            List<InetAddress> addresses = Arrays.asList(InetAddress.getAllByName(h));
                            if (!addresses.isEmpty()) {
                                CACHE.put(h, new DnsEntry(addresses, System.currentTimeMillis() + TTL));
                                persistToDisk();
                            }
                        } catch (Exception ignored) {}
                    });
                }
            }
        }
    }

    public static void prewarmDns(String url) {
        if (url == null || url.isEmpty()) return;
        try {
            String host = Uri.parse(url).getHost();
            if (host != null && !host.isEmpty()) FastDns.prewarm(host);
        } catch (Exception ignored) {}
    }

    public static void prewarmConnections(String... urls) {
        if (urls == null) return;
        App app = App.app();
        boolean mobile = app != null && app.traffic != null && (app.traffic.mobile() || app.traffic.metered());
        for (String url : urls) {
            if (url == null || url.isEmpty()) continue;
            if (mobile && !url.contains(Src.u(124)) && !url.contains("shiki")) continue;
            try {
                Request req = new Request.Builder().url(url).head().tag(String.class, BG).build();
                BASE.newCall(req).enqueue(new Callback() {
                    @Override public void onFailure(Call call, IOException e) {}
                    @Override public void onResponse(Call call, Response response) {
                        try { response.close(); } catch (Exception ignored) {}
                    }
                });
            } catch (Exception ignored) {}
        }
    }

    private static Cache getCache() {
        if (diskCache == null) {
            synchronized (Net.class) {
                if (diskCache == null) {
                    try {
                        App app = App.app();
                        if (app != null && app.getCacheDir() != null) {
                            File dir = new File(app.getCacheDir(), "http-cache");
                            diskCache = new Cache(dir, 50L * 1024L * 1024L);
                        }
                    } catch (Exception ignored) {}
                }
            }
        }
        return diskCache;
    }

    private static boolean isDynamicOrMedia(Request request, Response response) {
        CacheControl reqCc = request.cacheControl();
        if (reqCc.noStore() || reqCc.noCache()) return true;
        String host = request.url().host().toLowerCase(Locale.ROOT);
        if (host.contains("firebasedatabase.app") || host.contains("firebaseio.com")) return true;
        String path = request.url().encodedPath().toLowerCase(Locale.ROOT);
        if (path.endsWith(".m3u8") || path.endsWith(".m3u") || path.endsWith(".ts")
                || path.endsWith(".mpd") || path.endsWith(".m4s") || path.endsWith(".mp4")
                || path.endsWith(".mkv") || path.endsWith(".webm")) {
            return true;
        }
        String ct = response.header("Content-Type");
        if (ct != null) {
            String low = ct.toLowerCase(Locale.ROOT);
            if (low.startsWith("video/") || low.startsWith("audio/") || low.startsWith("text/event-stream")) {
                return true;
            }
        }
        return false;
    }

    private static final Interceptor REWRITE_RESPONSE_INTERCEPTOR = chain -> {
        Request request = chain.request();
        Response originalResponse = chain.proceed(request);
        if (!"GET".equalsIgnoreCase(request.method()) || !originalResponse.isSuccessful()) {
            return originalResponse;
        }
        if (isDynamicOrMedia(request, originalResponse)) {
            return originalResponse;
        }
        String contentType = originalResponse.header("Content-Type");
        if (contentType != null && contentType.startsWith("image/")) {
            return originalResponse.newBuilder()
                    .removeHeader("Pragma")
                    .removeHeader("Cache-Control")
                    .header("Cache-Control", "public, max-age=604800")
                    .build();
        }
        App app = App.app();
        boolean mobile = app != null && app.traffic != null && (app.traffic.mobile() || app.traffic.metered());
        int maxAge = mobile ? 600 : 180;
        return originalResponse.newBuilder()
                .removeHeader("Pragma")
                .removeHeader("Cache-Control")
                .header("Cache-Control", "public, max-age=" + maxAge)
                .build();
    };

    private static final Interceptor OFFLINE_INTERCEPTOR = chain -> {
        Request request = chain.request();
        if ("GET".equalsIgnoreCase(request.method()) && !request.cacheControl().noStore()) {
            App app = App.app();
            boolean connected = app == null || app.traffic == null || app.traffic.connected();
            if (!connected) {
                request = request.newBuilder()
                        .header("Cache-Control", "public, only-if-cached, max-stale=604800")
                        .build();
            }
        }
        return chain.proceed(request);
    };

    private static Dispatcher makeDispatcher(String name, int maxRequests, int maxPerHost) {
        ThreadPoolExecutor exec = new ThreadPoolExecutor(
                0, Integer.MAX_VALUE, 60L, TimeUnit.SECONDS,
                new SynchronousQueue<>(),
                r -> {
                    Thread t = new Thread(r, name);
                    t.setDaemon(true);
                    return t;
                }
        );
        Dispatcher d = new Dispatcher(exec);
        d.setMaxRequests(maxRequests);
        d.setMaxRequestsPerHost(maxPerHost);
        return d;
    }

    static {
        DISPATCHER = makeDispatcher("yoru-net-disp", 64, 16);
        MEDIA_DISPATCHER = makeDispatcher("yoru-media-disp", 24, 12);
        IMAGE_DISPATCHER = makeDispatcher("yoru-img-disp", 32, 8);
        CORE = new OkHttpClient.Builder()
                .connectionPool(POOL)
                .dns(DNS)
                .protocols(Arrays.asList(Protocol.HTTP_2, Protocol.HTTP_1_1))
                .retryOnConnectionFailure(true)
                .pingInterval(20, TimeUnit.SECONDS)
                .build();
        BASE = CORE.newBuilder()
                .dispatcher(DISPATCHER)
                .followRedirects(false)
                .followSslRedirects(false)
                .addInterceptor(BrotliInterceptor.INSTANCE)
                .addInterceptor(OFFLINE_INTERCEPTOR)
                .addNetworkInterceptor(REWRITE_RESPONSE_INTERCEPTOR)
                .connectTimeout(2500, TimeUnit.MILLISECONDS)
                .readTimeout(5000, TimeUnit.MILLISECONDS)
                .writeTimeout(5000, TimeUnit.MILLISECONDS)
                .build();
        MEDIA = CORE.newBuilder()
                .dispatcher(MEDIA_DISPATCHER)
                .followRedirects(true)
                .followSslRedirects(true)
                .connectTimeout(8000, TimeUnit.MILLISECONDS)
                .readTimeout(15000, TimeUnit.MILLISECONDS)
                .writeTimeout(15000, TimeUnit.MILLISECONDS)
                .build();
        IMAGE = CORE.newBuilder()
                .dispatcher(IMAGE_DISPATCHER)
                .followRedirects(true)
                .followSslRedirects(true)
                .connectTimeout(3000, TimeUnit.MILLISECONDS)
                .readTimeout(5000, TimeUnit.MILLISECONDS)
                .writeTimeout(5000, TimeUnit.MILLISECONDS)
                .build();
        LIVE = CORE.newBuilder()
                .dispatcher(DISPATCHER)
                .followRedirects(true)
                .followSslRedirects(true)
                .addInterceptor(BrotliInterceptor.INSTANCE)
                .connectTimeout(6000, TimeUnit.MILLISECONDS)
                .readTimeout(10000, TimeUnit.MILLISECONDS)
                .writeTimeout(10000, TimeUnit.MILLISECONDS)
                .build();
    }

    private Net() {}

    public static OkHttpClient mediaClient() {
        return MEDIA;
    }

    public static OkHttpClient liveClient() {
        return LIVE;
    }

    public static final class HttpCode extends IOException {
        public final int code;
        HttpCode(int code) {
            super("HTTP " + code);
            this.code = code;
        }
    }

    public static final class Page {
        public String text = "";
        public String cookies = "";
    }

    public static final class Body implements Closeable {
        private final Response response;
        private final InputStream input;
        Body(Response response, InputStream input) {
            this.response = response;
            this.input = input;
        }
        public InputStream input() {
            return input;
        }
        @Override
        public void close() {
            try { input.close(); } catch (Exception ignored) {}
            try { response.close(); } catch (Exception ignored) {}
        }
    }

    public static void bg(boolean value) {
        if (value) BG_FLAG.set(Boolean.TRUE);
        else BG_FLAG.remove();
    }

    public static boolean isBg() {
        return Boolean.TRUE.equals(BG_FLAG.get());
    }

    public static void runBg(Runnable work) {
        bg(true);
        try { work.run(); } finally { bg(false); }
    }

    public static String focus() {
        return focusScreen;
    }

    public static void focus(String screen) {
        focusScreen = screen == null ? "" : screen;
        if ("details".equals(focusScreen) || "player".equals(focusScreen)) cancelBackground();
    }

    public static void cancelBackground() {
        cancelTagged(DISPATCHER, BG);
        cancelTagged(IMAGE_DISPATCHER, BG);
    }

    private static void cancelTagged(Dispatcher dispatcher, String tag) {
        try {
            for (okhttp3.Call call : dispatcher.queuedCalls())
                if (tag.equals(call.request().tag(String.class))) call.cancel();
        } catch (Exception ignored) {}
        try {
            for (okhttp3.Call call : dispatcher.runningCalls())
                if (tag.equals(call.request().tag(String.class))) call.cancel();
        } catch (Exception ignored) {}
    }

    private static int bucketMs(int value, int min) {
        int clamped = Math.max(min, Math.min(value, 60000));
        return ((clamped + 499) / 500) * 500;
    }

    private static OkHttpClient client(int connectMs, int readMs, boolean follow) {
        int cMs = bucketMs(connectMs, 600);
        int rMs = bucketMs(readMs, 1000);
        String key = cMs + "|" + rMs + "|" + (follow ? 1 : 0);
        OkHttpClient cached = CLIENTS.get(key);
        Cache c = getCache();
        if (cached != null && (cached.cache() != null || c == null)) return cached;
        OkHttpClient.Builder b = BASE.newBuilder()
                .connectTimeout(cMs, TimeUnit.MILLISECONDS)
                .readTimeout(rMs, TimeUnit.MILLISECONDS)
                .writeTimeout(rMs, TimeUnit.MILLISECONDS)
                .followRedirects(follow)
                .followSslRedirects(follow);
        if (c != null) b.cache(c);
        OkHttpClient built = b.build();
        if (CLIENTS.size() < 24) {
            CLIENTS.put(key, built);
        }
        return built;
    }

    private static RequestBody bodyOf(String body) {
        if (body == null) return null;
        final byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        return new RequestBody() {
            @Override
            public MediaType contentType() {
                return null;
            }
            @Override
            public long contentLength() {
                return bytes.length;
            }
            @Override
            public void writeTo(okio.BufferedSink sink) throws IOException {
                sink.write(bytes);
            }
        };
    }

    private static Request build(String url, String method, String body, boolean form, Map<String, String> headers, String accept, String ua) {
        Request.Builder builder = new Request.Builder().url(url).tag(String.class, isBg() ? BG : FG);
        if (accept != null && !accept.isEmpty()) builder.header("Accept", accept);
        builder.header("Accept-Language", "ru-RU,ru;q=0.9,en;q=0.5");
        if (ua != null && !ua.isEmpty()) builder.header("User-Agent", ua);
        if (headers != null) for (Map.Entry<String, String> entry : headers.entrySet())
            if (entry.getKey() != null && entry.getValue() != null) builder.header(entry.getKey(), entry.getValue());
        String verb = method == null || method.isEmpty() ? "GET" : method.toUpperCase(Locale.ROOT);
        if ("GET".equals(verb)) builder.get();
        else if ("HEAD".equals(verb)) builder.head();
        else if ("DELETE".equals(verb) && (body == null || body.isEmpty())) builder.delete();
        else {
            builder.header("Content-Type", form ? "application/x-www-form-urlencoded; charset=utf-8" : "application/json; charset=utf-8");
            builder.method(verb, bodyOf(body == null ? "" : body));
        }
        return builder.build();
    }

    private static String resolve(String base, String location) {
        try {
            return new URL(new URL(base), location).toString();
        } catch (Exception e) {
            return "";
        }
    }

    private static byte[] readCapped(InputStream input, int max) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[16384];
        int n;
        while ((n = input.read(buffer)) != -1) {
            TaskQueue.check();
            if (out.size() + n > max) throw new IOException("Too large");
            out.write(buffer, 0, n);
        }
        return out.toByteArray();
    }

    public static String text(String url, String method, String body, boolean form, Map<String, String> headers, String accept, String ua, int connectMs, int readMs, int max) throws IOException {
        String current = url;
        String verb = method;
        String payload = body;
        OkHttpClient http = client(connectMs, readMs, false);
        IOException last = null;
        for (int redirect = 0; redirect < 5; redirect++) {
            TaskQueue.check();
            if (current == null || current.isEmpty()) throw new IOException("Bad address");
            Request request = build(current, verb, payload, form, headers, accept, ua);
            try (Response response = http.newCall(request).execute()) {
                int code = response.code();
                if (code >= 300 && code < 400) {
                    String location = response.header("Location");
                    if (location == null || location.isEmpty()) throw new HttpCode(code);
                    current = resolve(current, location);
                    if (current.isEmpty()) throw new HttpCode(code);
                    if (code != 307 && code != 308) {
                        verb = "GET";
                        payload = null;
                    }
                    continue;
                }
                if (code < 200 || code >= 300) throw new HttpCode(code);
                ResponseBody responseBody = response.body();
                if (responseBody == null) throw new IOException("Empty");
                try (InputStream input = responseBody.byteStream()) {
                    return new String(readCapped(input, max), StandardCharsets.UTF_8);
                }
            } catch (HttpCode e) {
                throw e;
            } catch (IOException e) {
                last = e;
                throw e;
            }
        }
        if (last != null) throw last;
        throw new IOException("No response");
    }

    public static byte[] imageBytes(String url, Map<String, String> headers, String accept, String ua, int max) throws IOException {
        TaskQueue.check();
        Request request = build(url, "GET", null, false, headers, accept, ua);
        try (Response response = IMAGE.newCall(request).execute()) {
            int code = response.code();
            if (code < 200 || code >= 300) throw new HttpCode(code);
            String type = response.header("Content-Type");
            String lower = type == null ? "" : type.toLowerCase(Locale.ROOT);
            if (!lower.isEmpty() && !lower.startsWith("image/") && !lower.contains("octet-stream")) {
                throw new IOException("Bad content");
            }
            ResponseBody responseBody = response.body();
            if (responseBody == null) throw new IOException("Empty");
            try (InputStream input = responseBody.byteStream()) {
                return readCapped(input, max);
            }
        }
    }

    public static byte[] bytes(String url, Map<String, String> headers, String accept, String ua, String contentPrefix, int connectMs, int readMs, int max) throws IOException {
        TaskQueue.check();
        OkHttpClient http = client(connectMs, readMs, true);
        Request request = build(url, "GET", null, false, headers, accept, ua);
        try (Response response = http.newCall(request).execute()) {
            int code = response.code();
            if (code < 200 || code >= 300) throw new HttpCode(code);
            if (contentPrefix != null && !contentPrefix.isEmpty()) {
                String type = response.header("Content-Type");
                String lower = type == null ? "" : type.toLowerCase(Locale.ROOT);
                if (!lower.isEmpty() && !lower.startsWith(contentPrefix) && !lower.contains("octet-stream"))
                    throw new IOException("Bad content");
            }
            ResponseBody responseBody = response.body();
            if (responseBody == null) throw new IOException("Empty");
            try (InputStream input = responseBody.byteStream()) {
                return readCapped(input, max);
            }
        }
    }

    public static Page page(String url, String referer, String ua, String accept, int connectMs, int readMs, int max) throws IOException {
        TaskQueue.check();
        OkHttpClient http = client(connectMs, readMs, true);
        Request.Builder builder = new Request.Builder().url(url).tag(String.class, isBg() ? BG : FG).get();
        if (accept != null && !accept.isEmpty()) builder.header("Accept", accept);
        builder.header("Accept-Language", "ru-RU,ru;q=0.9,en;q=0.5");
        if (ua != null && !ua.isEmpty()) builder.header("User-Agent", ua);
        if (referer != null && !referer.isEmpty()) builder.header("Referer", referer);
        try (Response response = http.newCall(builder.build()).execute()) {
            int code = response.code();
            if (code < 200 || code >= 300) throw new HttpCode(code);
            Page result = new Page();
            ResponseBody responseBody = response.body();
            if (responseBody != null) try (InputStream input = responseBody.byteStream()) {
                result.text = new String(readCapped(input, max), StandardCharsets.UTF_8);
            }
            List<String> set = response.headers("Set-Cookie");
            if (set != null) {
                StringBuilder cookies = new StringBuilder();
                for (String row : set) {
                    String one = row.split(";", 2)[0];
                    if (one.isEmpty()) continue;
                    if (cookies.length() > 0) cookies.append("; ");
                    cookies.append(one);
                }
                result.cookies = cookies.toString();
            }
            return result;
        }
    }

    public static Body open(String url, Map<String, String> headers, String accept, String ua, int connectMs, int readMs) throws IOException {
        TaskQueue.check();
        OkHttpClient http = client(connectMs, readMs, true);
        Request request = build(url, "GET", null, false, headers, accept, ua);
        Response response = http.newCall(request).execute();
        int code = response.code();
        if (code < 200 || code >= 300) {
            try { response.close(); } catch (Exception ignored) {}
            throw new HttpCode(code);
        }
        ResponseBody responseBody = response.body();
        if (responseBody == null) {
            try { response.close(); } catch (Exception ignored) {}
            throw new IOException("Empty");
        }
        return new Body(response, responseBody.byteStream());
    }
}
