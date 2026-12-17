package com.tsuyu.line;

import org.json.*;
import java.util.*;

public final class Anime {
    public String source=Src.u(129), id="", title="", original="", alias="", poster="", description="", type="Аниме", status="", age="", studio="", trailerUrl="", hentaUrl="", airedDate="", nextEpisodeAt="", countries="", cast="", crew="", ratings="", franchise="", imdbId="";
    public int year, episodes, episodesAired, malId, anilistId, kpId, durationMinutes, translationsCount, shikimoriOrder;
    public String libriaAlias="";
    public double score;
    public boolean blocked, cached;
    public final ArrayList<String> genres=new ArrayList<>();
    public final ArrayList<Anime> related=new ArrayList<>();
    public final ArrayList<String> screenshots=new ArrayList<>();
    public final ArrayList<Episode> episodeList=new ArrayList<>();
    public String key(){ return Src.u(125).equals(source)?id:source+":"+id; }
    public boolean metadataOnly(){return Src.u(129).equals(source);}
    public String meta(){String s=year>0?String.valueOf(year):"";if(!type.isEmpty())s+=(s.isEmpty()?"":" · ")+type;return s;}
    public static int maxPlayableEpisode(Collection<Episode> rows){double max=0;if(rows!=null)for(Episode e:rows){if(e==null)continue;if(e.isPlayable()&&e.number>max)max=e.number;}return (int)Math.ceil(max);}
    public int maxPlayableEpisode(){return maxPlayableEpisode(episodeList);}
    public int aired(){int playable=0;double maxNum=0;for(Episode e:episodeList){if(e!=null&&e.isPlayable()){playable++;if(e.number>maxNum)maxNum=e.number;}}int maxE=(int)Math.ceil(maxNum);int a=Math.max(episodesAired,Math.max(playable,maxE));if(finished()&&episodes>0)a=Math.max(a,episodes);if(episodes>0&&a>episodes)return episodes;return Math.max(0,a);}
    public boolean ongoing(){String s=status==null?"":status.toLowerCase(Locale.ROOT);return s.contains("ongoing")||s.contains("releasing")||s.contains("выходит")||s.contains("онго")||s.equals("anons")||s.contains("announcement");}
    public String statusLabel(){String s=status==null?"":status.toLowerCase(Locale.ROOT);if(s.equals("anons")||s.contains("announcement")||s.contains("anons"))return "Анонс";if(ongoing())return "Онгоинг";if(s.contains("released")||s.contains("finished")||s.contains("complete")||s.contains("заверш"))return "Закончен";if(status==null||status.isEmpty())return episodes>0&&aired()>=episodes?"Закончен":"Статус уточняется";return episodes>0&&aired()>=episodes?"Закончен":"Онгоинг";}
    public boolean finished(){String s=status==null?"":status.toLowerCase(Locale.ROOT);if(s.contains("ongoing")||s.contains("releasing")||s.contains("выходит")||s.contains("онго")||s.equals("anons")||s.contains("announcement"))return false;return s.contains("released")||s.contains("finished")||s.contains("complete")||s.contains("заверш");}
    private static String seriesPlural(int n){int m=n%10,h=n%100;if(m==1&&h!=11)return "серия";if(m>=2&&m<=4&&(h<12||h>14))return "серии";return "серий";}
    private transient String cachedCardMeta;
    public String episodesLine(){int a=aired();if(a<0)a=0;int total=Math.max(episodes,a);boolean known=total>0;if(finished()&&a>0){total=a;known=true;}if(known&&a>0&&a<total)return "Вышло "+a+" из "+total;if(known)return total+" "+seriesPlural(total);if(a>0)return "Вышло "+a;return "";}
    public String cardMeta(){if(cachedCardMeta!=null)return cachedCardMeta;String m=meta(),e=episodesLine(),st=statusLabel();String out=m;if(!st.isEmpty())out+=(out.isEmpty()?"":" · ")+st;if(!e.isEmpty())out+=(out.isEmpty()?"":" · ")+e;cachedCardMeta=out;return out;}
    public JSONObject json(){JSONObject j=new JSONObject();try{j.put("id",key());j.put("provider",source);j.put("nativeId",id);j.put("title",title);j.put("english",original);j.put("alias",alias);j.put("poster",poster);j.put("description",description.length()>4000?description.substring(0,4000):description);j.put("year",year);j.put("type",type);j.put("status",status);j.put("age",age);j.put("studio",studio);j.put("episodesTotal",episodes);j.put("episodesAired",episodesAired);j.put("nextEpisodeAt",nextEpisodeAt);j.put("mId",malId);j.put("aId",anilistId);j.put("kpId",kpId);j.put("imdbId",imdbId);j.put("libriaAlias",libriaAlias);j.put("ratingScore",score);j.put("trailerUrl",trailerUrl);j.put("hentaUrl",hentaUrl);j.put("airedDate",airedDate);j.put("countries",countries);j.put("cast",cast);j.put("crew",crew);j.put("ratings",ratings);j.put("franchise",franchise);j.put("durationMinutes",durationMinutes);j.put("translationsCount",translationsCount);j.put("order",shikimoriOrder);JSONArray ss=new JSONArray();for(String x:screenshots)if(x!=null&&!x.isEmpty())ss.put(x);j.put("screenshots",ss);JSONArray gs=new JSONArray();for(String g:genres)gs.put(new JSONObject().put("id",g).put("name",g));j.put("genres",gs);}catch(JSONException ignored){}return j;}
    private static String clip(String s,int max){return s==null?"":s.length()>max?s.substring(0,max):s;}
    public static Anime from(JSONObject j){Anime a=new Anime();if(j==null)return a;String key=j.optString("id","");String[] parts=key.split(":",2);a.source=j.optString("provider",parts.length==2?parts[0]:Src.u(125));a.id=j.optString("nativeId",parts.length==2?parts[1]:key);a.title=j.optString("title","Без названия");a.original=j.optString("english","");a.alias=j.optString("alias","");a.poster=j.optString("poster","");a.description=j.optString("description","");a.year=j.optInt("year",0);a.type=j.optString("type","Аниме");a.status=j.optString("status",j.optBoolean("ongoing")?"ongoing":"released");a.age=j.optString("age","");a.studio=j.optString("studio","");a.episodes=j.optInt("episodesTotal",0);a.episodesAired=j.optInt("episodesAired",0);a.nextEpisodeAt=j.optString("nextEpisodeAt","");a.malId=j.optInt("malId",j.optInt("mId",0));a.anilistId=j.optInt("anilistId",j.optInt("aId",0));a.kpId=j.optInt("kpId",0);a.imdbId=j.optString("imdbId","");a.libriaAlias=j.optString("libriaAlias","");a.score=j.optDouble("ratingScore",0);a.trailerUrl=j.optString("trailerUrl","");a.hentaUrl=j.optString("hentaUrl","");a.airedDate=j.optString("airedDate","");a.countries=j.optString("countries","");a.cast=j.optString("cast","");a.crew=j.optString("crew","");a.ratings=j.optString("ratings","");a.franchise=j.optString("franchise","");a.durationMinutes=j.optInt("durationMinutes",0);a.translationsCount=j.optInt("translationsCount",0);a.shikimoriOrder=j.optInt(Src.u(271),j.optInt("order",0));JSONArray ss=j.optJSONArray("screenshots");if(ss!=null)for(int i=0;i<ss.length();i++){Object raw=ss.opt(i);String u="";if(raw instanceof JSONObject){JSONObject o=(JSONObject)raw;u=o.optString("original",o.optString("preview",o.optString("url",o.optString("src",""))));}else u=ss.optString(i,"");if(!u.isEmpty()&&!a.screenshots.contains(u)&&a.screenshots.size()<12)a.screenshots.add(u);}if(!Double.isFinite(a.score))a.score=0;JSONArray gs=j.optJSONArray("genres");if(gs!=null)for(int i=0;i<gs.length();i++){Object g=gs.opt(i);if(g instanceof JSONObject)a.genres.add(((JSONObject)g).optString("name",""));else if(g instanceof String)a.genres.add((String)g);}a.title=clip(a.title,300);a.original=clip(a.original,300);a.alias=clip(a.alias,1800);a.poster=clip(a.poster,4096);a.trailerUrl=clip(a.trailerUrl,4096);a.hentaUrl=clip(a.hentaUrl,4096);a.airedDate=clip(a.airedDate,32);a.nextEpisodeAt=clip(a.nextEpisodeAt,48);a.description=clip(a.description,4000);a.studio=clip(a.studio,120);a.countries=clip(a.countries,160);a.cast=clip(a.cast,600);a.crew=clip(a.crew,600);a.ratings=clip(a.ratings,360);a.franchise=clip(a.franchise,120);while(a.screenshots.size()>12)a.screenshots.remove(a.screenshots.size()-1);while(a.genres.size()>30)a.genres.remove(a.genres.size()-1);if(a.source.equals(Src.u(129))&&a.malId==0)try{a.malId=Integer.parseInt(a.id);}catch(Exception ignored){}return a;}
    public static boolean valid(Anime a){return a!=null&&a.source!=null&&!a.source.trim().isEmpty()&&a.id!=null&&!a.id.trim().isEmpty()&&a.title!=null&&!a.title.trim().isEmpty();}
    public static final class Episode {
        public String id="", name="", lazy="", resolverUrl="", poster="", airDate="";public double number;public int duration,openingStart,openingEnd;public boolean future;public final TreeMap<Integer,String> streams=new TreeMap<>();public final ArrayList<Variant> variants=new ArrayList<>();
        public boolean hasContent(){return !streams.isEmpty()||!variants.isEmpty()||(resolverUrl!=null&&!resolverUrl.isEmpty())||(lazy!=null&&!lazy.isEmpty()&&!"future".equals(lazy));}
        public boolean isPlayable(){return !future||hasContent();}
        public String label(){if("Фильм".equalsIgnoreCase(name==null?"":name.trim()))return "Фильм";String n=number==Math.floor(number)?String.valueOf((int)number):String.valueOf(number);boolean isF=future&&!hasContent();return "Серия "+n+(isF?(airDate.isEmpty()?" · дата уточняется":" · "+airDate):(name.isEmpty()?"":" · "+name));}
    }
    public static final class Variant {
        public String name="Озвучка",player="Плеер",url="",displayName="";public int duration,openingStart,openingEnd;
        public Variant(String n,String p,String u){name=n;player=p;url=u;}
        public String label(){return displayName.isEmpty()?name:displayName;}
    }
    public static final class Page {
        public ArrayList<Anime> items=new ArrayList<>();public long total=-1;public int page=1;public boolean more;public String note="";
    }
    public static final class Playback {
        public Anime catalog,video;public String directUrl="",provider="",initialVoice="";public boolean directKodik;
    }
}
