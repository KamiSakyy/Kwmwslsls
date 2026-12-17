package com.tsuyu.line;

import android.app.*;
import android.content.*;
import android.net.*;
import android.os.*;
import android.text.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.ViewCompat;
import androidx.recyclerview.widget.*;
import androidx.transition.AutoTransition;
import androidx.transition.TransitionManager;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.tsuyu.line.databinding.ActivityDetailsBinding;
import com.tsuyu.line.databinding.ItemChoiceRowBinding;
import com.tsuyu.line.databinding.ItemEpisodeSkeletonBinding;
import com.tsuyu.line.databinding.ItemEpisodeThumbBinding;
import com.tsuyu.line.databinding.SheetVoicePickerBinding;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;

public final class A3 extends AppCompatActivity {
    private ActivityDetailsBinding vb;
    private TsuyuChrome.NavController navCtrl;
    private RecyclerView episodeRecycler;
    private EpisodeAdapter episodeAdapter;
    private volatile Future<Anime.Playback> earlyPlayback;
    private Anime anime;
    private View root,body;
    private TextView state;
    private int generation,downloadsGeneration;
    private boolean loaded,episodesLoaded,favoriteCached;
    private String bucketCached="",relatedFilter="";private int selectedSeasonFilter=SeasonEpisodes.ALL_SEASONS;
    private JSONObject progressCached=new JSONObject();
    private HashMap<String,androidx.media3.exoplayer.offline.Download> completed=new HashMap<>();
    private Future<?> detailFuture,downloadFuture;
    private BottomSheetDialog watchVoiceDialog;
    private SheetVoicePickerBinding watchVoiceBinding;
    private int watchVoiceSelected;
    private boolean watchVoiceTouched;
    private WatchPack watchVoicePack;

    // View references for stable layout without removeAllViews thrashing
    private ImageView heroImage;
    private TextView heroTitle,heroMeta;
    private TextView chipOriginal,chipStatus;
    private ChipGroup chipGenres;
    private TextView aboutDesc;
    private LinearLayout screenshotsBox,screenshotsList;
    private LinearLayout trailerBox;
    private TextView startBtn,voiceCardLabel,collectBtn;
    private TextView progressHistoryText;
    private View episodesCard;
    private LinearLayout relatedBox,relatedList;
    private LinearLayout similarBox;
    private boolean viewsBuilt;
    private String lastLoadedPoster="";
    private LinearLayout extraMetaBox;
    private TextView queueChip;
    private boolean aboutExpanded=false;

    private static final class WatchPack {
        Anime.Playback playback;
        Anime.Episode episode;
        String[] names,values;
        int selected;
        int count;
    }

    public static boolean hasPlayable(Collection<Anime.Episode> list){
        if(list==null||list.isEmpty())return false;
        for(Anime.Episode e:list){
            if(e==null)continue;
            if(e.hasContent())return true;
        }
        return false;
    }

    @Override public void onCreate(Bundle b){
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        super.onCreate(b);
        if(!Ui.allow(this))return;
        try{App.app().focusNow("details");}catch(Exception ignored){}
        anime=Ui.intentAnime(this);
        int alertEp=getIntent().getIntExtra("alertEpisode",0);
        if(alertEp>0&&Anime.valid(anime))TsuyuTheme.markAlertRead(this,anime.key(),alertEp);
        if(!Anime.valid(anime)){finish();return;}
        YoruCache cache=App.app().cache;
        if(cache!=null){
            try{
                Anime cached=cache.detail(anime,14*24*60*60*1000L);
                if(Anime.valid(cached)){
                    SourceEngine.absorb(anime,cached);
                    anime=cached;
                    if(!anime.episodeList.isEmpty()&&hasPlayable(anime.episodeList))episodesLoaded=true;
                }
            }catch(Exception ignored){}
        }
        if(!LiveActionCatalog.isSource(anime)&&anime.episodeList.isEmpty()&&(anime.episodes>0||anime.episodesAired>0)){
            int count=anime.episodesAired>0?anime.episodesAired:anime.episodes;
            for(int i=1;i<=Math.min(count,120);i++){
                Anime.Episode ep=new Anime.Episode();
                ep.id=anime.id+"-"+i;
                ep.number=i;
                ep.name="Серия "+i;
                ep.lazy="yoru";
                ep.future=false;
                anime.episodeList.add(ep);
            }
        }
        Ui.refreshTheme(this);
        TsuyuMotion.applyEdgeToEdge(this);
        vb=ActivityDetailsBinding.inflate(getLayoutInflater());
        setContentView(vb.getRoot());
        root=vb.detailsHost;
        body=vb.detailsContent;
        TsuyuMotion.applySystemInsetsPadding(vb.detailsToolbar,false,true,false,false);
        TsuyuMotion.applySystemInsetsPadding(vb.bottomNav.getRoot(),false,false,false,true);
        TsuyuMotion.applySystemInsetsPadding(vb.navRail.getRoot(),true,true,false,true);
        ViewCompat.requestApplyInsets(vb.detailsHost);
        TsuyuMotion.installBackBridge(this);
        navCtrl=new TsuyuChrome.NavController(vb.bottomNav,vb.navRail,idx->TsuyuChrome.navigateFromSecondary(this,idx));
        navCtrl.syncMode(this);
        navCtrl.update(-1,TsuyuTheme.unreadAlertsCount()>0);
        buildViews();
        render();
        loadDownloads();
        loadFull();
    }

    @Override public void onConfigurationChanged(@NonNull Configuration newConfig){
        super.onConfigurationChanged(newConfig);
        if(navCtrl!=null)navCtrl.syncMode(this);
    }

    @Override protected void onResume(){
        super.onResume();
        if(body!=null){
            if(navCtrl!=null){navCtrl.syncMode(this);navCtrl.update(-1,TsuyuTheme.unreadAlertsCount()>0);}
            render();
            loadDownloads();
            ensureScreenshots(generation);
            if(anime!=null&&!hasPlayable(anime.episodeList)&&(detailFuture==null||detailFuture.isDone()))loadFull();
        }
    }

    private void loadFull(){
        int gen=++generation;
        if(detailFuture!=null)detailFuture.cancel(true);
        if(earlyPlayback!=null)earlyPlayback.cancel(true);
        int vCount=0;
        for(Anime.Episode e:anime.episodeList)if(e!=null)vCount+=e.variants.size();
        final boolean hasEps=episodesLoaded&&hasPlayable(anime.episodeList)&&anime.episodeList.size()>=Math.max(1,anime.episodesAired>0?anime.episodesAired:anime.episodes)&&ApiRepository.countVoices(anime)>=40;
        if(hasEps&&!anime.description.isEmpty()&&!anime.related.isEmpty())return;
        detailFuture=App.app().io.submit(()->{
            Anime seed=Anime.from(anime.json());
            final Future<Anime.Playback> early=App.app().io.submit(()->{
                Anime.Playback p=null;
                try{
                    Anime target=seed;
                    if(Src.u(129).equals(seed.source)||"tsuyu".equals(seed.source)||"yoru".equals(seed.source))target=App.app().api.yoruShell(seed);
                    p=App.app().api.playback(target,"henta".equals(seed.source)?"henta":"yoru");
                    if(p!=null&&p.video!=null&&!p.video.episodeList.isEmpty()&&hasPlayable(p.video.episodeList)){
                        final Anime.Playback readyP=p;
                        App.app().main.post(()->{
                            if(gen==generation&&!isFinishing()&&anime!=null){
                                anime.episodeList.clear();
                                anime.episodeList.addAll(readyP.video.episodeList);
                                anime.episodes=Math.max(anime.episodes,readyP.video.episodeList.size());
                                anime.episodesAired=Math.max(anime.episodesAired,Math.max(readyP.video.episodesAired,calcAired(readyP.video)));
                                anime.episodes=Math.max(anime.episodes,anime.episodesAired);
                                episodesLoaded=true;
                                completed.clear();
                                if(episodeAdapter!=null)episodeAdapter.updateRows();
                                render();
                                loadDownloads();
                                App.app().api.cachePlayback(anime,readyP);
                                try{
                                    JSONObject prog=App.app().store.progress(anime);
                                    double targetEp=prog!=null&&prog.optDouble("episode",0)>0?prog.optDouble("episode",1):1;
                                    String prefV=App.app().store.voiceFor(anime);
                                    if(prefV.isEmpty())prefV=App.app().store.voicePreference();
                                    SmartVideoOpener.prewarmEpisode(A3.this,anime,readyP,targetEp,prefV);
                                }catch(Throwable ignored){}
                            }
                        });
                    }
                }catch(Exception e){return null;}
                return p;
            });
            earlyPlayback=early;
            Anime meta=seed;
            try{
                meta=App.app().api.quickDetails(seed);
                final Anime fast=meta;
                App.app().main.post(()->{
                    if(gen==generation&&!isFinishing()){
                        if(fast!=null){
                            if(anime!=null&&!anime.episodeList.isEmpty()){
                                fast.episodeList.clear();
                                fast.episodeList.addAll(anime.episodeList);
                                fast.episodes=Math.max(fast.episodes,anime.episodes);
                                fast.episodesAired=Math.max(fast.episodesAired,anime.episodesAired);
                            }
                            if(anime!=null&&fast.description.isEmpty()&&!anime.description.isEmpty())fast.description=anime.description;
                            if(anime!=null&&fast.poster.isEmpty()&&!anime.poster.isEmpty())fast.poster=anime.poster;
                            if(anime!=null&&fast.score<=0&&anime.score>0)fast.score=anime.score;
                            anime=fast;
                            loaded=true;
                            franchiseQueued=false;
                            if(!anime.episodeList.isEmpty()&&hasPlayable(anime.episodeList)){
                                episodesLoaded=true;
                                completed.clear();
                            }
                        }
                        render();
                        loadDownloads();
                        triggerEnrich(gen);
                    }
                });
            }catch(Exception ignored){}
            if(hasEps&&!anime.description.isEmpty())return;
            Anime.Playback p=null;
            try{p=early.get(5000,TimeUnit.MILLISECONDS);}catch(Exception ignored){}
            if(p!=null&&p.video!=null&&!p.video.episodeList.isEmpty()&&hasPlayable(p.video.episodeList)){
                final Anime metaSnapshot=Anime.from(meta.json());
                if(anime!=null&&metaSnapshot.description.isEmpty()&&!anime.description.isEmpty())metaSnapshot.description=anime.description;
                if(anime!=null&&metaSnapshot.poster.isEmpty()&&!anime.poster.isEmpty())metaSnapshot.poster=anime.poster;
                metaSnapshot.episodeList.clear();
                metaSnapshot.episodeList.addAll(p.video.episodeList);
                metaSnapshot.episodesAired=Math.max(metaSnapshot.episodesAired,Math.max(p.video.episodesAired,calcAired(p.video)));
                metaSnapshot.episodes=Math.max(Math.max(metaSnapshot.episodes,p.video.episodes),Math.max(metaSnapshot.episodeList.size(),metaSnapshot.episodesAired));
                for(Anime r:meta.related){
                    if(r==null)continue;
                    boolean hasM=false;
                    for(Anime x:metaSnapshot.related)if(x!=null&&x.key().equals(r.key())){hasM=true;break;}
                    if(!hasM)metaSnapshot.related.add(r);
                }
                for(Anime r:p.video.related){
                    if(r==null)continue;
                    boolean has=false;
                    for(Anime x:metaSnapshot.related)if(x!=null&&x.key().equals(r.key())){has=true;break;}
                    if(!has)metaSnapshot.related.add(r);
                }
                for(String u:p.video.screenshots)if(!u.isEmpty()&&!metaSnapshot.screenshots.contains(u)&&metaSnapshot.screenshots.size()<12)metaSnapshot.screenshots.add(u);
                Anime ready=metaSnapshot;
                YoruCache db=App.app()==null?null:App.app().cache;
                if(db!=null)try{db.detail(ready);}catch(Exception ignored){}
                App.app().main.post(()->{
                    if(gen==generation&&!isFinishing()){
                        anime=ready;
                        loaded=true;
                        episodesLoaded=true;
                        completed.clear();
                        postersFilled=false;
                        franchiseQueued=false;
                        render();
                        loadDownloads();
                        triggerEnrich(gen);
                    }
                });
                early.cancel(true);
                return;
            }
            try{
                Anime target=meta;
                if(Src.u(129).equals(meta.source)||"tsuyu".equals(meta.source)||"yoru".equals(meta.source))target=App.app().api.yoruShell(meta);
                Anime full=App.app().api.details(target,true);
                if(full!=null&&!full.episodeList.isEmpty()&&hasPlayable(full.episodeList)){
                    final Anime ready=Anime.from(meta.json());
                    if(full!=null&&ready.description.isEmpty()&&!full.description.isEmpty())ready.description=full.description;
                    if(anime!=null&&ready.description.isEmpty()&&!anime.description.isEmpty())ready.description=anime.description;
                    if(full!=null&&ready.poster.isEmpty()&&!full.poster.isEmpty())ready.poster=full.poster;
                    if(anime!=null&&ready.poster.isEmpty()&&!anime.poster.isEmpty())ready.poster=anime.poster;
                    ready.episodeList.clear();
                    ready.episodeList.addAll(full.episodeList);
                    ready.episodesAired=Math.max(ready.episodesAired,Math.max(full.episodesAired,calcAired(full)));
                    ready.episodes=Math.max(Math.max(ready.episodes,full.episodes),Math.max(ready.episodeList.size(),ready.episodesAired));
                    for(Anime r:meta.related){
                        if(r==null)continue;
                        boolean hasM=false;
                        for(Anime x:ready.related)if(x!=null&&x.key().equals(r.key())){hasM=true;break;}
                        if(!hasM)ready.related.add(r);
                    }
                    for(Anime r:full.related){
                        if(r==null)continue;
                        boolean has=false;
                        for(Anime x:ready.related)if(x!=null&&x.key().equals(r.key())){has=true;break;}
                        if(!has)ready.related.add(r);
                    }
                    for(String u:full.screenshots)if(!u.isEmpty()&&!ready.screenshots.contains(u)&&ready.screenshots.size()<12)ready.screenshots.add(u);
                    YoruCache db=App.app()==null?null:App.app().cache;
                    if(db!=null)try{db.detail(ready);}catch(Exception ignored){}
                    App.app().main.post(()->{
                        if(gen==generation&&!isFinishing()){
                            anime=ready;
                            loaded=true;
                            episodesLoaded=true;
                            completed.clear();
                            postersFilled=false;
                            franchiseQueued=false;
                            render();
                            loadDownloads();
                            triggerEnrich(gen);
                        }
                    });
                    early.cancel(true);
                    return;
                }
            }catch(Exception ignored){}
            try{
                YoruCache dbEnd=App.app()==null?null:App.app().cache;
                if(dbEnd!=null){
                    Anime cachedEnd=dbEnd.detail(seed,14*24*60*60*1000L);
                    if(Anime.valid(cachedEnd)&&!cachedEnd.episodeList.isEmpty()&&hasPlayable(cachedEnd.episodeList)){
                        final Anime ce=cachedEnd;
                        App.app().main.post(()->{
                            if(!isFinishing()&&gen==generation&&anime!=null&&(anime.episodeList.isEmpty()||!hasPlayable(anime.episodeList))){
                                anime.episodeList.clear();
                                anime.episodeList.addAll(ce.episodeList);
                                anime.episodes=Math.max(anime.episodes,ce.episodes);
                                anime.episodesAired=Math.max(anime.episodesAired,ce.episodesAired);
                                episodesLoaded=true;
                                render();
                            }
                        });
                    }
                }
            }catch(Exception ignored){}
            early.cancel(true);
            App.app().main.post(()->{
                if(!isFinishing()&&gen==generation){
                    loaded=true;
                    episodesLoaded=true;
                    if(state!=null&&anime.episodeList.isEmpty())state.setText("Серии временно недоступны");
                    ensureScreenshots(gen);
                }
            });
        });
    }

