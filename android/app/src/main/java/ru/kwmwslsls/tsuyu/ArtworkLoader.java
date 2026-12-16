package ru.kwmwslsls.tsuyu;

import android.net.Uri;
import android.widget.ImageView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions;

/** Remote artwork loading with view-aware cancellation, bounded decoding and Glide caching. */
public final class ArtworkLoader {
    private static final int MAX_DECODED_EDGE = 1440;

    private ArtworkLoader() { }

    public static void load(ImageView view, String rawUrl) {
        if (view == null) return;
        String url = normalizeHttpsUrl(rawUrl);
        if (url.isEmpty()) {
            Glide.with(view).clear(view);
            view.setImageDrawable(null);
            return;
        }
        Glide.with(view)
                .load(url)
                .override(MAX_DECODED_EDGE, MAX_DECODED_EDGE)
                .diskCacheStrategy(DiskCacheStrategy.AUTOMATIC)
                .placeholder(R.drawable.bg_poster_placeholder)
                .error(R.drawable.bg_poster_placeholder)
                .transition(DrawableTransitionOptions.withCrossFade())
                .into(view);
    }

    private static String normalizeHttpsUrl(String rawUrl) {
        if (rawUrl == null) return "";
        String value = rawUrl.trim();
        if (value.startsWith("//")) value = "https:" + value;
        try {
            Uri uri = Uri.parse(value);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                    || uri.getUserInfo() != null) return "";
            return uri.toString();
        } catch (RuntimeException ignored) {
            return "";
        }
    }
}
