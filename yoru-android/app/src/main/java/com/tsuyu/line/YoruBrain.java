package com.tsuyu.line;

import org.json.*;
import java.util.*;

final class YoruBrain {
    private YoruBrain(){}
    private static volatile JSONObject cachedStats;
    private static volatile long cachedStatsAt;
    private static volatile int baseSalt = (int) (System.currentTimeMillis() & 0x7fffffff);

    static void bumpSessionSalt() {
        baseSalt = baseSalt * 1664525 + 1013904223;
    }

    static int sessionSalt() {
        return baseSalt;
    }

    static String title(Anime a){if(a==null)return "Аниме";try{if(App.app()!=null&&App.app().store.originalTitles()&&!a.original.isEmpty())return a.original;}catch(Exception ignored){}return a.title;}
    static boolean visible(Anime a){if(!Anime.valid(a))return false;SecureStore s=App.app().store;if(s.hidden(a))return false;if(s.hideSeen()&&"completed".equals(s.bucket(a)))return false;return true;}
    static ArrayList<Anime> visible(Collection<Anime> rows){
        ArrayList<Anime> filtered=new ArrayList<>();
        SecureStore s=App.app().store;
        boolean hideSeen=s.hideSeen();
        if(rows!=null){
            for(Anime a:rows){
                if(!Anime.valid(a))continue;
                if(s.hidden(a))continue;
                if(hideSeen&&"completed".equals(s.bucket(a)))continue;
                filtered.add(a);
            }
        }
        return new ArrayList<>(TsuyuTheme.uniqueAnime(filtered));
    }

    static final class TasteProfile {
        final HashMap<String, Integer> genreWeights = new HashMap<>();
        final HashMap<String, Integer> studioWeights = new HashMap<>();
        final HashSet<String> watchedCanon = new HashSet<>();
        final HashSet<String> completedCanon = new HashSet<>();
        final HashSet<String> favoriteCanon = new HashSet<>();
        final HashSet<String> watchedFranchises = new HashSet<>();
    }

    static TasteProfile buildTasteProfile() {
        TasteProfile tp = new TasteProfile();
        try {
            App app = App.app();
            if (app == null || app.store == null || !app.store.ready()) return tp;
            SecureStore s = app.store;
            JSONObject st = stats();
            JSONArray gs = st.optJSONArray("genres");
            if (gs != null) {
                for (int i = 0; i < gs.length(); i++) {
                    String g = norm(gs.optString(i));
                    if (!g.isEmpty()) {
                        tp.genreWeights.put(g, tp.genreWeights.getOrDefault(g, 0) + Math.max(2, 6 - i));
                    }
                }
            }
            List<Anime> recent = s.recent();
            if (recent != null) {
                for (int i = 0; i < recent.size(); i++) {
                    Anime a = recent.get(i);
                    if (a == null) continue;
                    String ck = TsuyuTheme.canonKey(a);
                    if (!ck.isEmpty()) tp.watchedCanon.add(ck);
                    String fk = TsuyuTheme.franchiseKey(a);
                    if (!fk.isEmpty()) tp.watchedFranchises.add(fk);
                    int r = s.rating(a);
                    int w = r >= 8 ? 5 : (r >= 6 ? 2 : (r > 0 && r <= 4 ? -3 : (i < 10 ? 3 : 1)));
                    addWeights(tp, a, w);
                }
            }
            List<Anime> favs = s.favorites();
            if (favs != null) {
                for (Anime a : favs) {
                    if (a == null) continue;
                    String ck = TsuyuTheme.canonKey(a);
                    if (!ck.isEmpty()) tp.favoriteCanon.add(ck);
                    String b = s.bucket(a);
                    if ("completed".equals(b) && !ck.isEmpty()) tp.completedCanon.add(ck);
                    int r = s.rating(a);
                    int w = "dropped".equals(b) ? -4 : (r >= 8 ? 6 : (r > 0 && r <= 4 ? -3 : 3));
                    addWeights(tp, a, w);
                }
            }
        } catch (Throwable ignored) {}
        return tp;
    }

