package ru.kwmwslsls.tsuyu;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.drawable.Drawable;
import android.widget.ImageView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.RequestBuilder;
import com.bumptech.glide.RequestManager;
import com.bumptech.glide.load.DataSource;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.load.engine.GlideException;
import com.bumptech.glide.load.model.GlideUrl;
import com.bumptech.glide.load.model.LazyHeaders;
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions;
import com.bumptech.glide.request.RequestListener;
import com.bumptech.glide.request.target.Target;

/** Glide owns memory/disk caching, cancellation on recycled views and lifecycle-safe loading. */
public final class ArtworkLoader {
    private ArtworkLoader() { }

    public static void load(ImageView view, String rawUrl) { load(view, rawUrl, null); }

    public static void load(ImageView view, String rawUrl, Runnable ready) {
        if (view == null || isContextDestroyed(view.getContext())) {
            if (ready != null) ready.run();
            return;
        }
        String key = rawUrl == null ? "" : rawUrl.trim();
        if ("null".equalsIgnoreCase(key) || "undefined".equalsIgnoreCase(key)) key = "";
        if (key.startsWith("//")) key = "https:" + key;
        else if (key.startsWith("/")) {
            String base = UserStore.apiBase(view.getContext());
            while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
            key = base.startsWith("https://") ? base + key : "";
        }
        key = DirectApis.optimizeYandexImage(key, false);

        try {
            RequestManager glide = Glide.with(view);
            if (!key.startsWith("https://")) {
                glide.clear(view);
                view.setImageResource(R.drawable.bg_poster_placeholder);
                if (ready != null) ready.run();
                return;
            }
            RequestBuilder<Drawable> request = glide
                    .load(glideUrl(key))
                    .placeholder(R.drawable.bg_poster_placeholder)
                    .diskCacheStrategy(DiskCacheStrategy.AUTOMATIC);

            String yandexFallback = DirectApis.yandexOriginalFallback(key);
            if (!yandexFallback.isEmpty()) {
                request = request.error(glide.load(glideUrl(yandexFallback))
                        .error(R.drawable.bg_poster_placeholder)
                        .diskCacheStrategy(DiskCacheStrategy.AUTOMATIC));
            } else {
                request = request.error(R.drawable.bg_poster_placeholder);
            }

            if (Ui.motionEnabled(view.getContext())) request = request.transition(DrawableTransitionOptions.withCrossFade(160));
            else request = request.dontAnimate();

            if (ready != null) {
                request = request.listener(new RequestListener<Drawable>() {
                    @Override public boolean onLoadFailed(GlideException error, Object model, Target<Drawable> target, boolean first) {
                        ready.run();
                        return false;
                    }
                    @Override public boolean onResourceReady(Drawable resource, Object model, Target<Drawable> target, DataSource source, boolean first) {
                        ready.run();
                        return false;
                    }
                });
            }
            request.into(view);
        } catch (Exception ignored) {
            view.setImageResource(R.drawable.bg_poster_placeholder);
            if (ready != null) ready.run();
        }
    }

    private static GlideUrl glideUrl(String url) {
        return new GlideUrl(url, new LazyHeaders.Builder()
                .addHeader("User-Agent", DirectApis.MOBILE_CHROME_UA)
                .addHeader("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
                .build());
    }

    private static boolean isContextDestroyed(Context context) {
        Context current = context;
        while (current instanceof ContextWrapper) {
            if (current instanceof Activity) {
                Activity a = (Activity) current;
                return a.isDestroyed() || a.isFinishing();
            }
            current = ((ContextWrapper) current).getBaseContext();
        }
        if (current instanceof Activity) {
            Activity a = (Activity) current;
            return a.isDestroyed() || a.isFinishing();
        }
        return current == null;
    }
}