    private void ensureScreenshots(int gen){
        if(anime==null||!anime.screenshots.isEmpty())return;
        final Anime seed=Anime.from(anime.json());
        App.app().io.execute(()->{
            try{
                ArrayList<String> shots=App.app().api.screenshotsOf(seed);
                if(shots.isEmpty())return;
                App.app().main.post(()->{
                    if(gen!=generation||isFinishing()||anime==null)return;
                    boolean added=false;
                    for(String u:shots)if(!u.isEmpty()&&!anime.screenshots.contains(u)&&anime.screenshots.size()<12){
                        anime.screenshots.add(u);
                        added=true;
                    }
                    if(added){
                        updateScreenshots();
                        prepareEpisodeDisplay();
                        if(episodeAdapter!=null)episodeAdapter.updateRows();
                    }
                });
            }catch(Exception ignored){}
        });
    }

    private void loadDownloads(){
        final int gen=++downloadsGeneration;
        if(downloadFuture!=null)downloadFuture.cancel(true);
        final Anime snapshot=Anime.from(anime.json());
        downloadFuture=App.app().ui.submit(()->{
            HashMap<String,androidx.media3.exoplayer.offline.Download> rows=App.app().downloads().completedEpisodes(snapshot);
            App.app().main.post(()->{
                if(gen==downloadsGeneration&&!isFinishing()){
                    if(!completed.keySet().equals(rows.keySet())){
                        completed=rows;
                        if(episodeAdapter!=null)episodeAdapter.updateRows();
                    }else completed=rows;
                }
            });
        });
    }

    private void buildViews(){
        if(viewsBuilt)return;
        viewsBuilt=true;

        heroImage=vb.heroImage;
        heroImage.setOnClickListener(v->{
            if(anime!=null){
                String pUrl=anime.poster!=null&&!anime.poster.isEmpty()?anime.poster:lastLoadedPoster;
                if(pUrl!=null&&!pUrl.isEmpty())Ui.openImage(this,pUrl,YoruBrain.title(anime));
            }
        });
        vb.detailsBack.setOnClickListener(v->supportFinishAfterTransition());
        vb.detailsBookmark.setOnClickListener(v->{
            TsuyuMotion.springPop(vb.detailsBookmark,0.82f);
            Ui.bucketDialog(this,anime,this::render);
        });
        vb.detailsBookmark.setOnLongClickListener(v->{TsuyuChrome.showAnimeMenu(this,anime,this::render);return true;});
        vb.detailsAppBar.addOnOffsetChangedListener((appBar,verticalOffset)->{
            int range=Math.max(1,appBar.getTotalScrollRange());
            float frac=Math.min(1f,Math.abs(verticalOffset)/(float)range);
            float titleAlpha=frac>0.62f?Math.min(1f,(frac-0.62f)/0.28f):0f;
            vb.detailsToolbarTitle.setAlpha(titleAlpha);
        });

        heroTitle=vb.heroTitle;
        heroMeta=vb.heroMeta;
        startBtn=vb.btnStart;
        collectBtn=vb.btnCollect;
        TsuyuMotion.ripplePress(vb.btnStart);
        vb.btnStart.setOnClickListener(v->{
            JSONObject history=progressCached;
            double startEpisode=history.optDouble("episode",1);
            long seekMs=history.optLong("time",0)*1000L;
            String storedMode=history.optString("playerMode","yoru");
            androidx.media3.exoplayer.offline.Download offline=completed.get(DownloadHub.episodeKey(startEpisode));
            if(offline!=null)Ui.openOffline(this,offline.request.id,anime,startEpisode,seekMs);
            else openWatch(startEpisode,storedMode);
        });
        TsuyuMotion.ripplePress(vb.btnCollect);
        vb.btnCollect.setOnClickListener(v->Ui.bucketDialog(this,anime,this::render));

        LinearLayout quickRow=vb.detailsQuickRow;
        queueChip=actionPill("Смотреть позже",()->{
            TsuyuTheme.toggleWatchLater(this,anime);
            updateViews();
        });
        quickRow.addView(queueChip,pillLp(8));
        quickRow.addView(actionPill("Озвучка",()->chooseWatchVoice(progressCached.optDouble("episode",1),"yoru")),pillLp(8));
        quickRow.addView(actionPill("Скачать",()->DownloadActions.chooseEpisodeFast(this,anime,currentPlayback(),progressCached.optDouble("episode",1),anime.episodeList)),pillLp(8));
        quickRow.addView(actionPill("Скачать дальше",()->DownloadActions.chooseBatchFast(this,anime,currentPlayback(),progressCached.optDouble("episode",1),anime.episodeList)),pillLp(8));
        quickRow.addView(actionPill("Поделиться",()->TsuyuChrome.shareAnime(this,anime)),pillLp(0));

        progressHistoryText=vb.detailsProgressText;
        state=new TextView(this);

        TsuyuChrome.bindSectionHeader(vb.secEpisodes,"Серии","Все серии >",this::showAllEpisodesDialog);
        episodesCard=vb.detailsEpisodesEmpty;
        episodeRecycler=vb.detailsEpisodesRv;
        episodeRecycler.setLayoutManager(new LinearLayoutManager(this,LinearLayoutManager.HORIZONTAL,false));
        episodeRecycler.setItemViewCacheSize(16);
        episodeRecycler.setNestedScrollingEnabled(false);
        episodeRecycler.setItemAnimator(null);
        episodeAdapter=new EpisodeAdapter();
        episodeRecycler.setAdapter(episodeAdapter);

        TsuyuChrome.bindSectionHeader(vb.secAbout,"Описание","",null);
        aboutDesc=vb.aboutDesc;
        extraMetaBox=vb.aboutExtraBox;
        chipOriginal=vb.chipOriginal;
        chipGenres=vb.chipGenres;
        chipStatus=vb.chipStatus;
        voiceCardLabel=vb.voiceCardLabel;
        vb.detailsAboutWrap.setOnClickListener(v->{
            aboutExpanded=!aboutExpanded;
            TsuyuMotion.hapticTick(v);
            if(TsuyuMotion.animationsEnabled(this)){
                AutoTransition tr=new AutoTransition();
                tr.setDuration(220L);
                tr.setInterpolator(TsuyuMotion.FAST_OUT_SLOW_IN);
                TransitionManager.beginDelayedTransition(vb.detailsContent,tr);
                vb.aboutChevron.animate().rotation(aboutExpanded?180f:0f).setDuration(220L).start();
            }else{
                vb.aboutChevron.setRotation(aboutExpanded?180f:0f);
            }
            aboutDesc.setMaxLines(aboutExpanded?Integer.MAX_VALUE:4);
            aboutDesc.setEllipsize(aboutExpanded?null:TextUtils.TruncateAt.END);
            extraMetaBox.setVisibility(aboutExpanded?View.VISIBLE:View.GONE);
        });

        similarBox=vb.detailsSimilarBox;
        screenshotsBox=vb.detailsScreenshotsBox;
        TsuyuChrome.bindSectionHeader(vb.secShots,"Кадры","",null);
        screenshotsList=vb.detailsScreenshotsList;
        trailerBox=vb.detailsTrailerBox;
        relatedBox=vb.detailsRelatedBox;
        TsuyuTheme.applyCustomFont(vb.getRoot());
    }

    private TextView actionPill(String label,Runnable action){
        TextView tv=Ui.text(this,label,12,TsuyuTheme.TEXT_SEC,false);
        tv.setSingleLine(true);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(Ui.dp(this,12),Ui.dp(this,6),Ui.dp(this,12),Ui.dp(this,6));
        tv.setBackground(TsuyuTheme.box(this,TsuyuTheme.SURFACE,TsuyuTheme.LINE,18,0.8f));
        Ui.press(tv);
        tv.setOnClickListener(v->{if(action!=null)action.run();});
        return tv;
    }

