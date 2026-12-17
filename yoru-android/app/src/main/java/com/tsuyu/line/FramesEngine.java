package com.tsuyu.line;

import android.os.Handler;
import android.os.Looper;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.*;
import java.util.concurrent.*;

public final class FramesEngine {
    private static final FramesEngine INSTANCE = new FramesEngine();
    public static FramesEngine get() { return INSTANCE; }

    public static final class FrameItem {
        public final String id;
        public final Anime anime;
        public final String imageUrl;
        public final int episodeNum;
        public final String seasonTitle;
        public final String timeCode;
        public final int heightDp;

        public FrameItem(Anime anime, String imageUrl, int episodeNum, String seasonTitle, String timeCode, int heightDp) {
            this.anime = anime;
            this.imageUrl = imageUrl != null ? imageUrl : "";
            this.episodeNum = Math.max(1, episodeNum);
            this.seasonTitle = seasonTitle != null && !seasonTitle.isEmpty() ? seasonTitle : "Сезон 1";
            this.timeCode = timeCode != null && !timeCode.isEmpty() ? timeCode : "Кадр";
            this.heightDp = heightDp > 0 ? heightDp : 210;
            this.id = (anime != null ? anime.key() : "a") + ":" + this.episodeNum + ":" + this.imageUrl.hashCode();
        }
    }

    public static final class SearchResult {
        public final Anime anime;
        public final List<FrameItem> frames;

        public SearchResult(Anime anime, List<FrameItem> frames) {
            this.anime = anime;
            this.frames = frames != null ? frames : Collections.emptyList();
        }
    }

    public interface Callback<T> {
        void onSuccess(T result);
        void onError(String error);
    }