    private static void addWeights(TasteProfile tp, Anime a, int delta) {
        if (a.genres != null) {
            for (String g : a.genres) {
                String k = norm(g);
                if (!k.isEmpty()) tp.genreWeights.put(k, tp.genreWeights.getOrDefault(k, 0) + delta);
            }
        }
        String st = norm(a.studio);
        if (!st.isEmpty()) {
            tp.studioWeights.put(st, tp.studioWeights.getOrDefault(st, 0) + delta);
        }
    }

    static ArrayList<String> topGenres(int max) {
        ArrayList<String> out = new ArrayList<>();
        try {
            TasteProfile tp = buildTasteProfile();
            ArrayList<Map.Entry<String, Integer>> entries = new ArrayList<>(tp.genreWeights.entrySet());
            entries.removeIf(e -> e.getValue() <= 0);
            entries.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
            for (Map.Entry<String, Integer> e : entries) {
                out.add(e.getKey());
                if (out.size() >= max) break;
            }
        } catch (Throwable ignored) {}
        return out;
    }

    static String genreIdForName(String name) {
        if (name == null || name.isEmpty()) return "";
        String needle = norm(name);
        try {
            for (String[] row : ApiRepository.SHIKI_GENRE_ROWS) {
                if (row != null && row.length >= 2 && row[0] != null && !row[0].isEmpty()) {
                    String label = norm(row[1]);
                    if (label.equals(needle) || label.contains(needle) || needle.contains(label)) {
                        return row[0];
                    }
                }
            }
        } catch (Throwable ignored) {}
        return "";
    }

    static int tasteScore(Anime a, TasteProfile tp) {
        if (a == null || tp == null) return 0;
        int s = 0;
        if (a.genres != null && !a.genres.isEmpty()) {
            int gSum = 0;
            for (String g : a.genres) {
                gSum += tp.genreWeights.getOrDefault(norm(g), 0);
            }
            s += Math.max(-20, Math.min(48, gSum * 2));
        }
        String st = norm(a.studio);
        if (!st.isEmpty()) {
            s += Math.max(-10, Math.min(20, tp.studioWeights.getOrDefault(st, 0) * 2));
        }
        if (a.score > 0) s += (int) Math.round(a.score * 6.0);
        if (a.year >= 2022) s += 8;
        else if (a.year >= 2018) s += 4;
        String ck = TsuyuTheme.canonKey(a);
        if (tp.completedCanon.contains(ck)) s -= 90;
        else if (tp.watchedCanon.contains(ck)) s -= 45;
        if (tp.favoriteCanon.contains(ck)) s -= 12;
        return s;
    }

    private static int mixHash(String key, int salt) {
        int h = (key == null ? 0 : key.hashCode()) ^ (salt * 0x9e3779b9);
        h ^= (h >>> 16);
        h *= 0x85ebca6b;
        h ^= (h >>> 13);
        h *= 0xc2b2ae35;
        h ^= (h >>> 16);
        return h & 0x7fffffff;
    }

