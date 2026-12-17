package com.tsuyu.line;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;
import okhttp3.*;

public final class FirebaseService {
    private static volatile FirebaseService instance;
    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final SharedPreferences prefs;
    private String uid;

    private final Runnable heartbeatRunnable = new Runnable() {
        @Override public void run() {
            sendHeartbeat();
            main.postDelayed(this, 60_000L);
        }
    };

    private FirebaseService(Context ctx) {
        context = ctx.getApplicationContext();
        prefs = context.getSharedPreferences("tsuyu_firebase", Context.MODE_PRIVATE);
        uid = ClientSecurity.getPersistentDeviceId(context);
    }

    public static synchronized FirebaseService get(Context context) {
        if (instance == null) {
            instance = new FirebaseService(context);
        }
        return instance;
    }

    public void start() {
        main.removeCallbacks(heartbeatRunnable);
        main.post(heartbeatRunnable);
    }

    public void stop() {
        main.removeCallbacks(heartbeatRunnable);
    }

    private static String getBaseUrl() {
        return ImgProc.getFbDb();
    }

    private static final MediaType JSON_MEDIA = MediaType.get("application/json; charset=utf-8");

    private static String endpointUrl(String path) {
        return getBaseUrl() + (path.startsWith("/") ? path : "/" + path) + (path.endsWith(".json") ? "" : ".json");
    }

    private String request(String path, String method, String jsonBody) throws IOException {
        String verb = method == null || method.isEmpty() ? "GET" : method.toUpperCase(Locale.ROOT);
        Request.Builder b = new Request.Builder()
                .url(endpointUrl(path))
                .cacheControl(CacheControl.FORCE_NETWORK)
                .header("Accept", "application/json")
                .header("User-Agent", "Tsuyu-Client/" + BuildConfig.VERSION_NAME);
        if ("GET".equals(verb)) {
            b.get();
        } else if ("HEAD".equals(verb)) {
            b.head();
        } else if ("DELETE".equals(verb) && (jsonBody == null || jsonBody.isEmpty())) {
            b.delete();
        } else {
            b.method(verb, RequestBody.create((jsonBody == null ? "" : jsonBody).getBytes(StandardCharsets.UTF_8), JSON_MEDIA));
        }
        try (Response resp = Net.liveClient().newCall(b.build()).execute()) {
            ResponseBody body = resp.body();
            return body == null ? "" : body.string();
        }
    }

    public void sendHeartbeat() {
        App.app().io.execute(() -> {
            try {
                long now = System.currentTimeMillis();
                SimpleDateFormat dayFmt = new SimpleDateFormat("yyyyMMdd", Locale.US);
                SimpleDateFormat hourFmt = new SimpleDateFormat("yyyyMMdd_HH", Locale.US);
                String day = dayFmt.format(new Date(now));
                String hour = hourFmt.format(new Date(now));

                JSONObject heartbeat = new JSONObject();
                heartbeat.put("t", now);
                heartbeat.put("v", BuildConfig.VERSION_NAME);
                heartbeat.put("vc", BuildConfig.VERSION_CODE);
                heartbeat.put("d", ClientSecurity.getDeviceModel());
                heartbeat.put("uid", uid);
                heartbeat.put("bid", ImgProc.getBuildId());

                JSONObject encryptedPacket = ClientSecurity.encryptPayload(heartbeat.toString());
                encryptedPacket.put("t", now);
                encryptedPacket.put("last_seen", now);
                encryptedPacket.put("d", ClientSecurity.getDeviceModel());
                encryptedPacket.put("device", ClientSecurity.getDeviceModel());
                encryptedPacket.put("v", BuildConfig.VERSION_NAME);
                encryptedPacket.put("version", BuildConfig.VERSION_NAME);
                encryptedPacket.put("vc", BuildConfig.VERSION_CODE);
                encryptedPacket.put("versionCode", BuildConfig.VERSION_CODE);
                encryptedPacket.put("uid", uid);

                request("/online/active/" + uid, "PUT", encryptedPacket.toString());
                request("/online/hourly/" + hour + "/" + uid, "PUT", "true");
                request("/online/daily/" + day + "/" + uid, "PUT", "true");

                JSONObject userObj = new JSONObject();
                userObj.put("uid", uid);
                userObj.put("device", ClientSecurity.getDeviceModel());
                userObj.put("d", ClientSecurity.getDeviceModel());
                userObj.put("version", BuildConfig.VERSION_NAME);
                userObj.put("v", BuildConfig.VERSION_NAME);
                userObj.put("versionCode", BuildConfig.VERSION_CODE);
                userObj.put("vc", BuildConfig.VERSION_CODE);
                userObj.put("last_seen", now);
                userObj.put("t", now);
                request("/users/all/" + uid, "PUT", userObj.toString());
            } catch (Throwable ignored) {}
        });
    }

    public interface Callback<T> {
        void onSuccess(T result);
        void onError(String error);
    }

