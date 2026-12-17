package ru.kwmwslsls.tsuyu;

import android.Manifest;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.SslErrorHandler;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.RequiresApi;
import androidx.appcompat.app.AppCompatActivity;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.common.VideoSize;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerControlView;
import androidx.media3.ui.PlayerView;
import androidx.media3.ui.TrackSelectionDialogBuilder;

import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

public final class PlayerActivity extends AppCompatActivity {
    public static final String EXTRA_TITLE = "title_json";
    public static final String EXTRA_URL = "source_url";
    public static final String EXTRA_MIME = "source_mime";
    public static final String EXTRA_SEASON = "season";
    public static final String EXTRA_EPISODE = "episode";
    public static final String EXTRA_EPISODE_TITLE = "episode_title";
    public static final String EXTRA_CUT_ID = "cut_id";
    public static final String EXTRA_OFFLINE = "offline";
    public static final String EXTRA_ROOM_CODE = "room_code";
    public static final String EXTRA_EXPLICIT_SOURCE = "explicit_source";
    private static final int REQUEST_NOTIFICATIONS = 4102;
    private static final int MAX_AUTO_FALLBACKS = 2;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newFixedThreadPool(4);
    private final Runnable historyTick = new Runnable() {
        @Override public void run() {
            if (player != null && player.isPlaying() && !offlinePlayback && alive()) {
                saveRemoteHistory(false);
                main.postDelayed(this, 30000);
            }
        }
    };
    private final Runnable hideControlsTask = this::hideControls;
    private final Runnable roomStateRefresh = new Runnable() {
        @Override public void run() {
            if (!roomCode.isEmpty() && alive()) {
                if (roomStream == null || !roomStream.isRunning()) connectRoomSync();
                main.postDelayed(this, 15000);
            }
        }
    };
    private Runnable webLoadTimeoutTask;

    private Title title;
    private String sourceUrl = "";
    private String sourceName = "Источник";
    private String sourceMime = "";
    private String lastEmbedUrl = "";
    private String lastEmbedName = "";
    private String episodeName = "";
    private String roomCode = "";
    private String pendingRoomEpisode = "";
    private int season = 1;
    private int episode = 1;
    private int wantedCutId = -1;
    private boolean offlinePlayback;
    private boolean explicitSource;
    private boolean isDirect;
    private boolean fullscreen;
    private boolean userSeeking;
    private boolean resumePlayback = true;
    private boolean controlsVisible = true;
    private boolean providerPlaying;
    private int autoFallbackCount;
    private final Set<String> failedUrls = new HashSet<>();
    private volatile int webGeneration;
    private volatile String currentWebUrl = "";
    private volatile String probedSegment = "";
    private String snifferScript = "";
    private final StreamSniffer sniffer = new StreamSniffer();
    private float zoom = 1f;
    private int optionsGeneration;
    private List<KodikApi.Cut> cuts = new ArrayList<>();
    private List<Title.Variant> siteVariants = new ArrayList<>();

