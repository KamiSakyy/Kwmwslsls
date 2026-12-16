package ru.kwmwslsls.tsuyu;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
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
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;
import androidx.media3.ui.TrackSelectionDialogBuilder;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class PlayerActivity extends Activity {
    public static final String EXTRA_TITLE = "title_json";
    public static final String EXTRA_URL = "source_url";
    public static final String EXTRA_SEASON = "season";
    public static final String EXTRA_EPISODE = "episode";
    public static final String EXTRA_EPISODE_TITLE = "episode_title";
    public static final String EXTRA_CUT_ID = "cut_id";
    public static final String EXTRA_OFFLINE = "offline";
    public static final String EXTRA_ROOM_CODE = "room_code";
    private static final int REQUEST_NOTIFICATIONS = 4102;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Runnable progressTick = new Runnable() {
        @Override public void run() {
            updateProgress();
            if (player != null && player.isPlaying()) main.postDelayed(this, 1000);
        }
    };
    private final Runnable hideDirectControls = () -> {
        if (player == null || !player.isPlaying() || directControls == null) return;
        directControls.animate().alpha(0f).setDuration(180).withEndAction(() -> {
            if (player != null && player.isPlaying()) directControls.setVisibility(View.GONE);
        }).start();
    };
    private final Runnable roomStateRefresh = new Runnable() {
        @Override public void run() {
            if (!roomCode.isEmpty() && !isFinishing()) {
                refreshRoomState();
                main.postDelayed(this, 12000);
            }
        }
    };

    private Title title;
    private String sourceUrl = "";
    private String detectedStreamUrl = "";
    private String detectedStreamLabel = "";
    private String pendingDownloadUrl = "";
    private String sourceName = "Источник";
    private String episodeName = "";
    private String roomCode = "";
    private String pendingRoomEpisode = "";
    private long lastHistorySync;
    private int season = 1;
    private int episode = 1;
    private int wantedCutId = -1;
    private boolean offlinePlayback;
    private boolean isDirect;
    private boolean fullscreen;
    private boolean userSeeking;
    private float zoom = 1f;
    private int optionsGeneration;
    private List<KodikApi.Cut> cuts = new ArrayList<>();
    private List<Title.Variant> siteVariants = new ArrayList<>();

    private FrameLayout playerSurface;
    private PlayerView playerView;
    private WebView webView;
    private ProgressBar loading;
    private View directControls;
    private ScrollView infoScroll;
    private TextView playerTitle;
    private TextView playerSubtitle;
    private TextView sourceHint;
    private TextView detectedStreamButton;
    private TextView voiceButton;
    private TextView qualityButton;
    private TextView downloadButton;
    private TextView playPause;
    private TextView positionText;
    private TextView durationText;
    private SeekBar seekBar;
    private LinearLayout episodeChips;
    private ExoPlayer player;
    private DefaultTrackSelector trackSelector;
    private View providerFullscreenView;
    private WebChromeClient.CustomViewCallback providerFullscreenCallback;
    private View fullscreenExitButton;
    private int pendingDownloadRequest;
    private int streamDetectionGeneration;
    private int roomSyncGeneration;
    private SiteApiClient.RoomStream roomStream;
    private ScaleGestureDetector scaleGestureDetector;
    private boolean scaleTouchActive;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.BLACK);
        getWindow().setNavigationBarColor(Color.BLACK);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), true);
        try {
            title = Title.fromJson(new JSONObject(getIntent().getStringExtra(EXTRA_TITLE) == null
                    ? "{}" : getIntent().getStringExtra(EXTRA_TITLE)));
        } catch (Exception ignored) { title = new Title(); }
        sourceUrl = getIntent().getStringExtra(EXTRA_URL);
        if (sourceUrl == null || sourceUrl.trim().isEmpty()) sourceUrl = title.iframeUrl;
        season = Math.max(1, getIntent().getIntExtra(EXTRA_SEASON, 1));
        episode = Math.max(1, getIntent().getIntExtra(EXTRA_EPISODE, 1));
        episodeName = getIntent().getStringExtra(EXTRA_EPISODE_TITLE);
        if (episodeName == null || episodeName.trim().isEmpty()) episodeName = title.title;
        wantedCutId = getIntent().getIntExtra(EXTRA_CUT_ID, -1);
        roomCode = getIntent().getStringExtra(EXTRA_ROOM_CODE);
        if (roomCode == null) roomCode = "";
        offlinePlayback = getIntent().getBooleanExtra(EXTRA_OFFLINE, false);
        setContentView(R.layout.activity_player);
        constrainWideLayout();
        bindViews();
        playerSurface.post(this::adjustPlayerSurface);
        scaleGestureDetector = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector detector) {
                if (!isDirect || playerView == null) return false;
                zoom = Math.max(1f, Math.min(2.25f, zoom * detector.getScaleFactor()));
                playerView.setScaleX(zoom);
                playerView.setScaleY(zoom);
                return true;
            }
        });
        loadSource(sourceUrl, sourceName);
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
        main.removeCallbacks(progressTick);
        if (webView != null) webView.onResume();
        if (player != null) {
            player.play();
            setKeepScreenOn(player.isPlaying());
            if (player.isPlaying()) main.post(progressTick);
        }
        if (fullscreen || providerFullscreenView != null) setImmersiveMode(true);
        connectRoomSync();
    }

    @Override
    protected void onPause() {
        main.removeCallbacks(progressTick);
        main.removeCallbacks(hideDirectControls);
        setKeepScreenOn(false);
        main.removeCallbacks(roomStateRefresh);
        if (roomStream != null) { roomStream.close(); roomStream = null; }
        saveRemoteHistory(false);
        syncRoomState(false);
        if (player != null) player.pause();
        if (webView != null) webView.onPause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        main.removeCallbacks(progressTick);
        main.removeCallbacks(hideDirectControls);
        main.removeCallbacks(roomStateRefresh);
        if (roomStream != null) { roomStream.close(); roomStream = null; }
        if (player != null) {
            player.release();
            player = null;
        }
        if (providerFullscreenView != null) {
            ViewGroup decor = (ViewGroup) getWindow().getDecorView();
            decor.removeView(providerFullscreenView);
            providerFullscreenView = null;
            WebChromeClient.CustomViewCallback callback = providerFullscreenCallback;
            providerFullscreenCallback = null;
            if (callback != null) callback.onCustomViewHidden();
        }
        if (webView != null) {
            webView.stopLoading();
            webView.destroy();
            webView = null;
        }
        io.shutdownNow();
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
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
        constrainWideLayout();
        if (fullscreen && providerFullscreenView == null) {
            ViewGroup.LayoutParams lp = playerSurface.getLayoutParams();
            lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
            playerSurface.setLayoutParams(lp);
            if (playerView != null) {
                FrameLayout.LayoutParams videoLp = (FrameLayout.LayoutParams) playerView.getLayoutParams();
                videoLp.width = ViewGroup.LayoutParams.MATCH_PARENT;
                videoLp.height = ViewGroup.LayoutParams.MATCH_PARENT;
                videoLp.gravity = Gravity.CENTER;
                playerView.setLayoutParams(videoLp);
            }
        } else {
            adjustPlayerSurface();
        }
    }

    private void constrainWideLayout() {
        View root = findViewById(R.id.player_root);
        if (root == null || !(root.getLayoutParams() instanceof FrameLayout.LayoutParams)) return;
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) root.getLayoutParams();
        if (getResources().getConfiguration().screenWidthDp >= 600) {
            params.width = Math.min(getResources().getDimensionPixelSize(R.dimen.tablet_page_max_width),
                    getResources().getDisplayMetrics().widthPixels);
            params.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        } else {
            params.width = ViewGroup.LayoutParams.MATCH_PARENT;
            params.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        }
        root.setLayoutParams(params);
    }

    private void bindViews() {
        playerSurface = findViewById(R.id.player_surface);
        playerView = findViewById(R.id.media3_player_view);
        loading = findViewById(R.id.player_loading);
        directControls = findViewById(R.id.direct_controls);
        infoScroll = findViewById(R.id.player_info_scroll);
        playerTitle = findViewById(R.id.player_title);
        playerSubtitle = findViewById(R.id.player_subtitle);
        sourceHint = findViewById(R.id.player_source_hint);
        detectedStreamButton = findViewById(R.id.player_detected_stream);
        voiceButton = findViewById(R.id.player_voice);
        qualityButton = findViewById(R.id.player_quality);
        downloadButton = findViewById(R.id.player_download);
        playPause = findViewById(R.id.play_pause);
        positionText = findViewById(R.id.player_position);
        durationText = findViewById(R.id.player_duration);
        seekBar = findViewById(R.id.player_seekbar);
        episodeChips = findViewById(R.id.player_episode_chips);

        playerTitle.setText(title.title);
        playerSubtitle.setText((title.isSeries() ? "Сезон " + season + " · серия " + episode : title.displayCategory())
                + (episodeName.trim().isEmpty() ? "" : " · " + episodeName));
        findViewById(R.id.player_back).setOnClickListener(v -> finish());
        findViewById(R.id.player_fullscreen).setOnClickListener(v -> enterFullscreen());
        detectedStreamButton.setOnClickListener(v -> { Ui.tap(v); openDetectedStream(); });
        View.OnClickListener controlsToggle = v -> toggleDirectControls();
        playerSurface.setOnClickListener(controlsToggle);
        playerView.setOnClickListener(controlsToggle);
        voiceButton.setOnClickListener(v -> { Ui.tap(v); showAudioOptions(); });
        qualityButton.setOnClickListener(v -> { Ui.tap(v); showQualityOptions(); });
        downloadButton.setOnClickListener(v -> { Ui.tap(v); requestDownload(); });
        findViewById(R.id.seek_back).setOnClickListener(v -> { Ui.tap(v); seekBy(-10_000); });
        findViewById(R.id.seek_forward).setOnClickListener(v -> { Ui.tap(v); seekBy(10_000); });
        playPause.setOnClickListener(v -> { Ui.tap(v); togglePlayback(); });
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser && player != null && player.getDuration() > 0) {
                    positionText.setText(formatTime(player.getDuration() * progress / 1000));
                }
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { userSeeking = true; }
            @Override public void onStopTrackingTouch(SeekBar bar) {
                if (player != null && player.getDuration() > 0) {
                    player.seekTo(player.getDuration() * bar.getProgress() / 1000);
                    syncRoomState(player.isPlaying());
                }
                userSeeking = false;
            }
        });
        detectedStreamButton.setVisibility(View.GONE);
        setDownloadState();
    }

    private void adjustPlayerSurface() {
        if (playerSurface == null || fullscreen || providerFullscreenView != null) return;
        playerSurface.post(() -> {
            if (playerSurface == null || fullscreen || providerFullscreenView != null) return;
            int width = playerSurface.getWidth();
            if (width <= 0) width = getResources().getDisplayMetrics().widthPixels;
            int height = Math.round(width * 9f / 16f);
            boolean landscape = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
            if (landscape) {
                View root = findViewById(R.id.player_root);
                int rootHeight = root == null ? 0 : root.getHeight();
                if (rootHeight <= 0) rootHeight = getResources().getDisplayMetrics().heightPixels;
                height = Math.min(height, Math.round(rootHeight * 0.58f));
            }
            height = Math.max(Ui.dp(this, 168), height);
            ViewGroup.LayoutParams surfaceLp = playerSurface.getLayoutParams();
            surfaceLp.height = height;
            playerSurface.setLayoutParams(surfaceLp);
            if (playerView != null) {
                FrameLayout.LayoutParams videoLp = (FrameLayout.LayoutParams) playerView.getLayoutParams();
                videoLp.width = landscape ? Math.min(width, Math.round(height * 16f / 9f))
                        : ViewGroup.LayoutParams.MATCH_PARENT;
                videoLp.height = ViewGroup.LayoutParams.MATCH_PARENT;
                videoLp.gravity = Gravity.CENTER;
                playerView.setLayoutParams(videoLp);
            }
        });
    }

    private void setKeepScreenOn(boolean keep) {
        if (keep) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private void setImmersiveMode(boolean immersive) {
        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(
                getWindow(), getWindow().getDecorView());
        if (immersive) {
            controller.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            controller.hide(WindowInsetsCompat.Type.statusBars() | WindowInsetsCompat.Type.navigationBars());
        } else {
            controller.show(WindowInsetsCompat.Type.statusBars() | WindowInsetsCompat.Type.navigationBars());
        }
    }

    private void toggleDirectControls() {
        if (!isDirect || directControls == null) return;
        if (directControls.getVisibility() == View.VISIBLE && player != null && player.isPlaying()) {
            main.removeCallbacks(hideDirectControls);
            directControls.animate().alpha(0f).setDuration(160)
                    .withEndAction(() -> directControls.setVisibility(View.GONE)).start();
        } else {
            showDirectControls();
        }
    }

    private void showDirectControls() {
        if (directControls == null) return;
        main.removeCallbacks(hideDirectControls);
        directControls.setVisibility(View.VISIBLE);
        directControls.animate().alpha(1f).setDuration(150).start();
        if (player != null && player.isPlaying()) main.postDelayed(hideDirectControls, 3200);
    }

    private void openDetectedStream() {
        String detected = detectedStreamUrl;
        String label = detectedStreamLabel;
        if (!DownloadCenter.isDirectMediaUrl(detected)) return;
        detectedStreamUrl = "";
        detectedStreamLabel = "";
        loadSource(detected, "Найденный " + (label.isEmpty() ? "поток" : label));
        UserStore.saveProgress(this, title, season, episode, detected);
    }

    private void onStreamDetected(WebView sourceView, int generation, StreamSniffer.Stream stream) {
        if (isFinishing() || sourceView != webView || generation != streamDetectionGeneration || isDirect) return;
        StreamSniffer.Stream current = StreamSniffer.inspect(detectedStreamUrl);
        if (current != null && current.priority() >= stream.priority()) return;
        detectedStreamUrl = stream.url;
        detectedStreamLabel = stream.label();
        detectedStreamButton.setText("Открыть " + stream.label() + " в TSUYU");
        detectedStreamButton.setVisibility(View.VISIBLE);
        sourceHint.setText("В iframe найден " + stream.label()
                + ". Можно открыть встроенным плеером или поставить на загрузку, если источник это разрешает.");
        setDownloadState();
    }

    private void loadSource(String url, String label) {
        if (url == null || url.trim().isEmpty()) {
            loading.setVisibility(View.GONE);
            sourceHint.setText("Источник не передал ссылку для этого эпизода.");
            return;
        }
        if (!isSafeHttpUrl(url)) {
            loading.setVisibility(View.GONE);
            sourceHint.setText("Ссылка на источник не прошла проверку безопасности.");
            Ui.toast(this, "Поддерживаются только HTTPS-источники");
            return;
        }
        sourceUrl = url;
        sourceName = label == null || label.trim().isEmpty() ? "Источник" : label;
        streamDetectionGeneration++;
        detectedStreamUrl = "";
        detectedStreamLabel = "";
        detectedStreamButton.setVisibility(View.GONE);
        main.removeCallbacks(hideDirectControls);
        boolean direct = DownloadCenter.isDirectMediaUrl(url);
        isDirect = direct;
        playerTitle.setText(title.title);
        playerSubtitle.setText((title.isSeries() ? "Сезон " + season + " · серия " + episode : title.displayCategory())
                + (episodeName.trim().isEmpty() ? "" : " · " + episodeName));
        sourceHint.setText(direct
                ? "Поток напрямую · звук и качество управляются в TSUYU"
                : "Встроенный плеер · дорожки и качество доступны в меню источника");
        loading.setVisibility(View.VISIBLE);
        if (direct) {
            stopWebView();
            directControls.setVisibility(View.VISIBLE);
            directControls.setAlpha(1f);
            playerView.setVisibility(View.VISIBLE);
            zoom = 1f;
            playerView.setScaleX(1f);
            playerView.setScaleY(1f);
            playerView.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT);
            playerView.setUseController(false);
            createDirectPlayer(url);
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
        adjustPlayerSurface();
    }

    private void createDirectPlayer(String url) {
        releasePlayer();
        try {
            trackSelector = new DefaultTrackSelector(this);
            player = new ExoPlayer.Builder(this)
                    .setTrackSelector(trackSelector)
                    .setMediaSourceFactory(new DefaultMediaSourceFactory(this)
                            .setDataSourceFactory(DownloadCenter.playerDataSource(this)))
                    .build();
            playerView.setPlayer(player);
            player.addListener(new Player.Listener() {
                @Override public void onPlaybackStateChanged(int state) {
                    if (state == Player.STATE_READY) {
                        loading.setVisibility(View.GONE);
                        adjustPlayerSurface();
                    }
                    if (state == Player.STATE_ENDED) {
                        playPause.setText("▶");
                        saveRemoteHistory(true);
                        syncRoomState(false);
                        showDirectControls();
                    }
                    updateProgress();
                }
                @Override public void onIsPlayingChanged(boolean playing) {
                    playPause.setText(playing ? "Ⅱ" : "▶");
                    setKeepScreenOn(playing);
                    main.removeCallbacks(progressTick);
                    main.removeCallbacks(hideDirectControls);
                    if (playing) {
                        main.post(progressTick);
                        main.postDelayed(hideDirectControls, 3200);
                    } else {
                        showDirectControls();
                    }
                }
                @Override public void onPlayerError(androidx.media3.common.PlaybackException error) {
                    loading.setVisibility(View.GONE);
                    setKeepScreenOn(false);
                    main.removeCallbacks(progressTick);
                    showDirectControls();
                    Ui.toast(PlayerActivity.this, "Не удалось воспроизвести поток");
                }
            });
            player.setMediaItem(MediaItem.fromUri(Uri.parse(url)));
            player.prepare();
            player.play();
        } catch (Exception error) {
            loading.setVisibility(View.GONE);
            Ui.toast(this, "Ошибка запуска видеоплеера");
        }
    }

    private void releasePlayer() {
        main.removeCallbacks(progressTick);
        main.removeCallbacks(hideDirectControls);
        setKeepScreenOn(false);
        if (player != null) {
            player.release();
            player = null;
        }
        if (playerView != null) playerView.setPlayer(null);
        trackSelector = null;
    }

    private void startWebView(String url) {
        stopWebView();
        webView = new WebView(this);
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
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setSupportMultipleWindows(false);
        final int detectionGeneration = streamDetectionGeneration;
        final WebView sourceWebView = webView;
        webView.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return !isSafeHttpUrl(request.getUrl().toString());
            }
            @Override public android.webkit.WebResourceResponse shouldInterceptRequest(
                    WebView view, WebResourceRequest request) {
                StreamSniffer.Stream stream = StreamSniffer.inspect(request.getUrl().toString());
                if (stream != null) main.post(() -> onStreamDetected(view, detectionGeneration, stream));
                return null;
            }
            @Override public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                loading.setVisibility(View.VISIBLE);
            }
            @Override public void onPageFinished(WebView view, String url) {
                loading.setVisibility(View.GONE);
            }
            @Override public void onReceivedError(WebView view, android.webkit.WebResourceRequest request,
                                                 android.webkit.WebResourceError error) {
                if (request.isForMainFrame()) {
                    loading.setVisibility(View.GONE);
                    sourceHint.setText("Источник не загрузился. Попробуйте сменить озвучку или провайдера.");
                }
            }
        });
        webView.setWebChromeClient(new WebChromeClient() {
            @Override public void onShowCustomView(View view, CustomViewCallback callback) {
                showProviderFullscreen(view, callback);
            }
            @Override public void onHideCustomView() { hideProviderFullscreen(); }
            @Override public boolean onCreateWindow(WebView view, boolean dialog, boolean userGesture, android.os.Message resultMsg) {
                return false;
            }
        });
        webView.setDownloadListener((url, userAgent, contentDisposition, mimeType, contentLength) -> {
            StreamSniffer.Stream stream = StreamSniffer.inspect(url);
            if (stream != null) main.post(() -> onStreamDetected(sourceWebView, detectionGeneration, stream));
        });
        playerSurface.addView(webView, 0, new FrameLayout.LayoutParams(-1, -1));
        webView.loadUrl(url);
    }

    private void stopWebView() {
        if (webView != null) {
            if (webView.getParent() instanceof ViewGroup) ((ViewGroup) webView.getParent()).removeView(webView);
            webView.stopLoading();
            webView.destroy();
            webView = null;
        }
    }

    private boolean isSafeHttpUrl(String raw) {
        try {
            Uri uri = Uri.parse(raw);
            String scheme = uri.getScheme();
            return "https".equalsIgnoreCase(scheme) && uri.getHost() != null
                    && uri.getUserInfo() == null;
        } catch (Exception ignored) { return false; }
    }

    private void loadSourceOptions() {
        final int generation = ++optionsGeneration;
        if (offlinePlayback) return;
        if ("kodik".equals(title.backend)) {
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
        } else if (!UserStore.apiBase(this).trim().isEmpty()) {
            io.execute(() -> {
                List<Title.Variant> found = new ArrayList<>();
                try { found = SiteApiClient.playerVariants(this, title, season, episode); } catch (Exception ignored) { }
                List<Title.Variant> result = found;
                main.post(() -> {
                    if (isFinishing() || generation != optionsGeneration) return;
                    siteVariants = result;
                    setDownloadState();
                });
            });
        }
    }

    private void showEpisodeChoices() {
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
        return base + (base.contains("?") ? "&" : "?") + "season=" + seasonNumber + "&episode=" + episodeNumber;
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
            new AlertDialog.Builder(this).setTitle(titleText).setMessage(hint).setPositiveButton("Понятно", null).show();
            return;
        }
        String[] options = labels.toArray(new String[0]);
        new AlertDialog.Builder(this).setTitle(titleText).setItems(options, (dialog, which) -> {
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
        updateProgress();
        syncRoomState(player.isPlaying());
    }

    private void updateProgress() {
        if (player == null) return;
        long duration = player.getDuration();
        long position = player.getCurrentPosition();
        if (duration <= 0) return;
        if (!userSeeking) {
            positionText.setText(formatTime(position));
            durationText.setText(formatTime(duration));
            seekBar.setProgress((int) Math.min(1000, position * 1000 / duration));
        }
        playPause.setText(player.isPlaying() ? "Ⅱ" : "▶");
        long now = System.currentTimeMillis();
        if (now - lastHistorySync > 30000) saveRemoteHistory(false);
    }

    private void saveRemoteHistory(boolean watched) {
        if (title == null || UserStore.apiBase(this).isEmpty() || offlinePlayback) return;
        long positionMs = player == null ? 0 : Math.max(0, player.getCurrentPosition());
        long durationMs = player == null ? 0 : Math.max(0, player.getDuration());
        int position = (int) Math.min(86400, positionMs / 1000);
        int duration = (int) Math.min(86400, durationMs / 1000);
        lastHistorySync = System.currentTimeMillis();
        UserStore.mergeHistoryEntry(this, title, season, episode, position, duration,
                duration > 0 ? (int) Math.min(100, position * 100L / duration) : 1, watched, sourceUrl);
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
        main.postDelayed(roomStateRefresh, 12000);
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

    private String formatTime(long ms) {
        long seconds = Math.max(0, ms / 1000);
        long h = seconds / 3600;
        long m = (seconds % 3600) / 60;
        long s = seconds % 60;
        return h > 0 ? String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s)
                : String.format(Locale.ROOT, "%02d:%02d", m, s);
    }

    private String downloadableUrl() {
        if (DownloadCenter.isDirectMediaUrl(sourceUrl)) return sourceUrl;
        return DownloadCenter.isDirectMediaUrl(detectedStreamUrl) ? detectedStreamUrl : "";
    }

    private void requestDownload() {
        String mediaUrl = downloadableUrl();
        if (mediaUrl.isEmpty()) {
            new AlertDialog.Builder(this)
                    .setTitle("Поток не найден")
                    .setMessage("TSUYU распознаёт прямые HTTPS-ссылки MP4, HLS и DASH, в том числе из iframe. Если плеер использует DRM, MediaSource Extensions, сегменты без манифеста или доступ только по сессионным данным, скачать его нельзя — защита и ограничения источника не обходятся.")
                    .setPositiveButton("Понятно", null).show();
            return;
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            pendingDownloadRequest = 1;
            pendingDownloadUrl = mediaUrl;
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQUEST_NOTIFICATIONS);
            return;
        }
        enqueueDownload(mediaUrl);
    }

    private void enqueueDownload(String mediaUrl) {
        if (!DownloadCenter.isDirectMediaUrl(mediaUrl)) {
            Ui.toast(this, "Ссылка источника больше недоступна");
            return;
        }
        try {
            DownloadCenter.enqueue(this, title, mediaUrl, season, episode);
            Ui.toast(this, "Добавлено в загрузки");
        } catch (Exception error) {
            Ui.toast(this, "Источник не разрешил офлайн-загрузку");
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_NOTIFICATIONS && pendingDownloadRequest == 1) {
            pendingDownloadRequest = 0;
            String mediaUrl = pendingDownloadUrl;
            pendingDownloadUrl = "";
            enqueueDownload(mediaUrl);
        }
    }

    private void setDownloadState() {
        if (downloadButton == null) return;
        boolean available = !downloadableUrl().isEmpty();
        downloadButton.setText(available ? "↓" : "⋯");
        downloadButton.setEnabled(available);
        downloadButton.setAlpha(available ? 1f : 0.58f);
        downloadButton.setContentDescription(available ? "Скачать доступный поток для офлайн-просмотра"
                : "Для этого источника скачивание недоступно");
    }

    private void enterFullscreen() {
        if (fullscreen) return;
        fullscreen = true;
        infoScroll.setVisibility(View.GONE);
        setImmersiveMode(true);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
        ViewGroup.LayoutParams lp = playerSurface.getLayoutParams();
        lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
        playerSurface.setLayoutParams(lp);
        if (playerView != null) {
            FrameLayout.LayoutParams videoLp = (FrameLayout.LayoutParams) playerView.getLayoutParams();
            videoLp.width = ViewGroup.LayoutParams.MATCH_PARENT;
            videoLp.height = ViewGroup.LayoutParams.MATCH_PARENT;
            videoLp.gravity = Gravity.CENTER;
            playerView.setLayoutParams(videoLp);
        }
        if (isDirect) showDirectControls();
        TextView exitButton = Ui.button(this, "×", false);
        fullscreenExitButton = exitButton;
        exitButton.setTextSize(22);
        exitButton.setPadding(0, 0, 0, 0);
        exitButton.setBackground(Ui.rippleBackground(Ui.shape(0xAA101318, 20, this), 20, this));
        FrameLayout.LayoutParams exitLp = new FrameLayout.LayoutParams(Ui.dp(this, 42), Ui.dp(this, 42), Gravity.TOP | Gravity.START);
        exitLp.setMargins(Ui.dp(this, 12), Ui.dp(this, 12), 0, 0);
        playerSurface.addView(fullscreenExitButton, exitLp);
        fullscreenExitButton.setOnClickListener(v -> { Ui.tap(v); exitFullscreen(); });
    }

    private void exitFullscreen() {
        if (!fullscreen) return;
        fullscreen = false;
        if (fullscreenExitButton != null) {
            playerSurface.removeView(fullscreenExitButton);
            fullscreenExitButton = null;
        }
        infoScroll.setVisibility(View.VISIBLE);
        setImmersiveMode(false);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        adjustPlayerSurface();
        if (player != null && player.isPlaying()) main.postDelayed(hideDirectControls, 3200);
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
        setKeepScreenOn(true);
        setImmersiveMode(true);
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
        setKeepScreenOn(false);
        setImmersiveMode(false);
        adjustPlayerSurface();
    }
}