    static ArrayList<Anime> rankFeed(Collection<Anime> raw, int salt, boolean excludeWatched) {
        ArrayList<Anime> pool = new ArrayList<>();
        if (raw == null || raw.isEmpty()) return pool;
        TasteProfile tp = buildTasteProfile();
        List<Anime> clean = visible(raw);
        HashMap<String, Integer> baseScores = new HashMap<>(clean.size() * 2);
        HashMap<String, String> franchises = new HashMap<>(clean.size() * 2);
        HashMap<String, String> primaryGenre = new HashMap<>(clean.size() * 2);
        for (Anime a : clean) {
            String ck = TsuyuTheme.canonKey(a);
            if (excludeWatched && (tp.watchedCanon.contains(ck) || tp.completedCanon.contains(ck))) continue;
            int jitter = mixHash(ck, salt ^ baseSalt) % 34;
            int sc = tasteScore(a, tp) + jitter;
            baseScores.put(ck, sc);
            franchises.put(ck, TsuyuTheme.franchiseKey(a));
            primaryGenre.put(ck, (a.genres != null && !a.genres.isEmpty()) ? norm(a.genres.get(0)) : "");
            pool.add(a);
        }
        pool.sort((a, b) -> Integer.compare(
                baseScores.getOrDefault(TsuyuTheme.canonKey(b), 0),
                baseScores.getOrDefault(TsuyuTheme.canonKey(a), 0)
        ));
        ArrayList<Anime> result = new ArrayList<>(pool.size());
        HashMap<String, Integer> franchiseCounts = new HashMap<>();
        String lastGenre = "";
        int genreRun = 0;
        ArrayList<Anime> remaining = new ArrayList<>(pool);
        while (!remaining.isEmpty()) {
            int window = Math.min(remaining.size(), 12);
            int bestIdx = 0;
            int bestVal = Integer.MIN_VALUE;
            for (int i = 0; i < window; i++) {
                Anime cand = remaining.get(i);
                String ck = TsuyuTheme.canonKey(cand);
                String fk = franchises.get(ck);
                String pg = primaryGenre.get(ck);
                int val = baseScores.getOrDefault(ck, 0) - i * 3;
                int fc = (fk == null || fk.isEmpty()) ? 0 : franchiseCounts.getOrDefault(fk, 0);
                if (fc > 0) val -= 55 * fc;
                if (!lastGenre.isEmpty() && lastGenre.equals(pg) && genreRun >= 1) val -= 18 * genreRun;
                if (val > bestVal) {
                    bestVal = val;
                    bestIdx = i;
                }
            }
            Anime chosen = remaining.remove(bestIdx);
            result.add(chosen);
            String ck = TsuyuTheme.canonKey(chosen);
            String fk = franchises.get(ck);
            if (fk != null && !fk.isEmpty()) franchiseCounts.put(fk, franchiseCounts.getOrDefault(fk, 0) + 1);
            String pg = primaryGenre.get(ck);
            if (!lastGenre.isEmpty() && lastGenre.equals(pg)) genreRun++;
            else { lastGenre = pg == null ? "" : pg; genreRun = 1; }
        }
        return result;
    }

