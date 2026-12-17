package com.tsuyu.line;

import java.util.*;
import java.util.concurrent.*;

public final class ClipServer {
    private static final ClipServer INSTANCE = new ClipServer();
    public static ClipServer get() { return INSTANCE; }

    public static final class Clip {
        public final Anime anime;
        public final Anime.Episode episode;
        public final String streamUrl;
        public final long startMs;
        public final long endMs;
        public final int durationSec;
        public final String title;
        public final String timingText;
        public final String id;
        public final String voiceName;
        public int likes;
        public boolean liked;

        public Clip(Anime anime, Anime.Episode episode, String streamUrl, long startMs, long endMs, int durationSec, String title, String timingText, String voiceName) {
            this.anime = anime;
            this.episode = episode;
            this.streamUrl = streamUrl;
            this.startMs = startMs;
            this.endMs = endMs;
            this.durationSec = durationSec;
            this.title = title;
            this.timingText = timingText;
            this.voiceName = voiceName != null && !voiceName.isEmpty() ? voiceName : "AniLibria";
            this.id = anime.key() + "_" + episode.number + "_" + startMs + "_" + System.nanoTime();
            this.likes = 0;
            this.liked = false;
        }
    }

    public interface ClipCallback {
        void onClipReady(Clip clip);
        void onClipFailed();
    }

    private static final int RECENT_LIMIT = 140;
    private static final int FRANCHISE_WINDOW = 10;
    private static final long FAIL_COOLDOWN_MS = 5L * 60_000L;

    private final ConcurrentLinkedQueue<Clip> buffer = new ConcurrentLinkedQueue<>();
    private final ArrayList<Anime> candidatePool = new ArrayList<>();
    private final ArrayList<Anime> knownPlayableAnime = new ArrayList<>();
    private final ArrayList<Anime> subscriptionPool = new ArrayList<>();
    private final LinkedHashSet<String> recentCanonKeys = new LinkedHashSet<>();
    private final ArrayDeque<String> recentFranchises = new ArrayDeque<>();
    private final HashSet<String> inFlightCanonKeys = new HashSet<>();
    private final HashSet<String> queuedCanonKeys = new HashSet<>();
    private final HashMap<String, Long> failedCanonAt = new HashMap<>();
    private final Object lock = new Object();

    private final ExecutorService workers = Executors.newFixedThreadPool(4, r -> {
        Thread t = new Thread(r, "tsuyu-clips");
        t.setPriority(Thread.NORM_PRIORITY - 1);
        t.setDaemon(true);
        return t;
    });
    private final Random random = new Random();
    private volatile boolean isReplenishingPool = false;
    private volatile int activePrefetches = 0;
    private volatile int generation = 0;
    private volatile String voiceFilter = "";
    private volatile Anime targetAnime = null;
    private volatile boolean subscriptionMode = false;
    private static final int TARGET_BUFFER = 5;

    private ClipServer() {}

    public void setVoiceFilter(String voice) {
        this.voiceFilter = voice == null ? "" : voice.trim();
        clearQueue();
        triggerPrefetch();
    }

    public String getVoiceFilter() {
        return voiceFilter;
    }

    public void setTargetAnime(Anime anime) {
        this.targetAnime = anime;
        this.subscriptionMode = false;
        clearQueue();
        triggerPrefetch();
    }

    public Anime getTargetAnime() {
        return targetAnime;
    }

    public void setSubscriptionPool(List<Anime> favs) {
        synchronized (lock) {
            subscriptionPool.clear();
            if (favs != null && !favs.isEmpty()) {
                subscriptionPool.addAll(TsuyuTheme.uniqueAnime(favs));
                Collections.shuffle(subscriptionPool, random);
            }
            recentCanonKeys.clear();
            recentFranchises.clear();
            failedCanonAt.clear();
        }
        this.targetAnime = null;
        this.subscriptionMode = true;
        clearQueue();
        triggerPrefetch();
    }

    public boolean isSubscriptionMode() {
        return subscriptionMode;
    }

