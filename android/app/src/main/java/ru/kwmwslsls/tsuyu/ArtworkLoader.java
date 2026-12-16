package ru.kwmwslsls.tsuyu;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Small async image loader with HTTPS normalization, downsampling and an LRU memory cache. */
public final class ArtworkLoader {
    private static final int MAX_CACHE_KB = 16 * 1024;
    private static final int MAX_IMAGE_BYTES = 12 * 1024 * 1024;
    private static final int MAX_DECODED_EDGE = 1440;
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(MAX_CACHE_KB) {
        @Override protected int sizeOf(String key, Bitmap value) {
            return Math.max(1, value.getByteCount() / 1024);
        }
    };
    private static final ExecutorService EXECUTOR = Executors.newFixedThreadPool(3);
    private ArtworkLoader() { }

    public static void load(ImageView view, String rawUrl) {
        if (view == null) return;
        String key = rawUrl == null ? "" : rawUrl.trim();
        view.setTag(key);
        if (key.isEmpty()) {
            view.setImageDrawable(null);
            return;
        }
        Bitmap cached = CACHE.get(key);
        if (cached != null) {
            view.setImageBitmap(cached);
            return;
        }
        view.setImageDrawable(null);
        EXECUTOR.execute(() -> {
            Bitmap bitmap = fetch(key);
            if (bitmap == null) return;
            CACHE.put(key, bitmap);
            view.post(() -> {
                if (key.equals(view.getTag())) view.setImageBitmap(bitmap);
            });
        });
    }

    private static Bitmap fetch(String rawUrl) {
        HttpURLConnection connection = null;
        try {
            String urlValue = rawUrl.startsWith("//") ? "https:" + rawUrl : rawUrl;
            URL url = new URL(urlValue);
            if (!"https".equalsIgnoreCase(url.getProtocol()) || url.getHost() == null) return null;
            connection = (HttpURLConnection) url.openConnection();
            connection.setConnectTimeout(9000);
            connection.setReadTimeout(12000);
            connection.setInstanceFollowRedirects(true);
            connection.setRequestProperty("User-Agent", "TSUYU-Android/1.0");
            connection.setRequestProperty("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8");
            int status = connection.getResponseCode();
            if (status < 200 || status >= 300) return null;
            int declared = connection.getContentLength();
            if (declared > MAX_IMAGE_BYTES) return null;
            byte[] bytes;
            try (InputStream input = connection.getInputStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (output.size() + count > MAX_IMAGE_BYTES) return null;
                    output.write(buffer, 0, count);
                }
                bytes = output.toByteArray();
            }
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
            int sample = 1;
            while (bounds.outWidth / sample > MAX_DECODED_EDGE || bounds.outHeight / sample > MAX_DECODED_EDGE) sample *= 2;
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;
            options.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
        } catch (Exception ignored) {
            return null;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }
}