    static ArrayList<Anime> shelf(String kind,int max){
        SecureStore store=App.app().store;
        ArrayList<Anime> base=new ArrayList<>();
        base.addAll(App.app().api.seed());
        if(!"forYou".equals(kind)&&!"gems".equals(kind)){
            base.addAll(store.favorites());
            base.addAll(store.recent());
        }
        if("forYou".equals(kind)){
            ArrayList<Anime> ranked=rankFeed(base, 17, true);
            if(ranked.size()<Math.min(6, max)) ranked=rankFeed(base, 17, false);
            return limit(ranked, max);
        }
        ArrayList<Anime> out=new ArrayList<>();
        HashMap<String,Integer> scores=new HashMap<>();
        for(Anime a:visible(base)){
            String t=text(a);
            boolean ok=false;
            if("short".equals(kind))ok=a.episodes>0&&a.episodes<=13||a.type.toLowerCase(Locale.ROOT).contains("фильм");
            if("movies".equals(kind))ok=a.type.toLowerCase(Locale.ROOT).contains("фильм");
            if("ongoing".equals(kind))ok="ongoing".equals(a.status)||"anons".equals(a.status);
            if("classics".equals(kind))ok=a.year>0&&a.year<2015&&a.score>=7;
            if("gems".equals(kind))ok=a.score>=7.5&&!store.favorite(a);
            if("pinned".equals(kind))ok=store.pinned(a);
            if("rewatch".equals(kind))ok=store.rewatch(a)>0||"completed".equals(store.bucket(a));
            if("romance".equals(kind))ok=t.contains("роман");
            if("action".equals(kind))ok=t.contains("экшен")||t.contains("приключ");
            if("calm".equals(kind))ok=t.contains("повсед")||t.contains("комед")||t.contains("слайс");
            if(ok){out.add(a);scores.put(a.key(),score(a,kind));}
        }
        out.sort((a,b)->Integer.compare(scores.getOrDefault(b.key(),0),scores.getOrDefault(a.key(),0)));
        return limit(unique(out),max);
    }
    static ArrayList<Anime> similar(Anime source,int max){ArrayList<Anime> out=new ArrayList<>();if(source==null)return out;String srcCanon=TsuyuTheme.canonKey(source);String srcFran=TsuyuTheme.franchiseKey(source);HashMap<String,Integer> scores=new HashMap<>();for(Anime a:visible(App.app().api.seed())){if(a.key().equals(source.key())||srcCanon.equals(TsuyuTheme.canonKey(a)))continue;int s=simScore(source,a);if(srcFran.equals(TsuyuTheme.franchiseKey(a)))s-=4;if(s>0){out.add(a);scores.put(a.key(),s);}}out.sort((a,b)->Integer.compare(scores.getOrDefault(b.key(),0),scores.getOrDefault(a.key(),0)));return limit(unique(out),max);}
    static Anime surprise(){ArrayList<Anime> rows=shelf("forYou",50);if(rows.isEmpty())rows=visible(App.app().api.seed());if(rows.isEmpty())return null;return rows.get(new Random().nextInt(rows.size()));}
    static String dashboard(){JSONObject s=App.app().store.stats();long minutes=Math.max(0,s.optLong("seconds")/60);String time=minutes>=60?minutes/60+" ч "+minutes%60+" мин":minutes+" мин";return "В коллекции: "+s.optInt("favorites")+" · в плане: "+s.optInt("queue")+"\nИстория: "+s.optInt("titles")+" тайтлов · "+s.optInt("episodes")+" серий · "+time;}
    static String chip(Anime a){SecureStore s=App.app().store;if(s.pinned(a))return "Закреплено";int r=s.rating(a);if(r>0)return "Ваша оценка "+r+"/10";if(s.rewatch(a)>0)return "Пересмотр · "+s.rewatch(a);JSONObject h=s.progress(a);if(h.length()>0)return "Продолжить · серия "+Ui.number(h.optDouble("episode",1));if(s.favorite(a))return "В коллекции";if("ongoing".equals(a.status)){int n=a.aired();return n>0?"Онгоинг "+n+" серия":"Онгоинг";}String e=a.episodesLine();if(!e.isEmpty())return e;if(a.score>0)return "★ "+String.format(java.util.Locale.US,"%.1f",a.score);return "";}

    static ArrayList<Anime> newEpisodes(int max){SecureStore store=App.app().store;ArrayList<Anime> raw=new ArrayList<>();for(Anime a:store.favorites()){if(!visible(a))continue;JSONObject h=store.progress(a);double seen=h.optDouble("episode",0);int aired=a.aired();if(aired<=0)aired=a.episodes;boolean hasNew=seen>0&&aired>seen+0.001;if(!hasNew&&"watching".equals(store.bucket(a))&&a.ongoing())hasNew=true;if(hasNew)raw.add(a);}ArrayList<Anime> out=new ArrayList<>(TsuyuTheme.uniqueAnime(raw));out.sort((a,b)->Integer.compare(newEpisodeScore(b),newEpisodeScore(a)));return limit(out,max);}
    private static int newEpisodeScore(Anime a){JSONObject h=App.app().store.progress(a);int aired=Math.max(a.aired(),a.episodes);int unseen=(int)Math.max(0,Math.ceil(aired-h.optDouble("episode",0)));int score=unseen*20;if(a.ongoing())score+=35;if(App.app().store.pinned(a))score+=25;if(h.length()>0)score+=15;score+=Math.min(20,(int)Math.round(a.score));return score;}

    static String personalLine(Anime a){SecureStore s=App.app().store;ArrayList<String> rows=new ArrayList<>();int r=s.rating(a);if(r>0)rows.add("оценка "+r+"/10");String tags=s.tags(a);if(!tags.isEmpty())rows.add(tags);int rw=s.rewatch(a);if(rw>0)rows.add("пересмотров: "+rw);return rows.isEmpty()?"":String.join(" · ",rows);}

