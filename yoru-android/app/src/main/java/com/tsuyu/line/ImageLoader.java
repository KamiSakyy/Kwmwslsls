package com.tsuyu.line;

import android.content.Context;
import android.graphics.*;
import android.net.Uri;
import android.os.Build;
import android.util.LruCache;
import android.widget.ImageView;
import java.io.*;
import java.lang.ref.WeakReference;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;

public final class ImageLoader {
    private static final String CHROME = Src.u(169);
    private static final long MAX_DISK_SIZE = 75L * 1024L * 1024L;
    private static final long TRIM_TARGET_SIZE = 50L * 1024L * 1024L;
    private static final char[] HEX_CHARS = "0123456789abcdef".toCharArray();
    private static final String ACCEPT_HEADER = Build.VERSION.SDK_INT >= 31
            ? "image/avif,image/webp,image/apng,image/*,*/*;q=0.8"
            : "image/webp,image/apng,image/*,*/*;q=0.8";

    private final Context context;
    private final LruCache<String, Bitmap> memCache;
    private final ConcurrentHashMap<String, ArrayList<WeakReference<ImageView>>> waiters = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Boolean> fixTried = new ConcurrentHashMap<>();
    private final Set<String> prefetching = ConcurrentHashMap.newKeySet();
    private final Object waitLock = new Object();
    private final AtomicLong currentDiskUsage = new AtomicLong(-1);
    private volatile int generation;
    private volatile long lastTrim;
    private final ThreadPoolExecutor diskPool;
    private final ThreadPoolExecutor netPool;

    private static final class KeyedTask implements Runnable {
        final String key;
        final Runnable body;
        KeyedTask(String key, Runnable body) {
            this.key = key;
            this.body = body;
        }
        @Override
        public void run() {
            body.run();
        }
    }

    public ImageLoader(Context c) {
        context = c.getApplicationContext();
        RejectedExecutionHandler evictionHandler = (r, executor) -> {
            if (!executor.isShutdown()) {
                Runnable dropped = executor.getQueue().poll();
                if (dropped instanceof KeyedTask) {
                    dropWaiters(((KeyedTask) dropped).key);
                }
                if (!executor.getQueue().offer(r) && r instanceof KeyedTask) {
                    dropWaiters(((KeyedTask) r).key);
                }
            } else if (r instanceof KeyedTask) {
                dropWaiters(((KeyedTask) r).key);
            }
        };
        diskPool = new ThreadPoolExecutor(
                2, 4, 15L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(256),
                r -> {
                    Thread t = new Thread(r, "yoru-img-disk");
                    t.setPriority(Thread.NORM_PRIORITY);
                    t.setDaemon(true);
                    return t;
                },
                evictionHandler
        );
        diskPool.allowCoreThreadTimeOut(true);
        netPool = new ThreadPoolExecutor(
                4, 6, 15L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(256),
                r -> {
                    Thread t = new Thread(r, "yoru-img-net");
                    t.setPriority(Thread.NORM_PRIORITY - 1);
                    t.setDaemon(true);
                    return t;
                },
                evictionHandler
        );
        netPool.allowCoreThreadTimeOut(true);

        int maxMemory = (int) (Runtime.getRuntime().maxMemory() / 1024);
        int cacheSize = Math.max(8192, maxMemory / 8);
        memCache = new LruCache<String, Bitmap>(cacheSize) {
            @Override
            protected int sizeOf(String key, Bitmap bitmap) {
                return bitmap != null ? (bitmap.getAllocationByteCount() / 1024) : 0;
            }
        };

        deleteOldDiskCache();
        ensureCacheDir();
        initDiskUsage();
    }

    private void dropWaiters(String key) {
        if (key == null) return;
        synchronized (waitLock) {
            waiters.remove(key);
        }
    }

    private void initDiskUsage() {
        diskPool.execute(() -> {
            try {
                File dir = cacheDir();
                File[] files = dir.listFiles();
                long total = 0;
                if (files != null) {
                    for (File f : files) {
                        if (!f.getName().equals(".nomedia")) total += f.length();
                    }
                }
                currentDiskUsage.set(total);
                if (total > MAX_DISK_SIZE) trimDiskLru();
            } catch (Exception ignored) {}
        });
    }

    public void clear() {
        generation++;
        memCache.evictAll();
        synchronized (waitLock) {
            waiters.clear();
        }
        prefetching.clear();
        erase(cacheDir());
        ensureCacheDir();
        currentDiskUsage.set(0);
    }

