package com.tsuyu.admin;

import android.os.Handler;
import android.os.Looper;
import org.json.JSONObject;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;

public final class FirebaseAdmin {
    private static final String BASE_URL = "https://meow-874ce-default-rtdb.europe-west1.firebasedatabase.app";
    private static final Handler main = new Handler(Looper.getMainLooper());

    private FirebaseAdmin() {}

    public interface Callback<T> {
        void onSuccess(T result);
        void onError(String error);
    }

    public static final class UserInfo {
        public String uid = "";
        public String device = "Android Device";
        public String version = "1.70";
        public int versionCode = 74;
        public long firstSeen = 0;
        public long lastSeen = 0;
        public boolean isOnline = false;
        public String statusText = "Офлайн";
    }

    public static final class DetailedStats {
        public int totalUsersAllTime = 0;
        public int activeNow = 0;
        public int lastHour = 0;
        public int todayUnique = 0;
        public int weekUnique = 0;
        public int totalReviews = 0;
        public double avgStars = 5.0;
        public final List<String> chartLabels = new ArrayList<>();
        public final List<Integer> chartValues = new ArrayList<>();
        public final List<UserInfo> allUsers = new ArrayList<>();
    }

    public static final class ReviewItem {
        public String id;
        public int stars;
        public String comment;
        public String version;
        public int versionCode;
        public String device;
        public String deviceId;
        public long timestamp;
    }

    public static final class UpdateMeta {
        public String version = "";
        public int versionCode = 0;
        public String url = "";
        public String description = "";
        public boolean hasBase64 = false;
        public boolean forced = false;
        public long publishedAt = 0;
        public long sizeBytes = 0;
    }

    public static final class AdminRoomItem {
        public String id = "";
        public String title = "";
        public String animeTitle = "";
        public String animePoster = "";
        public double episode = 1.0;
        public String voice = "";
        public int onlineCount = 1;
        public int maxMembers = 10;
        public long startTimeMsk = 0;
        public boolean isPrivate = false;
        public long created = 0;
        public long lastActivity = 0;
    }

    private static String request(String path, String method, String jsonBody) throws IOException {
        String fullUrl = BASE_URL + (path.startsWith("/") ? path : "/" + path) + (path.endsWith(".json") ? "" : ".json");
        URL url = new URL(fullUrl);
        HttpURLConnection c = (HttpURLConnection) url.openConnection();
        if ("PATCH".equalsIgnoreCase(method)) {
            c.setRequestMethod("POST");
            c.setRequestProperty("X-HTTP-Method-Override", "PATCH");
        } else {
            c.setRequestMethod(method);
        }
        c.setConnectTimeout(10000);
        c.setReadTimeout(15000);
        c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        c.setRequestProperty("User-Agent", "Tsuyu-Admin/1.5");

        if (jsonBody != null && !jsonBody.isEmpty()) {
            c.setDoOutput(true);
            try (OutputStream os = c.getOutputStream()) {
                os.write(jsonBody.getBytes(StandardCharsets.UTF_8));
                os.flush();
            }
        }

        int code = c.getResponseCode();
        if (code < 200 || code >= 300) {
            return null; // Return null on HTTP error or 401 permission denied
        }
        InputStream is = c.getInputStream();
        if (is == null) return null;
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int r;
        while ((r = is.read(buf)) != -1) baos.write(buf, 0, r);
        is.close();
        return new String(baos.toByteArray(), StandardCharsets.UTF_8);
    }