    static ArrayList<Anime> priorities(int max){ArrayList<Anime> raw=new ArrayList<>();for(Anime a:App.app().store.watchQueue())if(visible(a))raw.add(a);for(Anime a:App.app().store.recent())if(visible(a))raw.add(a);for(Anime a:App.app().store.favorites())if(visible(a))raw.add(a);ArrayList<Anime> out=new ArrayList<>(TsuyuTheme.uniqueAnime(raw));out.sort((a,b)->Integer.compare(priorityScore(b),priorityScore(a)));return limit(out,max);}
    static ArrayList<Anime> marathon(int max){ArrayList<Anime> out=new ArrayList<>();for(Anime a:visible(App.app().store.watchQueue()))if(a.episodes==0||a.episodes<=24||App.app().store.progress(a).length()>0)out.add(a);out.addAll(shelf("short",40));out.sort((a,b)->Integer.compare(marathonScore(b),marathonScore(a)));return limit(unique(out),max);}
    static String tasteMap(){JSONObject s=App.app().store.stats();JSONArray gs=s.optJSONArray("genres");ArrayList<String> lines=new ArrayList<>();for(int i=0;gs!=null&&i<Math.min(5,gs.length());i++)lines.add((i+1)+". "+gs.optString(i));String mood=s.optInt("episodes")>=80?"уверенный марафон":s.optInt("favorites")>=8?"собранная коллекция":s.optInt("queue")>=3?"плановое настроение":"поиск вкуса";return "Профиль: "+mood+"\n"+(lines.isEmpty()?"Жанры появятся после просмотра, оценок и тегов":"Жанры:\n"+String.join("\n",lines));}
    static String[] libraryDoctor(){SecureStore store=App.app().store;JSONObject s=store.stats();ArrayList<String> rows=new ArrayList<>();int queue=s.optInt("queue"),hidden=s.optInt("hidden"),ratings=s.optInt("ratings"),pins=s.optInt("pins");rows.add("План просмотра — "+(queue==0?"можно добавить тайтлы, которые хотите посмотреть позже":"в плане "+queue+" тайтлов"));rows.add("Оценки — "+(ratings==0?"помогают точнее сортировать личные рекомендации":"оценено тайтлов: "+ratings));rows.add("Закрепления — "+(pins==0?"закрепите важное, чтобы оно было выше":"закреплено: "+pins));rows.add("Скрытые тайтлы — "+(hidden>0?String.valueOf(hidden):"нет"));int duplicates=duplicateCount();rows.add("Похожие карточки — "+(duplicates==0?"явных повторов не найдено":"найдено: "+duplicates));int stale=staleCount();rows.add("Долгие паузы — "+(stale==0?"активных пауз нет":"можно вернуться к "+stale+" тайтлам"));return rows.toArray(new String[0]);}
    static ArrayList<Anime> restartList(int max){ArrayList<Anime> out=new ArrayList<>();long edge=System.currentTimeMillis()-21L*24*60*60*1000;for(Anime a:App.app().store.recent()){JSONObject h=App.app().store.progress(a);if(h.optLong("updated")>0&&h.optLong("updated")<edge&&visible(a))out.add(a);}out.sort((a,b)->Long.compare(App.app().store.progress(a).optLong("updated"),App.app().store.progress(b).optLong("updated")));return limit(unique(out),max);}
    static ArrayList<Anime> watchOrder(Anime source){ArrayList<Anime> rows=new ArrayList<>();if(source==null)return rows;rows.add(source);rows.addAll(source.related);for(Anime a:similar(source,12))if(a.year>0&&source.year>0&&Math.abs(a.year-source.year)<=8)rows.add(a);ArrayList<Anime> out=unique(rows);out.sort((a,b)->{int y=Integer.compare(a.year==0?9999:a.year,b.year==0?9999:b.year);if(y!=0)return y;return YoruBrain.title(a).compareToIgnoreCase(YoruBrain.title(b));});return limit(out,24);}
    static String nextHint(Anime a){if(a==null)return "Откройте карточку и выберите просмотр";JSONObject h=App.app().store.progress(a);if(h.length()==0)return "Начать с первой серии";double ep=h.optDouble("episode",1);int time=h.optInt("time",0);String seen=a.episodes>0&&ep>=a.episodes?"финал отмечен":"продолжить серию "+Ui.number(ep);return seen+" · "+Ui.time(time);}
    private static int priorityScore(Anime a){SecureStore store=App.app().store;int s=score(a,"forYou");if(store.pinned(a))s+=120;if(store.watchQueue().contains(a))s+=60;JSONObject h=store.progress(a);if(h.length()>0)s+=40;if("watching".equals(store.bucket(a)))s+=35;if("ongoing".equals(a.status))s+=20;if(a.episodes>0&&a.episodes<=13)s+=12;return s;}
    private static int marathonScore(Anime a){int s=priorityScore(a);if(a.episodes>0)s+=Math.max(0,30-a.episodes);if(a.type.toLowerCase(Locale.ROOT).contains("фильм"))s+=35;return s;}
    private static int duplicateCount(){HashMap<String,Integer> seen=new HashMap<>();int dup=0;ArrayList<Anime> all=new ArrayList<>();all.addAll(App.app().store.favorites());all.addAll(App.app().store.recent());for(Anime a:all){String key=TsuyuTheme.canonKey(a);if(key.isEmpty())continue;int n=seen.getOrDefault(key,0)+1;seen.put(key,n);if(n==2)dup++;}return dup;}
    private static int staleCount(){long edge=System.currentTimeMillis()-21L*24*60*60*1000;int n=0;for(Anime a:App.app().store.recent()){JSONObject h=App.app().store.progress(a);if(h.optLong("updated")>0&&h.optLong("updated")<edge&&visible(a))n++;}return n;}
    private static int score(Anime a,String kind){int s=taste(a)*3+(int)Math.round(a.score*10);if(App.app().store.favorite(a))s+=30;if(App.app().store.pinned(a))s+=80;if("short".equals(kind)&&a.episodes>0)s+=Math.max(0,20-a.episodes);if("ongoing".equals(kind)&&"ongoing".equals(a.status))s+=50;return s;}
    private static JSONObject stats(){long now=System.currentTimeMillis();JSONObject s=cachedStats;if(s!=null&&now-cachedStatsAt<2500)return s;s=App.app().store.stats();cachedStats=s;cachedStatsAt=now;return s;}
    private static int taste(Anime a){JSONObject st=stats();JSONArray gs=st.optJSONArray("genres");int score=0;HashSet<String> have=genreSet(a);for(int i=0;gs!=null&&i<gs.length();i++)if(have.contains(norm(gs.optString(i))))score+=5-i;String tags=App.app().store.tags(a);if(!tags.isEmpty())score+=2;return score;}
    private static int simScore(Anime source,Anime a){int s=0;if(!source.studio.isEmpty()&&source.studio.equalsIgnoreCase(a.studio))s+=6;if(source.year>0&&Math.abs(source.year-a.year)<=2)s++;HashSet<String> have=genreSet(a);for(String g:source.genres)if(have.contains(norm(g)))s+=2;return s;}
    private static HashSet<String> genreSet(Anime a){HashSet<String> out=new HashSet<>();if(a!=null)for(String g:a.genres)out.add(norm(g));return out;}
    private static String norm(String s){return s==null?"":s.trim().toLowerCase(Locale.ROOT);}
    private static String text(Anime a){return (a.title+" "+a.original+" "+a.type+" "+a.status+" "+a.age+" "+a.studio+" "+String.join(" ",a.genres)).toLowerCase(Locale.ROOT);}
    private static ArrayList<Anime> unique(Collection<Anime> in){return new ArrayList<>(TsuyuTheme.uniqueAnime(in==null?null:new ArrayList<>(in)));}
    private static ArrayList<Anime> limit(ArrayList<Anime> rows,int max){if(rows.size()<=max)return rows;return new ArrayList<>(rows.subList(0,max));}
}