    private LinearLayout playerRoot;
    private VideoSurface playerSurface;
    private PlayerView playerView;
    private WebView webView;
    private ProgressBar loading;
    private View directControls;
    private ScrollView infoScroll;
    private TextView playerTitle;
    private TextView playerSubtitle;
    private TextView sourceHint;
    private TextView voiceButton;
    private TextView qualityButton;
    private TextView downloadButton;
    private TextView nativeButton;
    private TextView playPause;
    private PlayerControlView timeline;
    private LinearLayout playerActions;
    private HorizontalScrollView sourcesScroll;
    private LinearLayout sourceChips;
    private HorizontalScrollView seasonsScroll;
    private LinearLayout seasonChips;
    private LinearLayout episodeChips;
    private ExoPlayer player;
    private DefaultTrackSelector trackSelector;
    private View providerFullscreenView;
    private WebChromeClient.CustomViewCallback providerFullscreenCallback;
    private View fullscreenExitButton;
    private int pendingDownloadRequest;
    private int roomSyncGeneration;
    private SiteApiClient.RoomStream roomStream;
    private ScaleGestureDetector scaleGestureDetector;
    private boolean scaleTouchActive;
    private Bitmap blankVideoPoster;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        title = Title.fromIntent(getIntent(), EXTRA_TITLE);
        sourceUrl = getIntent().getStringExtra(EXTRA_URL);
        if (sourceUrl == null || sourceUrl.trim().isEmpty()) sourceUrl = title.iframeUrl;
        sourceUrl = StreamUrl.normalize(sourceUrl);
        sourceMime = getIntent().getStringExtra(EXTRA_MIME);
        if (sourceMime == null) sourceMime = "";
        season = Math.max(1, getIntent().getIntExtra(EXTRA_SEASON, 1));
        episode = Math.max(1, getIntent().getIntExtra(EXTRA_EPISODE, 1));
        episodeName = getIntent().getStringExtra(EXTRA_EPISODE_TITLE);
        if (episodeName == null || episodeName.trim().isEmpty()) episodeName = title.title;
        wantedCutId = getIntent().getIntExtra(EXTRA_CUT_ID, -1);
        roomCode = getIntent().getStringExtra(EXTRA_ROOM_CODE);
        if (roomCode == null) roomCode = "";
        offlinePlayback = getIntent().getBooleanExtra(EXTRA_OFFLINE, false);
        explicitSource = getIntent().getBooleanExtra(EXTRA_EXPLICIT_SOURCE, false);
        if (!sourceUrl.isEmpty()) {
            sourceName = DirectApis.balancerLabel(DirectApis.sourceIdFromUrl(sourceUrl, "Источник"));
        }
        setContentView(R.layout.activity_player);
        Ui.edgeToEdge(this, findViewById(R.id.player_root));
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                if (providerFullscreenView != null) {
                    hideProviderFullscreen();
                } else if (fullscreen) {
                    exitFullscreen();
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                }
            }
        });
        bindViews();
        applyPlayerLayout();
        scaleGestureDetector = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector detector) {
                if (!isDirect || playerView == null) return false;
                zoom = Math.max(1f, Math.min(2.25f, zoom * detector.getScaleFactor()));
                playerView.setScaleX(zoom);
                playerView.setScaleY(zoom);
                return true;
            }
        });
        if (!sourceUrl.isEmpty()) {
            loadSource(sourceUrl, sourceName, false, sourceMime);
        } else if (!offlinePlayback) {
            loading.setVisibility(View.VISIBLE);
            sourceHint.setText("Подбираем лучший источник (Collaps · Veoveo · Kodik · Alloha)…");
        } else {
            loadSource("", sourceName, false, sourceMime);
        }
        showSourceChips();
        showEpisodeChoices();
        loadSourceOptions();
        UserStore.saveProgress(this, title, season, episode, sourceUrl);
        saveRemoteHistory(false);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (scaleGestureDetector != null && isDirect && playerSurface != null
                && playerSurface.getVisibility() == View.VISIBLE) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                int[] location = new int[2];
                playerSurface.getLocationOnScreen(location);
                float x = event.getRawX() - location[0];
                float y = event.getRawY() - location[1];
                scaleTouchActive = x >= 0 && x <= playerSurface.getWidth()
                        && y >= 0 && y <= playerSurface.getHeight();
            }
            if (scaleTouchActive) scaleGestureDetector.onTouchEvent(event);
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) scaleTouchActive = false;
        }
        return super.dispatchTouchEvent(event);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (webView != null) {
            try { webView.onResume(); } catch (Throwable ignored) { }
        }
        if (player != null && resumePlayback) player.play();
        if (player != null && player.isPlaying()) { main.removeCallbacks(historyTick); main.postDelayed(historyTick, 30000); }
        connectRoomSync();
    }

    @Override
    protected void onPause() {
        main.removeCallbacks(historyTick);
        main.removeCallbacks(hideControlsTask);
        main.removeCallbacks(roomStateRefresh);
        cancelWebTimeout();
        if (roomStream != null) { roomStream.close(); roomStream = null; }
        saveRemoteHistory(false);
        syncRoomState(false);
        if (player != null) { resumePlayback = player.isPlaying(); player.pause(); }
        if (webView != null) {
            try { webView.onPause(); } catch (Throwable ignored) { }
        }
        setKeepScreenOn(false);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        cancelWebTimeout();
        main.removeCallbacksAndMessages(null);
        if (roomStream != null) { roomStream.close(); roomStream = null; }
        stopWebView();
        releasePlayer();
        if (blankVideoPoster != null) { blankVideoPoster.recycle(); blankVideoPoster = null; }
        io.shutdownNow();
        setKeepScreenOn(false);
        super.onDestroy();
    }

    private boolean alive() { return !isFinishing() && !isDestroyed(); }

    private void runIo(Runnable task) {
        if (io.isShutdown() || isDestroyed()) return;
        try { io.execute(task); } catch (RejectedExecutionException ignored) { }
    }

    private void cancelWebTimeout() {
        if (webLoadTimeoutTask != null) {
            main.removeCallbacks(webLoadTimeoutTask);
            webLoadTimeoutTask = null;
        }
    }

    @Override
    public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        applyPlayerLayout();
    }

    private void bindViews() {
        playerRoot = findViewById(R.id.player_root);
        playerSurface = findViewById(R.id.player_surface);
        playerView = findViewById(R.id.media3_player_view);
        loading = findViewById(R.id.player_loading);
        directControls = findViewById(R.id.direct_controls);
        infoScroll = findViewById(R.id.player_info_scroll);
        playerTitle = findViewById(R.id.player_title);
        playerSubtitle = findViewById(R.id.player_subtitle);
        sourceHint = findViewById(R.id.player_source_hint);
        voiceButton = findViewById(R.id.player_voice);
        qualityButton = findViewById(R.id.player_quality);
        downloadButton = findViewById(R.id.player_download);
        nativeButton = findViewById(R.id.player_open_native);
        playPause = findViewById(R.id.play_pause);
        timeline = findViewById(R.id.player_timeline);
        playerActions = findViewById(R.id.player_actions);
        sourcesScroll = findViewById(R.id.player_sources_scroll);
        sourceChips = findViewById(R.id.player_source_chips);
        seasonsScroll = findViewById(R.id.player_seasons_scroll);
        seasonChips = findViewById(R.id.player_season_chips);
        episodeChips = findViewById(R.id.player_episode_chips);
        timeline.setShowTimeoutMs(0);
        timeline.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) userSeeking = true;
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) { userSeeking = false; showControls(); }
            return false;
        });
        playerTitle.setText(title.title);
        playerSubtitle.setText((title.isSeries() ? "Сезон " + season + " · серия " + episode : title.displayCategory())
                + (episodeName.trim().isEmpty() ? "" : " · " + episodeName));
        findViewById(R.id.player_back).setOnClickListener(v -> { Ui.tap(v); finish(); });
        findViewById(R.id.player_fullscreen).setOnClickListener(v -> { Ui.tap(v); enterFullscreen(); });
        voiceButton.setOnClickListener(v -> { Ui.tap(v); showAudioOptions(); });
        qualityButton.setOnClickListener(v -> { Ui.tap(v); showQualityOptions(); });
        downloadButton.setOnClickListener(v -> { Ui.tap(v); requestDownload(); });
        nativeButton.setOnClickListener(v -> {
            Ui.tap(v);
            if (isDirect && !lastEmbedUrl.isEmpty()) {
                loadSource(lastEmbedUrl, lastEmbedName.isEmpty() ? sourceName : lastEmbedName);
            } else {
                openNative();
            }
        });
        findViewById(R.id.seek_back).setOnClickListener(v -> seekBy(-10_000));
        findViewById(R.id.seek_forward).setOnClickListener(v -> seekBy(10_000));
        playPause.setOnClickListener(v -> togglePlayback());
        playerView.setOnClickListener(v -> { if (isDirect) showControls(); });
        playerSurface.setOnClickListener(v -> { if (isDirect) showControls(); });
        directControls.setOnClickListener(v -> hideControls());
        setDownloadState();
    }

    private void loadSource(String url, String label) { loadSource(url, label, false, ""); }

    private void loadSource(String rawUrl, String label, boolean preserveSniff, String mime) {
        String url = StreamUrl.normalize(rawUrl);
        if (url.isEmpty()) {
            stopWebView();
            releasePlayer();
            sniffer.reset();
            isDirect = false;
            directControls.setVisibility(View.GONE);
            playerView.setVisibility(View.GONE);
            loading.setVisibility(View.GONE);
            setDownloadState();
            sourceHint.setText(rawUrl == null || rawUrl.trim().isEmpty() ? "Источник не передал ссылку для этого эпизода." : "Ссылка на источник не прошла проверку безопасности.");
            return;
        }
        if (!preserveSniff) { sniffer.reset(); probedSegment = ""; providerPlaying = false; }
        StreamSniffer.Candidate known = preserveSniff ? sniffer.best() : null;
        if (known != null && known.url.equals(url)) mime = known.mime;
        StreamUrl.Kind kind = StreamUrl.kind(url, mime);
        sourceMime = StreamUrl.mime(kind);
        sourceUrl = url;
        sourceName = label == null || label.trim().isEmpty() ? "Источник" : label;
        boolean direct = StreamUrl.downloadable(kind);
        if (direct) sourceUrl = StreamUrl.mediaUrl(url, mime);
        isDirect = direct;
        playerTitle.setText(title.title);
        playerSubtitle.setText((title.isSeries() ? "Сезон " + season + " · серия " + episode : title.displayCategory())
                + (episodeName.trim().isEmpty() ? "" : " · " + episodeName));
        sourceHint.setText(direct ? (offlinePlayback ? "Офлайн · воспроизведение из загрузок" : "Поток напрямую · звук и качество управляются в TSUYU")
                : getString(R.string.download_searching));
        loading.setVisibility(View.VISIBLE);
        if (direct) {
            stopWebView();
            directControls.setVisibility(View.VISIBLE);
            playerView.setVisibility(View.VISIBLE);
            zoom = 1f;
            playerSurface.setAspectRatio(16f / 9f);
            playerView.setScaleX(1f);
            playerView.setScaleY(1f);
            playerView.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT);
            playerView.setUseController(false);
            createDirectPlayer(sourceUrl);
            voiceButton.setText("♫   Звук");
            qualityButton.setText("HD   Качество");
        } else {
            releasePlayer();
            if (!preserveSniff) {
                lastEmbedUrl = url;
                lastEmbedName = sourceName;
            }
            directControls.setVisibility(View.GONE);
            playerView.setVisibility(View.GONE);
            startWebView(url);
            voiceButton.setText("♫   Озвучка");
            qualityButton.setText("▣   Источник");
        }
        setDownloadState();
        showSourceChips();
        applyPlayerLayout();
    }

    private void createDirectPlayer(String url) {
        releasePlayer();
        try {
            trackSelector = new DefaultTrackSelector(this);
            player = new ExoPlayer.Builder(this)
                    .setTrackSelector(trackSelector)
                    .setMediaSourceFactory(new DefaultMediaSourceFactory(this)
                            .setDataSourceFactory(DownloadCenter.playerDataSource(this, offlinePlayback)))
                    .build();
            playerView.setPlayer(player);
            timeline.setPlayer(player);
            player.addListener(new Player.Listener() {
                @Override public void onPlaybackStateChanged(int state) {
                    loading.setVisibility(state == Player.STATE_BUFFERING ? View.VISIBLE : View.GONE);
                    if (state == Player.STATE_ENDED) {
                        playPause.setText("▶");
                        saveRemoteHistory(true);
                        syncRoomState(false);
                        showControls();
                    }
                    updateProgress();
                }
                @Override public void onIsPlayingChanged(boolean playing) {
                    playPause.setText(playing ? "Ⅱ" : "▶");
                    playPause.setContentDescription(getString(playing ? R.string.player_pause : R.string.player_play));
                    setKeepScreenOn(playing);
                    main.removeCallbacks(historyTick);
                    if (playing) { main.postDelayed(historyTick, 30000); showControls(); }
                    else showControls();
                }
                @Override public void onPositionDiscontinuity(Player.PositionInfo oldPosition, Player.PositionInfo newPosition, int reason) {
                    if (reason == Player.DISCONTINUITY_REASON_SEEK) { syncRoomState(player != null && player.isPlaying()); saveRemoteHistory(false); }
                    updateProgress();
                }
                @Override public void onVideoSizeChanged(VideoSize size) {
                    if (size.width > 0 && size.height > 0) {
                        float ratio = size.width / (float) size.height;
                        if (ratio >= 0.56f && ratio <= 2.4f) playerSurface.setAspectRatio(ratio);
                    }
                }
                @Override public void onPlayerError(androidx.media3.common.PlaybackException error) {
                    if (!alive()) return;
                    loading.setVisibility(View.GONE);
                    setKeepScreenOn(false);
                    if (!offlinePlayback && !lastEmbedUrl.isEmpty()) {
                        Ui.toast(PlayerActivity.this, "Прямой поток не открылся — возвращаем веб-плеер");
                        loadSource(lastEmbedUrl, lastEmbedName.isEmpty() ? sourceName : lastEmbedName);
                    } else {
                        sourceHint.setText("Не удалось воспроизвести поток. Попробуйте другой источник.");
                        Ui.toast(PlayerActivity.this, "Не удалось воспроизвести поток");
                    }
                }
            });
            MediaItem.Builder media = new MediaItem.Builder().setUri(Uri.parse(url));
            if (!sourceMime.isEmpty()) media.setMimeType(sourceMime);
            int resume = Math.max(0, UserStore.progressSeconds(this, title, season, episode));
            player.setMediaItem(media.build(), resume * 1000L);
            player.prepare();
            player.play();
        } catch (Throwable error) {
            loading.setVisibility(View.GONE);
            if (!offlinePlayback && !lastEmbedUrl.isEmpty()) {
                Ui.toast(this, "Ошибка нативного плеера — возвращаем веб-плеер");
                loadSource(lastEmbedUrl, lastEmbedName.isEmpty() ? sourceName : lastEmbedName);
            } else {
                sourceHint.setText("Ошибка запуска видеоплеера.");
                Ui.toast(this, "Ошибка запуска видеоплеера");
            }
        }
    }

    private void releasePlayer() {
        if (timeline != null) timeline.setPlayer(null);
        if (player != null) { player.release(); player = null; }
        if (playerView != null) playerView.setPlayer(null);
        trackSelector = null;
        main.removeCallbacks(historyTick);
        main.removeCallbacks(hideControlsTask);
        setKeepScreenOn(false);
    }

    @android.annotation.SuppressLint("SetJavaScriptEnabled")
    private void startWebView(String url) {
        stopWebView();
        final int generation = ++webGeneration;
        currentWebUrl = url;
        try {
            webView = new WebView(this);
        } catch (Throwable error) {
            loading.setVisibility(View.GONE);
            sourceHint.setText("Android System WebView недоступен или обновляется. Попробуйте перезапустить приложение.");
            return;
        }
        webView.setBackgroundColor(Color.BLACK);
        webView.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        webView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setUserAgentString(buildCleanChromeUa(settings.getUserAgentString()));
        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setGeolocationEnabled(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setSupportMultipleWindows(false);
        try {
            CookieManager cookies = CookieManager.getInstance();
            cookies.setAcceptCookie(true);
            cookies.setAcceptThirdPartyCookies(webView, true);
        } catch (Throwable ignored) { }

        webView.addJavascriptInterface(new StreamBridge(this, generation), "TsuyuBridge");
        if (snifferScript.isEmpty()) snifferScript = readSnifferScript();
        if (!snifferScript.isEmpty() && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            try { WebViewCompat.addDocumentStartJavaScript(webView, snifferScript, Collections.singleton("*")); }
            catch (Throwable ignored) { }
        }
        webView.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                // Runs on WebView's IO thread: NEVER call view.getUrl() or any WebView method here!
                if (request != null && request.getUrl() != null) {
                    Map<String, String> headers = request.getRequestHeaders();
                    observeStream(request.getUrl().toString(),
                            StreamSniffer.header(headers, "Accept"),
                            headers, currentWebUrl, generation);
                }
                return null;
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (request == null || request.getUrl() == null) return true;
                String next = request.getUrl().toString();
                if (!isSafeHttpUrl(next)) return true;
                if (!request.isForMainFrame()) return false;
                boolean redirect = Build.VERSION.SDK_INT >= 24 && request.isRedirect();
                if (request.hasGesture() && !redirect) {
                    String curRoot = DirectApis.rootDomain(currentWebUrl);
                    String nextRoot = DirectApis.rootDomain(next);
                    boolean sameRoot = !curRoot.isEmpty() && curRoot.equals(nextRoot);
                    if (!sameRoot && !DirectApis.isAllowedIframeUrl(next) && !isKnownVariantHost(next)) {
                        return true;
                    }
                }
                currentWebUrl = next;
                return false;
            }
            @Override public void onPageStarted(WebView view, String pageUrl, Bitmap favicon) {
                if (webView == view && generation == webGeneration && alive()) {
                    if (pageUrl != null && !pageUrl.isEmpty()) currentWebUrl = pageUrl;
                    loading.setVisibility(View.VISIBLE);
                    cancelWebTimeout();
                    webLoadTimeoutTask = () -> {
                        if (webView == view && generation == webGeneration && alive()) {
                            loading.setVisibility(View.GONE);
                            if (!providerPlaying && sniffer.best() == null) {
                                sourceHint.setText("Источник долго отвечает. Нажмите другой балансер ниже или «Обновить».");
                            }
                        }
                    };
                    main.postDelayed(webLoadTimeoutTask, 15000);
                }
            }
            @Override public void onPageFinished(WebView view, String pageUrl) {
                if (webView != view || generation != webGeneration || !alive()) return;
                cancelWebTimeout();
                if (pageUrl != null && !pageUrl.isEmpty()) currentWebUrl = pageUrl;
                loading.setVisibility(View.GONE);
                injectSniffer(view);
            }
            @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (webView == view && generation == webGeneration && request != null && request.isForMainFrame() && alive()) {
                    cancelWebTimeout();
                    loading.setVisibility(View.GONE);
                    handleSourceFailure(url, "Источник не загрузился.");
                }
            }
            @Override public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse errorResponse) {
                if (webView == view && generation == webGeneration && request != null && request.isForMainFrame()
                        && errorResponse != null && alive()) {
                    int code = errorResponse.getStatusCode();
                    if (code == 403 || code == 404 || code == 410 || code == 451 || code >= 500) {
                        cancelWebTimeout();
                        loading.setVisibility(View.GONE);
                        String reason = (code == 410 || code == 451 || code == 403)
                                ? "Источник ограничен по региону (HTTP " + code + ")."
                                : "Источник временно недоступен (HTTP " + code + ").";
                        handleSourceFailure(url, reason);
                    }
                }
            }
            @Override public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
                handler.cancel();
                if (webView == view && generation == webGeneration && alive()) {
                    cancelWebTimeout();
                    loading.setVisibility(View.GONE);
                    handleSourceFailure(url, "Ошибка SSL-сертификата у источника.");
                }
            }
            @Override @RequiresApi(Build.VERSION_CODES.O)
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                if (!alive()) return true;
                stopWebView();
                loading.setVisibility(View.GONE);
                sourceHint.setText("Процесс веб-плеера перезапустился. Выберите источник ниже или нажмите «Обновить».");
                return true;
            }
        });
        webView.setDownloadListener((downloadUrl, userAgent, contentDisposition, mime, length) -> {
            Map<String, String> headers = new LinkedHashMap<>();
            if (userAgent != null) headers.put("User-Agent", userAgent);
            observeStream(downloadUrl, mime, headers, currentWebUrl, generation);
        });
        webView.setWebChromeClient(new WebChromeClient() {
            @Override public void onShowCustomView(View view, CustomViewCallback callback) { showProviderFullscreen(view, callback); }
            @Override public void onHideCustomView() { hideProviderFullscreen(); }
            @Override public boolean onCreateWindow(WebView view, boolean dialog, boolean userGesture, android.os.Message resultMsg) { return false; }
            @Override public Bitmap getDefaultVideoPoster() {
                if (blankVideoPoster == null || blankVideoPoster.isRecycled()) {
                    blankVideoPoster = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
                    blankVideoPoster.eraseColor(Color.BLACK);
                }
                return blankVideoPoster;
            }
            @Override public void onPermissionRequest(PermissionRequest request) {
                try { if (request != null) request.deny(); } catch (Throwable ignored) { }
            }
        });
        playerSurface.addView(webView, 0, new FrameLayout.LayoutParams(-1, -1));
        Map<String, String> navHeaders = new LinkedHashMap<>();
        navHeaders.put("Accept-Language", "ru-RU,ru;q=0.9,en-US;q=0.8,en;q=0.7");
        webView.loadUrl(url, navHeaders);
    }

    private String buildCleanChromeUa(String current) {
        if (current == null || current.trim().isEmpty()) return DirectApis.MOBILE_CHROME_UA;
        String cleaned = current.replace("; wv)", ")").replace("Version/4.0 ", "");
        return cleaned.contains("Chrome/") ? cleaned : DirectApis.MOBILE_CHROME_UA;
    }

    private boolean isKnownVariantHost(String rawUrl) {
        String root = DirectApis.rootDomain(rawUrl);
        if (root.isEmpty()) return false;
        for (Title.Variant v : siteVariants) {
            if (root.equals(DirectApis.rootDomain(v.url))) return true;
        }
        for (KodikApi.Cut c : cuts) {
            if (root.equals(DirectApis.rootDomain(c.url))) return true;
        }
        return false;
    }

    private void handleSourceFailure(String failedUrl, String reason) {
        if (failedUrl != null && !failedUrl.isEmpty()) failedUrls.add(failedUrl);
        if (autoFallbackCount < MAX_AUTO_FALLBACKS && !siteVariants.isEmpty()) {
            String failedSource = DirectApis.sourceIdFromUrl(failedUrl, "");
            for (Title.Variant candidate : siteVariants) {
                if (candidate.url.isEmpty() || failedUrls.contains(candidate.url)) continue;
                String candSource = DirectApis.sourceIdFromUrl(candidate.url, candidate.source);
                if (candSource.equals(failedSource)) continue;
                autoFallbackCount++;
                sourceHint.setText(reason + " Переключаемся на " + candidate.title + "…");
                final int gen = webGeneration;
                main.postDelayed(() -> {
                    if (alive() && !providerPlaying && gen == webGeneration) {
                        loadSource(candidate.url, candidate.title);
                    }
                }, 400);
                return;
            }
        }
        sourceHint.setText(reason + " Выберите другой балансер ниже (Veoveo, Kodik, Collaps #2, Alloha).");
    }

    private String readSnifferScript() {
        try (InputStream input = getAssets().open("stream_sniffer.js"); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            return output.toString(StandardCharsets.UTF_8.name());
        } catch (Exception ignored) { return ""; }
    }

    private void injectSniffer(WebView view) {
        if (view == null || snifferScript.isEmpty()) return;
        view.evaluateJavascript(snifferScript, null);
        view.evaluateJavascript("if(window.__tsuyuSnifferScan) window.__tsuyuSnifferScan();", null);
    }

    private void scanWebView() {
        if (webView != null) injectSniffer(webView);
        if (sniffer.best() == null) Ui.toast(this, "Начните воспроизведение в источнике, затем повторите поиск");
    }

    private void observeStream(String raw, String mime, Map<String, String> headers, String fallback, int generation) {
        observeStream(raw, mime, headers, fallback, "", generation);
    }

    private void observeStream(String raw, String mime, Map<String, String> headers,
                               String fallback, String quality, int generation) {
        if (generation != webGeneration || isFinishing() || isDestroyed()) return;
        String normalized = StreamUrl.normalize(raw);
        if (normalized.isEmpty()) { if (raw != null && raw.startsWith("blob:")) main.post(() -> handleUnsupported("blob", generation)); return; }
        StreamUrl.Kind kind = StreamUrl.kind(normalized, mime);
        if (kind == StreamUrl.Kind.SEGMENT) {
            if (sniffer.best() != null) DownloadCenter.registerHeaders(normalized, sniffer.best().headers());
            else if (sniffer.lastSegment().isEmpty()) probeSegmentManifests(normalized, headers, fallback, generation);
        }
        if (kind == StreamUrl.Kind.NONE) return;
        main.post(() -> {
            if (generation != webGeneration || isFinishing() || isDestroyed()) return;
            Map<String, String> safe = headers == null ? new LinkedHashMap<>() : new LinkedHashMap<>(headers);
            if (StreamSniffer.header(safe, "User-Agent").isEmpty() && webView != null) safe.put("User-Agent", webView.getSettings().getUserAgentString());
            boolean changed = sniffer.observe(normalized, mime, safe, fallback == null ? sourceUrl : fallback, quality);
            if (changed) {
                StreamSniffer.Candidate candidate = sniffer.best();
                DownloadCenter.registerHeaders(candidate.url, candidate.headers());
                String detected = getString(R.string.download_detected);
                if (!candidate.quality.isEmpty()) detected += " · " + candidate.quality;
                sourceHint.setText(detected);
                if (nativeButton != null) Ui.reveal(nativeButton);
                setDownloadState();
            }
        });
    }

    private synchronized void probeSegmentManifests(String segment, Map<String, String> headers, String fallback, int generation) {
        List<String> candidates = StreamUrl.manifestCandidates(segment);
        if (candidates.isEmpty()) return;
        int query = segment.indexOf('?');
        int fragment = segment.indexOf('#');
        int end = query < 0 ? fragment : fragment < 0 ? query : Math.min(query, fragment);
        String base = end < 0 ? segment : segment.substring(0, end);
        String key = base.substring(0, base.lastIndexOf('/') + 1);
        if (key.equals(probedSegment)) return;
        probedSegment = key;
        try { io.execute(() -> {
            for (String candidate : candidates) {
                if (generation != webGeneration || isFinishing() || isDestroyed() || sniffer.best() != null) return;
                HttpURLConnection connection = null;
                try {
                    connection = (HttpURLConnection) new URL(candidate).openConnection();
                    connection.setInstanceFollowRedirects(true);
                    connection.setConnectTimeout(2500);
                    connection.setReadTimeout(3500);
                    connection.setRequestProperty("Range", "bytes=0-4095");
                    for (String name : new String[]{"Referer", "Origin", "User-Agent"}) {
                        String value = StreamSniffer.header(headers, name);
                        if (value.isEmpty() && "Referer".equals(name)) value = fallback == null ? "" : fallback;
                        if (!value.isEmpty()) connection.setRequestProperty(name, value);
                    }
                    int status = connection.getResponseCode();
                    if (status < 200 || status >= 300) continue;
                    char[] buffer = new char[4096];
                    int length = 0;
                    try (BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8))) {
                        int read;
                        while (length < buffer.length && (read = reader.read(buffer, length, buffer.length - length)) != -1) length += read;
                    }
                    if (length <= 0) continue;
                    String body = new String(buffer, 0, length);
                    String finalUrl = StreamUrl.normalize(connection.getURL().toString());
                    if (finalUrl.isEmpty()) continue;
                    if (body.contains("#EXTM3U")) {
                        if (body.contains("SAMPLE-AES") || body.contains("com.widevine") || body.contains("skd://")) { main.post(() -> handleUnsupported("drm", generation)); return; }
                        observeStream(finalUrl, "application/vnd.apple.mpegurl", headers, fallback, generation); return;
                    }
                    if (body.contains("<MPD") || body.contains(":MPD")) {
                        if (body.contains("ContentProtection") || body.contains("com.widevine")) { main.post(() -> handleUnsupported("drm", generation)); return; }
                        observeStream(finalUrl, "application/dash+xml", headers, fallback, generation); return;
                    }
                } catch (Exception ignored) { } finally { if (connection != null) connection.disconnect(); }
            }
        }); } catch (java.util.concurrent.RejectedExecutionException ignored) { }
    }

    private void handleBridgePayload(String payload, int generation) {
        if (generation != webGeneration || isFinishing() || isDestroyed()) return;
        try {
            JSONObject data = new JSONObject(payload);
            Map<String, String> headers = new LinkedHashMap<>();
            headers.put("Referer", data.optString("referer", ""));
            headers.put("Origin", data.optString("origin", ""));
            if (webView != null) headers.put("User-Agent", webView.getSettings().getUserAgentString());
            observeStream(data.optString("url", ""), data.optString("mime", ""), headers,
                    data.optString("referer", sourceUrl), data.optString("quality", ""), generation);
        } catch (Exception ignored) { }
    }

    private void handleUnsupported(String type, int generation) {
        if (generation != webGeneration || isFinishing() || isDestroyed()) return;
        sniffer.unsupported(type);
        if (sniffer.hasDrm()) sourceHint.setText(getString(R.string.download_drm));
        setDownloadState();
    }

    private void handlePlayback(String state, int generation) {
        if (generation != webGeneration || isFinishing() || isDestroyed()) return;
        providerPlaying = "play".equals(state);
        setKeepScreenOn(providerPlaying);
        if ("ended".equals(state)) { saveRemoteHistory(true); syncRoomState(false); }
    }

    private void stopWebView() {
        webGeneration++;
        cancelWebTimeout();
        currentWebUrl = "";
        if (providerFullscreenView != null) hideProviderFullscreen();
        if (webView != null) {
            WebView view = webView;
            webView = null;
            try {
                if (view.getParent() instanceof ViewGroup) ((ViewGroup) view.getParent()).removeView(view);
                view.setWebViewClient(new WebViewClient());
                view.setWebChromeClient(null);
                view.removeJavascriptInterface("TsuyuBridge");
                view.stopLoading();
                view.loadUrl("about:blank");
                view.onPause();
                view.removeAllViews();
                view.destroy();
            } catch (Throwable ignored) { }
        }
    }

    private boolean isSafeHttpUrl(String raw) { return !StreamUrl.normalize(raw).isEmpty(); }

    public static final class StreamBridge {
        private final WeakReference<PlayerActivity> owner;
        private final int generation;
        StreamBridge(PlayerActivity owner, int generation) { this.owner = new WeakReference<>(owner); this.generation = generation; }
        @JavascriptInterface public void onStream(String payload) {
            PlayerActivity activity = owner.get();
            if (activity != null) activity.main.post(() -> activity.handleBridgePayload(payload, generation));
        }
        @JavascriptInterface public void onUnsupported(String type) {
            PlayerActivity activity = owner.get();
            if (activity != null) activity.main.post(() -> activity.handleUnsupported(type, generation));
        }
        @JavascriptInterface public void onPlayback(String state) {
            PlayerActivity activity = owner.get();
            if (activity != null) activity.main.post(() -> activity.handlePlayback(state, generation));
        }
    }

    private void loadSourceOptions() {
        final int generation = ++optionsGeneration;
        if (offlinePlayback || title == null) return;
        final int curSeason = season;
        final int curEpisode = episode;
        final String pref = UserStore.preferredBalancer(this);
        final Title snapshot = title;
        runIo(() -> {
            DirectApis.PlayerBundle direct = DirectApis.resolveAllPlayers(snapshot, curSeason, curEpisode, pref);
            List<KodikApi.Cut> foundCuts = new ArrayList<>(direct.kodikCuts);
            List<Title.Variant> foundVariants = new ArrayList<>(direct.variants);
            if (!UserStore.apiBase(this).trim().isEmpty()) {
                try {
                    for (Title.Variant v : SiteApiClient.playerVariants(this, snapshot, curSeason, curEpisode)) {
                        boolean exists = false;
                        for (Title.Variant existing : foundVariants) {
                            if (existing.url.equals(v.url)) { exists = true; break; }
                        }
                        if (!exists) foundVariants.add(v);
                    }
                } catch (Exception ignored) { }
            }
            Title enrichedTitle = null;
            if (snapshot.isSeries() && snapshot.seasons.isEmpty() && foundCuts.isEmpty()) {
                try {
                    int cid = snapshot.collapsId > 0 ? snapshot.collapsId
                            : Title.inferCollapsId(snapshot.iframeUrl, snapshot.id, snapshot.backend);
                    enrichedTitle = DirectApis.fetchCollapsDetails(cid, snapshot.kpId);
                    if (enrichedTitle == null || enrichedTitle.seasons.isEmpty()) {
                        List<Title.Season> tv = DirectApis.fetchTvMazeEpisodes(
                                snapshot.originalTitle, snapshot.title, snapshot.year, snapshot.imdbId);
                        if (!tv.isEmpty()) {
                            Title copy = Title.fromJson(snapshot.toJson());
                            copy.seasons.addAll(tv);
                            copy.seasonsCount = tv.size();
                            enrichedTitle = copy;
                        }
                    }
                } catch (Exception ignored) { }
            }
            final List<KodikApi.Cut> finalCuts = foundCuts;
            final List<Title.Variant> finalVariants = foundVariants;
            final Title finalEnriched = enrichedTitle;
            main.post(() -> {
                if (!alive() || generation != optionsGeneration) return;
                cuts = finalCuts;
                siteVariants = finalVariants;
                if (finalEnriched != null && !finalEnriched.seasons.isEmpty() && title.seasons.isEmpty()) {
                    title.seasons.addAll(finalEnriched.seasons);
                    title.seasonsCount = finalEnriched.seasons.size();
                }
                if (!cuts.isEmpty() && ("Источник".equals(sourceName) || sourceName.trim().isEmpty())) {
                    for (KodikApi.Cut cut : cuts) if (cut.id == wantedCutId) { sourceName = "Kodik · " + cut.title; break; }
                }
                // Auto-start if player opened without an initial URL, or if current URL already failed,
                // or if non-explicit Collaps primary is loaded outside CIS / against user's chosen balancer.
                if (!isDirect && !providerPlaying && !siteVariants.isEmpty()) {
                    Title.Variant best = siteVariants.get(0);
                    String curSrc = DirectApis.sourceIdFromUrl(sourceUrl, "");
                    String bestSrc = DirectApis.sourceIdFromUrl(best.url, best.source);
                    boolean needsInitial = sourceUrl.isEmpty();
                    boolean failedCurrent = !sourceUrl.isEmpty() && failedUrls.contains(sourceUrl);
                    boolean wrongRegionOrPref = !explicitSource && !curSrc.equals(bestSrc)
                            && ((!"auto".equals(pref) && bestSrc.equals(pref))
                            || ("collaps".equals(curSrc) && !DirectApis.isLikelyCisDevice()
                            && ("veoveo".equals(bestSrc) || "kodik".equals(bestSrc))));
                    if (needsInitial || failedCurrent || wrongRegionOrPref) {
                        explicitSource = true;
                        loadSource(best.url, best.title);
                    }
                } else if (sourceUrl.isEmpty() && !cuts.isEmpty()) {
                    KodikApi.Cut firstCut = cuts.get(0);
                    wantedCutId = firstCut.id;
                    loadSource(DirectApis.kodikEpisodeUrl(firstCut, title.isSeries(), season, episode), "Kodik · " + firstCut.title);
                } else if (sourceUrl.isEmpty()) {
                    loading.setVisibility(View.GONE);
                    sourceHint.setText("Ни один из балансеров (Collaps, Veoveo, Kodik, Alloha) не вернул ссылку.");
                }
                showSourceChips();
                showEpisodeChoices();
                setDownloadState();
            });
        });
    }

    private void showSourceChips() {
        if (sourceChips == null || sourcesScroll == null || offlinePlayback) return;
        sourceChips.removeAllViews();
        String activeRef = isDirect && !lastEmbedUrl.isEmpty() ? lastEmbedUrl : sourceUrl;
        String activeSource = DirectApis.sourceIdFromUrl(activeRef, "");
        Set<String> seen = new LinkedHashSet<>();
        int count = 0;
        for (Title.Variant variant : siteVariants) {
            if (variant.url == null || variant.url.isEmpty()) continue;
            String src = DirectApis.sourceIdFromUrl(variant.url, variant.source);
            if (!seen.add(src)) continue;
            String label = DirectApis.balancerLabel(src);
            if (failedUrls.contains(variant.url)) label += " ✕";
            boolean active = !activeSource.isEmpty() && src.equals(activeSource) && !isDirect;
            TextView chip = Ui.chip(this, label, active);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = Ui.dp(this, 8);
            chip.setOnClickListener(v -> {
                Ui.tap(v);
                explicitSource = true;
                autoFallbackCount = 0;
                String targetUrl = DirectApis.buildEmbedUrl(variant.url, src, title.isSeries(), season, episode);
                wantedCutId = "kodik".equals(src) ? variant.id : -1;
                sourceName = variant.title;
                UserStore.saveProgress(this, title, season, episode, targetUrl);
                loadSource(targetUrl, variant.title);
                showEpisodeChoices();
            });
            sourceChips.addView(chip, lp);
            count++;
        }
        // Always include a quick reload chip when a web or direct source exists
        if (!sourceUrl.isEmpty() || !lastEmbedUrl.isEmpty()) {
            TextView reload = Ui.chip(this, "↻ " + getString(R.string.player_reload), false);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            reload.setOnClickListener(v -> {
                Ui.tap(v);
                String target = !sourceUrl.isEmpty() ? sourceUrl : lastEmbedUrl;
                failedUrls.remove(target);
                autoFallbackCount = 0;
                loadSource(target, sourceName, false, sourceMime);
            });
            sourceChips.addView(reload, lp);
            count++;
        }
        sourcesScroll.setVisibility(count > 0 ? View.VISIBLE : View.GONE);
    }

    private void showEpisodeChoices() {
        Ui.change(episodeChips);
        episodeChips.removeAllViews();
        if (seasonChips != null) seasonChips.removeAllViews();
        List<Title.Season> seasons = currentSeasons();
        Title.Season selected = null;
        for (Title.Season s : seasons) if (s.number == season) selected = s;
        if (selected == null && !seasons.isEmpty()) selected = seasons.get(0);
        if (selected != null) season = selected.number;
        final Title.Season chosenSeason = selected;
        findViewById(R.id.player_episodes_heading).setVisibility(
                chosenSeason == null ? View.GONE : View.VISIBLE);
        if (seasonChips != null && seasonsScroll != null) {
            if (seasons.size() > 1) {
                seasonsScroll.setVisibility(View.VISIBLE);
                for (Title.Season s : seasons) {
                    TextView sChip = Ui.chip(this, "Сезон " + s.number, s.number == season);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                    lp.rightMargin = Ui.dp(this, 8);
                    sChip.setOnClickListener(v -> {
                        Ui.tap(v);
                        if (season == s.number) return;
                        season = s.number;
                        episode = s.episodes.isEmpty() ? 1 : s.episodes.get(0).number;
                        episodeName = s.episodes.isEmpty() || s.episodes.get(0).title.trim().isEmpty()
                                ? "Серия " + episode : s.episodes.get(0).title;
                        switchToEpisode(s.episodes.isEmpty() ? null : s.episodes.get(0));
                    });
                    seasonChips.addView(sChip, lp);
                }
            } else {
                seasonsScroll.setVisibility(View.GONE);
            }
        }
        if (chosenSeason != null) {
            int max = Math.min(chosenSeason.episodes.size(), 250);
            for (int i = 0; i < max; i++) {
                Title.Episode item = chosenSeason.episodes.get(i);
                TextView chip = Ui.chip(this, "Серия " + item.number,
                        item.number == episode && chosenSeason.number == season);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                lp.rightMargin = Ui.dp(this, 8);
                chip.setOnClickListener(v -> {
                    Ui.tap(v);
                    season = chosenSeason.number;
                    episode = item.number;
                    episodeName = item.title == null || item.title.trim().isEmpty() ? "Серия " + episode : item.title;
                    switchToEpisode(item);
                });
                episodeChips.addView(chip, lp);
            }
        }
    }

    private void switchToEpisode(Title.Episode item) {
        String currentBase = isDirect && !lastEmbedUrl.isEmpty() ? lastEmbedUrl : sourceUrl;
        String activeSource = DirectApis.sourceIdFromUrl(currentBase, "");
        String nextUrl = "";
        if ("kodik".equals(activeSource) && selectedCut() != null) {
            nextUrl = DirectApis.kodikEpisodeUrl(selectedCut(), true, season, episode);
        } else if (!currentBase.isEmpty() && !activeSource.isEmpty() && !"other".equals(activeSource)) {
            nextUrl = DirectApis.buildEmbedUrl(currentBase, activeSource, true, season, episode);
        }
        if (nextUrl.isEmpty() && item != null && Title.hasValue(item.url)) {
            nextUrl = DirectApis.buildEmbedUrl(item.url, DirectApis.sourceIdFromUrl(item.url, "collaps"), true, season, episode);
        }
        if (nextUrl.isEmpty() && !siteVariants.isEmpty()) {
            Title.Variant first = siteVariants.get(0);
            nextUrl = DirectApis.buildEmbedUrl(first.url, first.source, true, season, episode);
        }
        if (nextUrl.isEmpty() && Title.hasValue(title.iframeUrl)) {
            nextUrl = DirectApis.buildEmbedUrl(title.iframeUrl, DirectApis.sourceIdFromUrl(title.iframeUrl, "collaps"), true, season, episode);
        }
        autoFallbackCount = 0;
        explicitSource = true;
        loadSource(nextUrl, sourceName);
        showEpisodeChoices();
        UserStore.saveProgress(this, title, season, episode, nextUrl);
        saveRemoteHistory(false);
        syncRoomState(true);
        if ("alloha".equals(activeSource) || siteVariants.isEmpty()) {
            loadSourceOptions();
        }
    }

    private List<Title.Season> currentSeasons() {
        String activeRef = isDirect && !lastEmbedUrl.isEmpty() ? lastEmbedUrl : sourceUrl;
        if ("kodik".equals(DirectApis.sourceIdFromUrl(activeRef, ""))) {
            KodikApi.Cut cut = selectedCut();
            if (cut != null && !cut.seasons.isEmpty()) return cut.seasons;
        }
        if (!title.seasons.isEmpty()) return title.seasons;
        KodikApi.Cut cut = selectedCut();
        if (cut != null && !cut.seasons.isEmpty()) return cut.seasons;
        return title.seasons;
    }

    private KodikApi.Cut selectedCut() {
        for (KodikApi.Cut cut : cuts) if (cut.id == wantedCutId) return cut;
        return cuts.isEmpty() ? null : cuts.get(0);
    }

    private void showAudioOptions() {
        if (isDirect && player != null) {
            showTrackDialog("Аудиодорожка", C.TRACK_TYPE_AUDIO);
            return;
        }
        showSourceOptions("Выберите озвучку или источник");
    }

    private void showQualityOptions() {
        if (isDirect && player != null) {
            showTrackDialog("Качество видео", C.TRACK_TYPE_VIDEO);
            return;
        }
        showSourceOptions("Доступные источники и качество");
    }

    private void showTrackDialog(String title, int trackType) {
        if (player == null || !alive()) return;
        try {
            new TrackSelectionDialogBuilder(this, title, player, trackType)
                    .setAllowAdaptiveSelections(trackType == C.TRACK_TYPE_VIDEO)
                    .setShowDisableOption(trackType == C.TRACK_TYPE_TEXT)
                    .build().show();
        } catch (Exception ignored) {
            Ui.toast(this, "В этом потоке нет доступных дорожек для выбора");
        }
    }

    private static String variantLabel(Title.Variant variant) {
        if (variant == null) return "Источник";
        String label = variant.title == null ? "" : variant.title.trim();
        String quality = variant.quality == null ? "" : variant.quality.trim();
        if (label.isEmpty()) label = "Источник";
        if (!quality.isEmpty() && !label.toLowerCase(Locale.ROOT).contains(quality.toLowerCase(Locale.ROOT))) {
            label += " · " + quality;
        }
        return label;
    }

    private void showSourceOptions(String titleText) {
        if (!alive()) return;
        List<String> labels = new ArrayList<>();
        List<String> urls = new ArrayList<>();
        List<Integer> cutIds = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Title.Variant v : siteVariants) {
            if (v.url == null || v.url.trim().isEmpty()) continue;
            String built = DirectApis.buildEmbedUrl(v.url, v.source, title.isSeries(), season, episode);
            if (built.isEmpty() || !seen.add(built)) continue;
            String label = variantLabel(v);
            if (built.equals(sourceUrl) || built.equals(lastEmbedUrl)) label = "✓  " + label;
            labels.add(label);
            urls.add(built);
            cutIds.add("kodik".equals(v.source) ? v.id : -1);
        }
        for (KodikApi.Cut cut : cuts) {
            String built = DirectApis.kodikEpisodeUrl(cut, title.isSeries(), season, episode);
            if (built.isEmpty() || !seen.add(built)) continue;
            String label = "Kodik · " + cut.title;
            if (!cut.quality.trim().isEmpty()) label += " · " + cut.quality;
            if (built.equals(sourceUrl) || built.equals(lastEmbedUrl)) label = "✓  " + label;
            labels.add(label);
            urls.add(built);
            cutIds.add(cut.id);
        }
        for (Title.Variant v : title.variants) {
            if (v.url == null || v.url.trim().isEmpty()) continue;
            String built = DirectApis.buildEmbedUrl(v.url, v.source, title.isSeries(), season, episode);
            if (built.isEmpty() || !seen.add(built)) continue;
            labels.add(variantLabel(v));
            urls.add(built);
            cutIds.add("kodik".equals(v.source) ? v.id : -1);
        }
        if (labels.isEmpty()) {
            String hint = title.voices.isEmpty()
                    ? "Идёт загрузка балансеров или источник содержит все озвучки внутри собственного меню плеера."
                    : "Встроенный источник поддерживает озвучки: " + android.text.TextUtils.join(", ", title.voices)
                    + ". Переключение дорожки выполняется в меню провайдера.";
            new MaterialAlertDialogBuilder(this).setTitle(titleText).setMessage(hint)
                    .setNeutralButton("Обновить список", (d, w) -> loadSourceOptions())
                    .setPositiveButton("Понятно", null).show();
            return;
        }
        String[] options = labels.toArray(new String[0]);
        new MaterialAlertDialogBuilder(this).setTitle(titleText).setItems(options, (dialog, which) -> {
            String url = urls.get(which);
            if (url.equals(sourceUrl) && !isDirect) return;
            sourceName = labels.get(which).replaceFirst("^✓\\s+", "");
            wantedCutId = cutIds.get(which);
            explicitSource = true;
            autoFallbackCount = 0;
            episodeName = title.isSeries() ? "Серия " + episode : title.title;
            UserStore.saveProgress(this, title, season, episode, url);
            loadSource(url, sourceName);
            saveRemoteHistory(false);
            syncRoomState(true);
            showEpisodeChoices();
        }).setNeutralButton("↻ Перезагрузить", (d, w) -> {
            String target = !sourceUrl.isEmpty() ? sourceUrl : lastEmbedUrl;
            if (!target.isEmpty()) {
                failedUrls.remove(target);
                loadSource(target, sourceName, false, sourceMime);
            }
        }).show();
    }

    private void togglePlayback() {
        if (player == null) {
            if (webView != null) Ui.toast(this, "Управление воспроизведением находится в самом источнике");
            return;
        }
        if (player.isPlaying()) player.pause();
        else player.play();
        syncRoomState(player.isPlaying());
    }

    private void seekBy(long delta) {
        if (player == null || player.getDuration() <= 0) return;
        player.seekTo(Math.max(0, Math.min(player.getDuration(), player.getCurrentPosition() + delta)));
        Ui.tap(findViewById(R.id.player_surface));
        updateProgress();
        syncRoomState(player.isPlaying());
    }

    private void updateProgress() {
        if (player == null) return;
        playPause.setText(player.isPlaying() ? "Ⅱ" : "▶");
    }

    private void saveRemoteHistory(boolean watched) {
        if (title == null || (player == null && !watched)) return;
        long positionMs = player == null ? 0 : Math.max(0, player.getCurrentPosition());
        if (positionMs == 0 && !watched) return;
        long durationMs = player == null ? 0 : Math.max(0, player.getDuration());
        int position = (int) Math.min(86400, positionMs / 1000);
        int duration = (int) Math.min(86400, durationMs / 1000);
        UserStore.mergeHistoryEntry(this, title, season, episode, position, duration,
                watched ? 100 : duration > 0 ? (int) Math.min(100, position * 100L / duration) : 1, watched, sourceUrl);
        if (UserStore.apiBase(this).isEmpty() || offlinePlayback) return;
        runIo(() -> {
            try { SiteApiClient.saveHistory(this, title, season, episode, position, duration, watched, sourceName); }
            catch (Exception ignored) { }
        });
    }

    private void syncRoomState(boolean playing) {
        if (roomCode == null || roomCode.trim().isEmpty() || UserStore.apiBase(this).isEmpty()) return;
        int position = player == null ? 0 : (int) Math.max(0, player.getCurrentPosition() / 1000);
        runIo(() -> {
            try { SiteApiClient.syncRoom(this, roomCode, season, episode, playing, position, sourceName); }
            catch (Exception ignored) { }
        });
    }

    private void connectRoomSync() {
        if (roomCode == null || roomCode.trim().isEmpty() || UserStore.apiBase(this).isEmpty()) return;
        if (roomStream != null) roomStream.close();
        roomStream = SiteApiClient.openRoomStream(this, roomCode, this::handleRoomEvent);
        refreshRoomState();
        main.removeCallbacks(roomStateRefresh);
        main.postDelayed(roomStateRefresh, 15000);
    }

    private void refreshRoomState() {
        if (roomCode == null || roomCode.trim().isEmpty() || UserStore.apiBase(this).isEmpty()) return;
        String code = roomCode;
        runIo(() -> {
            SiteApiClient.Room state;
            try { state = SiteApiClient.room(this, code); }
            catch (Exception ignored) { return; }
            if (state == null) return;
            main.post(() -> {
                if (alive() && code.equals(roomCode)) applyRoomState(state);
            });
        });
    }

    private void handleRoomEvent(String payload) {
        if (payload == null) return;
        int separator = payload.indexOf('\n');
        if (separator < 0 || !"sync".equals(payload.substring(0, separator).trim())) return;
        try {
            JSONObject event = new JSONObject(payload.substring(separator + 1));
            JSONObject state = event.optJSONObject("room");
            if (state == null) state = event;
            int targetSeason = Math.max(1, state.optInt("season", season));
            int targetEpisode = Math.max(1, state.optInt("episode", episode));
            int position = state.has("positionSec") && !state.isNull("positionSec")
                    ? Math.max(0, state.optInt("positionSec", 0)) : -1;
            boolean playing = state.optBoolean("isPlaying", player != null && player.isPlaying());
            String source = firstNonEmpty(state.optString("translation"), state.optString("voiceActing"));
            if (source.isEmpty()) source = firstNonEmpty(state.optString("balancer"), state.optString("source"));
            int remotePosition = position;
            String remoteSource = source;
            main.post(() -> applyRemoteRoomState(targetSeason, targetEpisode, remotePosition, playing, remoteSource));
        } catch (Exception ignored) { }
    }

    private void applyRoomState(SiteApiClient.Room state) {
        if (state == null) return;
        applyRemoteRoomState(Math.max(1, state.season), Math.max(1, state.episode),
                state.hasPosition ? Math.max(0, state.positionSec) : -1,
                state.isPlaying, firstNonEmpty(state.voiceActing, state.source));
    }

    private void applyRemoteRoomState(int targetSeason, int targetEpisode, int positionSec,
                                      boolean playing, String remoteSource) {
        if (roomCode == null || roomCode.isEmpty() || !alive()) return;
        if (targetSeason != season || targetEpisode != episode) {
            loadRoomEpisode(targetSeason, targetEpisode, positionSec, playing, remoteSource);
            return;
        }
        applyRemotePlayback(positionSec, playing);
    }

    private void loadRoomEpisode(int targetSeason, int targetEpisode, int positionSec,
                                 boolean playing, String remoteSource) {
        String key = targetSeason + ":" + targetEpisode;
        if (key.equals(pendingRoomEpisode)) return;
        pendingRoomEpisode = key;
        final int generation = ++roomSyncGeneration;
        runIo(() -> {
            String url = "";
            String label = remoteSource == null || remoteSource.trim().isEmpty() ? sourceName : remoteSource;
            try {
                List<Title.Variant> variants = SiteApiClient.playerVariants(this, title, targetSeason, targetEpisode);
                if (variants.isEmpty()) {
                    variants = DirectApis.resolveAllPlayers(title, targetSeason, targetEpisode, UserStore.preferredBalancer(this)).variants;
                }
                if (!variants.isEmpty()) {
                    Title.Variant chosen = variants.get(0);
                    String wanted = label.toLowerCase(Locale.ROOT);
                    for (Title.Variant candidate : variants) {
                        String name = candidate.title == null ? "" : candidate.title.toLowerCase(Locale.ROOT);
                        if (!wanted.isEmpty() && (name.contains(wanted) || wanted.contains(name))) {
                            chosen = candidate;
                            break;
                        }
                    }
                    url = chosen.url;
                    label = chosen.title;
                }
            } catch (Exception ignored) { }
            if (url.trim().isEmpty()) {
                Title.Episode localEpisode = findRoomEpisode(targetSeason, targetEpisode);
                if (localEpisode != null) url = localEpisode.url;
            }
            String playerUrl = url;
            String playerLabel = label;
            main.post(() -> {
                if (generation != roomSyncGeneration || !alive() || !key.equals(pendingRoomEpisode)) return;
                pendingRoomEpisode = "";
                if (playerUrl == null || playerUrl.trim().isEmpty()) return;
                season = targetSeason;
                episode = targetEpisode;
                episodeName = "Серия " + targetEpisode;
                loadSource(playerUrl, playerLabel);
                showEpisodeChoices();
                UserStore.saveProgress(this, title, season, episode, playerUrl);
                applyRemotePlayback(positionSec, playing);
            });
        });
    }

    private Title.Episode findRoomEpisode(int targetSeason, int targetEpisode) {
        for (Title.Season candidateSeason : title.seasons) {
            if (candidateSeason.number != targetSeason) continue;
            for (Title.Episode candidate : candidateSeason.episodes) {
                if (candidate.number == targetEpisode) return candidate;
            }
        }
        for (KodikApi.Cut cut : cuts) {
            for (Title.Season candidateSeason : cut.seasons) {
                if (candidateSeason.number != targetSeason) continue;
                for (Title.Episode candidate : candidateSeason.episodes) {
                    if (candidate.number == targetEpisode) return candidate;
                }
            }
        }
        return null;
    }

    private void applyRemotePlayback(int positionSec, boolean playing) {
        if (player == null) return;
        long targetMs = positionSec < 0 ? -1 : positionSec * 1000L;
        if (targetMs >= 0 && !userSeeking && player.getDuration() > 0
                && Math.abs(player.getCurrentPosition() - targetMs) > 4000) {
            player.seekTo(Math.min(player.getDuration(), targetMs));
        }
        if (playing && !player.isPlaying()) player.play();
        else if (!playing && player.isPlaying()) player.pause();
    }

    private String firstNonEmpty(String first, String second) {
        if (first != null && !first.trim().isEmpty() && !"null".equalsIgnoreCase(first.trim())) return first.trim();
        return second == null || second.trim().isEmpty() || "null".equalsIgnoreCase(second.trim()) ? "" : second.trim();
    }

    private void requestDownload() {
        if (!alive()) return;
        if (offlinePlayback) { Ui.toast(this, "Этот файл уже доступен офлайн"); return; }
        if (sniffer.hasDrm()) {
            new MaterialAlertDialogBuilder(this).setTitle("Скачивание недоступно")
                    .setMessage(R.string.download_drm).setPositiveButton(R.string.ok, null).show();
            return;
        }
        if (!isDirect && sniffer.best() == null) {
            new MaterialAlertDialogBuilder(this).setTitle("Поток пока не найден")
                    .setMessage(R.string.download_unavailable)
                    .setNegativeButton(R.string.ok, null)
                    .setPositiveButton(R.string.download_retry, (dialog, which) -> scanWebView()).show();
            return;
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            pendingDownloadRequest = 1;
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQUEST_NOTIFICATIONS);
            return;
        }
        enqueueDownload();
    }

    private void enqueueDownload() {
        try {
            StreamSniffer.Candidate candidate = sniffer.best();
            String url = candidate == null ? sourceUrl : candidate.url;
            DownloadCenter.enqueue(this, title, url, season, episode, candidate);
            Ui.toast(this, getString(R.string.download_added));
        } catch (Exception error) {
            Ui.toast(this, "Источник не разрешил офлайн-загрузку");
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_NOTIFICATIONS && pendingDownloadRequest == 1) {
            pendingDownloadRequest = 0;
            if (grantResults.length == 0 || grantResults[0] != PackageManager.PERMISSION_GRANTED) Ui.toast(this, getString(R.string.download_permission));
            enqueueDownload();
        }
    }

    private void setDownloadState() {
        if (downloadButton == null) return;
        StreamSniffer.Candidate candidate = sniffer.best();
        boolean direct = isDirect || DownloadCenter.isDirectMediaUrl(sourceUrl);
        downloadButton.setText(offlinePlayback ? "Офлайн" : getString(R.string.download_action));
        downloadButton.setAlpha(1f);
        downloadButton.setEnabled(!offlinePlayback);
        downloadButton.setContentDescription(direct || candidate != null ? "Скачать для офлайн-просмотра" : "Найти поток для скачивания");
        if (nativeButton != null) {
            if (isDirect && !lastEmbedUrl.isEmpty() && !offlinePlayback) {
                nativeButton.setText(R.string.player_back_web);
                nativeButton.setVisibility(View.VISIBLE);
            } else if (!isDirect && candidate != null && !sniffer.hasDrm()) {
                nativeButton.setText(R.string.download_open_native);
                nativeButton.setVisibility(View.VISIBLE);
            } else {
                nativeButton.setVisibility(View.GONE);
            }
        }
        if (!isDirect && candidate != null && !sniffer.hasDrm()) {
            String detected = getString(R.string.download_detected);
            if (!candidate.quality.isEmpty()) detected += " · " + candidate.quality;
            sourceHint.setText(detected);
        }
    }

    private void openNative() {
        StreamSniffer.Candidate candidate = sniffer.best();
        if (candidate == null) return;
        if (!isDirect && !sourceUrl.isEmpty()) {
            lastEmbedUrl = sourceUrl;
            lastEmbedName = sourceName;
        }
        DownloadCenter.registerHeaders(candidate.url, candidate.headers());
        DownloadCenter.setActiveSessionHeaders(candidate.headers());
        String label = sourceName;
        if (!candidate.quality.isEmpty() && !label.toLowerCase(Locale.ROOT).contains(candidate.quality.toLowerCase(Locale.ROOT))) {
            label += " · " + candidate.quality;
        }
        loadSource(candidate.url, label, true, candidate.mime);
    }

    private void enterFullscreen() {
        if (fullscreen) return;
        fullscreen = true;
        Ui.fullscreenBars(this, true);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        applyPlayerLayout();
        TextView exitButton = Ui.button(this, "×", false);
        fullscreenExitButton = exitButton;
        exitButton.setTextSize(22);
        exitButton.setPadding(0, 0, 0, 0);
        exitButton.setBackground(Ui.shape(0xAA101318, 9, this));
        exitButton.setContentDescription("Выйти из полноэкранного режима");
        FrameLayout.LayoutParams exitLp = new FrameLayout.LayoutParams(Ui.dp(this, 42), Ui.dp(this, 42), Gravity.TOP | Gravity.START);
        exitLp.setMargins(Ui.dp(this, 12), Ui.dp(this, 12), 0, 0);
        playerSurface.addView(fullscreenExitButton, exitLp);
        fullscreenExitButton.setOnClickListener(v -> exitFullscreen());
    }

    private void exitFullscreen() {
        if (!fullscreen) return;
        fullscreen = false;
        if (fullscreenExitButton != null) { playerSurface.removeView(fullscreenExitButton); fullscreenExitButton = null; }
        Ui.fullscreenBars(this, false);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        applyPlayerLayout();
    }

    private void applyPlayerLayout() {
        if (playerRoot == null || playerSurface == null || infoScroll == null) return;
        boolean split = AdaptiveLayout.splitPlayer(Ui.widthDp(this), Ui.heightDp(this));
        LinearLayout.LayoutParams surface = (LinearLayout.LayoutParams) playerSurface.getLayoutParams();
        LinearLayout.LayoutParams info = (LinearLayout.LayoutParams) infoScroll.getLayoutParams();
        if (fullscreen) {
            playerRoot.setOrientation(LinearLayout.VERTICAL);
            surface.width = ViewGroup.LayoutParams.MATCH_PARENT; surface.height = ViewGroup.LayoutParams.MATCH_PARENT; surface.weight = 0;
            infoScroll.setVisibility(View.GONE);
            playerSurface.setEnforceRatio(false);
            playerSurface.setMaxHeightPx(0);
        } else if (split) {
            playerRoot.setOrientation(LinearLayout.HORIZONTAL);
            surface.width = 0; surface.height = ViewGroup.LayoutParams.MATCH_PARENT; surface.weight = 0.64f;
            info.width = 0; info.height = ViewGroup.LayoutParams.MATCH_PARENT; info.weight = 0.36f;
            infoScroll.setVisibility(View.VISIBLE);
            playerSurface.setEnforceRatio(false);
            playerSurface.setMaxHeightPx(0);
        } else {
            playerRoot.setOrientation(LinearLayout.VERTICAL);
            surface.width = ViewGroup.LayoutParams.MATCH_PARENT; surface.height = ViewGroup.LayoutParams.WRAP_CONTENT; surface.weight = 0;
            info.width = ViewGroup.LayoutParams.MATCH_PARENT; info.height = 0; info.weight = 1;
            infoScroll.setVisibility(View.VISIBLE);
            playerSurface.setEnforceRatio(true);
            playerSurface.setMaxHeightPx(Math.round(getResources().getDisplayMetrics().heightPixels * 0.68f));
        }
        playerSurface.setLayoutParams(surface);
        infoScroll.setLayoutParams(info);
        if (playerActions != null) {
            boolean stack = split && Ui.widthDp(this) < 760 && !fullscreen;
            playerActions.setOrientation(stack ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
            for (int i = 0; i < playerActions.getChildCount(); i++) {
                View child = playerActions.getChildAt(i);
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) child.getLayoutParams();
                if (stack) { lp.width = ViewGroup.LayoutParams.MATCH_PARENT; lp.height = Ui.dp(this, 44); lp.weight = 0; lp.setMarginStart(0); lp.topMargin = i == 0 ? 0 : Ui.dp(this, 6); }
                else { lp.width = 0; lp.height = Ui.dp(this, 44); lp.weight = 1; lp.setMarginStart(i == 0 ? 0 : Ui.dp(this, 8)); lp.topMargin = 0; }
                child.setLayoutParams(lp);
            }
        }
    }

    private void showControls() {
        if (!isDirect || directControls == null) return;
        controlsVisible = true;
        directControls.animate().cancel();
        directControls.setVisibility(View.VISIBLE);
        directControls.animate().alpha(1f).setDuration(180).start();
        main.removeCallbacks(hideControlsTask);
        if (player != null && player.isPlaying()) main.postDelayed(hideControlsTask, 3200);
    }

    private void hideControls() {
        if (!isDirect || directControls == null || userSeeking) return;
        controlsVisible = false;
        directControls.animate().cancel();
        directControls.animate().alpha(0f).setDuration(180).withEndAction(() -> { if (!controlsVisible) directControls.setVisibility(View.GONE); }).start();
    }

    private void setKeepScreenOn(boolean keep) {
        if (keep) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private void showProviderFullscreen(View view, WebChromeClient.CustomViewCallback callback) {
        if (view == null || !alive()) {
            if (callback != null) try { callback.onCustomViewHidden(); } catch (Throwable ignored) { }
            return;
        }
        if (providerFullscreenView != null) {
            if (callback != null) try { callback.onCustomViewHidden(); } catch (Throwable ignored) { }
            return;
        }
        FrameLayout container = new FrameLayout(this);
        container.setBackgroundColor(Color.BLACK);
        if (view.getParent() instanceof ViewGroup) ((ViewGroup) view.getParent()).removeView(view);
        container.addView(view, new FrameLayout.LayoutParams(-1, -1));
        providerFullscreenView = container;
        providerFullscreenCallback = callback;
        ViewGroup decor = (ViewGroup) getWindow().getDecorView();
        decor.addView(container, new ViewGroup.LayoutParams(-1, -1));
        infoScroll.setVisibility(View.GONE);
        playerSurface.setVisibility(View.GONE);
        Ui.fullscreenBars(this, true);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        setKeepScreenOn(true);
    }

    private void hideProviderFullscreen() {
        if (providerFullscreenView == null) return;
        try {
            ViewGroup decor = (ViewGroup) getWindow().getDecorView();
            decor.removeView(providerFullscreenView);
        } catch (Throwable ignored) { }
        providerFullscreenView = null;
        WebChromeClient.CustomViewCallback cb = providerFullscreenCallback;
        providerFullscreenCallback = null;
        if (cb != null) try { cb.onCustomViewHidden(); } catch (Throwable ignored) { }
        if (playerSurface != null) playerSurface.setVisibility(View.VISIBLE);
        Ui.fullscreenBars(this, fullscreen);
        if (!fullscreen) setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        applyPlayerLayout();
        setKeepScreenOn(providerPlaying);
    }
}
