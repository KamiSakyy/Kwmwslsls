package com.tsuyu.line;

import android.content.Context;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

final class SmartVideoOpener {
    private static final AtomicInteger FAST_SEQ = new AtomicInteger(1);
    private static final AtomicInteger WARM_SEQ = new AtomicInteger(1);
    private static final long PREWARM_TTL_MS = 2L * 60L * 1000L;

    static final ExecutorService FAST_POOL = buildPool("tsuyu-video", 6, 10, Thread.NORM_PRIORITY + 1, FAST_SEQ);
    private static final ExecutorService RACE_POOL = buildPool("tsuyu-race", 8, 14, Thread.NORM_PRIORITY + 1, FAST_SEQ);
    private static final ExecutorService WARM_POOL = buildPool("tsuyu-warm", 2, 3, Thread.MIN_PRIORITY + 1, WARM_SEQ);

    private static final ConcurrentHashMap<String, Long> PREWARMED_AT = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Future<?>> ACTIVE_PREWARMS = new ConcurrentHashMap<>();

    private SmartVideoOpener() {}

    private static ExecutorService buildPool(String prefix, int core, int max, int prio, AtomicInteger seq) {
        ThreadPoolExecutor exec = new ThreadPoolExecutor(
                core, max, 25L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(64),
                r -> {
                    Thread t = new Thread(r, prefix + "-" + seq.getAndIncrement());
                    t.setDaemon(true);
                    t.setPriority(prio);
                    return t;
                },
                new ThreadPoolExecutor.DiscardOldestPolicy()
        );
        exec.allowCoreThreadTimeOut(true);
        return exec;
    }

    static final class Resolved {
        final Anime.Variant variant;
        final TreeMap<Integer, String> streams;
        final boolean fromCache;

        Resolved(Anime.Variant variant, TreeMap<Integer, String> streams, boolean fromCache) {
            this.variant = variant;
            this.streams = streams;
            this.fromCache = fromCache;
        }
    }

    static String variantKey(Anime.Variant v) {
        if (v == null || v.url == null) return "";
        String k = ApiRepository.embed(v.url);
        return k.isEmpty() ? ApiRepository.safeUrl(v.url) : k;
    }

    private static boolean isDirectPlaceholder(Anime.Variant v) {
        if (v == null) return true;
        String name = ApiRepository.voiceTitle(v.name == null || v.name.isEmpty() ? v.label() : v.name);
        if (name == null) return false;
        String lower = name.toLowerCase(Locale.ROOT);
        return name.equalsIgnoreCase("null")
                || name.equalsIgnoreCase("undefined")
                || lower.contains("прямой поток")
                || name.equalsIgnoreCase("Tsuyu Direct");
    }

    private static boolean matchesVoice(Anime.Variant v, String preferred) {
        if (v == null || preferred == null || preferred.isEmpty()) return false;
        if (preferred.startsWith("src:")) {
            return preferred.equals("src:" + SourceEngine.sourceId(v.player));
        }
        String raw = (v.name == null ? "" : v.name) + " "
                + (v.displayName == null ? "" : v.displayName) + " "
                + (v.player == null ? "" : v.player);
        return ApiRepository.voiceMatches(preferred, raw);
    }

    static ArrayList<Anime.Variant> snapshotVariants(Anime.Episode ep) {
        if (ep == null) return new ArrayList<>();
        synchronized (ep) {
            return ep.variants == null ? new ArrayList<>() : new ArrayList<>(ep.variants);
        }
    }

    static TreeMap<Integer, String> snapshotStreams(Anime.Episode ep) {
        if (ep == null) return new TreeMap<>();
        synchronized (ep) {
            return ep.streams == null ? new TreeMap<>() : new TreeMap<>(ep.streams);
        }
    }

    static Resolved peekReady(ApiRepository api, Anime.Episode ep, Anime.Variant primary, String preferredVoice) {
        if (api == null || ep == null) return null;
        if (primary != null) {
            TreeMap<Integer, String> hit = api.peekCachedStreams(primary.url);
            if (hit != null && !hit.isEmpty()) return new Resolved(primary, hit, true);
        }
        ArrayList<Anime.Variant> sorted = SourceEngine.sortVariants(snapshotVariants(ep));
        if (preferredVoice != null && !preferredVoice.isEmpty()) {
            for (Anime.Variant v : sorted) {
                if (v == null || v == primary || !matchesVoice(v, preferredVoice)) continue;
                TreeMap<Integer, String> hit = api.peekCachedStreams(v.url);
                if (hit != null && !hit.isEmpty()) return new Resolved(v, hit, true);
            }
        }
        return null;
    }