    public static void fetchDetailedStats(Callback<DetailedStats> cb) {
        AdminApp.get().io.execute(() -> {
            try {
                long now = System.currentTimeMillis();
                SimpleDateFormat dayFmt = new SimpleDateFormat("yyyyMMdd", Locale.US);
                SimpleDateFormat shortDayFmt = new SimpleDateFormat("dd.MM", Locale.US);
                String todayKey = dayFmt.format(new Date(now));

                DetailedStats stats = new DetailedStats();
                Map<String, UserInfo> userMap = new LinkedHashMap<>();

                // 1. Fetch permanent all-time users registry directly via /users/all.json
                try {
                    String allUsersResp = request("/users/all", "GET", null);
                    if (allUsersResp != null && !allUsersResp.equals("null") && !allUsersResp.trim().isEmpty()) {
                        JSONObject obj = new JSONObject(allUsersResp);
                        Iterator<String> keys = obj.keys();
                        while (keys.hasNext()) {
                            String uid = keys.next();
                            JSONObject uObj = obj.optJSONObject(uid);
                            if (uObj != null) {
                                UserInfo u = new UserInfo();
                                u.uid = uObj.optString("uid", uid);
                                u.device = uObj.optString("device", uObj.optString("d", "Android Device"));
                                u.version = uObj.optString("version", uObj.optString("v", "1.66"));
                                u.versionCode = uObj.optInt("versionCode", uObj.optInt("vc", 70));
                                u.firstSeen = uObj.optLong("first_seen", 0);
                                u.lastSeen = uObj.optLong("last_seen", uObj.optLong("t", 0));
                                u.statusText = "Офлайн";
                                userMap.put(uid, u);
                            }
                        }
                    }
                } catch (Throwable ignored) {}

                // 2. Fetch active telemetry directly via /online/active.json (NEVER query root /online)
                try {
                    String activeResp = request("/online/active", "GET", null);
                    if (activeResp != null && !activeResp.equals("null") && !activeResp.trim().isEmpty()) {
                        JSONObject activeObj = new JSONObject(activeResp);
                        Iterator<String> keys = activeObj.keys();
                        while (keys.hasNext()) {
                            String keyId = keys.next();
                            JSONObject userPacket = activeObj.optJSONObject(keyId);
                            if (userPacket != null) {
                                long topTime = userPacket.optLong("t", userPacket.optLong("last_seen", 0));
                                String dPlain = userPacket.optString("d", userPacket.optString("device", ""));
                                String vPlain = userPacket.optString("v", userPacket.optString("version", "1.66"));
                                int vcPlain = userPacket.optInt("vc", userPacket.optInt("versionCode", 70));
                                String uidPlain = userPacket.optString("uid", keyId);

                                JSONObject plain = AdminSecurity.decryptPacket(userPacket);
                                long t = plain.optLong("t", topTime);
                                if (t <= 0) t = topTime;
                                if (dPlain.isEmpty()) dPlain = plain.optString("d", plain.optString("device", "Android Device"));
                                if (vPlain.isEmpty() || vPlain.equals("1.66")) vPlain = plain.optString("v", plain.optString("version", vPlain));
                                if (vcPlain <= 0 || vcPlain == 70) vcPlain = plain.optInt("vc", plain.optInt("versionCode", vcPlain));
                                String uid = plain.optString("uid", uidPlain);

                                long diff = Math.abs(now - t);
                                boolean isNow = (diff <= 5 * 60 * 1000L);
                                if (isNow) stats.activeNow++;
                                if (diff <= 60 * 60 * 1000L) stats.lastHour++;

                                UserInfo u = userMap.get(uid);
                                if (u == null) {
                                    u = new UserInfo();
                                    u.uid = uid;
                                    u.device = dPlain.isEmpty() ? "Android Device" : dPlain;
                                    u.version = vPlain;
                                    u.versionCode = vcPlain;
                                    userMap.put(uid, u);
                                } else {
                                    if (!dPlain.isEmpty()) u.device = dPlain;
                                }
                                if (t > u.lastSeen) u.lastSeen = t;
                                if (isNow) {
                                    u.isOnline = true;
                                    long sec = Math.max(0, diff / 1000);
                                    u.statusText = (sec < 10 ? "онлайн прямо сейчас" : sec + " сек. назад");
                                } else {
                                    u.isOnline = false;
                                    long min = diff / 60000;
                                    u.statusText = (min < 60 ? min + " мин. назад" : (min / 60) + " ч. назад");
                                }
                            }
                        }
                    }
                } catch (Throwable ignored) {}

                // 3. Fetch daily telemetry directly via /online/daily.json (with fallback to /online/daily/{date}.json)
                JSONObject dailyObj = null;
                try {
                    String dailyResp = request("/online/daily", "GET", null);
                    if (dailyResp != null && !dailyResp.equals("null") && !dailyResp.trim().isEmpty()) {
                        dailyObj = new JSONObject(dailyResp);
                    }
                } catch (Throwable ignored) {}

                // Prepare 7-day keys
                Calendar cal = Calendar.getInstance();
                cal.setTimeInMillis(now);
                cal.add(Calendar.DAY_OF_YEAR, -6);
                List<String> dayKeys = new ArrayList<>();
                List<String> dayLabels = new ArrayList<>();
                for (int i = 0; i < 7; i++) {
                    dayKeys.add(dayFmt.format(cal.getTime()));
                    dayLabels.add(shortDayFmt.format(cal.getTime()));
                    cal.add(Calendar.DAY_OF_YEAR, 1);
                }

                if (dailyObj == null) {
                    dailyObj = new JSONObject();
                    for (String dKey : dayKeys) {
                        try {
                            String singleResp = request("/online/daily/" + dKey, "GET", null);
                            if (singleResp != null && !singleResp.equals("null") && !singleResp.trim().isEmpty()) {
                                dailyObj.put(dKey, new JSONObject(singleResp));
                            }
                        } catch (Throwable ignored) {}
                    }
                }

                // Process dailyObj for user recovery across all recorded days
                Iterator<String> dKeys = dailyObj.keys();
                while (dKeys.hasNext()) {
                    String dKey = dKeys.next();
                    JSONObject dayUsers = dailyObj.optJSONObject(dKey);
                    if (dayUsers != null) {
                        Iterator<String> uKeys = dayUsers.keys();
                        while (uKeys.hasNext()) {
                            String dUid = uKeys.next();
                            if (!userMap.containsKey(dUid)) {
                                UserInfo du = new UserInfo();
                                du.uid = dUid;
                                try {
                                    Date dayDate = dayFmt.parse(dKey);
                                    if (dayDate != null) {
                                        du.firstSeen = dayDate.getTime();
                                        du.lastSeen = dayDate.getTime();
                                    }
                                } catch (Throwable ignored) {}
                                du.statusText = "Офлайн";
                                userMap.put(dUid, du);
                            }
                        }
                    }
                }

                // 4. Build 7-day timeline for Activity Chart
                Set<String> weekUsers = new HashSet<>();
                for (int i = 0; i < 7; i++) {
                    String dKey = dayKeys.get(i);
                    String dLabel = dayLabels.get(i);
                    int dayCount = 0;

                    JSONObject dayUsers = dailyObj.optJSONObject(dKey);
                    if (dayUsers != null) {
                        dayCount = dayUsers.length();
                        Iterator<String> it = dayUsers.keys();
                        while (it.hasNext()) {
                            weekUsers.add(it.next());
                        }
                    }

                    if (dKey.equals(todayKey)) {
                        dayCount = Math.max(dayCount, stats.activeNow);
                        stats.todayUnique = dayCount;
                    }

                    stats.chartLabels.add(dLabel);
                    stats.chartValues.add(dayCount);
                }
                stats.weekUnique = Math.max(weekUsers.size(), stats.todayUnique);

                // 5. Fetch reviews count and rating directly via /reviews.json
                try {
                    String rResp = request("/reviews", "GET", null);
                    if (rResp != null && !rResp.equals("null") && !rResp.trim().isEmpty()) {
                        JSONObject rObj = new JSONObject(rResp);
                        stats.totalReviews = rObj.length();
                        int sumStars = 0;
                        int count = 0;
                        Iterator<String> rKeys = rObj.keys();
                        while (rKeys.hasNext()) {
                            JSONObject rp = rObj.optJSONObject(rKeys.next());
                            if (rp != null) {
                                JSONObject plain = AdminSecurity.decryptPacket(rp);
                                sumStars += plain.optInt("stars", 5);
                                count++;
                                String rUid = plain.optString("uid", "");
                                if (!rUid.isEmpty() && !userMap.containsKey(rUid)) {
                                    UserInfo ru = new UserInfo();
                                    ru.uid = rUid;
                                    ru.device = plain.optString("device", plain.optString("d", "Android Device"));
                                    ru.version = plain.optString("version", plain.optString("v", "1.66"));
                                    ru.lastSeen = plain.optLong("timestamp", plain.optLong("t", 0));
                                    userMap.put(rUid, ru);
                                }
                            }
                        }
                        if (count > 0) stats.avgStars = (double) sumStars / count;
                    }
                } catch (Throwable ignored) {}

                // Combine and sort all users
                stats.allUsers.addAll(userMap.values());
                Collections.sort(stats.allUsers, (a, b) -> {
                    if (a.isOnline != b.isOnline) return a.isOnline ? -1 : 1;
                    return Long.compare(b.lastSeen, a.lastSeen);
                });
                stats.totalUsersAllTime = Math.max(stats.allUsers.size(), stats.weekUnique);

                main.post(() -> cb.onSuccess(stats));
            } catch (Throwable t) {
                main.post(() -> cb.onError(t.getMessage()));
            }
        });
    }

