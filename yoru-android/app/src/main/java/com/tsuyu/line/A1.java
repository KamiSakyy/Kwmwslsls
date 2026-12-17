package com.tsuyu.line;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.text.*;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.*;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.ViewCompat;
import androidx.core.widget.NestedScrollView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import android.widget.*;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.tsuyu.line.databinding.ActivityMainBinding;
import com.tsuyu.line.databinding.DialogTsuyuBinding;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

public final class A1 extends AppCompatActivity {
    private ActivityMainBinding vb;
    private TsuyuChrome.NavController navCtrl;
    private FrameLayout content;
    private int tab=0,renderedTab=0,generation=0,pageNumber=0,pendingSubsTab=-1;private boolean historyView=false,sourceView=false,profileView=false,renderedProfileView=false,showHistory=true;private boolean loading,more,firstResume=true;private final int[] scrollState=new int[8];
    private String selectedSource="yoru",query="",bucket="";
    private ApiRepository.Filter filter=new ApiRepository.Filter();
    private final ArrayList<Anime> catalog=new ArrayList<>();
    private GridView grid;private CatalogAdapter adapter;private TextView summary;private EditText search;private LinearLayout searchPanel;private CalendarScreen calendarScreen;private SwipeRefreshLayout swipeHome,swipeCatalog;private LinearLayout topHost,recoHost;private TextView topFooter,heroTitle,heroMeta,heroDesc;private ImageView heroBg;private Anime heroCurrent;private String recoGenre="";private final ArrayList<Anime> topBuffer=new ArrayList<>();private volatile int topPage;private volatile boolean topLoading,topDone;private boolean topSeedShown;private int homePending;private long lastCatalogAt;private Runnable catalogRetry;
    private final View[] tabViews=new View[7];private ProfileScreen profileScreenView;private HomeFeedView homeFeedView;private SearchCatalogView searchCatalogView;private SubscriptionsView subscriptionsView;private ProfileHubView profileHubView;private int returnTab=0;private View historyScreenView;private LinearLayout libraryCardsHost,libraryChipsContainer,historyCardsHost;
    private final ArrayList<Future<?>> uiTasks=new ArrayList<>();private Future<?> catalogFuture;private final Handler handler=new Handler(Looper.getMainLooper());private Runnable searchTask;
    @Override public void onCreate(Bundle b){getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);super.onCreate(b);if(!Ui.allow(this))return;handleThemeIntent(getIntent());if(b!=null){tab=b.getInt("tab",0);profileView=b.getBoolean("profile",false);historyView=b.getBoolean("history",false);returnTab=b.getInt("returnTab",0);selectedSource=b.getString("source","yoru");if(selectedSource.equals("all"))selectedSource="yoru";query=b.getString("query","");bucket=b.getString("bucket","");int[] saved=b.getIntArray("scroll");if(saved!=null)System.arraycopy(saved,0,scrollState,0,Math.min(saved.length,scrollState.length));}Ui.refreshTheme(this);TsuyuMotion.applyEdgeToEdge(this);vb=ActivityMainBinding.inflate(getLayoutInflater());setContentView(vb.getRoot());TsuyuMotion.applySurfaceTheme(this,vb.mainWallpaper,vb.mainWallpaperTint,vb.mainShell);TsuyuMotion.applySystemInsetsPadding(vb.mainShell,true,true,true,false);TsuyuMotion.applySystemInsetsPadding(vb.bottomNav.getRoot(),false,false,false,true);TsuyuMotion.applySystemInsetsPadding(vb.navRail.getRoot(),false,false,false,true);ViewCompat.requestApplyInsets(vb.mainHost);vb.bottomNav.getRoot().addOnLayoutChangeListener((v,l,tp,r,bt,ol,ot,or,ob)->{if((bt-tp)!=(ob-ot))v.post(this::syncContentBottomPadding);});TsuyuMotion.installBackBridge(this);content=vb.mainContent;navCtrl=new TsuyuChrome.NavController(vb.bottomNav,vb.navRail,this::onNavSelected);navCtrl.syncMode(this);TsuyuTheme.addAlertsListener(alertsListener);vb.mainHeader.headerBack.setOnClickListener(v->onBackPressed());vb.mainHeader.headerBellWrap.setOnClickListener(v->TsuyuChrome.showNotificationsSheet(this));vb.mainHeader.headerSearch.setOnClickListener(v->openSearch(true));if(HentaiEngine.isHenta()&&b==null)tab=1;applyLaunchIntent(getIntent());render();if(b!=null&&homeFeedView!=null){int ht=b.getInt("homeTab",0);if(ht>0)homeFeedView.selectTab(ht);}FirebaseService.get(this).start();handler.post(()->{if(isFinishing()||isDestroyed())return;String lastCrash=App.takeLastCrash(this);if(lastCrash!=null)showCrashDialog(lastCrash);});handler.postDelayed(()->{if(isFinishing()||isDestroyed())return;FirebaseService.get(this).checkUpdate(new FirebaseService.Callback<FirebaseService.UpdateInfo>(){@Override public void onSuccess(FirebaseService.UpdateInfo info){if(info!=null&&info.versionCode>BuildConfig.VERSION_CODE&&info.forced&&Ui.isAlive(A1.this))showForcedUpdateDialog(info);}@Override public void onError(String e){}});},1600L);}
    private void showCrashDialog(String trace){if(isFinishing()||isDestroyed()||trace==null||trace.isEmpty())return;try{ScrollView sc=new ScrollView(this);TextView tv=Ui.text(this,trace,11,TsuyuTheme.TEXT_SEC,false);tv.setTypeface(Typeface.MONOSPACE);tv.setLineSpacing(0f,1.2f);tv.setTextIsSelectable(true);sc.addView(tv,new FrameLayout.LayoutParams(-1,-2));Ui.custom(this,"Последний запуск завершился с ошибкой",sc,"Скопировать",()->copyText(trace),null,null,"Закрыть");}catch(Throwable ignored){}}
    private void copyText(String text){try{android.content.ClipboardManager cm=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);if(cm!=null)cm.setPrimaryClip(ClipData.newPlainText("Tsuyu",text));Ui.toast(this,"Скопировано");}catch(Throwable ignored){}}
    private View createTabFallbackView(String title,Throwable t,int retryTab){String trace=App.formatCrash(t);LinearLayout wrap=Ui.column(this);wrap.setGravity(Gravity.CENTER);wrap.setPadding(Ui.dp(this,20),Ui.dp(this,24),Ui.dp(this,20),Ui.dp(this,24));wrap.addView(Ui.text(this,title,17,TsuyuTheme.TEXT,true));Ui.space(wrap,8);ScrollView sc=new ScrollView(this);sc.setBackground(TsuyuTheme.box(this,TsuyuTheme.surfaceColor(),TsuyuTheme.lineColor(),12,0.8f));sc.setPadding(Ui.dp(this,12),Ui.dp(this,10),Ui.dp(this,12),Ui.dp(this,10));TextView tv=Ui.text(this,trace,11,TsuyuTheme.TEXT_SEC,false);tv.setTypeface(Typeface.MONOSPACE);tv.setTextIsSelectable(true);sc.addView(tv,new FrameLayout.LayoutParams(-1,-2));wrap.addView(sc,new LinearLayout.LayoutParams(-1,Ui.dp(this,180)));Ui.space(wrap,12);LinearLayout actions=Ui.row(this);actions.setGravity(Gravity.CENTER);actions.addView(Ui.button(this,"Повторить",true,()->{if(tabViews[retryTab]!=null&&content!=null)content.removeView(tabViews[retryTab]);tabViews[retryTab]=null;tab=retryTab;render();}));Ui.gap(actions,Ui.button(this,"Скопировать",false,()->copyText(trace)),-2,-2,10);wrap.addView(actions,new LinearLayout.LayoutParams(-1,-2));return wrap;}
    @Override public void onConfigurationChanged(Configuration newConfig){super.onConfigurationChanged(newConfig);if(navCtrl!=null){navCtrl.syncMode(this);navCtrl.setHiddenByScroll(false);}if(homeFeedView!=null)homeFeedView.refreshVisibleMeta();if(searchCatalogView!=null)searchCatalogView.refreshLayout();if(subscriptionsView!=null)subscriptionsView.refresh();if(profileHubView!=null){try{profileHubView.refresh();}catch(Throwable ignored){}}syncContentBottomPadding();}
    private final Runnable alertsListener=()->{if(!isFinishing()&&!isDestroyed()){updateHeader();navigation();}};
    public void openTab(int target){tab=Math.max(0,Math.min(6,target));returnTab=tab;profileView=false;historyView=false;render();}
    private void syncContentBottomPadding(){if(content==null||navCtrl==null)return;boolean needsPad=!navCtrl.isRailMode()&&(profileView||historyView||tab==2||tab==3||tab==4||tab==6);int navH=vb!=null?vb.bottomNav.getRoot().getHeight():0;int pad=needsPad?Math.max(Ui.dp(this,76),navH+Ui.dp(this,8)):0;if(content.getPaddingBottom()!=pad){content.setPadding(0,0,0,pad);content.requestLayout();}}
    @Override protected void onResume(){
        super.onResume();
        if(firstResume){firstResume=false;return;}
        Ui.refreshTheme(this);
        TsuyuMotion.applySurfaceTheme(this,vb.mainWallpaper,vb.mainWallpaperTint,vb.mainShell);
        if(navCtrl!=null)navCtrl.syncMode(this);
        App.app().discovery.execute(()->{try{if(App.app().store.takeUpdatePulse())R1.schedule(this);}catch(Exception ignored){}});
        if(!profileView&&!historyView&&!sourceView&&tab==2&&tabViews[2]!=null){
            refreshLibraryChips();
            refreshLibraryCards();
        }
        if(historyView&&historyScreenView!=null){
            refreshHistoryView();
        }
        if(homeFeedView!=null&&tab==0)homeFeedView.refreshVisibleMeta();if(profileHubView!=null&&tab==6){try{profileHubView.refresh();}catch(Throwable ignored){}}if(subscriptionsView!=null&&tab==5)subscriptionsView.refresh();if(searchCatalogView!=null&&tab==1)searchCatalogView.refreshLayout();updateHeader();navigation();syncContentBottomPadding();
    }
    private void render(){
        rememberScroll();cancelUiTasks();if(tab<0||tab>=tabViews.length)tab=0;if(tab==2){tab=5;pendingSubsTab=SubscriptionsView.SUB_COLLECTION;}else if(tab==3){tab=5;pendingSubsTab=SubscriptionsView.SUB_DOWNLOADS;}try{App.app().focusNow(tab==1?"catalog":tab==2?"library":tab==3?"downloads":tab==4?"calendar":"home");}catch(Exception ignored){}
        sourceView=false;generation++;loading=false;updateHeader();navigation();if(navCtrl!=null)navCtrl.setHiddenByScroll(false);syncContentBottomPadding();
        if(profileView){
            if(profileScreenView==null){profileScreenView=new ProfileScreen(this,this::profileAction);content.addView(profileScreenView,new FrameLayout.LayoutParams(-1,-1));}
            TsuyuMotion.crossfadeEnter(profileScreenView);
            if(historyScreenView!=null)historyScreenView.setVisibility(View.GONE);
            for(View v:tabViews)if(v!=null)v.setVisibility(View.GONE);
            renderedTab=tab;renderedProfileView=true;return;
        }
        if(profileScreenView!=null)profileScreenView.setVisibility(View.GONE);
        if(historyView){
            if(historyScreenView==null){historyScreenView=createHistoryView();content.addView(historyScreenView,new FrameLayout.LayoutParams(-1,-1));}
            else refreshHistoryView();
            TsuyuMotion.crossfadeEnter(historyScreenView);
            for(View v:tabViews)if(v!=null)v.setVisibility(View.GONE);
            renderedTab=tab;renderedProfileView=false;return;
        }
        if(historyScreenView!=null)historyScreenView.setVisibility(View.GONE);
        boolean created=false;
        if(tabViews[tab]==null){
            created=true;
            View view=null;
            if(tab==0){if(HentaiEngine.isHenta())view=createSearchView();else{homeFeedView=new HomeFeedView(this);homeFeedView.attachNavController(navCtrl);view=homeFeedView;}}
            else if(tab==1){view=createSearchView();if(!query.isEmpty()||!filter.genre.isEmpty())searchCatalogView.applyQueryAndFilter(query,filter);}
            else if(tab==2)view=createLibraryView();
            else if(tab==3)view=new DownloadsScreen(this);
            else if(tab==4)view=calendarView();
            else if(tab==5){subscriptionsView=new SubscriptionsView(this,new SubscriptionsView.Host(){
                @Override public void openCatalog(){openSearch(false);}
                @Override public void onSubTabChanged(int index){
                    try{App.app().focusNow(index==SubscriptionsView.SUB_COLLECTION?"library":(index==SubscriptionsView.SUB_DOWNLOADS?"downloads":"home"));}catch(Exception ignored){}
                    updateHeader();
                }
            });subscriptionsView.attachNavController(navCtrl);view=subscriptionsView;}
            else if(tab==6){try{profileHubView=new ProfileHubView(this,new ProfileHubView.Host(){
                @Override public void openSettings(){profileView=true;historyView=false;render();}
                @Override public void openAppearance(){appearanceSettings();}
                @Override public void openHistory(){historyView=true;profileView=false;render();}
                @Override public void openDownloads(){openSubsSubTab(SubscriptionsView.SUB_DOWNLOADS,6);}
                @Override public void openCollection(){openSubsSubTab(SubscriptionsView.SUB_COLLECTION,6);}
                @Override public void openCalendar(){returnTab=6;tab=4;render();}
                @Override public void openTelegram(){A1.this.openTelegram();}
            });view=profileHubView;}catch(Throwable t){profileHubView=null;view=createTabFallbackView("Не удалось открыть «Моё»",t,6);}}
            tabViews[tab]=view;
        }
        if(tab==5&&subscriptionsView!=null){
            if(pendingSubsTab>=0){
                int sub=pendingSubsTab;
                pendingSubsTab=-1;
                subscriptionsView.selectSubTab(sub);
            }else if(!created){
                subscriptionsView.refresh();
            }
            updateHeader();
        }
        if(!created&&tab==6&&profileHubView!=null){try{profileHubView.refresh();}catch(Throwable ignored){}}
        if(tabViews[tab]!=null&&tabViews[tab].getParent()==null){
            content.addView(tabViews[tab],new FrameLayout.LayoutParams(-1,-1));
        }
        for(int i=0;i<tabViews.length;i++){if(tabViews[i]!=null){if(i==tab)TsuyuMotion.crossfadeEnter(tabViews[i]);else tabViews[i].setVisibility(View.GONE);}}
        if(tab==4&&calendarScreen!=null)calendarScreen.quickShow();
        if(content!=null)content.post(this::syncContentBottomPadding);
        restoreScroll();renderedTab=tab;renderedProfileView=false;
    }
    private View createSearchView(){
        if(searchCatalogView==null){
            searchCatalogView=new SearchCatalogView(this,new SearchCatalogView.Host(){
                @Override public void onBack(){tab=returnTab==1?0:returnTab;render();}
                @Override public void onOpenFilters(){filters();}
            });
            searchCatalogView.attachNavController(navCtrl);
            search=searchCatalogView.getInput();
        }
        return searchCatalogView;
    }
    private void openSearch(boolean focus){
        if(tab!=1)returnTab=tab;
        profileView=false;historyView=false;tab=1;render();
        if(focus&&searchCatalogView!=null)searchCatalogView.focusSearch();
    }
    private void openSubsSubTab(int subTab,int fromTab){
        returnTab=fromTab;
        profileView=false;
        historyView=false;
        pendingSubsTab=subTab;
        tab=5;
        render();
    }
    private void applyLaunchIntent(Intent intent){
        if(intent==null)return;
        if(intent.getBooleanExtra("openDownloads",false)){returnTab=6;tab=5;pendingSubsTab=SubscriptionsView.SUB_DOWNLOADS;profileView=false;historyView=false;}
        if(intent.hasExtra("openTab")){
            int req=Math.max(0,Math.min(6,intent.getIntExtra("openTab",0)));
            if(req==2){tab=5;pendingSubsTab=SubscriptionsView.SUB_COLLECTION;}
            else if(req==3){tab=5;pendingSubsTab=SubscriptionsView.SUB_DOWNLOADS;}
            else tab=req;
            profileView=false;historyView=false;
        }
        if(intent.getBooleanExtra("openSettings",false)){tab=6;profileView=true;historyView=false;}
        if(intent.getBooleanExtra("openAppearance",false)){handler.post(this::appearanceSettings);}
        String genre=intent.getStringExtra("genre");
        if(genre!=null&&!genre.isEmpty()){returnTab=0;tab=1;profileView=false;historyView=false;query="";filter=new ApiRepository.Filter();filter.genre=genreIdFor(genre);filter.sort="POPULARITY";if(searchCatalogView!=null)searchCatalogView.applyQueryAndFilter(query,filter);}
    }
    private int activeNavIndex(){
        if(profileView||historyView||tab==6)return TsuyuChrome.NAV_ME;
        if(!profileView&&!historyView&&tab==4)return TsuyuChrome.NAV_CALENDAR;
        if(tab==5||tab==2||tab==3)return TsuyuChrome.NAV_SUBS;
        return TsuyuChrome.NAV_HOME;
    }
    private void onNavSelected(int idx){
        if(idx==TsuyuChrome.NAV_CALENDAR){
            if(tab==4&&!profileView&&!historyView)return;
            tab=4;returnTab=4;profileView=false;historyView=false;render();
            return;
        }
        if(idx==TsuyuChrome.NAV_CLIPS){openTikTok();return;}
        if(idx==TsuyuChrome.NAV_ARTS){openArts();return;}
        int target=idx==TsuyuChrome.NAV_SUBS?5:(idx==TsuyuChrome.NAV_ME?6:0);
        if(target==0&&tab==0&&!profileView&&!historyView&&homeFeedView!=null){homeFeedView.selectTab(0);return;}
        if(target==5&&tab==5&&!profileView&&!historyView&&subscriptionsView!=null){subscriptionsView.selectSubTab(SubscriptionsView.SUB_FEED);return;}
        if(target==5)pendingSubsTab=SubscriptionsView.SUB_FEED;
        tab=target;returnTab=target;profileView=false;historyView=false;render();
    }
    private void updateHeader(){
        if(vb==null)return;
        if(!profileView&&!historyView&&(tab==1||tab==6)){
            vb.mainAppBar.setVisibility(View.GONE);
            return;
        }
        vb.mainAppBar.setVisibility(View.VISIBLE);
        vb.mainHeader.mainHeaderRoot.setBackgroundColor(ThemeManager.hasCustomWallpaper(this)?Color.TRANSPARENT:Ui.BG);
        if(profileView||historyView){
            vb.mainHeader.headerBack.setVisibility(View.VISIBLE);
            vb.mainHeader.headerLogoWrap.setVisibility(View.GONE);
            vb.mainHeader.headerBellWrap.setVisibility(View.GONE);
            String title=profileView?"Настройки":"История просмотра";
            vb.mainHeader.headerTitle.setText(title);
            vb.mainHeader.headerSearch.setVisibility(View.GONE);
            return;
        }
        vb.mainHeader.headerBack.setVisibility(View.GONE);
        vb.mainHeader.headerBellWrap.setVisibility(View.VISIBLE);
        vb.mainHeader.headerSearch.setVisibility(View.VISIBLE);
        if(tab==0){
            vb.mainHeader.headerLogoWrap.setVisibility(View.VISIBLE);
            vb.mainHeader.headerTitle.setText(HentaiEngine.isHenta()?"Tsuyu H":"Tsuyu");
        }else if(tab==4){
            vb.mainHeader.headerLogoWrap.setVisibility(View.GONE);
            vb.mainHeader.headerTitle.setText("Календарь");
        }else{
            vb.mainHeader.headerLogoWrap.setVisibility(View.GONE);
            vb.mainHeader.headerTitle.setText(subscriptionsView!=null?subscriptionsView.currentTitle():"Подписки");
        }
        TsuyuChrome.bindBellBadge(vb.mainHeader.headerBellBadge,TsuyuTheme.unreadAlertsCount());
    }
    private void navigation(){
        if(navCtrl!=null)navCtrl.update(activeNavIndex(),TsuyuTheme.unreadAlertsCount()>0);
    }

    private String screenKey(int t){if(t==1)return "catalog:"+selectedSource+":"+query+":"+filter.year+":"+filter.genre+":"+filter.type+":"+filter.status+":"+filter.sort+":"+filter.season;if(t==2)return "library:"+bucket+":"+App.app().store.libraryVersion();if(t==0)return "tab:0:"+dayStamp()+":"+App.app().store.historyVersion();return "tab:"+t;}
    private int dayStamp(){try{return App.app().store.todayStamp();}catch(Exception e){return 0;}}
    private void attach(View v){try{ViewParent p=v.getParent();if(p instanceof ViewGroup)((ViewGroup)p).removeView(v);}catch(Exception ignored){}content.addView(v,new FrameLayout.LayoutParams(-1,-1));}
    private void capture(int t,String key){}
    private void invalidateScreen(int t){}
    private Future<?> uiTask(Runnable r){uiTasks.removeIf(Future::isDone);Future<?> f=App.app().ui.submit(r);uiTasks.add(f);return f;}
    private void cancelUiTasks(){for(Future<?> f:new ArrayList<>(uiTasks))if(f!=null&&!f.isDone())f.cancel(true);uiTasks.clear();if(catalogFuture!=null&&!catalogFuture.isDone())catalogFuture.cancel(true);if(searchTask!=null)handler.removeCallbacks(searchTask);if(catalogRetry!=null)handler.removeCallbacks(catalogRetry);}
    private int slot(boolean profile,int value){return profile?7:Math.max(0,Math.min(6,value));}
    private void rememberScroll(){try{if(content==null||content.getChildCount()==0)return;View v=renderedProfileView?profileScreenView:(renderedTab>=0&&renderedTab<tabViews.length?tabViews[renderedTab]:null);View sc=findScroll(v);int slot=slot(renderedProfileView,renderedTab);if(sc!=null)scrollState[slot]=sc.getScrollY();else if(grid!=null&&slot==1)scrollState[slot]=grid.getFirstVisiblePosition();}catch(Exception ignored){}}
    private void restoreScroll(){try{int slot=slot(profileView,tab),y=scrollState[slot];View v=tabViews[tab];View sc=findScroll(v);if(sc!=null)sc.post(()->sc.scrollTo(0,y));else if(grid!=null&&slot==1)grid.post(()->grid.setSelection(Math.max(0,y)));}catch(Exception ignored){}}
    private View findScroll(View v){if(v instanceof ScrollView||v instanceof NestedScrollView)return v;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){View found=findScroll(g.getChildAt(i));if(found!=null)return found;}}return null;}
    private View calendarView(){if(calendarScreen==null)calendarScreen=new CalendarScreen(this);else calendarScreen.quickShow();return calendarScreen;}
    private View createHomeView(){
        ScrollView sc=new ScrollView(this);sc.setFillViewport(true);sc.setVerticalScrollBarEnabled(false);
        LinearLayout col=Ui.column(this);col.setPadding(Ui.dp(this,17),Ui.dp(this,13),Ui.dp(this,17),Ui.dp(this,25));
        sc.addView(col,new ScrollView.LayoutParams(-1,-2));
        swipeHome=new SwipeRefreshLayout(this);swipeHome.setColorSchemeColors(Ui.PURPLE);swipeHome.setProgressBackgroundColorSchemeColor(Ui.CARD);
        swipeHome.addView(sc,new FrameLayout.LayoutParams(-1,-1));
        homePending=0;
        swipeHome.setOnRefreshListener(()->{topBuffer.clear();topPage=0;topDone=false;topLoading=false;topSeedShown=false;if(topHost!=null)topHost.removeAllViews();if(topFooter!=null)topFooter.setText("Загружаем топ…");fetchHero();fetchReco();loadTopChunk(true);if(homePending==0&&swipeHome!=null)swipeHome.setRefreshing(false);});
        sc.getViewTreeObserver().addOnScrollChangedListener(()->{try{if(topHost==null||topLoading||tab!=0||profileView)return;View child=sc.getChildAt(0);if(child==null)return;if(child.getBottom()-(sc.getHeight()+sc.getScrollY())<Ui.dp(this,900))loadTopChunk(false);}catch(Exception ignored){}});
        col.addView(Ui.label(this,"ВАШЕ СЛЕДУЮЩЕЕ ЛЮБИМОЕ АНИМЕ"));
        Ui.space(col,14);heroBlock(col);Ui.space(col,18);
        LinearLayout calendar=Ui.row(this);calendar.setPadding(Ui.dp(this,15),Ui.dp(this,16),Ui.dp(this,15),Ui.dp(this,16));calendar.setBackground(Ui.stroke(Ui.CARD,14,this));
        LinearLayout cw=Ui.column(this);cw.addView(Ui.text(this,"Календарь выхода",13,Ui.TEXT,true));Ui.space(cw,6);cw.addView(Ui.text(this,"Все ближайшие аниме и серии одним списком",11,Ui.MUTED,false));
        calendar.addView(cw,new LinearLayout.LayoutParams(0,-2,1));
        Ui.Icon ci=new Ui.Icon(this,"calendar");ci.color=Ui.ZINC4;calendar.addView(ci,Ui.lp(this,24,24));
        calendar.setOnClickListener(v->{tab=4;render();});
        col.addView(calendar,Ui.lp(this,-1,-2));Ui.space(col,10);
        LinearLayout tiktokCard=Ui.row(this);tiktokCard.setPadding(Ui.dp(this,15),Ui.dp(this,16),Ui.dp(this,15),Ui.dp(this,16));tiktokCard.setBackground(Ui.stroke(Ui.CARD,14,this));
        LinearLayout tw=Ui.column(this);tw.addView(Ui.text(this,"Лента аниме",13,Ui.TEXT,true));Ui.space(tw,6);tw.addView(Ui.text(this,"Случайные фрагменты по 15–30 сек • бесконечная лента",11,Ui.MUTED,false));
        tiktokCard.addView(tw,new LinearLayout.LayoutParams(0,-2,1));
        Ui.Icon ti=new Ui.Icon(this,"tiktok");ti.color=Ui.PURPLE;tiktokCard.addView(ti,Ui.lp(this,24,24));
        tiktokCard.setOnClickListener(v->openTikTok());Ui.press(tiktokCard);col.addView(tiktokCard,Ui.lp(this,-1,-2));Ui.space(col,10);
        LinearLayout framesCard=Ui.row(this);framesCard.setPadding(Ui.dp(this,15),Ui.dp(this,16),Ui.dp(this,15),Ui.dp(this,16));framesCard.setBackground(Ui.stroke(Ui.CARD,14,this));
        LinearLayout fw=Ui.column(this);fw.addView(Ui.text(this,"Моменты",13,Ui.TEXT,true));Ui.space(fw,6);fw.addView(Ui.text(this,"Бесконечные фото-фрагменты аниме",11,Ui.MUTED,false));
        framesCard.addView(fw,new LinearLayout.LayoutParams(0,-2,1));
        Ui.Icon fi=new Ui.Icon(this,"camera");fi.color=Ui.PURPLE;framesCard.addView(fi,Ui.lp(this,24,24));
        framesCard.setOnClickListener(v->startActivity(new Intent(this,A6.class)));Ui.press(framesCard);col.addView(framesCard,Ui.lp(this,-1,-2));Ui.space(col,10);

        moodBar(col);
        if(App.app().store.ready()){newEpisodesPanel(col);watchPlan(col);}
        shikiShelf(col,"Горячие онгоинги","Самые популярные аниме текущего сезона",ongoingsFilter());
        shikiShelf(col,"Шедевры всех времён","Легендарные тайтлы с высочайшими оценками",masterpiecesFilter());
        shikiShelf(col,"Полнометражные фильмы","Лучшие анимационные картины на вечер",moviesFilter());
        recoBlock(col);topBlock(col);
        return swipeHome;
    }
    private void homeJobStart(){homePending++;}
    private void homeJobDone(){homePending=Math.max(0,homePending-1);if(homePending==0&&swipeHome!=null)swipeHome.setRefreshing(false);}
    private Anime fallbackHero(){Anime feature=new Anime();feature.source="yoru";feature.id="52991";feature.malId=52991;feature.title="Провожающая в последний путь Фрирен";feature.original="Sousou no Frieren";feature.poster="";feature.year=2023;feature.type="ТВ";feature.status="released";feature.episodes=28;feature.score=9.1;feature.genres.add("Фэнтези");return feature;}
    private void heroBlock(LinearLayout col){Anime stored=null;try{stored=App.app().store.dailyHero();}catch(Exception ignored){}heroCurrent=stored!=null&&Anime.valid(stored)?stored:fallbackHero();FrameLayout hero=new FrameLayout(this);hero.setBackground(Ui.shape(0xff17171a,24,this));hero.setClipToOutline(true);heroBg=new ImageView(this);heroBg.setScaleType(ImageView.ScaleType.CENTER_CROP);hero.addView(heroBg,new FrameLayout.LayoutParams(-1,-1));View shade=new View(this);shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0x3309090b,0xb309090b,0xff09090b}));hero.addView(shade,new FrameLayout.LayoutParams(-1,-1));LinearLayout text=Ui.column(this);text.setPadding(Ui.dp(this,20),Ui.dp(this,24),Ui.dp(this,20),Ui.dp(this,21));text.addView(Ui.label(this,"ВЫБОР Tsuyu · ОБНОВЛЯЕТСЯ КАЖДЫЙ ДЕНЬ"));Ui.space(text,13);heroTitle=Ui.text(this,"",28,Ui.TEXT,true);heroTitle.setMaxLines(3);text.addView(heroTitle);Ui.space(text,12);heroMeta=Ui.text(this,"",12,Ui.ZINC4,false);text.addView(heroMeta);Ui.space(text,12);heroDesc=Ui.text(this,"",13,Ui.ZINC,false);heroDesc.setMaxLines(3);heroDesc.setEllipsize(TextUtils.TruncateAt.END);text.addView(heroDesc);Ui.space(text,18);LinearLayout actions=Ui.row(this);actions.addView(Ui.button(this,"Начать смотреть",true,()->{if(heroCurrent!=null){Ui.openPlayer(this,heroCurrent,"auto",1);}}),new LinearLayout.LayoutParams(0,-2,1));LinearLayout.LayoutParams cp=Ui.lp(this,0,-2);cp.weight=1;cp.leftMargin=Ui.dp(this,9);actions.addView(Ui.button(this,"Подробнее",false,()->{if(heroCurrent!=null)Ui.openDetails(this,heroCurrent);}),cp);text.addView(actions);hero.addView(text,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));col.addView(hero,Ui.lp(this,-1,330));bindHero(heroCurrent);fetchHero();}
    private void bindHero(Anime hero){if(hero==null||heroBg==null||heroTitle==null)return;heroTitle.setText(YoruBrain.title(hero));String meta=hero.year>0?String.valueOf(hero.year):"";if(!hero.genres.isEmpty())meta+=(meta.isEmpty()?"":" · ")+hero.genres.get(0);if(hero.score>0)meta+=(meta.isEmpty()?"":" · ")+String.format(Locale.US,"★ %.1f",hero.score);String eps=hero.episodesLine();if(!eps.isEmpty())meta+=(meta.isEmpty()?"":" · ")+eps;heroMeta.setText(meta);String desc=hero.description==null?"":hero.description.trim();if(desc.length()>150)desc=desc.substring(0,150).trim()+"…";if(desc.isEmpty())desc="Герой дня";heroDesc.setText(desc);App.app().images.load(heroBg,hero);}
    private void fetchHero(){if(heroBg==null)return;homeJobStart();final int gen=generation;uiTask(()->{try{ApiRepository.Filter f=new ApiRepository.Filter();f.sort="RATING_DESC";Anime.Page p=App.app().api.catalog(Src.u(129),"",1,f);ArrayList<Anime> items=new ArrayList<>();for(Anime a:p.items)if(Anime.valid(a))items.add(a);if(items.isEmpty()){App.app().main.post(()->homeJobDone());return;}int stamp=0;try{stamp=App.app().store.todayStamp();}catch(Exception ignored){}Anime pick=items.get(Math.abs(stamp)%items.size());Anime hero=Anime.from(pick.json());hero.source="yoru";int mid=pick.malId>0?pick.malId:parseInt(pick.id);hero.id=String.valueOf(Math.max(1,mid));hero.malId=Math.max(0,mid);try{App.app().store.saveDailyHero(hero);App.app().api.prefetchEpisodeList(hero);}catch(Exception ignored){}App.app().main.post(()->{homeJobDone();if(gen==generation&&tab==0&&!isFinishing()&&heroBg!=null){heroCurrent=hero;bindHero(hero);heroBg.setAlpha(.25f);heroBg.animate().alpha(1f).setDuration(420).setInterpolator(new DecelerateInterpolator()).start();}});}catch(Exception e){App.app().main.post(()->homeJobDone());}});}
    private void recoBlock(LinearLayout col){JSONArray genres=App.app().store.stats().optJSONArray("genres");String topGenre=genres==null?"":genres.optString(0,"");recoGenre=genreIdFor(topGenre);if(recoGenre.isEmpty())return;Ui.space(col,25);section(col,"Рекомендации для вас","Каталог",()->{tab=1;render();});col.addView(Ui.text(this,"Подобрано по вашим жанрам · обновляется каждый день",11,Ui.MUTED,false));Ui.space(col,10);recoHost=Ui.column(this);col.addView(recoHost);fetchReco();}
    private void fetchReco(){if(recoHost==null||recoGenre.isEmpty())return;homeJobStart();final int gen=generation;final LinearLayout host=recoHost;final String genre=recoGenre;int stamp=1;try{stamp=Math.abs(App.app().store.todayStamp())%4+1;}catch(Exception ignored){}final int page=stamp;uiTask(()->{try{ApiRepository.Filter f=new ApiRepository.Filter();f.sort="RATING_DESC";f.genre=genre;Anime.Page p=App.app().api.catalog(Src.u(129),"",page,f);ArrayList<Anime> out=new ArrayList<>();for(Anime a:p.items)if(Anime.valid(a)){out.add(a);if(out.size()>=6)break;}App.app().main.post(()->{homeJobDone();if(gen==generation&&tab==0&&!isFinishing()&&!out.isEmpty()){renderCards(host,out);App.app().api.prefetchEpisodes(out,2);}});}catch(Exception e){App.app().main.post(()->homeJobDone());}});}
    private void topBlock(LinearLayout col){Ui.space(col,25);section(col,"Топ аниме","Каталог",()->{tab=1;render();});col.addView(Ui.text(this,"Лучшее по оценке · листайте вниз",11,Ui.MUTED,false));Ui.space(col,10);topHost=Ui.column(this);col.addView(topHost);topFooter=Ui.text(this,"Загружаем топ…",11,Ui.MUTED,false);topFooter.setGravity(Gravity.CENTER);topFooter.setPadding(0,Ui.dp(this,12),0,Ui.dp(this,12));col.addView(topFooter);topBuffer.clear();topPage=0;topDone=false;topLoading=false;topSeedShown=false;loadTopChunk(true);}
    private void loadTopChunk(boolean first){if(topLoading||topHost==null)return;topLoading=true;final int gen=generation;final LinearLayout host=topHost;if(first)homeJobStart();uiTask(()->{try{ArrayList<Anime> chunk=new ArrayList<>();synchronized(topBuffer){chunk.addAll(topBuffer);topBuffer.clear();}while(chunk.size()<6){ApiRepository.Filter f=new ApiRepository.Filter();f.sort="RATING_DESC";Anime.Page p=App.app().api.catalog(Src.u(129),"",topPage+1,f);topPage++;for(Anime a:p.items)if(Anime.valid(a))chunk.add(a);if(p.items.isEmpty()&&topPage>1){topPage=0;}if(!p.more&&p.items.isEmpty())break;}ArrayList<Anime> show=new ArrayList<>(chunk.subList(0,Math.min(6,chunk.size())));synchronized(topBuffer){for(int i=show.size();i<chunk.size();i++)topBuffer.add(chunk.get(i));}App.app().main.post(()->{if(first)homeJobDone();topLoading=false;if(gen!=generation||tab!=0||isFinishing()||topHost==null||topHost!=host)return;if(!show.isEmpty()){if(first&&topSeedShown){topSeedShown=false;topHost.removeAllViews();}appendTopCards(topHost,show);}if(topFooter!=null){if(topHost.getChildCount()==0)topFooter.setText("Потяните вниз, чтобы обновить топ");else topFooter.setText("Листайте вниз · подгружаем по 6");}});}catch(Exception e){App.app().main.post(()->{if(first)homeJobDone();topLoading=false;if(gen!=generation||tab!=0||isFinishing()||topHost==null||topHost!=host)return;if(topFooter!=null)topFooter.setText(topHost.getChildCount()==0?"Потяните вниз, чтобы обновить топ":"Листайте вниз · подгружаем по 6");});}});}
    private void appendTopCards(LinearLayout host,List<Anime> list){List<Anime> rows=YoruBrain.visible(list);int cols=getResources().getConfiguration().screenWidthDp>=650?3:2;for(int i=0;i<rows.size();i+=cols){LinearLayout row=Ui.row(this);row.setGravity(Gravity.TOP);for(int k=0;k<cols;k++){if(i+k<rows.size()){Ui.Card c=new Ui.Card(this,(getResources().getConfiguration().screenWidthDp/cols-25)*3/2);c.bind(rows.get(i+k));row.addView(c,new LinearLayout.LayoutParams(0,-2,1));}else row.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));}host.addView(row);}}