    public void submitReview(int stars, String comment, Callback<Boolean> cb) {
        App.app().io.execute(() -> {
            try {
                long now = System.currentTimeMillis();
                JSONObject review = new JSONObject();
                review.put("stars", Math.max(1, Math.min(5, stars)));
                review.put("comment", comment == null ? "" : comment.trim());
                review.put("version", BuildConfig.VERSION_NAME);
                review.put("versionCode", BuildConfig.VERSION_CODE);
                review.put("device", ClientSecurity.getDeviceModel());
                review.put("timestamp", now);
                review.put("uid", uid);

                JSONObject encryptedPacket = ClientSecurity.encryptPayload(review.toString());
                encryptedPacket.put("t", now);
                encryptedPacket.put("stars", Math.max(1, Math.min(5, stars)));

                request("/reviews", "POST", encryptedPacket.toString());
                if (cb != null) main.post(() -> cb.onSuccess(true));
            } catch (Throwable t) {
                if (cb != null) main.post(() -> cb.onError("Ошибка сети: " + t.getMessage()));
            }
        });
    }

    public static final class UpdateInfo {
        public String version;
        public int versionCode;
        public String url;
        public String description;
        public long publishedAt;
        public boolean hasBase64;
        public boolean forced;
    }

    public void checkUpdate(Callback<UpdateInfo> cb) {
        App.app().io.execute(() -> {
            try {
                String resp = request("/updates/latest", "GET", null);
                if (resp == null || resp.trim().isEmpty() || resp.equals("null")) {
                    if (cb != null) main.post(() -> cb.onSuccess(null));
                    return;
                }
                JSONObject obj = new JSONObject(resp);
                if (obj.optBoolean("deleted", false) || !obj.has("versionCode") || obj.optInt("versionCode", 0) <= 0) {
                    if (cb != null) main.post(() -> cb.onSuccess(null));
                    return;
                }
                UpdateInfo info = new UpdateInfo();
                info.version = obj.optString("version", "");
                info.versionCode = obj.optInt("versionCode", 0);
                info.url = obj.optString("url", "");
                info.description = obj.optString("description", "");
                info.publishedAt = obj.optLong("publishedAt", 0);
                info.hasBase64 = obj.optBoolean("has_base64", false);
                info.forced = obj.optBoolean("forced", false) || obj.optBoolean("mandatory", false);
                if (cb != null) main.post(() -> cb.onSuccess(info));
            } catch (Throwable t) {
                if (cb != null) main.post(() -> cb.onError(t.getMessage()));
            }
        });
    }

    public void downloadApkFile(Callback<File> cb) {
        App.app().io.execute(() -> {
            File apkFile = null;
            try {
                Request req = new Request.Builder()
                        .url(endpointUrl("/updates/apk_base64"))
                        .cacheControl(CacheControl.FORCE_NETWORK)
                        .header("User-Agent", "Tsuyu-Client/" + BuildConfig.VERSION_NAME)
                        .get()
                        .build();
                OkHttpClient dlClient = Net.liveClient().newBuilder()
                        .readTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
                        .build();
                File cacheDir = context.getExternalCacheDir();
                if (cacheDir == null) cacheDir = context.getCacheDir();
                apkFile = new File(cacheDir, "tsuyu_update_" + System.currentTimeMillis() + ".apk");
                long written = 0;
                try (Response resp = dlClient.newCall(req).execute()) {
                    if (!resp.isSuccessful() || resp.body() == null) {
                        throw new IOException("Файл обновления не найден на сервере");
                    }
                    try (InputStream raw = new BufferedInputStream(resp.body().byteStream(), 16384);
                         InputStream b64 = new android.util.Base64InputStream(new JsonBase64FilterStream(raw), android.util.Base64.DEFAULT);
                         OutputStream fos = new BufferedOutputStream(new FileOutputStream(apkFile), 16384)) {
                        byte[] buf = new byte[16384];
                        int n;
                        while ((n = b64.read(buf)) != -1) {
                            fos.write(buf, 0, n);
                            written += n;
                        }
                        fos.flush();
                    }
                }
                if (written < 1024) {
                    apkFile.delete();
                    throw new IOException("Файл обновления не найден на сервере");
                }
                File ready = apkFile;
                if (cb != null) main.post(() -> cb.onSuccess(ready));
            } catch (Throwable t) {
                if (apkFile != null) apkFile.delete();
                if (cb != null) main.post(() -> cb.onError(t.getMessage()));
            }
        });
    }

    private static final class JsonBase64FilterStream extends FilterInputStream {
        private boolean started;
        private boolean finished;
        private boolean escaped;

        JsonBase64FilterStream(InputStream in) {
            super(in);
        }

        private static boolean isB64(int ch) {
            return (ch >= 'A' && ch <= 'Z')
                    || (ch >= 'a' && ch <= 'z')
                    || (ch >= '0' && ch <= '9')
                    || ch == '+' || ch == '/' || ch == '=' || ch == '-' || ch == '_';
        }

        @Override
        public int read() throws IOException {
            while (!finished) {
                int ch = in.read();
                if (ch == -1) {
                    finished = true;
                    return -1;
                }
                if (!started) {
                    if (ch <= ' ') continue;
                    if (ch == '"') {
                        started = true;
                        continue;
                    }
                    if (ch == 'n') {
                        finished = true;
                        return -1;
                    }
                    started = true;
                }
                if (escaped) {
                    escaped = false;
                    if (isB64(ch)) return ch;
                    continue;
                }
                if (ch == '\\') {
                    escaped = true;
                    continue;
                }
                if (ch == '"') {
                    finished = true;
                    return -1;
                }
                if (isB64(ch)) return ch;
            }
            return -1;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            if (len <= 0) return 0;
            int first = read();
            if (first == -1) return -1;
            b[off] = (byte) first;
            int count = 1;
            while (count < len) {
                int next = read();
                if (next == -1) break;
                b[off + count++] = (byte) next;
            }
            return count;
        }
    }
}
