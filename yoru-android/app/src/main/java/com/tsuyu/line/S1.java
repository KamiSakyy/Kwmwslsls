package com.tsuyu.line;

import android.app.Notification;
import android.app.PendingIntent;
import android.content.Intent;
import android.graphics.Bitmap;
import androidx.media3.exoplayer.offline.*;
import androidx.media3.exoplayer.scheduler.*;
import org.json.JSONObject;
import java.util.List;

public final class S1 extends DownloadService {
    private String cachedPosterUrl;
    private Bitmap cachedPosterBitmap;

    public S1(){super(2101,1000L,"yoru-downloads",R.string.download_channel_name,0);}
    @Override public void onCreate(){super.onCreate();}
    @Override protected DownloadManager getDownloadManager(){DownloadHub hub=App.app().downloads();hub.applyRequirements();hub.manager.resumeDownloads();return hub.manager;}
    @Override protected Scheduler getScheduler(){return new PlatformScheduler(this,2102);}

    @Override protected Notification getForegroundNotification(List<Download> downloads,int notMetRequirements){
        Download active=null;
        if(downloads!=null){
            for(Download d:downloads){
                if(d==null)continue;
                if(d.state==Download.STATE_DOWNLOADING||d.state==Download.STATE_QUEUED||d.state==Download.STATE_RESTARTING){
                    if(active==null||(active.state!=Download.STATE_DOWNLOADING&&d.state==Download.STATE_DOWNLOADING)){
                        active=d;
                    }
                }
            }
            if(active==null&&!downloads.isEmpty()){
                active=downloads.get(0);
            }
        }

        Intent intent=new Intent(this,A1.class).putExtra("openDownloads",true).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pending=PendingIntent.getActivity(this,2103,intent,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder b=new Notification.Builder(this,"yoru-downloads");
        b.setSmallIcon(R.drawable.ic_download);
        b.setContentIntent(pending);
        b.setOngoing(true);
        b.setOnlyAlertOnce(true);
        b.setShowWhen(false);
        b.setColor(ThemeManager.getAccent(this));
        b.setSubText("Загрузка · Tsuyu");

        if(active==null){
            b.setContentTitle("Загрузки");
            b.setContentText("Ожидание серий…");
            b.setProgress(0,0,false);
            return b.build();
        }

        JSONObject meta=DownloadHub.metadata(active);
        Anime anime=Anime.from(meta.optJSONObject("anime"));
        double epNum=meta.optDouble("episode",1.0);
        String animeTitle=Anime.valid(anime)?YoruBrain.title(anime):meta.optString("title","Загрузка");
        String epStr="Серия "+Ui.number(epNum);

        long downloaded=active.getBytesDownloaded();
        long total=active.contentLength;
        String sizeStr=Ui.bytes(downloaded);
        if(total>0){
            sizeStr+=" / "+Ui.bytes(total);
        }

        String contentText=epStr+" · "+sizeStr;
        if(notMetRequirements!=0){
            contentText=epStr+" · Ожидание сети (Wi-Fi)";
        }

        b.setContentTitle(animeTitle);
        b.setContentText(contentText);

        float pct=active.getPercentDownloaded();
        if(notMetRequirements!=0){
            b.setProgress(0,0,false);
        }else if(pct>=0){
            b.setProgress(100,(int)pct,false);
        }else{
            b.setProgress(100,0,true);
        }

        String posterUrl=meta.optString("episodePoster","");
        if(posterUrl.isEmpty()&&Anime.valid(anime)&&anime.screenshots.size()>=2){
            posterUrl=anime.screenshots.get(Math.abs((int)Math.floor(epNum)-1)%anime.screenshots.size());
        }
        if(posterUrl.isEmpty()&&Anime.valid(anime)){
            posterUrl=anime.poster;
        }

        Bitmap preview=getPoster(posterUrl);
        if(preview!=null){
            b.setLargeIcon(preview);
            b.setStyle(new Notification.BigPictureStyle().bigPicture(preview).setSummaryText(contentText));
        }else{
            b.setStyle(new Notification.BigTextStyle().bigText(contentText));
        }

        return b.build();
    }

    private Bitmap getPoster(String rawUrl){
        if(rawUrl==null||rawUrl.isEmpty())return null;
        if(rawUrl.equals(cachedPosterUrl)&&cachedPosterBitmap!=null&&!cachedPosterBitmap.isRecycled()){
            return cachedPosterBitmap;
        }
        App app=App.app();
        if(app!=null&&app.images!=null){
            Bitmap b=app.images.peek(rawUrl);
            if(b!=null){
                cachedPosterUrl=rawUrl;
                cachedPosterBitmap=b;
                return b;
            }
            app.images.prefetch(rawUrl);
        }
        return null;
    }

    @Override public void onTimeout(int startId,int foregroundServiceType){App.app().downloads().manager.pauseDownloads();stopSelf();}
}