    static Resolved raceVariants(ApiRepository api, List<Anime.Variant> candidates, long timeoutMs) {
        if (api == null || candidates == null || candidates.isEmpty()) return null;
        ArrayList<Anime.Variant> batch = new ArrayList<>();
        HashSet<String> seen = new HashSet<>();
        for (Anime.Variant v : candidates) {
            if (v == null) continue;
            String k = variantKey(v);
            if (k.isEmpty() || !seen.add(k)) continue;
            TreeMap<Integer, String> hit = api.peekCachedStreams(v.url);
            if (hit != null && !hit.isEmpty()) return new Resolved(v, hit, true);
            batch.add(v);
        }
        if (batch.isEmpty()) return null;
        if (batch.size() == 1) {
            Anime.Variant only = batch.get(0);
            Future<Resolved> f = RACE_POOL.submit(() -> resolveOne(api, only));
            try {
                return f.get(timeoutMs, TimeUnit.MILLISECONDS);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                f.cancel(true);
                return null;
            } catch (Throwable ignored) {
                f.cancel(true);
                return null;
            }
        }
        CompletionService<Resolved> cs = new ExecutorCompletionService<>(RACE_POOL);
        ArrayList<Future<Resolved>> futures = new ArrayList<>(batch.size());
        for (Anime.Variant v : batch) {
            futures.add(cs.submit(() -> resolveOne(api, v)));
        }
        long deadline = System.currentTimeMillis() + Math.max(800L, timeoutMs);
        try {
            for (int i = 0; i < futures.size(); i++) {
                if (Thread.currentThread().isInterrupted()) break;
                long left = deadline - System.currentTimeMillis();
                if (left <= 0) break;
                Future<Resolved> done = cs.poll(left, TimeUnit.MILLISECONDS);
                if (done == null) break;
                try {
                    Resolved r = done.get();
                    if (r != null && r.streams != null && !r.streams.isEmpty()) return r;
                } catch (Throwable ignored) {}
            }
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        } finally {
            for (Future<Resolved> f : futures) f.cancel(true);
        }
        return null;
    }

    private static Resolved resolveOne(ApiRepository api, Anime.Variant v) {
        if (v == null || Thread.currentThread().isInterrupted()) return null;
        try {
            TreeMap<Integer, String> streams = api.resolveStreams(v.url);
            if (streams != null && !streams.isEmpty()) {
                SourceEngine.recordVariant(v, true, 0, streams.lastKey());
                return new Resolved(v, streams, false);
            }
            SourceEngine.recordVariant(v, false, 0, 0);
        } catch (Throwable ignored) {
            SourceEngine.recordVariant(v, false, 0, 0);
        }
        return null;
    }

    static Resolved resolveSameVoice(ApiRepository api, Anime.Episode ep, Anime.Variant target, long timeoutMs) {
        if (api == null || target == null) return null;
        TreeMap<Integer, String> directHit = api.peekCachedStreams(target.url);
        if (directHit != null && !directHit.isEmpty()) return new Resolved(target, directHit, true);
        ArrayList<Anime.Variant> batch = new ArrayList<>();
        HashSet<String> seen = new HashSet<>();
        String tk = variantKey(target);
        if (!tk.isEmpty()) {
            batch.add(target);
            seen.add(tk);
        }
        String voice = ApiRepository.voiceTitle(target.name == null || target.name.isEmpty() ? target.label() : target.name);
        if (ep != null && voice != null && !voice.isEmpty()) {
            for (Anime.Variant other : SourceEngine.sortVariants(snapshotVariants(ep))) {
                if (batch.size() >= 3) break;
                if (other == null || other == target) continue;
                String ok = variantKey(other);
                if (ok.isEmpty() || !seen.add(ok)) continue;
                if (api.isStreamRecentlyFailed(other.url)) continue;
                String ov = ApiRepository.voiceTitle(other.name == null || other.name.isEmpty() ? other.label() : other.name);
                if (ApiRepository.voiceMatches(voice, ov)) batch.add(other);
            }
        }
        return raceVariants(api, batch, timeoutMs);
    }

