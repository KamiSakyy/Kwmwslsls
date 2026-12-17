package com.tsuyu.line;

import android.content.Context;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.TrackSelectionParameters;
import androidx.media3.datasource.cache.SimpleCache;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.analytics.AnalyticsListener;
import androidx.media3.exoplayer.source.preload.PreCacheHelper;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter;
import androidx.media3.session.MediaSession;
import java.util.*;
import java.util.concurrent.*;

public final class PlaybackEngine {
    public enum Profile {
        EPISODE,
        FEED,
        ROOM,
        OFFLINE
    }

    public static final class MetricsSnapshot {
        public final long ttffMs;
        public final int rebufferCount;
        public final long rebufferMs;
        public final int errorCount;
        public final String lastError;
        public final long lastResolveMs;
        public final boolean lastResolveCacheHit;

        MetricsSnapshot(long ttffMs, int rebufferCount, long rebufferMs, int errorCount, String lastError, long lastResolveMs, boolean lastResolveCacheHit) {
            this.ttffMs = ttffMs;
            this.rebufferCount = rebufferCount;
            this.rebufferMs = rebufferMs;
            this.errorCount = errorCount;
            this.lastError = lastError == null ? "" : lastError;
            this.lastResolveMs = lastResolveMs;
            this.lastResolveCacheHit = lastResolveCacheHit;
        }
    }

    private static volatile DefaultBandwidthMeter sharedBandwidthMeter;
    private static volatile long lastResolveMs = -1;
    private static volatile boolean lastResolveCacheHit;
    private static volatile MetricsSnapshot latestMetrics = new MetricsSnapshot(-1, 0, 0, 0, "", -1, false);
    private static final Object PRECACHE_LOCK = new Object();
    private static HandlerThread preCacheThread;
    private static ExecutorService preCacheExecutor;
    private static final LinkedHashMap<String, PreCacheHelper> PRECACHE_ACTIVE = new LinkedHashMap<>();

    private PlaybackEngine() {}

    public static void recordResolve(long elapsedMs, boolean cacheHit) {
        lastResolveMs = Math.max(0L, elapsedMs);
        lastResolveCacheHit = cacheHit;
        MetricsSnapshot cur = latestMetrics;
        latestMetrics = new MetricsSnapshot(cur.ttffMs, cur.rebufferCount, cur.rebufferMs, cur.errorCount, cur.lastError, lastResolveMs, lastResolveCacheHit);
    }

    public static int[] bufferParams(Profile profile, boolean mobile, boolean savingMobile) {
        if (profile == Profile.OFFLINE) {
            return new int[]{2000, 20000, 200, 400, 5000};
        }
        if (profile == Profile.FEED) {
            if (savingMobile) return new int[]{1000, 3500, 280, 750, 1000};
            if (mobile) return new int[]{1200, 5000, 250, 700, 1500};
            return new int[]{1800, 8000, 220, 550, 2000};
        }
        if (profile == Profile.ROOM) {
            if (savingMobile) return new int[]{5000, 14000, 600, 1800, 4000};
            if (mobile) return new int[]{6000, 20000, 500, 1500, 6000};
            return new int[]{10000, 40000, 450, 1100, 12000};
        }
        if (savingMobile) return new int[]{3000, 14000, 400, 1300, 3500};
        if (mobile) return new int[]{4500, 22000, 340, 1100, 6000};
        return new int[]{5000, 42000, 260, 900, 12000};
    }

    public static int maxWidthForHeight(int height) {
        if (height <= 0 || height == Integer.MAX_VALUE) return Integer.MAX_VALUE;
        return (int) Math.round(height * 16.0 / 9.0);
    }

    public static boolean shouldForceHighestBitrate(int quality, boolean savingMobile) {
        return quality > 0 && !savingMobile;
    }

    public static DefaultBandwidthMeter bandwidthMeter(Context context) {
        DefaultBandwidthMeter meter = sharedBandwidthMeter;
        if (meter == null) {
            synchronized (PlaybackEngine.class) {
                meter = sharedBandwidthMeter;
                if (meter == null) {
                    meter = new DefaultBandwidthMeter.Builder(context.getApplicationContext())
                            .setResetOnNetworkTypeChange(true)
                            .build();
                    sharedBandwidthMeter = meter;
                }
            }
        }
        return meter;
    }

