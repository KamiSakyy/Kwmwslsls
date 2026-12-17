package com.tsuyu.line;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import com.google.android.material.materialswitch.MaterialSwitch;
import org.json.JSONArray;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.lang.ref.SoftReference;
import org.json.JSONObject;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

public final class TsuyuTheme {
    public static final int BG = 0xff07080a;
    public static final int NAV = 0xff0c0e12;
    public static final int SURFACE = 0xff101216;
    public static final int CARD = 0xff15181f;
    public static final int ELEVATED = 0xff1c2028;
    public static final int INPUT = 0xff1d2128;
    public static final int LINE = 0xff222732;
    public static final int DIVIDER = 0xff1a1e26;
    public static final int ACCENT = 0xff0a84ff;
    public static final int ACCENT_LINK = 0xff2b96ff;
    public static final int TEXT = 0xfff7f9fc;
    public static final int TEXT_SEC = 0xffb4bcc8;
    public static final int MUTED = 0xff848c99;
    public static final int SUBTLE = 0xff6b7380;
    public static final int BADGE_RED = 0xffea292c;
    public static final int PILL_DARK = 0xcc090b0f;
    public static final int OVERLAY_BTN = 0x8810131a;
    public static final int TRACK = 0xff4c525e;

    private static final String PREFS = "tsuyu_profile_v2";
    private static final ConcurrentHashMap<String, String> WIDE_CACHE = new ConcurrentHashMap<>();
    private static final Set<String> WIDE_IN_FLIGHT = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private static volatile Boolean squareCache;

    private TsuyuTheme() {}

    public static int accent() {
        return Ui.PURPLE != 0 ? Ui.PURPLE : ACCENT;
    }

    public static int bgColor() {
        return Ui.BG;
    }

    public static int navColor() {
        return Ui.NAV;
    }

    public static int surfaceColor() {
        return Ui.SURFACE;
    }

    public static int cardColor() {
        return Ui.CARD;
    }

    public static int lineColor() {
        return Ui.LINE;
    }