private void dashboardPanel(LinearLayout col){Ui.space(col,18);LinearLayout card=Ui.column(this);card.setPadding(Ui.dp(this,16),Ui.dp(this,16),Ui.dp(this,16),Ui.dp(this,16));card.setBackground(Ui.stroke(Ui.CARD,16,this));List<Anime> recent=App.app().store.recent();Anime topRecent=recent.isEmpty()?null:recent.get(0);card.addView(Ui.text(this,"Сейчас в Tsuyu",16,Ui.TEXT,true));Ui.space(card,8);card.addView(Ui.text(this,YoruBrain.dashboard()+"\nОзвучки: "+App.app().store.favoriteVoiceSummary()+" · "+QualityPlus.name(App.app().store.quality()),11,Ui.MUTED,false));if(topRecent!=null){card.setOnClickListener(v->Ui.openDetails(this,topRecent));Ui.press(card);Ui.space(card,12);TextView cont=Ui.button(this,"Продолжить просмотр",true,()->{JSONObject h=App.app().store.progress(topRecent);Ui.openPlayer(this,topRecent,h.optString("playerMode","yoru"),h.optDouble("episode",1));});card.addView(cont,Ui.lp(this,-1,-2));}col.addView(card,Ui.lp(this,-1,-2));}

    private void newEpisodesPanel(LinearLayout col){ArrayList<Anime> rows=YoruBrain.newEpisodes(8);if(rows.isEmpty())return;Ui.space(col,24);section(col,"Новые серии для вас","Коллекция",()->{tab=2;render();});HorizontalScrollView row=new HorizontalScrollView(this);row.setHorizontalScrollBarEnabled(false);LinearLayout list=Ui.row(this);for(Anime a:rows){LinearLayout item=Ui.column(this);item.setPadding(0,0,Ui.dp(this,10),0);Ui.Card card=new Ui.Card(this,164);card.bind(a);card.setOnClickListener(v->Ui.openDetails(this,a));item.addView(card,Ui.lp(this,136,-2));JSONObject h=App.app().store.progress(a);double next=Math.max(1,Math.floor(h.optDouble("episode",0))+1);String line=a.episodesLine();if(line.isEmpty())line="Серия "+Ui.number(next);TextView playBtn=Ui.text(this,"▶ "+line,10,Ui.PURPLE,true);playBtn.setPadding(Ui.dp(this,8),Ui.dp(this,4),Ui.dp(this,8),Ui.dp(this,4));playBtn.setBackground(Ui.stroke(Ui.CARD,6,this));Ui.press(playBtn);playBtn.setOnClickListener(v->Ui.openPlayer(this,a,h.optString("playerMode","yoru"),next));item.addView(playBtn,Ui.lp(this,-2,-2));list.addView(item);}row.addView(list);col.addView(row,Ui.lp(this,-1,-2));}
    private void focusQueue(LinearLayout col){ArrayList<Anime> rows=YoruBrain.priorities(6);if(rows.isEmpty())return;Ui.space(col,24);section(col,"Главное сейчас","Смотреть",()->{tab=1;render();});LinearLayout host=Ui.column(this);col.addView(host);renderCards(host,rows.subList(0,Math.min(6,rows.size())));}
    private void quickShelves(LinearLayout col){smartShelf(col,"Для вас","forYou","Каталог",()->{tab=1;render();});smartShelf(col,"Короткий марафон","short","Фильтры",()->{filter=new ApiRepository.Filter();filter.type="TV";tab=1;render();});smartShelf(col,"Фильмы на вечер","movies","Каталог",()->{filter=new ApiRepository.Filter();filter.type="MOVIE";tab=1;render();});smartShelf(col,"Скрытые жемчужины","gems","Открыть",()->{tab=1;render();});smartShelf(col,"Сейчас выходит","ongoing","Календарь",()->{tab=4;render();});smartShelf(col,"Классика","classics","Открыть",()->{tab=1;render();});}
    private void smartShelf(LinearLayout col,String title,String kind,String action,Runnable click){ArrayList<Anime> rows=YoruBrain.shelf(kind,8);if(rows.isEmpty())return;Ui.space(col,24);section(col,title,action,click);LinearLayout host=Ui.column(this);col.addView(host);renderCards(host,rows);}
    private void surprisePick(){Anime a=YoruBrain.surprise();if(a==null){Ui.toast(this,"Сначала откройте каталог");return;}Ui.openDetails(this,a);}
    private void watchPlan(LinearLayout col){List<Anime> plan=App.app().store.watchQueue();if(plan.isEmpty())return;Ui.space(col,25);section(col,"План вечера","Очистить",()->{App.app().store.clearWatchQueue();render();});HorizontalScrollView row=new HorizontalScrollView(this);row.setHorizontalScrollBarEnabled(false);LinearLayout list=Ui.row(this);for(Anime a:plan.subList(0,Math.min(10,plan.size()))){LinearLayout item=Ui.column(this);item.setPadding(0,0,Ui.dp(this,10),0);Ui.Card card=new Ui.Card(this,160);card.bind(a);card.setOnClickListener(v->Ui.openDetails(this,a));item.addView(card,Ui.lp(this,132,-2));list.addView(item);}row.addView(list);col.addView(row,Ui.lp(this,-1,-2));}
    private void moodBar(LinearLayout col){Ui.space(col,18);HorizontalScrollView row=new HorizontalScrollView(this);row.setHorizontalScrollBarEnabled(false);LinearLayout chips=Ui.row(this);for(String mood:new String[]{"Уютное","Экшен","Романтика","Короткое"}){TextView chip=Ui.chip(this,mood,false,()->showMood(mood));LinearLayout.LayoutParams p=Ui.lp(this,-2,-2);p.rightMargin=Ui.dp(this,7);chips.addView(chip,p);}row.addView(chips);col.addView(row,Ui.lp(this,-1,-2));}
    private void showMood(String mood){ArrayList<Anime> rows=App.app().store.mood(mood);if(rows.isEmpty()){query=mood;tab=1;render();return;}ScrollView sc=new ScrollView(this);LinearLayout col=Ui.column(this);sc.addView(col);sc.setLayoutParams(new LinearLayout.LayoutParams(-1,Ui.dp(this,430)));for(Anime a:rows.subList(0,Math.min(20,rows.size()))){LinearLayout line=Ui.row(this);line.setPadding(Ui.dp(this,12),Ui.dp(this,10),Ui.dp(this,12),Ui.dp(this,10));line.setBackground(Ui.stroke(Ui.CARD,13,this));line.addView(Ui.text(this,YoruBrain.title(a),13,Ui.TEXT,true),new LinearLayout.LayoutParams(0,-2,1));Ui.Icon icon=new Ui.Icon(this,"play");icon.color=Ui.PURPLE;line.addView(icon,Ui.lp(this,22,22));Ui.press(line);line.setOnClickListener(v->Ui.openDetails(this,a));col.addView(line,Ui.lp(this,-1,-2));Ui.space(col,8);}Ui.custom(this,mood,sc,"Готово",null,null,null,null);}
    private void recommendations(LinearLayout col){JSONArray genres=App.app().store.stats().optJSONArray("genres");if(genres==null||genres.length()==0)return;String g=genres.optString(0,"");if(g.isEmpty())return;ArrayList<Anime> rows=new ArrayList<>();for(Anime a:App.app().api.seed())for(String genre:a.genres)if(genre.equalsIgnoreCase(g)&&YoruBrain.visible(a)){rows.add(a);break;}if(rows.isEmpty())return;Ui.space(col,25);section(col,"Вам может понравиться","Каталог",()->{query=g;tab=1;render();});LinearLayout host=Ui.column(this);col.addView(host);renderCards(host,rows.subList(0,Math.min(8,rows.size())));}
    private void seasonal(LinearLayout col){Ui.space(col,25);section(col,"Сезон сейчас","Календарь",()->{tab=4;render();});LinearLayout host=Ui.column(this);col.addView(host);renderCards(host,App.app().api.seed().subList(0,Math.min(8,App.app().api.seed().size())));ApiRepository.Filter f=new ApiRepository.Filter();f.year=String.valueOf(Calendar.getInstance().get(Calendar.YEAR));f.season=currentSeason();f.status="ongoing";final int gen=generation;uiTask(()->{try{Anime.Page p=App.app().api.catalog(Src.u(129),"",1,f);App.app().main.post(()->{if(gen==generation&&tab==0&&!isFinishing()&&!p.items.isEmpty())renderCards(host,p.items.subList(0,Math.min(8,p.items.size())));});}catch(Exception ignored){}});}
    private String currentSeason(){int m=Calendar.getInstance().get(Calendar.MONTH)+1;if(m<=2||m==12)return "winter";if(m<=5)return "spring";if(m<=8)return "summer";return "fall";}
    private void section(LinearLayout host,String title,String action,Runnable runnable){LinearLayout row=Ui.row(this);row.addView(Ui.text(this,title,19,Ui.TEXT,true),new LinearLayout.LayoutParams(0,-2,1));TextView more=Ui.text(this,action,11,Ui.PURPLE,true);more.setPadding(12,10,0,10);more.setOnClickListener(v->runnable.run());row.addView(more);host.addView(row);Ui.space(host,10);}
    private void renderCards(LinearLayout host,List<Anime> list){if(App.app().store.ready())list=YoruBrain.visible(list);else{LinkedHashMap<String,Anime> map=new LinkedHashMap<>();if(list!=null)for(Anime a:list)if(Anime.valid(a))map.put(a.key(),a);list=new ArrayList<>(map.values());}host.removeAllViews();int cs=ThemeManager.getCardScale(this);int cols=TsuyuMotion.posterSpan(this);int baseH=(TsuyuMotion.windowWidthDp(this)/cols-25)*3/2;baseH=(int)(baseH*(cs/100f));for(int i=0;i<list.size();i+=cols){LinearLayout row=Ui.row(this);row.setGravity(Gravity.TOP);for(int k=0;k<cols;k++){if(i+k<list.size()){Ui.Card c=new Ui.Card(this,baseH);c.bind(list.get(i+k));row.addView(c,new LinearLayout.LayoutParams(0,-2,1));}else row.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));}host.addView(row);}ArrayList<Anime> warm=new ArrayList<>(list.subList(0,Math.min(10,list.size())));if(!warm.isEmpty())App.app().discovery.execute(()->{try{App.app().api.prefetchQuickDetails(warm,warm.size());}catch(Exception ignored){}});}
    private View createCatalogView(){LinearLayout col=Ui.column(this);col.setPadding(Ui.dp(this,15),Ui.dp(this,8),Ui.dp(this,15),0);swipeCatalog=new SwipeRefreshLayout(this);swipeCatalog.setColorSchemeColors(Ui.PURPLE);swipeCatalog.setProgressBackgroundColorSchemeColor(Ui.CARD);swipeCatalog.addView(col,new FrameLayout.LayoutParams(-1,-1));swipeCatalog.setOnRefreshListener(()->silentCatalogRefresh());swipeCatalog.setOnChildScrollUpCallback((parent,child)->grid!=null&&grid.getChildCount()>0&&(grid.getFirstVisiblePosition()>0||grid.getChildAt(0).getTop()<grid.getPaddingTop()));LinearLayout titleRow=Ui.row(this);titleRow.addView(Ui.text(this,"Каталог",24,Ui.TEXT,true),new LinearLayout.LayoutParams(0,-2,1));titleRow.addView(Ui.iconButton(this,"history","История поиска",()->{List<String> hist=App.app().store.searchHistory();if(hist.isEmpty()){Ui.toast(this,"История поиска пуста");showHistory=false;}else{showHistory=!showHistory;}renderSearchPanel();}),Ui.lp(this,36,36));col.addView(titleRow);Ui.space(col,10);LinearLayout searchRow=Ui.row(this);search=new EditText(this);search.setTextColor(Ui.TEXT);search.setHintTextColor(Ui.MUTED);search.setSingleLine();search.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(150)});search.setTextSize(14*App.app().store.fontScale()/100f);search.setTypeface(Ui.typeface(this,false));search.setHint("Найти аниме");search.setText(query);search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);search.setPadding(Ui.dp(this,14),0,Ui.dp(this,14),0);search.setBackground(Ui.stroke(Ui.CARD,13,this));searchRow.addView(search,new LinearLayout.LayoutParams(0,Ui.dp(this,44),1));Ui.gap(searchRow,Ui.iconButton(this,"close","Очистить поиск",()->{query="";if(searchTask!=null)handler.removeCallbacks(searchTask);search.setText("");renderSearchPanel();loadCatalog(true);search.requestFocus();}),40,40,6);Ui.gap(searchRow,Ui.iconButton(this,"filter","Фильтры",this::filters),40,40,6);col.addView(searchRow);searchPanel=Ui.column(this);android.animation.LayoutTransition lt=new android.animation.LayoutTransition();lt.setDuration(160);searchPanel.setLayoutTransition(lt);col.addView(searchPanel);renderSearchPanel();catalogChips(col);Ui.space(col,8);selectedSource="yoru";summary=Ui.text(this,"",11,Ui.MUTED,false);summary.setSingleLine(true);summary.setEllipsize(TextUtils.TruncateAt.END);summary.setPadding(0,Ui.dp(this,4),0,Ui.dp(this,4));col.addView(summary);grid=new GridView(this);int cs=ThemeManager.getCardScale(this);grid.setNumColumns(TsuyuMotion.posterSpan(this));grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);grid.setVerticalSpacing(Ui.dp(this,9));grid.setHorizontalSpacing(Ui.dp(this,5));grid.setClipToPadding(false);grid.setPadding(0,Ui.dp(this,4),0,Ui.dp(this,15));adapter=new CatalogAdapter();grid.setAdapter(adapter);col.addView(grid,new LinearLayout.LayoutParams(-1,0,1));grid.setOnScrollListener(new AbsListView.OnScrollListener(){public void onScrollStateChanged(AbsListView v,int state){}public void onScroll(AbsListView v,int first,int count,int total){if(total>0&&more&&!loading&&first+count>=total-6)loadCatalog(false);}});search.setOnEditorActionListener((v,id,event)->{if(id==EditorInfo.IME_ACTION_SEARCH||(event!=null&&event.getKeyCode()==KeyEvent.KEYCODE_ENTER&&event.getAction()==KeyEvent.ACTION_UP)){submitSearch(true);return true;}return false;});search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int count,int after){}public void onTextChanged(CharSequence s,int st,int before,int count){query=s.toString().trim().replaceAll("\\s+"," ");renderSearchPanel();if(searchTask!=null)handler.removeCallbacks(searchTask);searchTask=()->{loadCatalog(true);};handler.postDelayed(searchTask,query.isEmpty()?50:110);}public void afterTextChanged(Editable e){}});loadCatalog(true);return swipeCatalog;}
    private void catalogChips(LinearLayout col){Ui.space(col,10);HorizontalScrollView row=new HorizontalScrollView(this);row.setHorizontalScrollBarEnabled(false);LinearLayout list=Ui.row(this);addCatalogChip(list,"Все",()->{filter=new ApiRepository.Filter();invalidateScreen(1);loadCatalog(true);});addCatalogChip(list,"Популярные",()->{filter=new ApiRepository.Filter();filter.sort="POPULARITY";invalidateScreen(1);loadCatalog(true);});addCatalogChip(list,"Онгоинги",()->{filter=new ApiRepository.Filter();filter.status="ongoing";filter.sort="POPULARITY";invalidateScreen(1);loadCatalog(true);});addCatalogChip(list,"Завершённые",()->{filter=new ApiRepository.Filter();filter.status="released";filter.sort="POPULARITY";invalidateScreen(1);loadCatalog(true);});addCatalogChip(list,"Анонсы",()->{filter=new ApiRepository.Filter();filter.status="anons";filter.sort="YEAR_DESC";invalidateScreen(1);loadCatalog(true);});addCatalogChip(list,"Фильмы",()->{filter=new ApiRepository.Filter();filter.type="MOVIE";filter.sort="POPULARITY";invalidateScreen(1);loadCatalog(true);});addCatalogChip(list,"2026",()->{filter=new ApiRepository.Filter();filter.year="2026";filter.sort="YEAR_DESC";invalidateScreen(1);loadCatalog(true);});addCatalogChip(list,"2025",()->{filter=new ApiRepository.Filter();filter.year="2025";filter.sort="YEAR_DESC";invalidateScreen(1);loadCatalog(true);});addCatalogChip(list,"Экшен",()->{filter=new ApiRepository.Filter();filter.genre="1";filter.sort="POPULARITY";invalidateScreen(1);loadCatalog(true);});addCatalogChip(list,"Комедия",()->{filter=new ApiRepository.Filter();filter.genre="4";filter.sort="POPULARITY";invalidateScreen(1);loadCatalog(true);});addCatalogChip(list,"Романтика",()->{filter=new ApiRepository.Filter();filter.genre="22";filter.sort="POPULARITY";invalidateScreen(1);loadCatalog(true);});addCatalogChip(list,"Фэнтези",()->{filter=new ApiRepository.Filter();filter.genre="10";filter.sort="POPULARITY";invalidateScreen(1);loadCatalog(true);});addCatalogChip(list,"Этти",()->{filter=new ApiRepository.Filter();filter.genre="9";filter.sort="POPULARITY";invalidateScreen(1);loadCatalog(true);});addCatalogChip(list,"Хентай",()->{filter=new ApiRepository.Filter();filter.genre="12";filter.sort="POPULARITY";invalidateScreen(1);loadCatalog(true);});addCatalogChip(list,"Новинки",()->{filter=new ApiRepository.Filter();filter.sort="YEAR_DESC";invalidateScreen(1);loadCatalog(true);});addCatalogChip(list,"А‑Я",()->{filter=new ApiRepository.Filter();filter.sort="NAME";invalidateScreen(1);loadCatalog(true);});row.addView(list);col.addView(row,Ui.lp(this,-1,-2));}
    private void addCatalogChip(LinearLayout list,String label,Runnable action){TextView chip=Ui.chip(this,label,false,action);LinearLayout.LayoutParams p=Ui.lp(this,-2,-2);p.rightMargin=Ui.dp(this,7);list.addView(chip,p);}
    private void submitSearch(boolean remember){if(searchTask!=null)handler.removeCallbacks(searchTask);query=search==null?query:search.getText().toString().trim().replaceAll("\\s+"," ");if(remember)App.app().store.addSearch(query);renderSearchPanel();loadCatalog(true);InputMethodManager imm=(InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);if(imm!=null&&search!=null)imm.hideSoftInputFromWindow(search.getWindowToken(),0);}
    
    private void renderSearchPanel(){if(searchPanel==null)return;searchPanel.removeAllViews();String q=query==null?"":query.trim();if(q.isEmpty()){if(!showHistory)return;List<String> rows=App.app().store.searchHistory();if(rows.isEmpty())return;Ui.space(searchPanel,6);LinearLayout headRow=Ui.row(this);headRow.setGravity(Gravity.CENTER_VERTICAL);headRow.setPadding(Ui.dp(this,4),0,Ui.dp(this,4),Ui.dp(this,4));TextView headTitle=Ui.text(this,"Недавние",13,Ui.MUTED,true);headRow.addView(headTitle,new LinearLayout.LayoutParams(0,-2,1));TextView clearAll=Ui.text(this,"Очистить",12,Ui.PURPLE,true);clearAll.setPadding(Ui.dp(this,8),Ui.dp(this,4),Ui.dp(this,8),Ui.dp(this,4));clearAll.setOnClickListener(v->{App.app().store.clearSearchHistory();renderSearchPanel();});headRow.addView(clearAll);searchPanel.addView(headRow,Ui.lp(this,-1,-2));int limit=Math.min(10,rows.size());for(int i=0;i<limit;i++){final String val=rows.get(i);LinearLayout itemRow=Ui.row(this);itemRow.setGravity(Gravity.CENTER_VERTICAL);itemRow.setPadding(Ui.dp(this,8),Ui.dp(this,7),Ui.dp(this,8),Ui.dp(this,7));itemRow.setBackground(Ui.shape(0x0aFFFFFF,10,this));Ui.Icon clockIcon=new Ui.Icon(this,"history");clockIcon.color=Ui.MUTED;itemRow.addView(clockIcon,Ui.lp(this,18,18));TextView queryText=Ui.text(this,val,13,Ui.TEXT,false);queryText.setSingleLine(true);queryText.setEllipsize(TextUtils.TruncateAt.END);LinearLayout.LayoutParams qlp=new LinearLayout.LayoutParams(0,-2,1);qlp.leftMargin=Ui.dp(this,12);qlp.rightMargin=Ui.dp(this,8);itemRow.addView(queryText,qlp);FrameLayout delBtn=new FrameLayout(this);Ui.Icon closeIcon=new Ui.Icon(this,"close");closeIcon.color=Ui.MUTED;delBtn.addView(closeIcon,new FrameLayout.LayoutParams(Ui.dp(this,14),Ui.dp(this,14),Gravity.CENTER));delBtn.setOnClickListener(v->{App.app().store.removeSearch(val);renderSearchPanel();});itemRow.addView(delBtn,Ui.lp(this,28,28));itemRow.setOnClickListener(v->{query=val;if(search!=null){search.setText(val);search.setSelection(val.length());}submitSearch(false);});Ui.press(itemRow);searchPanel.addView(itemRow,Ui.lp(this,-1,-2));Ui.space(searchPanel,4);}Ui.space(searchPanel,6);return;}ArrayList<Anime> suggestions=localSuggestions(q);if(suggestions.isEmpty())return;Ui.space(searchPanel,8);HorizontalScrollView wrap=new HorizontalScrollView(this);wrap.setHorizontalScrollBarEnabled(false);LinearLayout list=Ui.row(this);list.setGravity(Gravity.CENTER_VERTICAL);TextView tag=Ui.text(this,"Быстрый выбор:",11,Ui.MUTED,false);tag.setPadding(0,0,Ui.dp(this,6),0);list.addView(tag);for(Anime a:suggestions.subList(0,Math.min(6,suggestions.size()))){final Anime target=a;TextView chip=Ui.chip(this,YoruBrain.title(target),false,()->{App.app().store.addSearch(q);Ui.openDetails(this,target);});LinearLayout.LayoutParams p=Ui.lp(this,-2,-2);p.rightMargin=Ui.dp(this,6);list.addView(chip,p);}wrap.addView(list);searchPanel.addView(wrap,Ui.lp(this,-1,-2));Ui.space(searchPanel,6);}
    private Anime historyAnime(String q){try{ArrayList<Anime> rows=localSuggestions(q);if(rows!=null&&!rows.isEmpty())return rows.get(0);}catch(Exception ignored){}return null;}
    private ArrayList<Anime> localCatalogPreview(String source,ApiRepository.Filter f){ArrayList<Anime> out=new ArrayList<>();for(Anime a:App.app().api.seed())if(Anime.valid(a)&&YoruBrain.visible(a)&&localFilter(a,f))out.add(a);out.sort((a,b)->localCompare(a,b,f));return new ArrayList<>(out.subList(0,Math.min(24,out.size())));}
    private boolean localFilter(Anime a,ApiRepository.Filter f){if(f==null)return true;if(!f.year.isEmpty()&&a.year!=parseInt(f.year))return false;if(!f.type.isEmpty()){String t=(a.type==null?"":a.type).toLowerCase(Locale.ROOT);if(f.type.equals("MOVIE")&&!t.contains("movie")&&!t.contains("фильм"))return false;if(f.type.equals("TV")&&!t.contains("tv")&&!t.contains("тв")&&!t.contains("сериал"))return false;if(f.type.equals("ONA")&&!t.contains("ona"))return false;if(f.type.equals("OVA")&&!t.contains("ova"))return false;if(f.type.equals("SPECIAL")&&!t.contains("спешл")&&!t.contains("special"))return false;}if(!f.status.isEmpty()){String st=a.statusLabel().toLowerCase(Locale.ROOT);if(f.status.equals("ongoing")&&!st.contains("онго"))return false;if(f.status.equals("released")&&!st.contains("закон"))return false;if(f.status.equals("anons")&&!st.contains("анонс"))return false;}if(!f.genre.isEmpty()&&!genreMatch(a,f.genre))return false;return true;}
    private boolean genreMatch(Anime a,String id){if(a==null||a.genres.isEmpty())return false;String g=String.join(" ",a.genres).toLowerCase(Locale.ROOT).replace('ё','е');String[][] table={{"1","экшен","action"},{"2","приключ","adventure"},{"3","машин","cars"},{"4","комед","comedy"},{"5","безумие","dementia"},{"6","демон","demons"},{"7","детектив","mystery"},{"8","драма","drama"},{"9","этти","ecchi"},{"10","фэнт","fantasy"},{"11","игр","game"},{"12","хентай","hentai"},{"13","историч","historical"},{"14","ужас","хоррор","horror"},{"15","детск","kids"},{"16","маги","magic"},{"17","боев","martial"},{"18","меха","mecha"},{"19","музык","music"},{"20","пароди","parody"},{"21","самурай","samurai"},{"22","роман","romance"},{"23","школ","school"},{"24","фантаст","sci-fi","scifi"},{"25","седз","shoujo"},{"26","дзе-ай","дзе ай","shoujo ai"},{"27","сенен","shounen","сенэн"},{"28","нен-ай","нен ай","shounen ai"},{"29","космос","space"},{"30","спорт","sport"},{"31","супер","super"},{"32","вампир","vampire"},{"33","яой","yaoi"},{"34","юри","yuri"},{"35","гарем","harem"},{"36","повсед","слайс","slice"},{"37","сверхъестеств","supernatural"},{"38","военн","military"},{"39","полиц","police"},{"40","психолог","psychological"},{"41","триллер","thriller"},{"42","сэйнэн","сэйнен","seinen"},{"43","дзесей","дзёсей","josei"},{"539","эротик","erotica"},{"541","работ","work"},{"543","гурман","gourmet"}};for(String[] row:table){if(!row[0].equals(id))continue;boolean hit=false;for(int i=1;i<row.length;i++)if(g.contains(row[i])){hit=true;break;}if(!hit)return false;if(id.equals("25")||id.equals("27"))return !g.contains("-ай")&&!g.contains(" ай");return true;}return false;}
    private int localCompare(Anime a,Anime b,ApiRepository.Filter f){if(f!=null&&"NAME".equals(f.sort))return YoruBrain.title(a).compareToIgnoreCase(YoruBrain.title(b));return Integer.compare(localSortScore(b,f),localSortScore(a,f));}
    private int localSortScore(Anime a,ApiRepository.Filter f){String sort=f==null?"":f.sort;if("NAME".equals(sort))return -YoruBrain.title(a).toLowerCase(Locale.ROOT).hashCode();int r=0;if("YEAR_DESC".equals(sort))r+=Math.max(0,a.year)*100;else r+=(int)Math.round(a.score*1000);if(a.ongoing())r+=80;return r;}
    private int parseInt(String v){try{return Integer.parseInt(v);}catch(Exception e){return 0;}}
    private ArrayList<Anime> localSuggestions(String q){LinkedHashMap<String,Anime> found=new LinkedHashMap<>();String needle=q==null?"":q.trim();if(needle.isEmpty())return new ArrayList<>();ArrayList<Anime> pool=new ArrayList<>();pool.addAll(App.app().store.recent());pool.addAll(App.app().store.favorites());for(Anime a:pool){if(!Anime.valid(a)||!YoruBrain.visible(a)||found.containsKey(a.key()))continue;if(SearchEngine.matches(a,needle))found.put(a.key(),a);}ArrayList<Anime> out=new ArrayList<>(found.values());out.sort((a,b)->Integer.compare(SearchEngine.matchScore(b,needle),SearchEngine.matchScore(a,needle)));return new ArrayList<>(out.subList(0,Math.min(10,out.size())));}
    private int searchRank(Anime a,String needle){return SearchEngine.matchScore(a,needle);}
    private void catalogueReplace(){loading=false;loadCatalog(true);}
    private void loadCatalog(boolean reset){if(searchCatalogView!=null&&reset){searchCatalogView.applyQueryAndFilter(query,filter);return;}if(adapter==null||summary==null)return;if(catalogRetry!=null)handler.removeCallbacks(catalogRetry);if(reset&&catalogFuture!=null&&!catalogFuture.isDone()){catalogFuture.cancel(true);loading=false;}if(loading&&!reset)return;String q=query==null?"":query.trim().replaceAll("\\s+"," ");query=q;String source=selectedSource;ApiRepository.Filter f=filter;if(reset){generation++;pageNumber=0;catalog.clear();more=false;if(q.isEmpty()){catalog.addAll(localCatalogPreview(source,filter));}else{ArrayList<Anime> preview=localSuggestions(q);if(!preview.isEmpty())catalog.addAll(preview);}adapter.notifyDataSetChanged();}loading=true;final int gen=generation,requested=pageNumber+1;final String finalQ=q,finalSource=source;final ApiRepository.Filter finalF=f;summary.setOnClickListener(null);summary.setText(reset?(catalog.isEmpty()?(HentaiEngine.isHenta()?"Собираем рабочие источники…":(finalQ.isEmpty()?"Загрузка…":"Поиск «"+finalQ+"»…")):""):"Ещё аниме…");catalogFuture=uiTask(()->{try{if(Thread.currentThread().isInterrupted())return;Anime.Page p=App.app().api.catalog(finalSource,finalQ,requested,finalF);if(Thread.currentThread().isInterrupted())return;App.app().main.post(()->{if(gen!=generation||tab!=1||isFinishing())return;loading=false;lastCatalogAt=System.currentTimeMillis();stopCatalogSwipe();pageNumber=requested;more=p.more||(!p.items.isEmpty()&&requested<500);HashSet<String> ids=new HashSet<>();if(reset)catalog.clear();if(!finalQ.isEmpty()){final String matchQ=finalQ;p.items.sort((a,b)->Integer.compare(SearchEngine.matchScore(b,matchQ),SearchEngine.matchScore(a,matchQ)));}for(Anime a:p.items)if(YoruBrain.visible(a)&&ids.add(a.key()))catalog.add(a);adapter.notifyDataSetChanged();String prefix=p.total>=0?"Найдено: "+p.total+" · ":finalQ.isEmpty()&&App.app().api.countOf(finalSource)>0?"В базе: "+App.app().api.countOf(finalSource)+" · ":"";if(p.note!=null&&!p.note.isEmpty())prefix=p.note+" · "+prefix;summary.setText(prefix+"Показано: "+catalog.size()+(p.more?" · листайте дальше":""));if(catalog.isEmpty())summary.setText(p.note!=null&&!p.note.isEmpty()?p.note:(finalQ.isEmpty()?"Пока пусто Нажмите для повтора":"Ничего не найдено Попробуйте другое название"));});}catch(Exception e){App.app().main.post(()->{if(gen!=generation||tab!=1||isFinishing())return;loading=false;stopCatalogSwipe();more=false;if(catalog.isEmpty()&&finalSource.equals(Src.u(125))&&finalQ.isEmpty())catalog.addAll(App.app().api.seed());adapter.notifyDataSetChanged();if(catalog.isEmpty()){summary.setText("Не удалось подключиться Нажмите для повтора");summary.setOnClickListener(v->loadCatalog(true));}else{summary.setText("Показано: "+catalog.size());summary.setOnClickListener(null);scheduleCatalogRetry();}});}});if(catalogFuture.isCancelled()){loading=false;stopCatalogSwipe();summary.setText("Очередь занята Нажмите для повтора");summary.setOnClickListener(v->loadCatalog(true));}}
    private void stopCatalogSwipe(){try{if(swipeCatalog!=null)swipeCatalog.setRefreshing(false);}catch(Exception ignored){}
    }
    private void scheduleCatalogRetry(){if(catalogRetry!=null)handler.removeCallbacks(catalogRetry);final int gen=generation;catalogRetry=()->{if(gen==generation&&tab==1&&!isFinishing()&&!loading)silentCatalogRefresh();};handler.postDelayed(catalogRetry,60000);}
    private void silentCatalogRefresh(){if(adapter==null||summary==null||loading)return;if(catalogRetry!=null)handler.removeCallbacks(catalogRetry);loading=true;final int gen=generation;final String q=query==null?"":query.trim();final String source=selectedSource;final ApiRepository.Filter f=filter;catalogFuture=uiTask(()->{try{Anime.Page p=App.app().api.catalog(source,q,1,f);if(Thread.currentThread().isInterrupted())return;App.app().main.post(()->{if(gen!=generation||tab!=1||isFinishing())return;loading=false;lastCatalogAt=System.currentTimeMillis();stopCatalogSwipe();pageNumber=1;more=p.more;HashSet<String> ids=new HashSet<>();ArrayList<Anime> fresh=new ArrayList<>();for(Anime a:p.items)if(YoruBrain.visible(a)&&ids.add(a.key()))fresh.add(a);if(!fresh.isEmpty()){catalog.clear();catalog.addAll(fresh);adapter.notifyDataSetChanged();}summary.setOnClickListener(null);summary.setText((p.total>=0?"Найдено: "+p.total+" · ":"")+"Показано: "+catalog.size()+(more?" · листайте дальше":""));});}catch(Exception e){App.app().main.post(()->{if(gen!=generation||tab!=1||isFinishing())return;loading=false;stopCatalogSwipe();scheduleCatalogRetry();});}});}
    private final class CatalogAdapter extends BaseAdapter {public int getCount(){return catalog.size();}public Object getItem(int p){return catalog.get(p);}public long getItemId(int p){return p;}public View getView(int p,View old,android.view.ViewGroup parent){int cs=ThemeManager.getCardScale(A1.this);int cols=TsuyuMotion.posterSpan(A1.this);int baseH=(TsuyuMotion.windowWidthDp(A1.this)/cols-23)*3/2;baseH=(int)(baseH*(cs/100f));boolean isNew=(old==null);Ui.Card card=old instanceof Ui.Card?(Ui.Card)old:new Ui.Card(A1.this,baseH);card.bind(catalog.get(p));if(isNew){card.setAlpha(0.2f);card.setScaleX(0.96f);card.setScaleY(0.96f);card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(220).setInterpolator(new DecelerateInterpolator(1.8f)).start();}return card;}}
    private void filters(){String filterSource=(selectedSource.equals(Src.u(129))||selectedSource.equals("yummy")||selectedSource.equals(Src.u(125)))?selectedSource:Src.u(129);LinearLayout c=Ui.column(this);String[][] genreItems=filterSource.equals(Src.u(129))?shikiGenres():genresFor(filterSource);String[] genreLabels=new String[genreItems.length],genreIds=new String[genreItems.length];for(int gi=0;gi<genreItems.length;gi++){genreIds[gi]=genreItems[gi][0];genreLabels[gi]=genreItems[gi][1];}Ui.PickerField genre=Ui.pickerField(this,c,"Жанр",genreLabels,Math.max(0,Arrays.asList(genreIds).indexOf(filter.genre)),null);ArrayList<String> ys=new ArrayList<>();ys.add("Все годы");for(int y=Calendar.getInstance().get(Calendar.YEAR)+1;y>=1970;y--)ys.add(String.valueOf(y));Ui.PickerField year=Ui.pickerField(this,c,"Год",ys.toArray(new String[0]),filter.year.isEmpty()?0:Math.max(0,ys.indexOf(filter.year)),null);String[] kinds={"Любой формат","ТВ","Фильм","ONA","OVA","Спешл"},values={"","TV","MOVIE","ONA","OVA","SPECIAL"};Ui.PickerField type=Ui.pickerField(this,c,"Формат",kinds,Math.max(0,Arrays.asList(values).indexOf(filter.type)),null);String[] statusLabels={"Любой статус","Выходит","Завершён","Анонс"},statusValues={"","ongoing","released","anons"};Ui.PickerField status=Ui.pickerField(this,c,"Статус",statusLabels,Math.max(0,Arrays.asList(statusValues).indexOf(filter.status)),null);String[] seasonLabels={"Все сезоны","Зима","Весна","Лето","Осень"},seasonValues={"","winter","spring","summer","fall"};Ui.PickerField season=Ui.pickerField(this,c,"Сезон",seasonLabels,Math.max(0,Arrays.asList(seasonValues).indexOf(filter.season)),null);String[] sortLabels={"По рейтингу","Популярные","Сначала новые","По алфавиту"},sortValues={"RATING_DESC","POPULARITY","YEAR_DESC","NAME"};Ui.PickerField sort=Ui.pickerField(this,c,"Порядок",sortLabels,Math.max(0,Arrays.asList(sortValues).indexOf(filter.sort)),null);ScrollView sc=new ScrollView(this);sc.setVerticalScrollBarEnabled(false);sc.addView(c);sc.setLayoutParams(new LinearLayout.LayoutParams(-1,Math.min(getResources().getDisplayMetrics().heightPixels*3/5,Ui.dp(this,460))));Ui.customX(this,"Подберите историю",sc,"Применить",()->{ApiRepository.Filter f=new ApiRepository.Filter();f.genre=genreIds[genre.selected()];f.year=year.selected()==0?"":ys.get(year.selected());f.type=values[type.selected()];f.status=statusValues[status.selected()];f.sort=sortValues[sort.selected()];f.season=seasonValues[season.selected()];filter=f;invalidateScreen(1);loadCatalog(true);},"Сбросить",()->{filter=new ApiRepository.Filter();invalidateScreen(1);loadCatalog(true);});}
    private String[][] shikiGenres(){return ApiRepository.SHIKI_GENRE_ROWS;}
    private String[][] genresFor(String source){return shikiGenres();}
    private String genreIdFor(String name){return ApiRepository.shikiGenreId(name);}
    private void tintSeek(SeekBar s){int acc=TsuyuTheme.accent();s.setProgressTintList(ColorStateList.valueOf(acc));s.setThumbTintList(ColorStateList.valueOf(acc));s.setProgressBackgroundTintList(ColorStateList.valueOf(0xff2c3340));}
    private void libraryHistory(){historyView=true;render();}
    private View createLibraryView(){ScrollView sc=new ScrollView(this);sc.setFillViewport(true);sc.setVerticalScrollBarEnabled(false);LinearLayout col=Ui.column(this);col.setPadding(Ui.dp(this,17),Ui.dp(this,13),Ui.dp(this,17),Ui.dp(this,25));sc.addView(col,new ScrollView.LayoutParams(-1,-2));LinearLayout title=Ui.row(this);title.addView(Ui.text(this,"Моя коллекция",25,Ui.TEXT,true),new LinearLayout.LayoutParams(0,-2,1));title.addView(Ui.iconButton(this,"history","История",this::libraryHistory),Ui.lp(this,38,38));col.addView(title);Ui.space(col,9);col.addView(Ui.text(this,"Ваши планы, сохранённые истории и личные папки",12,Ui.MUTED,false));Ui.space(col,18);HorizontalScrollView h=new HorizontalScrollView(this);libraryChipsContainer=Ui.row(this);h.setHorizontalScrollBarEnabled(false);h.addView(libraryChipsContainer);col.addView(h);Ui.space(col,9);if(!App.app().store.libraryFolders().isEmpty())col.addView(Ui.text(this,"Папки редактируются из карточки тайтла: В коллекцию → Папки / полки",10,Ui.MUTED,false));Ui.space(col,17);libraryCardsHost=Ui.column(this);col.addView(libraryCardsHost);refreshLibraryChips();refreshLibraryCards();return sc;}
    private void refreshLibraryChips(){if(libraryChipsContainer==null)return;libraryChipsContainer.removeAllViews();ArrayList<String> labels=new ArrayList<>(),values=new ArrayList<>();labels.add("Все");values.add("");for(int i=0;i<5;i++){labels.add(SecureStore.BUCKET_LABELS[i]);values.add(SecureStore.BUCKETS[i]);}for(String f:App.app().store.libraryFolders()){labels.add("Папка: "+f);values.add("folder:"+f);}for(int i=0;i<labels.size();i++){String value=values.get(i),label=labels.get(i);TextView t=Ui.button(this,label,bucket.equals(value),()->{bucket=value;refreshLibraryChips();refreshLibraryCards();});LinearLayout.LayoutParams cp=Ui.lp(this,-2,-2);cp.rightMargin=Ui.dp(this,6);libraryChipsContainer.addView(t,cp);}}
    private void refreshLibraryCards(){if(libraryCardsHost==null)return;libraryCardsHost.removeAllViews();List<Anime> rows=YoruBrain.visible(App.app().store.favorites(bucket,""));if(rows.isEmpty()){Ui.space(libraryCardsHost,40);TextView empty=Ui.text(this,"Здесь начнётся ваша коллекция",18,Ui.TEXT,true);empty.setGravity(Gravity.CENTER);libraryCardsHost.addView(empty);Ui.space(libraryCardsHost,12);libraryCardsHost.addView(Ui.button(this,"Найти аниме",true,()->{tab=1;render();}));}else{renderCards(libraryCardsHost,rows);}}
    private View createHistoryView(){ScrollView sc=new ScrollView(this);sc.setFillViewport(true);sc.setVerticalScrollBarEnabled(false);LinearLayout col=Ui.column(this);col.setPadding(Ui.dp(this,17),Ui.dp(this,13),Ui.dp(this,17),Ui.dp(this,25));sc.addView(col,new ScrollView.LayoutParams(-1,-2));LinearLayout title=Ui.row(this);title.addView(Ui.text(this,"История",25,Ui.TEXT,true),new LinearLayout.LayoutParams(0,-2,1));title.addView(Ui.iconButton(this,"grid","Коллекция",()->{historyView=false;render();}),Ui.lp(this,38,38));col.addView(title);Ui.space(col,9);col.addView(Ui.text(this,"Продолжайте с сохранённого места",12,Ui.MUTED,false));Ui.space(col,18);historyCardsHost=Ui.column(this);col.addView(historyCardsHost);refreshHistoryView();return sc;}
    private void refreshHistoryView(){if(historyCardsHost==null)return;historyCardsHost.removeAllViews();List<Anime> rows=YoruBrain.visible(App.app().store.recent());if(rows.isEmpty()){Ui.space(historyCardsHost,40);TextView empty=Ui.text(this,"Пока нет просмотров",18,Ui.TEXT,true);empty.setGravity(Gravity.CENTER);historyCardsHost.addView(empty);Ui.space(historyCardsHost,12);historyCardsHost.addView(Ui.button(this,"Найти аниме",true,()->{tab=1;render();}));}else{for(Anime a:rows){JSONObject progress=App.app().store.progress(a);LinearLayout line=Ui.row(this);line.setPadding(Ui.dp(this,13),Ui.dp(this,13),Ui.dp(this,13),Ui.dp(this,13));line.setBackground(Ui.stroke(Ui.CARD,13,this));ImageView image=new ImageView(this);image.setScaleType(ImageView.ScaleType.CENTER_CROP);line.addView(image,Ui.lp(this,48,68));App.app().images.load(image,a);LinearLayout txt=Ui.column(this);txt.setPadding(Ui.dp(this,13),0,Ui.dp(this,8),0);txt.addView(Ui.text(this,YoruBrain.title(a),13,Ui.TEXT,true));Ui.space(txt,8);txt.addView(Ui.text(this,"Серия "+(int)progress.optDouble("episode",1)+" · "+Ui.time(progress.optInt("time")),11,Ui.MUTED,false));line.addView(txt,new LinearLayout.LayoutParams(0,-2,1));TextView playCont=Ui.chip(this,"Продолжить",true,()->{Ui.openPlayer(this,a,progress.optString("playerMode","auto"),progress.optDouble("episode",1));});line.addView(playCont,Ui.lp(this,-2,-2));line.setOnClickListener(v->Ui.openDetails(this,a));historyCardsHost.addView(line);Ui.space(historyCardsHost,10);}}}
    private void playbackSettings(){LinearLayout col=Ui.column(this);String currentVoice=App.app().store.voicePreference();int voiceIndex=0;for(int i=0;i<ApiRepository.VOICE_PREF_VALUES.length;i++)if(ApiRepository.voiceKey(ApiRepository.VOICE_PREF_VALUES[i]).equals(ApiRepository.voiceKey(currentVoice)))voiceIndex=i;Ui.PickerField voice=Ui.pickerField(this,col,"Озвучка по умолчанию",ApiRepository.VOICE_PREF_NAMES,voiceIndex,null);MaterialSwitch onlyVoice=Ui.switchRow(this,col,"Только выбранная озвучка","Скрывать остальные студии в списке",App.app().store.onlyPreferredVoice());Ui.space(col,6);Ui.PickerField quality=Ui.pickerField(this,col,"Качество видео",QualityPlus.LABELS,QualityPlus.index(App.app().store.quality()),null);MaterialSwitch next=Ui.switchRow(this,col,"Автопереход серий","Включать следующую серию автоматически",App.app().store.autoNext());Ui.custom(this,"Просмотр",col,"Сохранить",()->{String selectedVoice=ApiRepository.VOICE_PREF_VALUES[voice.selected()];App.app().store.voicePreference(selectedVoice);if(!selectedVoice.isEmpty())App.app().store.rememberVoice(selectedVoice);App.app().store.onlyPreferredVoice(onlyVoice.isChecked()&&!selectedVoice.isEmpty());App.app().store.settings(QualityPlus.values()[quality.selected()],next.isChecked());Ui.toast(this,"Настройки сохранены");},"Сбросить",()->{App.app().store.voicePreference("");App.app().store.onlyPreferredVoice(false);App.app().store.settings(720,true);Ui.toast(this,"Настройки сброшены");render();},"Отмена");}
    private void settings(){String[] choices={"Просмотр","Внешний вид","О проекте"};Ui.choices(this,"Tsuyu",choices,i->{switch(i){case 0:playbackSettings();break;case 1:appearanceSettings();break;default:aboutDialog();break;}});}
    private void profileAction(String action){if(action.equals("playback")){playbackSettings();return;}if(action.equals("appearance")){appearanceSettings();return;}if(action.equals("queue")){FeaturePanels.queue(this);return;}if(action.equals("smart")){FeaturePanels.smart(this);return;}if(action.equals("insights")){FeaturePanels.stats(this);return;}aboutDialog();}

    private ApiRepository.Filter ongoingsFilter(){ApiRepository.Filter f=new ApiRepository.Filter();f.status="ongoing";f.sort="POPULARITY";return f;}
    private ApiRepository.Filter masterpiecesFilter(){ApiRepository.Filter f=new ApiRepository.Filter();f.status="released";f.sort="RATING_DESC";return f;}
    private ApiRepository.Filter moviesFilter(){ApiRepository.Filter f=new ApiRepository.Filter();f.type="MOVIE";f.sort="RATING_DESC";return f;}
    private void shikiShelf(LinearLayout col,String title,String subtitle,ApiRepository.Filter f){
        Ui.space(col,24);
        section(col,title,"Каталог",()->{filter=f;tab=1;render();loadCatalog(true);});
        if(subtitle!=null&&!subtitle.isEmpty()){col.addView(Ui.text(this,subtitle,11,Ui.MUTED,false));Ui.space(col,10);}
        HorizontalScrollView scroll=new HorizontalScrollView(this);scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout list=Ui.row(this);scroll.addView(list);col.addView(scroll,Ui.lp(this,-1,-2));
        uiTask(()->{
            try{
                Anime.Page page=App.app().api.catalog(Src.u(129),"",1,f);
                ArrayList<Anime> items=new ArrayList<>();
                for(Anime a:page.items)if(Anime.valid(a)&&YoruBrain.visible(a)){items.add(a);if(items.size()>=12)break;}
                App.app().main.post(()->{
                    if(isFinishing()||tab!=0)return;
                    for(Anime a:items){
                        LinearLayout item=Ui.column(this);item.setPadding(0,0,Ui.dp(this,10),0);
                        Ui.Card card=new Ui.Card(this,164);card.bind(a);card.setOnClickListener(v->Ui.openDetails(this,a));
                        item.addView(card,Ui.lp(this,132,-2));
                        list.addView(item);
                    }
                });
            }catch(Throwable ignored){}
        });
    }

    private void installApk(File apkFile) {
        try {
            Uri contentUri = androidx.core.content.FileProvider.getUriForFile(this, getPackageName() + ".files", apkFile);
            Intent install = new Intent(Intent.ACTION_VIEW);
            install.setDataAndType(contentUri, "application/vnd.android.package-archive");
            install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(install);
        } catch (Throwable t) {
            Ui.toast(this, "Не удалось запустить установку APK: " + t.getMessage());
        }
    }

    private boolean forcedUpdateActive=false;
    private Dialog forcedUpdateDialog=null;

    private void showForcedUpdateDialog(FirebaseService.UpdateInfo info){
        runOnUiThread(()->{
            if(!Ui.isAlive(this)||(forcedUpdateDialog!=null&&forcedUpdateDialog.isShowing()))return;
            forcedUpdateActive=true;
            Dialog d=new Dialog(this,R.style.TsuyuDialog);
            forcedUpdateDialog=d;
            d.requestWindowFeature(Window.FEATURE_NO_TITLE);
            d.setCancelable(false);
            d.setCanceledOnTouchOutside(false);
            DialogTsuyuBinding db=DialogTsuyuBinding.inflate(getLayoutInflater());
            db.dlgCard.setCardBackgroundColor(0xff12161e);
            db.dlgCard.setStrokeColor(Ui.LINE);
            db.dlgCard.setRadius(Ui.dp(this,TsuyuTheme.radius(this,24f)));
            db.dlgTitle.setText("Обновление "+info.version);
            db.dlgTitle.setTypeface(Ui.typeface(this,true));
            db.dlgSubtitle.setText("Обязательное обновление Tsuyu");
            db.dlgSubtitle.setTextColor(TsuyuTheme.accentLink(TsuyuTheme.accent()));
            db.dlgSubtitle.setVisibility(View.VISIBLE);
            String desc=info.description!=null&&!info.description.isEmpty()?info.description:"Для продолжения использования Tsuyu необходимо установить свежую версию приложения.";
            TextView tvMsg=Ui.text(this,desc,13,Ui.MUTED,false);
            tvMsg.setLineSpacing(0f,1.2f);
            db.dlgBody.setVisibility(View.VISIBLE);
            db.dlgBody.addView(tvMsg,new FrameLayout.LayoutParams(-1,-2));
            TextView updateBtn=Ui.button(this,"Обновить",true,()->{
                if(info.hasBase64){
                    Ui.Progress dlProgress=Ui.progress(A1.this,"Загружаем…",false,null);
                    FirebaseService.get(A1.this).downloadApkFile(new FirebaseService.Callback<File>(){
                        @Override public void onSuccess(File file){
                            dlProgress.dismiss();
                            installApk(file);
                        }
                        @Override public void onError(String error){
                            dlProgress.dismiss();
                            Ui.toast(A1.this,"Ошибка загрузки: "+error);
                            if(info.url!=null&&!info.url.isEmpty()){
                                try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(info.url)));}catch(Throwable ignored){}
                            }
                        }
                    });
                }else if(info.url!=null&&!info.url.isEmpty()){
                    try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(info.url)));}catch(Throwable t){Ui.toast(A1.this,"Не удалось открыть ссылку");}
                }
            });
            db.dlgActions.setVisibility(View.VISIBLE);
            db.dlgActions.addView(updateBtn,new LinearLayout.LayoutParams(-1,-2));
            TsuyuTheme.applyCustomFont(db.getRoot());
            d.setContentView(db.getRoot());
            Ui.configureDialogWindow(this,d,false,400);
            d.setOnKeyListener((dialog,keyCode,event)->{
                if(keyCode==KeyEvent.KEYCODE_BACK){
                    Ui.toast(A1.this,"Для продолжения необходимо обновить Tsuyu");
                    return true;
                }
                return false;
            });
            try{d.show();}catch(Throwable ignored){}
        });
    }

    private void showOptionalUpdateDialog(FirebaseService.UpdateInfo info){
        String desc=info.description!=null&&!info.description.isEmpty()?info.description:("Доступна новая версия Tsuyu "+info.version);
        Ui.confirm(A1.this,"Доступно обновление "+info.version,desc,"Установить обновление",()->{
            if(info.hasBase64){
                Ui.Progress dlProgress=Ui.progress(A1.this,"Загружаем…",false,null);
                FirebaseService.get(A1.this).downloadApkFile(new FirebaseService.Callback<File>(){
                    @Override public void onSuccess(File file){
                        dlProgress.dismiss();
                        installApk(file);
                    }
                    @Override public void onError(String error){
                        dlProgress.dismiss();
                        Ui.toast(A1.this,"Ошибка загрузки: "+error);
                        if(info.url!=null&&!info.url.isEmpty()){
                            try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(info.url)));}catch(Throwable ignored){}
                        }
                    }
                });
            }else if(info.url!=null&&!info.url.isEmpty()){
                try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(info.url)));}catch(Throwable t){Ui.toast(A1.this,"Не удалось открыть ссылку");}
            }
        },"Позже");
    }

    private void checkAppUpdate(){
        Ui.Progress p=Ui.progress(this,"Проверяем обновления…",false,null);
        FirebaseService.get(this).checkUpdate(new FirebaseService.Callback<FirebaseService.UpdateInfo>(){
            @Override public void onSuccess(FirebaseService.UpdateInfo info){
                p.dismiss();
                if(info!=null&&info.versionCode>BuildConfig.VERSION_CODE){
                    if(info.forced){
                        showForcedUpdateDialog(info);
                    }else{
                        showOptionalUpdateDialog(info);
                    }
                }else{
                    if(forcedUpdateDialog!=null&&forcedUpdateDialog.isShowing()){
                        forcedUpdateDialog.dismiss();
                        forcedUpdateActive=false;
                    }
                    Ui.toast(A1.this,"У вас установлена самая актуальная версия Tsuyu ("+BuildConfig.VERSION_NAME+")");
                }
            }
            @Override public void onError(String error){
                p.dismiss();
                Ui.toast(A1.this,"Не удалось проверить обновления: "+error);
            }
        });
    }

    private void appearanceSettings(){
        if(!Ui.isAlive(this))return;
        ScrollView sc=new ScrollView(this);sc.setFillViewport(true);sc.setVerticalScrollBarEnabled(false);
        LinearLayout col=Ui.column(this);col.setPadding(Ui.dp(this,4),0,Ui.dp(this,4),0);
        final java.util.concurrent.atomic.AtomicReference<Dialog> dlgRef=new java.util.concurrent.atomic.AtomicReference<>();

        boolean hasWp=ThemeManager.hasCustomWallpaper(this);
        LinearLayout wpCard=Ui.column(this);wpCard.setPadding(Ui.dp(this,14),Ui.dp(this,14),Ui.dp(this,14),Ui.dp(this,14));
        wpCard.setBackground(Ui.stroke(Ui.CARD,16,this));
        wpCard.addView(Ui.text(this,"Обои приложения",15,Ui.TEXT,true));
        Ui.space(wpCard,6);
        TextView wpSub=Ui.text(this,hasWp?"Свои обои активны · интерфейс полупрозрачный":"По умолчанию: глубокий тёмный фон Tsuyu",11,Ui.MUTED,false);
        wpCard.addView(wpSub);
        Ui.space(wpCard,12);
        LinearLayout wpActions=Ui.row(this);
        wpActions.addView(Ui.button(this,hasWp?"Изменить обои":"Выбрать фото / обои",hasWp,()->ThemeManager.openWallpaperPicker(this)),new LinearLayout.LayoutParams(0,-2,1));
        if(hasWp){
            LinearLayout.LayoutParams ep=Ui.lp(this,0,-2);ep.weight=1;ep.leftMargin=Ui.dp(this,8);
            wpActions.addView(Ui.button(this,"Редактировать",false,()->ThemeManager.openCurrentWallpaperCropper(this)),ep);
            LinearLayout.LayoutParams rp=Ui.lp(this,0,-2);rp.weight=1;rp.leftMargin=Ui.dp(this,8);
            wpActions.addView(Ui.button(this,"Сбросить",false,()->{
                ThemeManager.clearWallpaper(this);
                ThemeManager.invalidateWallpaperCache();
                applyThemeLive(false);
                Ui.toast(this,"Обои сброшены на стандартные");
                Ui.safeDismiss(dlgRef.get());
                handler.post(this::appearanceSettings);
            }),rp);
        }
        wpCard.addView(wpActions,Ui.lp(this,-1,-2));
        if(hasWp){
            Ui.space(wpCard,12);
            TextView transVal=Ui.text(this,"Прозрачность интерфейса: "+ThemeManager.getTransparency(this)+"%",11,Ui.MUTED,true);
            wpCard.addView(transVal);
            SeekBar transBar=new SeekBar(this);transBar.setMax(75);transBar.setProgress(ThemeManager.getTransparency(this)-15);tintSeek(transBar);
            wpCard.addView(transBar,Ui.lp(this,-1,38));
            transBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                public void onProgressChanged(SeekBar b,int p,boolean f){int val=15+p;transVal.setText("Прозрачность интерфейса: "+val+"%");ThemeManager.setTransparency(A1.this,val);}
                public void onStartTrackingTouch(SeekBar b){}
                public void onStopTrackingTouch(SeekBar b){applyThemeLive(false);}
            });
            TextView blurVal=Ui.text(this,"Размытие фона (Блюр): "+ThemeManager.getBlur(this)+"%",11,Ui.MUTED,true);
            wpCard.addView(blurVal);
            SeekBar blurBar=new SeekBar(this);blurBar.setMax(100);blurBar.setProgress(ThemeManager.getBlur(this));tintSeek(blurBar);
            wpCard.addView(blurBar,Ui.lp(this,-1,38));
            final int[] blurGen={0};
            blurBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                public void onProgressChanged(SeekBar b,int p,boolean f){blurVal.setText("Размытие фона (Блюр): "+p+"%");}
                public void onStartTrackingTouch(SeekBar b){}
                public void onStopTrackingTouch(SeekBar b){
                    final int val=b.getProgress();
                    final int myGen=++blurGen[0];
                    ThemeManager.setBlur(A1.this,val);
                    blurVal.setText("Размытие фона (Блюр): "+val+"% · обработка…");
                    App.app().io.execute(()->{
                        try{
                            if(val<=0){
                                File bf=ThemeManager.wallpaperBlurFile(A1.this);
                                if(bf.exists())bf.delete();
                            }else{
                                Bitmap orig=ThemeManager.getWallpaperBitmap(A1.this,false);
                                if(orig!=null&&orig.getWidth()>0&&orig.getHeight()>0){
                                    int bw=Math.min(720,orig.getWidth());
                                    int bh=Math.max(1,(int)((float)orig.getHeight()*bw/orig.getWidth()));
                                    Bitmap down=Bitmap.createScaledBitmap(orig,bw,bh,true);
                                    Bitmap blurred=ThemeManager.stackBlur(down,Math.max(1,val/4),true);
                                    try(java.io.FileOutputStream fos=new java.io.FileOutputStream(ThemeManager.wallpaperBlurFile(A1.this))){
                                        blurred.compress(Bitmap.CompressFormat.JPEG,86,fos);
                                    }
                                    if(blurred!=down&&!blurred.isRecycled())blurred.recycle();
                                    if(down!=orig&&!down.isRecycled())down.recycle();
                                }
                            }
                            ThemeManager.invalidateWallpaperCache();
                        }catch(Throwable ignored){}
                        App.app().main.post(()->{
                            if(myGen!=blurGen[0]||!Ui.isAlive(A1.this))return;
                            blurVal.setText("Размытие фона (Блюр): "+val+"%");
                            applyThemeLive(false);
                        });
                    });
                }
            });
        }
        col.addView(wpCard,Ui.lp(this,-1,-2));
        Ui.space(col,14);

        LinearLayout colorCard=Ui.column(this);
        colorCard.setPadding(Ui.dp(this,14),Ui.dp(this,14),Ui.dp(this,14),Ui.dp(this,14));
        colorCard.setBackground(Ui.stroke(Ui.CARD,16,this));
        colorCard.addView(Ui.text(this,"Акцентный цвет иконок и элементов",15,Ui.TEXT,true));
        Ui.space(colorCard,6);
        colorCard.addView(Ui.text(this,"Цвет активных иконок, переключателей и кнопок",11,Ui.MUTED,false));
        Ui.space(colorCard,12);
        HorizontalScrollView cs=new HorizontalScrollView(this);cs.setHorizontalScrollBarEnabled(false);
        LinearLayout crow=Ui.row(this);
        final int[] curAccent={ThemeManager.getAccent(this)};
        final TextView[] marks=new TextView[ThemeManager.ACCENT_COLORS.length];
        for(int i=0;i<ThemeManager.ACCENT_COLORS.length;i++){
            final int color=ThemeManager.ACCENT_COLORS[i];
            final int idx=i;
            FrameLayout sw=new FrameLayout(this);
            sw.setBackground(Ui.shape(color,999,this));
            TextView mark=Ui.text(this,"✓",13,TsuyuTheme.onAccent(color),true);
            mark.setGravity(Gravity.CENTER);
            mark.setVisibility(color==curAccent[0]?View.VISIBLE:View.INVISIBLE);
            sw.addView(mark,new FrameLayout.LayoutParams(-1,-1));
            marks[idx]=mark;
            Ui.press(sw);
            sw.setOnClickListener(v->{
                if(curAccent[0]==color)return;
                curAccent[0]=color;
                for(int j=0;j<marks.length;j++){
                    marks[j].setVisibility(ThemeManager.ACCENT_COLORS[j]==color?View.VISIBLE:View.INVISIBLE);
                }
                ThemeManager.setAccent(this,color);
                applyThemeLive(true);
                Ui.toast(this,"Акцентный цвет обновлён");
            });
            LinearLayout.LayoutParams sp=Ui.lp(this,36,36);sp.rightMargin=Ui.dp(this,10);
            crow.addView(sw,sp);
        }
        cs.addView(crow);
        colorCard.addView(cs,Ui.lp(this,-1,-2));
        col.addView(colorCard,Ui.lp(this,-1,-2));
        Ui.space(col,14);

        LinearLayout gridCard=Ui.column(this);
        gridCard.setPadding(Ui.dp(this,14),Ui.dp(this,14),Ui.dp(this,14),Ui.dp(this,14));
        gridCard.setBackground(Ui.stroke(Ui.CARD,16,this));
        LinearLayout gridHeader=Ui.row(this);
        gridHeader.addView(Ui.text(this,"Размер карточек (Сетка аниме)",15,Ui.TEXT,true),new LinearLayout.LayoutParams(0,-2,1));
        gridCard.addView(gridHeader);
        Ui.space(gridCard,6);
        gridCard.addView(Ui.text(this,"Количество колонок и масштаб постеров в каталоге",11,Ui.MUTED,false));
        Ui.space(gridCard,10);
        int curCardScale=ThemeManager.getCardScale(this);
        LinearLayout cardValRow=Ui.row(this);
        TextView cardVal=Ui.text(this,"Масштаб карточек: "+curCardScale+"%",12,Ui.MUTED,true);
        cardValRow.addView(cardVal,new LinearLayout.LayoutParams(0,-2,1));
        SeekBar cardBar=new SeekBar(this);cardBar.setMax(60);cardBar.setProgress(Math.max(0,Math.min(60,curCardScale-70)));tintSeek(cardBar);
        View resetCard=Ui.iconButton(this,"refresh","Сбросить масштаб карточек",()->{
            ThemeManager.setCardScale(A1.this,100);
            cardBar.setProgress(30);
            cardVal.setText("Масштаб карточек: 100%");
            if(adapter!=null)adapter.notifyDataSetChanged();
            render();
            Ui.toast(this,"Масштаб карточек сброшен на 100%");
        });
        cardValRow.addView(resetCard,Ui.lp(this,30,30));
        gridCard.addView(cardValRow,Ui.lp(this,-1,-2));
        gridCard.addView(cardBar,Ui.lp(this,-1,38));
        cardBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar b,int p,boolean f){
                int val=70+p;
                cardVal.setText("Масштаб карточек: "+val+"%");
                ThemeManager.setCardScale(A1.this,val);
                if(adapter!=null)adapter.notifyDataSetChanged();
            }
            public void onStartTrackingTouch(SeekBar b){}
            public void onStopTrackingTouch(SeekBar b){render();}
        });
        col.addView(gridCard,Ui.lp(this,-1,-2));
        Ui.space(col,14);

        LinearLayout iconCard=Ui.column(this);
        iconCard.setPadding(Ui.dp(this,14),Ui.dp(this,14),Ui.dp(this,14),Ui.dp(this,14));
        iconCard.setBackground(Ui.stroke(Ui.CARD,16,this));
        LinearLayout iconHeader=Ui.row(this);
        iconHeader.addView(Ui.text(this,"Размер иконок интерфейса",15,Ui.TEXT,true),new LinearLayout.LayoutParams(0,-2,1));
        iconCard.addView(iconHeader);
        Ui.space(iconCard,6);
        iconCard.addView(Ui.text(this,"Масштабирование системных и навигационных иконок",11,Ui.MUTED,false));
        Ui.space(iconCard,10);
        int curIconScale=ThemeManager.getIconScale(this);
        LinearLayout iconValRow=Ui.row(this);
        TextView iconVal=Ui.text(this,"Масштаб иконок: "+curIconScale+"%",12,Ui.MUTED,true);
        iconValRow.addView(iconVal,new LinearLayout.LayoutParams(0,-2,1));
        SeekBar iconBar=new SeekBar(this);iconBar.setMax(60);iconBar.setProgress(Math.max(0,Math.min(60,curIconScale-75)));tintSeek(iconBar);
        View resetIcon=Ui.iconButton(this,"refresh","Сбросить масштаб иконок",()->{
            ThemeManager.setIconScale(A1.this,100);
            iconBar.setProgress(25);
            iconVal.setText("Масштаб иконок: 100%");
            navigation();
            render();
            Ui.toast(this,"Масштаб иконок сброшен на 100%");
        });
        iconValRow.addView(resetIcon,Ui.lp(this,30,30));
        iconCard.addView(iconValRow,Ui.lp(this,-1,-2));
        iconCard.addView(iconBar,Ui.lp(this,-1,38));
        iconBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar b,int p,boolean f){
                int val=75+p;
                iconVal.setText("Масштаб иконок: "+val+"%");
                ThemeManager.setIconScale(A1.this,val);
                navigation();
            }
            public void onStartTrackingTouch(SeekBar b){}
            public void onStopTrackingTouch(SeekBar b){navigation();render();}
        });
        col.addView(iconCard,Ui.lp(this,-1,-2));
        Ui.space(col,14);

        LinearLayout fontCard=Ui.column(this);
        fontCard.setPadding(Ui.dp(this,14),Ui.dp(this,14),Ui.dp(this,14),Ui.dp(this,14));
        fontCard.setBackground(Ui.stroke(Ui.CARD,16,this));
        fontCard.addView(Ui.text(this,"Шрифт и текст",15,Ui.TEXT,true));
        Ui.space(fontCard,6);
        TextView preview=Ui.text(this,"Так будет выглядеть текст в Tsuyu",14,Ui.TEXT,true);
        preview.setPadding(Ui.dp(this,10),Ui.dp(this,10),Ui.dp(this,10),Ui.dp(this,10));
        preview.setBackground(Ui.stroke(Ui.SURFACE,12,this));
        fontCard.addView(preview,Ui.lp(this,-1,-2));
        Ui.space(fontCard,10);
        TextView size=Ui.text(this,"Размер текста: "+App.app().store.fontScale()+"%",12,Ui.MUTED,true);
        fontCard.addView(size);
        SeekBar bar=new SeekBar(this);bar.setMax(45);bar.setProgress(App.app().store.fontScale()-85);tintSeek(bar);
        fontCard.addView(bar,Ui.lp(this,-1,40));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar b,int p,boolean f){int value=85+p;size.setText("Размер текста: "+value+"%");preview.setTextSize(14*value/100f);}
            public void onStartTrackingTouch(SeekBar b){}
            public void onStopTrackingTouch(SeekBar b){App.app().store.appearance(85+b.getProgress(),App.app().store.customFont(),App.app().store.fontName());render();}
        });
        MaterialSwitch custom=Ui.switchRow(this,fontCard,"Использовать свой .ttf / .otf",null,App.app().store.customFont());
        custom.setOnCheckedChangeListener((v,isChecked)->{App.app().store.appearance(App.app().store.fontScale(),isChecked,App.app().store.fontName());render();});
        TextView current=Ui.text(this,"Текущий шрифт: "+App.app().store.fontName(),11,Ui.MUTED,false);
        fontCard.addView(current);
        Ui.space(fontCard,10);
        fontCard.addView(Ui.button(this,"Выбрать файл шрифта",false,()->{
            Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT);pick.addCategory(Intent.CATEGORY_OPENABLE);pick.setType("*/*");
            pick.putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"font/ttf","font/otf","application/x-font-ttf","application/x-font-otf","application/octet-stream"});
            startActivityForResult(pick,103);
        }));
        col.addView(fontCard,Ui.lp(this,-1,-2));
        Ui.space(col,14);

        LinearLayout themeCard=Ui.column(this);
        themeCard.setPadding(Ui.dp(this,14),Ui.dp(this,14),Ui.dp(this,14),Ui.dp(this,14));
        themeCard.setBackground(Ui.stroke(Ui.CARD,16,this));
        themeCard.addView(Ui.text(this,"Темы Tsuyu (.tsuyu)",15,Ui.TEXT,true));
        Ui.space(themeCard,6);
        themeCard.addView(Ui.text(this,"Создавайте свои темы, делитесь ими и импортируйте готовые темы одним нажатием",11,Ui.MUTED,false));
        Ui.space(themeCard,12);
        LinearLayout themeRow=Ui.row(this);
        themeRow.addView(Ui.button(this,"Поделиться темой",true,()->ThemeManager.exportTheme(this)),new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout.LayoutParams tp=Ui.lp(this,0,-2);tp.weight=1;tp.leftMargin=Ui.dp(this,8);
        themeRow.addView(Ui.button(this,"Импортировать",false,()->{
            Intent pick=new Intent(Intent.ACTION_GET_CONTENT);pick.setType("*/*");pick.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(Intent.createChooser(pick,"Выберите файл .tsuyu"),105);
        }),tp);
        themeCard.addView(themeRow,Ui.lp(this,-1,-2));
        col.addView(themeCard,Ui.lp(this,-1,-2));

        sc.addView(col,new ScrollView.LayoutParams(-1,-2));
        sc.setLayoutParams(new LinearLayout.LayoutParams(-1,Math.min(getResources().getDisplayMetrics().heightPixels*3/4,Ui.dp(this,540))));

        dlgRef.set(Ui.custom(this,"Внешний вид",sc,"Готово",()->applyThemeLive(true),null,null,null));
    }
    private void aboutDialog(){Ui.message(this,"Tsuyu "+BuildConfig.VERSION_NAME,"Моя цель — сделать удобное приложение для просмотра аниме. Если нашли баги, пишите в личные сообщения @AsuMeo\n\nСоздатель: Линэ","Приятного просмотра",null);}
    private void openTikTok(){try{startActivity(new Intent(this,A5.class));TsuyuMotion.applyEnterTransition(this);}catch(Exception e){Ui.toast(this,"Не удалось открыть клипы");}}
    private void openArts(){try{startActivity(new Intent(this,A6.class));TsuyuMotion.applyEnterTransition(this);}catch(Exception e){Ui.toast(this,"Не удалось открыть арты");}}
    public void applyThemeLive(boolean rebuildStyle){
        if(!Ui.isAlive(this))return;
        Ui.refreshTheme(this);
        if(vb!=null)TsuyuMotion.applySurfaceTheme(this,vb.mainWallpaper,vb.mainWallpaperTint,vb.mainShell);
        if(navCtrl!=null){navCtrl.syncMode(this);navCtrl.update(activeNavIndex(),TsuyuTheme.unreadAlertsCount()>0);}
        updateHeader();
        if(profileScreenView!=null)profileScreenView.applyTheme();
        if(rebuildStyle){
            if(homeFeedView!=null)homeFeedView.refreshVisibleMeta();
            if(searchCatalogView!=null)searchCatalogView.refreshLayout();
            if(subscriptionsView!=null)subscriptionsView.refresh();
            int[] drop={2,3,4,6};
            for(int idx:drop){
                boolean keepVisible=(!profileView&&!historyView&&tab==idx);
                if(!keepVisible&&tabViews[idx]!=null){
                    if(content!=null)content.removeView(tabViews[idx]);
                    tabViews[idx]=null;
                    if(idx==4)calendarScreen=null;
                    if(idx==6)profileHubView=null;
                }
            }
            if(!historyView&&historyScreenView!=null){
                if(content!=null)content.removeView(historyScreenView);
                historyScreenView=null;
            }
            if(tab==6&&!profileView&&!historyView&&profileHubView!=null){
                try{profileHubView.refresh();}catch(Throwable ignored){}
            }
        }
        if(vb!=null)TsuyuTheme.applyCustomFont(vb.getRoot());
    }
    private void openTelegram(){try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(Src.u(80))));}catch(Exception e){Ui.toast(this,"Не удалось открыть Телеграм");}}
    private String fileName(Uri uri){String name=uri==null?"":uri.getLastPathSegment();if(name==null||name.trim().isEmpty())return "Свой шрифт";int cut=Math.max(name.lastIndexOf('/'),name.lastIndexOf(':'));if(cut>=0&&cut+1<name.length())name=name.substring(cut+1);return name.length()>48?name.substring(name.length()-48):name;}
    private void importFont(Uri uri){Ui.Progress wait=Ui.progress(this,"Импортируем шрифт…",false,null);App.app().io.execute(()->{try{File outFile=new File(getFilesDir(),"yoru-custom-font.ttf");try(InputStream in=getContentResolver().openInputStream(uri);OutputStream out=new FileOutputStream(outFile)){if(in==null)throw new IOException();byte[] b=new byte[8192];int n;long total=0;while((n=in.read(b))!=-1){total+=n;if(total>8*1024*1024)throw new IOException();out.write(b,0,n);}}App.app().store.appearance(App.app().store.fontScale(),true,fileName(uri));App.app().main.post(()->{wait.dismiss();Ui.toast(this,"Шрифт применён");render();});}catch(Exception e){App.app().main.post(()->{wait.dismiss();Ui.toast(this,"Не удалось импортировать шрифт");});}});}
    private void handleThemeIntent(Intent intent){if(intent==null)return;Uri data=intent.getData();if(data!=null){String s=data.toString().toLowerCase(Locale.ROOT);if(s.endsWith(".tsuyu")||"application/octet-stream".equals(intent.getType())){ThemeManager.importTheme(this,data,()->applyThemeLive(true));}}}
    @Override protected void onPause(){rememberScroll();super.onPause();}
    @Override protected void onSaveInstanceState(Bundle out){rememberScroll();if(search!=null)query=search.getText().toString().trim();out.putInt("tab",tab);out.putBoolean("profile",profileView);out.putBoolean("history",historyView);out.putInt("returnTab",returnTab);if(homeFeedView!=null)out.putInt("homeTab",homeFeedView.activeTab());out.putString("source",selectedSource);out.putString("query",query);out.putString("bucket",bucket);out.putIntArray("scroll",scrollState);super.onSaveInstanceState(out);}
    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);setIntent(intent);handleThemeIntent(intent);applyLaunchIntent(intent);render();}
    @Override protected void onActivityResult(int request,int code,Intent data){super.onActivityResult(request,code,data);if(request==OfflineExporter.REQ_SAVE_DOCUMENT){OfflineExporter.finishDocumentSave(this,code,data);return;}if(code!=RESULT_OK||data==null||data.getData()==null)return;Uri uri=data.getData();if(request==103){importFont(uri);return;}if(request==104){ThemeManager.openWallpaperCropper(this,uri);return;}if(request==105){ThemeManager.importTheme(this,uri,()->applyThemeLive(true));return;}if(request==TsuyuTheme.REQ_PICK_AVATAR){importProfileAvatar(uri);return;}}
    private void importProfileAvatar(Uri uri){Ui.Progress wait=Ui.progress(this,"Сохраняем аватар…",false,null);App.app().io.execute(()->{boolean ok=TsuyuTheme.saveCustomAvatar(this,uri);App.app().main.post(()->{wait.dismiss();if(!Ui.isAlive(this))return;if(ok){if(profileHubView!=null)profileHubView.onAvatarUpdated();Ui.toast(this,"Аватар обновлён");}else{Ui.toast(this,"Не удалось загрузить фото");}});});}
    @Override public void onBackPressed(){if(forcedUpdateActive){Ui.toast(this,"Для продолжения необходимо обновить Tsuyu");return;}rememberScroll();if(profileView){profileView=false;render();}else if(sourceView){sourceView=false;render();}else if(historyView){historyView=false;render();}else if(tab==5&&subscriptionsView!=null&&subscriptionsView.activeSubTab()!=SubscriptionsView.SUB_FEED){if(returnTab==6){tab=6;render();}else{subscriptionsView.selectSubTab(SubscriptionsView.SUB_FEED);}}else if(tab==1||tab==2||tab==3){tab=(returnTab==tab?0:returnTab);render();}else if(tab!=0){tab=0;render();}else super.onBackPressed();}
    @Override protected void onDestroy(){TsuyuTheme.removeAlertsListener(alertsListener);FirebaseService.get(this).stop();rememberScroll();generation++;if(searchTask!=null)handler.removeCallbacks(searchTask);handler.removeCallbacksAndMessages(null);if(homeFeedView!=null)homeFeedView.destroy();if(searchCatalogView!=null)searchCatalogView.destroy();cancelUiTasks();super.onDestroy();}
}