    public static DefaultRenderersFactory renderersFactory(Context context) {
        return new DefaultRenderersFactory(context.getApplicationContext())
                .setEnableDecoderFallback(true)
                .forceEnableMediaCodecAsynchronousQueueing();
    }

    public static ExoPlayer buildPlayer(Context context, Profile profile) {
        Context appCtx = context.getApplicationContext();
        App app = App.app();
        boolean mobile = app != null && app.traffic != null && (app.traffic.mobile() || app.traffic.metered());
        boolean saving = app != null && app.savingMobile();
        int[] p = bufferParams(profile, mobile, saving);
        DefaultLoadControl control = new DefaultLoadControl.Builder()
                .setBufferDurationsMs(p[0], p[1], p[2], p[3])
                .setBackBuffer(p[4], false)
                .build();
        DefaultTrackSelector trackSelector = new DefaultTrackSelector(appCtx);
        trackSelector.setParameters(trackSelector.buildUponParameters()
                .setPreferredAudioLanguage("ru")
                .setAllowVideoMixedDecoderSupportAdaptiveness(true)
                .setAllowVideoMixedMimeTypeAdaptiveness(true)
                .build());
        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build();
        ExoPlayer player = new ExoPlayer.Builder(appCtx, renderersFactory(appCtx))
                .setLoadControl(control)
                .setTrackSelector(trackSelector)
                .setBandwidthMeter(bandwidthMeter(appCtx))
                .setAudioAttributes(attrs, true)
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_NETWORK)
                .setSeekBackIncrementMs(10_000L)
                .setSeekForwardIncrementMs(10_000L)
                .build();
        player.addAnalyticsListener(new MetricsTracker());
        return player;
    }

    public static void applyQuality(ExoPlayer player, int quality, boolean savingMobile) {
        if (player == null) return;
        int capH = quality > 0 ? quality : Integer.MAX_VALUE;
        int capW = maxWidthForHeight(capH);
        boolean forceHigh = shouldForceHighestBitrate(quality, savingMobile);
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                .setMaxVideoSize(capW, capH)
                .setForceHighestSupportedBitrate(forceHigh)
                .setForceLowestBitrate(false)
                .build());
    }

    public static MediaItem withMetadata(MediaItem base, String title, String subtitle, String artworkUrl) {
        if (base == null) return null;
        androidx.media3.common.MediaMetadata.Builder mb = new androidx.media3.common.MediaMetadata.Builder();
        if (title != null && !title.isEmpty()) mb.setTitle(title).setDisplayTitle(title);
        if (subtitle != null && !subtitle.isEmpty()) mb.setSubtitle(subtitle).setArtist(subtitle);
        if (artworkUrl != null && !artworkUrl.isEmpty()) {
            try { mb.setArtworkUri(android.net.Uri.parse(artworkUrl)); } catch (Exception ignored) {}
        }
        return base.buildUpon().setMediaMetadata(mb.build()).build();
    }

    public static MediaSession createSession(Context context, ExoPlayer player, String id) {
        if (context == null || player == null) return null;
        try {
            return new MediaSession.Builder(context.getApplicationContext(), player)
                    .setId(id + "-" + System.identityHashCode(player))
                    .build();
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static void releaseSession(MediaSession session) {
        if (session == null) return;
        try { session.release(); } catch (Throwable ignored) {}
    }

    public static MetricsSnapshot lastMetrics() {
        return latestMetrics;
    }

    private static Looper preCacheLooper() {
        if (preCacheThread == null || !preCacheThread.isAlive()) {
            preCacheThread = new HandlerThread("yoru-precache", android.os.Process.THREAD_PRIORITY_BACKGROUND);
            preCacheThread.start();
        }
        return preCacheThread.getLooper();
    }

    private static ExecutorService preCacheExec() {
        if (preCacheExecutor == null || preCacheExecutor.isShutdown()) {
            ThreadPoolExecutor exec = new ThreadPoolExecutor(
                    1, 2, 20L, TimeUnit.SECONDS,
                    new LinkedBlockingQueue<>(),
                    r -> {
                        Thread t = new Thread(r, "yoru-precache-io");
                        t.setDaemon(true);
                        t.setPriority(Thread.NORM_PRIORITY - 1);
                        return t;
                    }
            );
            exec.allowCoreThreadTimeOut(true);
            preCacheExecutor = exec;
        }
        return preCacheExecutor;
    }

    public static void preCache(Context context, MediaCache mediaCache, String url, long startMs, long durationMs, int maxHeight) {
        if (context == null || mediaCache == null || url == null || url.isEmpty() || durationMs <= 0) return;
        App app = App.app();
        if (app != null && app.savingMobile()) return;
        SimpleCache cache = mediaCache.temporary();
        if (cache == null) return;
        Net.prewarmDns(url);
        String key = url + "@" + Math.max(0L, startMs);
        synchronized (PRECACHE_LOCK) {
            if (PRECACHE_ACTIVE.containsKey(key)) return;
            while (PRECACHE_ACTIVE.size() >= 3) {
                Iterator<Map.Entry<String, PreCacheHelper>> it = PRECACHE_ACTIVE.entrySet().iterator();
                if (!it.hasNext()) break;
                PreCacheHelper oldest = it.next().getValue();
                it.remove();
                stopQuietly(oldest);
            }
            try {
                MediaItem item = DownloadHub.item(url);
                int capH = maxHeight > 0 ? maxHeight : 720;
                TrackSelectionParameters params = TrackSelectionParameters.DEFAULT.buildUpon()
                        .setPreferredAudioLanguage("ru")
                        .setMaxVideoSize(maxWidthForHeight(capH), capH)
                        .build();
                PreCacheHelper helper = new PreCacheHelper.Factory(
                        cache,
                        mediaCache.upstreamFactoryFor(url),
                        renderersFactory(context),
                        preCacheLooper()
                )
                        .setTrackSelectionParameters(params)
                        .setDownloadExecutor(preCacheExec())
                        .create(item);
                PRECACHE_ACTIVE.put(key, helper);
                helper.preCache(Math.max(0L, startMs), durationMs);
            } catch (Throwable ignored) {}
        }
    }

    public static void cancelAllPreCache() {
        synchronized (PRECACHE_LOCK) {
            for (PreCacheHelper helper : PRECACHE_ACTIVE.values()) {
                stopQuietly(helper);
            }
            PRECACHE_ACTIVE.clear();
        }
    }

    private static void stopQuietly(PreCacheHelper helper) {
        if (helper == null) return;
        try { helper.stop(); } catch (Throwable ignored) {}
        try { helper.release(false); } catch (Throwable ignored) {}
    }

    private static final class MetricsTracker implements AnalyticsListener {
        private long startAt;
        private long ttffMs = -1;
        private boolean rendered;
        private long rebufferStartAt;
        private int rebufferCount;
        private long rebufferMs;
        private int errorCount;
        private String lastError = "";

        @Override
        public void onMediaItemTransition(EventTime eventTime, MediaItem mediaItem, int reason) {
            startAt = SystemClock.elapsedRealtime();
            ttffMs = -1;
            rendered = false;
            rebufferStartAt = 0;
            publish();
        }

        @Override
        public void onRenderedFirstFrame(EventTime eventTime, Object output, long renderTimeMs) {
            if (!rendered && startAt > 0) {
                rendered = true;
                ttffMs = Math.max(0L, SystemClock.elapsedRealtime() - startAt);
                publish();
            }
        }

        @Override
        public void onPlaybackStateChanged(EventTime eventTime, int state) {
            long now = SystemClock.elapsedRealtime();
            if (state == Player.STATE_BUFFERING && rendered && rebufferStartAt == 0) {
                rebufferStartAt = now;
                rebufferCount++;
                publish();
            } else if (state != Player.STATE_BUFFERING && rebufferStartAt > 0) {
                rebufferMs += Math.max(0L, now - rebufferStartAt);
                rebufferStartAt = 0;
                publish();
            }
        }

        @Override
        public void onPlayerError(EventTime eventTime, PlaybackException error) {
            errorCount++;
            lastError = error != null && error.getErrorCodeName() != null ? error.getErrorCodeName() : "ERR";
            publish();
        }

        private void publish() {
            latestMetrics = new MetricsSnapshot(ttffMs, rebufferCount, rebufferMs, errorCount, lastError, lastResolveMs, lastResolveCacheHit);
        }
    }
}