    public static void fetchReviews(Callback<List<ReviewItem>> cb) {
        AdminApp.get().io.execute(() -> {
            try {
                String resp = request("/reviews", "GET", null);
                List<ReviewItem> list = new ArrayList<>();
                if (resp != null && !resp.equals("null") && !resp.trim().isEmpty()) {
                    JSONObject obj = new JSONObject(resp);
                    Iterator<String> keys = obj.keys();
                    while (keys.hasNext()) {
                        String id = keys.next();
                        JSONObject rPacket = obj.optJSONObject(id);
                        if (rPacket != null) {
                            long topTime = rPacket.optLong("t", 0);
                            JSONObject plain = AdminSecurity.decryptPacket(rPacket);

                            ReviewItem item = new ReviewItem();
                            item.id = id;
                            item.stars = plain.optInt("stars", 5);
                            item.comment = plain.optString("comment", "");
                            item.version = plain.optString("version", plain.optString("v", "1.66"));
                            item.versionCode = plain.optInt("versionCode", plain.optInt("vc", 70));
                            item.device = plain.optString("device", plain.optString("d", "Android Device"));
                            item.deviceId = plain.optString("uid", "dev_unknown");
                            item.timestamp = plain.optLong("timestamp", plain.optLong("t", topTime));
                            list.add(item);
                        }
                    }
                }
                Collections.sort(list, (a, b) -> Long.compare(b.timestamp, a.timestamp));
                main.post(() -> cb.onSuccess(list));
            } catch (Throwable t) {
                main.post(() -> cb.onError(t.getMessage()));
            }
        });
    }