    static Resolved resolveFast(
            ApiRepository api,
            Anime parent,
            Anime.Episode ep,
            Anime.Variant primary,
            String preferredVoice,
            boolean strictVoice,
            Set<String> skipKeys,
            boolean allowSourceRescue
    ) {
        if (api == null || ep == null) return null;
        Set<String> tried = new HashSet<>();
        if (skipKeys != null) tried.addAll(skipKeys);

        Resolved instant = peekReady(api, ep, primary, preferredVoice);
        if (instant != null && !tried.contains(variantKey(instant.variant))) return instant;

        TreeMap<Integer, String> directStreams = snapshotStreams(ep);
        ArrayList<Anime.Variant> sorted = SourceEngine.sortVariants(snapshotVariants(ep));

        ArrayList<Anime.Variant> prefBatch = new ArrayList<>();
        ArrayList<Anime.Variant> prefFailed = new ArrayList<>();
        if (primary != null && !isDirectPlaceholder(primary)) {
            String pk = variantKey(primary);
            if (!pk.isEmpty() && tried.add(pk)) {
                if (api.isStreamRecentlyFailed(primary.url)) prefFailed.add(primary);
                else prefBatch.add(primary);
            }
        }
        if (preferredVoice != null && !preferredVoice.isEmpty()) {
            for (Anime.Variant v : sorted) {
                if (prefBatch.size() >= 3) break;
                if (v == null || isDirectPlaceholder(v) || !matchesVoice(v, preferredVoice)) continue;
                String vk = variantKey(v);
                if (vk.isEmpty() || tried.contains(vk)) continue;
                if (api.isStreamRecentlyFailed(v.url)) {
                    prefFailed.add(v);
                    continue;
                }
                tried.add(vk);
                prefBatch.add(v);
            }
        }
        if (!prefBatch.isEmpty()) {
            long budget = directStreams.isEmpty() ? 4800L : 2200L;
            Resolved hit = raceVariants(api, prefBatch, budget);
            if (hit != null) return hit;
        }

        if (!strictVoice) {
            ArrayList<Anime.Variant> anyBatch = new ArrayList<>();
            ArrayList<Anime.Variant> anyFailed = new ArrayList<>();
            for (Anime.Variant v : sorted) {
                if (anyBatch.size() >= 4) break;
                if (v == null || isDirectPlaceholder(v)) continue;
                String vk = variantKey(v);
                if (vk.isEmpty() || tried.contains(vk)) continue;
                if (api.isStreamRecentlyFailed(v.url)) {
                    anyFailed.add(v);
                    continue;
                }
                tried.add(vk);
                anyBatch.add(v);
            }
            if (!anyBatch.isEmpty()) {
                Resolved hit = raceVariants(api, anyBatch, 4800L);
                if (hit != null) return hit;
            }
            if (!directStreams.isEmpty()) return new Resolved(null, directStreams, true);
            if (!anyFailed.isEmpty() && anyFailed.size() <= 2) {
                Resolved retry = raceVariants(api, anyFailed, 3000L);
                if (retry != null) return retry;
            }
        } else if (!prefFailed.isEmpty()) {
            Resolved retry = raceVariants(api, prefFailed.subList(0, Math.min(2, prefFailed.size())), 3200L);
            if (retry != null) return retry;
        }

        if (!directStreams.isEmpty()) return new Resolved(null, directStreams, true);

        if (allowSourceRescue && parent != null && !Thread.currentThread().isInterrupted()) {
            boolean probed = false;
            try {
                probed = api.rescueEpisodeFromSources(parent, ep, ep.number);
            } catch (Throwable ignored) {}
            if (probed) {
                TreeMap<Integer, String> afterStreams = snapshotStreams(ep);
                ArrayList<Anime.Variant> freshBatch = new ArrayList<>();
                for (Anime.Variant v : SourceEngine.sortVariants(snapshotVariants(ep))) {
                    if (freshBatch.size() >= 4) break;
                    if (v == null || isDirectPlaceholder(v)) continue;
                    String vk = variantKey(v);
                    if (vk.isEmpty() || !tried.add(vk)) continue;
                    freshBatch.add(v);
                }
                if (!freshBatch.isEmpty()) {
                    Resolved hit = raceVariants(api, freshBatch, 4500L);
                    if (hit != null) return hit;
                }
                if (!afterStreams.isEmpty()) return new Resolved(null, afterStreams, false);
            }
        }
        return null;
    }

    static Anime.Variant pickPreferredVariant(Anime anime, Anime.Episode ep) {
        if (ep == null) return null;
        ArrayList<Anime.Variant> sorted = SourceEngine.sortVariants(snapshotVariants(ep));
        if (sorted.isEmpty()) return null;
        App app = App.app();
        SecureStore store = app == null ? null : app.store;
        String own = (store == null || anime == null) ? "" : store.voiceFor(anime);
        String preferred = own.isEmpty() ? (store == null ? "" : store.voicePreference()) : own;
        Anime.Variant first = null;
        Anime.Variant favorite = null;
        for (Anime.Variant v : sorted) {
            if (v == null || isDirectPlaceholder(v)) continue;
            if (first == null) first = v;
            if (store != null && favorite == null) {
                String raw = (v.name == null ? "" : v.name) + " "
                        + (v.displayName == null ? "" : v.displayName) + " "
                        + (v.player == null ? "" : v.player);
                if (store.voicePriority(raw) >= 0) favorite = v;
            }
            if (matchesVoice(v, preferred)) return v;
        }
        return favorite != null ? favorite : first;
    }