    public static boolean isSquareStyle(Context c) {
        Boolean cached = squareCache;
        if (cached != null) return cached;
        if (c == null) return false;
        try {
            boolean v = prefs(c).getBoolean("vk_square_style", false);
            squareCache = v;
            return v;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void setSquareStyle(Context c, boolean enabled) {
        squareCache = enabled;
        if (c == null) return;
        try {
            prefs(c).edit().putBoolean("vk_square_style", enabled).apply();
        } catch (Throwable ignored) {}
    }

    public static String canonKey(Anime a) {
        if (a == null) return "";
        if (a.malId > 0) return "mal:" + a.malId;
        if (a.anilistId > 0) return "ani:" + a.anilistId;
        String base = a.title != null && !a.title.trim().isEmpty() ? a.title : a.original;
        String plain = ApiRepository.plainName(base);
        if (plain != null && !plain.isEmpty()) return "t:" + plain;
        return a.key();
    }

    public static String franchiseKey(Anime a) {
        if (a == null) return "";
        String raw = a.title != null && !a.title.trim().isEmpty() ? a.title : a.original;
        if (raw == null || raw.isEmpty()) return canonKey(a);
        String s = raw.toLowerCase(Locale.ROOT);
        s = s.replaceAll("\\([^)]*\\)|\\[[^\\]]*\\]", " ");
        s = s.replaceAll("\\b(season|сезон|part|часть|cour|movie|фильм|special|спешл|ova|ona|tv|финал|final|the\\s+final|the\\s+movie|продолжение|глава|chapter)\\b", " ");
        s = s.replaceAll("\\b(viii|vii|vi|iv|iii|ii|ix|x)\\b", " ");
        s = s.replaceAll("[:;,.!?\\-–—/]+", " ");
        s = s.replaceAll("\\b\\d+\\b", " ");
        s = s.replaceAll("\\s+", " ").trim();
        if (s.length() < 3) return canonKey(a);
        return s;
    }

    public static List<Anime> uniqueAnime(List<Anime> rows) {
        ArrayList<Anime> out = new ArrayList<>();
        LinkedHashSet<String> seenKeys = new LinkedHashSet<>();
        LinkedHashSet<String> seenCanon = new LinkedHashSet<>();
        if (rows != null) {
            for (Anime a : rows) {
                if (a == null || !Anime.valid(a)) continue;
                String k = a.key();
                String ck = canonKey(a);
                if (!seenKeys.add(k)) continue;
                if (!ck.isEmpty() && !seenCanon.add(ck)) continue;
                out.add(a);
            }
        }
        return out;
    }

    public static float radius(Context c, float normalDp) {
        return radiusForMode(isSquareStyle(c), normalDp);
    }

    public static float radiusForMode(boolean square, float normalDp) {
        if (!square) return normalDp;
        return Math.max(2f, Math.min(6f, normalDp * 0.42f));
    }

    public static CharSequence highlightQuery(String text, String query, int accent) {
        if (text == null || text.isEmpty() || query == null) return text == null ? "" : text;
        String q = query.trim();
        if (q.length() < 2) return text;
        String lower = text.toLowerCase(Locale.ROOT);
        String qLower = q.toLowerCase(Locale.ROOT);
        int idx = lower.indexOf(qLower);
        if (idx < 0) return text;
        SpannableString ss = new SpannableString(text);
        int end = Math.min(text.length(), idx + qLower.length());
        ss.setSpan(new ForegroundColorSpan(accentLink(accent)), idx, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        ss.setSpan(new StyleSpan(Typeface.BOLD), idx, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return ss;
    }

    public static void applyCustomFont(View root) {
        if (root == null) return;
        App app = App.app();
        if (app == null || app.store == null || !app.store.ready() || !app.store.customFont()) return;
        applyCustomFontTree(root, root.getContext());
    }

    private static void applyCustomFontTree(View v, Context c) {
        if (v instanceof TextView) {
            TextView tv = (TextView) v;
            Typeface cur = tv.getTypeface();
            boolean bold = cur != null && cur.isBold();
            tv.setTypeface(Ui.typeface(c, bold));
        } else if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                applyCustomFontTree(g.getChildAt(i), c);
            }
        }
    }

    public static int onAccent(int color) {
        double r = ((color >> 16) & 0xff) / 255.0;
        double g = ((color >> 8) & 0xff) / 255.0;
        double b = (color & 0xff) / 255.0;
        double lum = 0.2126 * r + 0.7152 * g + 0.0722 * b;
        return lum > 0.62 ? 0xff090b0f : 0xffffffff;
    }

    public static int accentLink(int accent) {
        if (accent == ACCENT) return ACCENT_LINK;
        int r = Math.min(255, ((accent >> 16) & 0xff) + 20);
        int g = Math.min(255, ((accent >> 8) & 0xff) + 18);
        int b = Math.min(255, (accent & 0xff) + 12);
        return 0xff000000 | (r << 16) | (g << 8) | b;
    }

    public static int accentSoft(int accent) {
        return blend(0xff0b0d12, accent, 0.17f);
    }

    public static int accentBanner(int accent) {
        return blend(0xff0d1016, accent, 0.14f);
    }

    public static int accentBorder(int accent) {
        return blend(0xff141923, accent, 0.36f);
    }

    public static int blend(int base, int over, float ratio) {
        float inv = 1f - ratio;
        int r = Math.round(((base >> 16) & 0xff) * inv + ((over >> 16) & 0xff) * ratio);
        int g = Math.round(((base >> 8) & 0xff) * inv + ((over >> 8) & 0xff) * ratio);
        int b = Math.round((base & 0xff) * inv + (over & 0xff) * ratio);
        r = Math.max(0, Math.min(255, r));
        g = Math.max(0, Math.min(255, g));
        b = Math.max(0, Math.min(255, b));
        return 0xff000000 | (r << 16) | (g << 8) | b;
    }

    public static int withAlpha(int color, int alpha) {
        return (Math.max(0, Math.min(255, alpha)) << 24) | (color & 0x00ffffff);
    }

    public static GradientDrawable box(Context c, int fill, int strokeColor, float radiusDp, float strokeDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        float eff = (radiusDp <= 0f || radiusDp >= 90f) ? radiusDp : radius(c, radiusDp);
        d.setCornerRadius(Ui.dp(c, eff));
        if (strokeDp > 0f && Color.alpha(strokeColor) > 0) {
            d.setStroke(Math.max(1, Ui.dp(c, strokeDp)), strokeColor);
        }
        return d;
    }

    public static GradientDrawable circle(Context c, int fill, int strokeColor, float strokeDp) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(fill);
        if (strokeDp > 0f && Color.alpha(strokeColor) > 0) {
            d.setStroke(Math.max(1, Ui.dp(c, strokeDp)), strokeColor);
        }
        return d;
    }

    public static GradientDrawable pill(Context c, int fill) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(Ui.dp(c, 999));
        return d;
    }

    public static GradientDrawable topRounded(Context c, int fill, int strokeColor, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        float r = Ui.dp(c, radiusDp);
        d.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        if (Color.alpha(strokeColor) > 0) {
            d.setStroke(Math.max(1, Ui.dp(c, 1)), strokeColor);
        }
        return d;
    }