    public static void deleteReview(String id, Callback<Boolean> cb) {
        AdminApp.get().io.execute(() -> {
            try {
                request("/reviews/" + id, "DELETE", null);
                main.post(() -> cb.onSuccess(true));
            } catch (Throwable t) {
                main.post(() -> cb.onError(t.getMessage()));
            }
        });
    }

    public static void getLatestUpdate(Callback<UpdateMeta> cb) {
        AdminApp.get().io.execute(() -> {
            try {
                String resp = request("/updates/latest", "GET", null);
                if (resp == null || resp.trim().isEmpty() || resp.equals("null")) {
                    main.post(() -> cb.onSuccess(null));
                    return;
                }
                JSONObject obj = new JSONObject(resp);
                if (obj.optBoolean("deleted", false) || !obj.has("versionCode") || obj.optInt("versionCode", 0) <= 0) {
                    main.post(() -> cb.onSuccess(null));
                    return;
                }
                UpdateMeta meta = new UpdateMeta();
                meta.version = obj.optString("version", "");
                meta.versionCode = obj.optInt("versionCode", 0);
                meta.url = obj.optString("url", "");
                meta.description = obj.optString("description", "");
                meta.hasBase64 = obj.optBoolean("has_base64", false);
                meta.forced = obj.optBoolean("forced", false) || obj.optBoolean("mandatory", false);
                meta.publishedAt = obj.optLong("publishedAt", 0);
                meta.sizeBytes = obj.optLong("size_bytes", 0);
                main.post(() -> cb.onSuccess(meta));
            } catch (Throwable t) {
                main.post(() -> cb.onError(t.getMessage()));
            }
        });
    }

    public static void deleteUpdate(Callback<Boolean> cb) {
        AdminApp.get().io.execute(() -> {
            try {
                request("/updates/latest", "DELETE", null);
                request("/updates/apk_base64", "DELETE", null);
                request("/updates/latest", "PUT", "{\"deleted\":true,\"versionCode\":0,\"version\":\"\"}");
                main.post(() -> cb.onSuccess(true));
            } catch (Throwable t) {
                main.post(() -> cb.onError(t.getMessage()));
            }
        });
    }

