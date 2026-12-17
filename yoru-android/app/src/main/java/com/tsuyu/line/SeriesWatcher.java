package com.tsuyu.line;

import android.Manifest;
import android.app.*;
import android.app.job.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.database.sqlite.*;
import android.graphics.*;
import android.net.*;
import android.os.*;
import org.json.*;
import java.util.*;

final class SeriesWatcher extends SQLiteOpenHelper {
    static final int JOB=2711;
    static final long PERIOD=15L*60*1000;
    private static volatile HashMap<String,Boolean> memo=new HashMap<>();
    private static volatile long memoAt;
    private static volatile Set<String> watchedCache;
    private static volatile long watchedCacheAt;

    SeriesWatcher(Context context){super(context.getApplicationContext(),Src.u(183),null,1);}

    @Override public void onCreate(SQLiteDatabase db){
        db.execSQL("CREATE TABLE watches(id TEXT PRIMARY KEY, anime TEXT NOT NULL, episode REAL NOT NULL, due INTEGER NOT NULL, notified INTEGER NOT NULL, created INTEGER NOT NULL)");
    }

    @Override public void onUpgrade(SQLiteDatabase db,int oldVersion,int newVersion){}

    static final class Watch {
        String id;
        Anime anime;
        double episode;
        long due;
        long created;
    }

    static String watchId(Anime anime,double episode){
        String input=SourceEngine.identity(anime)+"|"+Double.toString(episode);
        return UUID.nameUUIDFromBytes(input.getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
    }

    boolean watched(String id){
        try(Cursor c=getReadableDatabase().rawQuery("SELECT id FROM watches WHERE id=?",new String[]{id})){
            return c.moveToFirst();
        }catch(Exception e){return false;}
    }

    private static synchronized Set<String> getWatchedCache(){
        long now=System.currentTimeMillis();
        if(watchedCache!=null&&now-watchedCacheAt<30000L)return watchedCache;
        Set<String> set=new HashSet<>();
        try(SeriesWatcher store=new SeriesWatcher(App.app());
            Cursor c=store.getReadableDatabase().rawQuery("SELECT id FROM watches",null)){
            while(c.moveToNext())set.add(c.getString(0));
        }catch(Exception ignored){}
        watchedCache=set;
        watchedCacheAt=now;
        return set;
    }

    static boolean has(Anime anime,double episode){
        if(anime==null)return false;
        try{
            String id=watchId(anime,episode);
            return getWatchedCache().contains(id);
        }catch(Exception e){return false;}
    }

    void add(Anime anime,double episode,long due){
        if(!Anime.valid(anime)||!Double.isFinite(episode)||episode<=0)return;
        String id=watchId(anime,episode);
        if(watched(id))return;
        ContentValues v=new ContentValues();
        v.put("id",id);
        v.put("anime",anime.json().toString());
        v.put("episode",episode);
        v.put("due",Math.max(0,due));
        v.put("notified",0);
        v.put("created",System.currentTimeMillis());
        getWritableDatabase().insertWithOnConflict("watches",null,v,SQLiteDatabase.CONFLICT_REPLACE);
        watchedCache=null;
        memo.clear();
    }

    void forget(String id){
        getWritableDatabase().delete("watches","id=?",new String[]{id});
        watchedCache=null;
        memo.clear();
    }

    List<Watch> pending(){
        ArrayList<Watch> out=new ArrayList<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT * FROM watches WHERE notified=0 ORDER BY created",null)){
            while(c.moveToNext()){
                try{
                    Watch w=new Watch();
                    w.id=c.getString(c.getColumnIndexOrThrow("id"));
                    w.anime=Anime.from(new JSONObject(c.getString(c.getColumnIndexOrThrow("anime"))));
                    w.episode=c.getDouble(c.getColumnIndexOrThrow("episode"));
                    w.due=c.getLong(c.getColumnIndexOrThrow("due"));
                    w.created=c.getLong(c.getColumnIndexOrThrow("created"));
                    if(Anime.valid(w.anime))out.add(w);
                }catch(JSONException ignored){}
            }
        }catch(Exception ignored){}
        return out;
    }