    public static void clipRound(View v, Context c, float radiusDp) {
        final int r = Ui.dp(c, radiusDp);
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), r);
            }
        });
        v.setClipToOutline(true);
    }

    public static void clipCircle(View v) {
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setOval(0, 0, view.getWidth(), view.getHeight());
            }
        });
        v.setClipToOutline(true);
    }

    public static View verifiedBadge(Context c, int sizeDp) {
        Ui.Icon icon = new Ui.Icon(c, "check_circle");
        icon.color = Ui.PURPLE;
        icon.filled = true;
        icon.setLayoutParams(Ui.lp(c, sizeDp, sizeDp));
        return icon;
    }

    public static String channelName(Anime a) {
        if (a == null) return "Tsuyu";
        if (a.studio != null && !a.studio.trim().isEmpty()) return a.studio.trim();
        if (a.genres != null && !a.genres.isEmpty()) return a.genres.get(0);
        if (a.type != null && !a.type.trim().isEmpty()) return a.type.trim();
        return "Tsuyu";
    }

    public static String channelLine(Anime a) {
        if (a == null) return "";
        String ch = channelName(a);
        if (a.studio != null && !a.studio.trim().isEmpty() && a.genres != null && !a.genres.isEmpty()) {
            return ch + " · " + a.genres.get(0);
        }
        String st = a.statusLabel();
        if (!st.isEmpty() && !st.equals(ch)) return ch + " · " + st;
        return ch;
    }

    public static String durationBadge(Anime a) {
        if (a == null) return "HD";
        if (a.durationMinutes > 0) {
            if (a.durationMinutes >= 60) {
                return String.format(Locale.ROOT, "%d:%02d:00", a.durationMinutes / 60, a.durationMinutes % 60);
            }
            return String.format(Locale.ROOT, "%02d:00", a.durationMinutes);
        }
        String eps = a.episodesLine();
        if (!eps.isEmpty()) return eps;
        return a.year > 0 ? String.valueOf(a.year) : "HD";
    }

    public static String statsLine(Anime a) {
        if (a == null) return "";
        StringBuilder sb = new StringBuilder();
        if (a.score > 0) sb.append(String.format(Locale.US, "★ %.1f", a.score));
        String eps = a.episodesLine();
        if (!eps.isEmpty()) {
            if (sb.length() > 0) sb.append(" • ");
            sb.append(eps);
        }
        if (a.year > 0) {
            if (sb.length() > 0) sb.append(" • ");
            sb.append(a.year);
        }
        return sb.toString();
    }

    public static float progressFraction(Anime a) {
        if (a == null || App.app() == null || App.app().store == null) return 0f;
        try {
            JSONObject p = App.app().store.progress(a);
            if (p == null || p.length() == 0) return 0f;
            int time = p.optInt("time", 0);
            int dur = p.optInt("duration", 0);
            if (dur > 0 && time > 0) {
                return Math.max(0.04f, Math.min(1f, time / (float) dur));
            }
            double ep = p.optDouble("episode", 0);
            int total = Math.max(a.episodes, a.episodesAired);
            if (ep > 0 && total > 0) {
                return Math.max(0.05f, Math.min(1f, (float) (ep / total)));
            }
        } catch (Throwable ignored) {}
        return 0f;
    }

    public static String wideThumb(Anime a) {
        if (a == null) return "";
        if (a.screenshots != null) {
            for (String s : a.screenshots) {
                if (s != null && s.startsWith("http")) return s;
            }
        }
        String cached = WIDE_CACHE.get(a.key());
        if (cached != null && !cached.isEmpty()) return cached;
        if (a.episodeList != null) {
            for (Anime.Episode ep : a.episodeList) {
                if (ep != null && ep.poster != null && ep.poster.startsWith("http") && !ep.poster.equals(a.poster)) {
                    return ep.poster;
                }
            }
        }
        return "";
    }

    public static void loadWideThumb(ImageView view, Anime a) {
        if (view == null || a == null || App.app() == null) return;
        String key = a.key();
        view.setTag(R.id.tsuyu_wide_key, key);
        String wide = wideThumb(a);
        if (!wide.isEmpty()) {
            App.app().images.load(view, wide, key + ":wide");
            return;
        }
        App.app().images.load(view, a);
        if (App.app().savingMobile()) return;
        if (!WIDE_IN_FLIGHT.add(key)) return;
        final WeakReference<ImageView> ref = new WeakReference<>(view);
        App.app().discovery.execute(() -> {
            try {
                String found = "";
                int mal = a.malId > 0 ? a.malId : parseIntSafe(a.id);
                if (mal > 0 && App.app().cache != null) {
                    JSONArray arr = App.app().cache.animeShots(mal, 30L * 24 * 60 * 60 * 1000L);
                    if (arr == null || arr.length() == 0) {
                        arr = App.app().cache.shots(mal, 30L * 24 * 60 * 60 * 1000L);
                    }
                    if (arr != null && arr.length() > 0) {
                        Object first = arr.opt(0);
                        if (first instanceof String) found = (String) first;
                        else if (first instanceof JSONObject) found = ((JSONObject) first).optString("original", ((JSONObject) first).optString("url", ""));
                    }
                }
                if (found.isEmpty() && WIDE_CACHE.size() < 240 && App.app().api != null) {
                    ArrayList<String> fetched = App.app().api.screenshotsOf(a);
                    if (fetched != null) {
                        for (String u : fetched) {
                            if (u != null && u.startsWith("http")) {
                                found = u;
                                break;
                            }
                        }
                    }
                }
                if (!found.isEmpty()) {
                    if (WIDE_CACHE.size() > 360) WIDE_CACHE.clear();
                    WIDE_CACHE.put(key, found);
                    final String url = found;
                    App.app().main.post(() -> {
                        ImageView target = ref.get();
                        if (target != null && key.equals(target.getTag(R.id.tsuyu_wide_key))) {
                            App.app().images.load(target, url, key + ":wide");
                        }
                    });
                }
            } catch (Throwable ignored) {
            } finally {
                WIDE_IN_FLIGHT.remove(key);
            }
        });
    }

    private static int parseIntSafe(String s) {
        if (s == null || s.isEmpty()) return 0;
        try { return Integer.parseInt(s.trim()); } catch (Exception e) { return 0; }
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static String profileName(Context c) {
        if (c == null) return "Tsuyu";
        String n = prefs(c).getString("name", "").trim();
        return n.isEmpty() ? "Tsuyu" : n;
    }

    public static void setProfileName(Context c, String name) {
        if (c == null) return;
        String clean = name == null ? "" : name.trim();
        if (clean.length() > 32) clean = clean.substring(0, 32);
        prefs(c).edit().putString("name", clean).apply();
    }

    public static final int REQ_PICK_AVATAR = 106;
    private static final Object AVATAR_LOCK = new Object();
    private static SoftReference<Bitmap> avatarCache;
    private static long avatarCacheStamp = -1L;

    public static File avatarFile(Context c) {
        return new File(c.getApplicationContext().getFilesDir(), "tsuyu_profile_avatar.jpg");
    }

    public static boolean hasCustomAvatar(Context c) {
        if (c == null) return false;
        try {
            File f = avatarFile(c);
            return f.isFile() && f.length() > 0;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static Bitmap loadCustomAvatar(Context c) {
        if (c == null) return null;
        try {
            File f = avatarFile(c);
            if (!f.isFile() || f.length() <= 0) {
                synchronized (AVATAR_LOCK) {
                    avatarCache = null;
                    avatarCacheStamp = -1L;
                }
                return null;
            }
            long stamp = f.lastModified();
            synchronized (AVATAR_LOCK) {
                if (avatarCache != null && avatarCacheStamp == stamp) {
                    Bitmap cached = avatarCache.get();
                    if (cached != null && !cached.isRecycled()) return cached;
                }
            }
            Bitmap decoded = BitmapFactory.decodeFile(f.getAbsolutePath());
            if (decoded != null) {
                synchronized (AVATAR_LOCK) {
                    avatarCache = new SoftReference<>(decoded);
                    avatarCacheStamp = stamp;
                }
            }
            return decoded;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static boolean saveCustomAvatar(Context c, Uri uri) {
        if (c == null || uri == null) return false;
        Context appCtx = c.getApplicationContext();
        Bitmap raw = null;
        Bitmap oriented = null;
        Bitmap cropped = null;
        try {
            int orientation = ExifInterface.ORIENTATION_NORMAL;
            try (InputStream ein = appCtx.getContentResolver().openInputStream(uri)) {
                if (ein != null) {
                    ExifInterface exif = new ExifInterface(ein);
                    orientation = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
                }
            } catch (Throwable ignored) {}
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream bin = appCtx.getContentResolver().openInputStream(uri)) {
                if (bin == null) return false;
                BitmapFactory.decodeStream(bin, null, bounds);
            }
            int bw = bounds.outWidth;
            int bh = bounds.outHeight;
            if (bw <= 0 || bh <= 0) return false;
            int target = 512;
            int sample = 1;
            int minDim = Math.min(bw, bh);
            while (minDim / (sample * 2) >= target) {
                sample *= 2;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            try (InputStream din = appCtx.getContentResolver().openInputStream(uri)) {
                if (din == null) return false;
                raw = BitmapFactory.decodeStream(din, null, opts);
            }
            if (raw == null) return false;
            Matrix m = new Matrix();
            if (orientation == ExifInterface.ORIENTATION_ROTATE_90) m.postRotate(90f);
            else if (orientation == ExifInterface.ORIENTATION_ROTATE_180) m.postRotate(180f);
            else if (orientation == ExifInterface.ORIENTATION_ROTATE_270) m.postRotate(270f);
            else if (orientation == ExifInterface.ORIENTATION_FLIP_HORIZONTAL) m.postScale(-1f, 1f);
            else if (orientation == ExifInterface.ORIENTATION_FLIP_VERTICAL) m.postScale(1f, -1f);
            if (!m.isIdentity()) {
                oriented = Bitmap.createBitmap(raw, 0, 0, raw.getWidth(), raw.getHeight(), m, true);
                if (oriented != raw) {
                    raw.recycle();
                    raw = null;
                }
            } else {
                oriented = raw;
                raw = null;
            }
            int ow = oriented.getWidth();
            int oh = oriented.getHeight();
            int side = Math.min(ow, oh);
            int left = Math.max(0, (ow - side) / 2);
            int top = Math.max(0, (oh - side) / 2);
            int outSide = Math.min(side, target);
            Bitmap sq = Bitmap.createBitmap(oriented, left, top, side, side);
            if (sq != oriented) {
                oriented.recycle();
                oriented = null;
            }
            if (outSide < side) {
                cropped = Bitmap.createScaledBitmap(sq, outSide, outSide, true);
                if (cropped != sq) sq.recycle();
            } else {
                cropped = sq;
            }
            File dst = avatarFile(appCtx);
            File tmp = new File(dst.getParentFile(), "tsuyu_profile_avatar.tmp");
            try (FileOutputStream fos = new FileOutputStream(tmp)) {
                if (!cropped.compress(Bitmap.CompressFormat.JPEG, 92, fos)) return false;
                fos.flush();
            }
            if (dst.exists()) dst.delete();
            if (!tmp.renameTo(dst)) {
                tmp.delete();
                return false;
            }
            synchronized (AVATAR_LOCK) {
                avatarCache = new SoftReference<>(cropped);
                avatarCacheStamp = dst.lastModified();
            }
            cropped = null;
            return true;
        } catch (Throwable ignored) {
            return false;
        } finally {
            if (raw != null && !raw.isRecycled()) raw.recycle();
            if (oriented != null && !oriented.isRecycled()) oriented.recycle();
            if (cropped != null && !cropped.isRecycled()) cropped.recycle();
        }
    }

    public static void clearCustomAvatar(Context c) {
        if (c == null) return;
        try {
            File f = avatarFile(c);
            if (f.exists()) f.delete();
        } catch (Throwable ignored) {}
        synchronized (AVATAR_LOCK) {
            avatarCache = null;
            avatarCacheStamp = -1L;
        }
    }

    public static void bindProfileAvatar(ImageView iv, Context c) {
        if (iv == null || c == null) return;
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Bitmap bmp = loadCustomAvatar(c);
        if (bmp != null) iv.setImageBitmap(bmp);
        else iv.setImageResource(R.drawable.ic_tsuyu);
    }

    public static Set<String> subscriptions(Context c) {
        if (c == null) return new LinkedHashSet<>();
        Set<String> raw = prefs(c).getStringSet("subs", null);
        return raw == null ? new LinkedHashSet<>() : new LinkedHashSet<>(raw);
    }

    public static boolean isSubscribed(Context c, String channel) {
        if (c == null || channel == null || channel.trim().isEmpty()) return false;
        return subscriptions(c).contains(channel.trim().toLowerCase(Locale.ROOT));
    }

    public static boolean toggleSubscription(Context c, String channel) {
        if (c == null || channel == null || channel.trim().isEmpty()) return false;
        String key = channel.trim().toLowerCase(Locale.ROOT);
        Set<String> set = subscriptions(c);
        boolean added;
        if (set.contains(key)) {
            set.remove(key);
            added = false;
        } else {
            set.add(key);
            added = true;
        }
        prefs(c).edit().putStringSet("subs", set).apply();
        return added;
    }

    public static boolean isInWatchLater(Anime a) {
        if (a == null || App.app() == null || App.app().store == null) return false;
        try {
            String key = a.key();
            for (Anime row : App.app().store.watchQueue()) {
                if (row != null && key.equals(row.key())) return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    public static boolean toggleWatchLater(Context c, Anime a) {
        if (a == null || App.app() == null || App.app().store == null) return false;
        if (isInWatchLater(a)) {
            App.app().store.removeWatch(a);
            Ui.toast(c, "Убрано из «Смотреть позже»");
            return false;
        }
        App.app().store.enqueueWatch(a);
        Ui.toast(c, "Добавлено в «Смотреть позже»");
        return true;
    }

    private static final String KEY_ALERTS_SEEDED = "alerts_seeded_v22";
    private static final String KEY_SEEN_ALERTS = "seen_alerts_v22";
    private static final String KEY_PUSHED_ALERTS = "pushed_alerts_v22";
    private static final CopyOnWriteArrayList<Runnable> ALERTS_LISTENERS = new CopyOnWriteArrayList<>();

    public static final class AlertItem {
        public final String key;
        public final String title;
        public final int episode;
        public final long timeMs;
        public final boolean unread;
        public final Anime anime;

        public AlertItem(String key, String title, int episode, long timeMs, boolean unread, Anime anime) {
            this.key = key;
            this.title = title;
            this.episode = episode;
            this.timeMs = timeMs;
            this.unread = unread;
            this.anime = anime;
        }
    }

    public static String alertId(String key, int episode) {
        return (key == null ? "" : key.trim()) + "#" + Math.max(0, episode);
    }

    public static void addAlertsListener(Runnable listener) {
        if (listener != null && !ALERTS_LISTENERS.contains(listener)) {
            ALERTS_LISTENERS.add(listener);
        }
    }

    public static void removeAlertsListener(Runnable listener) {
        if (listener != null) ALERTS_LISTENERS.remove(listener);
    }

    public static void notifyAlertsChanged() {
        App app = App.app();
        Runnable fire = () -> {
            for (Runnable r : ALERTS_LISTENERS) {
                try { r.run(); } catch (Throwable ignored) {}
            }
        };
        if (app != null && app.main != null && android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            app.main.post(fire);
        } else {
            fire.run();
        }
    }

    private static int releasedEpisodeOf(Anime a) {
        if (a == null) return 0;
        int ep = a.aired();
        if (ep <= 0) ep = a.episodes;
        return Math.max(0, ep);
    }

    private static Set<String> readSeenAlerts(SharedPreferences sp) {
        Set<String> raw = sp.getStringSet(KEY_SEEN_ALERTS, null);
        return raw == null ? new HashSet<>() : new HashSet<>(raw);
    }

    private static void ensureAlertsSeeded(Context c, SharedPreferences sp) {
        if (sp.getBoolean(KEY_ALERTS_SEEDED, false)) return;
        App app = App.app();
        if (app == null || app.store == null || !app.store.ready()) return;
        Set<String> seen = readSeenAlerts(sp);
        try {
            for (Anime a : YoruBrain.newEpisodes(40)) {
                if (a == null || !Anime.valid(a)) continue;
                int ep = releasedEpisodeOf(a);
                if (ep > 0) seen.add(alertId(a.key(), ep));
            }
        } catch (Throwable ignored) {}
        sp.edit().putStringSet(KEY_SEEN_ALERTS, seen).putBoolean(KEY_ALERTS_SEEDED, true).apply();
    }

    public static void recordEpisodeAlert(Context c, Anime a, double episode) {
        if (c == null || a == null || !Anime.valid(a)) return;
        try {
            int ep = Math.max(1, (int) Math.floor(episode));
            SharedPreferences sp = prefs(c);
            ensureAlertsSeeded(c, sp);
            String id = alertId(a.key(), ep);
            Set<String> seen = readSeenAlerts(sp);
            seen.remove(id);
            JSONArray arr;
            try { arr = new JSONArray(sp.getString(KEY_PUSHED_ALERTS, "[]")); } catch (Throwable ignored) { arr = new JSONArray(); }
            JSONArray next = new JSONArray();
            JSONObject entry = new JSONObject();
            entry.put("key", a.key());
            entry.put("title", YoruBrain.title(a));
            entry.put("ep", ep);
            entry.put("time", System.currentTimeMillis());
            next.put(entry);
            for (int i = 0; i < arr.length() && next.length() < 30; i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String ok = o.optString("key", "");
                int oe = o.optInt("ep", 0);
                if (ok.equals(a.key()) && oe == ep) continue;
                next.put(o);
            }
            sp.edit().putStringSet(KEY_SEEN_ALERTS, seen).putString(KEY_PUSHED_ALERTS, next.toString()).apply();
            notifyAlertsChanged();
        } catch (Throwable ignored) {}
    }

    public static List<AlertItem> episodeAlerts(Context c) {
        ArrayList<AlertItem> out = new ArrayList<>();
        if (c == null) return out;
        try {
            SharedPreferences sp = prefs(c);
            ensureAlertsSeeded(c, sp);
            Set<String> seen = readSeenAlerts(sp);
            App app = App.app();
            HashMap<String, Anime> favByKey = new HashMap<>();
            if (app != null && app.store != null && app.store.ready()) {
                for (Anime fav : app.store.favorites()) {
                    if (fav != null && Anime.valid(fav)) favByKey.put(fav.key(), fav);
                }
            }
            LinkedHashMap<String, AlertItem> byId = new LinkedHashMap<>();
            JSONArray arr;
            try { arr = new JSONArray(sp.getString(KEY_PUSHED_ALERTS, "[]")); } catch (Throwable ignored) { arr = new JSONArray(); }
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String key = o.optString("key", "");
                int ep = o.optInt("ep", 0);
                if (key.isEmpty() || ep <= 0) continue;
                String id = alertId(key, ep);
                Anime anime = favByKey.get(key);
                String title = o.optString("title", anime != null ? YoruBrain.title(anime) : "");
                if (title.isEmpty()) continue;
                long time = o.optLong("time", 0L);
                byId.put(id, new AlertItem(key, title, ep, time, !seen.contains(id), anime));
            }
            if (app != null && app.store != null && app.store.ready()) {
                for (Anime a : YoruBrain.newEpisodes(25)) {
                    if (a == null || !Anime.valid(a)) continue;
                    JSONObject prog = app.store.progress(a);
                    double watched = prog == null ? 0 : prog.optDouble("episode", 0);
                    int ep = releasedEpisodeOf(a);
                    if (watched <= 0 || ep <= Math.floor(watched)) continue;
                    String id = alertId(a.key(), ep);
                    if (!byId.containsKey(id)) {
                        byId.put(id, new AlertItem(a.key(), YoruBrain.title(a), ep, 0L, !seen.contains(id), a));
                    }
                }
            }
            out.addAll(byId.values());
            out.sort((x, y) -> {
                if (x.unread != y.unread) return x.unread ? -1 : 1;
                return Long.compare(y.timeMs, x.timeMs);
            });
        } catch (Throwable ignored) {}
        return out;
    }

    public static void markAlertRead(Context c, String key, int episode) {
        if (c == null || key == null || key.isEmpty() || episode <= 0) return;
        try {
            SharedPreferences sp = prefs(c);
            Set<String> seen = readSeenAlerts(sp);
            if (seen.add(alertId(key, episode))) {
                sp.edit().putStringSet(KEY_SEEN_ALERTS, seen).putBoolean(KEY_ALERTS_SEEDED, true).apply();
                notifyAlertsChanged();
            }
        } catch (Throwable ignored) {}
    }

    public static void markAllAlertsRead(Context c) {
        if (c == null) return;
        try {
            SharedPreferences sp = prefs(c);
            Set<String> seen = readSeenAlerts(sp);
            boolean changed = !sp.getBoolean(KEY_ALERTS_SEEDED, false);
            for (AlertItem item : episodeAlerts(c)) {
                if (seen.add(alertId(item.key, item.episode))) changed = true;
            }
            if (changed) {
                sp.edit().putStringSet(KEY_SEEN_ALERTS, seen).putBoolean(KEY_ALERTS_SEEDED, true).apply();
                notifyAlertsChanged();
            }
        } catch (Throwable ignored) {}
    }

    public static int unreadAlertsCount() {
        try {
            App app = App.app();
            if (app == null) return 0;
            int count = 0;
            for (AlertItem item : episodeAlerts(app)) {
                if (item.unread) count++;
            }
            return Math.min(99, count);
        } catch (Throwable ignored) {
            return 0;
        }
    }

    public static void ensureUpdatesChannel(Context c) {
        if (c == null || Build.VERSION.SDK_INT < 26) return;
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            NotificationChannel ch = new NotificationChannel("yoru-updates", c.getString(R.string.updates_channel_name), NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription("Уведомления о выходе новых серий из вашей коллекции");
            ch.enableLights(true);
            ch.setLightColor(ThemeManager.getAccent(c));
            nm.createNotificationChannel(ch);
        } catch (Throwable ignored) {}
    }

    public static Notification buildEpisodeNotification(Context context, Anime anime, double episode, String title, Bitmap poster, PendingIntent openPi, PendingIntent watchPi) {
        int color = ThemeManager.getAccent(context);
        String epStr = "Серия " + Ui.number(episode);
        String animeTitle = anime != null && Anime.valid(anime) ? YoruBrain.title(anime) : "";
        String body = animeTitle.isEmpty() ? epStr : animeTitle + " · " + epStr;
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(context, "yoru-updates")
                : new Notification.Builder(context);
        b.setSmallIcon(R.drawable.ic_v_notif_tsuyu)
                .setSubText("Tsuyu")
                .setContentTitle(title)
                .setContentText(body)
                .setContentIntent(openPi)
                .setAutoCancel(true)
                .setShowWhen(true)
                .setWhen(System.currentTimeMillis())
                .setCategory(Notification.CATEGORY_RECOMMENDATION)
                .setColor(color)
                .setOnlyAlertOnce(true)
                .setGroup("tsuyu_episodes");
        if (Build.VERSION.SDK_INT >= 23) {
            b.addAction(new Notification.Action.Builder(Icon.createWithResource(context, R.drawable.ic_pip_play), "Смотреть", watchPi).build());
            b.addAction(new Notification.Action.Builder(null, "Открыть", openPi).build());
        } else {
            b.addAction(R.drawable.ic_pip_play, "Смотреть", watchPi);
        }
        if (Build.VERSION.SDK_INT < 26) {
            b.setPriority(Notification.PRIORITY_HIGH);
        }
        if (poster != null) {
            b.setLargeIcon(poster);
            Notification.BigPictureStyle style = new Notification.BigPictureStyle()
                    .bigPicture(poster)
                    .setBigContentTitle(animeTitle.isEmpty() ? title : animeTitle)
                    .setSummaryText(title + " · " + epStr);
            if (Build.VERSION.SDK_INT >= 31) {
                style.showBigPictureWhenCollapsed(false);
            }
            b.setStyle(style);
        } else {
            b.setStyle(new Notification.BigTextStyle()
                    .bigText(body + ". Откройте карточку или начните просмотр прямо сейчас."));
        }
        return b.build();
    }

    public static void applySwitchTint(MaterialSwitch sw, int accent) {
        if (sw == null) return;
        int[][] states = new int[][]{
                new int[]{android.R.attr.state_checked},
                new int[]{}
        };
        sw.setTrackTintList(new ColorStateList(states, new int[]{accent, 0xff1c2028}));
        sw.setThumbTintList(new ColorStateList(states, new int[]{onAccent(accent), 0xff848c99}));
        sw.setTrackDecorationTintList(ColorStateList.valueOf(Color.TRANSPARENT));
    }

    public static int screenWidth(Context c) {
        return c.getResources().getDisplayMetrics().widthPixels;
    }

    public static FrameLayout progressStrip(Context c, float fraction, int heightDp) {
        FrameLayout track = new FrameLayout(c);
        track.setBackgroundColor(0x55ffffff);
        View fill = new View(c);
        fill.setBackgroundColor(Ui.PURPLE);
        float clamped = Math.max(0f, Math.min(1f, fraction));
        track.addView(fill, new FrameLayout.LayoutParams(0, Ui.dp(c, heightDp)));
        track.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int w = r - l;
            if (w > 0) {
                int target = Math.max(Ui.dp(c, 4), Math.round(w * clamped));
                FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) fill.getLayoutParams();
                if (lp.width != target) {
                    lp.width = target;
                    fill.setLayoutParams(lp);
                }
            }
        });
        track.setVisibility(clamped > 0f ? View.VISIBLE : View.GONE);
        return track;
    }

    public static String bucketTitle(String bucket) {
        if (bucket == null || bucket.isEmpty()) return "";
        for (int i = 0; i < SecureStore.BUCKETS.length && i < SecureStore.BUCKET_LABELS.length; i++) {
            if (SecureStore.BUCKETS[i].equals(bucket)) return SecureStore.BUCKET_LABELS[i];
        }
        return "";
    }

    public static String seriesCountLabel(int count) {
        int m = count % 10;
        int h = count % 100;
        if (m == 1 && h != 11) return count + " серия";
        if (m >= 2 && m <= 4 && (h < 12 || h > 14)) return count + " серии";
        return count + " серий";
    }

    public static List<Anime> uniqueByKey(List<Anime> rows) {
        ArrayList<Anime> out = new ArrayList<>();
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        if (rows != null) {
            for (Anime a : rows) {
                if (a == null || !Anime.valid(a)) continue;
                String k = a.key();
                if (seen.add(k)) out.add(a);
            }
        }
        return out;
    }
}