    public void trimMemory(int level) {
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_MODERATE) {
            memCache.evictAll();
        } else if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            memCache.trimToSize(memCache.size() / 2);
        }
    }

    public Bitmap peek(String rawUrl) {
        if (rawUrl == null || rawUrl.isEmpty()) return null;
        String url = ApiRepository.safeUrl(rawUrl);
        String key = !url.isEmpty() ? url : rawUrl;
        Bitmap cached = memCache.get(key);
        return (cached != null && !cached.isRecycled()) ? cached : null;
    }

    public void prefetch(String rawUrl) {
        if (rawUrl == null || rawUrl.isEmpty()) return;
        String url = ApiRepository.safeUrl(rawUrl);
        if (url.isEmpty()) return;
        Bitmap cached = memCache.get(url);
        if (cached != null && !cached.isRecycled()) return;
        if (!prefetching.add(url)) return;
        netPool.execute(() -> {
            try {
                File file = cacheFile(url);
                if (file != null && file.exists()) {
                    Bitmap b = decodeFileFast(file, 540, 810);
                    if (b != null) {
                        memCache.put(url, b);
                        return;
                    }
                }
                App app = App.app();
                if (app != null && app.traffic != null && !app.traffic.connected()) return;
                byte[] bytes = downloadBytes(url);
                if (bytes != null && bytes.length >= 64) {
                    if (file != null) saveRaw(file, bytes);
                    Bitmap b = decodeBytesFast(bytes, 540, 810);
                    if (b != null) memCache.put(url, b);
                }
            } catch (Throwable ignored) {
            } finally {
                prefetching.remove(url);
            }
        });
    }

    public void load(ImageView view, Anime a) {
        if (a != null && (a.poster == null || a.poster.isEmpty()) && a.malId > 0) {
            String fixKey = a.key();
            WeakReference<ImageView> ref = new WeakReference<>(view);
            ApiRepository.posterFix(a, () -> {
                try {
                    ImageView target = ref.get();
                    if (target != null && fixKey.equals(target.getTag())) {
                        loadInternal(target, a.poster, a.key(), a);
                    }
                } catch (Exception ignored) {}
            });
        }
        loadInternal(view, a == null ? "" : a.poster, a == null ? "yoru" : a.key(), a);
    }

    public void load(ImageView view, String url, String fallback) {
        loadInternal(view, url, fallback, null);
    }

    public Bitmap get(String rawUrl) {
        if (rawUrl == null || rawUrl.isEmpty()) return null;
        String url = ApiRepository.safeUrl(rawUrl);
        String key = !url.isEmpty() ? url : rawUrl;
        Bitmap cached = memCache.get(key);
        if (cached != null && !cached.isRecycled()) return cached;
        try {
            File file = cacheFile(key);
            if (file != null && file.exists()) {
                Bitmap b = decodeFileFast(file, 960, 960);
                if (b != null) {
                    memCache.put(key, b);
                    return b;
                }
            }
            byte[] bytes = downloadBytes(url);
            if (bytes != null && bytes.length >= 64) {
                if (file != null) saveRaw(file, bytes);
                Bitmap decoded = decodeBytesFast(bytes, 960, 960);
                if (decoded != null) {
                    memCache.put(key, decoded);
                }
                return decoded;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static int targetDim(int measured, int fallback) {
        if (measured <= 0) return fallback;
        return Math.max(160, Math.min(measured, 1280));
    }

    private boolean hasActiveWaiter(String key) {
        synchronized (waitLock) {
            ArrayList<WeakReference<ImageView>> list = waiters.get(key);
            if (list == null) return false;
            Iterator<WeakReference<ImageView>> it = list.iterator();
            while (it.hasNext()) {
                ImageView iv = it.next().get();
                if (iv == null || !key.equals(iv.getTag())) {
                    it.remove();
                } else {
                    return true;
                }
            }
            return false;
        }
    }

    private void deliver(String key, int gen, Bitmap ready) {
        ArrayList<WeakReference<ImageView>> targets;
        synchronized (waitLock) {
            targets = waiters.remove(key);
        }
        App current = App.app();
        if (targets == null || current == null) return;
        current.main.post(() -> {
            if (gen != generation) return;
            for (WeakReference<ImageView> ref : targets) {
                ImageView target = ref.get();
                if (target != null && key.equals(target.getTag())) {
                    if (ready != null && !ready.isRecycled()) {
                        boolean hadDrawable = target.getDrawable() != null;
                        target.setImageBitmap(ready);
                        if (!hadDrawable && TsuyuMotion.animationsEnabled(target.getContext())) {
                            target.animate().cancel();
                            target.setAlpha(0f);
                            target.animate().alpha(1f).setDuration(180L).setInterpolator(TsuyuMotion.DECEL).start();
                        } else {
                            target.setAlpha(1f);
                        }
                    } else {
                        target.setImageDrawable(null);
                        target.setAlpha(1f);
                    }
                }
            }
        });
    }

    private void loadInternal(ImageView view, String raw, String fallback, Anime a) {
        if (view == null) return;
        String url = ApiRepository.safeUrl(raw);
        String key = !url.isEmpty() ? url : (fallback == null || fallback.isEmpty() ? "yoru" : fallback);
        Object oldTag = view.getTag();
        boolean sameKey = key.equals(oldTag);

        if (sameKey && view.getDrawable() != null) {
            return;
        }

        Bitmap cached = memCache.get(key);
        if (cached != null && !cached.isRecycled()) {
            view.setTag(key);
            view.animate().cancel();
            view.setAlpha(1f);
            view.setImageBitmap(cached);
            return;
        }

        view.setTag(key);
        if (!sameKey) {
            view.animate().cancel();
            view.setAlpha(1f);
            view.setImageDrawable(null);
        }

        App appRef = App.app();
        boolean saving = appRef != null && appRef.savingMobile();
        int reqW = targetDim(view.getWidth(), saving ? 360 : 540);
        int reqH = targetDim(view.getHeight(), saving ? 540 : 810);

        boolean leader = false;
        synchronized (waitLock) {
            ArrayList<WeakReference<ImageView>> list = waiters.get(key);
            if (list == null) {
                list = new ArrayList<>();
                waiters.put(key, list);
                leader = true;
            }
            list.add(new WeakReference<>(view));
        }
        if (!leader) return;

        int gen = generation;
        WeakReference<ImageView> leaderRef = new WeakReference<>(view);
        diskPool.execute(new KeyedTask(key, () -> {
            Bitmap ready = null;
            boolean handedOff = false;
            try {
                ready = memCache.get(key);
                if (ready == null || ready.isRecycled()) {
                    ready = null;
                    File file = cacheFile(key);
                    if (file.exists()) {
                        Bitmap b = decodeFileFast(file, reqW, reqH);
                        if (b != null) {
                            file.setLastModified(System.currentTimeMillis());
                            memCache.put(key, b);
                            ready = b;
                        } else {
                            long len = file.length();
                            if (file.delete()) currentDiskUsage.addAndGet(-len);
                        }
                    }
                    if (ready == null && !url.isEmpty()) {
                        App app = App.app();
                        boolean online = app == null || app.traffic == null || app.traffic.connected();
                        if (online && hasActiveWaiter(key)) {
                            handedOff = true;
                            netPool.execute(new KeyedTask(key, () -> fetchAndDeliver(key, url, a, leaderRef, file, reqW, reqH, gen)));
                            return;
                        }
                    }
                }
                if (gen != generation) ready = null;
            } catch (Exception ignored) {
            } finally {
                if (!handedOff) deliver(key, gen, ready);
            }
        }));
    }

    private void fetchAndDeliver(String key, String url, Anime a, WeakReference<ImageView> leaderRef, File file, int reqW, int reqH, int gen) {
        Bitmap ready = null;
        try {
            if (!hasActiveWaiter(key)) return;
            byte[] bytes = downloadBytes(url);
            if (bytes != null && bytes.length >= 64) {
                saveRaw(file, bytes);
                ready = decodeBytesFast(bytes, reqW, reqH);
                if (ready != null) {
                    memCache.put(key, ready);
                }
            }
            App app = App.app();
            boolean online = app == null || app.traffic == null || app.traffic.connected();
            if (ready == null && !url.isEmpty() && a != null && a.malId > 0 && online
                    && fixTried.putIfAbsent("fail:" + a.malId, Boolean.TRUE) == null) {
                try {
                    ApiRepository.posterFixReplace(a, () -> {
                        try {
                            ImageView target = leaderRef.get();
                            if (target != null && key.equals(target.getTag())) {
                                loadInternal(target, a.poster, a.key(), a);
                            }
                        } catch (Exception ignored) {}
                    });
                } catch (Exception ignored) {}
            }
            if (gen != generation) ready = null;
        } catch (Exception ignored) {
        } finally {
            deliver(key, gen, ready);
        }
    }

    private static Bitmap decodeFileFast(File file, int reqW, int reqH) {
        try {
            if (file == null || !file.exists()) return null;
            if (Build.VERSION.SDK_INT >= 28) {
                ImageDecoder.Source src = ImageDecoder.createSource(file);
                return decodeWithImageDecoder(src, reqW, reqH);
            }
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), o);
            if (o.outWidth <= 0 || o.outHeight <= 0) return null;
            o.inSampleSize = calculateInSampleSize(o.outWidth, o.outHeight, reqW, reqH);
            o.inJustDecodeBounds = false;
            o.inPreferredConfig = Bitmap.Config.ARGB_8888;
            return BitmapFactory.decodeFile(file.getAbsolutePath(), o);
        } catch (Throwable e) {
            return null;
        }
    }

    private static Bitmap decodeBytesFast(byte[] data, int reqW, int reqH) {
        if (data == null || data.length < 64) return null;
        try {
            if (Build.VERSION.SDK_INT >= 28) {
                ImageDecoder.Source src = ImageDecoder.createSource(ByteBuffer.wrap(data));
                return decodeWithImageDecoder(src, reqW, reqH);
            }
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, o);
            if (o.outWidth <= 0 || o.outHeight <= 0) return null;
            o.inSampleSize = calculateInSampleSize(o.outWidth, o.outHeight, reqW, reqH);
            o.inJustDecodeBounds = false;
            o.inPreferredConfig = Bitmap.Config.ARGB_8888;
            return BitmapFactory.decodeByteArray(data, 0, data.length, o);
        } catch (Throwable e) {
            return null;
        }
    }

    private static Bitmap decodeWithImageDecoder(ImageDecoder.Source source, int reqW, int reqH) throws IOException {
        if (Build.VERSION.SDK_INT < 28) return null;
        return ImageDecoder.decodeBitmap(source, (decoder, info, src) -> {
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            int w = info.getSize().getWidth();
            int h = info.getSize().getHeight();
            if (w > 0 && h > 0 && (w > reqW || h > reqH)) {
                float scale = Math.min((float) reqW / w, (float) reqH / h);
                int outW = Math.max(1, Math.round(w * scale));
                int outH = Math.max(1, Math.round(h * scale));
                decoder.setTargetSize(outW, outH);
            }
        });
    }

    private static int calculateInSampleSize(int width, int height, int reqWidth, int reqHeight) {
        int inSampleSize = 1;
        if (height > reqHeight || width > reqWidth) {
            int halfHeight = height / 2;
            int halfWidth = width / 2;
            while ((halfHeight / inSampleSize) >= reqHeight && (halfWidth / inSampleSize) >= reqWidth) {
                inSampleSize *= 2;
            }
        }
        return Math.max(1, inSampleSize);
    }

    private byte[] downloadBytes(String url) {
        for (String candidate : imageCandidates(url)) {
            try {
                return fetchBytes(candidate);
            } catch (Exception ignored) {}
        }
        return null;
    }

    private ArrayList<String> imageCandidates(String url) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        String safe = ApiRepository.safeUrl(url);
        if (safe.isEmpty()) return new ArrayList<>();
        out.add(safe);
        App app = App.app();
        boolean saveMobile = app != null && app.traffic != null && (app.traffic.mobile() || app.savingMobile());
        if (!saveMobile) {
            String high = highQuality(safe);
            out.add(high);
            String low = safe.toLowerCase(Locale.ROOT);
            if (low.contains(Src.u(7)) && low.endsWith(".jpg")) {
                out.add(safe.replace("_thumb.jpg", ".jpg"));
            }
            if (low.contains("?size=min")) {
                out.add(safe.replace("?size=min", ""));
                out.add(safe.replace("size=min", "size=orig"));
                out.add(safe.replace("size=min", "size=max"));
            }
        }
        String low = safe.toLowerCase(Locale.ROOT);
        if (low.contains(Src.u(129))) {
            String pathAndQuery = extractPath(safe);
            String[] mirrors = {Src.u(73), Src.u(212), Src.u(77), Src.u(75), Src.u(213)};
            for (String m : mirrors) out.add(m + pathAndQuery);
            if (safe.contains("/original/")) {
                String prev = pathAndQuery.replace("/original/", "/preview/");
                for (String m : mirrors) out.add(m + prev);
            }
        } else if (low.contains(Src.u(125)) || low.contains(Src.u(5)) || low.contains("/storage/releases/")) {
            String pathAndQuery = extractPath(safe);
            String[] mirrors = {Src.u(14), Src.u(214), Src.u(185), Src.u(215)};
            for (String m : mirrors) out.add(m + pathAndQuery);
        }
        return new ArrayList<>(out);
    }

    private static String extractPath(String url) {
        try {
            Uri u = Uri.parse(url);
            String path = u.getEncodedPath();
            String query = u.getEncodedQuery();
            return (path != null ? path : "") + (query != null && !query.isEmpty() ? "?" + query : "");
        } catch (Exception e) {
            return "";
        }
    }

    private static String highQuality(String safe) {
        String s = safe.replace("_thumb.jpg", ".jpg")
                .replace("/thumbs/", "/")
                .replace("/resized/preview/", "/uploads/")
                .replace("/resized/preview_main/", "/uploads/");
        s = s.replace("?size=min", "").replace("size=min", "size=orig");
        return s;
    }

    private byte[] fetchBytes(String url) throws Exception {
        HashMap<String, String> h = new HashMap<>();
        String referer = refererFor(url);
        if (!referer.isEmpty()) h.put("Referer", referer);
        try {
            byte[] data = Net.imageBytes(url, h, ACCEPT_HEADER, CHROME, 12 * 1024 * 1024);
            if (data.length < 64) throw new IOException("image");
            return data;
        } catch (Net.HttpCode e) {
            throw new IOException("image");
        }
    }

    private File cacheDir() {
        return new File(context.getCacheDir(), "yoru-image-cache");
    }

    private void ensureCacheDir() {
        try {
            File dir = cacheDir();
            if (!dir.exists()) dir.mkdirs();
            new File(dir, ".nomedia").createNewFile();
        } catch (Exception ignored) {}
    }

    private static String bytesToHex(byte[] bytes) {
        char[] out = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            int v = bytes[i] & 0xFF;
            out[i * 2] = HEX_CHARS[v >>> 4];
            out[i * 2 + 1] = HEX_CHARS[v & 0x0F];
        }
        return new String(out);
    }

    private File cacheFile(String key) {
        String hash = Integer.toHexString(key.hashCode());
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
            hash = bytesToHex(bytes);
        } catch (Exception ignored) {}
        return new File(cacheDir(), hash + ".bin");
    }

    private void saveRaw(File file, byte[] raw) {
        try {
            ensureCacheDir();
            File tmp = new File(file.getParentFile(), file.getName() + ".tmp");
            try (OutputStream out = new BufferedOutputStream(new FileOutputStream(tmp))) {
                out.write(raw);
            }
            long oldLen = file.exists() ? file.length() : 0;
            if (file.exists()) file.delete();
            if (tmp.renameTo(file)) {
                long added = file.length() - oldLen;
                long total = currentDiskUsage.addAndGet(added);
                if (total > MAX_DISK_SIZE) {
                    trimMaybe();
                }
            }
        } catch (Exception ignored) {}
    }

    private static String refererFor(String url) {
        String host = host(url);
        if (host.contains(Src.u(5))) return Src.u(13);
        if (host.contains(Src.u(129))) return Src.u(78);
        if (host.contains(Src.u(125)) || host.contains(Src.u(5))) return Src.u(15);
        return originFor(url) + "/";
    }

    private static String originFor(String url) {
        try {
            Uri u = Uri.parse(url);
            String scheme = u.getScheme(), host = u.getHost();
            return scheme == null || host == null ? "" : scheme + "://" + host;
        } catch (Exception e) {
            return "";
        }
    }

    private static String host(String url) {
        try {
            String h = Uri.parse(url).getHost();
            return h == null ? "" : h.toLowerCase(Locale.ROOT);
        } catch (Exception e) {
            return "";
        }
    }

    private void trimMaybe() {
        long now = System.currentTimeMillis();
        if (now - lastTrim < 30_000L) return;
        lastTrim = now;
        diskPool.execute(this::trimDiskLru);
    }

    private void trimDiskLru() {
        try {
            File[] files = cacheDir().listFiles();
            if (files == null || files.length == 0) return;
            long size = 0;
            for (File f : files) {
                if (!f.getName().equals(".nomedia")) size += f.length();
            }
            currentDiskUsage.set(size);
            if (size <= MAX_DISK_SIZE) return;

            Arrays.sort(files, Comparator.comparingLong(File::lastModified));
            for (File f : files) {
                if (f.getName().equals(".nomedia")) continue;
                long n = f.length();
                if (f.delete()) {
                    size -= n;
                    currentDiskUsage.addAndGet(-n);
                }
                if (size <= TRIM_TARGET_SIZE) break;
            }
        } catch (Exception ignored) {}
    }

    private void deleteOldDiskCache() {
        erase(new File(context.getCacheDir(), "covers"));
        erase(new File(context.getFilesDir(), "yoru-image-cache"));
    }

    private static void erase(File f) {
        try {
            if (f == null || !f.exists()) return;
            if (f.isDirectory()) {
                File[] kids = f.listFiles();
                if (kids != null) for (File k : kids) erase(k);
            }
            f.delete();
        } catch (Exception ignored) {}
    }
}
