package com.tsuyu.line;

import android.net.Uri;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

public final class SourceResolver {
    private static String publicToken = "";
    private static long tokenAt;
    private static final long TOKEN_TTL = 4L * 60L * 60L * 1000L;

    private SourceResolver() {}

    private static String readString(File f) {
        try (FileInputStream fis = new FileInputStream(f);
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[512];
            int n;
            while ((n = fis.read(buf)) != -1) bos.write(buf, 0, n);
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    private static void writeString(File f, String s) {
        try (FileOutputStream fos = new FileOutputStream(f)) {
            fos.write(s.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) {}
    }

    public static synchronized void invalidateToken() {
        publicToken = "";
        tokenAt = 0;
        try {
            App app = App.app();
            if (app != null && app.getCacheDir() != null) {
                new File(app.getCacheDir(), Src.u(158)).delete();
            }
        } catch (Exception ignored) {}
    }

    public static void prewarm(ApiRepository repo) {
        App app = App.app();
        if (app == null || app.discovery == null) return;
        app.discovery.execute(() -> {
            try {
                token(repo);
            } catch (Exception ignored) {}
        });
    }

    private static final String[] FALLBACK_TOKENS = {
            Src.u(224),
            Src.u(225),
            Src.u(226),
            Src.u(227)
    };

    public static synchronized String token(ApiRepository repo) throws Exception {
        if (!publicToken.isEmpty() && System.currentTimeMillis() - tokenAt < TOKEN_TTL) return publicToken;
        App app = App.app();
        if (app != null && app.getCacheDir() != null) {
            File f = new File(app.getCacheDir(), Src.u(158));
            if (f.exists() && System.currentTimeMillis() - f.lastModified() < TOKEN_TTL) {
                String saved = readString(f).trim();
                if (saved.length() >= 16 && saved.length() <= 120) {
                    publicToken = saved;
                    tokenAt = f.lastModified();
                    return publicToken;
                }
            }
        }
        try {
            String script = repo.request(Src.u(52), "GET", null, false);
            String[] patterns = {
                    "token\\s*=\\s*[\"\\\']([A-Za-z0-9]{16,120})[\"\\\']",
                    "[\"\\\']token[\"\\\']\\s*:\\s*[\"\\\']([A-Za-z0-9]{16,120})[\"\\\']",
                    "token=\\\\?[\"\\\']([A-Za-z0-9]{16,120})[\"\\\']"
            };
            for (String pattern : patterns) {
                Matcher m = Pattern.compile(pattern).matcher(script);
                if (m.find()) {
                    publicToken = m.group(1);
                    tokenAt = System.currentTimeMillis();
                    if (app != null && app.getCacheDir() != null) {
                        writeString(new File(app.getCacheDir(), Src.u(158)), publicToken);
                    }
                    return publicToken;
                }
            }
        } catch (Exception ignored) {}
        for (String fb : FALLBACK_TOKENS) {
            if (fb != null && !fb.isEmpty()) {
                publicToken = fb;
                tokenAt = System.currentTimeMillis();
                return publicToken;
            }
        }
        throw new IOException("Просмотр временно недоступен");
    }

    public static String directKodik(int mal, ApiRepository repo) throws Exception {
        if (mal <= 0) throw new IOException("Не удалось найти аниме в этом каталоге");
        String q = repo.query(Src.u(53), repo.params("title", "Player", "hasPlayer", "false", "url", Src.u(55) + mal, "token", token(repo), Src.u(161), String.valueOf(mal)));
        JSONObject j = repo.get(q);
        if (j.has("error") || !j.optBoolean("found")) {
            invalidateToken();
            String q2 = repo.query(Src.u(53), repo.params("title", "Player", "hasPlayer", "false", "url", Src.u(55) + mal, "token", token(repo), Src.u(161), String.valueOf(mal)));
            j = repo.get(q2);
            if (j.has("error") || !j.optBoolean("found")) throw new IOException("У этого каталога пока нет просмотра");
        }
        if (j.has("allowed") && j.optInt("allowed", 1) == 0) throw new IOException("Просмотр временно ограничен");
        String u = embed(j.optString("link"));
        if (u.isEmpty()) throw new IOException("Просмотр временно недоступен");
        return u;
    }

    public static Anime kodikShell(Anime base) {
        Anime a = new Anime();
        a.source = Src.u(124);
        a.id = String.valueOf(base.malId > 0 ? base.malId : base.id.matches("\\d+") ? Integer.parseInt(base.id) : (int) (1L + (Integer.toUnsignedLong(base.key().hashCode()) % 999999999L)));
        a.title = base.title;
        a.original = base.original;
        a.alias = base.alias;
        a.poster = base.poster;
        a.description = base.description;
        a.year = base.year;
        a.type = base.type;
        a.status = base.status;
        a.age = base.age;
        a.episodes = base.episodes;
        a.episodesAired = base.episodesAired;
        a.nextEpisodeAt = base.nextEpisodeAt;
        a.malId = base.malId > 0 ? base.malId : CalendarApi.parseInt(base.id);
        a.anilistId = base.anilistId;
        a.kpId = base.kpId;
        a.libriaAlias = base.libriaAlias;
        a.score = base.score;
        a.trailerUrl = base.trailerUrl;
        a.airedDate = base.airedDate;
        a.screenshots.addAll(base.screenshots);
        a.genres.addAll(base.genres);
        return a;
    }

    public static Anime kodikDetails(Anime base, boolean episodes, ApiRepository repo) throws Exception {
        Anime shell = kodikShell(base);
        if (!episodes && (shell.description.isEmpty() || shell.poster.isEmpty())) {
            try {
                Anime sh = new Anime();
                sh.source = Src.u(129);
                sh.id = String.valueOf(shell.malId > 0 ? shell.malId : CalendarApi.parseInt(shell.id));
                sh.title = shell.title;
                sh.original = shell.original;
                Anime full = repo.details(sh, false);
                shell = kodikShell(full);
            } catch (Exception ignored) {}
        }
        if (episodes) {
            int mal = shell.malId > 0 ? shell.malId : CalendarApi.parseInt(shell.id);
            int total = Math.max(1, Math.min(250, shell.episodes > 0 ? shell.episodes : (shell.episodesAired > 0 ? shell.episodesAired : (base.episodes > 0 ? base.episodes : (base.episodesAired > 0 ? base.episodesAired : 12)))));
            int aired = shell.episodesAired > 0 ? shell.episodesAired : (base.episodesAired > 0 ? base.episodesAired : (shell.finished() ? total : 0));
            JSONArray results = null;
            try {
                String searchUrl = mal > 0
                        ? repo.query(Src.u(54), repo.params("token", token(repo), Src.u(160), String.valueOf(mal), "with_episodes", "true", "limit", "100"))
                        : (shell.kpId > 0
                            ? repo.query(Src.u(54), repo.params("token", token(repo), "kinopoisk_id", String.valueOf(shell.kpId), "with_episodes", "true", "limit", "100"))
                            : repo.query(Src.u(54), repo.params("token", token(repo), "title", shell.title, "with_episodes", "true", "limit", "100")));
                JSONObject root = repo.get(searchUrl);
                results = root.optJSONArray("results");
                if ((results == null || results.length() == 0) && mal > 0 && shell.kpId > 0) {
                    String kpSearch = repo.query(Src.u(54), repo.params("token", token(repo), "kinopoisk_id", String.valueOf(shell.kpId), "with_episodes", "true", "limit", "100"));
                    JSONObject kpRoot = repo.get(kpSearch);
                    results = kpRoot.optJSONArray("results");
                }
                if ((results == null || results.length() == 0) && !shell.title.isEmpty()) {
                    String fallbackSearch = repo.query(Src.u(54), repo.params("token", token(repo), "title", shell.title, "with_episodes", "true", "limit", "100"));
                    JSONObject fbRoot = repo.get(fallbackSearch);
                    results = fbRoot.optJSONArray("results");
                }
                if ((results == null || results.length() == 0) && !shell.original.isEmpty()) {
                    String origSearch = repo.query(Src.u(54), repo.params("token", token(repo), "title", shell.original, "with_episodes", "true", "limit", "100"));
                    JSONObject origRoot = repo.get(origSearch);
                    results = origRoot.optJSONArray("results");
                }
            } catch (Exception ignored) {}
            String defaultUrl = "";
            try {
                defaultUrl = directKodik(mal, repo);
            } catch (Exception ignored) {}
            if (results != null && results.length() > 0) {
                for (int r = 0; r < results.length(); r++) {
                    JSONObject item = results.optJSONObject(r);
                    if (item == null) continue;
                    JSONObject seasons = item.optJSONObject("seasons");
                    if (seasons != null) {
                        Iterator<String> sIt = seasons.keys();
                        while (sIt.hasNext()) {
                            JSONObject sObj = seasons.optJSONObject(sIt.next());
                            if (sObj != null) {
                                JSONObject eps = sObj.optJSONObject("episodes");
                                if (eps != null) {
                                    Iterator<String> epIt = eps.keys();
                                    while (epIt.hasNext()) {
                                        try {
                                            int epNum = Integer.parseInt(epIt.next());
                                            if (epNum > total) total = Math.min(500, epNum);
                                            if (epNum > aired) aired = Math.min(500, epNum);
                                        } catch (Exception ignored) {}
                                    }
                                }
                            }
                        }
                    }
                }
            }
            for (int i = 1; i <= total; i++) {
                Anime.Episode ep = new Anime.Episode();
                ep.id = shell.id + "-" + i;
                ep.number = i;
                boolean isFuture = !shell.finished() && aired > 0 && i > aired;
                ep.name = "";
                ep.lazy = Src.u(124);
                if (results != null && results.length() > 0) {
                    HashSet<String> seen = new HashSet<>();
                    for (int r = 0; r < results.length(); r++) {
                        JSONObject item = results.optJSONObject(r);
                        if (item == null) continue;
                        JSONObject tr = item.optJSONObject("translation");
                        String voiceName = tr != null ? tr.optString("title", "") : "";
                        if (voiceName.equalsIgnoreCase("null") || voiceName.equalsIgnoreCase("undefined")) voiceName = "";
                        int trId = tr != null ? tr.optInt("id", tr.optInt("translation_id", 0)) : item.optInt("translation_id", item.optInt("translation", 0));
                        if ((voiceName.isEmpty() || voiceName.equalsIgnoreCase("Озвучка") || voiceName.matches("(?iu)^(?:перевод|озвучка|translation|voice)?\\s*\\d+$")) && trId > 0) {
                            String res = ApiRepository.resolveTranslation(trId);
                            if (!res.isEmpty()) voiceName = res;
                        }
                        if (voiceName.isEmpty() && tr != null) {
                            voiceName = tr.optString("name", tr.optString("shikimori_title", ""));
                            if (voiceName.equalsIgnoreCase("null") || voiceName.equalsIgnoreCase("undefined")) voiceName = "";
                        }
                        if (voiceName.isEmpty() && shell.studio != null && !shell.studio.isEmpty()) {
                            voiceName = shell.studio;
                        }
                        String trType = tr != null ? tr.optString("type", "") : "";
                        if ("subtitles".equalsIgnoreCase(trType) && !voiceName.toLowerCase(Locale.ROOT).contains("субтит")) {
                            voiceName = voiceName.isEmpty() ? "Субтитры" : "Субтитры · " + voiceName;
                        }
                        voiceName = ApiRepository.voiceTitle(voiceName);
                        if (voiceName.isEmpty() || voiceName.equalsIgnoreCase("null") || voiceName.equalsIgnoreCase("undefined")) voiceName = "Озвучка";
                        String epLink = "";
                        JSONObject seasons = item.optJSONObject("seasons");
                        if (seasons != null) {
                            Iterator<String> sIt = seasons.keys();
                            while (sIt.hasNext() && epLink.isEmpty()) {
                                JSONObject sObj = seasons.optJSONObject(sIt.next());
                                if (sObj != null) {
                                    JSONObject eps = sObj.optJSONObject("episodes");
                                    if (eps != null && eps.has(String.valueOf(i))) {
                                        epLink = eps.optString(String.valueOf(i), "");
                                    }
                                }
                            }
                        }
                        if (epLink.isEmpty() && seasons == null && i == 1) {
                            epLink = item.optString("link", "");
                        }
                        if (epLink.isEmpty()) continue;
                        String safe = embed(epLink);
                        if (!safe.isEmpty() && seen.add(voiceName + "|" + safe)) {
                            // Tsuyu 1.22: сохраняем реальный источник — он нужен для
                            // ранжирования, статистики и src: предпочтений.
                            Anime.Variant v = new Anime.Variant(voiceName, Src.u(138), safe);
                            v.displayName = voiceName;
                            ep.variants.add(v);
                        }
                    }
                }
                if (ep.variants.isEmpty() && !defaultUrl.isEmpty()) {
                    ep.resolverUrl = Uri.parse(defaultUrl).buildUpon().appendQueryParameter("episode", String.valueOf(i)).build().toString();
                    String origVoice = shell.studio != null && !shell.studio.isEmpty() ? ApiRepository.voiceTitle(shell.studio) : "";
                    if (origVoice.isEmpty()) origVoice = "Оригинал";
                    ep.variants.add(new Anime.Variant(origVoice, Src.u(138), ep.resolverUrl));
                }
                if (ep.hasContent()) {
                    ep.future = false;
                    shell.episodesAired = Math.max(shell.episodesAired, i);
                } else {
                    ep.future = isFuture;
                    if (isFuture) {
                        ep.airDate = (i == aired + 1 && !shell.nextEpisodeAt.isEmpty()) ? shell.nextEpisodeAt : "Не вышла";
                        if (ep.name.isEmpty()) ep.name = ep.airDate;
                    }
                    ep.lazy = Src.u(124);
                }
                shell.episodeList.add(ep);
            }
        }
        return repo.remember(shell);
    }

    public static String embed(String input) {
        if (input == null) return "";
        String s = input.trim().replace("&amp;", "&");
        Matcher html = Pattern.compile("src=[\"']([^\"']+)", Pattern.CASE_INSENSITIVE).matcher(s);
        if (html.find()) s = html.group(1);
        if (s.startsWith("//")) s = "https:" + s;
        try {
            Uri u = Uri.parse(s);
            String host = u.getHost();
            if (host != null && Arrays.asList(Src.u(4), Src.u(100), Src.u(99), Src.u(98)).contains(host)) {
                s = u.buildUpon().scheme("https").authority(Src.u(101)).build().toString();
            }
            return ApiRepository.safeUrl(s);
        } catch (Exception e) {
            return "";
        }
    }
}
