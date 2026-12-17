package com.tsuyu.line;

import android.content.Context;
import android.net.Uri;
import android.text.Html;
import org.jsoup.Jsoup;
import org.jsoup.nodes.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;
import java.time.*;

public final class ApiRepository {
    private static final String CHROME=Src.u(169);
    private static final String ANIX_UA=Src.u(123);
    private static final String[] ANIX_BASES={Src.u(27),Src.u(32)};
    private static final String[] SHIKI_GRAPH={Src.u(74),Src.u(79),Src.u(76)};
    private static final String[] SHIKI_REST={Src.u(73),Src.u(77),Src.u(75)};
    private static final String ANILIST_GRAPH=Src.u(43);
    private static final String ANI_FIELDS = AniListApi.ANI_FIELDS;
    public static final LinkedHashMap<String,String> sourceNames=new LinkedHashMap<>();
    private static final String[] REAL_SOURCES={"yummy",Src.u(125),Src.u(128),Src.u(198),Src.u(135),Src.u(200),Src.u(129)};
    static {sourceNames.put("all","Tsuyu");sourceNames.put("yoru","Tsuyu");sourceNames.put("tsuyu","Tsuyu");sourceNames.put("yummy","Tsuyu");sourceNames.put(Src.u(125),"Tsuyu");sourceNames.put(Src.u(128),"Tsuyu");sourceNames.put(Src.u(198),"Tsuyu");sourceNames.put(Src.u(199),"Tsuyu");sourceNames.put(Src.u(135),"Tsuyu");sourceNames.put(Src.u(200),"Tsuyu");sourceNames.put(Src.u(127),"Tsuyu");sourceNames.put(Src.u(129),"Tsuyu");sourceNames.put(Src.u(203),"Tsuyu");sourceNames.put(Src.u(124),"Tsuyu");sourceNames.put(Src.u(202),"Tsuyu");sourceNames.put(Src.u(201),"Tsuyu");sourceNames.put(LiveActionCatalog.SOURCE,"Tsuyu");if(HentaiEngine.isHenta())sourceNames.put("henta","Tsuyu H");}
    private static final String VOICE_PAYLOAD = "KgUCLz4pYSoFAicCCRkCCkU/PWEqBQImCh4FH2EqBQIGDj0EGB9hKgUCOB8KGUtNSy8uLjthKQ4SBAUPUTgfHg8CBGEvGQ4KBksoChgfYSoFAiYODwIKYTgfHg8CBCkKBQ9hISomYTgjIjEqSzsZBAEOCB9hu8q66Lvauum707rpuuu64GEqBQI5AhgOYSoFAjgfChlhLy4uO2EqBQItAgcGYSoFAjsHChJhKgUCBg4PAgphKgYKEQIFDEsvHgkJAgUMYSoFAiYKHgUfSz8OCgZhKgUCJwIJGQIKSyQFBwIFDmEqBQIHAgkZAgphKgUCLx4JSyQFBwIFDmEqBQIvPilLJAUHAgUOYTgjIjEqYSEqJksoBx4JYSAKBRgKAmEqBQIhBBJhKgUCPh8EGwIKYSoFAjsHCgweDmEqBQImDg8CCkskBQcCBQ5hJQ4cOB8KHwIEBWEkBTwKHQ5hKBkeBQgDEhkEBwdhPAoACgUCBmElDh8NBwITYT89OAMEHBhhLQcKGRkEHEstAgcGGGEtGQ4ODx4JSzgfHg8CBGEqBQImCgofYSoFAgYOPQIJDhhhLx4JKAceCWE7DhkYBAUKUlJhOQ4KBQIGDg8CCmEmKEsuBR8OGR8KAgUGDgUfYVkTWWG7yrvJu8phu/G66Lvau9tcXGEoHgkKXFxhu8q66brou9+707vSu9a727rkS7v6u9u71rvfu9thKgUSHwMCBQxLLBkEHhthPAMCHw5LJg4PAgphu8q7+Ua7/7rou9q70LrnYbv0uuu71brvu9666rrqu9O71bvWu9u70Lrnu9a64LvSS7vfuui72rvQuuS73WG7/7rou9q70LvTuuu71bvZu9u71rvWuuC70mG797vWu9W72LvVu9i71bvQu9W66rrgu9Jhu/+72brouu672LvVu9C71brquuC70mG79bvfu9a71bvYu9W70LvVuuq64LvSYbvwuuW72rvTuum73rvQuue66rvRu9O70mG7y7rouuq66rvRu9O73ku66rrou9q66bvTuum667rgYbvIu9G667vbu9O71rrqu9G707veS7rquui72rrpu9O66brruuBhLgUMBwIYA0s4HglhJBkCDAIFCgdLQEs4HglhKgUCLQIHBks+KmEtCgU9BBM+KmEpCgYJBARLKgUCBg5hIgUKGQIkAAoGAmEsBwoYGEspHgIHDwIFDGG78bvVu9C71bvWuv265GEvBQIbGQQtAgcGYSMvGQ4RAApLOB8eDwIEYSoFAicCCRkCCkU/PUtASzgeCWEqBQIvPilLQEs4HglhKgUCJwoGDmEqBQImCh4FH0svHglhKgUCOwcKEksvHglhKgUCOQIYDksvHglhKgUCIQQSSy8eCWEqBQI+HwQbAgpLLx4JYSoFAi0CBwZLLx4JYTgjIjEqSy8eCWEhKiZLLx4JYSAKBRgKAksvHglhJQ4cOB8KHwIEBUsvHglhJAU8Ch0OSy8eCWEqBQI4DhkCCgcYYSoFAiYODwIKSy8eCWEqBQIGCh4FH0s+KmEqBgoFBAwKHAphKgYJDhlLOB8eDwIEYSoFEh8DAgUMSywZBB4bSy8eCWE4IyIxKks7GQQBDggfSzgeCWEqBQIpChEKYSoFAikEBAZhKgUCKAQYBgIIYSoFAi0KBgIHEmEqBQItCh8OYSoFAiwKBwoTEmEqBQInBBkPGGEqBQImCgwCCGEqBQImHhlhKgUCJQQdCmEqBQI7CgUPCmEqBQI9DhkYDmEqBQI8Ch0OSy8eCWEqBQIxBAUOYSoFAjEEBQphKgUCOB8KGUskBQcCBQ5hKgUCLx4JSygHChgYAggYYSoFAicCCRkCCksoBwoYGAIIGGEqBQItAgcGSygHChgYAggYYSoFAjsHChJLJAUHAgUOYbv3u9a71bvYu9W72LvVu9C71brquuC70ku73Lvbu9G727vfuuu71bvZuuC70mG7/7vZuui67rvYu9W70LvVuuq64LvSS7vcu9u70bvbu9+667vVu9m64LvSYbv7u9m66bvVuuu66rvRu9O70ku71Lveuuu73rvZu9W732G7yrrou9q66bvTuum667rg";
    private static String[] unpackVoicePrefs(boolean names) {
        try {
            byte[] raw = android.util.Base64.decode(VOICE_PAYLOAD, android.util.Base64.DEFAULT);
            for (int i = 0; i < raw.length; i++) raw[i] ^= 0x6B;
            String[] split = new String(raw, java.nio.charset.StandardCharsets.UTF_8).split("\n");
            String[] out = new String[split.length + 1];
            out[0] = names ? "Авто" : "";
            System.arraycopy(split, 0, out, 1, split.length);
            return out;
        } catch (Throwable ignored) {
            return new String[]{names ? "Авто" : ""};
        }
    }
    public static final String[] VOICE_PREF_VALUES=unpackVoicePrefs(false);
    public static final String[] VOICE_PREF_NAMES=unpackVoicePrefs(true);
    private static volatile ApiRepository defaultRepo;
    private static final Map<Integer,String> TRANSLATION_MAP=new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Anime> yummyCache = new ConcurrentHashMap<>();
    static {
        TRANSLATION_MAP.put(609, "AniDUB");
        TRANSLATION_MAP.put(610, "AniLibria");
        TRANSLATION_MAP.put(643, "Studio Band");
        TRANSLATION_MAP.put(767, "SHIZA Project");
        TRANSLATION_MAP.put(923, "AnimeVost");
        TRANSLATION_MAP.put(735, "2x2");
        TRANSLATION_MAP.put(879, "TVShows");
        TRANSLATION_MAP.put(933, "Amber");
        TRANSLATION_MAP.put(958, "AniRise");
        TRANSLATION_MAP.put(557, "JAM");
        TRANSLATION_MAP.put(827, "Persona99");
        TRANSLATION_MAP.put(718, "LostFilm");
        TRANSLATION_MAP.put(727, "Кубик в Кубе");
        TRANSLATION_MAP.put(1978, "Dream Cast");
        TRANSLATION_MAP.put(2023, "РуАниме / DEEP");
        TRANSLATION_MAP.put(3004, "Red Head Sound");
        TRANSLATION_MAP.put(2430, "AniBoom");
        TRANSLATION_MAP.put(2526, "AniFound");
        TRANSLATION_MAP.put(873, "AniPLague");
        TRANSLATION_MAP.put(1009, "AniStar");
        TRANSLATION_MAP.put(2540, "BrainDead Project");
        TRANSLATION_MAP.put(2228, "Freedub Studio");
        TRANSLATION_MAP.put(2295, "Shikoku Studio");
        TRANSLATION_MAP.put(1709, "Ушастая озвучка");
        TRANSLATION_MAP.put(2148, "Субтитры");
        TRANSLATION_MAP.put(3005, "DEEP (Субтитры)");
        TRANSLATION_MAP.put(2829, "RikuSempai (Субтитры)");
        TRANSLATION_MAP.put(869, "Субтитры");
    }
    public static String resolveTranslation(int tid){
        if(tid<=0)return "";
        if(TRANSLATION_MAP.size()<=30){
            if(defaultRepo!=null)defaultRepo.ensureBoot();
            else if(App.app()!=null&&App.app().api!=null)App.app().api.ensureBoot();
        }
        String name=TRANSLATION_MAP.get(tid);
        return name!=null?name:"";
    }
    public static void rememberTranslation(int tid,String name){
        if(tid>0&&name!=null&&!name.trim().isEmpty()){
            TRANSLATION_MAP.put(tid,name.trim());
        }
    }
    private static boolean routeLabel(String value){String v=value==null?"":value.toLowerCase(Locale.ROOT).trim();return v.equals("player")||v.equals("iframe")||v.equals("плеер")||v.equals("вариант")||v.equals("hls")||v.equals("dash")||v.equals("mp4")||v.equals("video");}
    public static String sourceVoice(String source){String s=source==null?"":source.toLowerCase(Locale.ROOT);if(s.contains("anilibria")||s.contains("aniliberty")||s.contains("cdnlibs")){String u=Src.u(259);return u.isEmpty()?"AniLibria.TV":u;}if(s.contains("animevost"))return "AnimeVost";if(s.contains("anidub"))return "AniDUB";if(s.contains("animedia"))return "AniMedia";if(s.contains("shiza"))return "SHIZA Project";if(s.contains("dreamcast"))return "Dream Cast";if(s.contains("studioband")||s.contains("studio band")||s.contains("студийная банда"))return "Studio Band";return "";}
    public static String voiceKey(String value){
        String v=value==null?"":value.toLowerCase(Locale.ROOT).replace('ё','е').trim();
        if(v.isEmpty()||v.equals("null")||v.equals("undefined"))return "";
        if(v.equals("прямой поток")||v.equals("direct")||v.equals("tsuyu direct")||v.equals("tsuyu")||v.equals("цую"))return "";
        if(v.equals("оригинал tsuyu")||v.equals("оригинал (прямой поток)")||v.equals("оригинал / tsuyu player")||v.equals("озвучка оригинал"))return "оригинал";
        boolean isSub=v.contains("субтит")||v.contains("subtitles")||v.contains("subtitle")||v.contains("sub ")||v.contains(" subs")||v.contains("сабы");
        if(isSub){
            if(v.contains("crunchyroll"))return "sub:crunchyroll";
            if(v.contains("anilibria")||v.contains("aniliberty")||v.contains("либри"))return "sub:anilibria";
            if(v.contains("shiza"))return "sub:shiza";
            if(v.contains("dream")&&v.contains("cast"))return "sub:dreamcast";
            if(v.contains("studioband")||v.contains("studio band")||v.contains("студийная банда"))return "sub:studio-band";
            if(v.contains("yummy")||v.contains("yani"))return "sub:yummy";
            if(v.contains("soviet")||v.contains("sr"))return "sub:sr";
            if(v.contains("english")||v.contains("eng"))return "sub:english";
            String plainSub=plainName(v.replaceAll("(?iu)\\b(субтитры|сабы|subtitles|subtitle|subs|sub)\\b","")).replaceAll("\\s+","");
            return plainSub.isEmpty()?"sub:generic":"sub:"+plainSub;
        }
        if(v.contains("&")||v.contains("+")||v.contains(" feat ")||v.contains(" и ")||v.contains(",")){
            String plain=plainName(v);
            return plain.isEmpty()?"":plain.replaceAll("\\s+","");
        }
        v=v.replace("анилибрия","anilibria").replace("анилиберт","aniliberty").replace("анимаунт","animaunt").replace("анимевост","animevost").replace("анимедиа","animedia");
        if(v.contains("anilibria")||v.contains("aniliberty")||v.contains("cdnlibs")){
            if(v.contains("classic"))return "anilibria-classic";
            if(v.contains("dub"))return "anilibria-dub";
            if(v.contains("hd")||v.contains("hiq"))return "anilibria-hd";
            return "anilibria";
        }
        if(v.contains("animaunt")||v.contains("ani maunt"))return "animaunt";
        if(v.contains("anirise")||v.contains("ani rise"))return "anirise";
        if(v.contains("anifilm")||v.contains("ani film"))return "anifilm";
        if(v.contains("aniplay")||v.contains("ani play"))return "aniplay";
        if(v.contains("anijoy")||v.contains("ani joy"))return "anijoy";
        if(v.contains("anibaza")||v.contains("ani baza"))return "anibaza";
        if(v.contains("anistar")||v.contains("ani star"))return "anistar";
        if(v.contains("amazing")&&v.contains("dubbing"))return "amazing-dubbing";
        if(v.contains("animevost")||v.contains("anime vost"))return "animevost";
        if(v.contains("newstation")||v.contains("new station"))return "newstation";
        if(v.contains("onwave")||v.contains("on wave"))return "onwave";
        if(v.contains("anistar")&&v.contains("deep"))return "anistar-deep";
        if(v.contains("beyond")&&v.contains("studio"))return "beyond-studio";
        if(v.contains("dream")&&v.contains("cast"))return "dreamcast";
        if(v.contains("anidub")||v.contains("ani dub"))return "anidub";
        if(v.contains("reanimedia"))return "reanimedia";
        if(v.contains("animedia")||v.contains("ani media"))return "animedia";
        if(v.contains("studioband")||v.contains("studio band")||v.contains("студийная банда"))return "studio-band";
        if(v.matches(".*\\bjam\\b.*"))return "jam";
        if(v.contains("kansai"))return "kansai";
        if(v.contains("crunchyroll"))return "crunchyroll";
        if(v.contains("wakanim"))return "wakanim";
        if(v.contains("netflix"))return "netflix";
        if(v.contains("shiza"))return "shiza";
        if(v.contains("flarrow"))return "flarrow-films";
        if(v.contains("red head sound")||v.contains("redheadsound"))return "red-head-sound";
        if(v.contains("persona99")||v.contains("персона99"))return "persona99";
        if(v.contains("tvshows")||v.contains("твшоуз"))return "tvshows";
        if(v.contains("lostfilm")||v.contains("лостфильм"))return "lostfilm";
        if(v.contains("кубик в кубе")||v.contains("kubik"))return "kubik-v-kube";
        if(v.contains("cyber cat")||v.contains("cybercat"))return "cyber-cat";
        if(v.contains("amber"))return "amber";
        if(v.contains("force media")||v.contains("forcemedia"))return "force-media";
        if(v.contains("alexfilm"))return "alexfilm";
        if(v.contains("hdrezka")||v.contains("rezka"))return "hdrezka";
        if(v.contains("deep")||v.contains("руаниме"))return "deep";
        if(v.contains("aniboom"))return "aniboom";
        if(v.equals("дубляж")||v.equals("dubbing")||v.equals("dub")||v.contains("профессиональный дубляж")||v.contains("русский дубляж")||v.contains("полный дубляж"))return "dubbing";
        Matcher numMatcher=Pattern.compile("(?iu)^(?:перевод|озвучка|translation|voice)?\\s*(\\d+)$").matcher(v);
        if(numMatcher.matches()){
            try{
                int tid=Integer.parseInt(numMatcher.group(1));
                String res=resolveTranslation(tid);
                if(!res.isEmpty())return voiceKey(res);
            }catch(Exception ignored){}
            return "озвучка";
        }
        if(routeLabel(v))return "";
        String plain=plainName(v);
        if(plain.isEmpty()||plain.equals("auto")||plain.equals("avto"))return "";
        return plain.replaceAll("\\s+","");
    }
    public static String voiceSaveKey(Anime.Variant v){if(v==null)return "";String t=voiceTitle(v.name.isEmpty()?v.label():v.name);if(!t.isEmpty()&&!"Дорожка без названия".equalsIgnoreCase(t)&&!"без дорожки".equalsIgnoreCase(t)&&!"без озвучки".equalsIgnoreCase(t)&&!t.equalsIgnoreCase("null")&&!t.equalsIgnoreCase("undefined")&&!t.toLowerCase(Locale.ROOT).contains("прямой поток")&&!t.equalsIgnoreCase("Tsuyu Direct"))return t;String p=v.player==null?"":v.player.trim();if(!p.isEmpty()&&!p.equalsIgnoreCase("null")&&!p.equalsIgnoreCase("undefined")&&!p.equalsIgnoreCase("Tsuyu")&&!p.equalsIgnoreCase("direct")){String pt=voiceTitle(p);if(!pt.isEmpty()&&!"Дорожка без названия".equalsIgnoreCase(pt)&&!"без дорожки".equalsIgnoreCase(pt)&&!"без озвучки".equalsIgnoreCase(pt)&&!pt.equalsIgnoreCase("null")&&!pt.equalsIgnoreCase("undefined"))return pt;return "src:"+SourceEngine.sourceId(p);}return "Оригинал";}
    public static String voiceTitle(String value){
        if(value==null)return "";
        String trimmed=value.trim();
        if(trimmed.isEmpty()||trimmed.equalsIgnoreCase("null")||trimmed.equalsIgnoreCase("undefined")||trimmed.equalsIgnoreCase("Tsuyu")||trimmed.equalsIgnoreCase("цую")||"Дорожка без названия".equalsIgnoreCase(trimmed)||"без дорожки".equalsIgnoreCase(trimmed)||"без озвучки".equalsIgnoreCase(trimmed))return "";
        if(trimmed.equalsIgnoreCase("Прямой поток")||trimmed.equalsIgnoreCase("direct")||trimmed.equalsIgnoreCase("Tsuyu Direct"))return "";
        if(trimmed.equalsIgnoreCase("Оригинал Tsuyu")||trimmed.equalsIgnoreCase("Оригинал (прямой поток)")||trimmed.equalsIgnoreCase("Оригинал / Tsuyu Player")||trimmed.equalsIgnoreCase("Озвучка Оригинал"))return "Оригинал";
        if(trimmed.startsWith("src:")){
            String sv=sourceVoice(trimmed.substring(4));
            return sv;
        }
        trimmed=trimmed.replaceAll("(?iu)[\\(\\[\\-:–—]*\\s*прямой\\s*поток\\s*[\\)\\]]*"," ").replaceAll("(?iu)\\btsuyu\\s*direct\\b"," ").replaceAll("(?iu)\\bnull\\b","").replaceAll("(?iu)\\bundefined\\b","").replaceAll("\\s+"," ").trim();
        if(trimmed.isEmpty()||trimmed.equalsIgnoreCase("null")||trimmed.equalsIgnoreCase("undefined")||trimmed.equalsIgnoreCase("Tsuyu")||trimmed.equalsIgnoreCase("цую"))return "";
        Matcher numMatcher=Pattern.compile("(?iu)^(?:перевод|озвучка|translation|voice)\\s*(\\d+)$").matcher(trimmed);
        if(numMatcher.matches()){
            try{
                int tid=Integer.parseInt(numMatcher.group(1));
                String res=resolveTranslation(tid);
                if(!res.isEmpty())return voiceTitle(res);
            }catch(Exception ignored){}
            return "Озвучка";
        }
        if(trimmed.matches("^\\d{1,6}$")){
            try{
                int tid=Integer.parseInt(trimmed);
                String res=resolveTranslation(tid);
                if(!res.isEmpty())return voiceTitle(res);
            }catch(Exception ignored){}
            return "Озвучка";
        }
        String cleaned=trimmed.replaceAll("(?iu)[\\s\\(\\[\\-:–—]+(?:перевод|translation)\\s*\\d+[\\s\\)\\]]*"," ").replaceAll("\\s+"," ").trim();
        if(!cleaned.isEmpty())trimmed=cleaned;
        String key=voiceKey(trimmed);
        if(key.startsWith("sub:")){
            String subRest=key.substring(4);
            if("crunchyroll".equals(subRest))return "Субтитры · Crunchyroll";
            if("anilibria".equals(subRest)){String u=Src.u(260);return u.isEmpty()?"Субтитры · AniLibria":u;}
            if("shiza".equals(subRest))return "Субтитры · SHIZA Project";
            if("dreamcast".equals(subRest))return "Субтитры · Dream Cast";
            if("studio-band".equals(subRest))return "Субтитры · StudioBand";
            if("yummy".equals(subRest))return "Субтитры · Yummy";
            if("sr".equals(subRest))return "Субтитры · SR";
            if("english".equals(subRest))return "Субтитры · English";
            if("generic".equals(subRest))return "Субтитры";
            String pretty=voiceTitle(subRest);
            return "Субтитры · "+(pretty.isEmpty()?subRest:pretty);
        }
        if(key.equals("anilibria-classic")){String u=Src.u(256);return u.isEmpty()?"AniLibria Classic":u;}
        if(key.equals("anilibria-dub")){String u=Src.u(257);return u.isEmpty()?"AniLibria Dub":u;}
        if(key.equals("anilibria-hd")){String u=Src.u(258);return u.isEmpty()?"AniLibria HD":u;}
        if(key.equals("anilibria")){String u=Src.u(259);return u.isEmpty()?"AniLibria.TV":u;}
        if(key.equals("animaunt"))return "AniMaunt";
        if(key.equals("anirise"))return "AniRise";
        if(key.equals("anifilm"))return "AniFilm";
        if(key.equals("aniplay"))return "AniPlay";
        if(key.equals("anijoy"))return "AniJoy";
        if(key.equals("anibaza"))return "AniBaza";
        if(key.equals("anistar"))return "AniStar";
        if(key.equals("cyber-cat"))return "Cyber Cat";
        if(key.equals("amber"))return "Amber Studio";
        if(key.equals("force-media"))return "Force Media";
        if(key.equals("alexfilm"))return "AlexFilm";
        if(key.equals("hdrezka"))return "HDRezka";
        if(key.equals("amazing-dubbing"))return "Amazing Dubbing";
        if(key.equals("animevost"))return "AnimeVost";
        if(key.equals("newstation"))return "NewStation";
        if(key.equals("onwave"))return "OnWave";
        if(key.equals("anistar-deep"))return "AniStar & DEEP";
        if(key.equals("beyond-studio"))return "Beyond:Studio";
        if(key.equals("dreamcast"))return "Dream Cast";
        if(key.equals("anidub"))return "AniDUB";
        if(key.equals("reanimedia"))return "Reanimedia";
        if(key.equals("animedia"))return "AniMedia";
        if(key.equals("studio-band"))return "StudioBand";
        if(key.equals("jam"))return "JAM";
        if(key.equals("kansai"))return "Kansai";
        if(key.equals("crunchyroll"))return "Crunchyroll";
        if(key.equals("wakanim"))return "Wakanim";
        if(key.equals("netflix"))return "Netflix";
        if(key.equals("shiza"))return "SHIZA Project";
        if(key.equals("flarrow-films"))return "Flarrow Films";
        if(key.equals("red-head-sound"))return "Red Head Sound";
        if(key.equals("persona99"))return "Persona99";
        if(key.equals("tvshows"))return "TVShows";
        if(key.equals("lostfilm"))return "LostFilm";
        if(key.equals("kubik-v-kube"))return "Кубик в Кубе";
        if(key.equals("deep")||key.equals("ruanime"))return "РуАниме / DEEP";
        if(key.equals("aniboom"))return "AniBoom";
        if(key.equals("dubbing"))return "Дубляж";
        String label=cleanLabel(trimmed);
        if(label.isEmpty()||label.equalsIgnoreCase("null")||label.equalsIgnoreCase("undefined")||label.equalsIgnoreCase("Tsuyu")||label.equalsIgnoreCase("цую"))return "";
        if(label.equalsIgnoreCase("Оригинал"))return "Оригинал";
        if(label.equalsIgnoreCase("Дубляж"))return "Дубляж";
        if(label.equalsIgnoreCase("Озвучка"))return "Озвучка";
        if(label.equalsIgnoreCase("Перевод"))return "Озвучка";
        if(label.equalsIgnoreCase("Многоголосый"))return "Многоголосый закадровый";
        if(label.equalsIgnoreCase("Двухголосый"))return "Двухголосый закадровый";
        if(label.equalsIgnoreCase("Одноголосый"))return "Одноголосый закадровый";
        if(routeLabel(label))return "";
        String rx=Src.u(120);
        String sanitized=(rx.isEmpty()?label:label.replaceAll(rx,"")).replaceAll("^[\\s\\-:–—]+|[\\s\\-:–—]+$", "").replaceAll("\\s+"," ").trim();
        Matcher sm=Pattern.compile("(?iu)^(?:перевод|озвучка|translation|voice)?\\s*(\\d+)$").matcher(sanitized);
        if(sm.matches()){
            try{
                int tid=Integer.parseInt(sm.group(1));
                String res=resolveTranslation(tid);
                if(!res.isEmpty())return voiceTitle(res);
            }catch(Exception ignored){}
            return "Озвучка";
        }
        if(sanitized.equalsIgnoreCase("Перевод"))return "Озвучка";
        if(sanitized.equalsIgnoreCase("null")||sanitized.equalsIgnoreCase("undefined")||sanitized.equalsIgnoreCase("Tsuyu")||sanitized.equalsIgnoreCase("цую"))return "";
        return sanitized.isEmpty()?label:sanitized;
    }
    public static boolean voiceMatches(String wanted,String actual){String w=voiceKey(wanted);if(w.isEmpty())return true;String a=voiceKey(actual);if(w.equals(a))return true;String wt=plainName(wanted),at=plainName(actual);return !wt.isEmpty()&&!at.isEmpty()&&!routeLabel(actual)&&(at.contains(wt)||wt.contains(at));}
    private static final ZoneId MSK_ZONE=ZoneId.of("Europe/Moscow");
    private static final String SH_FIELDS = ShikimoriApi.SH_FIELDS + " studios{name}";
    public static final String[][] SHIKI_GENRE_ROWS={{"" ,"Все жанры"},{"1","Экшен"},{"2","Приключения"},{"3","Машины"},{"4","Комедия"},{"5","Безумие"},{"6","Демоны"},{"7","Детектив"},{"8","Драма"},{"9","Этти"},{"10","Фэнтези"},{"11","Игры"},{"12","Хентай"},{"13","Историческое"},{"14","Ужасы"},{"15","Детское"},{"16","Магия"},{"17","Боевые искусства"},{"18","Меха"},{"19","Музыка"},{"20","Пародия"},{"21","Самураи"},{"22","Романтика"},{"23","Школа"},{"24","Фантастика"},{"25","Сёдзё"},{"26","Сёдзё-ай"},{"27","Сёнен"},{"28","Сёнен-ай"},{"29","Космос"},{"30","Спорт"},{"31","Супер сила"},{"32","Вампиры"},{"33","Яой"},{"34","Юри"},{"35","Гарем"},{"36","Повседневность"},{"37","Сверхъестественное"},{"38","Военное"},{"39","Полиция"},{"40","Психологическое"},{"41","Триллер"},{"42","Сэйнэн"},{"43","Дзёсей"},{"539","Эротика"},{"541","Работа"},{"543","Гурман"}};
    public static String shikiGenreId(String name){String n=name==null?"":name.trim().toLowerCase(Locale.ROOT);if(n.isEmpty())return "";for(String[] row:SHIKI_GENRE_ROWS)if(!row[0].isEmpty()&&row[1].toLowerCase(Locale.ROOT).equals(n))return row[0];for(String[] row:SHIKI_GENRE_ROWS)if(!row[0].isEmpty()&&(row[1].toLowerCase(Locale.ROOT).contains(n)||n.contains(row[1].toLowerCase(Locale.ROOT))))return row[0];return "";}
    private static final long DAY_MS=24L*60*60*1000;
    private final Context context;
    private final YoruShield shield;
    private final ArrayList<Anime> seed=new ArrayList<>();
    private final java.util.concurrent.ConcurrentHashMap<String,Long> counts=new java.util.concurrent.ConcurrentHashMap<>();
    private volatile boolean bootLoaded;
    private static final class YoruChoice {Anime.Variant variant;int quality;TreeMap<Integer,String> streams;YoruChoice(Anime.Variant v,int q,TreeMap<Integer,String> s){variant=v;quality=q;streams=new TreeMap<>(s);}}
    public static final class Filter {public String year="",genre="",type="",status="",sort="RATING_DESC",season="";}
    public static final class AiringItem {public Anime anime;public long time;public int episode;public String kind="",precision="",source="";}
    public static JSONArray airingJson(List<AiringItem> rows){JSONArray arr=new JSONArray();try{if(rows!=null)for(AiringItem item:rows){if(item==null||item.anime==null)continue;arr.put(new JSONObject().put("anime",item.anime.json()).put("time",item.time).put("episode",item.episode).put("kind",item.kind).put("precision",item.precision).put("source",item.source));}}catch(Exception ignored){}return arr;}
    public static ArrayList<AiringItem> airingFromJson(JSONArray arr){ArrayList<AiringItem> out=new ArrayList<>();try{for(int i=0;arr!=null&&i<arr.length()&&i<800;i++){JSONObject j=arr.optJSONObject(i);if(j==null)continue;AiringItem item=new AiringItem();item.anime=Anime.from(j.optJSONObject("anime"));item.time=j.optLong("time");item.episode=j.optInt("episode");item.kind=j.optString("kind");item.precision=j.optString("precision");item.source=j.optString("source");if(Anime.valid(item.anime)&&item.time>0)out.add(item);}}catch(Exception ignored){}return out;}
    public static int todayCount(List<AiringItem> rows){Calendar c=Calendar.getInstance(TimeZone.getTimeZone(MSK_ZONE.getId()));c.set(Calendar.HOUR_OF_DAY,0);c.set(Calendar.MINUTE,0);c.set(Calendar.SECOND,0);c.set(Calendar.MILLISECOND,0);long start=c.getTimeInMillis(),end=start+DAY_MS;int n=0;if(rows!=null)for(AiringItem item:rows)if(item!=null&&item.time>=start&&item.time<end)n++;return n;}
    public ApiRepository(Context c){context=c.getApplicationContext();shield=new YoruShield(context);defaultRepo=this;}
    private synchronized void ensureBoot(){if(bootLoaded)return;bootLoaded=true;try{byte[] raw=readBytes(context.getAssets().open(Src.u(181)),500*1024);if(raw!=null&&raw.length>0){JSONObject boot=new JSONObject(new String(raw,StandardCharsets.UTF_8));JSONArray rows=boot.optJSONArray("releases");for(int i=0;rows!=null&&i<rows.length();i++){Anime a=Anime.from(rows.getJSONObject(i));a.cached=true;if(a.poster!=null&&a.poster.startsWith("/"))a.poster=Src.u(14)+a.poster;if(a.id.equals("9542"))a.malId=52991;if(a.id.equals("9600"))a.malId=52299;if(a.id.equals("9555"))a.malId=54492;seed.add(a);}JSONObject tr=boot.optJSONObject("translations");if(tr!=null){Iterator<String> it=tr.keys();while(it.hasNext()){String k=it.next();try{int id=Integer.parseInt(k);String v=tr.optString(k,"").trim();if(id>0&&!v.isEmpty())TRANSLATION_MAP.put(id,v);}catch(Exception ignored){}}}}}catch(Exception ignored){}counts.put(Src.u(129),23896L);counts.put(Src.u(198),23818L);counts.put(Src.u(125),1955L);counts.put(Src.u(128),3566L);counts.put("yummy",10451L);}
    public long countOf(String source){ensureBoot();if("yoru".equals(source))return countOf("all");if("all".equals(source)){long sum=0;for(String s:REAL_SOURCES){Long n=counts.get(s);if(n!=null&&n>0)sum+=n;}return sum>0?sum:-1;}Long n=counts.get(source);return n==null?-1:n;}
    private static final long STREAM_CACHE_TTL_MS = 10L * 60L * 1000L;
    private static final long STREAM_FAIL_TTL_MS = 90L * 1000L;
    private static final long RESCUE_COOLDOWN_MS = 120L * 1000L;
    private static final class StreamCacheEntry {
        final TreeMap<Integer, String> streams;
        final long expiresAt;
        StreamCacheEntry(TreeMap<Integer, String> streams, long expiresAt) {
            this.streams = streams;
            this.expiresAt = expiresAt;
        }
    }
    private final LinkedHashMap<String, StreamCacheEntry> streamCache = new LinkedHashMap<>(64, 0.75f, true);
    private final ConcurrentHashMap<String, Long> failedStreamAt = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, CompletableFuture<TreeMap<Integer, String>>> inFlightStreams = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long> rescuedEpisodeAt = new ConcurrentHashMap<>();

