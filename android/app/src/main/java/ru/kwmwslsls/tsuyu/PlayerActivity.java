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
    private static final int REQUEST_NOTIFICATIONS = 4102;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Runnable progressTick = new Runnable() {
        @Override public void run() {
            updateProgress();
            main.postDelayed(this, 500);
        }
    };

    private Title title;
    private String sourceUrl = "";
    private String sourceName = "Источник";
    private String episodeName = "";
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
    private ScaleGestureDetector scaleGestureDetector;
    private boolean scaleTouchActive;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.BLACK);
        getWindow().setNavigationBarColor(Color.BLACK);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(true);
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
        offlinePlayback = getIntent().getBooleanExtra(EXTRA_OFFLINE, false);
        setContentView(R.layout.activity_player);
        bindViews();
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
        main.post(progressTick);
        if (webView != null) webView.onResume();
        if (player != null) player.play();
    }

    @Override
    protected void onPause() {
        main.removeCallbacks(progressTick);
        if (player != null) player.pause();
        if (webView != null) webView.onPause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        main.removeCallbacks(progressTick);
        if (player != null) {
            player.release();
            player = null;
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
        if (fullscreen && providerFullscreenView == null) {
            ViewGroup.LayoutParams lp = playerSurface.getLayoutParams();
            lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
            playerSurface.setLayoutParams(lp);
        }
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
        voiceButton.setOnClickListener(v -> showAudioOptions());
        qualityButton.setOnClickListener(v -> showQualityOptions());
        downloadButton.setOnClickListener(v -> requestDownload());
        findViewById(R.id.seek_back).setOnClickListener(v -> seekBy(-10_000));
        findViewById(R.id.seek_forward).setOnClickListener(v -> seekBy(10_000));
        playPause.setOnClickListener(v -> togglePlayback());
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser && player != null && player.getDuration() > 0) {
                    positionText.setText(formatTime(player.getDuration() * progress / 1000));
                }
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { userSeeking = true; }
            @Override public void onStopTrackingTouch(SeekBar bar) {
                if (player != null && player.getDuration() > 0) player.seekTo(player.getDuration() * bar.getProgress() / 1000);
                userSeeking = false;
            }
        });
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
                    if (state == Player.STATE_READY) loading.setVisibility(View.GONE);
                    if (state == Player.STATE_ENDED) playPause.setText("▶");
                    updateProgress();
                }
                @Override public void onIsPlayingChanged(boolean playing) {
                    playPause.setText(playing ? "Ⅱ" : "▶");
                }
                @Override public void onPlayerError(androidx.media3.common.PlaybackException error) {
                    loading.setVisibility(View.GONE);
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
        webView.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return !isSafeHttpUrl(request.getUrl().toString());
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
            return "https".equalsIgnoreCase(scheme) && uri.getHost() != null;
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
    }

    private void seekBy(long delta) {
        if (player == null || player.getDuration() <= 0) return;
        player.seekTo(Math.max(0, Math.min(player.getDuration(), player.getCurrentPosition() + delta)));
        Ui.tap(findViewById(R.id.player_surface));
        updateProgress();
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
    }

    private String formatTime(long ms) {
        long seconds = Math.max(0, ms / 1000);
        long h = seconds / 3600;
        long m = (seconds % 3600) / 60;
        long s = seconds % 60;
        return h > 0 ? String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s)
                : String.format(Locale.ROOT, "%02d:%02d", m, s);
    }

    private void requestDownload() {
        if (!DownloadCenter.isDirectMediaUrl(sourceUrl)) {
            new AlertDialog.Builder(this)
                    .setTitle("Источник не отдаёт файл")
                    .setMessage("Скачать можно только прямую MP4/HLS/DASH-ссылку, которую разрешает источник. Встроенные iframe-страницы не скачиваются.")
                    .setPositiveButton("Понятно", null).show();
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
            DownloadCenter.enqueue(this, title, sourceUrl, season, episode);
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
            enqueueDownload();
        }
    }

    private void setDownloadState() {
        if (downloadButton == null) return;
        boolean direct = DownloadCenter.isDirectMediaUrl(sourceUrl);
        downloadButton.setText(direct ? "↓" : "⋯");
        downloadButton.setAlpha(direct ? 1f : 0.65f);
        downloadButton.setContentDescription(direct ? "Скачать для офлайн-просмотра" : "Для этого источника скачивание недоступно");
    }

    private void enterFullscreen() {
        if (fullscreen) return;
        fullscreen = true;
        infoScroll.setVisibility(View.GONE);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
        ViewGroup.LayoutParams lp = playerSurface.getLayoutParams();
        lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
        playerSurface.setLayoutParams(lp);
        TextView exitButton = Ui.button(this, "×", false);
        fullscreenExitButton = exitButton;
        exitButton.setTextSize(22);
        exitButton.setPadding(0, 0, 0, 0);
        exitButton.setBackground(Ui.shape(0xAA101318, 20, this));
        FrameLayout.LayoutParams exitLp = new FrameLayout.LayoutParams(Ui.dp(this, 42), Ui.dp(this, 42), Gravity.TOP | Gravity.START);
        exitLp.setMargins(Ui.dp(this, 12), Ui.dp(this, 12), 0, 0);
        playerSurface.addView(fullscreenExitButton, exitLp);
        fullscreenExitButton.setOnClickListener(v -> exitFullscreen());
    }

    private void exitFullscreen() {
        if (!fullscreen) return;
        fullscreen = false;
        if (fullscreenExitButton != null) {
            playerSurface.removeView(fullscreenExitButton);
            fullscreenExitButton = null;
        }
        infoScroll.setVisibility(View.VISIBLE);
        getWindow().getDecorView().setSystemUiVisibility(0);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        ViewGroup.LayoutParams lp = playerSurface.getLayoutParams();
        lp.height = Ui.dp(this, 226);
        playerSurface.setLayoutParams(lp);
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
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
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
        getWindow().getDecorView().setSystemUiVisibility(0);
    }
}