    public static void publishUpdate(String version, int versionCode, String url, String description, boolean forced, Callback<Boolean> cb) {
        AdminApp.get().io.execute(() -> {
            try {
                JSONObject obj = new JSONObject();
                obj.put("version", version);
                obj.put("versionCode", versionCode);
                obj.put("url", url);
                obj.put("description", description);
                obj.put("has_base64", false);
                obj.put("forced", forced);
                obj.put("deleted", false);
                obj.put("publishedAt", System.currentTimeMillis());

                request("/updates/latest", "PUT", obj.toString());
                main.post(() -> cb.onSuccess(true));
            } catch (Throwable t) {
                main.post(() -> cb.onError(t.getMessage()));
            }
        });
    }

    public static void uploadApkBase64(String base64, String version, int versionCode, String desc, boolean forced, Callback<Boolean> cb) {
        AdminApp.get().io.execute(() -> {
            try {
                String quoted = JSONObject.quote(base64);
                request("/updates/apk_base64", "PUT", quoted);

                JSONObject meta = new JSONObject();
                meta.put("version", version);
                meta.put("versionCode", versionCode);
                meta.put("description", desc);
                meta.put("has_base64", true);
                meta.put("forced", forced);
                meta.put("deleted", false);
                meta.put("publishedAt", System.currentTimeMillis());
                meta.put("size_bytes", base64.length() * 3 / 4);

                request("/updates/latest", "PUT", meta.toString());
                main.post(() -> cb.onSuccess(true));
            } catch (Throwable t) {
                main.post(() -> cb.onError(t.getMessage()));
            }
        });
    }

    public static void downloadApkBase64(Callback<byte[]> cb) {
        AdminApp.get().io.execute(() -> {
            try {
                String resp = request("/updates/apk_base64", "GET", null);
                if (resp == null || resp.equals("null") || resp.trim().isEmpty()) {
                    throw new IOException("Файл APK в базе данных отсутствует");
                }
                String raw = resp.trim();
                if (raw.startsWith("\"") && raw.endsWith("\"")) {
                    raw = raw.substring(1, raw.length() - 1);
                }
                raw = raw.replace("\\\"", "\"").replace("\\\\", "\\").replace("\\/", "/");
                byte[] bytes = android.util.Base64.decode(raw, android.util.Base64.DEFAULT);
                main.post(() -> cb.onSuccess(bytes));
            } catch (Throwable t) {
                main.post(() -> cb.onError(t.getMessage()));
            }
        });
    }

    public static void fetchAllRooms(Callback<List<AdminRoomItem>> cb) {
        AdminApp.get().io.execute(() -> {
            try {
                String resp = request("/rooms", "GET", null);
                List<AdminRoomItem> list = new ArrayList<>();
                if (resp != null && !resp.equals("null") && !resp.trim().isEmpty()) {
                    JSONObject obj = new JSONObject(resp);
                    Iterator<String> keys = obj.keys();
                    while (keys.hasNext()) {
                        String id = keys.next();
                        JSONObject rObj = obj.optJSONObject(id);
                        if (rObj != null) {
                            AdminRoomItem item = new AdminRoomItem();
                            item.id = id;
                            item.title = rObj.optString("title", "");
                            item.animeTitle = rObj.optString("animeTitle", item.title.isEmpty() ? "Комната" : item.title);
                            item.animePoster = rObj.optString("animePoster", "");
                            item.episode = rObj.optDouble("episode", 1.0);
                            item.voice = rObj.optString("voice", "");
                            item.onlineCount = rObj.optInt("onlineCount", 1);
                            item.maxMembers = rObj.optInt("maxMembers", 10);
                            item.startTimeMsk = rObj.optLong("startTimeMsk", 0);
                            item.isPrivate = rObj.optBoolean("isPrivate", false);
                            item.created = rObj.optLong("created", 0);
                            item.lastActivity = rObj.optLong("lastActivity", 0);
                            list.add(item);
                        }
                    }
                }
                Collections.sort(list, (a, b) -> Long.compare(b.lastActivity, a.lastActivity));
                main.post(() -> cb.onSuccess(list));
            } catch (Throwable t) {
                main.post(() -> cb.onError(t.getMessage()));
            }
        });
    }

    public static void deleteRoom(String roomId, Callback<Boolean> cb) {
        AdminApp.get().io.execute(() -> {
            try {
                request("/rooms/" + roomId, "DELETE", null);
                main.post(() -> cb.onSuccess(true));
            } catch (Throwable t) {
                main.post(() -> cb.onError(t.getMessage()));
            }
        });
    }
}
