package ru.kwmwslsls.tsuyu;

import android.Manifest;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.net.Uri;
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
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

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
    public static final String EXTRA_VARIANTS = "source_variants";
    private static final int REQUEST_NOTIFICATIONS = 4102;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newFixedThreadPool(2);
    private final Runnable historyTick = new Runnable() {
        @Override public void run() {
            if (player != null && player.isPlaying() && !offlinePlayback) {
                saveRemoteHistory(false);
                main.postDelayed(this, 30000);
            }
        }
    };
    private final Runnable hideControlsTask = this::hideControls;
    private final Runnable roomStateRefresh = new Runnable() {
        @Override public void run() {
            if (!roomCode.isEmpty() && !isFinishing()) {
                if (roomStream == null || !roomStream.isRunning()) connectRoomSync();
                main.postDelayed(this, 15000);
            }
        }
    };

    private Title title;
    private volatile String sourceUrl = "";
    private String sourceName = "Источник";
    private String sourceMime = "";
    private String episodeName = "";
    private String roomCode = "";
    private String pendingRoomEpisode = "";
    private int season = 1;
    private int episode = 1;
    private int wantedCutId = -1;
    private boolean offlinePlayback;
    private boolean isDirect;
    private boolean fullscreen;
    private boolean userSeeking;
    private boolean resumePlayback = true;
    private boolean controlsVisible = true;
    private boolean providerPlaying;
    private volatile int webGeneration;
    private volatile String webPageUrl = "";
    private volatile String probedSegment = "";
    private String snifferScript = "";
    private final StreamSniffer sniffer = new StreamSniffer();
    private float zoom = 1f;
    private int optionsGeneration;
    private List<KodikApi.Cut> cuts = new ArrayList<>();
    private List<Title.Variant> siteVariants = new ArrayList<>();
    private final java.util.Set<String> attemptedSources = new java.util.LinkedHashSet<>();
    private boolean fallbackRequested;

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

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        android.util.Log.i("TSUYU", "PlayerActivity onCreate start");
        try {
            title = Title.fromJson(new JSONObject(getIntent().getStringExtra(EXTRA_TITLE) == null
                    ? "{}" : getIntent().getStringExtra(EXTRA_TITLE)));
        } catch (Exception ignored) { title = new Title(); }
        offlinePlayback = getIntent().getBooleanExtra(EXTRA_OFFLINE, false);
        sourceUrl = getIntent().getStringExtra(EXTRA_URL);
        if (sourceUrl == null || sourceUrl.trim().isEmpty()) sourceUrl = title.iframeUrl;
        sourceUrl = normalizeSource(sourceUrl);
        sourceMime = getIntent().getStringExtra(EXTRA_MIME);
        if (sourceMime == null) sourceMime = "";
        season = Math.max(1, getIntent().getIntExtra(EXTRA_SEASON, 1));
        episode = Math.max(1, getIntent().getIntExtra(EXTRA_EPISODE, 1));
        episodeName = getIntent().getStringExtra(EXTRA_EPISODE_TITLE);
        if (episodeName == null || episodeName.trim().isEmpty()) episodeName = title.title;
        wantedCutId = getIntent().getIntExtra(EXTRA_CUT_ID, -1);
        roomCode = getIntent().getStringExtra(EXTRA_ROOM_CODE);
        if (roomCode == null) roomCode = "";
        siteVariants = ProviderApi.immediateVariants(title, season, episode);
        try {
            org.json.JSONArray variants = new org.json.JSONArray(getIntent().getStringExtra(EXTRA_VARIANTS) == null ? "[]" : getIntent().getStringExtra(EXTRA_VARIANTS));
            for (int i = 0; i < variants.length(); i++) {
                JSONObject variant = variants.optJSONObject(i);
                if (variant != null) mergeVariant(Title.Variant.fromJson(variant));
            }
        } catch (Exception ignored) { }
        setContentView(R.layout.activity_player);
        android.util.Log.i("TSUYU", "PlayerActivity layout inflated");
        Ui.edgeToEdge(this, findViewById(R.id.player_root));
        bindViews();
        android.util.Log.i("TSUYU", "PlayerActivity views bound");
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
        loadSource(sourceUrl, sourceName, false, sourceMime);
        android.util.Log.i("TSUYU", "PlayerActivity source loaded");
        showEpisodeChoices();
        android.util.Log.i("TSUYU", "PlayerActivity episodes bound");
        loadSourceOptions();
        UserStore.saveProgress(this, title, season, episode, sourceUrl);
        saveRemoteHistory(false);
        android.util.Log.i("TSUYU", "PlayerActivity onCreate complete");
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
    protected void onStart() {
        super.onStart();
        android.util.Log.i("TSUYU", "PlayerActivity onStart");
    }

    @Override
    protected void onStop() {
        android.util.Log.i("TSUYU", "PlayerActivity onStop finishing=" + isFinishing());
        super.onStop();
    }

    @Override
    public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        android.util.Log.i("TSUYU", "PlayerActivity window focus=" + focused + " finishing=" + isFinishing());
    }

    @Override
    protected void onResume() {
        super.onResume();
        android.util.Log.i("TSUYU", "PlayerActivity onResume");
        if (webView != null) try { webView.onResume(); } catch (Exception | LinkageError ignored) { }
        if (player != null && resumePlayback) player.play();
        if (player != null && player.isPlaying()) { main.removeCallbacks(historyTick); main.postDelayed(historyTick, 30000); }
        connectRoomSync();
    }

    @Override
    protected void onPause() {
        android.util.Log.i("TSUYU", "PlayerActivity onPause finishing=" + isFinishing());
        main.removeCallbacks(historyTick);
        main.removeCallbacks(hideControlsTask);
        main.removeCallbacks(roomStateRefresh);
        if (roomStream != null) { roomStream.close(); roomStream = null; }
        saveRemoteHistory(false);
        syncRoomState(false);
        if (player != null) { resumePlayback = player.isPlaying(); player.pause(); }
        if (webView != null) try { webView.onPause(); } catch (Exception | LinkageError ignored) { }
        setKeepScreenOn(false);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        android.util.Log.i("TSUYU", "PlayerActivity onDestroy finishing=" + isFinishing());
        main.removeCallbacksAndMessages(null);
        if (roomStream != null) { roomStream.close(); roomStream = null; }
        stopWebView();
        releasePlayer();
        io.shutdownNow();
        setKeepScreenOn(false);
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        android.util.Log.i("TSUYU", "PlayerActivity onBackPressed");
        if (providerFullscreenView != null) {
            hideProviderFullscreen();
            return;
        }
        if (fullscreen) {
            exitFullscreen();
            return;
        }
        super.onBackPressed();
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
        nativeButton.setOnClickListener(v -> { Ui.tap(v); openNative(); });
        findViewById(R.id.seek_back).setOnClickListener(v -> seekBy(-10_000));
        findViewById(R.id.seek_forward).setOnClickListener(v -> seekBy(10_000));
        playPause.setOnClickListener(v -> togglePlayback());
        playerView.setOnClickListener(v -> { if (isDirect) showControls(); });
        playerSurface.setOnClickListener(v -> { if (isDirect) showControls(); });
        directControls.setOnClickListener(v -> hideControls());
        setDownloadState();
    }

    private String normalizeSource(String raw) {
        return offlinePlayback && StreamUrl.isLocalFile(raw) ? raw.trim() : StreamUrl.normalize(raw);
    }

    private void loadSource(String url, String label) { loadSource(url, label, false, ""); }

    private void loadSource(String rawUrl, String label, boolean preserveSniff, String mime) {
        String url = normalizeSource(rawUrl);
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
        if (!url.isEmpty()) attemptedSources.add(url);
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
            directControls.setVisibility(View.GONE);
            playerView.setVisibility(View.GONE);
            startWebView(url);
            voiceButton.setText("♫   Озвучка");
            qualityButton.setText("▣   Источник");
        }
        setDownloadState();
        applyPlayerLayout();
    }

    private void createDirectPlayer(String url) {
        releasePlayer();
        try {
            trackSelector = new DefaultTrackSelector(this);
            player = new ExoPlayer.Builder(this)
                    .setTrackSelector(trackSelector)
                    .setMediaSourceFactory(new DefaultMediaSourceFactory(this)
                            .setDataSourceFactory(StreamUrl.isLocalFile(url)
                                    ? new androidx.media3.datasource.DefaultDataSource.Factory(this)
                                    : DownloadCenter.playerDataSource(this, offlinePlayback)))
                    .build();
            playerView.setPlayer(player);
            timeline.setPlayer(player);
            player.addListener(new Player.Listener() {
                @Override public void onPlaybackStateChanged(int state) {
                    android.util.Log.i("TSUYU", "PlayerActivity native state=" + state + " position=" + (player == null ? 0 : player.getCurrentPosition()));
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
                    android.util.Log.i("TSUYU", "PlayerActivity native playing=" + playing + " position=" + (player == null ? 0 : player.getCurrentPosition()));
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
                    android.util.Log.e("TSUYU", "PlayerActivity native playback error", error);
                    loading.setVisibility(View.GONE);
                    setKeepScreenOn(false);
                    if (!tryNextProvider()) Ui.toast(PlayerActivity.this, "Не удалось воспроизвести поток. Попробуйте другой источник.");
                }
            });
            MediaItem.Builder media = new MediaItem.Builder().setUri(Uri.parse(url));
            if (!sourceMime.isEmpty()) media.setMimeType(sourceMime);
            int resume = UserStore.progressSeconds(this, title, season, episode);
            player.setMediaItem(media.build(), resume * 1000L);
            player.prepare();
            player.play();
        } catch (Exception error) {
            loading.setVisibility(View.GONE);
            Ui.toast(this, "Ошибка запуска видеоплеера");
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

    private void startWebView(String url) {
        stopWebView();
        final int generation = ++webGeneration;
        webPageUrl = url;
        try {
            webView = new WebView(this);
            configureWebView(url, generation);
        } catch (Exception | LinkageError error) {
            android.util.Log.e("TSUYU", "WebView initialization failed", error);
            stopWebView();
            loading.setVisibility(View.GONE);
            if (!tryNextProvider()) sourceHint.setText("WebView недоступен. Обновите Android System WebView или выберите другой источник.");
        }
    }

    private void configureWebView(String url, int generation) {
        webView.setBackgroundColor(Color.BLACK);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setSupportZoom(true);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setAllowFileAccessFromFileURLs(false);
        settings.setAllowUniversalAccessFromFileURLs(false);
        settings.setGeolocationEnabled(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setSupportMultipleWindows(false);
        webView.addJavascriptInterface(new StreamBridge(this, generation), "TsuyuBridge");
        snifferScript = readSnifferScript();
        try {
            if (!snifferScript.isEmpty() && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT))
                WebViewCompat.addDocumentStartJavaScript(webView, snifferScript, Collections.singleton("*"));
        } catch (Exception ignored) { }
        webView.setWebViewClient(Build.VERSION.SDK_INT >= 26
                ? new RendererAwareWebClient(generation) : new ProviderWebClient(generation));
        webView.setDownloadListener((downloadUrl, userAgent, contentDisposition, mime, length) -> {
            Map<String, String> headers = new LinkedHashMap<>();
            headers.put("User-Agent", userAgent);
            observeStream(downloadUrl, mime, headers, sourceUrl, generation);
        });
        webView.setWebChromeClient(new WebChromeClient() {
            @Override public void onShowCustomView(View view, CustomViewCallback callback) { showProviderFullscreen(view, callback); }
            @Override public void onHideCustomView() { hideProviderFullscreen(); }
            @Override public boolean onCreateWindow(WebView view, boolean dialog, boolean userGesture, android.os.Message resultMsg) { return false; }
        });
        playerSurface.addView(webView, 0, new FrameLayout.LayoutParams(-1, -1));
        webView.loadUrl(url);
    }

    private class ProviderWebClient extends WebViewClient {
        final int generation;
        ProviderWebClient(int generation) { this.generation = generation; }

        @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
            // Chromium invokes these callbacks off the UI thread; never call WebView methods here.
            try {
                if (request != null && request.getUrl() != null) observeStream(request.getUrl().toString(),
                        StreamSniffer.header(request.getRequestHeaders(), "Accept"), request.getRequestHeaders(), webPageUrl, generation);
            } catch (Exception | LinkageError error) { android.util.Log.w("TSUYU", "PlayerActivity request observation failed", error); }
            return null;
        }
        @Override public WebResourceResponse shouldInterceptRequest(WebView view, String requestUrl) {
            try { observeStream(requestUrl, "", null, webPageUrl, generation); }
            catch (Exception | LinkageError error) { android.util.Log.w("TSUYU", "PlayerActivity request observation failed", error); }
            return null;
        }
        @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            return request == null || request.getUrl() == null || !isSafeHttpUrl(request.getUrl().toString());
        }
        @Override public void onPageStarted(WebView view, String pageUrl, android.graphics.Bitmap favicon) {
            if (webView == view && generation == webGeneration) {
                if (pageUrl != null && !pageUrl.isEmpty()) webPageUrl = pageUrl;
                android.util.Log.i("TSUYU", "PlayerActivity WebView page started: " + pageUrl);
                loading.setVisibility(View.VISIBLE);
            }
        }
        @Override public void onPageFinished(WebView view, String pageUrl) {
            if (webView != view || generation != webGeneration) return;
            if (pageUrl != null && !pageUrl.isEmpty()) webPageUrl = pageUrl;
            android.util.Log.i("TSUYU", "PlayerActivity WebView page finished: " + pageUrl);
            loading.setVisibility(View.GONE);
            injectSniffer(view);
        }
        @Override public void onReceivedError(WebView view, WebResourceRequest request, android.webkit.WebResourceError error) {
            if (webView == view && generation == webGeneration && request != null && request.isForMainFrame()) {
                android.util.Log.w("TSUYU", "PlayerActivity WebView main error: " + (error == null ? -1 : error.getErrorCode()));
                loading.setVisibility(View.GONE);
                if (!tryNextProvider()) sourceHint.setText("Источник не загрузился. Попробуйте сменить озвучку или провайдера.");
            }
        }
        @Override public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse response) {
            if (webView == view && generation == webGeneration && request != null && request.isForMainFrame()
                    && response != null && response.getStatusCode() >= 400) {
                android.util.Log.w("TSUYU", "PlayerActivity WebView HTTP: " + response.getStatusCode() + " " + request.getUrl());
                loading.setVisibility(View.GONE);
                if (!tryNextProvider()) sourceHint.setText("Источник вернул HTTP " + response.getStatusCode() + ". Попробуйте другого провайдера.");
            }
        }
    }

    private final class RendererAwareWebClient extends ProviderWebClient {
        RendererAwareWebClient(int generation) { super(generation); }
        @Override public boolean onRenderProcessGone(WebView view, android.webkit.RenderProcessGoneDetail detail) {
            boolean crashed = detail != null && detail.didCrash();
            android.util.Log.e("TSUYU", "PlayerActivity WebView renderer gone; crashed=" + crashed);
            if (webView != view || generation != webGeneration) return true;
            webGeneration++;
            webView = null;
            try { if (view.getParent() instanceof ViewGroup) ((ViewGroup) view.getParent()).removeView(view); } catch (Exception ignored) { }
            try { view.destroy(); } catch (Exception | LinkageError ignored) { }
            loading.setVisibility(View.GONE);
            if (!tryNextProvider()) sourceHint.setText("Плеер источника остановился. Попробуйте другой источник или перезапустите просмотр.");
            return true;
        }
    }

    private boolean tryNextProvider() {
        if (offlinePlayback || isFinishing() || isDestroyed()) return false;
        fallbackRequested = true;
        List<Title.Variant> options = new ArrayList<>(siteVariants);
        options.addAll(title.variants);
        for (Title.Variant option : options) {
            String url = StreamUrl.normalize(option.url);
            if (url.isEmpty() || attemptedSources.contains(url)) continue;
            fallbackRequested = false;
            sourceHint.setText("Пробуем резервный источник: " + option.title);
            android.util.Log.i("TSUYU", "PlayerActivity fallback: " + option.title + " " + url);
            loadSource(url, option.title);
            return true;
        }
        return false;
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
            boolean changed = sniffer.observe(normalized, mime, safe, fallback == null ? sourceUrl : fallback);
            if (changed) {
                StreamSniffer.Candidate candidate = sniffer.best();
                DownloadCenter.registerHeaders(candidate.url, candidate.headers());
                sourceHint.setText(getString(R.string.download_detected));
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
            observeStream(data.optString("url", ""), data.optString("mime", ""), headers, data.optString("referer", sourceUrl), generation);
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
        webPageUrl = "";
        if (providerFullscreenView != null) hideProviderFullscreen();
        if (webView != null) {
            WebView view = webView;
            webView = null;
            if (view.getParent() instanceof ViewGroup) ((ViewGroup) view.getParent()).removeView(view);
            view.removeJavascriptInterface("TsuyuBridge");
            view.stopLoading();
            view.destroy();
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
        if (offlinePlayback) return;
        if ("kodik".equals(title.backend) || "demo".equals(title.backend) || "collaps".equals(title.backend) || "kinobox".equals(title.backend)) {
            io.execute(() -> {
                List<KodikApi.Cut> found = new ArrayList<>();
                try { found = KodikApi.fetchCuts(title); } catch (Exception ignored) { }
                List<KodikApi.Cut> result = found;
                main.post(() -> {
                    if (isFinishing() || generation != optionsGeneration) return;
                    cuts = result;
                    if (!cuts.isEmpty() && ("Источник".equals(sourceName) || sourceName.trim().isEmpty())) {
                        for (KodikApi.Cut cut : cuts) if (cut.id == wantedCutId) { sourceName = cut.title; break; }
                    }
                    showEpisodeChoices();
                    setDownloadState();
                });
            });
        }
        io.execute(() -> {
            List<Title.Variant> found = new ArrayList<>();
            try { found = ProviderApi.variants(this, title, season, episode); } catch (Exception ignored) { }
            List<Title.Variant> result = found;
            main.post(() -> {
                if (isFinishing() || generation != optionsGeneration) return;
                for (Title.Variant variant : result) mergeVariant(variant);
                if (sourceUrl.isEmpty() && !result.isEmpty()) loadSource(result.get(0).url, result.get(0).title);
                else if (fallbackRequested) tryNextProvider();
                setDownloadState();
            });
        });
    }

    private void mergeVariant(Title.Variant variant) {
        if (variant == null || variant.url == null || variant.url.trim().isEmpty()) return;
        String url = StreamUrl.normalize(variant.url);
        if (url.isEmpty()) return;
        for (Title.Variant current : siteVariants) if (url.equals(StreamUrl.normalize(current.url))) return;
        siteVariants.add(variant);
    }

    private void showEpisodeChoices() {
        Ui.change(episodeChips);
        episodeChips.removeAllViews();
        List<Title.Season> seasons = currentSeasons();
        Title.Season selected = null;
        for (Title.Season s : seasons) if (s.number == season) selected = s;
        if (selected == null && !seasons.isEmpty()) selected = seasons.get(0);
        if (selected != null) season = selected.number;
        final Title.Season chosenSeason = selected;
        findViewById(R.id.player_episodes_heading).setVisibility(
                chosenSeason == null ? View.GONE : View.VISIBLE);
        if (chosenSeason != null) {
            for (Title.Episode item : chosenSeason.episodes) {
                TextView chip = Ui.chip(this, "Серия " + item.number,
                        item.number == episode && chosenSeason.number == season);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                lp.rightMargin = Ui.dp(this, 8);
                chip.setOnClickListener(v -> {
                    Ui.tap(v);
                    season = chosenSeason.number;
                    episode = item.number;
                    episodeName = item.title == null || item.title.trim().isEmpty() ? "Серия " + episode : item.title;
                    String nextUrl = item.url;
                    if (selectedCut() != null) {
                        nextUrl = episodeUrl(selectedCut().url, season, episode);
                        for (Title.Episode candidate : chosenSeason.episodes) if (candidate.number == episode && !candidate.url.trim().isEmpty()) nextUrl = candidate.url;
                    }
                    loadSource(nextUrl, sourceName);
                    showEpisodeChoices();
                    UserStore.saveProgress(this, title, season, episode, nextUrl);
                    saveRemoteHistory(false);
                    syncRoomState(true);
                });
                episodeChips.addView(chip, lp);
            }
        } else {
            findViewById(R.id.player_episodes_heading).setVisibility(View.GONE);
        }
    }

    private List<Title.Season> currentSeasons() {
        KodikApi.Cut cut = selectedCut();
        if (cut != null && !cut.seasons.isEmpty()) return cut.seasons;
        return title.seasons;
    }

    private KodikApi.Cut selectedCut() {
        for (KodikApi.Cut cut : cuts) if (cut.id == wantedCutId) return cut;
        return cuts.isEmpty() ? null : cuts.get(0);
    }

    private String episodeUrl(String base, int seasonNumber, int episodeNumber) {
        if (base == null || base.trim().isEmpty()) return "";
        int hash = base.indexOf('#'); String fragment = hash < 0 ? "" : base.substring(hash); if (hash >= 0) base = base.substring(0, hash);
        int question = base.indexOf('?'); String path = question < 0 ? base : base.substring(0, question); String old = question < 0 ? "" : base.substring(question + 1);
        List<String> parts = new ArrayList<>(); for (String part : old.split("&")) { String name = part.split("=", 2)[0]; if (!part.isEmpty() && !"season".equalsIgnoreCase(name) && !"episode".equalsIgnoreCase(name)) parts.add(part); }
        parts.add("season=" + seasonNumber); parts.add("episode=" + episodeNumber); return path + "?" + android.text.TextUtils.join("&", parts) + fragment;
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
        if (player == null) return;
        try {
            new TrackSelectionDialogBuilder(this, title, player, trackType)
                    .setAllowAdaptiveSelections(trackType == C.TRACK_TYPE_VIDEO)
                    .setShowDisableOption(trackType == C.TRACK_TYPE_TEXT)
                    .build().show();
        } catch (Exception ignored) {
            Ui.toast(this, "В этом потоке нет доступных дорожек для выбора");
        }
    }

    private void showSourceOptions(String titleText) {
        List<String> labels = new ArrayList<>();
        List<String> urls = new ArrayList<>();
        for (KodikApi.Cut cut : cuts) {
            String label = cut.title;
            if (!cut.quality.trim().isEmpty()) label += " · " + cut.quality;
            labels.add(label);
            urls.add(cut.url);
        }
        for (Title.Variant v : siteVariants) {
            if (v.url == null || v.url.trim().isEmpty() || urls.contains(v.url)) continue;
            labels.add(v.title + (v.quality.trim().isEmpty() ? "" : " · " + v.quality));
            urls.add(v.url);
        }
        for (Title.Variant v : title.variants) {
            if (v.url == null || v.url.trim().isEmpty()) continue;
            if (!urls.contains(v.url)) {
                labels.add(v.title + (v.quality.trim().isEmpty() ? "" : " · " + v.quality));
                urls.add(v.url);
            }
        }
        if (labels.isEmpty()) {
            String hint = title.voices.isEmpty()
                    ? "У этого источника нет отдельных дорожек в API. Если плеер предоставляет собственное меню, выберите озвучку или качество внутри видео."
                    : "Встроенный источник поддерживает озвучки: " + android.text.TextUtils.join(", ", title.voices)
                    + ". Переключение дорожки выполняется в меню провайдера.";
            new MaterialAlertDialogBuilder(this).setTitle(titleText).setMessage(hint).setPositiveButton("Понятно", null).show();
            return;
        }
        String[] options = labels.toArray(new String[0]);
        new MaterialAlertDialogBuilder(this).setTitle(titleText).setItems(options, (dialog, which) -> {
            String url = urls.get(which);
            if (url.equals(sourceUrl)) return;
            sourceName = labels.get(which);
            wantedCutId = cuts.size() > which ? cuts.get(which).id : -1;
            episodeName = title.isSeries() ? "Серия " + episode : title.title;
            UserStore.saveProgress(this, title, season, episode, url);
            loadSource(url, sourceName);
            saveRemoteHistory(false);
            syncRoomState(true);
            showEpisodeChoices();
            loadSourceOptions();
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
        io.execute(() -> {
            try { SiteApiClient.saveHistory(this, title, season, episode, position, duration, watched, sourceName); }
            catch (Exception ignored) { }
        });
    }

    private void syncRoomState(boolean playing) {
        if (roomCode == null || roomCode.trim().isEmpty() || UserStore.apiBase(this).isEmpty()) return;
        int position = player == null ? 0 : (int) Math.max(0, player.getCurrentPosition() / 1000);
        io.execute(() -> {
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
        io.execute(() -> {
            SiteApiClient.Room state;
            try { state = SiteApiClient.room(this, code); }
            catch (Exception ignored) { return; }
            if (state == null) return;
            main.post(() -> {
                if (!isFinishing() && code.equals(roomCode)) applyRoomState(state);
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
        if (roomCode == null || roomCode.isEmpty() || isFinishing()) return;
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
        io.execute(() -> {
            String url = "";
            String label = remoteSource == null || remoteSource.trim().isEmpty() ? sourceName : remoteSource;
            try {
                List<Title.Variant> variants = SiteApiClient.playerVariants(this, title, targetSeason, targetEpisode);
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
                if (generation != roomSyncGeneration || isFinishing() || !key.equals(pendingRoomEpisode)) return;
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
        if (nativeButton != null) nativeButton.setVisibility(!isDirect && candidate != null && !sniffer.hasDrm() ? View.VISIBLE : View.GONE);
        if (!isDirect && candidate != null && !sniffer.hasDrm()) sourceHint.setText(getString(R.string.download_detected));
    }

    private void openNative() {
        StreamSniffer.Candidate candidate = sniffer.best();
        if (candidate == null) return;
        DownloadCenter.registerHeaders(candidate.url, candidate.headers());
        loadSource(candidate.url, sourceName, true, candidate.mime);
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
        if (providerFullscreenView != null) {
            callback.onCustomViewHidden();
            return;
        }
        providerFullscreenView = view;
        providerFullscreenCallback = callback;
        ViewGroup decor = (ViewGroup) getWindow().getDecorView();
        decor.addView(view, new ViewGroup.LayoutParams(-1, -1));
        infoScroll.setVisibility(View.GONE);
        playerSurface.setVisibility(View.GONE);
        Ui.fullscreenBars(this, true);
        setKeepScreenOn(true);
    }

    private void hideProviderFullscreen() {
        if (providerFullscreenView == null) return;
        ViewGroup decor = (ViewGroup) getWindow().getDecorView();
        decor.removeView(providerFullscreenView);
        providerFullscreenView = null;
        if (providerFullscreenCallback != null) providerFullscreenCallback.onCustomViewHidden();
        providerFullscreenCallback = null;
        infoScroll.setVisibility(View.VISIBLE);
        playerSurface.setVisibility(View.VISIBLE);
        Ui.fullscreenBars(this, fullscreen);
        setKeepScreenOn(providerPlaying);
    }
}