    static void prewarmEpisode(Context ctx, Anime anime, Anime.Playback playback, double episodeNumber, String preferredVoice) {
        if (ctx == null || anime == null || playback == null || playback.video == null) return;
        App app = App.app();
        if (app == null || app.api == null) return;
        if (app.savingMobile()) return;
        String aKey = anime.key();
        if (aKey.isEmpty()) return;
        String warmKey = aKey + ":" + Ui.number(episodeNumber);
        long now = System.currentTimeMillis();
        Long last = PREWARMED_AT.get(warmKey);
        if (last != null && now - last < PREWARM_TTL_MS) return;
        PREWARMED_AT.put(warmKey, now);
        if (PREWARMED_AT.size() > 64) PREWARMED_AT.clear();
        Context appCtx = ctx.getApplicationContext();
        Future<?> prev = ACTIVE_PREWARMS.remove(aKey);
        if (prev != null) prev.cancel(true);
        Future<?> job = WARM_POOL.submit(() -> {
            try {
                Anime.Episode target = null;
                for (Anime.Episode row : playback.video.episodeList) {
                    if (row != null && Double.compare(row.number, episodeNumber) == 0) {
                        target = row;
                        break;
                    }
                }
                if (target == null && !playback.video.episodeList.isEmpty()) {
                    for (Anime.Episode row : playback.video.episodeList) {
                        if (row != null && row.isPlayable()) {
                            target = row;
                            break;
                        }
                    }
                }
                if (target == null) return;
                if (!target.hasContent() && target.lazy != null && !target.lazy.isEmpty() && !"future".equals(target.lazy)) {
                    try { app.api.loadEpisode(target); } catch (Throwable ignored) {}
                }
                Anime.Variant pv = pickPreferredVariant(anime, target);
                TreeMap<Integer, String> streams = null;
                if (pv != null && !app.api.isStreamRecentlyFailed(pv.url)) {
                    try { streams = app.api.resolveStreams(pv.url); } catch (Throwable ignored) {}
                }
                if (streams == null || streams.isEmpty()) streams = snapshotStreams(target);
                if (streams == null || streams.isEmpty()) return;
                preCacheBest(appCtx, app, streams);
            } catch (Throwable ignored) {
            } finally {
                ACTIVE_PREWARMS.remove(aKey);
            }
        });
        ACTIVE_PREWARMS.put(aKey, job);
    }

    static void prewarmVariant(Context ctx, Anime.Variant v) {
        if (ctx == null || v == null || v.url == null || v.url.isEmpty()) return;
        App app = App.app();
        if (app == null || app.api == null || app.savingMobile()) return;
        String k = variantKey(v);
        if (k.isEmpty()) return;
        if (app.api.peekCachedStreams(v.url) != null || app.api.isStreamRecentlyFailed(v.url)) return;
        String warmKey = "v:" + k;
        long now = System.currentTimeMillis();
        Long last = PREWARMED_AT.get(warmKey);
        if (last != null && now - last < PREWARM_TTL_MS) return;
        PREWARMED_AT.put(warmKey, now);
        Context appCtx = ctx.getApplicationContext();
        WARM_POOL.submit(() -> {
            try {
                TreeMap<Integer, String> streams = app.api.resolveStreams(v.url);
                if (streams != null && !streams.isEmpty()) preCacheBest(appCtx, app, streams);
            } catch (Throwable ignored) {}
        });
    }

    private static void preCacheBest(Context appCtx, App app, TreeMap<Integer, String> streams) {
        if (app == null || app.mediaCache == null || streams == null || streams.isEmpty()) return;
        int pref = app.store == null ? 720 : app.store.quality();
        int chosen = QualityPlus.bestAtOrBelow(streams.keySet(), pref);
        String url = streams.get(chosen);
        if (url == null || url.isEmpty()) url = streams.firstEntry().getValue();
        if (url == null || url.isEmpty()) return;
        boolean mobile = app.traffic != null && (app.traffic.mobile() || app.traffic.metered());
        PlaybackEngine.preCache(appCtx, app.mediaCache, url, 0L, mobile ? 2000L : 4000L, chosen > 0 ? chosen : 720);
    }

    static List<Anime.Variant> emptyList() {
        return Collections.emptyList();
    }
}
