package ru.kwmwslsls.tsuyu;

import android.widget.ImageView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.DataSource;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.load.engine.GlideException;
import com.bumptech.glide.request.RequestListener;
import com.bumptech.glide.request.target.Target;
import com.bumptech.glide.load.model.GlideUrl;
import com.bumptech.glide.load.model.LazyHeaders;
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions;

/** Glide owns memory/disk caching, cancellation on recycled views and crossfades. */
public final class ArtworkLoader {
    private ArtworkLoader() { }

    public static void load(ImageView view, String rawUrl) { load(view, rawUrl, null); }

    public static void load(ImageView view, String rawUrl, Runnable ready) {
        if (view == null) return;
        try { loadSafe(view, rawUrl, ready); } catch (Exception ignored) {
            try { view.setImageResource(R.drawable.bg_poster_placeholder); } catch (Exception ignoredAgain) { }
            if (ready != null) ready.run();
        }
    }

    private static void loadSafe(ImageView view, String rawUrl, Runnable ready) {
        String key = rawUrl == null ? "" : rawUrl.trim();
        if (key.startsWith("//")) key = "https:" + key;
        if (!key.startsWith("https://")) {
            Glide.with(view).clear(view);
            view.setImageResource(R.drawable.bg_poster_placeholder);
            if (ready != null) ready.run();
            return;
        }
        key = SiteApiClient.imageProxy(view.getContext(), key);
        GlideUrl url = new GlideUrl(key, new LazyHeaders.Builder()
                .addHeader("User-Agent", "TSUYU-Android/1.1")
                .addHeader("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
                .build());
        com.bumptech.glide.RequestBuilder<android.graphics.drawable.Drawable> request = Glide.with(view)
                .load(url)
                .placeholder(R.drawable.bg_poster_placeholder)
                .error(R.drawable.bg_poster_placeholder)
                .diskCacheStrategy(DiskCacheStrategy.AUTOMATIC);
        if (Ui.motionEnabled(view.getContext())) request = request.transition(DrawableTransitionOptions.withCrossFade(180));
        else request = request.dontAnimate();
        if (ready != null) request = request.listener(new RequestListener<android.graphics.drawable.Drawable>() {
            @Override public boolean onLoadFailed(GlideException error, Object model, Target<android.graphics.drawable.Drawable> target, boolean first) { ready.run(); return false; }
            @Override public boolean onResourceReady(android.graphics.drawable.Drawable resource, Object model, Target<android.graphics.drawable.Drawable> target, DataSource source, boolean first) { ready.run(); return false; }
        });
        request.into(view);
    }
}