    public void clearMemory(){synchronized(streamCache){streamCache.clear();}failedStreamAt.clear();rescuedEpisodeAt.clear();synchronized(playbackCacheLock){playbackCache.clear();}}
    public void invalidateStreams(String url){if(url==null||url.isEmpty())return;String key=embed(url);if(key.isEmpty())key=safeUrl(url);failedStreamAt.remove(url);if(!key.isEmpty())failedStreamAt.remove(key);synchronized(streamCache){streamCache.remove(url);if(!key.isEmpty())streamCache.remove(key);Iterator<Map.Entry<String,StreamCacheEntry>> it=streamCache.entrySet().iterator();while(it.hasNext()){StreamCacheEntry e=it.next().getValue();if(e!=null&&(e.streams.containsValue(url)||(!key.isEmpty()&&e.streams.containsValue(key))))it.remove();}}}
    public void clearFailedStreams(){failedStreamAt.clear();rescuedEpisodeAt.clear();}
    public TreeMap<Integer,String> peekCachedStreams(String input){if(input==null||input.isEmpty())return null;String key=embed(input);if(key.isEmpty())key=safeUrl(input);if(key.isEmpty())return null;long now=System.currentTimeMillis();synchronized(streamCache){StreamCacheEntry hit=streamCache.get(key);if(hit!=null&&now<hit.expiresAt&&!hit.streams.isEmpty()){return new TreeMap<>(hit.streams);}}return null;}
    public boolean isStreamRecentlyFailed(String input){if(input==null||input.isEmpty())return false;String key=embed(input);if(key.isEmpty())key=safeUrl(input);if(key.isEmpty())return false;Long at=failedStreamAt.get(key);if(at==null)return false;if(System.currentTimeMillis()-at>STREAM_FAIL_TTL_MS){failedStreamAt.remove(key,at);return false;}return true;}
    public JSONObject sourceDiagnostics(){JSONObject out=new JSONObject();int sc;synchronized(streamCache){sc=streamCache.size();}try{out.put("routes",App.app().store.sourceSnapshot());out.put("memoryCache",0);out.put("streamCache",sc);out.put("known",0);out.put("calendarToday",App.app().calendarTodayCount);PlaybackEngine.MetricsSnapshot pm=PlaybackEngine.lastMetrics();out.put("ttffMs",pm.ttffMs);out.put("rebufferCount",pm.rebufferCount);out.put("rebufferMs",pm.rebufferMs);out.put("resolveMs",pm.lastResolveMs);out.put("resolveHit",pm.lastResolveCacheHit);}catch(Exception ignored){}return out;}
    public List<Anime> seed(){ensureBoot();return new ArrayList<>(seed);}
    public Anime remember(Anime a){return a;}
    public Anime known(String key){return null;}
    public TreeMap<Integer,String> resolveStreams(String input)throws Exception{TaskQueue.check();String key=embed(input);if(key.isEmpty())key=safeUrl(input);if(key.isEmpty())throw new IOException("Просмотр не передал данные");TreeMap<Integer,String> cached=peekCachedStreams(key);if(cached!=null){PlaybackEngine.recordResolve(0L,true);return cached;}CompletableFuture<TreeMap<Integer,String>> mine=new CompletableFuture<>();CompletableFuture<TreeMap<Integer,String>> existing=inFlightStreams.putIfAbsent(key,mine);if(existing!=null){try{TreeMap<Integer,String> joined=existing.get(10,TimeUnit.SECONDS);return joined==null?new TreeMap<>():new TreeMap<>(joined);}catch(ExecutionException ee){Throwable c=ee.getCause();if(c instanceof Exception)throw (Exception)c;throw new IOException("Не удалось получить поток");}catch(TimeoutException te){throw new IOException("Превышено время ожидания потока");}catch(InterruptedException ie){Thread.currentThread().interrupt();throw new IOException("Загрузка отменена");}}try{long t0=System.currentTimeMillis();TreeMap<Integer,String> streams=VideoResolver.resolve(this,key);long elapsed=Math.max(0L,System.currentTimeMillis()-t0);PlaybackEngine.recordResolve(elapsed,false);TreeMap<Integer,String> copy=streams==null?new TreeMap<>():new TreeMap<>(streams);if(!copy.isEmpty()){failedStreamAt.remove(key);synchronized(streamCache){streamCache.put(key,new StreamCacheEntry(new TreeMap<>(copy),System.currentTimeMillis()+STREAM_CACHE_TTL_MS));while(streamCache.size()>96){Iterator<String> it=streamCache.keySet().iterator();if(!it.hasNext())break;it.next();it.remove();}}}else{failedStreamAt.put(key,System.currentTimeMillis());}mine.complete(new TreeMap<>(copy));return copy;}catch(Exception err){failedStreamAt.put(key,System.currentTimeMillis());mine.completeExceptionally(err);throw err;}catch(Throwable t){failedStreamAt.put(key,System.currentTimeMillis());IOException io=new IOException("Ошибка разбора потока");mine.completeExceptionally(io);throw io;}finally{inFlightStreams.remove(key,mine);}}
    static byte[] readBytes(InputStream in,int max)throws IOException{try(InputStream input=in;ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=input.read(b))!=-1){TaskQueue.check();if(out.size()+n>max)throw new IOException("Слишком большой ответ");out.write(b,0,n);}return out.toByteArray();}}
    static String readStream(InputStream in,int max)throws IOException{return new String(readBytes(in,max),StandardCharsets.UTF_8);}
    public static String safeUrl(String value){if(value==null||value.trim().isEmpty())return "";value=value.trim().replace(" ","%20").replace("\\/","/").replace("&amp;","&");if(value.startsWith("//"))value=Src.u(247)+value.substring(2);if(value.startsWith("/storage/"))value=Src.u(14)+value;else if(value.startsWith("/system/")||value.startsWith("/uploads/")||value.startsWith("/assets/"))value=Src.u(77)+value;else if(value.startsWith("/"))value=Src.u(77)+value;try{Uri u=Uri.parse(value);String h=u.getHost();if(h==null)return "";h=h.toLowerCase(Locale.ROOT);if("http".equals(u.getScheme())&&(h.equals(Src.u(108))||h.equals(Src.u(104))||h.equals(Src.u(106))))u=u.buildUpon().scheme("https").build();String scheme=u.getScheme();if(!("https".equals(scheme)||"http".equals(scheme))||u.getUserInfo()!=null||(!h.contains("."))||h.equals("localhost")||h.endsWith(".local")||h.matches("^(127|10|0|192\\.168|169\\.254)\\..*")||h.matches("^172\\.(1[6-9]|2[0-9]|3[01])\\..*"))return "";return u.toString();}catch(Exception e){return "";}}
    String request(String url,String method,String body,boolean form)throws Exception{return request(url,method,body,form,null);}
    String request(String url,String method,String body,boolean form,Map<String,String> headers)throws Exception{TaskQueue.check();if(YoruGuard.blocked())throw new IOException("Каталог не ответил");
        Exception last=null;ArrayList<String> attempts=shield.routes(url);for(String start:attempts){TaskQueue.check();try{String text=requestNetwork(start,method,body,form,headers);shield.ok(start);return text;}catch(Exception e){TaskQueue.check();last=e;shield.fail(start);}}
        if(last!=null)throw last;throw new IOException("Каталог не ответил");
    }
    private String requestNetwork(String url,String method,String body,boolean form,Map<String,String> headers)throws Exception{
        if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();if(safeUrl(url).isEmpty())throw new IOException("Недопустимый адрес");
        TaskQueue.check();
        try{return Net.text(url,method,body,form,headers,"application/json,text/html;q=0.9,*/*;q=0.6",CHROME,2200,3600,12*1024*1024);}
        catch(Net.HttpCode e){if(e.code==429)throw new IOException("Каталог временно занят Попробуйте позже");throw new IOException("Каталог сейчас недоступен Попробуйте другой вариант");}
    }
    // Tsuyu 1.23: терпеливый запрос ТОЛЬКО для резолва выбранного видео.
    // Сбор списков идёт быстрыми таймаутами (как раньше), а уже выбранный даб
    // дожимаем: длинные таймауты + один повтор при обрыве по времени.
    String requestPatient(String url,String method,String body,boolean form)throws Exception{return requestPatient(url,method,body,form,null);}
    String requestPatient(String url,String method,String body,boolean form,Map<String,String> headers)throws Exception{TaskQueue.check();if(YoruGuard.blocked())throw new IOException("Каталог не ответил");
        Exception last=null;ArrayList<String> attempts=shield.routes(url);for(String start:attempts){TaskQueue.check();try{String text=requestNetworkPatient(start,method,body,form,headers);shield.ok(start);return text;}catch(Exception e){TaskQueue.check();last=e;shield.fail(start);}}
        if(last!=null)throw last;throw new IOException("Каталог не ответил");
    }
    private String requestNetworkPatient(String url,String method,String body,boolean form,Map<String,String> headers)throws Exception{
        if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();if(safeUrl(url).isEmpty())throw new IOException("Недопустимый адрес");
        TaskQueue.check();
        Exception last=null;
        for(int attempt=0;attempt<2;attempt++){
            if(attempt>0)TaskQueue.check();
            try{return Net.text(url,method,body,form,headers,"application/json,text/html;q=0.9,*/*;q=0.6",CHROME,6000,12000,12*1024*1024);}
            catch(Net.HttpCode e){if(e.code==429)throw new IOException("Каталог временно занят Попробуйте позже");throw new IOException("Каталог сейчас недоступен Попробуйте другой вариант");}
            catch(InterruptedIOException e){throw e;}
            catch(IOException e){last=e;if(!isTimeoutError(e))throw e;}
        }
        if(last!=null)throw last;throw new IOException("Каталог не ответил");
    }
    private static boolean isTimeoutError(Exception e){if(e instanceof java.net.SocketTimeoutException)return true;String m=e==null?"":String.valueOf(e.getMessage()).toLowerCase(Locale.ROOT);return m.contains("timeout")||m.contains("timed out");}
    public void refreshProtection(boolean force){shield.refresh(force);prewarmDns();}
    public void prewarmDns(){
        try{
            ArrayList<String> hosts=new ArrayList<>();
            for(String u:SHIKI_GRAPH){String h=Uri.parse(u).getHost();if(h!=null&&!h.isEmpty()&&!hosts.contains(h))hosts.add(h);}
            for(String u:SHIKI_REST){String h=Uri.parse(u).getHost();if(h!=null&&!h.isEmpty()&&!hosts.contains(h))hosts.add(h);}
            for(String u:ANIX_BASES){String h=Uri.parse(u).getHost();if(h!=null&&!h.isEmpty()&&!hosts.contains(h))hosts.add(h);}
            String anilistHost=Uri.parse(ANILIST_GRAPH).getHost();
            if(anilistHost!=null&&!anilistHost.isEmpty()&&!hosts.contains(anilistHost))hosts.add(anilistHost);
            String[] moreUrls={
                Src.u(53),
                Src.u(16),
                Src.u(37),
                Src.u(33),
                Src.u(31),
                Src.u(26),
                Src.u(59)
            };
            for(String u:moreUrls){String h=Uri.parse(u).getHost();if(h!=null&&!h.isEmpty()&&!hosts.contains(h))hosts.add(h);}
            Net.FastDns.prewarm(hosts.toArray(new String[0]));
            Net.prewarmConnections(
                SHIKI_GRAPH[0],
                moreUrls[0],
                moreUrls[1],
                ANIX_BASES[0]
            );
            SourceResolver.prewarm(this);
        }catch(Exception ignored){}
    }
    String document(String u)throws Exception{return request(u,"GET",null,false);}
    String formPage(String u,String body)throws Exception{return request(u,"POST",body,true);}
    JSONObject get(String u)throws Exception{return new JSONObject(request(u,"GET",null,false));}
    private JSONObject postJson(String u,JSONObject j)throws Exception{return new JSONObject(request(u,"POST",j.toString(),false));}
    private JSONObject postForm(String u,String key,String value)throws Exception{return new JSONObject(request(u,"POST",enc(key)+"="+enc(value),true));}
    private static String enc(String s){try{return URLEncoder.encode(s,"UTF-8");}catch(Exception e){return "";}}
    public static String query(String base,Map<String,String> params){StringBuilder s=new StringBuilder(base);for(Map.Entry<String,String> e:params.entrySet()){if(e.getValue()==null||e.getValue().isEmpty())continue;s.append(s.indexOf("?")>=0?'&':'?').append(enc(e.getKey())).append('=').append(enc(e.getValue()));}return s.toString();}
    static LinkedHashMap<String,String> params(String...kv){LinkedHashMap<String,String> p=new LinkedHashMap<>();for(int i=0;i+1<kv.length;i+=2)p.put(kv[i],kv[i+1]);return p;}
    JSONObject shiki(String q)throws Exception{JSONObject body=new JSONObject().put("query",q);Exception last=null;for(String url:SHIKI_GRAPH){try{JSONObject j=new JSONObject(request(url,"POST",body.toString(),false));if(j.has("errors"))throw new IOException("Каталог не ответил на запрос");return j.getJSONObject("data");}catch(Exception e){last=e;}}if(last!=null)throw last;throw new IOException("Каталог не ответил на запрос");}
    String shikiRest(String path)throws Exception{Exception last=null;for(String base:SHIKI_REST){try{return request(base+path,"GET",null,false);}catch(Exception e){last=e;}}if(last!=null)throw last;throw new IOException(Src.u(262));}
    private JSONObject anilist(String q)throws Exception{JSONObject body=new JSONObject().put("query",q);Exception last=null;try{JSONObject j=new JSONObject(request(ANILIST_GRAPH,"POST",body.toString(),false));if(j.has("errors"))throw new IOException("AniList не ответил");return j.getJSONObject("data");}catch(Exception e){last=e;}if(last!=null)throw last;throw new IOException("AniList не ответил");}
    private Anime.Page anilistCatalog(String q,int page)throws Exception{Anime.Page out=new Anime.Page();out.page=page;out.note="AniList";String query="{Page(page:"+Math.max(1,page)+",perPage:12){media(search:"+JSONObject.quote(q==null?"":q)+",type:ANIME,sort:SEARCH){"+ANI_FIELDS+"}}}";JSONObject data=anilist(query);JSONObject pg=data==null?null:data.optJSONObject("Page");if(pg==null)return out;JSONArray list=pg.optJSONArray("media");for(int i=0;list!=null&&i<list.length();i++){JSONObject m=list.optJSONObject(i);if(m==null)continue;Anime item=anilistAnime(m);if(item!=null){item=remember(item);if(Anime.valid(item))out.items.add(item);}}JSONObject pi=pg.optJSONObject("pageInfo");out.total=pi==null?out.items.size():pi.optInt("total",out.items.size());out.more=pg.optBoolean("hasNextPage",false);return out;}
    private static boolean nativeFilters(String source){return source.equals("yoru")||source.equals(Src.u(129))||source.equals("yummy")||source.equals(Src.u(125));}
    private static boolean filterActive(Filter f){return f!=null&&(!f.year.isEmpty()||!f.genre.isEmpty()||!f.type.isEmpty()||!f.status.isEmpty()||!f.season.isEmpty()||!"RATING_DESC".equals(f.sort));}
    private static String shikiStatus(Filter f){String v=f==null?"":f.status;return v.equals("ongoing")?"ongoing":v.equals("released")?"released":v.equals("anons")?"anons":"";}
    private static String yummyStatus(Filter f){String v=f==null?"":f.status;return v.equals("ongoing")?"ongoing":v.equals("released")?"released":v.equals("anons")?"anons":"";}
    private static String libriaStatus(Filter f){String v=f==null?"":f.status;return v.equals("ongoing")?"IS_ONGOING":v.equals("released")?"IS_NOT_ONGOING":"";}
    private static String shikiSort(Filter f){String v=f==null?"":f.sort;return v.equals("YEAR_DESC")?"aired_on":v.equals("NAME")?"name":v.equals("POPULARITY")?"popularity":"ranked";}
    private static String shikiSort(Filter f,String q){
        if(q!=null&&!q.trim().isEmpty()){
            if(f==null||f.sort==null||f.sort.isEmpty()||"RATING_DESC".equals(f.sort))return "";
            if("YEAR_DESC".equals(f.sort))return "aired_on";
            if("NAME".equals(f.sort))return "name";
            if("POPULARITY".equals(f.sort))return "popularity";
            return "";
        }
        return shikiSort(f);
    }
    private static String libriaSort(Filter f){String v=f==null?"":f.sort;return v.equals("YEAR_DESC")?"YEAR_DESC":v.equals("NAME")?"NAME_ASC":v.equals("POPULARITY")?"RATING_DESC":"RATING_DESC";}

    public Anime.Page catalog(String source,String search,int page,Filter f)throws Exception{
        if(f==null)f=new Filter();if(source==null||source.isEmpty())source="all";if(HentaiEngine.isHenta())source="henta";if(!HentaiEngine.isHenta()&&!source.equals("all")&&!nativeFilters(source)&&filterActive(f)){Anime.Page smart=catalog(Src.u(129),search,page,f);smart.note="Умная подборка";return smart;}if(source.equals("all"))return allCatalog(search,page,f);if(source.equals("yoru")||source.equals("tsuyu"))return yoruCatalog(search,page,f);if(source.equals(Src.u(202)))return anixCatalog(search,page,f);if(source.equals(Src.u(135)))return new NativeSources(this).catalog(source,search,page);if(source.equals(Src.u(124)))return kodikCatalog(search,page,f);if(source.equals(Src.u(199)))return animelib4kCatalog(search,page,f);if(source.equals(Src.u(200)))return animetkaCatalog(search,page,f);if(source.equals(Src.u(127)))return anidubCatalog(search,page);if(source.equals("henta"))return new HentaiEngine(this).catalog(search,page,f);
        Anime.Page out=new Anime.Page();out.page=page;JSONArray rows;String q=search==null?"":search.trim();int limit=24;
        SearchEngine.ParsedQuery parsed=SearchEngine.parseQuery(q);
        String apiQuery=!parsed.clean.isEmpty()?parsed.clean:q;
        if(source.equals(Src.u(129))){
            String sortOrder=shikiSort(f,apiQuery);
            String args="limit:24,page:"+page+(sortOrder.isEmpty()?"":",order:"+sortOrder)+",censored:false";
            if(!apiQuery.isEmpty())args+=",search:"+JSONObject.quote(apiQuery);
            if(!f.year.isEmpty())args+=",season:"+JSONObject.quote((f.season.isEmpty()?"":f.season+"_")+f.year);
            else if(parsed.targetYear>0&&f.season.isEmpty())args+=",season:"+JSONObject.quote(String.valueOf(parsed.targetYear));
            if(!f.genre.isEmpty())args+=",genre:"+JSONObject.quote(f.genre);if(!f.type.isEmpty())args+=",kind:"+JSONObject.quote(f.type.toLowerCase(Locale.ROOT));String st=shikiStatus(f);if(!st.isEmpty())args+=",status:"+JSONObject.quote(st);
            rows=shiki(Src.u(249)+args+Src.u(250)+SH_FIELDS+Src.u(251)).optJSONArray("animes");for(int i=0;rows!=null&&i<rows.length();i++)out.items.add(remember(shikiAnime(rows.getJSONObject(i))));
            if(!q.isEmpty()){final String qMatch=q;out.items.sort((a,b)->Integer.compare(SearchEngine.matchScore(b,qMatch),SearchEngine.matchScore(a,qMatch)));}
            else if(f==null||f.sort==null||f.sort.isEmpty()||"YEAR_DESC".equals(f.sort)||"RATING_DESC".equals(f.sort)){out.items.sort((a,b)->Integer.compare(SearchEngine.matchScore(b,""),SearchEngine.matchScore(a,"")));}
            out.more=rows!=null&&rows.length()>0;
        }else if(source.equals(Src.u(128))){
            JSONObject data=q.isEmpty()?get(Src.u(29)+page):postForm(Src.u(31),"name",q);rows=data.optJSONArray("data");if(rows==null)rows=new JSONArray();if(q.isEmpty()){JSONObject st=data.optJSONObject("state");out.total=st==null?-1:st.optLong("count",-1);for(int i=0;i<rows.length();i++)out.items.add(remember(vostAnime(rows.getJSONObject(i))));out.more=out.total>page*24;}else{out.total=rows.length();for(int i=(page-1)*24;i<Math.min(rows.length(),page*24);i++)out.items.add(remember(vostAnime(rows.getJSONObject(i))));out.more=rows.length()>page*24;}
        }else if(source.equals("yummy")){
            Map<String,String> p=params("limit","24","offset",String.valueOf((page-1)*24),"q",q,"sort",f.sort.equals("YEAR_DESC")?"year":f.sort.equals("NAME")?"name":"rating","sort_forward",f.sort.equals("NAME")?"true":"false","genres",f.genre,"from_year",f.year,"to_year",f.year,"types",f.type.toLowerCase(Locale.ROOT),"status",yummyStatus(f));JSONObject data=get(query(Src.u(37),p));if(data.has("error"))throw new IOException("Каталог сейчас недоступен");rows=data.optJSONArray("response");for(int i=0;rows!=null&&i<rows.length();i++)out.items.add(remember(yummyAnime(rows.getJSONObject(i))));out.more=rows!=null&&rows.length()==24;
        }else if(source.equals(Src.u(198))){
            Map<String,String> p=params("page",String.valueOf(page),"q",q,"sort_by",f.sort.equals("FRESH_AT_DESC")?"last_episode_at":"rate_avg");String u=query(Src.u(33),p)+"&fields%5B%5D=rate&fields%5B%5D=rate_avg&fields%5B%5D=releaseDate";if(f.status.equals("ongoing"))u+="&status%5B%5D=1";else if(f.status.equals("released"))u+="&status%5B%5D=2";JSONObject data=get(u);rows=data.optJSONArray("data");for(int i=0;rows!=null&&i<rows.length();i++)out.items.add(remember(amAnime(rows.getJSONObject(i))));JSONObject links=data.optJSONObject("links");out.more=links!=null&&!links.isNull("next")&&!links.optString("next","").isEmpty();
        }else if(source.equals(Src.u(125))){
            Map<String,String> p=params("limit","24","page",String.valueOf(page),"f[search]",q,"f[sorting]",libriaSort(f),"f[genres]",f.genre,"f[types]",f.type,"f[years][from_year]",f.year,"f[years][to_year]",f.year,"f[publish_statuses]",libriaStatus(f));JSONObject data=get(query(Src.u(16),p));rows=data.optJSONArray("data");for(int i=0;rows!=null&&i<rows.length();i++)out.items.add(remember(libriaAnime(rows.getJSONObject(i))));JSONObject meta=data.optJSONObject("meta"),pg=meta==null?null:meta.optJSONObject("pagination");if(pg!=null){out.total=pg.optLong("total",-1);out.more=page<pg.optInt("total_pages");}
        }else throw new IOException("Неизвестный каталог");
        if(out.total>=0&&q.isEmpty()&&f.genre.isEmpty()&&f.year.isEmpty()&&f.type.isEmpty()&&f.status.isEmpty())counts.put(source,out.total);return out;
    }


    private Anime.Page allCatalog(String search,int page,Filter f)throws Exception{if(HentaiEngine.isHenta())return new HentaiEngine(this).catalog(search,page,f);if(filterActive(f)){Anime.Page smart=catalog(Src.u(129),search,page,f);smart.note="Умная подборка";return smart;}Anime.Page out=new Anime.Page();out.page=page;LinkedHashMap<String,Anime> items=new LinkedHashMap<>();boolean more=false;int ok=0;boolean withAni=search!=null&&!search.trim().isEmpty();boolean isMobile=false;try{App app=App.app();if(app!=null&&app.traffic!=null)isMobile=app.traffic.mobile()||app.traffic.metered();}catch(Exception ignored){}ExecutorService pool=Executors.newFixedThreadPool(Math.max(2,Math.min(isMobile?3:5,REAL_SOURCES.length+1)));CompletionService<Anime.Page> done=new ExecutorCompletionService<>(pool);for(String source:REAL_SOURCES){final String src=source;done.submit(()->catalog(src,search,page,f));}if(withAni)done.submit(()->anilistCatalog(search.trim(),page));int tasks=REAL_SOURCES.length+(withAni?1:0);long deadline=System.currentTimeMillis()+((search==null||search.trim().isEmpty())?3600:5200);try{for(int i=0;i<tasks;i++){long left=deadline-System.currentTimeMillis();if(left<=0)break;Future<Anime.Page> future=done.poll(left,TimeUnit.MILLISECONDS);if(future==null)break;try{Anime.Page p=future.get();ok++;more|=p.more;for(Anime a:p.items)items.put(a.key(),a);if(items.size()>=24&&(isMobile?ok>=1:ok>=2))break;}catch(Exception ignored){}}}finally{pool.shutdownNow();}out.items.addAll(SourceEngine.mergeCatalog(items.values(),24));if(search!=null&&!search.trim().isEmpty()){final String qMatch=search.trim();out.items.sort((a,b)->Integer.compare(SearchEngine.matchScore(b,qMatch),SearchEngine.matchScore(a,qMatch)));}out.more=more;if((search==null||search.trim().isEmpty())&&countOf("all")>0)out.total=countOf("all");if(out.items.isEmpty()&&ok==0)throw new IOException("Tsuyu сейчас не получил подборку");return out;}
    public Anime quickDetails(Anime base)throws Exception{if(!Anime.valid(base))return base;YoruCache db=App.app()==null?null:App.app().cache;Anime cached=db==null?null:db.detail(base,18*60*60*1000L);if(Anime.valid(cached)&&!cached.description.isEmpty()){SourceEngine.absorb(base,cached);return remember(cached);}if(LiveActionCatalog.isSource(base)){Anime live=LiveActionCatalog.details(this,base,false);if(db!=null)db.detail(live);return remember(live);}if(base.source.equals("henta")){ try{return remember(new HentaiEngine(this).quickDetails(base));}catch(Exception e){return remember(base);}}Anime result=null;if(base.source.equals(Src.u(129))){int id=base.malId>0?base.malId:parseInt(base.id);if(id>0)result=shikiQuick(id,base.source);}else if(base.source.equals("yoru") || base.source.equals("tsuyu")){int id=base.malId>0?base.malId:0;if(id>0){Anime meta=shikiQuick(id,"yoru");Anime a=yoruShell(meta);fillYoruMeta(a,meta);result=a;}else try{Anime y=findYummy(base);if(Anime.valid(y)){Anime a=yoruShell(y);fillYoruMeta(a,y);result=a;}}catch(Exception ignored){}}else if(base.source.equals("yummy")){JSONObject d=get(Src.u(38)+enc(base.id)).optJSONObject("response");result=d==null?base:yummyAnime(d);}else if(base.source.equals("animelib")){String slug=base.alias.isEmpty()?base.id:base.alias;result=amAnime(animelibDetail(slug,base).getJSONObject("data"));}else if(base.source.equals(Src.u(125)))result=libriaAnime(get(Src.u(17)+enc(base.id)));else if(base.source.equals("henta"))result=new HentaiEngine(this).quickDetails(base);else result=details(base,false);if(!Anime.valid(result))result=base;if(result.year==0)result.year=base.year;if(result.description.isEmpty())result.description=base.description;if(result.description.isEmpty())ensureDescription(result);if(result.poster.isEmpty())result.poster=base.poster;if(db!=null)db.detail(result);return remember(result);}
    public void prefetchQuickDetails(Collection<Anime> rows,int max){if(rows==null)return;App app=App.app();if(app!=null&&app.traffic!=null&&(app.traffic.mobile()||app.traffic.metered()))return;Net.bg(true);try{int n=0;for(Anime a:rows){if(!Anime.valid(a))continue;if(++n>max)break;try{quickDetails(a);}catch(Exception ignored){}}}finally{Net.bg(false);}}
    public void prefetchEpisodeList(Anime a){if(!Anime.valid(a))return;App app=App.app();if(app==null||app.cache==null||app.discovery==null||app.savingMobile())return;if(app.traffic!=null&&(app.traffic.mobile()||app.traffic.metered()))return;app.discovery.execute(()->Net.runBg(()->{try{Anime cached=app.cache.detail(a,14*24*60*60*1000L);if(cached!=null&&!cached.episodeList.isEmpty()&&playableEpisodes(cached)>0)return;Anime target=a;if(Src.u(129).equals(a.source))target=yoruShell(a);playback(target,"yoru");}catch(Exception ignored){}}));}
    public void prefetchEpisodes(Collection<Anime> rows,int max){if(rows==null)return;App app=App.app();if(app!=null&&app.traffic!=null&&(app.traffic.mobile()||app.traffic.metered()))return;int n=0;for(Anime a:rows){if(!Anime.valid(a))continue;if(++n>max)break;prefetchEpisodeList(a);}}
    public int airedEpisodes(Anime a)throws Exception{int mal=malIdOf(a);if(mal<=0)throw new IOException("Нет id");JSONArray rows=shiki(Src.u(206)+"\""+mal+Src.u(252)).optJSONArray("animes");if(rows==null||rows.length()==0)throw new IOException("Аниме не найдено");JSONObject j=rows.getJSONObject(0);int episodes=j.optInt("episodes"),aired=j.optInt("episodesAired",0);String status=j.optString("status","");if(aired<=0&&episodes>0&&(status.equals("released")||status.equals("finished")||status.equals("complete")))aired=episodes;return aired;}
    private static int malIdOf(Anime a){if(a==null)return 0;return a.malId>0?a.malId:(Src.u(129).equals(a.source)?parseInt(a.id):0);}
    public HashMap<Long,String> episodeShots(Anime a){
        HashMap<Long,String> out=new HashMap<>();
        int mal=malIdOf(a);
        YoruCache db=App.app()==null?null:App.app().cache;
        int epCount=a!=null?Math.max(a.episodes,a.episodeList.size()):0;
        if(mal>0&&db!=null)try{
            JSONArray cached=db.shots(mal,21*DAY_MS);
            for(int i=0;i<cached.length();i++){
                JSONObject row=cached.optJSONObject(i);
                if(row==null)continue;
                double n=row.optDouble("n",-1);
                String u=safeUrl(row.optString("u",""));
                if(n>0&&!u.isEmpty()){Long key=Math.round(n);if(!out.containsKey(key))out.put(key,u);}
            }
            if(!out.isEmpty()&&(epCount<=0||out.size()>=epCount))return out;
        }catch(Exception ignored){}
        if(a!=null&&!a.episodeList.isEmpty()){
            for(Anime.Episode ep:a.episodeList){
                if(ep!=null&&ep.isPlayable()&&ep.poster!=null&&!ep.poster.isEmpty()&&!ep.poster.equals(a.poster)){
                    Long key=Math.round(ep.number);
                    if(key>0&&!out.containsKey(key))out.put(key,safeUrl(ep.poster));
                }
            }
            if(!out.isEmpty()&&(epCount<=0||out.size()>=epCount)){
                if(mal>0&&db!=null){
                    JSONArray store=new JSONArray();
                    for(Map.Entry<Long,String> en:out.entrySet()){
                        try{store.put(new JSONObject().put("n",en.getKey()).put("u",en.getValue()));}catch(Exception ignored){}
                    }
                    if(store.length()>0)db.shots(mal,store);
                }
                return out;
            }
        }
        if(mal>0||(a!=null&&a.anilistId>0)){
            try{
                HashMap<Long,String> ani=AniListApi.episodeThumbnails(mal,a!=null?a.anilistId:0,this);
                if(ani!=null&&!ani.isEmpty()){
                    for(Map.Entry<Long,String> en:ani.entrySet()){
                        if(!out.containsKey(en.getKey()))out.put(en.getKey(),en.getValue());
                    }
                }
            }catch(Exception ignored){}
        }
        if(a!=null&&mal>0){
            try{
                ArrayList<String> shots=screenshotsOf(a);
                if(shots!=null&&!shots.isEmpty()){
                    int count=epCount>0?epCount:shots.size();
                    for(int i=0;i<count;i++){
                        Long key=(long)(i+1);
                        if(!out.containsKey(key)){
                            String u=safeUrl(shots.get(i%shots.size()));
                            if(!u.isEmpty())out.put(key,u);
                        }
                    }
                }
            }catch(Exception ignored){}
        }
        if(mal>0&&db!=null&&!out.isEmpty()){
            JSONArray store=new JSONArray();
            for(Map.Entry<Long,String> en:out.entrySet()){
                try{store.put(new JSONObject().put("n",en.getKey()).put("u",en.getValue()));}catch(Exception ignored){}
            }
            if(store.length()>0)db.shots(mal,store);
        }
        return out;
    }
    public void fillEpisodePosters(Anime anime,Runnable done){if(anime==null)return;App app=App.app();app.discovery.execute(()->{try{HashMap<Long,String> shots=episodeShots(anime);if(!shots.isEmpty())for(Anime.Episode e:anime.episodeList){if(e==null||!e.isPlayable())continue;if(!e.poster.isEmpty()&&!e.poster.equals(anime.poster))continue;String url=shots.get(Math.round(e.number));if(url!=null&&!url.isEmpty())e.poster=url;}}catch(Exception ignored){}finally{if(done!=null)app.main.post(done);}});}
    public void refreshFranchise(Anime base,Runnable done){if(base==null)return;App app=App.app();app.discovery.execute(()->{try{enrichRelated(base);}catch(Exception ignored){}finally{if(done!=null)app.main.post(done);}});}
    private Anime shikiQuick(int id,String source)throws Exception{return ShikimoriApi.shikiQuick(id,source,this);}
    public Anime details(Anime base,boolean episodes)throws Exception{
        if(LiveActionCatalog.isSource(base)){
            Anime live=LiveActionCatalog.details(this,base,episodes);
            App app=App.app();
            if(episodes&&app!=null&&app.cache!=null)app.cache.detail(live);
            return remember(live);
        }
        if(base.source.equals("henta"))return new HentaiEngine(this).details(base,episodes);
        if(base.source.equals(Src.u(135)))return new NativeSources(this).details(base,episodes);
        Anime a;String id=base.id;
        if("yoru".equals(base.source) || "tsuyu".equals(base.source)){a=yoruDetails(base,episodes);}
        else if(Src.u(202).equals(base.source)){a=anixDetails(base,episodes);}
        else if(Src.u(129).equals(base.source)){JSONArray rows=shiki(Src.u(206)+JSONObject.quote(id)+",limit:1){"+SH_FIELDS+" descriptionHtml related{relationKind anime{"+SH_FIELDS+"}}}").optJSONArray("animes");if(rows==null||rows.length()==0)throw new IOException("Аниме не найдено");JSONObject j=rows.getJSONObject(0);a=shikiAnime(j);String dHtml=j.optString("descriptionHtml",j.optString("description",""));if((dHtml.isEmpty()||dHtml.equals("null"))&&a.malId>0){try{JSONObject rest=new JSONObject(shikiRest(Src.u(151)+a.malId));dHtml=rest.optString("description_html",rest.optString("description",""));}catch(Exception ignored){}}a.description=plain(dHtml);if(a.description.isEmpty())ensureDescription(a);JSONArray rel=j.optJSONArray("related");for(int i=0;rel!=null&&i<rel.length();i++){JSONObject r=rel.getJSONObject(i).optJSONObject("anime");if(r!=null)a.related.add(remember(shikiAnime(r)));}if(episodes){try{Anime y=yoruShell(a);Anime full=details(y,true);if(full!=null&&!full.episodeList.isEmpty()){a.episodeList.addAll(full.episodeList);a.episodes=Math.max(a.episodes,full.episodes);a.episodesAired=Math.max(a.episodesAired,full.episodesAired);}}catch(Exception ignored){}}}
        else if(Src.u(128).equals(base.source)){JSONArray rows=postForm(Src.u(28),"id",id).optJSONArray("data");if(rows==null||rows.length()==0)throw new IOException("Аниме не найдено");a=vostAnime(rows.getJSONObject(0));if(episodes){JSONArray list=new JSONArray(request(Src.u(30),"POST","id="+enc(id),true));for(int i=0;i<list.length();i++){JSONObject e=list.getJSONObject(i);Anime.Episode ep=new Anime.Episode();ep.id=id+"-"+i;ep.name=e.optString("name","");ep.number=numberIn(ep.name,i+1);putStream(ep,480,e.optString("std"));putStream(ep,720,e.optString("hd"));a.episodeList.add(ep);}a.episodesAired=Math.max(a.episodesAired,a.episodeList.size());a.episodes=Math.max(a.episodes,a.episodeList.size());}}
        else if("yummy".equals(base.source)){JSONObject d=get(Src.u(38)+enc(id)).optJSONObject("response");if(d==null)throw new IOException("Tsuyu не открыл карточку");a=yummyAnime(d);if(episodes){a.episodeList.addAll(YummyParser.episodes(id));a.episodesAired=Math.max(a.episodesAired,playableEpisodes(a));a.episodes=Math.max(a.episodes,a.episodeList.size());}}
        else if(Src.u(127).equals(base.source)){a=anidubDetails(base,episodes);}
        else if(Src.u(198).equals(base.source)){String slug=base.alias.isEmpty()?id:base.alias;JSONObject d=animelibDetail(slug,base).getJSONObject("data");a=amAnime(d);if(episodes){JSONArray rows=get(Src.u(36)+enc(a.alias)).optJSONArray("data");for(int i=0;rows!=null&&i<rows.length();i++){JSONObject e=rows.getJSONObject(i);double n=e.optDouble("number",-1);if(n<0||!Double.isFinite(n))continue;Anime.Episode ep=new Anime.Episode();ep.id=e.optString("id");ep.number=n;ep.name=e.optString("name","");ep.poster=bestImage(e);ep.lazy=Src.u(198);a.episodeList.add(ep);}a.episodeList.sort(Comparator.comparingDouble(e->e.number));a.episodesAired=Math.max(a.episodesAired,a.episodeList.size());a.episodes=Math.max(a.episodes,a.episodeList.size());}}
        else if(Src.u(199).equals(base.source)){Anime copy=Anime.from(base.json());copy.source=Src.u(198);a=details(copy,episodes);a.source=Src.u(199);}
        else if(Src.u(125).equals(base.source)){a=libriaAnime(get(Src.u(17)+enc(id)));}
        else if(Src.u(200).equals(base.source)){a=animetkaDetails(base,episodes);}
        else if(Src.u(201).equals(base.source)){a=hanimeDetails(base,episodes);}
        else if(Src.u(124).equals(base.source)){a=kodikDetails(base,episodes);}
        else throw new IOException("Неизвестный каталог");
        if(a.year==0)a.year=base.year;if(a.malId==0)a.malId=base.malId;if(a.anilistId==0)a.anilistId=base.anilistId;if(a.kpId==0)a.kpId=base.kpId;if(a.description.isEmpty())a.description=base.description;if(a.poster.isEmpty())a.poster=base.poster;if(a.trailerUrl.isEmpty())a.trailerUrl=base.trailerUrl;if(a.episodesAired<=0)a.episodesAired=base.episodesAired;if(a.nextEpisodeAt.isEmpty())a.nextEpisodeAt=base.nextEpisodeAt;if(a.episodes<=0)a.episodes=base.episodes;for(String shot:base.screenshots)if(!shot.isEmpty()&&!a.screenshots.contains(shot)&&a.screenshots.size()<12)a.screenshots.add(shot);
        YoruCache db=App.app()==null?null:App.app().cache;
        boolean fullMeta=base.source.equals("yoru")||base.source.equals("tsuyu")||!episodes||a.description.isEmpty();
        if(fullMeta){
            if(episodes){
                final Anime snap=a;
                ENRICH.execute(()->{try{runEnrich(snap);}catch(Exception ignored){}});
            }else{
                runEnrich(a);
            }
        }
        if(episodes)appendFutureEpisodes(a);applyEpisodeVisuals(a);if(db!=null&&episodes)db.detail(a);return remember(a);
    }
    private static final ExecutorService ENRICH=new ThreadPoolExecutor(
            4, 16, 30L, TimeUnit.SECONDS,
            new SynchronousQueue<>(),
            r -> {
                Thread t = new Thread(r, "yoru-enrich");
                t.setPriority(Thread.NORM_PRIORITY - 1);
                return t;
            },
            new ThreadPoolExecutor.CallerRunsPolicy()
    );
    private void runEnrich(Anime a){ArrayList<Future<?>> jobs=new ArrayList<>();try{jobs.add(ENRICH.submit((Runnable)()->enrichSchedule(a)));jobs.add(ENRICH.submit((Runnable)()->enrichVisuals(a)));jobs.add(ENRICH.submit((Runnable)()->enrichRelated(a)));for(Future<?> j:jobs){try{j.get(800,TimeUnit.MILLISECONDS);}catch(InterruptedException ie){Thread.currentThread().interrupt();break;}catch(Exception ignored){}}}catch(Exception ignored){}finally{for(Future<?> j:jobs)j.cancel(true);}}
    public Anime.Playback playback(Anime input,String selectedMode)throws Exception{
        normalizeIds(input);
        Anime.Playback cached=peekCachedPlayback(input);
        if(cached!=null&&cached.video!=null&&!cached.video.episodeList.isEmpty()&&playableEpisodes(cached.video)>0){
            return cached;
        }
        YoruCache db=App.app()==null?null:App.app().cache;
        if(db!=null&&input!=null&&(input.episodeList.isEmpty()||playableEpisodes(input)<=0)){
            try{
                Anime dbAnime=db.detail(input,24*60*60*1000L);
                if(dbAnime!=null&&!dbAnime.episodeList.isEmpty()&&playableEpisodes(dbAnime)>0){
                    input.episodeList.clear();
                    input.episodeList.addAll(dbAnime.episodeList);
                    input.episodes=Math.max(input.episodes,input.episodeList.size());
                    fillYoruMeta(input,dbAnime);
                }
            }catch(Exception ignored){}
        }
        String selected=selectedMode==null||selectedMode.trim().isEmpty()?"auto":selectedMode.trim();
        if(selected.equals("all"))selected="auto";
        if(input!=null&&"henta".equals(input.source)&&!selected.equals("henta"))selected="henta";
        Anime fullInput=(input!=null&&(input.metadataOnly()||input.episodeList.isEmpty()||playableEpisodes(input)<=0))?details(input,true):input;
        final Anime targetInput=fullInput!=null?fullInput:input;
        if(LiveActionCatalog.isSource(targetInput)){
            if(targetInput.episodeList.isEmpty()||playableEpisodes(targetInput)<=0)throw new IOException("Для этого названия пока нет серий");
            Anime.Playback live=playbackResult(targetInput,targetInput,LiveActionCatalog.SOURCE);
            cachePlayback(input,live);
            return live;
        }
        if(!selected.equals("auto")){
            Anime video=findPlayableSource(targetInput,selected);
            if(video!=null)return playbackResult(targetInput,video,selected);
            if("henta".equals(selected)||"henta".equals(targetInput.source))throw new IOException("Просмотр сейчас не вернул серии");
            Anime.Playback fb=playbackAuto(targetInput,selected);
            if(fb!=null)return fb;
            throw new IOException("Tsuyu сейчас не нашёл серии");
        }
        Anime.Playback r=playbackAuto(targetInput,null);
        if(r!=null)return r;
        throw new IOException("Tsuyu сейчас не нашёл серии");
    }
    // Tsuyu 1.22: параллельный перебор источников с исключением уже
    // проверенного (exclude). Возвращает null вместо исключения.
    private Anime.Playback playbackAuto(Anime targetInput,String exclude){
        ArrayList<String> order=SourceEngine.playbackOrder(targetInput);
        if(exclude!=null&&!exclude.isEmpty())order.remove(exclude);
        if(order.isEmpty())return null;
        ExecutorService pool=Executors.newFixedThreadPool(Math.max(1,Math.min(6,order.size())));
        CompletionService<Anime.Playback> done=new ExecutorCompletionService<>(pool);
        for(String source:order){final String src=source;done.submit(()->{Anime video=findPlayableSource(targetInput,src);return video==null?null:playbackResult(targetInput,video,src);});}
        long deadline=System.currentTimeMillis()+9500;
        try{for(int i=0;i<order.size();i++){long left=deadline-System.currentTimeMillis();if(left<=0)break;Future<Anime.Playback> f=done.poll(left,TimeUnit.MILLISECONDS);if(f==null)break;try{Anime.Playback r=f.get();if(r!=null)return r;}catch(Exception ignored){}}}catch(Exception ignored){}finally{pool.shutdownNow();}
        return null;
    }
    private Anime.Playback playbackResult(Anime catalog,Anime video,String provider){Anime.Playback r=new Anime.Playback();r.catalog=catalog;r.video=video;r.provider=provider==null||provider.isEmpty()?video.source:provider;return r;}
    // Tsuyu 1.22: короткий кэш готового playback. Диалог выбора озвучки уже
    // собрал серии — плеер забирает их отсюда вместо повторного запроса,
    // иначе набор озвучек в плеере может отличаться от выбранного в диалоге.
    private static final long PLAYBACK_CACHE_TTL_MS = 15L * 60L * 1000L;
    private static final class PlaybackCacheEntry {
        final Anime.Playback playback;
        final int richness;
        final long storedAt;
        PlaybackCacheEntry(Anime.Playback playback, int richness, long storedAt) {
            this.playback = playback;
            this.richness = richness;
            this.storedAt = storedAt;
        }
    }
    private final Object playbackCacheLock = new Object();
    private final LinkedHashMap<String, PlaybackCacheEntry> playbackCache = new LinkedHashMap<String, PlaybackCacheEntry>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, PlaybackCacheEntry> eldest) { return size() > 16; }
    };
    private static int playbackRichness(Anime.Playback p) {
        if (p == null || p.video == null || p.video.episodeList == null) return 0;
        int score = 0;
        for (Anime.Episode ep : p.video.episodeList) {
            if (ep == null) continue;
            synchronized (ep) {
                int v = ep.variants == null ? 0 : ep.variants.size();
                int s = ep.streams == null ? 0 : ep.streams.size();
                if (v > 0 || s > 0) score += 10 + v * 2 + s;
                else if (ep.hasContent()) score += 3;
                else score += 1;
            }
        }
        return score;
    }
    public void cachePlayback(Anime a,Anime.Playback p){if(a==null||p==null||p.video==null||p.video.episodeList.isEmpty()||a.key().isEmpty())return;int rich=playbackRichness(p);if(rich<=0)return;long now=System.currentTimeMillis();String k1=a.key();String k2=LiveActionCatalog.isSource(a)?"":TsuyuTheme.canonKey(a);synchronized(playbackCacheLock){PlaybackCacheEntry old=playbackCache.get(k1);if(old!=null&&now-old.storedAt<=PLAYBACK_CACHE_TTL_MS&&old.richness>rich&&rich<10)return;PlaybackCacheEntry entry=new PlaybackCacheEntry(p,rich,now);playbackCache.put(k1,entry);if(k2!=null&&!k2.isEmpty()&&!k2.equals(k1))playbackCache.put(k2,entry);}}
    public Anime.Playback peekCachedPlayback(Anime a){if(a==null)return null;String k1=a.key();String k2=LiveActionCatalog.isSource(a)?"":TsuyuTheme.canonKey(a);long now=System.currentTimeMillis();synchronized(playbackCacheLock){PlaybackCacheEntry e=k1.isEmpty()?null:playbackCache.get(k1);if(e==null&&k2!=null&&!k2.isEmpty())e=playbackCache.get(k2);if(e==null||now-e.storedAt>PLAYBACK_CACHE_TTL_MS)return null;Anime v=e.playback.video;if(v==null||v.episodeList.isEmpty())return null;return e.playback;}}
    private Anime findPlayableSource(Anime input,String source){long started=System.currentTimeMillis();try{Anime candidate=findSourceCandidate(input,source);if(candidate==null){SourceEngine.record(source,false,System.currentTimeMillis()-started,0,0,0);return null;}Anime full=(candidate.episodeList.isEmpty()||playableEpisodes(candidate)<=0)?details(candidate,true):candidate;if(!full.blocked&&!full.episodeList.isEmpty()){SourceEngine.record(source,true,System.currentTimeMillis()-started,full.episodeList.size(),SourceEngine.optionCount(full),SourceEngine.maxQuality(full));return full;}SourceEngine.record(source,false,System.currentTimeMillis()-started,0,0,0);}catch(Exception ignored){SourceEngine.record(source,false,System.currentTimeMillis()-started,0,0,0);}return null;}
    private Anime findSourceCandidate(Anime input,String source)throws Exception{
        if(source.equals(input.source)&&!"yoru".equals(source)&&Arrays.asList(Src.u(128),Src.u(125),Src.u(135),Src.u(198),Src.u(199),"yummy",Src.u(200),Src.u(127),Src.u(124),Src.u(202),Src.u(201),"henta").contains(source))return input;
        if(source.equals("yoru") || source.equals("tsuyu")){
            if(input!=null&&("yoru".equals(input.source) || "tsuyu".equals(input.source))&&!input.episodeList.isEmpty())return input;
            return yoruShell(input);
        }
        if(source.equals("yummy"))return findYummy(input);
        if(source.equals(Src.u(125))){Anime v=findAniLiberty(input);if(v!=null)return v;}
        if(source.equals(Src.u(198))){Anime v=findAniLib(input);if(v!=null)return v;}
        if(source.equals(Src.u(124)))return kodikShell(input);
        if(source.equals(Src.u(202)))return findAnix(input);
        if(source.equals(Src.u(201)))return findHanime(input);
        if(source.equals(Src.u(200))||source.equals(Src.u(127)))return searchSource(input,source);
        if(source.equals(Src.u(199))){Anime v=findAniLib(input);if(v!=null){v.source=Src.u(199);return v;}}
        if(Arrays.asList(Src.u(128),Src.u(135)).contains(source))return searchSource(input,source);
        return null;
    }
    private final Map<Anime.Episode,Anime> episodeParents=Collections.synchronizedMap(new WeakHashMap<>());
    public void bindEpisode(Anime anime,Anime.Episode ep){if(anime!=null&&ep!=null)episodeParents.put(ep,anime);}
    public Anime findParentAnime(Anime.Episode ep){
        if(ep==null)return null;
        return episodeParents.get(ep);
    }
    public void ensureEpisodeReady(Anime anime,Anime.Episode ep)throws Exception{
        TaskQueue.check();
        if(ep==null)return;
        if(anime!=null)bindEpisode(anime,ep);
        try{loadEpisode(ep);}catch(Exception ignored){}
        if(!ep.variants.isEmpty()||!ep.streams.isEmpty()||(ep.resolverUrl!=null&&!ep.resolverUrl.isEmpty()&&!"future".equals(ep.lazy))){
            ep.future=false;
            return;
        }
        Anime target=anime!=null?anime:findParentAnime(ep);
        if(target!=null){
            boolean probed=rescueEpisodeFromSources(target,ep,ep.number);
            if(probed&&(!ep.variants.isEmpty()||!ep.streams.isEmpty())){
                ep.future=false;
                try{loadEpisode(ep);}catch(Exception ignored){}
                return;
            }
        }
    }
    public boolean rescueEpisodeFromSources(Anime anime,Anime.Episode ep,double number){
        if(anime==null||ep==null)return false;
        String rKey=anime.key()+":"+episodeParam(number);
        Long prevRescue=rescuedEpisodeAt.get(rKey);
        if(prevRescue!=null&&System.currentTimeMillis()-prevRescue<RESCUE_COOLDOWN_MS){
            synchronized(ep){return ep.hasContent()||!ep.streams.isEmpty()||!ep.variants.isEmpty();}
        }
        rescuedEpisodeAt.put(rKey,System.currentTimeMillis());
        ArrayList<String> sources=new ArrayList<>(Arrays.asList("yummy",Src.u(124),Src.u(125),Src.u(202),Src.u(128),Src.u(200),Src.u(127),Src.u(135),Src.u(198)));
        ExecutorService pool=Executors.newFixedThreadPool(5);
        CompletionService<Boolean> done=new ExecutorCompletionService<>(pool);
        int jobs=0;
        for(String s:sources){final String src=s;done.submit(()->{try{return probeSourceForEpisode(anime,ep,src,number);}catch(Exception ignored){return false;}});jobs++;}
        long deadline=System.currentTimeMillis()+5500;
        boolean anySuccess=false;
        try{
            for(int i=0;i<jobs;i++){
                long left=deadline-System.currentTimeMillis();
                if(left<=0)break;
                Future<Boolean> f;
                try{f=done.poll(left,TimeUnit.MILLISECONDS);}catch(InterruptedException ie){Thread.currentThread().interrupt();break;}
                if(f==null)break;
                try{if(Boolean.TRUE.equals(f.get())){anySuccess=true;boolean enough;synchronized(ep){enough=(ep.hasContent()||!ep.streams.isEmpty())&&(ep.streams.size()>=1||ep.variants.size()>=2);}if(enough)break;}}catch(Exception ignored){}
            }
        }finally{pool.shutdownNow();}
        boolean hasAny;
        synchronized(ep){
            hasAny=anySuccess||ep.hasContent()||!ep.streams.isEmpty()||!ep.variants.isEmpty();
            if(hasAny){
                ep.future=false;
                if(ep.lazy==null||ep.lazy.isEmpty()||"future".equals(ep.lazy))ep.lazy="yoru";
                ep.variants.sort(Comparator.comparingInt(v->SourceEngine.variantRank(v)));
            }
        }
        if(hasAny){
            anime.episodesAired=Math.max(anime.episodesAired,(int)Math.ceil(number));
            anime.episodes=Math.max(anime.episodes,anime.episodesAired);
            return true;
        }
        return false;
    }
    private boolean probeSourceForEpisode(Anime anime,Anime.Episode ep,String source,double number){
        if(anime==null)return false;
        try{
            Anime shell=yoruShell(anime);
            Anime full=null;
            if(source.equals("yummy")){
                Anime y=findYummy(shell);
                if(y!=null&&!y.id.isEmpty()){
                    ArrayList<Anime.Episode> yEps=YummyParser.episodes(y.id);
                    y.episodeList.addAll(yEps);
                    full=y;
                }
            }else{
                full=yoruFindSource(anime,shell,source);
            }
            if(full==null||full.episodeList.isEmpty())return false;
            Anime.Episode exact=findExactEpisode(full,number);
            if(exact==null)return false;
            if(!exact.hasContent()&&exact.lazy!=null&&!exact.lazy.isEmpty()){
                try{loadEpisode(exact);}catch(Exception ignored){}
            }
            if(exact.hasContent()||!exact.variants.isEmpty()||!exact.streams.isEmpty()){
                String route=downloadSourceName(full.source);
                String baseVoice=sourceVoice(full.source);
                synchronized(ep){
                    for(Map.Entry<Integer,String> st:exact.streams.entrySet()){
                        String url=safeUrl(st.getValue());
                        if(url.isEmpty())continue;
                        ep.streams.put(st.getKey(),url);
                        String sv=baseVoice.isEmpty()?(exact.name.isEmpty()||exact.name.equalsIgnoreCase("прямой поток")||exact.name.equalsIgnoreCase("Tsuyu Direct")||exact.name.equalsIgnoreCase("null")?"Оригинал":exact.name):baseVoice;
                        Anime.Variant v=new Anime.Variant(sv,route.isEmpty()?"Основной поток":route,url);
                        v.displayName=sv+" · "+QualityPlus.streamLabel(st.getKey());
                        addVariant(ep,v);
                    }
                    for(Anime.Variant row:exact.variants){
                        String url=embed(row.url);
                        if(url.isEmpty())continue;
                        String voice=voiceTitle(row.name.isEmpty()?row.label():row.name);
                        if(voice.isEmpty())voice=sourceVoice(full.source);
                        if(voice.isEmpty())voice=cleanLabel(row.name);
                        if(voice.isEmpty())voice=cleanLabel(row.displayName);
                        if(voice.isEmpty()){
                            String rname=downloadSourceName(full.source);
                            voice=(rname.isEmpty()||rname.equalsIgnoreCase("Tsuyu")||rname.equalsIgnoreCase("прямой поток"))?"Озвучка":"Озвучка ("+rname+")";
                        }
                        Anime.Variant v=new Anime.Variant(voice,row.player.isEmpty()?route:route+" · "+row.player,url);
                        v.displayName=voice;
                        v.duration=row.duration;
                        v.openingStart=row.openingStart;
                        v.openingEnd=row.openingEnd;
                        addVariant(ep,v);
                    }
                    if(!exact.resolverUrl.isEmpty()&&ep.resolverUrl.isEmpty()){
                        ep.resolverUrl=exact.resolverUrl;
                    }
                    if(ep.hasContent()||!ep.streams.isEmpty()||!ep.variants.isEmpty()){
                        ep.future=false;
                        if(ep.lazy==null||ep.lazy.isEmpty()||"future".equals(ep.lazy))ep.lazy="yoru";
                        return true;
                    }
                }
            }
        }catch(Exception ignored){}
        return false;
    }
    public void loadEpisode(Anime.Episode ep)throws Exception{TaskQueue.check();if(ep==null)return;if(ep.hasContent())ep.future=false;if("yoru".equals(ep.lazy)){loadYoruEpisode(ep);return;}if(Src.u(135).equals(ep.lazy)){new NativeSources(this).loadEpisode(ep);return;}if(Src.u(127).equals(ep.lazy)){if(ep.variants.isEmpty()&&!ep.resolverUrl.isEmpty())ep.variants.add(new Anime.Variant(Src.u(142),hostName(ep.resolverUrl),ep.resolverUrl));return;}if(Src.u(124).equals(ep.lazy)){if(ep.variants.isEmpty())ep.variants.add(new Anime.Variant("",Src.u(138),ep.resolverUrl));return;}if(Src.u(202).equals(ep.lazy)){return;}if(Src.u(201).equals(ep.lazy)){return;}if(!Src.u(198).equals(ep.lazy)||!ep.variants.isEmpty())return;JSONObject d=get(Src.u(35)+enc(ep.id)).getJSONObject("data");JSONArray rows=d.optJSONArray("players");for(int i=0;rows!=null&&i<rows.length();i++){JSONObject v=rows.getJSONObject(i);String u=embed(v.optString("src"));if(u.isEmpty())continue;JSONObject team=v.optJSONObject("team"),t=v.optJSONObject("translation_type");String teamName=team==null?"":team.optString("name",team.optString("title",""));String type=t==null?"Озвучка":t.optString("label",t.optString("title","Озвучка"));String name=(type+" "+teamName).trim();String player=cleanLabel(v.optString("player","Вариант"));if(player.isEmpty()||player.equalsIgnoreCase("null")||player.equalsIgnoreCase("undefined")||player.equalsIgnoreCase("Tsuyu"))player="Вариант";String finalName=cleanLabel(name);if(finalName.isEmpty()||finalName.equalsIgnoreCase("null")||finalName.equalsIgnoreCase("undefined"))finalName=type.isEmpty()?"Озвучка":type;Anime.Variant row=new Anime.Variant(finalName,player,u);row.displayName=finalName+(player.isEmpty()||"Вариант".equalsIgnoreCase(player)?"":" · "+player);addVariant(ep,row);}if(ep.variants.isEmpty())throw new IOException("У серии пока нет доступного просмотра");ep.variants.sort(Comparator.comparingInt(v->SourceEngine.variantRank(v)));}
    public static final class DownloadOption {public Anime source;public Anime.Episode episode;public int quality;public String voice,player;DownloadOption(Anime s,Anime.Episode e,int q,String v,String p){source=s;episode=e;quality=q;voice=v;player=p;}public String label(){String q=QualityPlus.streamLabel(quality);String v=voiceTitle(voice);if(v.isEmpty())v="Дорожка без названия";return q+" · "+v;}}
    private List<DownloadOption> options(Anime source,double number)throws Exception{SecureStore store=App.app().store;return options(source,number,store.voicePreference(),store.downloadResolution(),store.onlyPreferredVoice());}
    private List<DownloadOption> options(Anime source,double number,String voice,int maxQuality,boolean strictVoice)throws Exception{ArrayList<DownloadOption> out=new ArrayList<>();if(!Anime.valid(source))return out;Anime a=source.episodeList.isEmpty()?details(source,true):source;Anime.Episode e=findExactEpisode(a,number);if(e==null)return out;if(!e.hasContent()||e.variants.isEmpty()||e.streams.isEmpty())try{ensureEpisodeReady(a,e);}catch(Exception ignored){}for(Map.Entry<Integer,String> stream:e.streams.entrySet()){String u=safeUrl(stream.getValue());if(u.isEmpty())continue;String streamVoice=sourceVoice(a.source);DownloadOption option=new DownloadOption(a,e,stream.getKey(),streamVoice,downloadSourceName(a.source));if(optionAllowed(option,voice,maxQuality,strictVoice))out.add(option);}if(!e.variants.isEmpty())out.addAll(variantOptions(a,e,voice,maxQuality,strictVoice));return uniqueOptions(out);}
    private List<DownloadOption> variantOptions(Anime source,Anime.Episode episode,String voice,int maxQuality,boolean strictVoice){ArrayList<DownloadOption> out=new ArrayList<>();ArrayList<Anime.Variant> variants=SourceEngine.sortVariants(episode.variants);ArrayList<Anime.Variant> chosen=new ArrayList<>();HashMap<String,Integer> perVoice=new HashMap<>();for(Anime.Variant v:variants){String label=v==null?"":v.name+" "+v.displayName+" "+v.player;if(strictVoice&&!voiceMatches(voice,label))continue;if(!strictVoice){String vk=voiceKey(voiceTitle(v.name.isEmpty()?v.label():v.name));if(vk.isEmpty())vk="u"+Integer.toHexString((v.url==null?"":v.url).hashCode());int c=perVoice.getOrDefault(vk,0);if(c>=3)continue;perVoice.put(vk,c+1);}chosen.add(v);if(chosen.size()>=(strictVoice?6:12))break;}if(chosen.isEmpty())return out;ExecutorService pool=Executors.newFixedThreadPool(strictVoice?3:Math.max(2,Math.min(6,chosen.size())));CompletionService<List<DownloadOption>> done=new ExecutorCompletionService<>(pool);for(Anime.Variant variant:chosen)done.submit(()->{ArrayList<DownloadOption> rows=new ArrayList<>();try{TreeMap<Integer,String> streams=resolveStreams(variant.url);String vName=voiceTitle(variant.name.isEmpty()?variant.label():variant.name);for(Map.Entry<Integer,String> stream:streams.entrySet()){if(safeUrl(stream.getValue()).isEmpty())continue;Anime.Episode ep=new Anime.Episode();ep.id=episode.id+"-"+Integer.toHexString((variant.url+"|"+stream.getKey()).hashCode());ep.number=episode.number;ep.name=vName;ep.duration=episode.duration;ep.openingStart=episode.openingStart;ep.openingEnd=episode.openingEnd;ep.streams.put(stream.getKey(),stream.getValue());DownloadOption option=new DownloadOption(source,ep,stream.getKey(),vName,variant.player);if(optionAllowed(option,voice,maxQuality,strictVoice))rows.add(option);}SourceEngine.recordVariant(variant,!rows.isEmpty(),0,streams.isEmpty()?0:streams.lastKey());}catch(Exception ignored){SourceEngine.recordVariant(variant,false,0,0);}return rows;});long deadline=System.currentTimeMillis()+(strictVoice?6000:4500);try{for(int i=0;i<chosen.size();i++){long left=deadline-System.currentTimeMillis();if(left<=0)break;Future<List<DownloadOption>> future;try{future=done.poll(left,TimeUnit.MILLISECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();break;}if(future==null)break;try{List<DownloadOption> got=future.get();if(got!=null&&!got.isEmpty()){out.addAll(got);out=uniqueOptions(out);if(!out.isEmpty()&&(!strictVoice||hasVoiceMatch(out,voice)))break;}}catch(Exception ignored){}}}finally{pool.shutdownNow();}return uniqueOptions(out);}
    private boolean optionAllowed(DownloadOption option,String voice,int maxQuality,boolean strictVoice){if(option==null||option.episode==null)return false;if(strictVoice&&!voiceMatches(voice,option.voice+" "+option.episode.name))return false;return option.quality>=0;}
    private static ArrayList<DownloadOption> uniqueOptions(Collection<DownloadOption> rows){return uniqueOptions(rows,-1);}
    private static ArrayList<DownloadOption> uniqueOptions(Collection<DownloadOption> rows,double expectedEpisode){LinkedHashMap<String,DownloadOption> map=new LinkedHashMap<>();if(rows!=null)for(DownloadOption option:rows){if(option==null||option.episode==null)continue;if(expectedEpisode>0&&!sameEpisode(option.episode.number,expectedEpisode))continue;String url=safeUrl(option.episode.streams.get(option.quality));if(url.isEmpty())continue;String voice=voiceKey(option.voice+" "+option.episode.name);String urlKey=Integer.toHexString(url.hashCode());String key=episodeParam(option.episode.number)+"|"+option.quality+"|"+(voice.isEmpty()?"unknown:"+urlKey:voice);if(!map.containsKey(key))map.put(key,option);}ArrayList<DownloadOption> out=new ArrayList<>(map.values());out.sort((a,b)->{int va=App.app().store.voicePriority(a.voice+" "+(a.episode==null?"":a.episode.name)),vb=App.app().store.voicePriority(b.voice+" "+(b.episode==null?"":b.episode.name));if(va!=vb)return Integer.compare(va<0?999:va,vb<0?999:vb);int sa=SourceEngine.score(a.source==null?"":a.source.source,a.source),sb=SourceEngine.score(b.source==null?"":b.source.source,b.source);int p=sb-sa;if(p!=0)return p;return Integer.compare(b.quality,a.quality);});return out;}
    private boolean enoughDownloadOptions(ArrayList<DownloadOption> rows,String voice,int maxQuality,boolean strictVoice){ArrayList<DownloadOption> unique=uniqueOptions(rows);if(unique.size()>=4)return true;if(!unique.isEmpty()&&(!strictVoice||hasVoiceMatch(unique,voice)))return true;return false;}
    private void collectOptions(ArrayList<DownloadOption> out,Anime source,double number,String voice,int maxQuality,boolean strictVoice){if(!Anime.valid(source))return;try{out.addAll(options(source,number,voice,maxQuality,strictVoice));}catch(Exception ignored){}}
    private void collectDetailsOptions(ArrayList<DownloadOption> out,Anime base,double number,String voice,int maxQuality,boolean strictVoice){if(!Anime.valid(base))return;try{collectOptions(out,details(base,true),number,voice,maxQuality,strictVoice);}catch(Exception ignored){}}
    private void collectCatalogOptions(ArrayList<DownloadOption> out,Anime base,double number,String voice,int maxQuality,boolean strictVoice){if(!Anime.valid(base))return;ArrayList<Anime> matches=new ArrayList<>();ArrayList<String> order=SourceEngine.discoveryOrder(base,null);if(order.isEmpty())return;ExecutorService pool=Executors.newFixedThreadPool(Math.min(4,order.size()));CompletionService<List<Anime>> done=new ExecutorCompletionService<>(pool);int jobs=0;for(String s:order){final String src=s;done.submit(()->{ArrayList<Anime> res=new ArrayList<>();try{for(Anime candidate:catalog(src,base.original.isEmpty()?base.title:base.original,1,new Filter()).items){if(candidate!=null&&SourceEngine.identity(candidate).equals(SourceEngine.identity(base)))res.add(candidate);}}catch(Exception ignored){}return res;});jobs++;}long deadline=System.currentTimeMillis()+6000;try{for(int i=0;i<jobs;i++){long left=deadline-System.currentTimeMillis();if(left<=0||matches.size()>=4)break;Future<List<Anime>> f;try{f=done.poll(left,TimeUnit.MILLISECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();break;}if(f==null)break;try{matches.addAll(f.get());}catch(Exception ignored){}}}finally{pool.shutdownNow();}matches.sort((a,b)->SourceEngine.score(b.source,b)-SourceEngine.score(a.source,a));for(Anime candidate:matches){collectOptions(out,candidate,number,voice,maxQuality,strictVoice);if(enoughDownloadOptions(out,voice,maxQuality,strictVoice))break;}}
    private void collectIframeOptions(ArrayList<DownloadOption> out,Anime base,double number){try{Anime.Playback ready=playback(base,Src.u(124));String url="";if(ready!=null&&ready.video!=null){Anime.Episode ep=findExactEpisode(ready.video,number);if(ep!=null){loadEpisode(ep);for(Anime.Variant variant:ep.variants){String u=embed(variant.url);if(u.isEmpty())continue;try{TreeMap<Integer,String> streams=resolveStreams(u);for(Map.Entry<Integer,String> stream:streams.entrySet()){String safe=safeUrl(stream.getValue());if(safe.isEmpty())continue;Anime source=Anime.from(base.json());source.source=Src.u(124);source.id=base.id.isEmpty()?String.valueOf(Math.abs(base.key().hashCode())):base.id;Anime.Episode epStream=new Anime.Episode();epStream.id=source.id+"-"+episodeParam(number)+"-"+stream.getKey();epStream.number=number;String vTitle=voiceTitle(variant.name.isEmpty()?variant.label():variant.name);epStream.name=vTitle.isEmpty()?"Tsuyu":vTitle;epStream.streams.put(stream.getKey(),safe);out.add(new DownloadOption(source,epStream,stream.getKey(),epStream.name,variant.player.isEmpty()?"Tsuyu":variant.player));}}catch(Exception ignored){}}if(!out.isEmpty())return;if(!ep.variants.isEmpty())url=embed(ep.variants.get(0).url);}}if(url.isEmpty())return;TreeMap<Integer,String> streams=resolveStreams(url);for(Map.Entry<Integer,String> stream:streams.entrySet()){String safe=safeUrl(stream.getValue());if(safe.isEmpty())continue;Anime source=Anime.from(base.json());source.source=Src.u(124);source.id=base.id.isEmpty()?String.valueOf(Math.abs(base.key().hashCode())):base.id;Anime.Episode ep=new Anime.Episode();ep.id=source.id+"-"+episodeParam(number)+"-"+stream.getKey();ep.number=number;ep.name="";ep.streams.put(stream.getKey(),safe);out.add(new DownloadOption(source,ep,stream.getKey(),"","Tsuyu"));}}catch(Exception ignored){}}
    public static Anime.Episode findExactEpisode(Anime anime,double number){if(anime==null||anime.episodeList==null)return null;Anime.Episode match=null;for(Anime.Episode ep:anime.episodeList){if(ep==null)continue;if(sameEpisode(ep.number,number)){if(ep.hasContent())return ep;if(match==null)match=ep;}}return match;}
    public static boolean hasPlayableEpisode(Anime anime,double number){Anime.Episode ep=findExactEpisode(anime,number);return ep!=null&&ep.hasContent()&&(!ep.variants.isEmpty()||!ep.streams.isEmpty()||(ep.resolverUrl!=null&&!ep.resolverUrl.isEmpty()&&!"yoru-ready".equals(ep.resolverUrl)));}
    public static Anime.Episode findEpisode(Anime anime,double number){return findExactEpisode(anime,number);}
    public static boolean hasVoiceMatch(List<DownloadOption> rows,String voice){if(rows==null||rows.isEmpty())return false;if(voice==null||voice.trim().isEmpty()||"Любая доступная".equalsIgnoreCase(voice)||"Авто".equalsIgnoreCase(voice))return true;for(DownloadOption opt:rows){if(opt==null)continue;String optVoice=opt.voice+" "+(opt.episode!=null?opt.episode.name:"");if(voiceMatches(voice,optVoice))return true;}return false;}
    public List<DownloadOption> downloadOptions(Anime a,Anime.Playback current,double number)throws Exception{SecureStore store=App.app().store;return downloadOptions(a,current,number,store.voicePreference(),store.downloadResolution(),store.onlyPreferredVoice());}
    public List<DownloadOption> downloadOptions(Anime a,Anime.Playback current,double number,String voice,int maxQuality,boolean strictVoice)throws Exception{
        ArrayList<DownloadOption> out=new ArrayList<>();

        // 1. Быстрая проверка готовых вариантов текущего воспроизведения или открытого аниме
        Anime readySource=(current!=null&&current.video!=null&&hasPlayableEpisode(current.video,number))?current.video:(hasPlayableEpisode(a,number)?a:null);
        if(readySource!=null){
            collectOptions(out,readySource,number,voice,maxQuality,strictVoice);
            if(!out.isEmpty()){
                if(hasVoiceMatch(out,voice))return uniqueOptions(out,number);
                if(!strictVoice)return uniqueOptions(out,number);
            }
        }

        // 2. Умная скрытая параллельная гонка источников:
        // 1: Yumi (основной)
        // 2: Kodik (второй)
        // 3: AniLibria (третий)
        // 4: AnimeVost (четвертый)
        ExecutorService racePool=Executors.newFixedThreadPool(4);
        CompletionService<List<DownloadOption>> raceDone=new ExecutorCompletionService<>(racePool);
        int jobs=0;

        // 1-й источник: Yummy (Yumi)
        raceDone.submit(()->{
            ArrayList<DownloadOption> opts=new ArrayList<>();
            try{
                Anime y=findYummy(a);
                if(Anime.valid(y)){
                    opts.addAll(options(y,number,voice,maxQuality,strictVoice));
                }
            }catch(Exception ignored){}
            return opts;
        });
        jobs++;

        // 2-й источник: Kodik
        raceDone.submit(()->{
            ArrayList<DownloadOption> opts=new ArrayList<>();
            try{
                Anime k=kodikShell(a);
                if(Anime.valid(k)){
                    opts.addAll(options(k,number,voice,maxQuality,strictVoice));
                }
                if(opts.isEmpty()){
                    collectIframeOptions(opts,a,number);
                }
            }catch(Exception ignored){}
            return opts;
        });
        jobs++;

        // 3-й источник: AniLibria
        raceDone.submit(()->{
            ArrayList<DownloadOption> opts=new ArrayList<>();
            try{
                Anime lib=findAniLiberty(a);
                if(lib!=null&&Anime.valid(lib)){
                    opts.addAll(options(lib,number,voice,maxQuality,strictVoice));
                }
            }catch(Exception ignored){}
            return opts;
        });
        jobs++;

        // 4-й источник: AnimeVost
        raceDone.submit(()->{
            ArrayList<DownloadOption> opts=new ArrayList<>();
            try{
                Anime vost=searchSource(a,Src.u(128));
                if(vost!=null&&Anime.valid(vost)){
                    opts.addAll(options(vost,number,voice,maxQuality,strictVoice));
                }
            }catch(Exception ignored){}
            return opts;
        });
        jobs++;

        long deadline=System.currentTimeMillis()+6500;
        List<DownloadOption> fallback=new ArrayList<>();
        try{
            for(int i=0;i<jobs;i++){
                long left=deadline-System.currentTimeMillis();
                if(left<=0)break;
                Future<List<DownloadOption>> f=raceDone.poll(left,TimeUnit.MILLISECONDS);
                if(f==null)break;
                try{
                    List<DownloadOption> res=f.get();
                    if(res!=null&&!res.isEmpty()){
                        if(hasVoiceMatch(res,voice)){
                            // Победитель гонки отдаёт стрим мгновенно!
                            return uniqueOptions(res,number);
                        }
                        if(fallback.isEmpty())fallback.addAll(res);
                        if(!strictVoice)return uniqueOptions(res,number);
                    }
                }catch(Exception ignored){}
            }
        }finally{
            racePool.shutdownNow();
        }

        if(!fallback.isEmpty())return uniqueOptions(fallback,number);
        if(!out.isEmpty())return uniqueOptions(out,number);

        // 3. Резервный поиск, если первичные базы не ответили
        Anime.Episode probeEp=new Anime.Episode();
        probeEp.number=number;
        probeEp.id=(a==null?"dl":a.id)+"-dlprobe-"+episodeParam(number);
        boolean probed=rescueEpisodeFromSources(a,probeEp,number);
        if(probed&&(probeEp.hasContent()||!probeEp.streams.isEmpty()||!probeEp.variants.isEmpty())){
            for(Map.Entry<Integer,String> st:probeEp.streams.entrySet()){
                String safe=safeUrl(st.getValue());
                if(safe.isEmpty())continue;
                String optVoice=probeEp.name.isEmpty()?"Оригинал":probeEp.name;
                DownloadOption opt=new DownloadOption(a,probeEp,st.getKey(),optVoice,"Прямой поток");
                out.add(opt);
            }
            if(!probeEp.variants.isEmpty()){
                out.addAll(variantOptions(a,probeEp,voice,maxQuality,false));
            }
        }
        if(!out.isEmpty())return uniqueOptions(out,number);

        if(strictVoice&&!voiceKey(voice).isEmpty()){
            return downloadOptions(a,current,number,"",maxQuality,false);
        }

        return uniqueOptions(out,number);
    }

    private Anime.Page yoruCatalog(String search,int page,Filter f)throws Exception{
        String q=search==null?"":search.trim();
        SearchEngine.ParsedQuery parsed=SearchEngine.parseQuery(q);
        String apiQuery=!parsed.clean.isEmpty()?parsed.clean:q;
        Anime.Page base;
        try{
            base=catalog(Src.u(129),q,page,f);
        }catch(Exception first){
            base=catalog("yummy",apiQuery,page,f);
        }
        if(!apiQuery.isEmpty()&&page==1&&base.items.isEmpty()){
            String alt=SearchEngine.layoutSwitch(apiQuery);
            if(!alt.equalsIgnoreCase(apiQuery)){
                try{
                    Anime.Page altPage=catalog(Src.u(129),alt,page,f);
                    if(!altPage.items.isEmpty())base=altPage;
                }catch(Exception ignored){}
            }
            if(base.items.isEmpty()){
                String tr=SearchEngine.isCyrillic(apiQuery)?SearchEngine.cyrillicToLatin(apiQuery):SearchEngine.latinToCyrillic(apiQuery);
                if(!tr.equalsIgnoreCase(apiQuery)&&!tr.equalsIgnoreCase(alt)){
                    try{
                        Anime.Page trPage=catalog(Src.u(129),tr,page,f);
                        if(!trPage.items.isEmpty())base=trPage;
                    }catch(Exception ignored){}
                }
            }
            if(base.items.isEmpty()){
                try{
                    String fallbackQ=!alt.equalsIgnoreCase(apiQuery)?alt:apiQuery;
                    Anime.Page yPage=catalog("yummy",fallbackQ,page,f);
                    if(!yPage.items.isEmpty())base=yPage;
                }catch(Exception ignored){}
            }
        }
        Anime.Page out=new Anime.Page();
        out.page=base.page;
        out.total=base.total;
        out.more=base.more;
        out.note="Tsuyu";
        for(Anime item:base.items)out.items.add(remember(yoruShell(item)));
        ArrayList<Integer> anilistAt=new ArrayList<>();
        if(!apiQuery.isEmpty()){
            try{
                String aniQ=apiQuery;
                if(SearchEngine.isCyrillic(apiQuery)){
                    String lat=SearchEngine.cyrillicToLatin(apiQuery);
                    if(!lat.isEmpty())aniQ=lat;
                }else{
                    String alt=SearchEngine.layoutSwitch(apiQuery);
                    if(SearchEngine.isLatin(alt))aniQ=alt;
                }
                Anime.Page extra=anilistCatalog(aniQ,1);
                for(Anime item:extra.items){
                    if(out.items.size()>=24)break;
                    boolean dup=false;
                    for(Anime h:out.items){
                        if(item.malId>0&&h.malId==item.malId){dup=true;break;}
                        String hi=SourceEngine.identity(h);
                        if(!hi.isEmpty()&&hi.equals(SourceEngine.identity(item))){dup=true;break;}
                        if(!h.title.isEmpty()&&(h.title.equalsIgnoreCase(item.title)||h.original.equalsIgnoreCase(item.original))){dup=true;break;}
                    }
                    if(!dup){out.items.add(remember(yoruShell(item)));anilistAt.add(out.items.size()-1);}
                }
            }catch(Exception ignored){}
        }
        if(!anilistAt.isEmpty()&&page==1)canonicalize(out,anilistAt);
        if(!q.isEmpty()){
            final String qMatch=q;
            out.items.sort((a,b)->Integer.compare(SearchEngine.matchScore(b,qMatch),SearchEngine.matchScore(a,qMatch)));
        } else if(f==null||f.sort==null||f.sort.isEmpty()||"YEAR_DESC".equals(f.sort)||"RATING_DESC".equals(f.sort)){
            out.items.sort((a,b)->Integer.compare(SearchEngine.matchScore(b,""),SearchEngine.matchScore(a,"")));
        }
        return out;
    }
    private void canonicalize(Anime.Page out,ArrayList<Integer> at){ArrayList<Integer> need=new ArrayList<>();for(int idx:at){if(idx<0||idx>=out.items.size())continue;int id=out.items.get(idx).malId;if(id>0&&!need.contains(id))need.add(id);if(need.size()>=12)break;}if(need.isEmpty())return;StringBuilder ids=new StringBuilder();for(int id:need){if(ids.length()>0)ids.append(',');ids.append(id);}JSONArray rows;try{StringBuilder qs=new StringBuilder();qs.append(Src.u(206)).append("\"").append(ids).append("\",limit:").append(need.size()).append(Src.u(250)).append(SH_FIELDS).append(Src.u(251));rows=shiki(qs.toString()).optJSONArray("animes");}catch(Exception ignored){return;}if(rows==null||rows.length()==0)return;Map<Integer,Anime> canon=new HashMap<>();for(int i=0;i<rows.length();i++){JSONObject raw=rows.optJSONObject(i);if(raw==null)continue;Anime e=shikiAnime(raw);if(e!=null&&e.malId>0&&Anime.valid(e))canon.put(e.malId,remember(e));}for(int idx:at){if(idx<0||idx>=out.items.size())continue;Anime e=canon.get(out.items.get(idx).malId);if(e!=null)out.items.set(idx,e);}}
    public Anime yoruShell(Anime base){Anime a=Anime.from(base==null?new JSONObject():base.json());String originalSource=base==null?"":base.source;a.source="yoru";int id=a.malId>0?a.malId:(Src.u(129).equals(originalSource)?parseInt(base.id):0);if(id>0&&a.malId==0)a.malId=id;if(id<=0)id=(int)(1L+Integer.toUnsignedLong((base==null?"yoru":base.key()).hashCode())%999999999L);a.id=String.valueOf(id);a.blocked=false;return a;}
    private Anime yoruDetails(Anime base,boolean episodes)throws Exception{
        Anime a=yoruShell(base);
        Future<Anime> yummyJob=ENRICH.submit(()->{try{return findYummy(base);}catch(Exception e){return null;}});
        Future<Anime> metaJob=null;
        int baseMal=a.malId;
        if(baseMal>0){
            final int mm=baseMal;
            metaJob=ENRICH.submit(()->{try{Anime sh=new Anime();sh.source=Src.u(129);sh.id=String.valueOf(mm);return details(sh,false);}catch(Exception e){return null;}});
        }
        Anime y=null;
        if(!episodes){
            try{y=yummyJob.get(50,TimeUnit.MILLISECONDS);if(y!=null)fillYoruMeta(a,y);}catch(Exception ignored){}
        }else if(yummyJob!=null&&yummyJob.isDone()){
            try{y=yummyJob.get();if(y!=null)fillYoruMeta(a,y);}catch(Exception ignored){}
        }
        if(episodes){
            YoruCache db=App.app()==null?null:App.app().cache;
            Anime cached=null;
            if(db!=null){
                try{
                    cached=db.detail(a,24*60*60*1000L);
                }catch(Exception ignored){}
            }
            if(cached!=null&&!cached.episodeList.isEmpty()&&playableEpisodes(cached)>0){
                a.episodeList.clear();
                a.episodeList.addAll(cached.episodeList);
                a.episodes=Math.max(a.episodes,a.episodeList.size());
                fillYoruMeta(a,cached);
            }
            boolean needsFresh=a.episodeList.isEmpty()||playableEpisodes(a)<=0||(a.ongoing()&&(cached==null||(base!=null&&(base.episodesAired>playableEpisodes(a)||Anime.maxPlayableEpisode(base.episodeList)>Anime.maxPlayableEpisode(a.episodeList)))));
            if(needsFresh){
                ArrayList<Anime> found=yoruFoundSources(base,a,yummyJob);
                LinkedHashMap<String,Anime.Episode> map=new LinkedHashMap<>();
                if(cached!=null)for(Anime.Episode e:cached.episodeList)if(e!=null)map.put(episodeParam(e.number),e);
                for(Anime.Episode e:a.episodeList)if(e!=null){
                    String key=episodeParam(e.number);
                    Anime.Episode existing=map.get(key);
                    if(existing==null)map.put(key,e);
                    else for(Anime.Variant v:e.variants)addVariant(existing,v);
                }
                for(Anime source:found)mergeYoruEpisodes(map,source);
                a.episodeList.clear();
                a.episodeList.addAll(map.values());
                a.episodeList.sort(Comparator.comparingDouble(e->e.number));
                a.episodes=Math.max(a.episodes,a.episodeList.size());
                a.episodesAired=Math.max(a.episodesAired,Anime.maxPlayableEpisode(a.episodeList));
                appendFutureEpisodes(a);
                applyEpisodeVisuals(a);
                int oldVoices=cached==null?0:countVoices(cached);
                int curVoices=countVoices(a);
                if(db!=null&&!a.episodeList.isEmpty()&&curVoices>=oldVoices)db.detail(a);
                final Anime sweepAnime=a, sweepBase=base;
                ENRICH.execute(()->{try{silentSweep(sweepAnime,sweepBase);}catch(Exception ignored){}});
                a.episodesAired=Math.max(a.episodesAired,Anime.maxPlayableEpisode(a.episodeList));
                a.episodes=Math.max(a.episodes,a.episodesAired);
                curVoices=countVoices(a);
                if(db!=null&&!a.episodeList.isEmpty()&&curVoices>=oldVoices)db.detail(a);
            }
        }
        Anime meta=null;
        if(metaJob!=null&&metaJob.isDone()){
            try{meta=metaJob.get();}catch(Exception ignored){}
        }else if(metaJob!=null&&!episodes){
            try{meta=metaJob.get(2000,TimeUnit.MILLISECONDS);}catch(Exception ignored){}
        }else if(!episodes){
            try{int mal=y==null?0:y.malId;if(mal>0){Anime sh=new Anime();sh.source=Src.u(129);sh.id=String.valueOf(mal);meta=details(sh,false);}}catch(Exception ignored){}
        }
        try{if(meta!=null){fillYoruMeta(a,meta);for(Anime r:meta.related)a.related.add(r);}}catch(Exception ignored){}
        return remember(a);
    }

    private void fillYoruMeta(Anime target,Anime source){if(target==null||source==null)return;if(target.title.isEmpty())target.title=source.title;if(target.original.isEmpty())target.original=source.original;if(target.alias.isEmpty())target.alias=source.alias;if(target.poster.isEmpty())target.poster=source.poster;if(target.description.isEmpty())target.description=source.description;if(target.year==0)target.year=source.year;if(target.type.isEmpty()||target.type.equals("Аниме"))target.type=source.type;if(target.status.isEmpty())target.status=source.status;if(target.age.isEmpty())target.age=source.age;if(target.studio.isEmpty())target.studio=source.studio;if(target.episodes==0)target.episodes=source.episodes;if(target.episodesAired==0)target.episodesAired=source.episodesAired;if(target.nextEpisodeAt.isEmpty())target.nextEpisodeAt=source.nextEpisodeAt;if(target.malId==0)target.malId=source.malId;if(target.anilistId==0)target.anilistId=source.anilistId;if(target.kpId==0)target.kpId=source.kpId;if(target.libriaAlias.isEmpty())target.libriaAlias=source.libriaAlias;if(target.score==0)target.score=source.score;if(target.trailerUrl.isEmpty())target.trailerUrl=source.trailerUrl;if(target.airedDate.isEmpty())target.airedDate=source.airedDate;for(String shot:source.screenshots)if(!shot.isEmpty()&&!target.screenshots.contains(shot)&&target.screenshots.size()<12)target.screenshots.add(shot);for(String g:source.genres)if(!target.genres.contains(g))target.genres.add(g);}
    private ArrayList<Anime> yoruFoundSources(Anime original,Anime shell,Future<Anime> yummyJob){
        ArrayList<Anime> out=new ArrayList<>();LinkedHashSet<String> seen=new LinkedHashSet<>();
        ArrayList<String> sources=SourceEngine.discoveryOrder(original,shell);String pref="";boolean concrete=false;
        try{pref=App.app().store.voicePreference();concrete=!voiceKey(pref).isEmpty();}catch(Exception ignored){}
        if(concrete){ArrayList<String> focused=new ArrayList<>();for(String s:sources)if(sourceLikelyHasVoice(s,pref))focused.add(s);for(String s:sources)if(!focused.contains(s))focused.add(s);sources=focused;}
        boolean isMobile=false;
        try{App app=App.app();if(app!=null&&app.traffic!=null)isMobile=app.traffic.mobile()||app.traffic.metered();}catch(Exception ignored){}
        ExecutorService pool=Executors.newFixedThreadPool(Math.max(2,Math.min(sources.size()+2,12)));
        CompletionService<Anime> done=new ExecutorCompletionService<>(pool);int jobs=0;
        done.submit(()->{try{Anime yy=yummyJob==null?null:yummyJob.get(10,TimeUnit.SECONDS);if(yy==null)return null;Anime full=details(yy,true);if(full==null||full.blocked||full.episodeList.isEmpty())return null;return full;}catch(Exception e){return null;}});jobs++;
        for(String source:sources){final String src=source;done.submit(()->yoruFindSource(original,shell,src));jobs++;}
        long deadline=System.currentTimeMillis()+(concrete?14000:16000);
        boolean firstFound=false;
        try{
            for(int i=0;i<jobs;i++){
                long left=deadline-System.currentTimeMillis();
                if(left<=0)break;
                Future<Anime> f;
                try{f=done.poll(left,TimeUnit.MILLISECONDS);}
                catch(InterruptedException e){Thread.currentThread().interrupt();break;}
                if(f==null)break;
                try{
                    Anime a=f.get();
                    if(a!=null&&!a.episodeList.isEmpty()&&seen.add(a.source+":"+a.id)){
                        out.add(a);
                        if(!firstFound){
                            firstFound=true;
                            deadline=Math.min(deadline,System.currentTimeMillis()+(isMobile?9000:12000));
                        }
                        if(enoughYoruSources(out,pref,concrete,shell,isMobile))break;
                    }
                }catch(Exception ignored){}
            }
        }finally{
            pool.shutdownNow();
        }
        out.sort(Comparator.comparingInt(a->1000-SourceEngine.score(a.source,a)));return out;
    }
    private boolean enoughYoruSources(ArrayList<Anime> rows,String pref,boolean concrete,Anime shell,boolean isMobile){if(rows==null||rows.isEmpty())return false;int maxEpisodes=0;for(Anime r:rows){if(r!=null&&r.episodeList!=null)maxEpisodes=Math.max(maxEpisodes,playableEpisodes(r));}if(shell!=null&&shell.episodesAired>maxEpisodes&&rows.size()<3)return false;if(!voiceKey(pref).isEmpty()&&hasPreferredVoice(rows,pref)&&rows.size()>=2)return true;if(rows.size()<2)return false;int voices=countVoices(rows);if(voices>=28&&rows.size()>=3)return true;if(isMobile&&voices>=16&&rows.size()>=2)return true;if(concrete&&rows.size()>=4&&voices>=10)return true;return false;}
    private static int countVoices(Collection<Anime> rows){
        if(rows==null)return 0;
        HashSet<String> set=new HashSet<>();
        for(Anime a:rows){
            if(a==null||a.episodeList==null)continue;
            for(Anime.Episode e:a.episodeList){
                if(e==null)continue;
                for(Anime.Variant v:e.variants){
                    if(v==null)continue;
                    String k=voiceKey(v.name);
                    if(!k.isEmpty())set.add(k);
                }
            }
        }
        return set.size();
    }
    private boolean hasPreferredVoice(ArrayList<Anime> rows,String pref){if(rows==null||voiceKey(pref).isEmpty())return false;for(Anime a:rows)if(hasPreferredVoice(a,pref))return true;return false;}
    private boolean hasPreferredVoice(Anime a,String pref){if(a==null||voiceKey(pref).isEmpty())return false;if(voiceMatches(pref,sourceVoice(a.source)))return true;for(Anime.Episode e:a.episodeList)for(Anime.Variant v:e.variants){String label=(v==null?"":v.name+" "+v.displayName+" "+v.player);if(voiceMatches(pref,label))return true;}return false;}
    private boolean sourceLikelyHasVoice(String source,String voice){String key=voiceKey(voice),s=SourceEngine.sourceId(source);if(key.isEmpty())return true;if(key.equals(Src.u(127)))return s.equals(Src.u(127))||s.equals("yummy")||s.equals("anixsekai")||s.equals(Src.u(124));if(key.equals(Src.u(128)))return s.equals(Src.u(128))||s.equals("yummy")||s.equals(Src.u(124));if(key.equals(Src.u(135)))return s.equals(Src.u(135))||s.equals("yummy")||s.equals(Src.u(124));if(key.equals(Src.u(125)))return s.equals(Src.u(125))||s.equals("animelib")||s.equals("animelib4k")||s.equals("yummy");return s.equals("yummy")||s.equals("anixsekai")||s.equals(Src.u(124))||s.equals("animetka");}
    public Anime refreshAllVoices(Anime base)throws Exception{
        TaskQueue.check();
        if(!Anime.valid(base))return base;
        Anime shell=yoruShell(base);
        YoruCache db=App.app()==null?null:App.app().cache;
        Anime cached=db!=null?db.detail(base,24*60*60*1000L):null;
        Future<Anime> yummyJob=ENRICH.submit(()->{try{return findYummy(base);}catch(Exception e){return null;}});
        ArrayList<Anime> found=yoruFoundSources(base,shell,yummyJob);
        LinkedHashMap<String,Anime.Episode> map=new LinkedHashMap<>();
        if(cached!=null)for(Anime.Episode e:cached.episodeList)if(e!=null)map.put(episodeParam(e.number),e);
        if(base.episodeList!=null)for(Anime.Episode e:base.episodeList)if(e!=null){
            String key=episodeParam(e.number);
            Anime.Episode existing=map.get(key);
            if(existing==null){map.put(key,e);}
            else{for(Anime.Variant v:e.variants)addVariant(existing,v);}
        }
        for(Anime source:found)mergeYoruEpisodes(map,source);
        try{Anime y=yummyJob.get(3000,TimeUnit.MILLISECONDS);if(y!=null)fillYoruMeta(shell,y);}catch(Exception ignored){}
        if(!map.isEmpty()){
            shell.episodeList.clear();
            shell.episodeList.addAll(map.values());
            shell.episodeList.sort(Comparator.comparingDouble(e->e.number));
            shell.episodes=Math.max(shell.episodes,shell.episodeList.size());
            shell.episodesAired=Math.max(shell.episodesAired,Anime.maxPlayableEpisode(shell.episodeList));
        }
        final Anime sweepShell=shell, sweepBase=base;
        ENRICH.execute(()->{try{silentSweep(sweepShell,sweepBase);}catch(Exception ignored){}});
        shell.episodesAired=Math.max(shell.episodesAired,Anime.maxPlayableEpisode(shell.episodeList));
        shell.episodes=Math.max(shell.episodes,shell.episodesAired);
        try{appendFutureEpisodes(shell);}catch(Exception ignored){}
        try{applyEpisodeVisuals(shell);}catch(Exception ignored){}
        try{fillYoruMeta(shell,base);}catch(Exception ignored){}
        if(db!=null&&!shell.episodeList.isEmpty()){
            int newVoices=countVoices(shell);
            int oldVoices=cached==null?0:countVoices(cached);
            if(newVoices>=oldVoices)db.detail(shell);
        }
        return remember(shell);
    }
private void silentSweep(Anime a,Anime base){if(a==null)return;HashSet<String> vSet=new HashSet<>();for(Anime.Episode e:a.episodeList){if(e==null)continue;for(Anime.Variant v:e.variants){if(v==null)continue;String k=voiceKey(v.name);if(!k.isEmpty())vSet.add(k);}}long deadline=System.currentTimeMillis()+10000;ArrayList<String> order=null;try{order=SourceEngine.discoveryOrder(base==null?a:base,null);}catch(Exception e){return;}if(order==null)return;LinkedHashMap<String,Anime.Episode> map=new LinkedHashMap<>();for(Anime.Episode e:a.episodeList){if(e==null)continue;map.put(episodeParam(e.number),e);}ArrayList<String> sweep=new ArrayList<>();for(String source:order){if(source==null||source.equals("yoru")||sweep.contains(source))continue;sweep.add(source);}boolean addedAny=false;if(!sweep.isEmpty()){java.util.concurrent.ExecutorService sweepPool=java.util.concurrent.Executors.newFixedThreadPool(Math.max(2,Math.min(sweep.size(),4)));java.util.concurrent.CompletionService<Anime> sweepDone=new java.util.concurrent.ExecutorCompletionService<>(sweepPool);try{for(String source:sweep){final String src=source;sweepDone.submit(()->{try{return findPlayableSource(a,src);}catch(Exception ignored){return null;}});}for(int i=0;i<sweep.size();i++){long left=deadline-System.currentTimeMillis();if(left<=0)break;java.util.concurrent.Future<Anime> f;try{f=sweepDone.poll(left,java.util.concurrent.TimeUnit.MILLISECONDS);}catch(InterruptedException ie){Thread.currentThread().interrupt();break;}if(f==null)break;Anime got=null;try{got=f.get();}catch(Exception ignored){}if(got==null||got.episodeList.isEmpty())continue;try{if(playableEpisodes(got)<=0)continue;}catch(Exception ignored){continue;}LinkedHashMap<String,Anime.Episode> local=new LinkedHashMap<>();try{mergeYoruEpisodes(local,got);}catch(Exception ignored){continue;}if(local.isEmpty())continue;addedAny=true;for(java.util.Map.Entry<String,Anime.Episode> entry:local.entrySet()){Anime.Episode mine=map.get(entry.getKey());if(mine==null)map.put(entry.getKey(),entry.getValue());else{for(Anime.Variant v:entry.getValue().variants)addVariant(mine,v);mine.variants.sort(Comparator.comparingInt(v->SourceEngine.variantRank(v)));if(mine.poster==null||mine.poster.isEmpty())mine.poster=entry.getValue().poster;mine.duration=Math.max(mine.duration,entry.getValue().duration);if(mine.openingEnd<=0&&entry.getValue().openingEnd>0){mine.openingStart=entry.getValue().openingStart;mine.openingEnd=entry.getValue().openingEnd;}}}}}finally{sweepPool.shutdownNow();}}if(addedAny){a.episodeList.clear();a.episodeList.addAll(map.values());a.episodeList.sort(Comparator.comparingDouble(e->e.number));a.episodes=Math.max(a.episodes,a.episodeList.size());try{a.episodesAired=Math.max(a.episodesAired,Anime.maxPlayableEpisode(a.episodeList));a.episodes=Math.max(a.episodes,a.episodesAired);}catch(Exception ignored){}try{appendFutureEpisodes(a);}catch(Exception ignored){}try{applyEpisodeVisuals(a);}catch(Exception ignored){}try{remember(a);}catch(Exception ignored){}YoruCache db=App.app()==null?null:App.app().cache;if(db!=null)try{db.detail(a);}catch(Exception ignored){}}}
    private Anime yoruFindSource(Anime original,Anime shell,String source){long started=System.currentTimeMillis();try{Anime candidate;if(source.equals("yummy"))candidate=findYummy(shell);else if(source.equals(Src.u(124)))candidate=kodikShell(shell);else if(source.equals("anixsekai"))candidate=findAnix(shell);else if(source.equals(Src.u(125)))candidate=findAniLiberty(shell);else if(source.equals("hanime"))candidate=findHanime(shell);else if(source.equals("animelib"))candidate=findAniLib(shell);else if(source.equals("animelib4k")){candidate=findAniLib(shell);if(candidate!=null)candidate.source="animelib4k";}else if(source.equals("animetka")||source.equals(Src.u(127))||source.equals(Src.u(128))||source.equals(Src.u(135)))candidate=searchSource(shell,source);else candidate=searchSource(shell,source);if(candidate==null&&original!=null&&!original.source.equals("yoru")&&original.source.equals(source))candidate=original;if(candidate==null){return null;}Anime full=(!candidate.episodeList.isEmpty()&&playableEpisodes(candidate)>0)?candidate:details(candidate,true);if(full.blocked||full.episodeList.isEmpty()){return null;}SourceEngine.record(source,true,System.currentTimeMillis()-started,full.episodeList.size(),SourceEngine.optionCount(full),SourceEngine.maxQuality(full));return full;}catch(Exception e){return null;}}
    private void mergeYoruEpisodes(LinkedHashMap<String,Anime.Episode> map,Anime source){
        String route=downloadSourceName(source.source);
        if(route.equalsIgnoreCase("Tsuyu")||route.equalsIgnoreCase("прямой поток")||route.equalsIgnoreCase("direct"))route="Основной поток";
        for(Anime.Episode e:source.episodeList){
            if(e==null||e.number<0||!Double.isFinite(e.number))continue;
            ArrayList<Anime.Variant> variants=new ArrayList<>();
            String baseVoice=sourceVoice(source.source);
            for(Map.Entry<Integer,String> stream:e.streams.entrySet()){
                String url=safeUrl(stream.getValue());
                if(url.isEmpty())continue;
                String sv=baseVoice.isEmpty()?(e.name.isEmpty()||e.name.equalsIgnoreCase("прямой поток")||e.name.equalsIgnoreCase("Tsuyu Direct")||e.name.equalsIgnoreCase("null")?"Оригинал":e.name):baseVoice;
                Anime.Variant v=new Anime.Variant(sv,route,url);
                v.duration=e.duration;
                v.openingStart=e.openingStart;
                v.openingEnd=e.openingEnd;
                v.displayName=sv;
                variants.add(v);
            }
            for(Anime.Variant row:e.variants){
                String url=embed(row.url);
                if(url.isEmpty())continue;
                String rowLabel=cleanLabel(row.name.isEmpty()?row.label():row.name),rowPlayer=cleanLabel(row.player);
                String voice=voiceTitle(rowLabel);
                if(voice.isEmpty())voice=sourceVoice(source.source);
                if(voice.isEmpty())voice=cleanLabel(row.name);
                if(voice.isEmpty())voice=cleanLabel(row.displayName);
                if(voice.isEmpty()||voice.equalsIgnoreCase("null")||voice.equalsIgnoreCase("undefined")){
                    String rn=downloadSourceName(source.source);
                    voice=(rn.isEmpty()||rn.equalsIgnoreCase("Tsuyu")||rn.equalsIgnoreCase("прямой поток"))?"Озвучка":"Озвучка ("+rn+")";
                }
                Anime.Variant v=new Anime.Variant(voice,rowPlayer.isEmpty()?route:route+" · "+rowPlayer,url);
                v.duration=row.duration;
                v.openingStart=row.openingStart;
                v.openingEnd=row.openingEnd;
                v.displayName=voice;
                variants.add(v);
            }
            if(variants.isEmpty())continue;
            String key=episodeParam(e.number);
            Anime.Episode ep=map.get(key);
            if(ep==null){
                ep=new Anime.Episode();
                ep.id="yoru-"+key;
                ep.number=e.number;
                ep.name="";
                ep.lazy="yoru";
                ep.future=false;
                map.put(key,ep);
            }
            ep.future=false;
            if(ep.poster.isEmpty()&&e.poster!=null&&!e.poster.isEmpty())ep.poster=e.poster;
            ep.duration=Math.max(ep.duration,e.duration);
            if(ep.openingEnd<=0&&e.openingEnd>0){
                ep.openingStart=e.openingStart;
                ep.openingEnd=e.openingEnd;
            }
            for(Anime.Variant v:variants)addVariant(ep,v);
            ep.variants.sort(Comparator.comparingInt(v->SourceEngine.variantRank(v)));
        }
    }
    private void loadYoruEpisode(Anime.Episode ep)throws Exception{if("yoru-ready".equals(ep.resolverUrl))return;ArrayList<Anime.Variant> snap;boolean hasStreams;synchronized(ep){hasStreams=!ep.streams.isEmpty();if(ep.variants.isEmpty()&&hasStreams){ep.resolverUrl="yoru-ready";return;}snap=new ArrayList<>(ep.variants);}ArrayList<Anime.Variant> sorted=SourceEngine.sortVariants(snap);ArrayList<Anime.Variant> keep=new ArrayList<>();collectYoruVariants(sorted,keep,"",false);if(keep.isEmpty()&&!hasStreams&&ep.resolverUrl.isEmpty()){Anime target=findParentAnime(ep);if(target!=null){rescueEpisodeFromSources(target,ep,ep.number);synchronized(ep){snap=new ArrayList<>(ep.variants);hasStreams=!ep.streams.isEmpty();}sorted=SourceEngine.sortVariants(snap);collectYoruVariants(sorted,keep,"",false);}}if(keep.isEmpty()&&!hasStreams&&ep.resolverUrl.isEmpty())throw new IOException("Tsuyu пока не нашёл доступные озвучки для этой серии");if(!keep.isEmpty()){synchronized(ep){ep.variants.clear();for(Anime.Variant v:keep)addVariant(ep,v);ep.variants.sort(Comparator.comparingInt(v->SourceEngine.variantRank(v)));}}ep.resolverUrl="yoru-ready";}
    private static void collectYoruVariants(ArrayList<Anime.Variant> sorted,ArrayList<Anime.Variant> keep,String preferred,boolean strict){
        LinkedHashMap<String,Integer> perVoice=new LinkedHashMap<>();
        for(Anime.Variant v:sorted){
            if(v==null)continue;
            String label=v.name+" "+v.displayName+" "+v.player;
            if(strict&&!voiceMatches(preferred,label))continue;
            String voice=voiceTitle(v.name.isEmpty()?v.label():v.name);
            if(voice.isEmpty())voice=voiceTitle(v.displayName);
            if(voice.isEmpty())voice=cleanLabel(v.name);
            if(voice.isEmpty())voice=cleanLabel(v.displayName);
            if(voice.isEmpty()||voice.equalsIgnoreCase("null")||voice.equalsIgnoreCase("undefined")||voice.equalsIgnoreCase("прямой поток")||voice.equalsIgnoreCase("Tsuyu Direct")||"Дорожка без названия".equalsIgnoreCase(voice)||"без дорожки".equalsIgnoreCase(voice)||"без озвучки".equalsIgnoreCase(voice))voice="Оригинал";
            String key=voiceKey(voice);
            if(key.isEmpty()){key=voice;}
            int count=perVoice.getOrDefault(key,0);
            if(count>=25)continue;
            perVoice.put(key,count+1);
            Anime.Variant copy=copyVariant(v);
            copy.name=voice;
            keep.add(copy);
        }
    }
    private static Anime.Variant copyVariant(Anime.Variant v){
        String cName=cleanLabel(v.name);
        if(cName.isEmpty()||cName.equalsIgnoreCase("null")||cName.equalsIgnoreCase("undefined")||cName.equalsIgnoreCase("Tsuyu")||cName.equalsIgnoreCase("прямой поток")||cName.equalsIgnoreCase("direct"))cName=voiceTitle(v.displayName);
        if(cName.isEmpty()||cName.equalsIgnoreCase("null")||cName.equalsIgnoreCase("undefined")||cName.equalsIgnoreCase("Tsuyu")||cName.equalsIgnoreCase("прямой поток")||cName.equalsIgnoreCase("direct"))cName="Озвучка";
        String player=v.player==null?"":v.player.trim();
        if(player.isEmpty()||player.equalsIgnoreCase("null")||player.equalsIgnoreCase("undefined"))player="Вариант";
        Anime.Variant copy=new Anime.Variant(cName,player,v.url);
        copy.displayName=cleanLabel(v.displayName);
        if(copy.displayName.isEmpty()||copy.displayName.equalsIgnoreCase("null")||copy.displayName.equalsIgnoreCase("undefined"))copy.displayName=cName;
        copy.duration=v.duration;
        copy.openingStart=v.openingStart;
        copy.openingEnd=v.openingEnd;
        return copy;
    }
    private static int yoruSourceRank(String source){if("yummy".equals(source))return 0;if("anixsekai".equals(source))return 1;if(Src.u(125).equals(source))return 2;if(Src.u(128).equals(source))return 3;if(Src.u(200).equals(source))return 4;if(Src.u(124).equals(source))return 5;if(Src.u(127).equals(source))return 6;if(Src.u(135).equals(source))return 7;return 20;}
    private static int yoruVariantRank(Anime.Variant v){String p=((v==null?"":v.player)+" "+(v==null?"":v.name)+" "+(v==null?"":v.displayName)).toLowerCase(Locale.ROOT);int source=p.contains(Src.u(131))?0:p.contains("anix")?1:p.contains(Src.u(125))||p.contains("aniliberty")?2:p.contains(Src.u(128))?3:p.contains(Src.u(200))?4:p.contains(Src.u(124))?5:p.contains(Src.u(127))?6:10;int player=p.contains("cvh")||p.contains("cdnvideohub")?0:p.contains(Src.u(133))?1:p.contains("vk")||p.contains("вконт")?2:p.contains(Src.u(277))?3:p.contains("zedfilm")||p.contains("hlamer")?4:p.contains(Src.u(126))?5:p.contains(Src.u(132))?6:10;return source*100+player;}
    public ArrayList<AiringItem> airingSchedule(int days)throws Exception{return CalendarApi.airingSchedule(days,null,this);}
    public ArrayList<AiringItem> airingSchedule(int days,List<Anime> focus)throws Exception {return CalendarApi.airingSchedule(days,focus,this);}

    private Anime.Page animetkaCatalog(String search,int page,Filter f)throws Exception{Anime.Page out=new Anime.Page();out.page=page;String q=search==null?"":search.trim();int limit=24,offset=Math.max(0,(page-1)*limit);String url=q.isEmpty()?query(Src.u(26),params("limit",String.valueOf(limit),"offset",String.valueOf(offset))):query(Src.u(25),params("name",q,"limit",String.valueOf(limit),"offset",String.valueOf(offset)));JSONArray rows=new JSONArray(request(url,"GET",null,false,animetkaHeaders()));if(rows.length()==0&&!q.isEmpty())rows=new JSONArray(request(query(Src.u(25),params("q",q,"limit",String.valueOf(limit),"offset",String.valueOf(offset))),"GET",null,false,animetkaHeaders()));int end=Math.min(rows.length(),limit);for(int i=0;i<end;i++){Anime a=animetkaAnime(rows.getJSONObject(i));if(Anime.valid(a))out.items.add(remember(a));}out.more=rows.length()==limit;return out;}
    private Anime animetkaDetails(Anime base,boolean episodes)throws Exception{JSONObject d=new JSONObject(request(Src.u(23)+enc(base.id),"GET",null,false,animetkaHeaders()));Anime a=animetkaAnime(d);if(!Anime.valid(a)){a=Anime.from(base.json());a.source=Src.u(200);}JSONArray rel=d.optJSONArray("franchise");for(int i=0;rel!=null&&i<rel.length();i++){JSONObject r=rel.optJSONObject(i);if(r!=null){Anime item=animetkaAnime(r);if(Anime.valid(item)&&!item.id.equals(a.id))a.related.add(remember(item));}}if(episodes){LinkedHashMap<String,Anime.Episode> map=new LinkedHashMap<>();JSONObject lm=d.optJSONObject("AnilibriaMapping");JSONArray le=lm==null?null:lm.optJSONArray("episodes");for(int i=0;le!=null&&i<le.length();i++){JSONObject e=le.optJSONObject(i);if(e==null)continue;double n=e.optDouble("ordinal",i+1);String key=episodeParam(n);Anime.Episode ep=map.get(key);if(ep==null){ep=new Anime.Episode();ep.id=a.id+"-"+key;ep.number=n;ep.name=e.optString("name","");map.put(key,ep);}if(ep.name.isEmpty())ep.name=Src.u(139);ep.duration=e.optInt("duration",ep.duration);putStream(ep,480,e.optString("hls_480"));putStream(ep,720,e.optString("hls_720"));putStream(ep,1080,e.optString("hls_1080"));JSONObject op=e.optJSONObject("opening");if(op!=null){ep.openingStart=op.optInt("start",ep.openingStart);ep.openingEnd=op.optInt("stop",ep.openingEnd);}}JSONArray rows=d.optJSONArray("Animes");int material=parseInt(a.id);HashMap<Integer,String> names=animetkaTranslationNames(material,d,rows);for(int i=0;rows!=null&&i<rows.length();i++){JSONObject row=rows.optJSONObject(i);if(row==null)continue;String link=embed(row.optString("link"));if(link.isEmpty())continue;int tid=row.optInt("translation",0),count=Math.max(row.optInt("episodes_total",0),row.optInt("episodes_aired",0));if(count<=0)count=a.episodes>0?a.episodes:1;if(row.optString(Src.u(159)).startsWith("movie-")||Uri.parse(link).getPath()!=null&&Uri.parse(link).getPath().startsWith("/video/"))count=1;count=Math.max(1,Math.min(250,count));String voice=names.get(tid);if(voice==null||voice.isEmpty())voice=resolveTranslation(tid);if(voice==null||voice.isEmpty()){voice=row.optString("translation_title",row.optString("translation_name",row.optString("voice",row.optString("translator",""))));if(voice.isEmpty()&&row.optJSONObject("translation")!=null){JSONObject trObj=row.optJSONObject("translation");voice=trObj.optString("title",trObj.optString("name",""));}}if(voice==null||voice.isEmpty())voice=row.optString("title","");voice=voiceTitle(voice);if(voice==null||voice.isEmpty()||voice.matches("(?iu)^(?:перевод|озвучка|translation|voice)?\\s*\\d+$"))voice=a.studio!=null&&!a.studio.isEmpty()?a.studio:"Озвучка";voice=voiceTitle(voice);if(voice.isEmpty())voice="Озвучка";String q=row.optString("quality","").replace("WEB-DLRip ","").trim();for(int n=1;n<=count;n++){String key=episodeParam(n);Anime.Episode ep=map.get(key);if(ep==null){ep=new Anime.Episode();ep.id=a.id+"-"+key;ep.number=n;map.put(key,ep);}String url=tid>0?animetkaPlaylistUrl(material,tid,n):animetkaEpisodeUrl(link,n);Anime.Variant v=new Anime.Variant(voice,Src.u(138),url);v.displayName=voice+(q.isEmpty()?"":" · "+q);addVariant(ep,v);if(!link.isEmpty()){String fallback=animetkaEpisodeUrl(link,n);if(!fallback.equals(url)){Anime.Variant back=new Anime.Variant(voice,Src.u(138),fallback);back.displayName=v.displayName+" · запасной";addVariant(ep,back);}}}}a.episodeList.clear();a.episodeList.addAll(map.values());a.episodeList.sort(Comparator.comparingDouble(e->e.number));a.episodesAired=Math.max(a.episodesAired,playableEpisodes(a));a.episodes=Math.max(a.episodes,a.episodeList.size());}return remember(a);}
    private HashMap<Integer,String> animetkaTranslationNames(int material,JSONObject detail,JSONArray rows){HashMap<Integer,String> out=new HashMap<>();if(detail!=null){JSONArray list=detail.optJSONArray("translations");if(list==null)list=detail.optJSONArray("translators");if(list==null)list=detail.optJSONArray("translation_list");for(int i=0;list!=null&&i<list.length();i++){JSONObject t=list.optJSONObject(i);if(t!=null){int id=t.optInt("value",t.optInt("id",t.optInt("translation_id",0)));String name=t.optString("name",t.optString("title","")).trim();if(id>0&&!name.isEmpty())out.put(id,name);}}JSONObject obj=detail.optJSONObject("translations");if(obj!=null){Iterator<String> it=obj.keys();while(it.hasNext()){String k=it.next();try{int id=Integer.parseInt(k);String name=obj.optString(k,"").trim();if(id>0&&!name.isEmpty())out.put(id,name);}catch(Exception ignored){}}}}for(int i=0;rows!=null&&i<rows.length();i++){JSONObject row=rows.optJSONObject(i);if(row==null)continue;int tid=row.optInt("translation",0);JSONObject tr=row.optJSONObject("translation");if(tr!=null){int trId=tr.optInt("id",tr.optInt("value",tr.optInt("translation_id",0)));String trName=tr.optString("title",tr.optString("name","")).trim();if(trId>0&&!trName.isEmpty())out.put(trId,trName);}String directName=row.optString("translation_title",row.optString("translation_name",row.optString("voice",row.optString("translator","")))).trim();if(tid>0&&!directName.isEmpty()&&!out.containsKey(tid))out.put(tid,directName);}for(int i=0;rows!=null&&i<rows.length();i++){JSONObject row=rows.optJSONObject(i);if(row==null)continue;int tid=row.optInt("translation",0);if(tid>0&&!out.containsKey(tid)){String known=resolveTranslation(tid);if(!known.isEmpty())out.put(tid,known);}}int missingTid=0;for(int i=0;rows!=null&&i<rows.length();i++){JSONObject row=rows.optJSONObject(i);if(row==null)continue;int tid=row.optInt("translation",0);if(tid>0&&!out.containsKey(tid)){missingTid=tid;break;}}if(material>0&&missingTid>0){try{JSONObject p=new JSONObject(request(query(Src.u(24),params("material",String.valueOf(material),"tid",String.valueOf(missingTid))),"GET",null,false,animetkaHeaders()));JSONArray list=p.optJSONArray("translations");for(int i=0;list!=null&&i<list.length();i++){JSONObject t=list.optJSONObject(i);if(t!=null){int id=t.optInt("value",t.optInt("id",t.optInt("translation_id",0)));String name=t.optString("name",t.optString("title","")).trim();if(id>0&&!name.isEmpty()){out.put(id,name);rememberTranslation(id,name);}}}}catch(Exception ignored){}}return out;}
    private static String animetkaEpisodeUrl(String link,int episode){try{Uri u=Uri.parse(link);String path=u.getPath();if(path!=null&&path.startsWith("/video/"))return link;return u.buildUpon().appendQueryParameter("episode",String.valueOf(episode)).build().toString();}catch(Exception e){return link;}}
    private static String animetkaPlaylistUrl(int material,int tid,int episode){return query(Src.u(24),params("material",String.valueOf(material),"tid",String.valueOf(tid),"episode",String.valueOf(episode)));}
    private static void addVariant(Anime.Episode ep,Anime.Variant v){synchronized(ep){for(Anime.Variant old:ep.variants)if(old.url.equals(v.url)&&old.name.equals(v.name)&&old.player.equals(v.player))return;ep.variants.add(v);}}
    private static HashMap<String,String> animetkaHeaders(){HashMap<String,String> h=new HashMap<>();h.put("Accept","application/json,text/plain,*/*");h.put("Accept-Language","ru-RU,ru;q=0.9,en;q=0.5");h.put("Origin",Src.u(21));h.put("Referer",Src.u(22));h.put("User-Agent",Src.u(169));return h;}

    private Anime.Page anidubCatalog(String search,int page)throws Exception{Anime.Page out=new Anime.Page();out.page=page;String q=search==null?"":search.trim();String url=q.isEmpty()?(page<=1?Src.u(59):Src.u(61)+page+"/"):query(Src.u(60),params("do","search","subaction","search","story",q));Document doc=Jsoup.parse(document(url),url);LinkedHashMap<String,Anime> map=new LinkedHashMap<>();for(Element a:doc.select("a[href]")){String href=absolute(url,a.attr("href"));if(href.isEmpty()||href.contains("/user/")||href.contains(Src.u(122))||!Pattern.compile("/(\\d+)-[^/]+\\.html(?:$|[?#])").matcher(href).find())continue;Element scope=cardScope(a);String title=anchorTitle(a);if(title.isEmpty()||title.length()<2||title.matches("[+\\-]?[0-9.]+"))continue;Anime item=anidubShell(href,title,posterFrom(url,scope),scope==null?title:scope.text());if(q.isEmpty()||matchesQuery(item,q))putBetter(map,item);if(map.size()>=24)break;}out.items.addAll(map.values());out.more=q.isEmpty()&&out.items.size()>=18;return out;}
    private Anime anidubDetails(Anime base,boolean episodes)throws Exception{String url=sourceUrl(base);String html=document(url);Document doc=Jsoup.parse(html,url);Anime a=anidubShell(url,heading(doc,base.title),posterFrom(url,doc),doc.text());String desc=descriptionFrom(doc);if(!desc.isEmpty())a.description=desc;for(Element g:doc.select("a[href*=/xfsearch/genre/],a[href*=/genre/]") ){String t=cleanText(g.text());if(!t.isEmpty()&&!a.genres.contains(t))a.genres.add(t);}if(episodes){LinkedHashMap<String,Anime.Episode> map=new LinkedHashMap<>();anidubOptions(doc,html,url,"sel",Src.u(150),map,a.id);anidubOptions(doc,html,url,"sel2",Src.u(142),map,a.id);anidubOptions(doc,html,url,"sel3","Stormo",map,a.id);if(map.isEmpty())anidubDirectFallback(a,html,url);else{a.episodeList.clear();a.episodeList.addAll(map.values());a.episodeList.sort(Comparator.comparingDouble(e->e.number));a.episodes=Math.max(a.episodes,a.episodeList.size());}}return remember(a);}



    private void anidubOptions(Document doc,String html,String page,String id,String player,LinkedHashMap<String,Anime.Episode> map,String baseId){for(Element o:doc.select("#"+id+" option"))anidubOption(page,player,o.attr("value"),o.text(),map,baseId);Matcher box=Pattern.compile("<select[^>]+id=[\\\"']"+Pattern.quote(id)+"[\\\"'][^>]*>(.*?)</select>",Pattern.CASE_INSENSITIVE|Pattern.DOTALL).matcher(html);while(box.find()){Matcher m=Pattern.compile("<option[^>]+value=[\\\"']([^\\\"']+)[\\\"'][^>]*>(.*?)</option>",Pattern.CASE_INSENSITIVE|Pattern.DOTALL).matcher(box.group(1));while(m.find())anidubOption(page,player,unescape(m.group(1)),plain(m.group(2)),map,baseId);}}
    private void anidubOption(String page,String suggested,String value,String label,LinkedHashMap<String,Anime.Episode> map,String baseId){String v=unescape(value);if(v.isEmpty())return;int cut=v.lastIndexOf('|');String raw=cut>0?v.substring(0,cut):v,num=cut>0?v.substring(cut+1):label;String provider=absolute(page,raw);if(provider.isEmpty())return;double n=numberIn(num+" "+label,map.size()+1);if(n<=0||!Double.isFinite(n))n=map.size()+1;String key=episodeParam(n);Anime.Episode ep=map.get(key);if(ep==null){ep=new Anime.Episode();ep.id=baseId+"-"+key;ep.number=n;ep.name=Src.u(142);ep.lazy=Src.u(127);map.put(key,ep);}String h=hostName(provider).toLowerCase(Locale.ROOT),p=suggested;if(h.contains(Src.u(132)))p=Src.u(150);else if(h.contains("stormo"))p="Stormo";else if(h.contains("ladony")||provider.contains("vid.php"))p=Src.u(142);Anime.Variant variant=new Anime.Variant(Src.u(142),p,provider);variant.displayName="AniDUB · "+p;addVariant(ep,variant);}
    private void anidubDirectFallback(Anime a,String html,String page){Matcher m=Pattern.compile("https?:\\\\?/\\\\?/[^\\\"'<>\\s]+?(?:\\.m3u8|\\.mp4|\\.mpd)[^\\\"'<>\\s]*",Pattern.CASE_INSENSITIVE).matcher(html);Anime.Episode ep=null;while(m.find()){String safe=safeUrl(m.group().replace("\\/","/"));if(safe.isEmpty())continue;if(ep==null){ep=new Anime.Episode();ep.id=a.id+"-1";ep.number=1;ep.name=Src.u(142);a.episodeList.add(ep);}putStream(ep,VideoResolver.qualityOf(safe),safe);}if(ep!=null){a.episodes=Math.max(a.episodes,1);return;}Matcher iframe=Pattern.compile("<(?:iframe|embed)[^>]+src=[\\\"']([^\\\"']+)[\\\"']",Pattern.CASE_INSENSITIVE).matcher(html);while(iframe.find()){String u=embed(absolute(page,iframe.group(1)));if(u.isEmpty())continue;if(ep==null){ep=new Anime.Episode();ep.id=a.id+"-1";ep.number=1;ep.name=Src.u(142);ep.lazy=Src.u(127);a.episodeList.add(ep);}Anime.Variant v=new Anime.Variant(Src.u(142),hostName(u),u);v.displayName="AniDUB · "+hostName(u);addVariant(ep,v);}if(ep!=null)a.episodes=Math.max(a.episodes,1);}
    private static boolean badTitle(String title){String t=title==null?"":title.trim();if(t.length()<2||t.length()>120)return true;if(!Pattern.compile("[\\p{L}]").matcher(t).find())return true;String compact=t.replaceAll("[\\s_.-]","");boolean cyr=Pattern.compile("[А-Яа-яЁё]").matcher(t).find();boolean token=compact.length()>18&&compact.matches("[A-Za-z0-9+/=_]+")&&compact.matches(".*[0-9+/=_].*");return token&&!cyr;}
    private static Anime anidubShell(String url,String title,String poster,String meta){Anime a=new Anime();a.source=Src.u(127);Matcher m=Pattern.compile("/(\\d+)-[^/]+\\.html").matcher(url);a.id=m.find()?m.group(1):stableId(url);a.alias=safeUrl(url);fillNames(a,title);a.poster=safeUrl(poster);a.year=yearIn(meta);a.episodes=episodesIn(meta+" "+title);a.status=meta!=null&&meta.toLowerCase(Locale.ROOT).contains("онгоинг")?"ongoing":"released";return a;}
    private static void fillNames(Anime a,String title){String t=cleanTitle(title);if(t.isEmpty())t="Аниме";String[] parts=t.split("\\s*/\\s*",2);a.title=parts[0].trim();if(parts.length>1)a.original=parts[1].replaceAll("\\s*\\[[^\\]]*\\]\\s*$","").trim();}
    private static String cleanTitle(String raw){String t=plain(raw).replace('\u00a0',' ').trim();if(t.contains("\n"))for(String row:t.split("\\r?\\n")){row=row.trim();if(row.length()>1){t=row;break;}}t=t.replaceAll("\\s+"," ").trim();t=t.replaceFirst("(?iu)^смотреть\\s+","").replaceFirst("(?iu)^постер\\s+аниме\\s+","");t=t.replaceAll("(?iu)\\s+все\\s+серии(?:\\s+и\\s+сезоны)?$","");t=t.replaceAll("\\s*\\[[^\\]]*\\]\\s*$","");return t.trim();}
    private static String cleanText(String raw){return plain(raw).replace('\u00a0',' ').replaceAll("\\s+"," ").trim();}
    private static String anchorTitle(Element a){String[] values={a.attr("title"),a.select("img[alt]").attr("alt"),a.ownText(),a.text()};for(String v:values){String t=cleanTitle(v);if(!t.isEmpty()&&!t.equalsIgnoreCase("смотреть")&&!t.matches("[+\\-]?[0-9.]+"))return t;}return "";}
    private static Element cardScope(Element a){Element s=a;for(int i=0;i<5&&s!=null;i++){String cls=s.className().toLowerCase(Locale.ROOT);if(cls.contains("short")||cls.contains("th-")||cls.contains("item")||cls.contains("movie")||cls.contains("anime")||cls.contains("story")||!s.select("img[src]").isEmpty())return s;s=s.parent();}return a.parent()==null?a:a.parent();}
    private static String posterFrom(String base,Element scope){if(scope==null)return "";String best="";for(Element img:scope.select("img[src],img[data-src],img[data-original]")){String src=first(first(img.attr("data-src"),img.attr("data-original")),img.attr("src"));String safe=absolute(base,src);String low=safe.toLowerCase(Locale.ROOT);if(safe.isEmpty()||low.contains("logo")||low.contains("banner")||low.contains("avatar")||low.contains("transparent"))continue;best=safe;if(low.contains("poster")||low.contains("uploads/posts")||low.contains("previews"))break;}if(!best.isEmpty())return best;Matcher bg=Pattern.compile("url\\(['\\\"]?([^)'\\\"]+)",Pattern.CASE_INSENSITIVE).matcher(scope.attr("style"));return bg.find()?absolute(base,bg.group(1)):"";}
    private static String heading(Document doc,String fallback){for(Element h:doc.select("h1,h2,h3")){String t=cleanTitle(h.text());String l=t.toLowerCase(Locale.ROOT);if(t.length()>2&&!l.startsWith("описание")&&!l.contains("комментар")&&!l.contains("смотреть онлайн"))return t;}String title=cleanTitle(doc.title());return title.isEmpty()?fallback:title.replaceAll("(?iu)\\s+смотреть.*$","").trim();}
    private static String descriptionFrom(Document doc){for(String sel:new String[]{"[itemprop=description]",".description",".full-text",".story",".quote",".entry","p"})for(Element e:doc.select(sel)){String t=cleanText(e.text());String l=t.toLowerCase(Locale.ROOT);if(t.length()>80&&!l.contains("зарегистриру")&&!l.contains("комментар")&&!l.contains("донат"))return t.length()>1200?t.substring(0,1200):t;}return "";}
    private void putBetter(LinkedHashMap<String,Anime> map,Anime a){if(!Anime.valid(a))return;Anime old=map.get(a.id);if(old==null||a.title.length()<old.title.length()||old.poster.isEmpty()&&!a.poster.isEmpty())map.put(a.id,remember(a));}
    static boolean matchesQuery(Anime a,String q){return SearchEngine.matches(a,q);}
    private static String sourceUrl(Anime base)throws Exception{String u=safeUrl(base.alias);if(!u.isEmpty())return u;throw new IOException("У каталога нет адреса страницы");}
    private static String stableId(String value){long h=Integer.toUnsignedLong((value==null?"":value).hashCode());return String.valueOf(1000000000L+h%8999999999L);}
    private static int yearIn(String text){Matcher m=Pattern.compile("(?:^|[^0-9])((?:19|20)[0-9]{2})(?:[^0-9]|$)").matcher(text==null?"":text);try{return m.find()?Integer.parseInt(m.group(1)):0;}catch(Exception e){return 0;}}
    private static int episodesIn(String text){String s=text==null?"":text;String[] patterns={"из\\s*(\\d{1,4})","(\\d{1,4})\\s*сер(?:ия|ии|ий)","Серии?:\\s*[^0-9]*(\\d{1,4})"};for(String p:patterns){Matcher m=Pattern.compile(p,Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE).matcher(s);if(m.find())try{return Integer.parseInt(m.group(1));}catch(Exception ignored){}}return 0;}
    private static String episodeTitle(String text,int fallback){String t=cleanText(text);if(t.isEmpty())return "Серия "+fallback;t=t.replaceFirst("(?iu)^смотреть\\s+","");return t.length()>120?t.substring(0,120):t;}
    private static String latinSlug(String text){String s=(text==null?"":text).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+","-").replaceAll("^-+|-+$","");return s.matches(".*[a-z].*")?s:"";}
    private static String findText(String input,String regex){Matcher m=Pattern.compile(regex,Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE|Pattern.DOTALL).matcher(input==null?"":input);return m.find()?cleanText(unescape(m.group(1))):"";}
    private static String unescape(String s){return s==null?"":s.replace("&quot;","\"").replace("&#34;","\"").replace("&#039;","'").replace("&amp;","&").replace("\\/","/");}


    private Anime.Page anixCatalog(String search,int page,Filter f)throws Exception{Anime.Page out=new Anime.Page();out.page=page;String q=search==null?"":search.trim();JSONObject body=new JSONObject();body.put("sort",f!=null&&"POPULARITY".equals(f.sort)?2:1);body.put("age_rating",new JSONArray());body.put("genres",new JSONArray());body.put("years",new JSONArray());body.put("seasons",new JSONArray());body.put("types",new JSONArray());body.put("statuses",new JSONArray());body.put("countries",new JSONArray());if(!q.isEmpty()){body.put("search",q);body.put("query",q);body.put("title",q);}if(f!=null&&!f.year.isEmpty())body.getJSONArray("years").put(parseInt(f.year));JSONObject root=anixPost("/filter/"+Math.max(0,page-1),body);JSONArray rows=firstArray(root,"releases","content","data","list","items");for(int i=0;rows!=null&&i<rows.length();i++){JSONObject row=rows.optJSONObject(i);if(row==null)continue;Anime a=anixAnime(row);if(Anime.valid(a)&&(q.isEmpty()||matchesQuery(a,q)))out.items.add(remember(a));if(out.items.size()>=24)break;}out.more=rows!=null&&rows.length()>=24;return out;}
    private Anime anixDetails(Anime base,boolean episodes)throws Exception{
        JSONObject root=anixGet("/release/"+enc(base.id));
        JSONObject row=firstObject(root,"release","data","item");
        Anime a=row==null?Anime.from(base.json()):anixAnime(row);
        if(!Anime.valid(a)){
            a=Anime.from(base.json());
            a.source=Src.u(202);
        }
        if(episodes){
            LinkedHashMap<String,Anime.Episode> map=new LinkedHashMap<>();
            JSONArray types=firstArray(anixGet("/episode/"+enc(a.id)),"types","data","items");
            ArrayList<JSONObject> list=new ArrayList<>();
            for(int i=0;types!=null&&i<types.length();i++){
                JSONObject t=types.optJSONObject(i);
                if(t==null)continue;
                String raw=t.optString("name",t.optString("title","")).trim();
                if(raw.isEmpty())continue;
                list.add(t);
            }
            String pref="";boolean strict=false;
            try{pref=App.app().store.voicePreference();strict=false;}catch(Exception ignored){}
            final String wanted=pref;
            list.sort((x,y)->{
                String xv=voiceTitle(x.optString("name",x.optString("title",""))),yv=voiceTitle(y.optString("name",y.optString("title","")));
                int xs=!wanted.isEmpty()&&voiceMatches(wanted,xv)?0:1,ys=!wanted.isEmpty()&&voiceMatches(wanted,yv)?0:1;
                if(xs!=ys)return xs-ys;
                int xc=x.optInt("episodes_count",0),yc=y.optInt("episodes_count",0);
                return yc-xc;
            });
            int limit=40;
            ArrayList<JSONObject> targets=new ArrayList<>();
            for(JSONObject type:list){
                int typeId=type.optInt("id",0);
                if(typeId<=0)continue;
                String raw=type.optString("name",type.optString("title","")).trim();
                String voice=voiceTitle(raw);
                if(voice.isEmpty())voice=cleanLabel(raw);
                if(voice.isEmpty())voice=raw;
                if(strict&&!voiceMatches(pref,voice))continue;
                targets.add(type);
                if(targets.size()>=limit)break;
            }
            if(!targets.isEmpty()){
                final String anixId=a.id;
                ExecutorService anixPool=Executors.newFixedThreadPool(Math.min(6,Math.max(1,targets.size())));
                ArrayList<Future<List<Map.Entry<String,Anime.Variant>>>> anixTasks=new ArrayList<>();
                for(JSONObject type:targets){
                    final int typeId=type.optInt("id",0);
                    final String raw=type.optString("name",type.optString("title","")).trim();
                    String v=voiceTitle(raw);if(v.isEmpty())v=cleanLabel(raw);if(v.isEmpty())v=raw;final String voice=v;
                    anixTasks.add(anixPool.submit(()->{
                        List<Map.Entry<String,Anime.Variant>> entries=new ArrayList<>();
                        try{
                            JSONObject srcRoot=anixGet("/episode/"+enc(anixId)+"/"+typeId);
                            JSONArray sources=firstArray(srcRoot,"sources","data","items");
                            ArrayList<JSONObject> candidateSources=new ArrayList<>();
                            JSONObject kodik=null;
                            for(int i=0;sources!=null&&i<sources.length();i++){
                                JSONObject s=sources.optJSONObject(i);
                                if(s==null)continue;
                                String sTitle=s.optString("name",s.optString("title","")).toLowerCase(Locale.ROOT);
                                if(s.optInt("id",0)==12||sTitle.contains(Src.u(124))){kodik=s;}else{candidateSources.add(s);}
                            }
                            if(kodik!=null)candidateSources.add(0,kodik);
                            if(candidateSources.isEmpty()&&sources!=null&&sources.length()>0)candidateSources.add(sources.optJSONObject(0));
                            for(int sIdx=0;sIdx<Math.min(candidateSources.size(),2);sIdx++){
                                JSONObject source=candidateSources.get(sIdx);
                                if(source==null)continue;
                                int sourceId=source.optInt("id",0);
                                if(sourceId<=0)continue;
                                String sName=source.optString("name",source.optString("title","AnixSekai"));
                                JSONObject epRoot=anixGet("/episode/"+enc(anixId)+"/"+typeId+"/"+sourceId);
                                JSONArray eps=firstArray(epRoot,"episodes","data","items");
                                for(int i=0;eps!=null&&i<eps.length();i++){
                                    JSONObject e=eps.optJSONObject(i);
                                    if(e==null)continue;
                                    String url=embed(e.optString("url",e.optString("link",e.optString("iframe_url",""))));
                                    if(url.isEmpty())continue;
                                    double n=e.optDouble("position",e.optDouble("episode",e.optDouble("number",i+1)));
                                    if(!Double.isFinite(n)||n<0)n=i+1;
                                    Anime.Variant vr=new Anime.Variant(voice,sName,url);
                                    vr.displayName=voice;
                                    int dur=e.optInt("duration",0);
                                    if(dur>0)vr.duration=dur;
                                    entries.add(new AbstractMap.SimpleEntry<>(episodeParam(n),vr));
                                }
                            }
                        }catch(Exception ignored){}
                        return entries;
                    }));
                }
                try{
                    for(Future<List<Map.Entry<String,Anime.Variant>>> f:anixTasks){
                        try{
                            List<Map.Entry<String,Anime.Variant>> entries=f.get(6000,TimeUnit.MILLISECONDS);
                            if(entries!=null)for(Map.Entry<String,Anime.Variant> en:entries){
                                String key=en.getKey();
                                Anime.Episode ep=map.get(key);
                                if(ep==null){
                                    ep=new Anime.Episode();
                                    ep.id=a.id+"-"+key;
                                    try{ep.number=Double.parseDouble(key);}catch(Exception ex){ep.number=1;}
                                    ep.name=en.getValue().name;
                                    map.put(key,ep);
                                }
                                ep.lazy="anixsekai";
                                ep.duration=Math.max(ep.duration,en.getValue().duration);
                                addVariant(ep,en.getValue());
                            }
                        }catch(Exception ignored){}
                    }
                }finally{
                    anixPool.shutdownNow();
                }
            }
            a.episodeList.clear();
            a.episodeList.addAll(map.values());
            a.episodeList.sort(Comparator.comparingDouble(e->e.number));
            a.episodesAired=Math.max(a.episodesAired,playableEpisodes(a));
            a.episodes=Math.max(a.episodes,a.episodeList.size());
        }
        return remember(a);
    }
    private JSONObject chooseAnixSource(JSONArray sources){JSONObject first=null,kodik=null;for(int i=0;sources!=null&&i<sources.length();i++){JSONObject s=sources.optJSONObject(i);if(s==null)continue;String name=s.optString("name",s.optString("title","")).toLowerCase(Locale.ROOT);if(first==null)first=s;if(s.optInt("id",0)==12||name.contains(Src.u(124))){kodik=s;break;}}return kodik!=null?kodik:first;}
    private Anime findAnix(Anime a)throws Exception{normalizeIds(a);Anime best=null;for(String q:searchTerms(a)){Anime.Page page=anixCatalog(q,1,new Filter());for(Anime item:page.items){if(matchesAnime(item,a))return item;if(best==null&&matchesQuery(item,q))best=item;}}return best;}
    private JSONObject anixGet(String path)throws Exception{Exception last=null;for(String base:ANIX_BASES)try{return anixOk(request(base+path,"GET",null,false,anixHeaders(base)));}catch(Exception e){last=e;}if(last!=null)throw last;throw new IOException("Tsuyu не ответил");}
    private JSONObject anixPost(String path,JSONObject body)throws Exception{Exception last=null;for(String base:ANIX_BASES)try{return anixOk(request(base+path,"POST",body.toString(),false,anixHeaders(base)));}catch(Exception e){last=e;}if(last!=null)throw last;throw new IOException("Tsuyu не ответил");}
    private JSONObject anixOk(String text)throws Exception{JSONObject root=new JSONObject(text);if(root.has("code")&&root.optInt("code",0)!=0)throw new IOException("Tsuyu временно недоступен");return root;}
    private static HashMap<String,String> anixHeaders(String base){HashMap<String,String> h=new HashMap<>();h.put("Accept","application/json");h.put("User-Agent",ANIX_UA);h.put("Origin",base);h.put("Referer",base+"/");h.put("Accept-Language","ru-RU,ru;q=0.9,en;q=0.5");return h;}
    private static JSONArray firstArray(JSONObject root,String...keys){if(root==null)return null;for(String k:keys){JSONArray a=root.optJSONArray(k);if(a!=null)return a;JSONObject o=root.optJSONObject(k);if(o!=null){JSONArray nested=firstArray(o,"releases","content","data","list","items","types","sources","episodes");if(nested!=null)return nested;}}return null;}
    private static JSONObject firstObject(JSONObject root,String...keys){if(root==null)return null;for(String k:keys){JSONObject o=root.optJSONObject(k);if(o!=null)return o;}return null;}
    private static Anime anixAnime(JSONObject j){Anime a=new Anime();a.source=Src.u(202);a.id=j.optString("id",j.optString("releaseId"));a.title=j.optString("title_ru",j.optString("title",j.optString("name","Аниме")));a.original=j.optString("title_original",j.optString("title_en",j.optString("title_alt","")));a.alias=j.optString("alias",j.optString("code",""));a.description=plain(j.optString("description",j.optString("annotation","")));String poster=j.optString("poster",j.optString("image",j.optString("image_url",j.optString("poster_url",j.optString("screenshot","")))));a.poster=anixImage(poster);a.trailerUrl=safeUrl(j.optString("trailer",j.optString("trailer_url",j.optString("youtube_url",""))));addScreenshot(a,anixImage(j.optString("screenshot",j.optString("frame",""))));JSONArray shots=j.optJSONArray("screenshots");for(int i=0;shots!=null&&i<shots.length();i++)addScreenshot(a,anixImage(imageFrom(shots.opt(i))));a.airedDate=j.optString("aired_on",j.optString("release_date",j.optString("date","")));a.year=j.optInt("year",yearIn(j.optString("aired_on",j.optString("season",""))));a.type=kind(j.optString("type",j.optString("category","")));a.status=j.optString("status",j.optString("publish_status",""));a.episodes=j.optInt("episodes_total",j.optInt("episodes_count",j.optInt("episodes",j.optInt("episode_count",0))));a.episodesAired=j.optInt("episodes_aired",j.optInt("episodesAired",0));a.score=j.optDouble("grade",j.optDouble("rating",j.optDouble("score",0)));a.age=j.optInt("age_rating",0)>0?j.optInt("age_rating")+"+":"";a.malId=j.optInt("myanimelist_id",j.optInt("mal_id",j.optInt("malId",0)));a.anilistId=j.optInt("anilist_id",j.optInt("anilistId",0));genres(a,j.optJSONArray("genres"),"name");genres(a,j.optJSONArray("categories"),"name");return a;}
    private static String anixImage(String raw){String s=raw==null?"":raw.trim().replace("\\/","/");if(s.isEmpty()||s.equals("null"))return "";if(s.startsWith("http"))return safeUrl(s);if(s.startsWith("//"))return safeUrl("https:"+s);if(s.startsWith("/"))return safeUrl(Src.u(27)+s);return safeUrl(s);}


    public static int countVoices(Anime a){if(a==null||a.episodeList.isEmpty())return 0;HashSet<String> seen=new HashSet<>();for(Anime.Episode e:a.episodeList){if(e==null)continue;for(Anime.Variant v:e.variants){if(v==null)continue;String k=voiceKey(v.name);if(!k.isEmpty())seen.add(k);}}return seen.size();}
    public String ensureDescription(Anime a){if(a==null)return "";if(!a.description.isEmpty())return a.description;try{int mal=malIdOf(a);if(mal<=0)try{mal=resolveMal(a);}catch(Exception ignored){}if(mal>0){try{Anime q=shikiQuick(mal,a.source);if(q!=null&&!q.description.isEmpty()){a.description=q.description;if(a.poster.isEmpty()&&!q.poster.isEmpty())a.poster=q.poster;return a.description;}}catch(Exception ignored){}try{JSONObject rest=new JSONObject(shikiRest(Src.u(151)+mal));String d=plain(first(rest.optString("description_html",""),first(rest.optString("description",""),rest.optString("description_source",""))));if(!d.isEmpty()&&!d.equals("null")){a.description=d;return d;}}catch(Exception ignored){}}try{Anime y=findYummy(a);if(y!=null&&!y.description.isEmpty()){a.description=y.description;return a.description;}}catch(Exception ignored){}try{Anime al=findAniLib(a);if(al!=null&&!al.description.isEmpty()){a.description=al.description;return a.description;}}catch(Exception ignored){}}catch(Exception ignored){}return a.description;}

    private void enrichSchedule(Anime a){ShikimoriApi.enrichSchedule(a,this);}
    private static int playableEpisodes(Anime a){int n=0;if(a!=null)for(Anime.Episode e:a.episodeList)if(e!=null&&e.isPlayable())n++;return n;}
    private static void appendFutureEpisodes(Anime a){if(a==null||a.episodeList.isEmpty())return;if(a.finished()){for(Anime.Episode e:a.episodeList)if(e!=null)e.future=false;int have=Math.max(a.episodesAired,Anime.maxPlayableEpisode(a.episodeList));if(have>0&&a.episodeList.size()>=have&&a.episodes>have)a.episodes=have;a.episodesAired=Math.max(a.episodesAired,have);return;}double maxAvailable=0;for(Anime.Episode e:a.episodeList){if(e==null)continue;if(e.hasContent()){e.future=false;if(e.number>maxAvailable)maxAvailable=e.number;}}int aired=Math.max(a.episodesAired,(int)Math.ceil(maxAvailable));if(aired<=0){for(Anime.Episode e:a.episodeList){if(e!=null&&e.isPlayable())aired++;}}if(aired<=0)return;a.episodesAired=aired;a.episodes=Math.max(a.episodes,aired);LinkedHashSet<String> have=new LinkedHashSet<>();for(Anime.Episode e:a.episodeList){if(e==null)continue;String key=episodeParam(e.number);have.add(key);if(e.hasContent()){e.future=false;}else if(e.number>aired+0.001){markFuture(e,(int)Math.round(e.number)==aired+1?formatAirDate(a.nextEpisodeAt):"Не вышла");}else{e.future=false;}}int max=a.episodes-aired>24?Math.min(a.episodes,aired+24):a.episodes;for(int n=aired+1;n<=max;n++){String key=episodeParam(n);if(have.contains(key))continue;Anime.Episode ep=new Anime.Episode();ep.id=(a.id==null||a.id.isEmpty()?"future":a.id)+"-future-"+n;ep.number=n;markFuture(ep,n==aired+1?formatAirDate(a.nextEpisodeAt):"Не вышла");a.episodeList.add(ep);}}
    private static void markFuture(Anime.Episode ep,String date){
        if(ep==null)return;
        if(ep.hasContent()||(ep.lazy!=null&&!ep.lazy.isEmpty()&&!"future".equals(ep.lazy))||(ep.resolverUrl!=null&&!ep.resolverUrl.isEmpty()))return;
        String label=date==null||date.trim().isEmpty()?"Дата уточняется":date.trim();
        ep.future=true;
        ep.airDate=label;
        if(ep.name==null||ep.name.isEmpty())ep.name=label;
        if(ep.lazy==null||ep.lazy.isEmpty())ep.lazy="future";
    }
    private static String formatAirDate(String raw){String v=raw==null?"":raw.trim();if(v.isEmpty()||v.equals("null"))return "Дата уточняется";try{return "Выйдет "+dateLabel(OffsetDateTime.parse(v).atZoneSameInstant(MSK_ZONE).toLocalDateTime());}catch(Exception ignored){}try{return "Выйдет "+dateLabel(Instant.parse(v).atZone(MSK_ZONE).toLocalDateTime());}catch(Exception ignored){}try{return "Выйдет "+dateLabel(LocalDateTime.parse(v));}catch(Exception ignored){}return "Выйдет "+v.replace('T',' ');}
    private static String dateLabel(LocalDateTime t){String[] m={"янв","фев","мар","апр","мая","июн","июл","авг","сен","окт","ноя","дек"};return String.format(Locale.ROOT,"%d %s, %02d:%02d",t.getDayOfMonth(),m[Math.max(0,Math.min(11,t.getMonthValue()-1))],t.getHour(),t.getMinute());}
    String shikiText(String path)throws Exception{return ShikimoriApi.shikiText(path,this);}
    JSONArray shikiArray(String path)throws Exception{return ShikimoriApi.shikiArray(path,this);}
    public ArrayList<String> screenshotsOf(Anime a)throws Exception{return ShikimoriApi.screenshotsOf(a,this);}
    private void enrichVisuals(Anime a){ShikimoriApi.enrichVisuals(a,this);}
    private void enrichRelated(Anime a){ShikimoriApi.enrichRelated(a,this);}
    static String shikiImage(String raw){return ShikimoriApi.shikiImage(raw);}
    private static void applyEpisodeVisuals(Anime a){
        if(a==null)return;
        int shots=a.screenshots.size();
        for(int i=0;i<a.episodeList.size();i++){
            Anime.Episode ep=a.episodeList.get(i);
            if(ep==null)continue;
            if(ep.future){ep.poster="";continue;}
            if(ep.poster.equals(a.poster))ep.poster="";
            if(ep.poster.isEmpty()&&shots>0)ep.poster=a.screenshots.get(i%shots);
            if(ep.duration<=0&&a.type.toLowerCase(Locale.ROOT).contains("фильм"))ep.duration=90*60;
        }
    }
    private static void addScreenshot(Anime a,String url){String safe=safeUrl(url);if(a!=null&&!safe.isEmpty()&&!a.screenshots.contains(safe)&&a.screenshots.size()<12)a.screenshots.add(safe);}
    private static String bestImage(JSONObject j){if(j==null)return "";String[] keys={"preview","preview_url","thumbnail","thumbnail_url","screenshot","screenshot_url","image","image_url","poster","poster_url","frame","frame_url","cover","cover_url"};for(String key:keys){String v=j.optString(key,"");String s=safeUrl(v);if(!s.isEmpty())return s;if(v.startsWith("/"))return v;JSONObject o=j.optJSONObject(key);if(o!=null){String x=bestImage(o);if(!x.isEmpty())return x;}}return "";}
    private static String imageFrom(Object value){if(value instanceof JSONObject)return bestImage((JSONObject)value);if(value instanceof String)return (String)value;return "";}

    private Anime.Page animelib4kCatalog(String search,int page,Filter f)throws Exception{Anime.Page base=catalog("animelib",search,page,f);Anime.Page out=new Anime.Page();out.page=base.page;out.total=base.total;out.more=base.more;for(Anime a:base.items){Anime copy=Anime.from(a.json());copy.source="animelib4k";out.items.add(remember(copy));}return out;}
    private Anime.Page kodikCatalog(String search,int page,Filter f)throws Exception{Anime.Page base=catalog(Src.u(129),search,page,f);Anime.Page out=new Anime.Page();out.page=base.page;out.total=base.total;out.more=base.more;for(Anime a:base.items)out.items.add(remember(kodikShell(a)));return out;}
    private Anime kodikShell(Anime base){return SourceResolver.kodikShell(base);}
    private Anime kodikDetails(Anime base,boolean episodes)throws Exception{return SourceResolver.kodikDetails(base,episodes,this);}
    static int parseInt(String s){try{return Integer.parseInt(s==null?"0":s.replaceAll("\\D+",""));}catch(Exception e){return 0;}}
    private Anime findAniLiberty(Anime a)throws Exception{
        normalizeIds(a);
        String alias=a.libriaAlias;
        if(alias.isEmpty()){
            try{Anime y=findYummy(a);if(y!=null&&!y.libriaAlias.isEmpty())alias=y.libriaAlias;}catch(Exception ignored){}
        }
        if(!alias.isEmpty())return libriaAnime(get(Src.u(17)+enc(alias)));
        return searchSource(a,Src.u(125));
    }
    private Anime searchSource(Anime a,String source)throws Exception{for(String term:searchTerms(a)){Anime.Page page=catalog(source,term,1,new Filter());for(Anime item:page.items)if(matchesAnime(item,a))return item;}return null;}
    static boolean matchesAnime(Anime candidate,Anime base){if(candidate==null||base==null)return false;if(candidate.malId>0&&base.malId>0&&candidate.malId==base.malId)return true;if(candidate.anilistId>0&&base.anilistId>0&&candidate.anilistId==base.anilistId)return true;if(candidate.kpId>0&&base.kpId>0&&candidate.kpId==base.kpId)return true;String bt=plainName(base.title),bo=plainName(base.original),ct=plainName(candidate.title),co=plainName(candidate.original);boolean title=(!bt.isEmpty()&&(bt.equals(ct)||bt.equals(co)))||(!bo.isEmpty()&&(bo.equals(ct)||bo.equals(co)));if(!title){boolean ruMatch=(!bt.isEmpty()&&!ct.isEmpty()&&(bt.length()>=4&&ct.contains(bt)||ct.length()>=4&&bt.contains(ct)));boolean enMatch=(!bo.isEmpty()&&!co.isEmpty()&&(bo.length()>=4&&co.contains(bo)||co.length()>=4&&bo.contains(co)));boolean crossMatch=(!bt.isEmpty()&&!co.isEmpty()&&(co.contains(bt)||bt.contains(co)))||(!bo.isEmpty()&&!ct.isEmpty()&&(ct.contains(bo)||bo.contains(ct)));title=ruMatch||enMatch||crossMatch;}return title&&(base.year==0||candidate.year==0||Math.abs(base.year-candidate.year)<=1);}
    static LinkedHashSet<String> searchTerms(Anime a){LinkedHashSet<String> terms=new LinkedHashSet<>();ArrayList<String> raw=new ArrayList<>();if(a!=null){raw.add(a.title);raw.add(a.original);raw.add(a.alias);}for(String value:raw){if(value==null)continue;String v=value.trim();if(v.isEmpty()||v.length()>160||v.contains("/")&&v.startsWith("http"))continue;addSearchTerm(terms,v);addSearchTerm(terms,trimSearchNoise(v));int cut=v.indexOf('/');if(cut>1)addSearchTerm(terms,v.substring(0,cut));Matcher m=Pattern.compile("(.+?)(?:\\s+[-–—:]\\s+.+)$").matcher(v);if(m.find())addSearchTerm(terms,m.group(1));}if(terms.isEmpty()&&a!=null)addSearchTerm(terms,YoruBrain.title(a));LinkedHashSet<String> limited=new LinkedHashSet<>();for(String t:terms){limited.add(t);if(limited.size()>=3)break;}return limited;}
    private static void addSearchTerm(LinkedHashSet<String> terms,String value){String v=cleanTitle(value);v=v.replaceAll("(?iu)\\b(смотреть|онлайн|аниме|все серии|озвучка|субтитры)\\b","").replaceAll("\\s+"," ").trim();if(v.length()>=2&&v.length()<=120&&Pattern.compile("[\\p{L}]").matcher(v).find())terms.add(v);}
    private static String trimSearchNoise(String value){String v=cleanTitle(value);v=v.replaceAll("\\s*\\([^)]*\\)\\s*"," ").replaceAll("\\s*\\[[^]]*]\\s*"," ");v=v.replaceAll("(?iu)\\b(tv|ova|ona|movie|special|season|фильм|спешл|сезон)\\b"," ");v=v.replaceAll("(?iu)\\b[0-9]+(?:st|nd|rd|th)?\\s*(season|сезон)\\b"," ").replaceAll("\\s+"," ").trim();return v;}
    public static boolean sameEpisode(double a,double b){return Math.abs(a-b)<0.001;}
    private static String episodeParam(double n){return sameEpisode(n,Math.floor(n))?String.valueOf((int)Math.floor(n)):String.valueOf(n);}
    public static String downloadSourceName(String id){String name=sourceNames.get(id);return (name!=null&&!name.isEmpty()&&!name.equalsIgnoreCase("Tsuyu"))?name:"Основной источник";}
    public static String cleanLabel(String value){
        String v=value==null?"":value.trim();
        if(v.isEmpty()||v.equalsIgnoreCase("null")||v.equalsIgnoreCase("undefined"))return "";
        String l=v.toLowerCase(Locale.ROOT);
        if(l.equals("direct")||l.equals("прямой поток")||l.equals("tsuyu direct")||l.equals("tsuyu")||l.equals("цую"))return "";
        if(l.equals("player")||l.equals("плеер"))return "Вариант";
        if(l.equals(Src.u(124))||l.equals("aniqit")||l.equals("yummy")||l.equals(Src.u(130))||l.equals("cvh")||l.equals("cdnvideohub"))return "";
        String rx=Src.u(121);
        String stripped=(rx.isEmpty()?v:v.replaceAll(rx," ")).replaceAll("(?iu)[\\(\\[\\-:–—]*\\s*прямой\\s*поток\\s*[\\)\\]]*"," ").replaceAll("(?iu)\\btsuyu\\s*direct\\b"," ").replaceAll("(?iu)\\bnull\\b","").replaceAll("(?iu)\\bundefined\\b","").replaceAll("^[\\s\\-:–—]+|[\\s\\-:–—]+$","").replaceAll("\\s+"," ").trim();
        if(!stripped.isEmpty()&&!stripped.equalsIgnoreCase("null")&&!stripped.equalsIgnoreCase("undefined")&&!stripped.equalsIgnoreCase("Tsuyu")&&!stripped.equalsIgnoreCase("цую"))return stripped;
        return "";
    }
    private static int downloadSourceRank(String id){if("yoru".equals(id))return -1;if("yummy".equals(id))return 0;if("anixsekai".equals(id))return 1;if(Src.u(128).equals(id))return 2;if(Src.u(127).equals(id))return 3;if("animelib4k".equals(id))return 4;if(Src.u(125).equals(id))return 5;if("animelib".equals(id))return 6;if(Src.u(135).equals(id))return 7;if("animetka".equals(id))return 8;if(Src.u(124).equals(id))return 9;return 20;}
    private static void normalizeIds(Anime a){if(a!=null&&a.malId==0&&Src.u(129).equals(a.source))try{a.malId=Integer.parseInt(a.id);}catch(Exception ignored){}}
    public String hentaText(String u)throws Exception{return request(u,"GET",null,false);}
    public JSONObject hentaShiki(String q)throws Exception{Exception last=null;for(String url:SHIKI_GRAPH){try{JSONObject j=new JSONObject(request(url,"POST",new JSONObject().put("query",q).toString(),false));if(j.has("errors"))throw new IOException("Shikimori не ответил");return j.getJSONObject("data");}catch(Exception e){last=e;}}if(last!=null)throw last;throw new IOException("Shikimori не ответил");}
    private JSONObject hanimeSearch(String q)throws Exception{JSONObject body=new JSONObject().put(Src.u(163),q).put("tags",new JSONArray()).put("tags_mode","AND").put("brands",new JSONArray()).put("blacklist",new JSONArray()).put("order_by","likes").put("ordering","desc").put("page",0);return postJson(Src.u(72),body);}
    private JSONObject hanimeVideo(String slug)throws Exception{try{return get(Src.u(56)+enc(slug));}catch(Exception first){return get(Src.u(44)+enc(slug));}}
    private static int hanimeYear(long rel){if(rel>100000000000L)rel/=1000;if(rel<946684800L||rel>4102444800L)return 0;try{java.util.Calendar c=java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"));c.setTimeInMillis(rel*1000);int y=c.get(java.util.Calendar.YEAR);return y>=1985&&y<=2100?y:0;}catch(Exception e){return 0;}}
    private static long hanimeMoment(JSONObject v){long r=v==null?0:v.optLong("released_at_unix",v.optLong("released_at",0));if(r>100000000000L)r/=1000;return r<0?0:r;}
    private Anime hanimeShell(JSONObject v){Anime a=new Anime();a.source=Src.u(201);a.id=v.optString("slug","");if(a.id.isEmpty())a.id="h"+v.optInt("id",0);a.title=v.optString("name","Hentai");JSONArray titles=v.optJSONArray("titles");if(titles!=null&&titles.length()>0)a.original=titles.optString(0,"");if(a.original.isEmpty())a.original=a.title;a.poster=safeUrl(v.optString("poster_url",v.optString("cover_url","")));a.description=plain(v.optString("description",""));a.year=hanimeYear(v.optLong("released_at",0));a.score=v.optDouble("rating",0);return a;}
    private static boolean hanimeMatches(JSONObject v,Anime a){if(v==null||a==null)return false;String bt=plainName(a.title),bo=plainName(a.original);ArrayList<String> names=new ArrayList<>();names.add(v.optString("name",""));JSONArray titles=v.optJSONArray("titles");for(int i=0;titles!=null&&i<titles.length();i++)names.add(titles.optString(i,""));boolean hit=false;for(String n:names){String t=plainName(n);if(t.isEmpty())continue;if(!bt.isEmpty()&&(t.equals(bt)||t.startsWith(bt+" ")||t.startsWith(bt+":"))){hit=true;break;}if(!bo.isEmpty()&&(t.equals(bo)||t.startsWith(bo+" ")||t.startsWith(bo+":"))){hit=true;break;}}if(!hit)return false;int y=hanimeYear(v.optLong("released_at",0));return a.year==0||y==0||Math.abs(a.year-y)<=1;}
    private Anime findHanime(Anime a)throws Exception{Anime best=null;int terms=0;for(String q:searchTerms(a)){if(terms++>=3)break;JSONArray rows=null;try{rows=firstArray(hanimeSearch(q),"videos","data","items","results");}catch(Exception ignored){continue;}if(rows==null)continue;for(int i=0;i<rows.length();i++){JSONObject v=rows.optJSONObject(i);if(v==null)continue;Anime item=hanimeShell(v);if(hanimeMatches(v,a))return remember(item);if(best==null&&i<5&&matchesQuery(item,q))best=item;}}return best==null?null:remember(best);}
    private static int hanimeHeight(JSONObject st){int h=st==null?0:st.optInt("height",st.optInt("resolution",0));if(h<=0&&st!=null){String str=st.optString("height","");StringBuilder d=new StringBuilder();for(int i=0;i<str.length();i++){char c=str.charAt(i);if(c>='0'&&c<='9')d.append(c);}if(d.length()>0&&d.length()<5)try{h=Integer.parseInt(d.toString());}catch(Exception e){h=0;}}return h<0?0:h;}
    private Anime.Episode hanimeEpisode(Anime shell,JSONObject v,JSONObject detail,int number){if(shell==null||v==null||detail==null||number<=0)return null;JSONObject root=firstObject(detail,"videos_manifest","manifest");if(root==null)root=detail;JSONArray servers=root.optJSONArray("servers");if(servers==null)servers=firstArray(detail,"servers");String best="";int bestH=-1;for(int x=0;servers!=null&&x<servers.length();x++){JSONObject srv=servers.optJSONObject(x);if(srv==null)continue;JSONArray streams=srv.optJSONArray("streams");if(streams==null)streams=firstArray(srv,"streams","urls","files");for(int k=0;streams!=null&&k<streams.length();k++){JSONObject st=streams.optJSONObject(k);if(st==null)continue;String u=embed(st.optString("url",st.optString("src",st.optString("link",""))));int h=hanimeHeight(st);if(u.isEmpty()||h>720||h<=bestH)continue;bestH=h;best=u;}}if(best.isEmpty())return null;Anime.Episode ep=new Anime.Episode();ep.id="hanime-"+v.optString("slug","x");ep.number=number;ep.name=v.optString("name","");ep.poster=safeUrl(v.optString("poster_url",v.optString("cover_url",shell.poster)));long dur=v.optLong("duration_in_ms",0);if(dur>0)ep.duration=(int)Math.min(86400L,dur/1000);ep.lazy="hanime";addVariant(ep,new Anime.Variant("","",best));return ep;}
    private Anime hanimeDetails(Anime base,boolean episodes)throws Exception{Anime a=Anime.from(base.json());a.source=Src.u(201);if(a.id.isEmpty()||!episodes)return remember(a);JSONObject info;try{info=hanimeVideo(a.id);}catch(Exception e){return remember(a);}JSONObject hv=firstObject(info,"hentai_video","video","data");JSONArray franchise=firstArray(info,"hentai_franchise_hentai_videos","franchise_videos","videos","episodes");ArrayList<JSONObject> vids=new ArrayList<>();for(int i=0;franchise!=null&&i<franchise.length();i++){JSONObject v=franchise.optJSONObject(i);if(v!=null&&!v.optString("slug","").isEmpty())vids.add(v);}if(vids.isEmpty()&&hv!=null&&!hv.optString("slug","").isEmpty())vids.add(hv);if(hv!=null&&a.poster.isEmpty())a.poster=safeUrl(hv.optString("poster_url",hv.optString("cover_url","")));vids.sort(Comparator.comparingLong((JSONObject v)->hanimeMoment(v)).thenComparing(v->v.optString("slug","")));ArrayList<JSONObject> targets=new ArrayList<>();for(JSONObject v:vids){if(targets.size()>=24)break;targets.add(v);}long deadline=System.currentTimeMillis()+9000;ExecutorService pool=Executors.newFixedThreadPool(Math.min(4,Math.max(1,targets.size())));ArrayList<Future<JSONObject>> futures=new ArrayList<>();try{for(JSONObject v:targets){final String slug=v.optString("slug","");futures.add(pool.submit(()->{try{return hanimeVideo(slug);}catch(Exception e){return null;}}));}int n=0;for(int i=0;i<targets.size();i++){long left=deadline-System.currentTimeMillis();if(left<=0)break;JSONObject detail=null;try{detail=futures.get(i).get(left,TimeUnit.MILLISECONDS);}catch(InterruptedException ie){Thread.currentThread().interrupt();break;}catch(Exception e){break;}if(detail==null)continue;Anime.Episode ep=null;try{ep=hanimeEpisode(a,targets.get(i),detail,n+1);}catch(Exception ignored){}if(ep==null)continue;n++;a.episodeList.add(ep);}}finally{pool.shutdownNow();}a.episodeList.sort(Comparator.comparingDouble(e->e.number));a.episodes=Math.max(a.episodes,a.episodeList.size());a.episodesAired=Math.max(a.episodesAired,a.episodeList.size());return remember(a);}
    public static void posterFix(Anime a,Runnable done){AniListApi.posterFix(a,done);}
    public static void posterFixReplace(Anime a,Runnable done){AniListApi.posterFixReplace(a,done);}
    private Anime findYummy(Anime a)throws Exception{if(a==null)return null;normalizeIds(a);String ck=a.malId>0?"mal:"+a.malId:"t:"+plainName(a.title)+":"+a.year;Anime cached=yummyCache.get(ck);if(cached!=null)return cached;String url=Src.u(37)+(a.malId>0?Src.u(156)+a.malId+"&limit=20":"?q="+enc(a.title)+"&limit=20");JSONArray rows=get(url).optJSONArray("response");Anime found=null;for(int i=0;rows!=null&&i<rows.length();i++){Anime y=yummyAnime(rows.getJSONObject(i));if(a.malId>0){JSONObject remote=rows.getJSONObject(i).optJSONObject("remote_ids");if(remote!=null&&(remote.optInt("myanimelist_id")==a.malId||remote.optInt(Src.u(160))==a.malId)){yummyCache.put(ck,y);return remember(y);}}if(a.malId==0&&plainName(y.title).equals(plainName(a.title))&&(a.year==0||a.year==y.year)){if(found!=null&&found.malId!=y.malId)return null;found=y;}}if(found!=null){yummyCache.put(ck,found);return remember(found);}return null;}
    private Anime findAniLib(Anime a)throws Exception{normalizeIds(a);Anime best=null;for(String q:searchTerms(a)){Anime.Page page=catalog("animelib",q,1,new Filter());for(Anime item:page.items){if(!matchesAnime(item,a))continue;return item;}}return best;}
    private JSONObject animelibDetail(String slug,Anime base)throws Exception{String fields="?fields[]=genres&fields[]=releaseDate&fields[]=shiki_id&fields[]=anilist_id&fields[]=rate&fields[]=rate_avg";String resolved=slug;if(parseInt(slug)>0&&!slug.contains("--")){String found=animelibSlug(base);if(!found.isEmpty())resolved=found;}try{return get(Src.u(34)+enc(resolved)+fields);}catch(Exception first){String found=animelibSlug(base);if(!found.isEmpty()&&!found.equals(resolved))return get(Src.u(34)+enc(found)+fields);throw first;}}
    private String animelibSlug(Anime base){try{if(base==null)return "";if(base.alias!=null&&!base.alias.isEmpty()&&base.alias.contains("--"))return base.alias;for(String q:searchTerms(base)){Anime.Page page=catalog("animelib",q,1,new Filter());for(Anime item:page.items){if(item.id.equals(base.id)||matchesAnime(item,base))return item.alias;}}}catch(Exception ignored){}return "";}
    private int resolveMal(Anime a)throws Exception{if(a.malId>0)return a.malId;Anime y=findYummy(a);if(y!=null&&y.malId>0){a.malId=y.malId;a.kpId=y.kpId;return y.malId;}throw new IOException("Не удалось найти просмотр Попробуйте открыть карточку позже");}
    private int resolveKp(Anime a)throws Exception{if(a.kpId>0)return a.kpId;Anime y=findYummy(a);if(y!=null&&y.kpId>0){a.kpId=y.kpId;return y.kpId;}throw new IOException("У этого просмотра пока нет подходящего варианта");}
    public String directKodik(int mal)throws Exception{return SourceResolver.directKodik(mal,this);}
    private String regional(String source,int kp)throws Exception{if(source.equals("flixcdn"))return Src.u(81)+kp;if(source.equals("gendit"))return Src.u(50)+kp;JSONObject root=get(Src.u(42)+kp);JSONArray list=root.optJSONArray("data");for(int i=0;list!=null&&i<list.length();i++){JSONObject j=list.getJSONObject(i);if(j.optString("type").equalsIgnoreCase(source)){String url=safeUrl(j.optString("iframeUrl"));if(!url.isEmpty())return url;}}throw new IOException("Просмотр пока недоступен для этого аниме");}
    public static String embed(String input){return SourceResolver.embed(input);}
    private static String absolute(String base,String value){try{if(value==null||value.trim().isEmpty())return "";value=value.trim().replace(" ","%20").replace("&amp;","&");if(value.startsWith("//"))value=Src.u(247)+value.substring(2);return safeUrl(new URL(new URL(base),value).toString());}catch(Exception e){return "";}}
    private static String hostName(String link){try{String h=Uri.parse(link.startsWith("//")?Src.u(247)+link.substring(2):link).getHost();return h==null?"Вариант":h.replace("www.","");}catch(Exception e){return "Вариант";}}
    static String plain(String text){return Html.fromHtml(text==null?"":text,Html.FROM_HTML_MODE_LEGACY).toString().replaceAll("\\[/?[^\\]]+\\]","").trim();}
    static String plainName(String text){return (text==null?"":text).toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+"," ").trim();}
    private static double numberIn(String text,double fallback){Matcher m=Pattern.compile("[0-9]+(?:\\.[0-9]+)?").matcher(text);try{return m.find()?Double.parseDouble(m.group()):fallback;}catch(Exception e){return fallback;}}
    private static void putStream(Anime.Episode ep,int q,String url){String s=safeUrl(url);if(!s.isEmpty())synchronized(ep){ep.streams.put(q,s);}}
    private static void genres(Anime a,JSONArray rows,String name){for(int i=0;rows!=null&&i<rows.length();i++){Object g=rows.opt(i);if(g instanceof JSONObject){String value=((JSONObject)g).optString(name,((JSONObject)g).optString("name",""));if(!value.isEmpty()&&!a.genres.contains(value))a.genres.add(value);}else if(g instanceof String&&!a.genres.contains((String)g))a.genres.add((String)g);}}






    private static String screenshotUrl(Object raw){if(raw instanceof JSONObject){JSONObject o=(JSONObject)raw;return safeUrl(first(o.optString("original",""),first(o.optString("preview",""),first(o.optString("url",""),o.optString("src","")))));}return safeUrl(String.valueOf(raw==null?"":raw));}
    private static String joinJson(JSONObject j,String key,int limit){JSONArray arr=j.optJSONArray(key);StringBuilder b=new StringBuilder();for(int i=0;arr!=null&&i<arr.length()&&i<limit;i++){String v=arr.optString(i,"").trim();if(v.isEmpty())continue;if(b.length()>0)b.append(", ");b.append(v);}return b.toString();}
    private static String firstArray(JSONArray arr){for(int i=0;arr!=null&&i<arr.length();i++){String v=arr.optString(i,"").trim();if(!v.isEmpty())return v;}return "";}
    private static String crewJson(JSONObject j){StringBuilder b=new StringBuilder();String d=joinJson(j,"directors",4),w=joinJson(j,"writers",4),c=joinJson(j,"composers",3);if(!d.isEmpty())b.append("Режиссёр: ").append(d);if(!w.isEmpty()){if(b.length()>0)b.append(" · ");b.append("Сценарий: ").append(w);}if(!c.isEmpty()){if(b.length()>0)b.append(" · ");b.append("Музыка: ").append(c);}return b.toString();}
    private static String ratingsJson(JSONObject j){StringBuilder b=new StringBuilder();double sh=j.optDouble(Src.u(231),0),kp=j.optDouble("kinopoisk_rating",0),im=j.optDouble("imdb_rating",0);if(sh>0)b.append(String.format(Locale.US,Src.u(261),sh));if(kp>0){if(b.length()>0)b.append(" · ");b.append(String.format(Locale.US,"КП %.1f",kp));}if(im>0){if(b.length()>0)b.append(" · ");b.append(String.format(Locale.US,"IMDb %.1f",im));}return b.toString();}

    private static Anime animetkaAnime(JSONObject j){Anime a=new Anime();a.source=Src.u(200);a.id=j.optString(Src.u(233),j.optString("id"));a.title=j.optString("anime_title",j.optString("title","Аниме"));if(a.title.isEmpty())a.title=j.optString("title","Аниме");a.original=j.optString("title_orig",j.optString("title_en",""));a.alias=j.optString("title_en","");a.description=plain(j.optString("anime_description",j.optString("description","")));String poster=j.optString("anime_poster_url",j.optString("poster_url",""));a.poster=safeUrl(poster);a.year=j.optInt("year");a.type=kind(j.optString("anime_kind",j.optString("kind","")));a.status=j.optString("all_status",j.optString("anime_status",""));int age=j.optInt("minimal_age",0);a.age=age>0?age+"+":j.optString("rating_mpaa","");a.episodes=j.optInt("episodes_total",j.optInt("episodes",0));a.episodesAired=j.optInt("episodes_aired",0);a.score=j.optDouble(Src.u(231),j.optDouble("rating",0));if(!Double.isFinite(a.score))a.score=0;a.malId=j.optInt(Src.u(160),j.optInt("malId",0));a.kpId=j.optInt("kinopoisk_id",j.optInt("kp_id",0));JSONArray studios=j.optJSONArray("anime_studios");a.studio=firstArray(studios);a.countries=joinJson(j,"countries",5);a.durationMinutes=j.optInt("duration",0);a.translationsCount=j.optInt("translation_count",0);a.franchise=j.optString(Src.u(229),"");a.shikimoriOrder=j.optInt(Src.u(232),0);a.ratings=ratingsJson(j);a.cast=joinJson(j,"actors",10);a.crew=crewJson(j);a.airedDate=first(j.optString("aired_at",""),first(j.optString("premiere_world",""),j.optString("released_at","")));JSONArray ss=j.optJSONArray("screenshots");for(int i=0;ss!=null&&i<ss.length()&&a.screenshots.size()<12;i++){String u=screenshotUrl(ss.opt(i));if(!u.isEmpty()&&!a.screenshots.contains(u))a.screenshots.add(u);}for(String key:new String[]{"trailer","trailer_url","trailerUrl"}){String u=safeUrl(j.optString(key,""));if(!u.isEmpty()){a.trailerUrl=u;break;}}genres(a,j.optJSONArray("anime_genres"),"name");genres(a,j.optJSONArray("all_genres"),"name");genres(a,j.optJSONArray("Genres"),"name");return a;}

    static Anime shikiAnime(JSONObject j){Anime a=new Anime();a.source=Src.u(129);a.id=j.optString("id");a.malId=j.optInt("malId",0);if(a.malId==0)try{a.malId=Integer.parseInt(a.id);}catch(Exception ignored){}a.title=j.optString("russian","");if(a.title.isEmpty())a.title=j.optString("name","Аниме");a.original=j.optString("name","");a.type=kind(j.optString("kind"));a.status=j.optString("status");a.episodes=j.optInt("episodes");a.episodesAired=j.optInt("episodesAired",0);a.nextEpisodeAt=j.optString("nextEpisodeAt","");a.score=j.optDouble("score",0);JSONObject date=j.optJSONObject("airedOn"),poster=j.optJSONObject("poster");a.year=date==null?0:date.optInt("year");a.airedDate=date==null?"":date.optString("date","");a.poster=poster==null?"":safeUrl(poster.optString("mainUrl",poster.optString("originalUrl")));a.age=j.optString("rating").equals("pg_13")?"13+":j.optString("rating").startsWith("r")?"18+":"";JSONArray studios=j.optJSONArray("studios");if(studios!=null&&studios.length()>0)a.studio=studios.optJSONObject(0)==null?"":studios.optJSONObject(0).optString("name","");genres(a,j.optJSONArray("genres"),"russian");return a;}
    private static Anime anilistAnime(JSONObject j){Anime a=new Anime();a.source="anilist";a.anilistId=j.optInt("id",0);a.malId=j.optInt("malId",0);int use=a.malId>0?a.malId:a.anilistId;if(use<=0)return null;a.id=String.valueOf(use);JSONObject t=j.optJSONObject("title");String ru=t==null?"":t.optString("russian",""),en=t==null?"":t.optString("english",""),romaji=t==null?"":t.optString("romaji","");a.title=ru;if(a.title.isEmpty())a.title=en;if(a.title.isEmpty())a.title=romaji;if(a.title.isEmpty())a.title="Аниме";a.original=romaji;if(a.original.isEmpty())a.original=en;a.alias=en;a.type=kind(j.optString("format",""));String st=j.optString("status","");a.status="FINISHED".equals(st)||"CANCELLED".equals(st)||"HIATUS".equals(st)?"finished":"NOT_YET_RELEASED".equals(st)?"anons":"ongoing";a.episodes=j.optInt("episodes",0);a.episodesAired=0;JSONObject d=j.optJSONObject("startDate");if(d!=null&&d.optInt("year",0)>0){a.year=d.optInt("year");a.airedDate=String.format(Locale.ROOT,"%04d-%02d-%02d",a.year,d.optInt("month",1),d.optInt("day",1));}JSONObject c=j.optJSONObject("coverImage");a.poster=c==null?"":safeUrl(c.optString("large",c.optString("medium","")));a.score=j.optDouble("averageScore",0)/10.0;a.description=plain(j.optString("description",""));genres(a,j.optJSONArray("genres"),"name");return a;}
    private static Anime vostAnime(JSONObject j){Anime a=new Anime();a.source=Src.u(128);a.id=j.optString("id");String raw=j.optString("title","Аниме"),clean=raw.replaceAll("\\s*\\[[^\\]]*\\]\\s*$","");String[] names=clean.split(" / ",2);a.title=names[0];a.original=names.length>1?names[1]:"";a.description=plain(j.optString("description"));a.poster=safeUrl(j.optString("urlImagePreview"));a.year=j.optInt("year");a.type=j.optString("type","Аниме");Matcher m=Pattern.compile("из\\s*(\\d+)").matcher(raw);if(m.find())a.episodes=Integer.parseInt(m.group(1));a.status="published";for(String g:j.optString("genre","").split(","))if(!g.trim().isEmpty()&&!a.genres.contains(g.trim()))a.genres.add(g.trim());return a;}
    private static Anime yummyAnime(JSONObject j){Anime a=new Anime();a.source="yummy";a.id=j.optString("anime_id");a.title=j.optString("title","Аниме");a.alias=j.optString("anime_url");a.year=j.optInt("year");a.description=plain(j.optString("description"));JSONObject p=j.optJSONObject("poster"),type=j.optJSONObject("type"),age=j.optJSONObject("min_age"),rat=j.optJSONObject("rating"),ids=j.optJSONObject("remote_ids"),eps=j.optJSONObject("episodes"),status=j.optJSONObject("anime_status");a.poster=p==null?"":safeUrl(p.optString("medium",p.optString("fullsize")));a.type=type==null?"Аниме":type.optString("shortname","Аниме");a.age=age==null?"":age.optString("title");a.score=rat==null?0:rat.optDouble("average",0);a.status=status==null?"":status.optString("alias");a.episodes=eps==null?j.optInt("ep_count"):eps.optInt("count");a.episodesAired=a.episodes;a.malId=ids==null?0:ids.optInt("myanimelist_id");if(a.malId<=0&&ids!=null)a.malId=ids.optInt(Src.u(160));a.kpId=ids==null?0:ids.optInt("kp_id");a.libriaAlias=ids==null?"":ids.optString(Src.u(228),"");a.blocked=j.optBoolean("blocked",false);genres(a,j.optJSONArray("genres"),"title");return a;}
    private static String animelibCover(JSONObject cover,String id){if(cover==null)return "";String[] keys={"default","md","thumbnail","filename","url","src"};for(String key:keys){String u=animelibCoverUrl(cover.optString(key,""));if(!u.isEmpty())return u;}JSONObject optimized=cover.optJSONObject("optimized");if(optimized!=null)for(String key:keys){String u=animelibCoverUrl(optimized.optString(key,""));if(!u.isEmpty())return u;}JSONObject images=cover.optJSONObject("images");if(images!=null)for(String key:keys){String u=animelibCoverUrl(images.optString(key,""));if(!u.isEmpty())return u;}return animelibCoverUrl(id==null?"":cover.optString("path",id));}
    private static String animelibCoverUrl(String raw){String s=raw==null?"":raw.trim().replace("\\/","/").replace(" ","%20");if(s.isEmpty()||s.equalsIgnoreCase("null"))return "";if(s.startsWith(Src.u(248))||s.startsWith(Src.u(247)))return safeUrl(s);if(s.startsWith("//"))return safeUrl(Src.u(247)+s.substring(2));if(s.startsWith("/"))return safeUrl(Src.u(40)+s);return safeUrl(Src.u(41)+s.replaceAll("^/+",""));}
    private static Anime amAnime(JSONObject j){Anime a=new Anime();a.source=Src.u(198);a.id=j.optString("id");a.title=j.optString("rus_name",j.optString("name","Аниме"));a.original=j.optString("name",j.optString("eng_name",""));a.alias=j.optString("slug_url",a.id);JSONObject p=j.optJSONObject("cover"),type=j.optJSONObject("type"),age=j.optJSONObject("ageRestriction"),rating=j.optJSONObject("rating"),status=j.optJSONObject("status"),episodes=j.optJSONObject("episodes");a.poster=animelibCover(p,j.optString("id"));a.airedDate=j.optString("releaseDate","");try{a.year=Integer.parseInt(j.optString("releaseDate","").substring(0,4));}catch(Exception ignored){}a.type=type==null?"Аниме":type.optString("label");a.age=age==null?"":age.optString("label");a.score=rating==null?j.optDouble("shiki_rate",0):rating.optDouble("average",0);JSONObject studio=j.optJSONObject("studio");if(studio!=null)a.studio=studio.optString("name",studio.optString("title",""));a.status=status!=null&&status.optInt("id")==1?"ongoing":"released";a.malId=j.optInt("shiki_id",parseTrailingId(j.optString(Src.u(230),j.optString("shiki_href",""))));a.anilistId=j.optInt("anilist_id",parseTrailingId(j.optString("anilist_href","")));a.blocked=j.optBoolean("is_licensed",false);a.description=plain(first(j.optString("description",""),prose(j.opt("summary"),0)));a.episodes=episodes==null?j.optInt("episodes_total",j.optInt("episodes_count",0)):episodes.optInt("total",episodes.optInt("count",0));a.episodesAired=episodes==null?j.optInt("episodes_count",0):episodes.optInt("count",0);genres(a,j.optJSONArray("genres"),"name");return a;}
    private static String first(String a,String b){return a!=null&&!a.isEmpty()?a:b==null?"":b;}
    private static String prose(Object value,int depth){if(value==null||depth>12)return "";if(value instanceof String)return plain((String)value);if(!(value instanceof JSONObject))return "";JSONObject j=(JSONObject)value;if(j.has("text"))return j.optString("text");StringBuilder s=new StringBuilder();JSONArray a=j.optJSONArray("content");for(int i=0;a!=null&&i<a.length();i++){s.append(prose(a.opt(i),depth+1));if(j.optString("type").equals("doc"))s.append("\n\n");}return s.toString().trim();}
    private static int parseTrailingId(String value){try{Matcher m=Pattern.compile("(\\d+)(?:/)?$").matcher(value==null?"":value);return m.find()?Integer.parseInt(m.group(1)):0;}catch(Exception e){return 0;}}
    private static Anime libriaAnime(JSONObject j){Anime a=new Anime();a.source=Src.u(125);a.id=j.optString("id");JSONObject name=j.optJSONObject("name"),poster=j.optJSONObject("poster"),type=j.optJSONObject("type"),age=j.optJSONObject("age_rating");a.title=name==null?"Аниме":name.optString("main","Аниме");a.original=name==null?"":name.optString("english");a.alias=j.optString("alias");a.year=j.optInt("year");a.type=type==null?"Аниме":type.optString("description","Аниме");JSONObject opt=poster==null?null:poster.optJSONObject("optimized");String path=opt==null?(poster==null?"":poster.optString("preview")):opt.optString("preview");a.poster=path.startsWith("/")?Src.u(14)+path:safeUrl(path);a.age=age==null?"":age.optString("label");a.description=plain(j.optString("description"));a.episodes=j.optInt("episodes_total");a.episodesAired=j.optJSONArray("episodes")==null?j.optInt("episodes_count",0):j.optJSONArray("episodes").length();a.status=j.optBoolean("is_ongoing")?"ongoing":"released";a.blocked=j.optBoolean("is_blocked_by_geo")||j.optBoolean("is_blocked_by_copyrights");genres(a,j.optJSONArray("genres"),"name");JSONArray eps=j.optJSONArray("episodes");for(int i=0;eps!=null&&i<eps.length();i++){JSONObject e=eps.optJSONObject(i);if(e==null)continue;Anime.Episode ep=new Anime.Episode();ep.id=e.optString("id");ep.number=e.optDouble("ordinal");ep.name=e.optString("name");ep.poster=absolute(Src.u(15),bestImage(e));ep.duration=e.optInt("duration");putStream(ep,480,e.optString("hls_480"));putStream(ep,720,e.optString("hls_720"));putStream(ep,1080,e.optString("hls_1080"));JSONObject op=e.optJSONObject("opening");if(op!=null){ep.openingStart=op.optInt("start");ep.openingEnd=op.optInt("stop");}a.episodeList.add(ep);}a.episodeList.sort(Comparator.comparingDouble(e->e.number));return a;}
    static String kind(String value){switch(value.toLowerCase(Locale.ROOT)){case "tv":case "tv_short":return "ТВ";case "movie":return "Фильм";case "ona":return "ONA";case "ova":return "OVA";case "special":case "tv_special":return "Спешл";case "music":return "Музыка";default:return "Аниме";}}
}