    public static final int MODE_FOR_YOU = 0;
    public static final int MODE_POPULAR = 1;
    public static final int MODE_NEW = 2;
    public static final int MODE_FAVORITES = 3;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final java.util.concurrent.ExecutorService framesPool = java.util.concurrent.Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "tsuyu-frames");
        t.setPriority(Thread.NORM_PRIORITY - 1);
        t.setDaemon(true);
        return t;
    });
    private final ConcurrentLinkedQueue<FrameItem> pool = new ConcurrentLinkedQueue<>();
    private final Set<String> seenUrls = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final Map<String, Boolean> seenAnimeLru = Collections.synchronizedMap(new LinkedHashMap<String, Boolean>(260, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
            return size() > 240;
        }
    });
    private final ArrayDeque<String> recentFranchises = new ArrayDeque<>();
    private final Random random = new Random();
    private volatile boolean isPrefetching = false;
    private volatile int feedMode = MODE_FOR_YOU;
    private volatile int generation = 0;
    private volatile int currentCatalogPage = 1;
    private volatile int tasteCursor = 0;

    private static final int[] CARD_HEIGHTS = {178, 232, 200, 258, 188, 224, 246, 210, 240};

    private FramesEngine() {}

    public int getFeedMode() {
        return feedMode;
    }

    public void setFeedMode(int mode) {
        int clamped = Math.max(MODE_FOR_YOU, Math.min(MODE_FAVORITES, mode));
        if (this.feedMode == clamped) return;
        this.feedMode = clamped;
        resetFeed();
    }

    public void resetFeed() {
        generation++;
        pool.clear();
        synchronized (seenAnimeLru) {
            seenAnimeLru.clear();
        }
        synchronized (recentFranchises) {
            recentFranchises.clear();
        }
        seenUrls.clear();
        currentCatalogPage = (feedMode == MODE_FOR_YOU) ? (1 + random.nextInt(12)) : 1;
        tasteCursor++;
        isPrefetching = false;
        triggerPrefetch();
    }

    private synchronized void prefillFromSeed(int gen) {
        if (gen != generation) return;
        try {
            if (feedMode == MODE_FAVORITES) {
                fillFavoritesSync(gen, 32);
                return;
            }
            List<Anime> seedList = App.app().api.seed();
            if (seedList != null && !seedList.isEmpty()) {
                List<Anime> ordered = feedMode == MODE_FOR_YOU
                        ? YoruBrain.rankFeed(seedList, tasteCursor * 19 + 7, false)
                        : new ArrayList<>(TsuyuTheme.uniqueAnime(seedList));
                if (feedMode == MODE_POPULAR) {
                    ordered.sort((a, b) -> Double.compare(b.score, a.score));
                } else if (feedMode == MODE_NEW) {
                    ordered.sort((a, b) -> Integer.compare(b.year, a.year));
                }
                List<Anime> slice = ordered.size() > 30 ? new ArrayList<>(ordered.subList(0, 30)) : ordered;
                if (gen != generation) return;
                batchLoadScreenshots(slice);
                for (Anime a : slice) {
                    if (gen != generation) return;
                    processAnimeFrames(a, false);
                }
            }
        } catch (Throwable ignored) {}
    }

    private void fillFavoritesSync(int gen, int target) {
        try {
            ArrayList<Anime> source = new ArrayList<>();
            if (App.app().store != null) {
                source.addAll(App.app().store.favorites());
                source.addAll(App.app().store.recent());
            }
            List<Anime> unique = TsuyuTheme.uniqueAnime(source);
            if (unique.isEmpty()) return;
            Collections.shuffle(unique, random);
            batchLoadScreenshots(unique.size() > 40 ? unique.subList(0, 40) : unique);
            for (Anime a : unique) {
                if (gen != generation || pool.size() >= target) return;
                processAnimeFrames(a, false);
            }
            if (pool.size() < target) {
                synchronized (seenAnimeLru) { seenAnimeLru.clear(); }
                for (Anime a : unique) {
                    if (gen != generation || pool.size() >= target) return;
                    processAnimeFrames(a, false);
                }
            }
        } catch (Throwable ignored) {}
    }

    public void getFrames(int count, Callback<List<FrameItem>> callback) {
        if (pool.size() >= count) {
            List<FrameItem> result = new ArrayList<>();
            while (result.size() < count && !pool.isEmpty()) {
                FrameItem item = pool.poll();
                if (item != null) result.add(item);
            }
            if (pool.size() < 30) {
                triggerPrefetch();
            }
            mainHandler.post(() -> callback.onSuccess(result));
            return;
        }

        final int gen = generation;
        framesPool.execute(() -> {
            try {
                if (pool.isEmpty()) {
                    prefillFromSeed(gen);
                }
                if (pool.size() < count && gen == generation) {
                    fetchMoreFramesSync(gen, count * 2);
                }
            } catch (Throwable ignored) {}

            if (gen != generation) return;
            List<FrameItem> fresh = new ArrayList<>();
            while (fresh.size() < count && !pool.isEmpty()) {
                FrameItem item = pool.poll();
                if (item != null) fresh.add(item);
            }

            if (pool.size() < 24 && feedMode != MODE_FAVORITES) {
                triggerPrefetch();
            }

            mainHandler.post(() -> callback.onSuccess(fresh));
        });
    }

    /**
     * Batch queries real screenshots for a collection of anime in a single GraphQL request (~200ms)
     */
    private void batchLoadScreenshots(List<Anime> list) {
        if (list == null || list.isEmpty()) return;
        StringBuilder ids = new StringBuilder();
        int count = 0;
        for (Anime a : list) {
            if (a == null) continue;
            int mal = a.malId > 0 ? a.malId : CalendarApi.parseInt(a.id);
            if (mal > 0 && (a.screenshots == null || a.screenshots.isEmpty())) {
                if (ids.length() > 0) ids.append(',');
                ids.append(mal);
                count++;
                if (count >= 40) break;
            }
        }
        if (ids.length() == 0) return;

        try {
            String q = "{ animes(ids: \"" + ids + "\", limit: 40) { id screenshots { originalUrl x332Url x166Url } } }";
            JSONObject data = ShikimoriApi.shiki(q, App.app().api);
            if (data != null) {
                JSONArray rows = data.optJSONArray("animes");
                if (rows != null && rows.length() > 0) {
                    Map<Integer, List<String>> shotsByMal = new HashMap<>();
                    for (int i = 0; i < rows.length(); i++) {
                        JSONObject row = rows.optJSONObject(i);
                        if (row == null) continue;
                        int rId = row.optInt("id", 0);
                        JSONArray sArr = row.optJSONArray("screenshots");
                        if (rId > 0 && sArr != null && sArr.length() > 0) {
                            List<String> listShots = new ArrayList<>();
                            for (int j = 0; j < sArr.length(); j++) {
                                JSONObject sObj = sArr.optJSONObject(j);
                                if (sObj == null) continue;
                                String u = sObj.optString("originalUrl", sObj.optString("x332Url", ""));
                                u = ShikimoriApi.shikiImage(u);
                                if (!u.isEmpty() && !listShots.contains(u)) listShots.add(u);
                            }
                            if (!listShots.isEmpty()) shotsByMal.put(rId, listShots);
                        }
                    }

                    for (Anime a : list) {
                        if (a == null) continue;
                        int mal = a.malId > 0 ? a.malId : CalendarApi.parseInt(a.id);
                        List<String> sList = shotsByMal.get(mal);
                        if (sList != null && !sList.isEmpty()) {
                            for (String s : sList) {
                                if (!a.screenshots.contains(s)) a.screenshots.add(s);
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    public synchronized void triggerPrefetch() {
        if (isPrefetching) return;
        isPrefetching = true;
        final int gen = generation;
        framesPool.execute(() -> {
            try {
                fetchMoreFramesSync(gen, 36);
            } finally {
                if (gen == generation) isPrefetching = false;
            }
        });
    }

    public void searchTitles(String query, Callback<List<Anime>> callback) {
        if (query == null || query.trim().isEmpty()) {
            mainHandler.post(() -> callback.onSuccess(Collections.emptyList()));
            return;
        }
        final String q = query.trim();
        App.app().io.execute(() -> {
            try {
                List<Anime> list = searchTitlesSync(q);
                mainHandler.post(() -> callback.onSuccess(list));
            } catch (Throwable t) {
                mainHandler.post(() -> callback.onError(t.getMessage()));
            }
        });
    }

    public List<Anime> searchTitlesSync(String query) {
        if (query == null || query.trim().isEmpty()) return Collections.emptyList();
        final String q = query.trim();
        LinkedHashMap<String, Anime> matches = new LinkedHashMap<>();

        // 1. Search seed items
        List<Anime> seedList = App.app().api.seed();
        if (seedList != null) {
            for (Anime a : seedList) {
                if (a != null && SearchEngine.matchScore(a, q) > 0) {
                    matches.put(a.key(), a);
                }
            }
        }

        // 2. Search favorites & recent
        if (App.app().store != null) {
            for (Anime a : App.app().store.favorites()) {
                if (a != null && SearchEngine.matchScore(a, q) > 0) matches.put(a.key(), a);
            }
            for (Anime a : App.app().store.recent()) {
                if (a != null && SearchEngine.matchScore(a, q) > 0) matches.put(a.key(), a);
            }
        }

        // 3. Search Shikimori catalog
        try {
            Anime.Page p = App.app().api.catalog(Src.u(129), q, 1, null);
            if (p != null && p.items != null) {
                for (Anime a : p.items) {
                    if (Anime.valid(a)) matches.put(a.key(), a);
                }
            }
        } catch (Throwable ignored) {}

        // 4. Search all sources if matches are few
        if (matches.size() < 6) {
            try {
                Anime.Page p = App.app().api.catalog("all", q, 1, null);
                if (p != null && p.items != null) {
                    for (Anime a : p.items) {
                        if (Anime.valid(a)) matches.put(a.key(), a);
                    }
                }
            } catch (Throwable ignored) {}
        }

        List<Anime> list = new ArrayList<>(matches.values());
        list.sort((a, b) -> Integer.compare(SearchEngine.matchScore(b, q), SearchEngine.matchScore(a, q)));
        if (list.size() > 15) list = list.subList(0, 15);
        return list;
    }

    /**
     * Extracts and returns frames strictly from the episodes of the selected anime
     */
    public void getFramesForAnime(Anime anime, Callback<List<FrameItem>> callback) {
        if (anime == null) {
            mainHandler.post(() -> callback.onSuccess(Collections.emptyList()));
            return;
        }
        App.app().io.execute(() -> {
            try {
                List<FrameItem> frames = getFramesForAnimeSync(anime);
                mainHandler.post(() -> callback.onSuccess(frames));
            } catch (Throwable t) {
                mainHandler.post(() -> callback.onError(t.getMessage()));
            }
        });
    }

    public List<FrameItem> getFramesForAnimeSync(Anime anime) {
        if (anime == null) return Collections.emptyList();
        Anime target = anime;
        String rawTitle = YoruBrain.title(target);
        if (rawTitle == null || rawTitle.isEmpty()) rawTitle = target.title;
        if (rawTitle == null || rawTitle.isEmpty()) rawTitle = target.original;
        final String searchTitle = rawTitle != null ? rawTitle : "";

        // Resolve real malId
        int mal = target.malId > 0 ? target.malId : 0;
        if (mal <= 0 && Src.u(129).equals(target.source)) {
            mal = CalendarApi.parseInt(target.id);
        }
        if (mal <= 0 && !searchTitle.isEmpty()) {
            try {
                Anime.Page p = App.app().api.catalog(Src.u(129), searchTitle, 1, null);
                if (p != null && p.items != null) {
                    for (Anime c : p.items) {
                        int cMal = c.malId > 0 ? c.malId : CalendarApi.parseInt(c.id);
                        if (cMal > 0) {
                            target = c;
                            mal = cMal;
                            break;
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }
        if (mal > 0) target.malId = mal;

        Map<String, FrameItem> collected = new LinkedHashMap<>();

        // 1. AniList streaming episode thumbnails (high-resolution real episode scene captures)
        if (mal > 0 || target.anilistId > 0) {
            try {
                HashMap<Long, String> ani = AniListApi.episodeThumbnails(mal, target.anilistId, App.app().api);
                if (ani != null && !ani.isEmpty()) {
                    for (Map.Entry<Long, String> en : ani.entrySet()) {
                        String shotUrl = en.getValue();
                        if (isRealScreenshotUrl(shotUrl, target)) {
                            int epNum = en.getKey().intValue();
                            int min = 3 + (Math.abs((shotUrl + epNum).hashCode()) % 17);
                            int sec = (Math.abs(shotUrl.hashCode()) % 60);
                            String timeCode = String.format(Locale.US, "Серия %d · %02d:%02d", epNum, min, sec);
                            String seasonTitle = resolveSeasonTitle(target);
                            int h = CARD_HEIGHTS[(shotUrl.hashCode() & 0x7FFFFFFF) % CARD_HEIGHTS.length];
                            collected.put(shotUrl, new FrameItem(target, shotUrl, epNum, seasonTitle, timeCode, h));
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }

        // 2. Shikimori screenshots (GraphQL)
        if (mal > 0) {
            try {
                ArrayList<String> shiki = ShikimoriApi.screenshotsOf(target, App.app().api);
                if (shiki != null) {
                    int epIdx = 1;
                    for (String shotUrl : shiki) {
                        if (isRealScreenshotUrl(shotUrl, target) && !collected.containsKey(shotUrl)) {
                            int epNum = (epIdx % Math.max(1, target.episodes > 0 ? target.episodes : 12)) + 1;
                            int min = 4 + (Math.abs((shotUrl + epIdx).hashCode()) % 16);
                            int sec = (Math.abs(shotUrl.hashCode()) % 60);
                            String timeCode = String.format(Locale.US, "Кадр %02d:%02d", min, sec);
                            String seasonTitle = resolveSeasonTitle(target);
                            int h = CARD_HEIGHTS[(shotUrl.hashCode() & 0x7FFFFFFF) % CARD_HEIGHTS.length];
                            collected.put(shotUrl, new FrameItem(target, shotUrl, epNum, seasonTitle, timeCode, h));
                            epIdx++;
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }

        // 3. Shikimori screenshots (REST API v1: /api/animes/{id}/screenshots)
        if (mal > 0 && collected.size() < 16) {
            try {
                String restUrl = Src.u(151) + mal + "/screenshots";
                String resp = App.app().api.shikiRest(restUrl);
                if (resp != null && !resp.isEmpty()) {
                    JSONArray rows = new JSONArray(resp);
                    int epIdx = 1;
                    for (int i = 0; i < rows.length(); i++) {
                        JSONObject row = rows.optJSONObject(i);
                        if (row != null) {
                            String orig = row.optString("original", row.optString("preview", ""));
                            String shotUrl = ShikimoriApi.shikiImage(orig);
                            if (isRealScreenshotUrl(shotUrl, target) && !collected.containsKey(shotUrl)) {
                                int epNum = (epIdx % Math.max(1, target.episodes > 0 ? target.episodes : 12)) + 1;
                                int min = 2 + (Math.abs((shotUrl + epIdx).hashCode()) % 18);
                                int sec = (Math.abs(shotUrl.hashCode()) % 60);
                                String timeCode = String.format(Locale.US, "Кадр %02d:%02d", min, sec);
                                String seasonTitle = resolveSeasonTitle(target);
                                int h = CARD_HEIGHTS[(shotUrl.hashCode() & 0x7FFFFFFF) % CARD_HEIGHTS.length];
                                collected.put(shotUrl, new FrameItem(target, shotUrl, epNum, seasonTitle, timeCode, h));
                                epIdx++;
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }

        // 4. Episode preview shots from full details & video sources (Kodik / AniLibria / Animelib)
        try {
            Anime full = (target.episodeList == null || target.episodeList.isEmpty()) ? App.app().api.details(target, true) : target;
            if (full != null && full.episodeList != null) {
                for (Anime.Episode ep : full.episodeList) {
                    if (ep != null && ep.poster != null && !ep.poster.isEmpty()) {
                        String shotUrl = ep.poster;
                        if (isRealScreenshotUrl(shotUrl, full) && !collected.containsKey(shotUrl)) {
                            int epNum = Math.max(1, (int) Math.round(ep.number));
                            int min = 5 + (Math.abs((shotUrl + epNum).hashCode()) % 15);
                            int sec = (Math.abs(shotUrl.hashCode()) % 60);
                            String timeCode = String.format(Locale.US, "Серия %d · %02d:%02d", epNum, min, sec);
                            String seasonTitle = resolveSeasonTitle(full);
                            int h = CARD_HEIGHTS[(shotUrl.hashCode() & 0x7FFFFFFF) % CARD_HEIGHTS.length];
                            collected.put(shotUrl, new FrameItem(full, shotUrl, epNum, seasonTitle, timeCode, h));
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}

        // 5. Franchise seasons (e.g. SAO 1, SAO 2, Alicization, War of Underworld, Movies)
        if (!searchTitle.isEmpty()) {
            try {
                String cleanTitle = SearchEngine.parseQuery(searchTitle).clean;
                if (cleanTitle.isEmpty()) cleanTitle = searchTitle;
                Anime.Page franchise = App.app().api.catalog(Src.u(129), cleanTitle, 1, null);
                if (franchise != null && franchise.items != null) {
                    for (Anime entry : franchise.items) {
                        if (collected.size() >= 48) break;
                        int eMal = entry.malId > 0 ? entry.malId : CalendarApi.parseInt(entry.id);
                        if (eMal <= 0 || eMal == mal) continue;
                        entry.malId = eMal;

                        // AniList thumbnails for this season
                        try {
                            HashMap<Long, String> ani = AniListApi.episodeThumbnails(eMal, entry.anilistId, App.app().api);
                            if (ani != null) {
                                for (Map.Entry<Long, String> en : ani.entrySet()) {
                                    String shotUrl = en.getValue();
                                    if (isRealScreenshotUrl(shotUrl, entry) && !collected.containsKey(shotUrl)) {
                                        int epNum = en.getKey().intValue();
                                        int min = 3 + (Math.abs((shotUrl + epNum).hashCode()) % 17);
                                        int sec = (Math.abs(shotUrl.hashCode()) % 60);
                                        String timeCode = String.format(Locale.US, "Серия %d · %02d:%02d", epNum, min, sec);
                                        String seasonTitle = resolveSeasonTitle(entry);
                                        int h = CARD_HEIGHTS[(shotUrl.hashCode() & 0x7FFFFFFF) % CARD_HEIGHTS.length];
                                        collected.put(shotUrl, new FrameItem(entry, shotUrl, epNum, seasonTitle, timeCode, h));
                                        if (collected.size() >= 48) break;
                                    }
                                }
                            }
                        } catch (Throwable ignored) {}

                        // Shikimori screenshots for this season
                        try {
                            ArrayList<String> shiki = ShikimoriApi.screenshotsOf(entry, App.app().api);
                            if (shiki != null) {
                                int epIdx = 1;
                                for (String s : shiki) {
                                    if (isRealScreenshotUrl(s, entry) && !collected.containsKey(s)) {
                                        int epNum = (epIdx % Math.max(1, entry.episodes > 0 ? entry.episodes : 12)) + 1;
                                        int min = 4 + (Math.abs((s + epIdx).hashCode()) % 16);
                                        int sec = (Math.abs(s.hashCode()) % 60);
                                        String timeCode = String.format(Locale.US, "Кадр %02d:%02d", min, sec);
                                        String seasonTitle = resolveSeasonTitle(entry);
                                        int h = CARD_HEIGHTS[(s.hashCode() & 0x7FFFFFFF) % CARD_HEIGHTS.length];
                                        collected.put(s, new FrameItem(entry, s, epNum, seasonTitle, timeCode, h));
                                        epIdx++;
                                        if (collected.size() >= 48) break;
                                    }
                                }
                            }
                        } catch (Throwable ignored) {}
                    }
                }
            } catch (Throwable ignored) {}
        }

        List<FrameItem> result = new ArrayList<>(collected.values());
        // Shuffle randomly across series moments
        Collections.shuffle(result, random);
        return result;
    }

    public void searchAndGetFrames(String query, Callback<SearchResult> callback) {
        if (query == null || query.trim().isEmpty()) {
            mainHandler.post(() -> callback.onSuccess(new SearchResult(null, Collections.emptyList())));
            return;
        }
        final String q = query.trim();
        App.app().io.execute(() -> {
            try {
                List<Anime> candidates = searchTitlesSync(q);
                Anime target = (candidates != null && !candidates.isEmpty()) ? candidates.get(0) : null;

                if (target == null) {
                    try {
                        Anime.Page p = App.app().api.catalog(Src.u(129), q, 1, null);
                        if (p != null && p.items != null && !p.items.isEmpty()) {
                            target = p.items.get(0);
                        }
                    } catch (Throwable ignored) {}
                }

                if (target == null) {
                    try {
                        Anime.Page p = App.app().api.catalog("all", q, 1, null);
                        if (p != null && p.items != null && !p.items.isEmpty()) {
                            target = p.items.get(0);
                        }
                    } catch (Throwable ignored) {}
                }

                if (target == null) {
                    mainHandler.post(() -> callback.onSuccess(new SearchResult(null, Collections.emptyList())));
                    return;
                }

                List<FrameItem> frames = getFramesForAnimeSync(target);

                if (frames.isEmpty() && candidates != null && candidates.size() > 1) {
                    for (int i = 1; i < Math.min(candidates.size(), 5); i++) {
                        Anime alt = candidates.get(i);
                        List<FrameItem> altFrames = getFramesForAnimeSync(alt);
                        if (!altFrames.isEmpty()) {
                            target = alt;
                            frames = altFrames;
                            break;
                        }
                    }
                }

                final Anime finalTarget = target;
                final List<FrameItem> finalFrames = frames;
                mainHandler.post(() -> callback.onSuccess(new SearchResult(finalTarget, finalFrames)));
            } catch (Throwable t) {
                mainHandler.post(() -> callback.onError(t.getMessage()));
            }
        });
    }

    private void fetchMoreFramesSync(int gen, int targetCount) {
        if (feedMode == MODE_FAVORITES) {
            fillFavoritesSync(gen, targetCount);
            return;
        }
        int attempts = 0;
        ArrayList<String> topGenres = feedMode == MODE_FOR_YOU ? YoruBrain.topGenres(5) : new ArrayList<>();
        while (pool.size() < targetCount && attempts < 14 && gen == generation) {
            attempts++;
            try {
                ApiRepository.Filter filter = new ApiRepository.Filter();
                int pageToFetch = currentCatalogPage++;
                if (currentCatalogPage > 100) {
                    currentCatalogPage = 1 + random.nextInt(20);
                }
                if (feedMode == MODE_POPULAR) {
                    filter.sort = (attempts % 2 == 0) ? "RATING_DESC" : "POPULARITY";
                } else if (feedMode == MODE_NEW) {
                    filter.sort = "YEAR_DESC";
                } else {
                    if (!topGenres.isEmpty() && attempts % 2 == 1) {
                        String gName = topGenres.get((tasteCursor + attempts) % topGenres.size());
                        String gid = YoruBrain.genreIdForName(gName);
                        if (!gid.isEmpty()) filter.genre = gid;
                        filter.sort = (attempts % 4 == 1) ? "RATING_DESC" : "POPULARITY";
                        pageToFetch = 1 + random.nextInt(14);
                    } else {
                        int m = attempts % 3;
                        filter.sort = m == 0 ? "POPULARITY" : (m == 1 ? "RATING_DESC" : "YEAR_DESC");
                    }
                }
                if (attempts > 5 && pool.size() < targetCount) {
                    pageToFetch = 1 + random.nextInt(60);
                }
                if (gen != generation) return;
                Anime.Page page = App.app().api.catalog(Src.u(129), "", pageToFetch, filter);
                if (page == null || page.items == null || page.items.isEmpty()) {
                    page = App.app().api.catalog(Src.u(125), "", (pageToFetch % 10) + 1, null);
                }
                if (page == null || page.items == null || page.items.isEmpty()) continue;

                List<Anime> list = feedMode == MODE_FOR_YOU
                        ? YoruBrain.rankFeed(page.items, tasteCursor * 31 + attempts, false)
                        : new ArrayList<>(TsuyuTheme.uniqueAnime(page.items));
                if (feedMode != MODE_FOR_YOU) Collections.shuffle(list, random);
                if (gen != generation) return;
                batchLoadScreenshots(list);
                for (Anime a : list) {
                    if (gen != generation) return;
                    processAnimeFrames(a, false);
                }

                if (pool.size() < targetCount && attempts >= 8) {
                    synchronized (seenAnimeLru) {
                        if (seenAnimeLru.size() > 60) {
                            Iterator<String> it = seenAnimeLru.keySet().iterator();
                            int toRemove = seenAnimeLru.size() / 2;
                            while (it.hasNext() && toRemove-- > 0) {
                                it.next();
                                it.remove();
                            }
                        }
                    }
                    synchronized (recentFranchises) { recentFranchises.clear(); }
                }
            } catch (Throwable ignored) {}
        }
    }

    private void processAnimeFrames(Anime a, boolean fetchNetworkScreenshots) {
        if (!Anime.valid(a)) return;
        String aKey = TsuyuTheme.canonKey(a);
        if (aKey == null || aKey.isEmpty()) aKey = a.key();
        if (aKey == null || aKey.isEmpty()) return;
        synchronized (seenAnimeLru) {
            if (seenAnimeLru.containsKey(aKey)) return;
            seenAnimeLru.put(aKey, Boolean.TRUE);
        }
        String fk = TsuyuTheme.franchiseKey(a);
        if (feedMode != MODE_FAVORITES && !fk.isEmpty()) {
            synchronized (recentFranchises) {
                if (recentFranchises.contains(fk)) {
                    synchronized (seenAnimeLru) { seenAnimeLru.remove(aKey); }
                    return;
                }
                recentFranchises.addLast(fk);
                while (recentFranchises.size() > 14) recentFranchises.removeFirst();
            }
        }

        List<String> shots = new ArrayList<>();

        if (a.screenshots != null && !a.screenshots.isEmpty()) {
            for (String s : a.screenshots) {
                if (isRealScreenshotUrl(s, a)) shots.add(s);
            }
        }

        int mal = a.malId > 0 ? a.malId : 0;
        if (mal <= 0 && Src.u(129).equals(a.source)) {
            mal = CalendarApi.parseInt(a.id);
        }

        // Check AniList episode thumbnails
        if (shots.isEmpty() && fetchNetworkScreenshots && (mal > 0 || a.anilistId > 0)) {
            try {
                HashMap<Long, String> ani = AniListApi.episodeThumbnails(mal, a.anilistId, App.app().api);
                if (ani != null && !ani.isEmpty()) {
                    for (String s : ani.values()) {
                        if (isRealScreenshotUrl(s, a)) shots.add(s);
                    }
                }
            } catch (Throwable ignored) {}
        }

        // Check Shikimori screenshots
        if (shots.isEmpty() && fetchNetworkScreenshots) {
            try {
                ArrayList<String> shikiShots = ShikimoriApi.screenshotsOf(a, App.app().api);
                if (shikiShots != null) {
                    for (String s : shikiShots) {
                        if (isRealScreenshotUrl(s, a)) shots.add(s);
                    }
                }
            } catch (Throwable ignored) {}
        }

        // Check episode preview shots
        if (shots.isEmpty() && fetchNetworkScreenshots) {
            try {
                HashMap<Long, String> epShots = App.app().api.episodeShots(a);
                if (epShots != null && !epShots.isEmpty()) {
                    for (String shotUrl : epShots.values()) {
                        if (isRealScreenshotUrl(shotUrl, a)) {
                            shots.add(shotUrl);
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }

        if (shots.isEmpty()) {
            synchronized (seenAnimeLru) {
                seenAnimeLru.remove(aKey);
            }
            return;
        }

        // Pick exactly ONE random frame per anime for the general feed to ensure ZERO duplicate anime
        int sIdx = random.nextInt(shots.size());
        String url = shots.get(sIdx);
        if (url == null || url.trim().isEmpty() || !seenUrls.add(url)) return;

        int epNum = (sIdx % Math.max(1, a.episodes > 0 ? a.episodes : 12)) + 1;
        int min = 4 + random.nextInt(18);
        int sec = random.nextInt(60);
        String timeCode = String.format(Locale.US, "Момент %02d:%02d", min, sec);
        String seasonTitle = resolveSeasonTitle(a);

        int h = CARD_HEIGHTS[(url.hashCode() & 0x7FFFFFFF) % CARD_HEIGHTS.length];
        FrameItem item = new FrameItem(a, url, epNum, seasonTitle, timeCode, h);
        pool.offer(item);
    }

    private static String resolveSeasonTitle(Anime a) {
        if (a == null || a.title == null) return "Сезон 1";
        SearchEngine.ParsedQuery pq = SearchEngine.parseQuery(a.title);
        if (pq.targetSeason > 1) {
            return "Сезон " + pq.targetSeason;
        }
        String lower = a.title.toLowerCase(Locale.ROOT);
        if (lower.contains("алисизация") || lower.contains("alicization")) return "Сезон 3: Алисизация";
        if (lower.contains("2 сезон") || lower.contains("сезон 2") || lower.contains(" season 2") || lower.contains(" ii")) return "Сезон 2";
        if (lower.contains("3 сезон") || lower.contains("сезон 3") || lower.contains(" season 3") || lower.contains(" iii")) return "Сезон 3";
        if (lower.contains("4 сезон") || lower.contains("сезон 4") || lower.contains(" season 4") || lower.contains(" iv")) return "Сезон 4";
        if (lower.contains("фильм") || lower.contains("movie")) return "Фильм";
        return "Сезон 1";
    }

    public static boolean isRealScreenshotUrl(String url, Anime a) {
        if (url == null || url.trim().isEmpty()) return false;
        String trimmed = url.trim();
        if (a != null && a.poster != null && !a.poster.isEmpty()) {
            if (trimmed.equalsIgnoreCase(a.poster.trim())) return false;
            int lastSlashP = a.poster.lastIndexOf('/');
            int lastSlashU = trimmed.lastIndexOf('/');
            if (lastSlashP >= 0 && lastSlashU >= 0) {
                String pName = a.poster.substring(lastSlashP + 1);
                String uName = trimmed.substring(lastSlashU + 1);
                if (!pName.isEmpty() && pName.equalsIgnoreCase(uName)) return false;
            }
        }
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (lower.contains("/posters/") || lower.contains("/covers/") || lower.contains("poster_")) {
            return false;
        }
        return true;
    }
}