    static boolean schedule(Context context){
        Context c=context.getApplicationContext();
        try(SeriesWatcher store=new SeriesWatcher(c)){
            JobScheduler js=(JobScheduler)c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if(js==null)return false;
            boolean pending=!store.pending().isEmpty();
            if(!pending){js.cancel(JOB);return true;}
            JobInfo existing=js.getPendingJob(JOB);
            if(existing!=null)return true;
            JobInfo job=new JobInfo.Builder(JOB,new ComponentName(c,S3.class))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true)
                    .setPeriodic(PERIOD,5L*60*1000)
                    .setBackoffCriteria(PERIOD,JobInfo.BACKOFF_POLICY_EXPONENTIAL).build();
            return js.schedule(job)==JobScheduler.RESULT_SUCCESS;
        }catch(Exception e){return false;}
    }

    static void toggle(Activity activity,Anime anime,double episode,long due,Runnable changed){
        if(!Anime.valid(anime))return;
        final String id=watchId(anime,episode);
        final boolean on=!has(anime,episode);
        if(on&&Build.VERSION.SDK_INT>=33&&activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
            activity.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},4102);
        App.app().io.execute(()->{
            Boolean ok=null;
            try(SeriesWatcher store=new SeriesWatcher(activity)){
                if(on)store.add(anime,episode,due);
                else store.forget(id);
                ok=schedule(activity);
            }catch(Exception e){}
            final boolean failed=ok==null;
            final boolean scheduled=failed?true:ok.booleanValue();
            final String message=failed?(on?"Не удалось сохранить уведомление":"Не удалось снять уведомление"):(on?(scheduled?"Будем сообщать когда выйдет серия":"Сохранено — Android может задержать фоновую проверку"):"Уведомление снято");
            App.app().main.post(()->{
                if(!activity.isDestroyed())Ui.toast(activity,message);
                if(changed!=null)try{changed.run();}catch(Exception ignored){}
            });
        });
    }

    static void notify(Context context,Anime anime,double episode){
        TsuyuTheme.recordEpisodeAlert(context,anime,episode);
        if(Build.VERSION.SDK_INT>=33&&context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return;
        try{
            TsuyuTheme.ensureUpdatesChannel(context);
            int epInt=Math.max(1,(int)Math.floor(episode));
            int id=watchId(anime,episode).hashCode()&0x7fffffff;
            Intent open=new Intent(context,A3.class).putExtra("anime",anime.json().toString()).putExtra("alertEpisode",epInt).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent pi=PendingIntent.getActivity(context,400000+id,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            Intent watch=new Intent(context,A2.class).putExtra("anime",anime.json().toString()).putExtra("episode",episode).putExtra("alertEpisode",epInt).putExtra("mode","yoru").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent watchPi=PendingIntent.getActivity(context,500000+id,watch,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            Bitmap poster=poster(anime.poster);
            Notification n=TsuyuTheme.buildEpisodeNotification(context,anime,episode,"Вышла серия",poster,pi,watchPi);
            NotificationManager nm=(NotificationManager)context.getSystemService(Context.NOTIFICATION_SERVICE);
            if(nm!=null)nm.notify(600000+id%500000,n);
        }catch(Exception ignored){}
    }

    private static Bitmap poster(String url){
        String safe=ApiRepository.safeUrl(url);
        if(safe.isEmpty())return null;
        try{
            byte[] data=Net.bytes(safe,null,"image/*,*/*;q=0.8",Src.u(171),"image/",1800,2400,4*1024*1024);
            if(data.length<64)return null;
            BitmapFactory.Options o=new BitmapFactory.Options();
            o.inSampleSize=2;
            return BitmapFactory.decodeByteArray(data,0,data.length,o);
        }catch(Exception e){return null;}
    }
}
