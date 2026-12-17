package com.tsuyu.line;

import android.app.job.*;
import android.os.SystemClock;
import androidx.media3.exoplayer.offline.*;
import java.util.List;
import java.util.concurrent.atomic.*;

public final class S2 extends JobService {
    private volatile Thread worker;
    private volatile AtomicBoolean cancelled;

    @Override public boolean onStartJob(JobParameters params) {
        if(worker!=null)return false;
        AtomicBoolean stop=new AtomicBoolean(false);
        cancelled=stop;
        worker=new Thread(()->{
            try { TaskQueue.attach(stop);checkPlans(stop); }
            catch(Exception ignored) {}
            finally {
                TaskQueue.detach();worker=null;
                App.app().main.post(()->{if(!stop.get()){jobFinished(params,false);App.app().discovery.execute(()->ScheduledDownloads.schedule(this));}});
            }
        },"tsuyu-scheduled-downloads");
        worker.setPriority(Thread.NORM_PRIORITY-1);
        worker.start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters params) {
        if(cancelled!=null)cancelled.set(true);
        Thread t=worker;
        if(t!=null)t.interrupt();
        return true;
    }

    private void checkPlans(AtomicBoolean stop) throws Exception {
        if(YoruGuard.blocked())return;
        App app=App.app();
        long deadline=SystemClock.elapsedRealtime()+75_000;
        try(ScheduledDownloads store=new ScheduledDownloads(this)) {
            for(ScheduledDownloads.Plan p:store.all()) {
                TaskQueue.check();
                if(stop.get()||SystemClock.elapsedRealtime()>=deadline)return;
                if(p.state.equals("queued")||p.next>System.currentTimeMillis())continue;

                Download existing=app.downloads().findCompleted(p.anime,p.episode);
                if(existing!=null&&existing.state==Download.STATE_COMPLETED) {
                    store.update(p.id,"queued","Серия уже скачана",0);
                    continue;
                }
                store.update(p.id,"waiting","Поиск серии по всем источникам…",System.currentTimeMillis()+ScheduledDownloads.PERIOD);
                try {
                    Anime fresh=app.api.details(Anime.from(p.anime.json()),true);
                    TaskQueue.check();
                    List<ApiRepository.DownloadOption> options=app.api.downloadOptions(fresh,null,p.episode,p.voice,p.quality,!p.voice.isEmpty());
                    ApiRepository.DownloadOption best=null;
                    for(ApiRepository.DownloadOption option:options) {
                        if(!ScheduledDownloadRules.matches(p.episode,p.voice,p.quality,option))continue;
                        if(best==null)best=option;
                        else if(p.quality<=0||p.quality==QualityPlus.BEST){
                            if(option.quality>best.quality)best=option;
                        }else {
                            if(Math.abs(option.quality-p.quality)<Math.abs(best.quality-p.quality))best=option;
                        }
                    }
                    TaskQueue.check();
                    if(stop.get()||!store.exists(p.id))continue;
                    if(best==null) {
                        store.update(p.id,"waiting","Ожидает выхода серии и озвучки",System.currentTimeMillis()+ScheduledDownloads.PERIOD);
                        continue;
                    }
                    if(getFilesDir().getUsableSpace()<100L*1024*1024) {
                        store.update(p.id,"waiting","Недостаточно места в памяти устройства",System.currentTimeMillis()+ScheduledDownloads.PERIOD);
                        continue;
                    }
                    final ApiRepository.DownloadOption chosen=best;
                    app.main.post(()->{
                        app.downloads().enqueue(p.anime,chosen.source,chosen.episode,chosen.quality);
                    });
                    store.update(p.id,"queued","Передано в загрузки ("+(chosen.voice.isEmpty()?chosen.episode.name:chosen.voice)+", "+chosen.quality+"p)",0);
                } catch(java.io.InterruptedIOException|InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                } catch(Exception e) {
                    store.update(p.id,"waiting","Источники временно недоступны — повторим проверку",System.currentTimeMillis()+ScheduledDownloads.PERIOD);
                }
            }
        }
    }
}
