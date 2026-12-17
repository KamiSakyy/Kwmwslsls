package com.tsuyu.line;

import android.app.*;
import android.os.*;
import android.webkit.WebView;
import org.json.*;
import java.lang.ref.WeakReference;
import java.util.*;
import java.util.concurrent.*;

public final class App extends Application {
    public static App instance;
    public final ExecutorService io=ioPool(),ui=uiPool(),discovery=discoveryPool();
    public final Handler main=new Handler(Looper.getMainLooper());
    public SecureStore store;
    public YoruCache cache;
    public ApiRepository api;
    public ImageLoader images;
    public boolean original;
    public TrafficMeter traffic;
    public MediaCache mediaCache;
    private DownloadHub downloads;
    private volatile WeakReference<Activity> currentActivity;
    public volatile int activePlayers,calendarTodayCount;private volatile boolean warmed;
    private static ExecutorService pool(String name,int core,int max,int priority){ThreadPoolExecutor e=new TaskQueue.Executor(core,max,20L,TimeUnit.SECONDS,new LinkedBlockingQueue<>(256),r->{Thread t=new Thread(r,name);t.setPriority(priority);return t;},new TaskQueue.Policy());e.allowCoreThreadTimeOut(true);return e;}
    private static ExecutorService ioPool(){int cores=Math.max(2,Runtime.getRuntime().availableProcessors());return pool("yoru-io",Math.max(4,Math.min(cores*2,16)),Math.max(8,Math.min(cores*4,32)),Thread.NORM_PRIORITY);}
    private static ExecutorService uiPool(){int cores=Math.max(2,Runtime.getRuntime().availableProcessors());return pool("yoru-ui",Math.max(2,Math.min(cores,8)),Math.max(4,Math.min(cores*2,16)),Thread.NORM_PRIORITY+1);}
    private static ExecutorService discoveryPool(){int cores=Math.max(2,Runtime.getRuntime().availableProcessors());return pool("yoru-bg",Math.max(2,Math.min(cores/2,4)),Math.max(4,Math.min(cores,8)),Thread.NORM_PRIORITY-1);}
    public synchronized DownloadHub downloads(){if(downloads==null)downloads=new DownloadHub(this,mediaCache);return downloads;}
    public void focusNow(String screen){Net.focus(screen);if(!"details".equals(screen)&&!"player".equals(screen))return;try{if(discovery instanceof java.util.concurrent.ThreadPoolExecutor){java.util.concurrent.ThreadPoolExecutor pool=(java.util.concurrent.ThreadPoolExecutor)discovery;for(Runnable task:pool.getQueue().toArray(new Runnable[0]))if(task instanceof Future)try{((Future<?>)task).cancel(false);}catch(Exception ignored){}pool.purge();}}catch(Exception ignored){}}
    public boolean savingMobile(){return store!=null&&traffic!=null&&store.dataSaver()&&traffic.mobile();}
    public boolean autoNextAllowed(){return store.autoNext();}
    @Override public void onTrimMemory(int level){super.onTrimMemory(level);if(images!=null)images.trimMemory(level);if(level>=TRIM_MEMORY_MODERATE&&cache!=null)cache.trimNow();}
    @Override public void onCreate(){super.onCreate();instance=this;registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks(){@Override public void onActivityCreated(Activity a,Bundle b){}@Override public void onActivityStarted(Activity a){}@Override public void onActivityResumed(Activity a){currentActivity=new WeakReference<>(a);}@Override public void onActivityPaused(Activity a){WeakReference<Activity> r=currentActivity;if(r!=null&&r.get()==a)currentActivity=null;}@Override public void onActivityStopped(Activity a){}@Override public void onActivitySaveInstanceState(Activity a,Bundle b){}@Override public void onActivityDestroyed(Activity a){WeakReference<Activity> r=currentActivity;if(r!=null&&r.get()==a)currentActivity=null;}});initShield();discovery.execute(()->YoruGuard.arm(this));original=true;store=new SecureStore(this);cache=new YoruCache(this);traffic=new TrafficMeter(this,store);mediaCache=new MediaCache(this);api=new ApiRepository(this);images=new ImageLoader(this);ServiceLocator.init(this);channels();io.execute(()->{try{store.preload();}catch(Exception ignored){}});main.post(this::afterFirstFrame);}
    private void initShield(){
        if(!BuildConfig.DEBUG)Thread.setDefaultUncaughtExceptionHandler((t,e)->{try{saveCrash(t,e);}catch(Throwable ignored){}try{android.os.Process.killProcess(android.os.Process.myPid());}catch(Throwable x){}System.exit(10);});
    }
    public static String formatCrash(Throwable e){
        if(e==null)return "unknown";
        StringBuilder sb=new StringBuilder();
        Throwable cur=e;
        int depth=0;
        while(cur!=null&&depth<4){
            if(depth>0)sb.append("\nCaused by: ");
            sb.append(cur.getClass().getName());
            String msg=cur.getMessage();
            if(msg!=null&&!msg.isEmpty())sb.append(": ").append(msg);
            StackTraceElement[] st=cur.getStackTrace();
            if(st!=null){
                int lim=Math.min(st.length,depth==0?10:6);
                for(int i=0;i<lim;i++)sb.append("\n  at ").append(st[i].toString());
            }
            cur=cur.getCause();
            depth++;
        }
        String s=sb.toString();
        return s.length()>1800?s.substring(0,1800):s;
    }
    private void saveCrash(Thread t,Throwable e){
        String header="Tsuyu "+BuildConfig.VERSION_NAME+" ("+BuildConfig.VERSION_CODE+") API "+Build.VERSION.SDK_INT+" ["+(t!=null?t.getName():"?")+"]\n";
        getSharedPreferences("tsuyu_diag",MODE_PRIVATE).edit().putString("last_crash",header+formatCrash(e)).commit();
    }
    public static String takeLastCrash(android.content.Context c){
        if(c==null)return null;
        try{
            android.content.SharedPreferences sp=c.getSharedPreferences("tsuyu_diag",MODE_PRIVATE);
            String s=sp.getString("last_crash",null);
            if(s!=null&&!s.isEmpty()){sp.edit().remove("last_crash").apply();return s;}
        }catch(Throwable ignored){}
        return null;
    }
    private void afterFirstFrame(){try{WebView.setWebContentsDebuggingEnabled(false);}catch(Exception ignored){}discovery.execute(()->{try{R1.schedule(this);ScheduledDownloads.schedule(this);SeriesWatcher.schedule(this);if(System.currentTimeMillis()-store.lastEpisodeCheckAt()>35L*60L*1000L)R1.checkSoon(this);}catch(Exception ignored){}});io.execute(()->{try{api.refreshProtection(false);}catch(Exception ignored){}});warmStartup();}
    public void warmStartup(){if(warmed)return;warmed=true;discovery.execute(()->Net.runBg(()->{try{calendarTodayCount=cache==null?0:cache.todayScheduleCount();}catch(Exception ignored){calendarTodayCount=0;}try{api.seed();}catch(Exception ignored){}try{long at=store.calendarCacheAt();if(System.currentTimeMillis()-at<25*60*1000L&&calendarTodayCount>0)return;ArrayList<ApiRepository.AiringItem> rows=api.airingSchedule(28,store.favorites());JSONArray json=ApiRepository.airingJson(rows);if(cache!=null)cache.schedule(json);store.calendarCache(json);calendarTodayCount=ApiRepository.todayCount(rows);}catch(Exception ignored){}}));io.execute(()->{try{if(cache!=null)cache.trimNow();}catch(Exception ignored){}});}
    private void channels(){TsuyuTheme.ensureUpdatesChannel(this);}
    public static Activity resumedActivity(){App a=instance;if(a==null||a.currentActivity==null)return null;Activity act=a.currentActivity.get();return (act!=null&&!act.isFinishing()&&!act.isDestroyed())?act:null;}
    public static App app(){return instance;}
}