    private LinearLayout.LayoutParams pillLp(int rightDp){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,Ui.dp(this,34));
        if(rightDp>0)lp.rightMargin=Ui.dp(this,rightDp);
        return lp;
    }

    private List<Integer> episodeSeasons(){
        if(!LiveActionCatalog.isSource(anime))return Collections.emptyList();
        int category=LiveActionCatalog.categoryOfAnime(anime);
        if(category!=LiveActionCatalog.SERIES&&category!=LiveActionCatalog.DORAMAS)return Collections.emptyList();
        return SeasonEpisodes.seasons(anime.episodeList);
    }

    private void chooseEpisodeSeason(int season){
        if(selectedSeasonFilter==season)return;
        selectedSeasonFilter=season;
        renderSeasonSelector();
        if(episodeAdapter!=null)episodeAdapter.updateRows();
    }

    private void bindSeasonChips(LinearLayout row,List<Integer> seasons,int selected,java.util.function.IntConsumer onSelect){
        row.removeAllViews();
        addSeasonChip(row,SeasonEpisodes.ALL_SEASONS,selected,onSelect);
        for(int season:seasons)addSeasonChip(row,season,selected,onSelect);
    }

    private void addSeasonChip(LinearLayout row,int season,int selected,java.util.function.IntConsumer onSelect){
        TextView chip=Ui.chip(this,SeasonEpisodes.seasonLabel(season),selected==season,()->onSelect.accept(season));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);
        lp.rightMargin=Ui.dp(this,7);
        row.addView(chip,lp);
    }

    private void renderSeasonSelector(){
        if(vb==null)return;
        List<Integer> seasons=episodeSeasons();
        LinearLayout row=vb.detailsSeasonRow;
        row.removeAllViews();
        if(seasons.isEmpty()){
            vb.detailsSeasonScroll.setVisibility(View.GONE);
            selectedSeasonFilter=SeasonEpisodes.ALL_SEASONS;
            TsuyuChrome.bindSectionHeader(vb.secEpisodes,"Серии","Все серии >",this::showAllEpisodesDialog);
            return;
        }
        if(selectedSeasonFilter!=SeasonEpisodes.ALL_SEASONS&&!seasons.contains(selectedSeasonFilter))selectedSeasonFilter=SeasonEpisodes.ALL_SEASONS;
        vb.detailsSeasonScroll.setVisibility(View.VISIBLE);
        bindSeasonChips(row,seasons,selectedSeasonFilter,this::chooseEpisodeSeason);
        String heading=selectedSeasonFilter==SeasonEpisodes.ALL_SEASONS?"Серии · все сезоны":"Сезон "+selectedSeasonFilter+" · серии";
        TsuyuChrome.bindSectionHeader(vb.secEpisodes,heading,"Все серии >",this::showAllEpisodesDialog);
    }

    private void showAllEpisodesDialog(){
        if(anime==null||anime.episodeList.isEmpty()){
            Ui.toast(this,"Список серий ещё загружается");
            return;
        }
        LinearLayout col=Ui.column(this);
        final Dialog[] ref=new Dialog[1];
        LinearLayout tools=Ui.row(this);
        tools.addView(actionPill("Озвучка: "+defaultVoiceName(),()->{if(ref[0]!=null)ref[0].dismiss();chooseWatchVoice(progressCached.optDouble("episode",1),"yoru");}),pillLp(8));
        tools.addView(actionPill("Скачать дальше",()->{if(ref[0]!=null)ref[0].dismiss();DownloadActions.chooseBatchFast(this,anime,currentPlayback(),progressCached.optDouble("episode",1),anime.episodeList);}),pillLp(0));
        col.addView(tools);
        Ui.space(col,10);

        List<Integer> seasons=episodeSeasons();
        final int[] dialogSeason={selectedSeasonFilter};
        final LinearLayout[] listHolder={null};
        if(!seasons.isEmpty()){
            HorizontalScrollView seasonScroll=new HorizontalScrollView(this);
            seasonScroll.setHorizontalScrollBarEnabled(false);
            seasonScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
            LinearLayout seasonRow=Ui.row(this);
            final java.util.function.IntConsumer[] chooseDialogSeason=new java.util.function.IntConsumer[1];
            chooseDialogSeason[0]=season->{
                dialogSeason[0]=season;
                chooseEpisodeSeason(season);
                bindSeasonChips(seasonRow,seasons,dialogSeason[0],chooseDialogSeason[0]);
                renderAllEpisodeRows(listHolder[0],dialogSeason[0],ref);
            };
            bindSeasonChips(seasonRow,seasons,dialogSeason[0],chooseDialogSeason[0]);
            seasonScroll.addView(seasonRow);
            col.addView(seasonScroll,new LinearLayout.LayoutParams(-1,-2));
            Ui.space(col,10);
        }

        ScrollView sc=new ScrollView(this);
        sc.setVerticalScrollBarEnabled(false);
        LinearLayout list=Ui.column(this);
        listHolder[0]=list;
        renderAllEpisodeRows(list,dialogSeason[0],ref);
        sc.addView(list);
        int visibleCount=anime.episodeList.size();
        col.addView(sc,new LinearLayout.LayoutParams(-1,Math.min(Ui.dp(this,460),Ui.dp(this,Math.max(120,visibleCount*62)))));
        String sheetTitle=seasons.isEmpty()?"Все серии ("+anime.episodeList.size()+")":"Серии · выберите сезон";
        ref[0]=TsuyuChrome.showBottomSheet(this,sheetTitle,col);
    }

    private void renderAllEpisodeRows(LinearLayout list,int season,Dialog[] ref){
        if(list==null||anime==null)return;
        list.removeAllViews();
        List<Anime.Episode> episodes=SeasonEpisodes.inSeason(anime.episodeList,season);
        if(episodes.isEmpty()){
            list.addView(Ui.text(this,"В этом сезоне пока нет доступных серий",12,TsuyuTheme.MUTED,false));
            return;
        }
        for(Anime.Episode ep:episodes){
            if(ep==null)continue;
            boolean future=futureEpisode(ep);
            boolean current=Math.abs(progressCached.optDouble("episode",-9999)-ep.number)<0.001;
            boolean done=completed.containsKey(DownloadHub.episodeKey(ep.number));
            LinearLayout row=Ui.row(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Ui.dp(this,12),Ui.dp(this,10),Ui.dp(this,12),Ui.dp(this,10));
            row.setBackground(current
                    ?TsuyuTheme.box(this,TsuyuTheme.accentSoft(Ui.PURPLE),TsuyuTheme.accentBorder(Ui.PURPLE),12,1f)
                    :TsuyuTheme.box(this,TsuyuTheme.CARD,TsuyuTheme.LINE,12,0.7f));
            LinearLayout info=Ui.column(this);
            String title=(current?"▶ ":"")+SeasonEpisodes.episodeLabel(ep,App.app().store.spoilerSafe());
            TextView tv=Ui.text(this,title,13,current?TsuyuTheme.accentLink(Ui.PURPLE):TsuyuTheme.TEXT,true);
            tv.setMaxLines(1);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            info.addView(tv);
            String sub=future?episodeDate(ep):(ep.duration>0?Ui.time(ep.duration):(done?"Скачана":"Доступна"));
            if(!sub.isEmpty()){Ui.space(info,2);info.addView(Ui.text(this,sub,11,done?TsuyuTheme.accentLink(Ui.PURPLE):TsuyuTheme.MUTED,false));}
            row.addView(info,new LinearLayout.LayoutParams(0,-2,1f));

            TextView dl=Ui.text(this,done?"✓":"↓",14,done?TsuyuTheme.accentLink(Ui.PURPLE):TsuyuTheme.MUTED,true);
            dl.setGravity(Gravity.CENTER);
            dl.setBackground(TsuyuTheme.circle(this,TsuyuTheme.SURFACE,TsuyuTheme.LINE,0.8f));
            Ui.press(dl);
            dl.setOnClickListener(v->{
                if(done){
                    androidx.media3.exoplayer.offline.Download d=completed.get(DownloadHub.episodeKey(ep.number));
                    if(d!=null){if(ref[0]!=null)ref[0].dismiss();Ui.openOffline(this,d.request.id,anime,ep.number);}
                }else{
                    if(ref[0]!=null)ref[0].dismiss();
                    DownloadActions.prepare(this,anime,currentPlayback(),ep.number);
                }
            });
            row.addView(dl,Ui.lp(this,34,34));
            Ui.press(row);
            row.setOnClickListener(v->{
                if(ref[0]!=null)ref[0].dismiss();
                androidx.media3.exoplayer.offline.Download d=completed.get(DownloadHub.episodeKey(ep.number));
                if(d!=null)Ui.openOffline(this,d.request.id,anime,ep.number);
                else openWatch(ep.number,"yoru");
            });
            list.addView(row,new LinearLayout.LayoutParams(-1,-2));
            Ui.space(list,7);
        }
    }

    private void render(){
        if(anime==null)return;
        progressCached=App.app().store.progress(anime);
        bucketCached=App.app().store.bucket(anime);
        favoriteCached=App.app().store.favorite(anime);
        prepareEpisodeDisplay();
        updateViews();
    }

    private void updateViews(){
        if(anime==null||!viewsBuilt)return;

        String mainTitle=YoruBrain.title(anime);
        heroTitle.setText(mainTitle);
        vb.detailsToolbarTitle.setText(mainTitle);
        StringBuilder meta=new StringBuilder();
        if(anime.year>0)meta.append(anime.year);
        if(anime.genres!=null&&!anime.genres.isEmpty()){
            if(meta.length()>0)meta.append(" · ");
            meta.append(anime.genres.get(0));
        }
        if(anime.score>0){
            if(meta.length()>0)meta.append(" · ");
            meta.append(String.format(Locale.US,"★ %.1f",anime.score));
        }
        String eps=anime.episodesLine();
        if(!eps.isEmpty()){
            if(meta.length()>0)meta.append(" · ");
            meta.append(eps);
        }
        heroMeta.setText(meta.toString());

        String posterUrl=anime.poster==null?"":anime.poster;
        String heroKey=posterUrl+"#"+(anime.screenshots.isEmpty()?"":anime.screenshots.get(0));
        if(!heroKey.equals(lastLoadedPoster)){
            lastLoadedPoster=heroKey;
            TsuyuTheme.loadWideThumb(heroImage,anime);
        }
        vb.detailsBookmark.setImageResource(favoriteCached?R.drawable.ic_v_bookmark_filled:R.drawable.ic_v_bookmark);
        vb.detailsBookmark.setImageTintList(ColorStateList.valueOf(favoriteCached?TsuyuTheme.accent():Color.WHITE));
        if(queueChip!=null){
            boolean inQ=TsuyuTheme.isInWatchLater(anime);
            queueChip.setText(inQ?"✓ В «Смотреть позже»":"Смотреть позже");
            queueChip.setTextColor(inQ?TsuyuTheme.TEXT:TsuyuTheme.TEXT_SEC);
            queueChip.setBackground(inQ
                    ?TsuyuTheme.box(this,TsuyuTheme.accentSoft(Ui.PURPLE),TsuyuTheme.accentBorder(Ui.PURPLE),18,1f)
                    :TsuyuTheme.box(this,TsuyuTheme.SURFACE,TsuyuTheme.LINE,18,0.8f));
        }

        if(!anime.original.isEmpty()&&!anime.original.equals(anime.title)){
            chipOriginal.setVisibility(View.VISIBLE);
            chipOriginal.setText(anime.original);
        }else{
            chipOriginal.setVisibility(View.GONE);
        }
        updateGenres();
        String status=anime.statusLabel();
        String next=anime.ongoing()&&!anime.nextEpisodeAt.isEmpty()?" · следующая: "+airText(anime.nextEpisodeAt):"";
        String studio=anime.studio.isEmpty()?"":" · "+anime.studio;
        chipStatus.setText(status+studio+next+(anime.age.isEmpty()?"":" · "+anime.age));

        updateAbout();
        updateScreenshots();
        updateTrailer();

        JSONObject history=progressCached;
        double startEpisode=history.optDouble("episode",1);
        androidx.media3.exoplayer.offline.Download offline=completed.get(DownloadHub.episodeKey(startEpisode));
        String cta;
        if(anime.blocked)cta="Ограничено";
        else if(offline!=null)cta="▶ Скачанная · "+Ui.number(startEpisode);
        else if(history.length()>0)cta="▶ Продолжить · "+Ui.number(startEpisode);
        else cta="▶ Начать просмотр";
        int accent=TsuyuTheme.accent();
        String cleanCta=cta.startsWith("▶ ")?cta.substring(2):cta;
        vb.btnStart.setText(cleanCta);
        vb.btnStart.setBackgroundTintList(ColorStateList.valueOf(accent));
        vb.btnStart.setTextColor(TsuyuTheme.onAccent(accent));
        vb.btnStart.setIconTint(ColorStateList.valueOf(TsuyuTheme.onAccent(accent)));
        vb.btnStart.setEnabled(!anime.blocked);
        vb.btnStart.setAlpha(anime.blocked?.45f:1f);

        String bLabel=TsuyuTheme.bucketTitle(bucketCached);
        vb.btnCollect.setText(favoriteCached?(bLabel.isEmpty()?"В избранном":bLabel):"В избранное");
        vb.btnCollect.setIconResource(favoriteCached?R.drawable.ic_v_check_circle:R.drawable.ic_v_plus);
        vb.btnCollect.setBackgroundTintList(ColorStateList.valueOf(favoriteCached?TsuyuTheme.accentSoft(accent):TsuyuTheme.cardColor()));
        vb.btnCollect.setStrokeColor(ColorStateList.valueOf(favoriteCached?TsuyuTheme.accentBorder(accent):TsuyuTheme.lineColor()));

        String available=availableVoices();
        voiceCardLabel.setText((!available.isEmpty()?available:defaultVoiceName())+" · "+ratingLine()+" · "+qualityName(App.app().store.quality()));

        if(history.length()>0){
            progressHistoryText.setVisibility(View.VISIBLE);
            progressHistoryText.setText("Остановились на серии "+Ui.number(history.optDouble("episode",1))+" · "+Ui.time(history.optInt("time")));
        }else{
            progressHistoryText.setVisibility(View.GONE);
        }

        renderSeasonSelector();
        boolean hasEpisodes=!anime.episodeList.isEmpty();
        boolean showSkeleton=!hasEpisodes&&!loaded;
        if(hasEpisodes||showSkeleton){
            episodesCard.setVisibility(View.GONE);
            episodeRecycler.setVisibility(View.VISIBLE);
            if(episodeAdapter!=null)episodeAdapter.updateRows(showSkeleton);
        }else{
            episodesCard.setVisibility(View.VISIBLE);
            episodeRecycler.setVisibility(View.GONE);
        }

        updateRelated();
        updateSimilar();
    }

    private void updateGenres(){
        if(chipGenres==null||chipGenres.getChildCount()>0||anime==null||anime.genres.isEmpty())return;
        for(String g:anime.genres.subList(0,Math.min(10,anime.genres.size()))){
            Chip chip=new Chip(this);
            chip.setText(g);
            chip.setChipBackgroundColor(ColorStateList.valueOf(TsuyuTheme.surfaceColor()));
            chip.setChipStrokeColor(ColorStateList.valueOf(TsuyuTheme.lineColor()));
            chip.setChipStrokeWidth(Ui.dp(this,1));
            chip.setTextColor(TsuyuTheme.TEXT_SEC);
            chip.setOnClickListener(v->openGenreSearch(g));
            chipGenres.addView(chip);
        }
    }

    private void updateAbout(){
        if(aboutDesc==null||anime==null)return;
        if(App.app().store.spoilerSafe()&&!anime.description.isEmpty()){
            aboutDesc.setText("Описание скрыто режимом без спойлеров");
            return;
        }
        aboutDesc.setText(anime.description.isEmpty()?"Описание пока недоступно":anime.description);
        if(anime.description.isEmpty()){
            final Anime snap=anime;
            final int gen=generation;
            App.app().discovery.execute(()->{
                String desc=App.app().api.ensureDescription(snap);
                if(desc!=null&&!desc.isEmpty()){
                    snap.description=desc;
                    YoruCache db=App.app().cache;
                    if(db!=null)try{db.detail(snap);}catch(Exception ignored){}
                    App.app().main.post(()->{
                        if(!dead()&&gen==generation&&anime!=null&&(anime==snap||anime.key().equals(snap.key()))){
                            anime.description=desc;
                            aboutDesc.setText(desc);
                        }
                    });
                }
            });
        }
    }

    private void updateScreenshots(){
        if(screenshotsList==null||anime==null)return;
        ArrayList<String> urls=new ArrayList<>();
        for(String s:anime.screenshots){
            String u=ApiRepository.safeUrl(s);
            if(!u.isEmpty()&&!urls.contains(u))urls.add(u);
            if(urls.size()>=12)break;
        }
        if(urls.isEmpty()&&anime.episodeList!=null){
            for(Anime.Episode e:anime.episodeList){
                if(e==null||e.poster==null||e.poster.isEmpty()||e.poster.equals(anime.poster))continue;
                String u=ApiRepository.safeUrl(e.poster);
                if(!u.isEmpty()&&!urls.contains(u))urls.add(u);
                if(urls.size()>=12)break;
            }
        }
        if(urls.isEmpty()){
            screenshotsBox.setVisibility(View.GONE);
            return;
        }
        screenshotsBox.setVisibility(View.VISIBLE);
        screenshotsList.removeAllViews();
        for(int i=0;i<Math.min(12,urls.size());i++){
            FrameLayout frame=new FrameLayout(this);
            frame.setBackground(Ui.shape(Ui.CARD,15,this));
            frame.setClipToOutline(true);
            ImageView img=new ImageView(this);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            frame.addView(img,new FrameLayout.LayoutParams(-1,-1));
            String url=urls.get(i);
            App.app().images.load(img,url,anime.key()+":shot:"+i);
            final String open=url;
            frame.setOnClickListener(v->Ui.openImage(this,open,YoruBrain.title(anime)));
            Ui.press(frame);
            LinearLayout.LayoutParams lp=Ui.lp(this,194,109);
            lp.rightMargin=Ui.dp(this,9);
            screenshotsList.addView(frame,lp);
        }
    }

    private void updateTrailer(){
        if(trailerBox==null||anime==null)return;
        if(trailerBox.getChildCount()>0)return;
        String url=ApiRepository.safeUrl(anime.trailerUrl);
        if(url.isEmpty()){
            trailerBox.setVisibility(View.GONE);
            return;
        }
        trailerBox.setVisibility(View.VISIBLE);
        Ui.space(trailerBox,24);
        trailerBox.addView(Ui.text(this,"Трейлер",21,Ui.TEXT,true));
        Ui.space(trailerBox,12);
        trailerBox.addView(Ui.button(this,"Смотреть трейлер",false,this::trailer),Ui.lp(this,-1,-2));
    }

    private void updateRelated(){
        if(relatedBox==null||anime==null||anime.related.isEmpty())return;
        if(relatedList!=null&&relatedList.getChildCount()>0)return;
        relatedBox.removeAllViews();
        ArrayList<Anime> rows=filteredRelated();
        Ui.space(relatedBox,27);
        LinearLayout title=Ui.row(this);
        title.addView(Ui.text(this,"Связанные аниме и фильмы",21,Ui.TEXT,true),new LinearLayout.LayoutParams(0,-2,1));
        Anime next=nextFranchise();
        if(next!=null){
            TextView cont=Ui.text(this,franchiseEnded()?"Продолжить":"Дальше",10,Ui.PURPLE,true);
            cont.setPadding(Ui.dp(this,9),Ui.dp(this,7),Ui.dp(this,9),Ui.dp(this,7));
            cont.setBackground(Ui.stroke(Ui.SURFACE,10,this));
            Ui.press(cont);
            cont.setOnClickListener(v->Ui.openDetails(this,next));
            title.addView(cont);
        }
        relatedBox.addView(title);
        Ui.space(relatedBox,10);
        relatedBox.addView(Ui.button(this,"Смотреть по порядку франшизу",false,()->{
            ArrayList<Anime> seq=franchiseSequence();
            if(!seq.isEmpty())Ui.openDetails(this,seq.get(0));
        }),Ui.lp(this,-1,-2));
        Ui.space(relatedBox,10);
        HorizontalScrollView wrap=new HorizontalScrollView(this);
        wrap.setHorizontalScrollBarEnabled(false);
        LinearLayout chips=Ui.row(this);
        String[][] fs={{"","Все"},{"season","Сезоны"},{"film","Фильмы"},{"ova","OVA"},{"special","Спешлы"}};
        for(String[] f:fs){
            TextView chip=Ui.chip(this,f[1],f[0].equals(relatedFilter),()->{
                relatedFilter=f[0];
                if(relatedList!=null)relatedList.removeAllViews();
                updateRelated();
            });
            LinearLayout.LayoutParams lp=Ui.lp(this,-2,-2);
            lp.rightMargin=Ui.dp(this,7);
            chips.addView(chip,lp);
        }
        wrap.addView(chips);
        relatedBox.addView(wrap,Ui.lp(this,-1,-2));
        Ui.space(relatedBox,12);
        relatedList=Ui.column(this);
        if(rows.isEmpty()){
            LinearLayout c=card();
            c.addView(Ui.text(this,"В этом фильтре пока пусто",12,Ui.MUTED,false));
            relatedList.addView(c);
        }else{
            for(Anime a:rows){
                LinearLayout row=Ui.row(this);
                row.setPadding(Ui.dp(this,13),Ui.dp(this,11),Ui.dp(this,13),Ui.dp(this,11));
                row.setBackground(Ui.stroke(Ui.CARD,15,this));
                ImageView poster=new ImageView(this);
                poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
                poster.setClipToOutline(true);
                poster.setBackground(Ui.shape(Ui.SURFACE,12,this));
                row.addView(poster,Ui.lp(this,48,68));
                App.app().images.load(poster,a);
                String when=a.airedDate==null||a.airedDate.isEmpty()?a.meta():(a.airedDate+" · "+a.type);
                TextView text=Ui.text(this,a.title+"\n"+when,12,Ui.TEXT,false);
                text.setPadding(Ui.dp(this,12),0,0,0);
                row.addView(text,new LinearLayout.LayoutParams(0,-2,1));
                Ui.Icon icon=new Ui.Icon(this,"play");
                icon.color=Ui.PURPLE;
                row.addView(icon,Ui.lp(this,24,24));
                Ui.press(row);
                row.setOnClickListener(v->Ui.openDetails(this,a));
                relatedList.addView(row);
                Ui.space(relatedList,9);
            }
        }
        relatedBox.addView(relatedList);
    }

    private void updateSimilar(){
        if(similarBox==null||similarBox.getChildCount()>0||anime==null)return;
        ArrayList<Anime> rows=YoruBrain.similar(anime,12);
        if(rows.isEmpty())rows=new ArrayList<>(YoruBrain.shelf("forYou",8));
        if(rows.isEmpty())return;
        Ui.space(similarBox,20);
        similarBox.addView(TsuyuChrome.sectionHeader(this,"Похожие аниме","Смотреть все >",()->TsuyuChrome.openMainTab(this,1)));
        Ui.space(similarBox,12);
        HorizontalScrollView row=new HorizontalScrollView(this);
        row.setHorizontalScrollBarEnabled(false);
        row.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout list=Ui.row(this);
        for(Anime a:rows){
            if(a==null||a.key().equals(anime.key()))continue;
            View card=TsuyuChrome.buildPosterCard(this,a,112,162);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);
            lp.rightMargin=Ui.dp(this,10);
            list.addView(card,lp);
        }
        row.addView(list);
        similarBox.addView(row,new LinearLayout.LayoutParams(-1,-2));
    }

    private void triggerEnrich(int gen){
        prefetchRelated();
        ensureScreenshots(gen);
        fillMissingPosters();
        ensureRelated();
        ensureAiredCount();
        ensureVoices(gen);
    }

    private boolean voicesAutoChecked;
    private void ensureVoices(int gen){
        if(anime==null||voicesAutoChecked)return;
        if(ApiRepository.countVoices(anime)>=15)return;
        voicesAutoChecked=true;
        App.app().discovery.execute(()->{
            try{
                Anime full=App.app().api.refreshAllVoices(anime);
                if(full!=null){
                    App.app().main.post(()->{
                        if(gen==generation&&!dead()){
                            int added=mergeAllVoices(full);
                            if(added>0){
                                prepareEpisodeDisplay();
                                if(episodeAdapter!=null)episodeAdapter.updateRows();
                                updateViews();
                            }
                        }
                    });
                }
            }catch(Exception ignored){}
        });
    }

    private void openGenreSearch(String g){
        String id=ApiRepository.shikiGenreId(g);
        if(id.isEmpty())return;
        Intent i=new Intent(this,A1.class);
        i.putExtra("genre",g);
        startActivity(i);
    }

    private int calcAired(Anime a){
        if(a==null)return 0;
        if(a.episodesAired>0)return a.episodesAired;
        double maxWithContent=0;
        if(a.episodeList!=null)for(Anime.Episode e:a.episodeList){
            if(e==null)continue;
            if(e.hasContent()&&e.number>maxWithContent)maxWithContent=e.number;
        }
        int aired=Math.max(a.episodesAired,(int)Math.ceil(maxWithContent));
        if(a.finished())aired=Math.max(aired,a.episodes>0?a.episodes:(a.episodeList!=null?a.episodeList.size():0));
        a.episodesAired=aired;
        return aired;
    }

    private boolean futureEpisode(Anime.Episode ep) {
        if(ep==null)return false;
        if(ep.hasContent()){ep.future=false;return false;}
        if(ep.lazy!=null&&!ep.lazy.isEmpty()&&!"future".equals(ep.lazy)){ep.future=false;return false;}
        if(ep.resolverUrl!=null&&!ep.resolverUrl.isEmpty()){ep.future=false;return false;}
        if(anime!=null&&anime.finished()){ep.future=false;return false;}
        int aired=anime!=null?anime.episodesAired:0;
        if(aired<=0&&anime!=null)aired=calcAired(anime);
        if(aired>0&&ep.number<=aired+0.001){return ep.future;}
        if(aired>0&&ep.number>aired+0.001){ep.future=true;return true;}
        if(anime!=null&&anime.ongoing()){ep.future=true;return true;}
        return ep.future;
    }

    private String episodeDate(Anime.Episode ep) {
        if (!ep.airDate.isEmpty()) return ep.airDate;
        int epNum=(int)Math.round(ep.number);
        int aired=anime!=null?anime.episodesAired:0;
        return epNum == aired + 1 && anime!=null && !anime.nextEpisodeAt.isEmpty()
                ? "Выйдет " + airText(anime.nextEpisodeAt) : "Дата уточняется";
    }

    private final class EpisodeAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private static final int TYPE_EP = 1;
        private static final int TYPE_SKEL = 2;
        private final ArrayList<Anime.Episode> rows=new ArrayList<>();
        private boolean skeleton;
        void updateRows(){updateRows(false);}
        void updateRows(boolean showSkeleton) {
            try {
                final ArrayList<Anime.Episode> old=new ArrayList<>(rows);
                final boolean oldSkel=skeleton;
                final ArrayList<Anime.Episode> next=new ArrayList<>();
                if(!showSkeleton&&anime!=null&&anime.episodeList!=null){
                    List<Anime.Episode> source=LiveActionCatalog.isSource(anime)
                            ?SeasonEpisodes.inSeason(anime.episodeList,selectedSeasonFilter):anime.episodeList;
                    for(Anime.Episode ep:source){
                        if(ep!=null)next.add(ep);
                    }
                }
                DiffUtil.DiffResult diff=DiffUtil.calculateDiff(new DiffUtil.Callback(){
                    public int getOldListSize(){return oldSkel?5:old.size();}
                    public int getNewListSize(){return showSkeleton?5:next.size();}
                    public boolean areItemsTheSame(int op,int np){
                        if(oldSkel!=showSkeleton)return false;
                        if(oldSkel)return op==np;
                        return Math.abs(old.get(op).number-next.get(np).number)<0.0001;
                    }
                    public boolean areContentsTheSame(int op,int np){
                        if(oldSkel)return true;
                        Anime.Episode o=old.get(op),n=next.get(np);
                        return o.future==n.future&&Objects.equals(o.id,n.id)&&Objects.equals(o.poster,n.poster);
                    }
                });
                rows.clear();
                rows.addAll(next);
                skeleton=showSkeleton;
                diff.dispatchUpdatesTo(this);
            }catch(Exception ignored){}
        }
        @Override public int getItemCount(){return skeleton?5:rows.size();}
        @Override public int getItemViewType(int position){return skeleton?TYPE_SKEL:TYPE_EP;}
        @NonNull @Override public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent,int type){
            LayoutInflater inf=LayoutInflater.from(parent.getContext());
            if(type==TYPE_SKEL)return new RecyclerView.ViewHolder(ItemEpisodeSkeletonBinding.inflate(inf,parent,false).getRoot()){};
            return new EpisodeHolder(ItemEpisodeThumbBinding.inflate(inf,parent,false));
        }
        @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder,int position){
            if(holder instanceof EpisodeHolder)((EpisodeHolder)holder).bind(rows.get(position));
        }
        @Override public void onViewRecycled(@NonNull RecyclerView.ViewHolder holder){
            if(holder instanceof EpisodeHolder){
                EpisodeHolder eh=(EpisodeHolder)holder;
                eh.episode=null;eh.imageKey="";eh.b.epShot.setImageDrawable(null);
            }
        }
    }

    private final class EpisodeHolder extends RecyclerView.ViewHolder {
        final ItemEpisodeThumbBinding b;
        Anime.Episode episode;
        String imageKey="";
        EpisodeHolder(ItemEpisodeThumbBinding b) {
            super(b.getRoot());
            this.b=b;
            TsuyuMotion.ripplePress(b.epCard);
            b.epCard.setOnClickListener(v->open());
            b.epCard.setOnLongClickListener(v->{
                Anime.Episode ep=episode;
                if(ep==null)return true;
                DownloadActions.prepare(A3.this,anime,currentPlayback(),ep.number);
                return true;
            });
        }
        void open() {
            Anime.Episode ep=episode;
            if(ep==null)return;
            if(futureEpisode(ep)){toggleWatch();return;}
            androidx.media3.exoplayer.offline.Download done=completed.get(DownloadHub.episodeKey(ep.number));
            if(done!=null){
                JSONObject prog=App.app().store.progress(anime,ep.number);
                long seekMs=prog.optLong("time",0)*1000L;
                Ui.openOffline(A3.this,done.request.id,anime,ep.number,seekMs);
            }else{
                openWatch(ep.number,"yoru");
            }
        }
        void bind(Anime.Episode ep) {
            episode=ep;
            int accent=TsuyuTheme.accent();
            boolean future=futureEpisode(ep);
            double curEp=progressCached.optDouble("episode",-9999);
            boolean current=Math.abs(curEp-ep.number)<0.001||(curEp<0&&Math.abs(ep.number-1)<0.001);
            boolean done=completed.containsKey(DownloadHub.episodeKey(ep.number));

            TsuyuMotion.applyCardRadius(b.epCard,A3.this,10f);
            b.epCard.setStrokeColor(current?accent:0x22ffffff);
            b.epCard.setStrokeWidth(Ui.dp(A3.this,current?2.2f:0.8f));
            b.epActiveTint.setVisibility(current?View.VISIBLE:View.GONE);
            b.epNumber.setText(LiveActionCatalog.isSource(anime)&&SeasonEpisodes.seasonOf(ep)>0
                    ?SeasonEpisodes.compactLabel(ep,selectedSeasonFilter==SeasonEpisodes.ALL_SEASONS):Ui.number(ep.number));
            b.epNumber.setContentDescription(SeasonEpisodes.episodeLabel(ep,App.app().store.spoilerSafe()));
            b.epNumber.setAlpha(future?0.55f:1f);
            b.epDoneDot.setVisibility(done?View.VISIBLE:View.GONE);
            b.epDoneDot.setBackgroundTintList(ColorStateList.valueOf(accent));

            JSONObject epProg=App.app().store.progress(anime,ep.number);
            int pTime=epProg!=null?epProg.optInt("time",0):0;
            int pDur=epProg!=null?epProg.optInt("duration",0):0;
            float frac=(pDur>0&&pTime>0)?Math.max(0.08f,Math.min(1f,pTime/(float)pDur)):(current&&progressCached.length()>0?0.35f:0f);
            TsuyuMotion.animateProgress(b.epProgressFill,b.epProgressTrack,future?0f:frac,false);

            String poster=future?"":episodePoster(ep);
            if(poster.isEmpty()&&anime!=null&&!future)poster=anime.poster==null?"":anime.poster;
            b.epShot.setVisibility(poster.isEmpty()?View.GONE:View.VISIBLE);
            b.epShot.setAlpha(future?0.45f:1f);
            b.epPlaceholder.setVisibility(future?View.VISIBLE:(poster.isEmpty()?View.VISIBLE:View.GONE));
            b.epPlaceholder.setText(future?"Скоро":"");
            String key=(anime==null?"":anime.key())+":"+ep.number+":"+poster;
            if(!key.equals(imageKey)){
                imageKey=key;
                if(!poster.isEmpty())App.app().images.load(b.epShot,poster,key);
                else b.epShot.setImageDrawable(null);
            }
        }
        void toggleWatch() {
            Anime.Episode ep=episode;
            if(ep==null)return;
            long due=0;
            if(Math.abs(ep.number-anime.episodesAired-1)<0.001){
                try{due=java.time.OffsetDateTime.parse(anime.nextEpisodeAt).toInstant().toEpochMilli();}
                catch(Exception ignored){}
            }
            SeriesWatcher.toggle(A3.this,anime,ep.number,due,episodeAdapter::updateRows);
        }
    }

    private LinearLayout card(){
        LinearLayout c=Ui.column(this);
        c.setPadding(Ui.dp(this,14),Ui.dp(this,14),Ui.dp(this,14),Ui.dp(this,14));
        c.setBackground(Ui.stroke(Ui.CARD,14,this));
        return c;
    }

    private void trailer(){
        try{
            String url=ApiRepository.safeUrl(anime.trailerUrl);
            if(url.isEmpty())url=Src.u(95)+Uri.encode(YoruBrain.title(anime)+" trailer");
            startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));
        }catch(Exception e){
            Ui.toast(this,"Не удалось открыть трейлер");
        }
    }

    private ArrayList<Anime> filteredRelated(){
        ArrayList<Anime> out=new ArrayList<>();
        for(Anime a:anime.related){
            String t=(a.type==null?"":a.type).toLowerCase(Locale.ROOT);
            boolean film=t.contains("фильм")||t.contains("movie");
            boolean ova=t.contains("ova");
            boolean special=t.contains("спеш")||t.contains("special");
            boolean season=!film&&!ova&&!special;
            if(relatedFilter.isEmpty()||"film".equals(relatedFilter)&&film||"ova".equals(relatedFilter)&&ova||"special".equals(relatedFilter)&&special||"season".equals(relatedFilter)&&season)out.add(a);
        }
        out.sort(this::franchiseCompare);
        return out;
    }

    private ArrayList<Anime> franchiseSequence(){
        LinkedHashMap<String,Anime> map=new LinkedHashMap<>();
        if(Anime.valid(anime))map.put(SourceEngine.identity(anime),anime);
        for(Anime a:anime.related)if(Anime.valid(a))map.put(SourceEngine.identity(a),a);
        ArrayList<Anime> rows=new ArrayList<>(map.values());
        rows.sort(this::franchiseCompare);
        return rows;
    }

    private Anime nextFranchise(){
        ArrayList<Anime> rows=franchiseSequence();
        String own=SourceEngine.identity(anime);
        for(int i=0;i<rows.size();i++)if(SourceEngine.identity(rows.get(i)).equals(own)&&i+1<rows.size())return rows.get(i+1);
        return null;
    }

    private boolean franchiseEnded(){
        double ep=progressCached.optDouble("episode",0);
        int end=anime.episodesAired>0?anime.episodesAired:anime.episodes;
        return end>0&&ep>=end;
    }

    private int franchiseCompare(Anime a,Anime b){
        int p=releaseOrder(a)-releaseOrder(b);
        if(p!=0)return p;
        p=kindRank(a)-kindRank(b);
        if(p!=0)return p;
        p=seasonNo(a)-seasonNo(b);
        if(p!=0)return p;
        return YoruBrain.title(a).compareToIgnoreCase(YoruBrain.title(b));
    }

    private int releaseOrder(Anime a){
        if(a==null)return 99999999;
        if(a.airedDate!=null&&a.airedDate.length()>=4)try{
            return Integer.parseInt(a.airedDate.substring(0,4))*10000+monthDay(a.airedDate);
        }catch(Exception ignored){}
        return a.year>0?a.year*10000:99999999;
    }

    private int monthDay(String d){
        try{return Integer.parseInt(d.substring(5,7))*100+Integer.parseInt(d.substring(8,10));}
        catch(Exception e){return 0;}
    }

    private int kindRank(Anime a){
        String t=(a==null?"":a.type).toLowerCase(Locale.ROOT);
        if(t.contains("тв")||t.contains("tv"))return 10;
        if(t.contains("ona"))return 30;
        if(t.contains("фильм")||t.contains("movie"))return 50;
        if(t.contains("ova"))return 60;
        if(t.contains("спеш")||t.contains("special"))return 70;
        return 40;
    }

    private int seasonNo(Anime a){
        String t=((a==null?"":a.title)+" "+(a==null?"":a.original)).toLowerCase(Locale.ROOT);
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("(?:season|сезон)\\s*(\\d+)|(\\d+)\\s*(?:st|nd|rd|th|й|я)?\\s*сезон").matcher(t);
        if(m.find()){
            String n=m.group(1)!=null?m.group(1):m.group(2);
            try{return Integer.parseInt(n);}catch(Exception ignored){}
        }
        if(t.contains("iii"))return 3;
        if(t.contains("ii"))return 2;
        if(t.contains("iv"))return 4;
        return 1;
    }

    private void prefetchRelated(){
        if(anime==null||anime.related.isEmpty())return;
        ArrayList<Anime> rows=new ArrayList<>(anime.related.subList(0,Math.min(24,anime.related.size())));
        App.app().discovery.execute(()->{
            try{App.app().api.prefetchQuickDetails(rows,rows.size());}
            catch(Exception ignored){}
        });
    }

    private boolean postersFilled;
    private boolean airedQueued;
    private void ensureAiredCount(){
        if(anime==null||airedQueued||anime.finished())return;
        airedQueued=true;
        final int gen=generation;
        App.app().discovery.execute(()->{
            int[] box=new int[1];
            try{box[0]=App.app().api.airedEpisodes(anime);}catch(Exception ignored){}
            final int aired=box[0];
            App.app().main.post(()->{
                airedQueued=false;
                if(gen!=generation||isFinishing())return;
                int realAired=Math.max(anime.episodesAired,Math.max(aired,calcAired(anime)));
                if(realAired>anime.episodesAired){
                    anime.episodesAired=realAired;
                    prepareEpisodeDisplay();
                    if(episodeAdapter!=null)episodeAdapter.updateRows();
                    updateViews();
                }
            });
        });
    }

    private void fillMissingPosters(){
        if(anime==null||postersFilled)return;
        int count=0;
        for(Anime.Episode e:anime.episodeList){
            if(e!=null&&!e.future&&(e.poster.isEmpty()||e.poster.equals(anime.poster)))count++;
        }
        if(count==0)return;
        final int missing=count;
        postersFilled=true;
        final int gen=generation;
        App.app().api.fillEpisodePosters(anime,()->{
            if(gen!=generation||isFinishing())return;
            int after=0;
            for(Anime.Episode e:anime.episodeList){
                if(e!=null&&!e.future&&(e.poster.isEmpty()||e.poster.equals(anime.poster)))after++;
            }
            if(after<missing&&episodeAdapter!=null){
                episodeAdapter.updateRows();
                W1.refresh(A3.this);
            }
        });
    }

    private boolean franchiseQueued;
    private long franchiseRetryAt;
    private void ensureRelated(){
        if(anime==null||franchiseQueued)return;
        if(anime.related.size()>=15)return;
        if(System.currentTimeMillis()<franchiseRetryAt)return;
        franchiseQueued=true;
        final int gen=generation;
        final Anime snapshot=Anime.from(anime.json());
        App.app().api.refreshFranchise(snapshot,()->{
            if(gen!=generation||isFinishing()){franchiseQueued=false;return;}
            boolean added=false;
            for(Anime r:snapshot.related){
                if(r==null||!Anime.valid(r))continue;
                boolean has=false;
                for(Anime x:anime.related)if(x!=null&&x.key().equals(r.key())){has=true;break;}
                if(!has){anime.related.add(r);added=true;}
            }
            franchiseQueued=false;
            if(!added)franchiseRetryAt=System.currentTimeMillis()+30000;
            if(added)updateRelated();
        });
    }

    private String airText(String raw){
        String v=raw==null?"":raw.trim();
        if(v.isEmpty()||v.equals("null"))return "дата уточняется";
        try{
            java.time.LocalDateTime t=java.time.OffsetDateTime.parse(v).atZoneSameInstant(java.time.ZoneId.of("Europe/Moscow")).toLocalDateTime();
            String[] m={"янв","фев","мар","апр","мая","июн","июл","авг","сен","окт","ноя","дек"};
            return String.format(java.util.Locale.ROOT,"%d %s, %02d:%02d МСК",t.getDayOfMonth(),m[Math.max(0,Math.min(11,t.getMonthValue()-1))],t.getHour(),t.getMinute());
        }catch(Exception ignored){}
        return v.replace('T',' ');
    }

    private String episodeKey(double n){return n==Math.floor(n)?String.valueOf((int)Math.floor(n)):String.valueOf(n);}

    private void prepareEpisodeDisplay(){
        if(anime==null||anime.episodeList.isEmpty())return;
        int aired=calcAired(anime);
        if(aired>anime.episodesAired)anime.episodesAired=aired;
        int total=anime.episodes>0?anime.episodes:anime.episodeList.size();
        if(aired>0&&total<aired)total=aired;
        anime.episodes=total;
        if(anime.finished()){
            for(Anime.Episode e:anime.episodeList)if(e!=null)e.future=false;
        }else{
            LinkedHashSet<String> have=new LinkedHashSet<>();
            for(Anime.Episode e:anime.episodeList){
                if(e==null)continue;
                have.add(episodeKey(e.number));
                if(e.hasContent()){
                    e.future=false;
                }else if(aired>0&&e.number>aired+0.001){
                    markFutureLocal(e,futureText((int)Math.round(e.number),Math.max(1,aired)));
                }else{
                    e.future=false;
                }
            }
            if(aired>0&&aired<total){
                int max=Math.min(total,aired+24);
                for(int n=aired+1;n<=max;n++){
                    String key=episodeKey(n);
                    if(have.contains(key))continue;
                    Anime.Episode ep=new Anime.Episode();
                    ep.id=anime.id+"-future-"+n;
                    ep.number=n;
                    markFutureLocal(ep,futureText(n,aired));
                    anime.episodeList.add(ep);
                }
            }
        }
        for(Anime.Episode e:anime.episodeList){
            if(e==null||e.future)continue;
            int idx=(int)Math.floor(e.number)-1;
            if(e.poster.isEmpty()&&idx>=0&&!anime.screenshots.isEmpty())e.poster=anime.screenshots.get(idx%anime.screenshots.size());
            if(e.poster.isEmpty()&&!anime.poster.isEmpty())e.poster=anime.poster;
        }
        anime.episodeList.sort(Comparator.comparingDouble(e->e.number));
    }

    private void markFutureLocal(Anime.Episode ep,String label){
        if(ep==null)return;
        if(ep.hasContent()||(ep.lazy!=null&&!ep.lazy.isEmpty()&&!"future".equals(ep.lazy))||(ep.resolverUrl!=null&&!ep.resolverUrl.isEmpty()))return;
        ep.future=true;
        ep.airDate=label;
        if(ep.name==null||ep.name.isEmpty())ep.name=label;
        if(ep.lazy==null||ep.lazy.isEmpty())ep.lazy="future";
    }

    private String futureText(int number,int aired){
        return number==aired+1&&!anime.nextEpisodeAt.isEmpty()?airText(anime.nextEpisodeAt):"Не вышла";
    }

    private String availableVoices(){
        if(anime==null||anime.episodeList==null||anime.episodeList.isEmpty())return "";
        LinkedHashMap<String,String> map=new LinkedHashMap<>();
        int checked=0;
        for(Anime.Episode e:anime.episodeList){
            if(e==null||e.future)continue;
            if(!e.streams.isEmpty()){
                String direct=ApiRepository.sourceVoice(anime.source);
                if(!direct.isEmpty())map.put(ApiRepository.voiceKey(direct),direct);
            }
            for(Anime.Variant v:e.variants){
                String title=ApiRepository.voiceTitle(v.name.isEmpty()?v.label():v.name);
                if(title.isEmpty())title=ApiRepository.voiceTitle(v.displayName);
                if(title.isEmpty())title=v.name;
                if(title.isEmpty())title=v.displayName;
                if(title.isEmpty()||"Дорожка без названия".equalsIgnoreCase(title)||"без дорожки".equalsIgnoreCase(title)||"без озвучки".equalsIgnoreCase(title))title="Оригинал";
                String key=ApiRepository.voiceKey(title);
                if(key.isEmpty())key=title;
                if(!map.containsKey(key))map.put(key,title);
            }
            checked++;
            if(checked>=5&&map.size()>=10)break;
            if(checked>=15)break;
        }
        StringBuilder b=new StringBuilder();
        int count=0;
        for(String v:map.values()){
            if(count>=80)break;
            if(b.length()>0)b.append(" · ");
            b.append(v);
            count++;
        }
        return b.toString();
    }

    private String episodePoster(Anime.Episode ep){
        String p=ep==null?"":ApiRepository.safeUrl(ep.poster);
        if(!p.isEmpty())return p;
        if(ep!=null&&anime!=null&&!anime.screenshots.isEmpty()){
            int idx=(int)Math.floor(ep.number)-1;
            if(idx>=0)return anime.screenshots.get(idx%anime.screenshots.size());
        }
        return anime!=null?ApiRepository.safeUrl(anime.poster):"";
    }

    private boolean readyVoice(double number){
        SecureStore store=App.app().store;
        String own=store.voiceFor(anime);
        if(!own.startsWith("src:")&&!ApiRepository.voiceKey(own).isEmpty())return true;
        String pref=store.voicePreference();
        return store.onlyPreferredVoice()&&!ApiRepository.voiceKey(pref).isEmpty();
    }

    private String ratingLine(){
        return anime!=null&&anime.score>0?String.format(Locale.US,"★ %.1f",anime.score):"рейтинг уточняется";
    }

    private String defaultVoiceName(){
        String own=App.app().store.voiceFor(anime);
        if(!own.isEmpty()){
            String title=ApiRepository.voiceTitle(own);
            return title.isEmpty()?own:title;
        }
        if(progressCached!=null){
            String d=progressCached.optString("dubbing","");
            if(!d.isEmpty()){
                String title=ApiRepository.voiceTitle(d);
                if(!title.isEmpty())return title;
            }
        }
        String pref=App.app().store.voicePreference();
        if(!pref.isEmpty()){
            String title=ApiRepository.voiceTitle(pref);
            if(!title.isEmpty())return title;
        }
        return "Авто";
    }

    private Anime.Playback currentPlayback(){
        if(anime==null)return null;
        try{
            Anime.Playback cached=App.app().api.peekCachedPlayback(anime);
            if(cached!=null&&cached.video!=null&&!cached.video.episodeList.isEmpty())return cached;
        }catch(Exception ignored){}
        Anime.Playback p=new Anime.Playback();
        p.catalog=anime;
        p.video=anime;
        p.provider="henta".equals(anime.source)?"henta":"yoru";
        return p;
    }

    private void openWatch(double number,String playMode){
        if(anime==null||anime.blocked)return;
        androidx.media3.exoplayer.offline.Download done=completed.get(DownloadHub.episodeKey(number));
        if(done!=null){
            JSONObject prog=App.app().store.progress(anime,number);
            long seekMs=prog.optLong("time",0)*1000L;
            Ui.openOffline(this,done.request.id,anime,number,seekMs);
            return;
        }
        if(hasPlayable(anime.episodeList)){
            try{
                Anime.Playback p=new Anime.Playback();
                p.catalog=anime;
                p.video=anime;
                p.provider="henta".equals(anime.source)?"henta":"yoru";
                App.app().api.cachePlayback(anime,p);
            }catch(Exception ignored){}
        }
        Ui.openPlayer(this,anime,"henta".equals(anime.source)?"henta":"yoru",number);
    }

    private void chooseWatchVoice(double number,String playMode){
        WatchPack pack=localPack(number);
        watchVoiceTouched=false;
        watchVoicePack=pack;
        boolean loadingMore=pack.count<5;
        showWatchDialog(pack,playMode,loadingMore);
        if(loadingMore){
            App.app().io.execute(()->{
                try{
                    WatchPack full=watchPack(number);
                    App.app().main.post(()->refreshWatchDialog(pack,full));
                }catch(Exception ignored){
                    try{App.app().main.post(()->refreshWatchDialog(pack,null));}
                    catch(Exception ignored2){}
                }
            });
        }
    }

    private WatchPack localPack(double number){
        WatchPack pack=new WatchPack();
        try{
            Anime.Playback cached=null;
            try{cached=App.app().api.peekCachedPlayback(anime);}catch(Exception ignored){}
            if(cached!=null&&cached.video!=null)pack.playback=cached;
            Anime.Episode ep=findEpisode(anime,number);
            if(ep==null&&cached!=null&&cached.video!=null)ep=findEpisode(cached.video,number);
            pack.episode=ep;
            LinkedHashMap<String,String> voices=new LinkedHashMap<>();
            if(ep!=null){
                String direct="";
                try{direct=ApiRepository.sourceVoice(anime==null?"":anime.source);}catch(Exception ignored){}
                if(direct.isEmpty())direct=ApiRepository.voiceTitle(ep.name);
                if(!direct.isEmpty()&&!direct.equalsIgnoreCase("null")&&!direct.equalsIgnoreCase("undefined")&&!direct.equalsIgnoreCase("Прямой поток")&&!direct.equalsIgnoreCase("Tsuyu Direct")&&!ep.streams.isEmpty())voices.put(ApiRepository.voiceKey(direct),direct);
                for(Anime.Variant v:SourceEngine.sortVariants(ep.variants)){
                    String title=voiceTitleOf(v);
                    String key=ApiRepository.voiceKey(title);
                    if(key.isEmpty())key=title;
                    if(!voices.containsKey(key))voices.put(key,title);
                }
            }
            if(anime!=null&&anime.episodeList!=null){
                for(Anime.Episode e:anime.episodeList){
                    if(e==null||e.variants==null)continue;
                    for(Anime.Variant v:e.variants){
                        if(v==null)continue;
                        String title=voiceTitleOf(v);
                        String key=ApiRepository.voiceKey(title);
                        if(key.isEmpty())key=title;
                        if(!voices.containsKey(key))voices.put(key,title);
                    }
                }
            }
            ArrayList<String> names=new ArrayList<>(),values=new ArrayList<>();
            names.add("Авто");
            values.add("");
            for(String title:voices.values()){
                if(title.isEmpty()||"Дорожка без названия".equalsIgnoreCase(title)||"без дорожки".equalsIgnoreCase(title)||"без озвучки".equalsIgnoreCase(title))continue;
                names.add(title);
                values.add(title);
            }
            SecureStore store=App.app().store;
            String own=store.voiceFor(anime);
            String pref=ApiRepository.voiceKey(own).isEmpty()?store.voicePreference():own;
            boolean hasPref=!ApiRepository.voiceKey(pref).isEmpty();
            int selected=0;
            for(int i=1;i<values.size();i++){
                if(hasPref&&ApiRepository.voiceMatches(pref,values.get(i))){selected=i;break;}
                if(selected==0&&store.voicePriority(values.get(i))>=0)selected=i;
            }
            pack.names=names.toArray(new String[0]);
            pack.values=values.toArray(new String[0]);
            pack.selected=selected;
            pack.count=Math.max(0,names.size()-1);
        }catch(Exception ignored){
            pack.names=new String[]{"Авто"};
            pack.values=new String[]{""};
            pack.selected=0;
            pack.count=0;
        }
        if(pack.names==null||pack.values==null){
            pack.names=new String[]{"Авто"};
            pack.values=new String[]{""};
        }
        return pack;
    }

    private static String voiceTitleOf(Anime.Variant v){
        if(v==null)return "";
        String title=ApiRepository.voiceTitle(v.name.isEmpty()?v.label():v.name);
        if(title.isEmpty()||title.equalsIgnoreCase("null")||title.equalsIgnoreCase("undefined"))title=ApiRepository.voiceTitle(v.displayName);
        if(title.isEmpty()||title.equalsIgnoreCase("null")||title.equalsIgnoreCase("undefined"))title=ApiRepository.cleanLabel(v.name);
        if(title.equalsIgnoreCase("null")||title.equalsIgnoreCase("undefined")||title.equalsIgnoreCase("Прямой поток")||title.equalsIgnoreCase("direct")||title.equalsIgnoreCase("Tsuyu Direct")||title.equalsIgnoreCase("Tsuyu")||title.equalsIgnoreCase("цую"))title="";
        if(title.isEmpty()||"Дорожка без названия".equalsIgnoreCase(title)||"без дорожки".equalsIgnoreCase(title)||"без озвучки".equalsIgnoreCase(title))title="Оригинал";
        return title;
    }

    private void refreshWatchDialog(WatchPack pack,WatchPack full){
        if(dead()||watchVoicePack!=pack||pack==null)return;
        if(full!=null&&full.names!=null&&full.names.length>0&&full.values!=null&&full.values.length==full.names.length){
            String keep="";
            if(watchVoiceSelected>=0&&pack.values!=null&&watchVoiceSelected<pack.values.length){
                keep=pack.values[watchVoiceSelected];
            }
            pack.names=full.names;
            pack.values=full.values;
            pack.selected=full.selected;
            pack.count=full.count;
            if(full.playback!=null)pack.playback=full.playback;
            if(full.episode!=null)pack.episode=full.episode;
            if(watchVoiceTouched&&!keep.isEmpty()){
                int pos=0;
                for(int i=0;i<pack.values.length;i++)if(keep.equals(pack.values[i])){pos=i;break;}
                watchVoiceSelected=pos;
            }else{
                watchVoiceSelected=Math.max(0,Math.min(pack.selected,pack.names.length-1));
            }
            if(watchVoiceDialog!=null&&watchVoiceDialog.isShowing()&&watchVoiceBinding!=null){
                populateWatchVoiceRows(watchVoiceBinding,pack);
            }
        }
        if(watchVoiceDialog!=null&&watchVoiceDialog.isShowing()){
            View prog=watchVoiceDialog.findViewById(R.id.sheet_progress);
            if(prog!=null)prog.setVisibility(View.GONE);
            TextView sub=watchVoiceDialog.findViewById(R.id.sheet_subtitle);
            if(sub!=null){
                sub.setVisibility(View.VISIBLE);
                sub.setText(pack.count>0?"Доступно озвучек: "+pack.count:"Показаны доступные дорожки");
            }
        }
        if(watchVoiceBinding!=null){
            watchVoiceBinding.vpStatus.setVisibility(View.GONE);
        }
    }

    private WatchPack watchPack(double number)throws Exception{
        Anime.Playback ready=null;
        Anime.Episode ep=null;
        if(anime!=null&&!ApiRepository.hasPlayableEpisode(anime,number)){
            try{
                Anime full=App.app().api.refreshAllVoices(anime);
                if(full!=null)mergeAllVoices(full);
            }catch(Exception ignored){}
        }
        if(ApiRepository.hasPlayableEpisode(anime,number)){
            ep=findEpisode(anime,number);
        }else{
            ready=App.app().api.playback(anime,"yoru");
            ep=findEpisode(ready==null?null:ready.video,number);
            if(ep==null)ep=findEpisode(anime,number);
        }
        if(ep!=null)try{App.app().api.loadEpisode(ep);}catch(Exception ignored){}
        LinkedHashMap<String,String> voices=new LinkedHashMap<>();
        if(ep!=null){
            String direct=ready!=null&&ready.video!=null?ApiRepository.sourceVoice(ready.video.source):"";
            if(direct.isEmpty())direct=ApiRepository.voiceTitle(ep.name);
            if(!direct.isEmpty()&&!direct.equalsIgnoreCase("null")&&!direct.equalsIgnoreCase("undefined")&&!direct.equalsIgnoreCase("Прямой поток")&&!direct.equalsIgnoreCase("Tsuyu Direct")&&!ep.streams.isEmpty())voices.put(ApiRepository.voiceKey(direct),direct);
            for(Anime.Variant v:SourceEngine.sortVariants(ep.variants)){
                String title=voiceTitleOf(v);
                String key=ApiRepository.voiceKey(title);
                if(key.isEmpty())key=title;
                if(!voices.containsKey(key))voices.put(key,title);
            }
        }
        if(ready!=null&&ready.video!=null&&!ready.video.episodeList.isEmpty()){
            for(Anime.Episode e:ready.video.episodeList){
                if(e==null)continue;
                for(Anime.Variant v:SourceEngine.sortVariants(e.variants)){
                    String title=voiceTitleOf(v);
                    String key=ApiRepository.voiceKey(title);
                    if(key.isEmpty())key=title;
                    if(!voices.containsKey(key))voices.put(key,title);
                }
            }
        }
        if(anime!=null&&!anime.episodeList.isEmpty()){
            for(Anime.Episode e:anime.episodeList){
                if(e==null)continue;
                for(Anime.Variant v:SourceEngine.sortVariants(e.variants)){
                    String title=voiceTitleOf(v);
                    String key=ApiRepository.voiceKey(title);
                    if(key.isEmpty())key=title;
                    if(!voices.containsKey(key))voices.put(key,title);
                }
            }
        }
        ArrayList<String> names=new ArrayList<>(),values=new ArrayList<>();
        names.add("Авто");
        values.add("");
        for(String title:voices.values()){
            if(title.isEmpty()||"Дорожка без названия".equalsIgnoreCase(title)||"без дорожки".equalsIgnoreCase(title)||"без озвучки".equalsIgnoreCase(title))continue;
            names.add(title);
            values.add(title);
        }
        SecureStore store=App.app().store;
        String own=store.voiceFor(anime);
        String pref=ApiRepository.voiceKey(own).isEmpty()?store.voicePreference():own;
        boolean hasPref=!ApiRepository.voiceKey(pref).isEmpty();
        int selected=0;
        for(int i=1;i<values.size();i++){
            if(hasPref&&ApiRepository.voiceMatches(pref,values.get(i))){selected=i;break;}
            if(selected==0&&store.voicePriority(values.get(i))>=0)selected=i;
        }
        WatchPack pack=new WatchPack();
        pack.playback=ready;
        pack.episode=ep;
        pack.names=names.toArray(new String[0]);
        pack.values=values.toArray(new String[0]);
        pack.selected=selected;
        pack.count=Math.max(0,names.size()-1);
        return pack;
    }

    private Anime.Episode findEpisode(Anime source,double number){return ApiRepository.findExactEpisode(source,number);}

    private void populateWatchVoiceRows(SheetVoicePickerBinding svb,WatchPack pack){
        svb.vpList.removeAllViews();
        String[] names=pack.names==null?new String[0]:pack.names;
        if(names.length==0){
            svb.vpStatus.setVisibility(View.VISIBLE);
            svb.vpStatus.setText("Озвучки пока не найдены");
            return;
        }
        watchVoiceSelected=Math.max(0,Math.min(watchVoiceSelected,names.length-1));
        ArrayList<ItemChoiceRowBinding> rows=new ArrayList<>(names.length);
        for(int i=0;i<names.length;i++){
            final int pos=i;
            ItemChoiceRowBinding rb=Ui.bindChoiceRow(this,svb.vpList,names[i],null,R.drawable.ic_v_mic,pos==watchVoiceSelected);
            rb.crRoot.setOnClickListener(v->{
                TsuyuMotion.hapticTick(v);
                watchVoiceTouched=true;
                watchVoiceSelected=pos;
                for(int j=0;j<rows.size();j++)Ui.styleChoiceRow(this,rows.get(j),j==pos);
                prewarmVoiceChoice(watchVoicePack,pos);
            });
            rows.add(rb);
            svb.vpList.addView(rb.getRoot());
        }
    }

    private void showWatchDialog(WatchPack pack,String playMode){
        showWatchDialog(pack,playMode,false);
    }

    private void showWatchDialog(WatchPack pack,String playMode,boolean loadingMore){
        if(dead()||pack==null)return;
        if(watchVoiceDialog!=null&&watchVoiceDialog.isShowing()){
            try{watchVoiceDialog.dismiss();}catch(Exception ignored){}
        }
        double number=pack.episode==null?progressCached.optDouble("episode",1):pack.episode.number;
        SheetVoicePickerBinding svb=SheetVoicePickerBinding.inflate(getLayoutInflater());
        int cap=Math.min(Ui.dp(this,280),(int)(getResources().getDisplayMetrics().heightPixels*0.38f));
        svb.vpScroll.addOnLayoutChangeListener((v,l,tp,r,bt,ol,ot,or,ob)->{
            if(bt-tp>cap){
                v.post(()->{
                    ViewGroup.LayoutParams lp=v.getLayoutParams();
                    if(lp!=null&&lp.height!=cap){lp.height=cap;v.setLayoutParams(lp);}
                });
            }
        });
        watchVoiceSelected=pack.names!=null&&pack.names.length>0?Math.max(0,Math.min(pack.selected,pack.names.length-1)):0;
        prewarmVoiceChoice(pack,watchVoiceSelected);
        populateWatchVoiceRows(svb,pack);
        if(loadingMore){
            svb.vpStatus.setVisibility(View.VISIBLE);
            svb.vpStatus.setText("Ищем дополнительные озвучки…");
        }
        svb.vpQualityLabel.setVisibility(View.VISIBLE);
        svb.vpQualityScroll.setVisibility(View.VISIBLE);
        int[] qualities=QualityPlus.values();
        int qSel=Math.max(0,Math.min(qualities.length-1,qualityIndex(App.app().store.quality())));
        final int[] chosenQuality={qSel};
        int acc=TsuyuTheme.accent();
        for(int i=0;i<QualityPlus.LABELS.length&&i<qualities.length;i++){
            final int qi=i;
            Chip chip=new Chip(new ContextThemeWrapper(this,R.style.TsuyuChip),null,0);
            chip.setId(View.generateViewId());
            chip.setText(QualityPlus.LABELS[i]);
            chip.setCheckable(true);
            chip.setCheckedIconVisible(false);
            chip.setChecked(qi==qSel);
            styleQualityChip(chip,qi==qSel,acc);
            chip.setOnCheckedChangeListener((btn,checked)->{
                styleQualityChip(chip,checked,acc);
                if(checked){chosenQuality[0]=qi;TsuyuMotion.hapticTick(btn);}
            });
            svb.vpQualityGroup.addView(chip);
        }
        svb.vpActions.setVisibility(View.VISIBLE);
        svb.vpSecondary.setVisibility(View.VISIBLE);
        svb.vpPrimary.setVisibility(View.VISIBLE);
        svb.vpPrimary.setBackgroundTintList(ColorStateList.valueOf(acc));
        svb.vpPrimary.setTextColor(TsuyuTheme.onAccent(acc));
        Runnable saveOnly=()->{
            int vi=Math.max(0,Math.min(Math.max(0,pack.values.length-1),watchVoiceSelected));
            String selected=pack.values.length>0?pack.values[vi]:"";
            int qi=Math.max(0,Math.min(qualities.length-1,chosenQuality[0]));
            App.app().store.settings(qualities[qi],App.app().store.autoNext());
            applyVoice(selected);
        };
        String subText=loadingMore?"Обновляем список озвучек…":(pack.count>0?"Доступно озвучек: "+pack.count:"Выберите озвучку и качество");
        BottomSheetDialog dlg=TsuyuChrome.showBottomSheet(this,"Серия "+Ui.number(number),subText,svb.getRoot(),"Обновить",()->{
            Ui.safeDismiss(watchVoiceDialog);
            refreshAllVoicesNow(number,playMode);
        });
        if(dlg==null)return;
        View prog=dlg.findViewById(R.id.sheet_progress);
        if(prog!=null)prog.setVisibility(loadingMore?View.VISIBLE:View.GONE);
        svb.vpSecondary.setOnClickListener(v->{
            TsuyuMotion.haptic(v);
            saveOnly.run();
            Ui.toast(this,"Выбор сохранён");
            dlg.dismiss();
        });
        svb.vpPrimary.setOnClickListener(v->{
            TsuyuMotion.haptic(v);
            saveOnly.run();
            Anime.Playback ready=pack.playback;
            if(ready==null&&anime!=null&&!anime.episodeList.isEmpty()){
                ready=new Anime.Playback();
                ready.catalog=anime;
                ready.video=anime;
                ready.provider="yoru";
            }
            if(ready!=null)App.app().api.cachePlayback(anime,ready);
            dlg.dismiss();
            Ui.openPlayer(this,anime,"henta".equals(anime.source)?"henta":"yoru",number);
        });
        dlg.setOnDismissListener(d->{
            if(watchVoiceDialog==dlg){
                watchVoiceDialog=null;
                watchVoiceBinding=null;
                watchVoicePack=null;
            }
        });
        watchVoiceDialog=dlg;
        watchVoiceBinding=svb;
        watchVoicePack=pack;
    }

    private void styleQualityChip(Chip chip,boolean checked,int accent){
        chip.setChipBackgroundColor(ColorStateList.valueOf(checked?accent:0xff1c2028));
        chip.setTextColor(checked?TsuyuTheme.onAccent(accent):Ui.TEXT);
        chip.setChipStrokeWidth(Ui.dp(this,1));
        chip.setChipStrokeColor(ColorStateList.valueOf(checked?accent:Ui.LINE));
    }

    private void refreshAllVoicesNow(double number,String playMode){
        java.util.concurrent.atomic.AtomicBoolean cancelled=new java.util.concurrent.atomic.AtomicBoolean(false);
        Ui.Progress wait=Ui.progress(this,"Ищем озвучки…",true,()->cancelled.set(true));
        App.app().io.execute(()->{
            try{
                final Anime full=App.app().api.refreshAllVoices(anime);
                App.app().main.post(()->{
                    if(dead()||cancelled.get()){wait.dismiss();return;}
                    final int merged=full==null?0:mergeAllVoices(full);
                    App.app().io.execute(()->{
                        WatchPack pack=null;
                        try{pack=watchPack(number);}catch(Exception ignored){}
                        final WatchPack finalPack=pack!=null?pack:localPack(number);
                        App.app().main.post(()->{
                            if(dead()||cancelled.get()){wait.dismiss();return;}
                            wait.dismiss();
                            if(merged>0)Ui.toast(this,"Добавлено озвучек: "+merged);
                            else Ui.toast(this,"Новых озвучек не найдено");
                            watchVoiceTouched=false;
                            watchVoicePack=finalPack;
                            showWatchDialog(finalPack,playMode,false);
                            render();
                        });
                    });
                });
            }catch(Exception e){
                App.app().main.post(()->{
                    if(dead()||cancelled.get())return;
                    wait.dismiss();
                    Ui.message(A3.this,"Озвучки не добавились","Все доступные источники уже проверены Повторите позже или откройте серию с текущей озвучкой","Понятно",null);
                });
            }
        });
    }

    private int countAllVoices(){
        HashSet<String> set=new HashSet<>();
        for(Anime.Episode e:anime.episodeList){
            if(e==null)continue;
            for(Anime.Variant v:e.variants){
                if(v==null)continue;
                String k=ApiRepository.voiceKey(v.name);
                if(!k.isEmpty())set.add(k);
            }
        }
        return set.size();
    }

    private int mergeAllVoices(Anime full){
        if(full==null||full.episodeList.isEmpty())return 0;
        int added=0;
        HashMap<Double,Anime.Episode> mine=new HashMap<>();
        for(Anime.Episode e:anime.episodeList)if(e!=null)mine.put(e.number,e);
        if(anime.episodeList.isEmpty()){
            anime.episodeList.addAll(full.episodeList);
            return countAllVoices();
        }
        for(Anime.Episode e:full.episodeList){
            if(e==null)continue;
            Anime.Episode target=mine.get(e.number);
            if(target==null){
                anime.episodeList.add(e);
                added+=e.variants.size();
                continue;
            }
            for(Anime.Variant v:e.variants){
                if(v==null||v.url==null||v.url.isEmpty())continue;
                boolean seen=false;
                for(Anime.Variant old:target.variants){
                    if(old!=null&&v.url.equals(old.url)&&((v.name==null?"":v.name).equals(old.name==null?"":old.name)||(v.player==null?"":v.player).equals(old.player==null?"":old.player))){
                        seen=true;
                        break;
                    }
                }
                if(seen)continue;
                target.variants.add(v);
                added++;
            }
            if(target.streams.isEmpty()&&!e.streams.isEmpty())target.streams.putAll(e.streams);
            if((target.poster==null||target.poster.isEmpty())&&e.poster!=null&&!e.poster.isEmpty())target.poster=e.poster;
            target.duration=Math.max(target.duration,e.duration);
            if(target.openingEnd<=0&&e.openingEnd>0){
                target.openingStart=e.openingStart;
                target.openingEnd=e.openingEnd;
            }
            if(target.hasContent())target.future=false;
        }
        anime.episodesAired=Math.max(anime.episodesAired,Math.max(full.episodesAired,Anime.maxPlayableEpisode(anime.episodeList)));
        anime.episodes=Math.max(anime.episodes,anime.episodesAired);
        if(anime.description.isEmpty())anime.description=full.description;
        if(anime.poster.isEmpty())anime.poster=full.poster;
        if(anime.score<=0)anime.score=full.score;
        if(anime.malId==0)anime.malId=full.malId;
        anime.episodeList.sort(Comparator.comparingDouble(e->e==null?0:e.number));
        return added;
    }

    private void applyVoice(String selected){
        String voice=selected==null?"":selected.trim();
        if("Дорожка без названия".equalsIgnoreCase(voice)||"без дорожки".equalsIgnoreCase(voice)||"без озвучки".equalsIgnoreCase(voice))voice="";
        App.app().store.setVoiceFor(anime,voice);
        if(!voice.isEmpty()){
            App.app().store.rememberVoice(voice);
            String title=ApiRepository.voiceTitle(voice);
            if(title.isEmpty())title=voice;
            Ui.toast(this,"Озвучка для этого аниме: "+title);
        }else Ui.toast(this,"Для этого аниме снова автоозвучка");
        if(progressCached!=null&&progressCached.length()>0){
            try{
                progressCached.put("dubbing",voice);
                App.app().store.progress(anime,progressCached.optDouble("episode",1),progressCached.optInt("time"),progressCached.optInt("duration"),progressCached.optString("playerMode","yoru"),voice,progressCached.optBoolean("tracked",true));
            }catch(Exception ignored){}
        }
        render();
    }

    private boolean dead(){return isFinishing()||isDestroyed();}
    private void prewarmVoiceChoice(WatchPack pack,int pos){
        try{
            if(pack==null||pack.episode==null||pack.values==null||pos<0||pos>=pack.values.length)return;
            String val=pack.values[pos];
            if(val==null||val.isEmpty()){
                SmartVideoOpener.prewarmVariant(this,SmartVideoOpener.pickPreferredVariant(anime,pack.episode));
                return;
            }
            for(Anime.Variant v:SourceEngine.sortVariants(SmartVideoOpener.snapshotVariants(pack.episode))){
                if(v==null)continue;
                String raw=(v.name==null?"":v.name)+" "+(v.displayName==null?"":v.displayName)+" "+(v.player==null?"":v.player);
                if(val.startsWith("src:")?val.equals("src:"+SourceEngine.sourceId(v.player)):ApiRepository.voiceMatches(val,raw)){
                    SmartVideoOpener.prewarmVariant(this,v);
                    return;
                }
            }
        }catch(Throwable ignored){}
    }
    private String qualityName(int q){return QualityPlus.name(q);}
    private int qualityIndex(int q){return QualityPlus.index(q);}

    private void watchDefaults(){
        LinearLayout col=Ui.column(this);
        int vi=0;
        String cur=App.app().store.voicePreference();
        for(int i=0;i<ApiRepository.VOICE_PREF_VALUES.length;i++)if(ApiRepository.voiceKey(ApiRepository.VOICE_PREF_VALUES[i]).equals(ApiRepository.voiceKey(cur)))vi=i;
        Ui.PickerField voice=Ui.pickerField(this,col,"Озвучка по умолчанию",ApiRepository.VOICE_PREF_NAMES,vi,null);
        Ui.PickerField quality=Ui.pickerField(this,col,"Разрешение по умолчанию",QualityPlus.LABELS,qualityIndex(App.app().store.quality()),null);
        MaterialSwitch only=Ui.switchRow(this,col,"Только выбранная озвучка","Открывать исключительно эту студию",App.app().store.onlyPreferredVoice());
        Ui.custom(this,"Просмотр",col,"Сохранить",()->{
            int[] qualities=QualityPlus.values();
            String value=ApiRepository.VOICE_PREF_VALUES[voice.selected()];
            App.app().store.voicePreference(value);
            if(!value.isEmpty())App.app().store.rememberVoice(value);
            App.app().store.onlyPreferredVoice(only.isChecked()&&!value.isEmpty());
            App.app().store.settings(qualities[quality.selected()],App.app().store.autoNext());
            Ui.toast(this,"Просмотр обновлён");
            render();
        },"Сбросить",()->{
            App.app().store.voicePreference("");
            App.app().store.onlyPreferredVoice(false);
            App.app().store.settings(720,true);
            Ui.toast(this,"Настройки сброшены");
            render();
        },"Отмена");
    }

    @Override protected void onDestroy(){
        generation++;
        downloadsGeneration++;
        if(detailFuture!=null)detailFuture.cancel(true);
        if(earlyPlayback!=null)earlyPlayback.cancel(true);
        if(downloadFuture!=null)downloadFuture.cancel(true);
        if(watchVoiceDialog!=null){Ui.safeDismiss(watchVoiceDialog);watchVoiceDialog=null;}
        anime=null;
        completed.clear();
        super.onDestroy();
    }
}