    public void clearQueue() {
        generation++;
        synchronized (lock) {
            buffer.clear();
            queuedCanonKeys.clear();
            inFlightCanonKeys.clear();
        }
        if (targetAnime == null) {
            synchronized (lock) {
                if (!subscriptionMode) {
                    failedCanonAt.clear();
                }
            }
        }
    }

    public void resetHistory() {
        synchronized (lock) {
            recentCanonKeys.clear();
            recentFranchises.clear();
            failedCanonAt.clear();
        }
    }

    public Clip cloneWithNewTiming(Clip original) {
        int durationSec = 25 + random.nextInt(36);
        int startSec = 100 + random.nextInt(1000);
        if (Math.abs(startSec * 1000L - original.startMs) < 90000L) {
            startSec = (startSec + 420) % 1120 + 60;
        }
        long startMs = startSec * 1000L;
        long endMs = startMs + durationSec * 1000L;
        String timingText = formatTime(startSec) + " – " + formatTime(startSec + durationSec);
        String epNum = Ui.number(original.episode.number);
        String title = YoruBrain.title(original.anime) + " · Серия " + epNum;
        return new Clip(original.anime, original.episode, original.streamUrl, startMs, endMs, durationSec, title, timingText, original.voiceName);
    }

    public void nextClip(ClipCallback cb) {
        if (cb == null) return;
        Clip ready = pollUniqueFromBuffer();
        if (ready != null) {
            App.app().main.post(() -> cb.onClipReady(ready));
            triggerPrefetch();
            return;
        }
        final int gen = generation;
        workers.execute(() -> {
            Clip sliced = sliceWithRetries(gen, 5);
            if (gen != generation) return;
            App.app().main.post(() -> {
                if (sliced != null) cb.onClipReady(sliced);
                else cb.onClipFailed();
            });
            triggerPrefetch();
        });
    }

    private Clip pollUniqueFromBuffer() {
        synchronized (lock) {
            while (true) {
                Clip c = buffer.poll();
                if (c == null) return null;
                String ck = TsuyuTheme.canonKey(c.anime);
                queuedCanonKeys.remove(ck);
                if (targetAnime != null) return c;
                if (ck.isEmpty() || !recentCanonKeys.contains(ck)) {
                    recordRecentLocked(c.anime);
                    return c;
                }
            }
        }
    }

    public void triggerPrefetch() {
        ensurePool();
        final int gen = generation;
        synchronized (lock) {
            while (buffer.size() + activePrefetches < TARGET_BUFFER && activePrefetches < 3) {
                activePrefetches++;
                workers.execute(() -> {
                    try {
                        Clip c = sliceWithRetries(gen, 4);
                        if (c != null && gen == generation) {
                            synchronized (lock) {
                                String ck = TsuyuTheme.canonKey(c.anime);
                                if (targetAnime != null || ck.isEmpty() || (!queuedCanonKeys.contains(ck) && !recentCanonKeys.contains(ck))) {
                                    buffer.add(c);
                                    if (!ck.isEmpty()) queuedCanonKeys.add(ck);
                                }
                            }
                        }
                    } catch (Throwable ignored) {
                    } finally {
                        synchronized (lock) {
                            activePrefetches = Math.max(0, activePrefetches - 1);
                        }
                    }
                });
            }
        }
    }

    private void ensurePool() {
        synchronized (lock) {
            if (!subscriptionMode && candidatePool.size() < 28 && !isReplenishingPool) {
                replenishCandidatePool();
            }
        }
    }

    private Clip sliceWithRetries(int gen, int maxAttempts) {
        if (!voiceFilter.isEmpty()) {
            return sliceVoiceFiltered(gen, maxAttempts);
        }
        for (int attempt = 0; attempt < maxAttempts; attempt++) {
            if (gen != generation) return null;
            Anime chosen = acquireCandidate();
            if (chosen == null) break;
            String ck = TsuyuTheme.canonKey(chosen);
            try {
                Clip c = sliceFromAnime(chosen, "");
                if (c != null) {
                    if (targetAnime == null) {
                        rememberPlayable(chosen);
                    }
                    return c;
                }
                markFailed(ck);
            } catch (Throwable ignored) {
                markFailed(ck);
            } finally {
                releaseInFlight(ck);
            }
        }
        if (targetAnime != null) return null;
        Anime fallback = acquireKnownPlayable();
        if (fallback != null) {
            String ck = TsuyuTheme.canonKey(fallback);
            try {
                return sliceFromAnime(fallback, "");
            } catch (Throwable ignored) {
                markFailed(ck);
            } finally {
                releaseInFlight(ck);
            }
        }
        return null;
    }

    private Clip sliceVoiceFiltered(int gen, int maxAttempts) {
        String vf = voiceFilter;
        String vfLow = vf.toLowerCase(Locale.ROOT);
        if (targetAnime != null) {
            return sliceFromAnime(targetAnime, vf);
        }
        for (int attempt = 0; attempt < maxAttempts + 3; attempt++) {
            if (gen != generation) return null;
            Anime chosen = acquireCandidate();
            if (chosen == null) break;
            String ck = TsuyuTheme.canonKey(chosen);
            try {
                Clip c = sliceFromAnime(chosen, vf);
                if (c != null) {
                    if (c.voiceName.toLowerCase(Locale.ROOT).contains(vfLow) || attempt >= maxAttempts + 1) {
                        rememberPlayable(chosen);
                        return c;
                    }
                }
                markFailed(ck);
            } catch (Throwable ignored) {
                markFailed(ck);
            } finally {
                releaseInFlight(ck);
            }
        }
        return null;
    }

    private Clip sliceFromAnime(Anime raw, String requiredVoice) {
        if (raw == null || !Anime.valid(raw)) return null;
        ApiRepository api = App.app().api;
        Anime details = raw;
        if (details.episodeList == null || details.episodeList.isEmpty()) {
            try {
                Anime loaded = api.details(raw, true);
                if (loaded != null && loaded.episodeList != null && !loaded.episodeList.isEmpty()) {
                    details = loaded;
                }
            } catch (Throwable ignored) {}
        }
        String voiceName = resolveDefaultVoice(details);
        List<Anime.Episode> eps = details.episodeList;
        if (requiredVoice != null && !requiredVoice.isEmpty()) {
            try {
                String low = requiredVoice.toLowerCase(Locale.ROOT);
                if (low.contains("anilibria") || low.contains("анилибр")) {
                    Anime al = findOnSource(details, Src.u(126));
                    if (al != null && al.episodeList != null && !al.episodeList.isEmpty()) {
                        details = al;
                        eps = al.episodeList;
                        voiceName = "AniLibria";
                    }
                } else if (low.contains("animevost") || low.contains("анимевост")) {
                    Anime av = findOnSource(details, Src.u(127));
                    if (av != null && av.episodeList != null && !av.episodeList.isEmpty()) {
                        details = av;
                        eps = av.episodeList;
                        voiceName = "AnimeVost";
                    }
                } else {
                    Anime.Page p = api.catalog(Src.u(125), details.title, 1, new ApiRepository.Filter());
                    if (p != null && !p.items.isEmpty()) {
                        Anime loaded = api.details(p.items.get(0), true);
                        if (loaded != null && loaded.episodeList != null && !loaded.episodeList.isEmpty()) {
                            details = loaded;
                            eps = loaded.episodeList;
                            voiceName = requiredVoice;
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }
        if (eps == null || eps.isEmpty()) {
            Anime alt = findOnSource(details, Src.u(126));
            if (alt == null || alt.episodeList == null || alt.episodeList.isEmpty()) {
                alt = findOnSource(details, Src.u(127));
            }
            if (alt != null && alt.episodeList != null && !alt.episodeList.isEmpty()) {
                details = alt;
                eps = alt.episodeList;
                voiceName = resolveDefaultVoice(alt);
            }
        }
        if (eps == null || eps.isEmpty()) return null;

        ArrayList<Anime.Episode> shuffledEps = new ArrayList<>(eps);
        Collections.shuffle(shuffledEps, random);
        int tries = Math.min(3, shuffledEps.size());
        for (int i = 0; i < tries; i++) {
            Anime.Episode ep = shuffledEps.get(i);
            if (ep == null) continue;
            String url = extractStreamUrl(ep);
            if (url == null || url.isEmpty()) continue;
            int durationSec = 26 + random.nextInt(32);
            int startSec = 105 + random.nextInt(960);
            long startMs = startSec * 1000L;
            long endMs = startMs + durationSec * 1000L;
            String timingText = formatTime(startSec) + " – " + formatTime(startSec + durationSec);
            String epNum = Ui.number(ep.number);
            String title = YoruBrain.title(details) + " · Серия " + epNum;
            return new Clip(details, ep, url, startMs, endMs, durationSec, title, timingText, voiceName);
        }
        return null;
    }

    private String resolveDefaultVoice(Anime a) {
        if (a == null || a.source == null) return "AniLibria";
        String s = a.source.toLowerCase(Locale.ROOT);
        if (s.contains("vost")) return "AnimeVost";
        if (s.contains("libria") || s.contains("liberty")) return "AniLibria";
        if (s.contains("kodik")) return "Kodik";
        return "AniLibria";
    }

    private Anime findOnSource(Anime base, String source) {
        try {
            String q = base.title != null && !base.title.isEmpty() ? base.title : base.original;
            if (q == null || q.isEmpty()) return null;
            Anime.Page p = App.app().api.catalog(source, q, 1, new ApiRepository.Filter());
            if (p == null || p.items.isEmpty()) return null;
            String targetPlain = ApiRepository.plainName(q);
            Anime best = p.items.get(0);
            for (Anime cand : p.items) {
                if (base.malId > 0 && cand.malId == base.malId) { best = cand; break; }
                String cp = ApiRepository.plainName(cand.title);
                if (!targetPlain.isEmpty() && targetPlain.equals(cp)) { best = cand; break; }
            }
            return App.app().api.details(best, true);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private Anime acquireCandidate() {
        if (targetAnime != null) return targetAnime;
        long now = System.currentTimeMillis();
        synchronized (lock) {
            if (subscriptionMode) {
                Anime sub = pickFromListLocked(subscriptionPool, now, true);
                if (sub != null) return sub;
                if (!subscriptionPool.isEmpty()) {
                    recentCanonKeys.clear();
                    recentFranchises.clear();
                    Collections.shuffle(subscriptionPool, random);
                    sub = pickFromListLocked(subscriptionPool, now, false);
                    if (sub != null) return sub;
                }
                return null;
            }
            if (candidatePool.size() < 20 && !isReplenishingPool) {
                replenishCandidatePool();
            }
            Anime picked = pickWeightedLocked(candidatePool, now, true);
            if (picked == null) picked = pickWeightedLocked(candidatePool, now, false);
            if (picked == null && !candidatePool.isEmpty()) {
                trimRecentHalfLocked();
                picked = pickWeightedLocked(candidatePool, now, false);
            }
            if (picked != null) return picked;

            List<Anime> seed = new ArrayList<>(App.app().api.seed());
            if (!seed.isEmpty()) {
                Collections.shuffle(seed, random);
                for (Anime a : seed) {
                    if (tryReserveLocked(a, now, true)) return a;
                }
                trimRecentHalfLocked();
                for (Anime a : seed) {
                    if (tryReserveLocked(a, now, false)) return a;
                }
            }
        }
        return null;
    }

    private Anime acquireKnownPlayable() {
        long now = System.currentTimeMillis();
        synchronized (lock) {
            if (knownPlayableAnime.isEmpty()) return null;
            ArrayList<Anime> copy = new ArrayList<>(knownPlayableAnime);
            Collections.shuffle(copy, random);
            for (Anime a : copy) {
                if (tryReserveLocked(a, now, true)) return a;
            }
            for (Anime a : copy) {
                if (tryReserveLocked(a, now, false)) return a;
            }
        }
        return null;
    }

    private Anime pickFromListLocked(ArrayList<Anime> list, long now, boolean strictFranchise) {
        for (int i = 0; i < list.size(); i++) {
            Anime a = list.get(i);
            if (tryReserveLocked(a, now, strictFranchise)) return a;
        }
        return null;
    }

    private Anime pickWeightedLocked(ArrayList<Anime> list, long now, boolean strictFranchise) {
        if (list.isEmpty()) return null;
        ArrayList<Anime> eligible = new ArrayList<>();
        for (Anime a : list) {
            if (isEligibleLocked(a, now, strictFranchise)) {
                eligible.add(a);
            }
        }
        if (eligible.isEmpty()) return null;
        Anime chosen;
        if (eligible.size() == 1 || random.nextInt(100) >= 60) {
            chosen = eligible.get(random.nextInt(eligible.size()));
        } else {
            YoruBrain.TasteProfile tp = YoruBrain.buildTasteProfile();
            int sampleSize = Math.min(eligible.size(), 16);
            Anime best = eligible.get(random.nextInt(eligible.size()));
            int bestScore = YoruBrain.tasteScore(best, tp) + random.nextInt(30);
            for (int i = 1; i < sampleSize; i++) {
                Anime cand = eligible.get(random.nextInt(eligible.size()));
                int sc = YoruBrain.tasteScore(cand, tp) + random.nextInt(30);
                if (sc > bestScore) {
                    bestScore = sc;
                    best = cand;
                }
            }
            chosen = best;
        }
        reserveLocked(chosen);
        return chosen;
    }

    private boolean isEligibleLocked(Anime a, long now, boolean strictFranchise) {
        if (a == null || !Anime.valid(a)) return false;
        String ck = TsuyuTheme.canonKey(a);
        if (ck.isEmpty()) return false;
        if (inFlightCanonKeys.contains(ck)) return false;
        if (queuedCanonKeys.contains(ck)) return false;
        if (recentCanonKeys.contains(ck)) return false;
        Long failedAt = failedCanonAt.get(ck);
        if (failedAt != null && now - failedAt < FAIL_COOLDOWN_MS) return false;
        if (strictFranchise) {
            String fk = TsuyuTheme.franchiseKey(a);
            if (!fk.isEmpty() && recentFranchises.contains(fk)) return false;
        }
        return true;
    }

    private boolean tryReserveLocked(Anime a, long now, boolean strictFranchise) {
        if (!isEligibleLocked(a, now, strictFranchise)) return false;
        reserveLocked(a);
        return true;
    }

    private void reserveLocked(Anime a) {
        String ck = TsuyuTheme.canonKey(a);
        if (!ck.isEmpty()) inFlightCanonKeys.add(ck);
        recordRecentLocked(a);
    }

    private void releaseInFlight(String ck) {
        if (ck == null || ck.isEmpty()) return;
        synchronized (lock) {
            inFlightCanonKeys.remove(ck);
        }
    }

    private void markFailed(String ck) {
        if (ck == null || ck.isEmpty()) return;
        synchronized (lock) {
            failedCanonAt.put(ck, System.currentTimeMillis());
        }
    }

    private void rememberPlayable(Anime a) {
        if (a == null) return;
        String ck = TsuyuTheme.canonKey(a);
        synchronized (lock) {
            for (Anime old : knownPlayableAnime) {
                if (ck.equals(TsuyuTheme.canonKey(old))) return;
            }
            knownPlayableAnime.add(a);
            if (knownPlayableAnime.size() > 80) {
                knownPlayableAnime.remove(0);
            }
        }
    }

    private void recordRecentLocked(Anime a) {
        if (a == null) return;
        String ck = TsuyuTheme.canonKey(a);
        if (!ck.isEmpty()) {
            recentCanonKeys.remove(ck);
            recentCanonKeys.add(ck);
            while (recentCanonKeys.size() > RECENT_LIMIT) {
                Iterator<String> it = recentCanonKeys.iterator();
                if (it.hasNext()) { it.next(); it.remove(); } else break;
            }
        }
        String fk = TsuyuTheme.franchiseKey(a);
        if (!fk.isEmpty()) {
            recentFranchises.remove(fk);
            recentFranchises.addLast(fk);
            while (recentFranchises.size() > FRANCHISE_WINDOW) {
                recentFranchises.removeFirst();
            }
        }
    }

    private void trimRecentHalfLocked() {
        int drop = Math.max(1, recentCanonKeys.size() / 2);
        Iterator<String> it = recentCanonKeys.iterator();
        while (drop-- > 0 && it.hasNext()) {
            it.next();
            it.remove();
        }
        recentFranchises.clear();
        failedCanonAt.clear();
    }

    private void replenishCandidatePool() {
        if (isReplenishingPool) return;
        isReplenishingPool = true;
        workers.execute(() -> {
            try {
                ArrayList<Anime> fresh = new ArrayList<>();
                ApiRepository api = App.app().api;
                try { fresh.addAll(api.seed()); } catch (Throwable ignored) {}
                String[] sources = {Src.u(126), Src.u(127), "yoru"};
                String[] sorts = {"POPULARITY", "RATING_DESC", "YEAR_DESC"};
                for (int i = 0; i < 3; i++) {
                    String src = sources[(random.nextInt(sources.length))];
                    int page = 1 + random.nextInt(14);
                    ApiRepository.Filter f = new ApiRepository.Filter();
                    f.sort = sorts[random.nextInt(sorts.length)];
                    try {
                        Anime.Page p = api.catalog(src, "", page, f);
                        if (p != null && !p.items.isEmpty()) fresh.addAll(p.items);
                    } catch (Throwable ignored) {}
                }
                ArrayList<String> top = YoruBrain.topGenres(3);
                if (!top.isEmpty()) {
                    String gid = YoruBrain.genreIdForName(top.get(random.nextInt(top.size())));
                    if (!gid.isEmpty()) {
                        ApiRepository.Filter fg = new ApiRepository.Filter();
                        fg.genre = gid;
                        fg.sort = sorts[random.nextInt(2)];
                        try {
                            Anime.Page pg = api.catalog(Src.u(129), "", 1 + random.nextInt(8), fg);
                            if (pg != null && !pg.items.isEmpty()) fresh.addAll(pg.items);
                        } catch (Throwable ignored) {}
                    }
                }
                List<Anime> unique = TsuyuTheme.uniqueAnime(YoruBrain.visible(fresh));
                synchronized (lock) {
                    HashSet<String> have = new HashSet<>();
                    for (Anime a : candidatePool) have.add(TsuyuTheme.canonKey(a));
                    for (Anime a : unique) {
                        String ck = TsuyuTheme.canonKey(a);
                        if (!ck.isEmpty() && have.add(ck)) {
                            candidatePool.add(a);
                        }
                    }
                    Collections.shuffle(candidatePool, random);
                    if (candidatePool.size() > 260) {
                        candidatePool.subList(260, candidatePool.size()).clear();
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                isReplenishingPool = false;
            }
        });
    }

    private String formatTime(int totalSec) {
        int m = totalSec / 60;
        int s = totalSec % 60;
        return String.format(Locale.US, "%02d:%02d", m, s);
    }

    private String extractStreamUrl(Anime.Episode ep) {
        if (!ep.streams.isEmpty()) {
            if (ep.streams.containsKey(720)) return ep.streams.get(720);
            if (ep.streams.containsKey(480)) return ep.streams.get(480);
            return ep.streams.firstEntry().getValue();
        }
        if (!ep.variants.isEmpty()) {
            for (Anime.Variant v : ep.variants) {
                if (v == null || v.url == null || v.url.isEmpty()) continue;
                try {
                    TreeMap<Integer, String> resolved = App.app().api.resolveStreams(v.url);
                    if (resolved != null && !resolved.isEmpty()) {
                        if (resolved.containsKey(720)) return resolved.get(720);
                        if (resolved.containsKey(480)) return resolved.get(480);
                        return resolved.firstEntry().getValue();
                    }
                } catch (Exception ignored) {}
            }
        }
        if (ep.resolverUrl != null && !ep.resolverUrl.isEmpty()) {
            try {
                TreeMap<Integer, String> resolved = App.app().api.resolveStreams(ep.resolverUrl);
                if (resolved != null && !resolved.isEmpty()) {
                    return resolved.firstEntry().getValue();
                }
            } catch (Exception ignored) {}
        }
        return null;
    }
}
