package app.circlestudio.creator;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import android.media.MediaMetadataRetriever;

import java.io.File;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** A native, offline video-to-round-message creator. */
public final class MainActivity extends Activity {
    private static final int PICK_VIDEO = 7102;
    private static final int RECORD_VIDEO = 7103;
    private static final int SAVE_OUTPUT = 7104;
    private static final int MAX_CLIP_SECONDS = 60;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService previewWorker = Executors.newSingleThreadExecutor();
    private Bitmap cachedPreviewFrame;
    private Uri cachedPreviewUri;
    private long cachedPreviewTimeMs = -1;
    private final Handler previewHandler = new Handler(Looper.getMainLooper());
    private volatile int previewRequestId;
    private final java.util.concurrent.atomic.AtomicBoolean previewTaskRunning = new java.util.concurrent.atomic.AtomicBoolean(false);
    private volatile long pendingPreviewTimeMs;
    private volatile int pendingPreviewFrame;
    private boolean previewPlaying;
    private long previewPlayStartedAt;
    private long previewPlayOffsetMs;
    private TextView previewPlayButton, mirrorButton, watermarkButton, chatButton;
    private Button sendOriginalButton, sendRenderedButton;
    private android.widget.EditText botTokenInput, chatIdInput;
    private String selectedVideoName = "video.mp4";
    private SeekBar zoomSeek, panXSeek, panYSeek;
    private final Runnable previewTicker = new Runnable() {
        @Override public void run() {
            if (!previewPlaying || selectedVideo == null) return;
            long clipOffset = (System.currentTimeMillis() - previewPlayStartedAt + previewPlayOffsetMs) % Math.max(1, clipDurationMs());
            long atMs = selectedStartMs + clipOffset;
            loadPreviewFrame(atMs, (int)(atMs * 30L / 1000L));
            previewHandler.postDelayed(this, 350);
        }
    };
    private Uri selectedVideo;
    private long durationMs;
    private long selectedStartMs;
    private int clipFrames = 300;
    private static final int OUTPUT_FPS = 20;
    private long clipDurationMs() { return Math.round(clipFrames * 1000.0 / OUTPUT_FPS); }
    private int outputSize = 384;
    private boolean includeAudio = true;
    private boolean mirror = false;
    private boolean watermark = true;
    private boolean chatPreview = false;
    private float cropZoom = 1f, cropPanX = 0f, cropPanY = 0f;
    private float lastTouchX, lastTouchY, lastPinchDistance;
    private ImageView preview;
    private FrameLayout previewContainer;
    private TextView fileLabel, clipLabel, progressLabel, size320, size360, size384, size480, audioButton, createButton, shareButton, saveButton;
    private SeekBar startSeek, durationSeek;
    private ProgressBar progress;
    private File lastOutput;
    private volatile boolean creating;
    private volatile boolean cancelRequested;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(0xff101114);
        getWindow().setNavigationBarColor(0xff101114);
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(true);
        buildUi();
    }

    private void buildUi() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(14), dp(20), dp(18));
        page.setBackgroundColor(0xff101114);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView mark = text("◉", 28, 0xffd7c2ff, true);
        top.addView(mark, box(42, 42));
        LinearLayout brand = new LinearLayout(this);
        brand.setOrientation(LinearLayout.VERTICAL);
        brand.setPadding(dp(10), 0, 0, 0);
        brand.addView(text("КРУЖОК", 19, 0xfff1eff6, true));
        brand.addView(text("Видео → видеосообщение", 12, 0xffaaaab4, false));
        top.addView(brand, new LinearLayout.LayoutParams(0, -2, 1));
        page.addView(top);

        TextView intro = text("Выберите видео в Галерее или Google Фото, отметьте фрагмент и создайте круговое видеосообщение. Готовый MP4 можно сразу отправить в Telegram.", 14, 0xffc5c3cd, false);
        intro.setLineSpacing(dp(3), 1f);
        LinearLayout.LayoutParams introLp = new LinearLayout.LayoutParams(-1, -2);
        introLp.setMargins(0, dp(16), 0, dp(14));
        page.addView(intro, introLp);

        FrameLayout stage = new FrameLayout(this);
        stage.setBackground(roundRect(0xff1a1b20, 20, 0xff303139));
        stage.setClipToOutline(true);
        LinearLayout stageContent = new LinearLayout(this);
        stageContent.setOrientation(LinearLayout.VERTICAL);
        stageContent.setGravity(Gravity.CENTER_HORIZONTAL);
        stageContent.setPadding(dp(18), dp(20), dp(18), dp(18));

        FrameLayout circleWrap = new FrameLayout(this);
        previewContainer = circleWrap;
        circleWrap.setBackground(roundRect(0xff25262d, 180, 0xff474851));
        if (Build.VERSION.SDK_INT >= 21) {
            circleWrap.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View view, Outline outline) {
                    if (chatPreview) outline.setRect(0, 0, view.getWidth(), view.getHeight());
                    else outline.setOval(0, 0, view.getWidth(), view.getHeight());
                }
            });
            circleWrap.setClipToOutline(true);
        }
        preview = new ImageView(this);
        preview.setScaleType(ImageView.ScaleType.CENTER_CROP);
        preview.setClickable(true);
        preview.setFocusable(true);
        preview.setOnTouchListener((view, event) -> {
            switch (event.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    view.getParent().requestDisallowInterceptTouchEvent(true);
                    lastTouchX = event.getX(); lastTouchY = event.getY();
                    return true;
                case android.view.MotionEvent.ACTION_POINTER_DOWN:
                    if (event.getPointerCount() >= 2) lastPinchDistance = pointerDistance(event);
                    return true;
                case android.view.MotionEvent.ACTION_MOVE:
                    if (event.getPointerCount() >= 2) {
                        float distance = pointerDistance(event);
                        if (lastPinchDistance > 0) cropZoom = Math.max(1f, Math.min(4f, cropZoom * distance / lastPinchDistance));
                        lastPinchDistance = distance;
                    } else {
                        float dx = event.getX() - lastTouchX, dy = event.getY() - lastTouchY;
                        cropPanX = Math.max(-1f, Math.min(1f, cropPanX - dx * 2f / Math.max(1, view.getWidth())));
                        cropPanY = Math.max(-1f, Math.min(1f, cropPanY - dy * 2f / Math.max(1, view.getHeight())));
                        lastTouchX = event.getX(); lastTouchY = event.getY();
                    }
                    refreshPreview();
                    return true;
                case android.view.MotionEvent.ACTION_POINTER_UP:
                    int lifted = event.getActionIndex();
                    int remaining = lifted == 0 ? 1 : 0;
                    if (event.getPointerCount() > 1) {
                        lastTouchX = event.getX(remaining); lastTouchY = event.getY(remaining);
                    }
                    lastPinchDistance = 0; return true;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    view.getParent().requestDisallowInterceptTouchEvent(false);
                    lastPinchDistance = 0; refreshPreview(); return true;
            }
            return true;
        });
        circleWrap.addView(preview, new FrameLayout.LayoutParams(-1, -1));
        TextView empty = text("▶", 34, 0xffe6defa, true);
        empty.setGravity(Gravity.CENTER);
        circleWrap.addView(empty, new FrameLayout.LayoutParams(-1, -1));
        circleWrap.setTag(empty);
        stageContent.addView(circleWrap, box(232, 232));

        TextView badge = text("384 / 320 / 360 / 480  ·  1:1  ·  MP4", 12, 0xffd7c2ff, true);
        badge.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(-1, -2);
        badgeLp.setMargins(0, dp(14), 0, 0);
        stageContent.addView(badge, badgeLp);
        previewPlayButton = text("▶  Предпросмотр", 13, 0xfff1eff6, true);
        previewPlayButton.setGravity(Gravity.CENTER);
        previewPlayButton.setBackground(roundRect(0xff292a31, 12, 0xff45464f));
        previewPlayButton.setPadding(dp(18), dp(10), dp(18), dp(10));
        previewPlayButton.setOnClickListener(v -> togglePreview());
        LinearLayout.LayoutParams previewPlayLp = new LinearLayout.LayoutParams(-2, -2);
        previewPlayLp.setMargins(0, dp(10), 0, 0);
        stageContent.addView(previewPlayButton, previewPlayLp);
        stage.addView(stageContent, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams stageLp = new LinearLayout.LayoutParams(-1, dp(330));
        stageLp.setMargins(0, 0, 0, dp(14));
        page.addView(stage, stageLp);

        fileLabel = text("Видео ещё не выбрано", 13, 0xffc5c3cd, true);
        fileLabel.setSingleLine(true);
        fileLabel.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        page.addView(fileLabel);

        Button pick = button("Выбрать видео", true);
        pick.setOnClickListener(v -> pickVideo());
        LinearLayout.LayoutParams pickLp = new LinearLayout.LayoutParams(-1, dp(50));
        pickLp.setMargins(0, dp(10), 0, dp(12));
        page.addView(pick, pickLp);
        Button record = button("Снять кружок на камеру", false);
        record.setOnClickListener(v -> recordCameraVideo());
        LinearLayout.LayoutParams recordLp = new LinearLayout.LayoutParams(-1, dp(48));
        recordLp.setMargins(0, 0, 0, dp(12));
        page.addView(record, recordLp);

        LinearLayout botPanel = new LinearLayout(this);
        botPanel.setOrientation(LinearLayout.VERTICAL);
        botPanel.setPadding(dp(12), dp(10), dp(12), dp(12));
        botPanel.setBackground(roundRect(0xff1a1b20, 14, 0xff393a43));
        botPanel.addView(text("Отправка видеосообщения через Telegram-бота", 14, 0xfff1eff6, true));
        TextView botHint = text("Интернет используется только при отправке. Оригинал уйдёт без изменений; второй вариант отправляет готовый кружок. Бот должен быть запущен в чате получателя.", 12, 0xffaaaab4, false);
        botHint.setMaxLines(4);
        botPanel.addView(botHint);
        botTokenInput = editText("Токен Telegram-бота (не сохраняется)", true);
        LinearLayout.LayoutParams tokenLp = new LinearLayout.LayoutParams(-1, dp(48));
        tokenLp.setMargins(0, dp(7), 0, 0);
        botPanel.addView(botTokenInput, tokenLp);
        chatIdInput = editText("chat_id получателя", false);
        LinearLayout.LayoutParams chatLp = new LinearLayout.LayoutParams(-1, dp(48));
        chatLp.setMargins(0, dp(7), 0, 0);
        botPanel.addView(chatIdInput, chatLp);
        sendOriginalButton = button("Отправить оригинал без изменений", true);
        sendOriginalButton.setEnabled(false);
        sendOriginalButton.setOnClickListener(v -> sendVideoNote(true));
        LinearLayout.LayoutParams sendOriginalLp = new LinearLayout.LayoutParams(-1, dp(48));
        sendOriginalLp.setMargins(0, dp(8), 0, 0);
        botPanel.addView(sendOriginalButton, sendOriginalLp);
        sendRenderedButton = button("Отправить созданный кружок", false);
        sendRenderedButton.setEnabled(false);
        sendRenderedButton.setOnClickListener(v -> sendVideoNote(false));
        LinearLayout.LayoutParams sendRenderedLp = new LinearLayout.LayoutParams(-1, dp(48));
        sendRenderedLp.setMargins(0, dp(7), 0, 0);
        botPanel.addView(sendRenderedButton, sendRenderedLp);
        LinearLayout.LayoutParams botPanelLp = new LinearLayout.LayoutParams(-1, -2);
        botPanelLp.setMargins(0, 0, 0, dp(12));
        page.addView(botPanel, botPanelLp);

        LinearLayout sizeRow = new LinearLayout(this);
        sizeRow.setGravity(Gravity.CENTER_VERTICAL);
        sizeRow.addView(text("Размер", 12, 0xffc5c3cd, true), new LinearLayout.LayoutParams(0, -2, 1));
        size320 = text("320", 12, 0xfff1eff6, true);
        size360 = text("360", 12, 0xffc5c3cd, true);
        size384 = text("384", 12, 0xfff1eff6, true);
        size480 = text("480", 12, 0xffc5c3cd, true);
        styleChoice(size320, false); styleChoice(size360, false); styleChoice(size384, true); styleChoice(size480, false);
        size320.setOnClickListener(v -> setSize(320));
        size360.setOnClickListener(v -> setSize(360));
        size384.setOnClickListener(v -> setSize(384));
        size480.setOnClickListener(v -> setSize(480));
        sizeRow.addView(size320); sizeRow.addView(size360); sizeRow.addView(size384); sizeRow.addView(size480);
        page.addView(sizeRow);

        TextView cropTitle = text("Кадрирование · масштаб 1×", 12, 0xffc5c3cd, true);
        LinearLayout.LayoutParams cropTitleLp = new LinearLayout.LayoutParams(-1, -2);
        cropTitleLp.setMargins(0, dp(10), 0, 0);
        page.addView(cropTitle, cropTitleLp);
        zoomSeek = new SeekBar(this);
        zoomSeek.setMax(300);
        zoomSeek.setProgressTintList(android.content.res.ColorStateList.valueOf(0xffd7c2ff));
        zoomSeek.setThumbTintList(android.content.res.ColorStateList.valueOf(0xffd7c2ff));
        zoomSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int v, boolean user) { cropZoom = 1f + v / 100f; cropTitle.setText(String.format(Locale.US, "Кадрирование · масштаб %.2f×", cropZoom)); if (user) refreshPreview(); }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        });
        page.addView(zoomSeek);

        LinearLayout optionRow = new LinearLayout(this);
        optionRow.setGravity(Gravity.CENTER_VERTICAL);
        mirrorButton = optionChip("Зеркало: выкл.");
        watermarkButton = optionChip("Самолёт: вкл.");
        chatButton = optionChip("Вид: круг");
        optionRow.addView(mirrorButton, new LinearLayout.LayoutParams(0, dp(42), 1));
        optionRow.addView(watermarkButton, new LinearLayout.LayoutParams(0, dp(42), 1));
        optionRow.addView(chatButton, new LinearLayout.LayoutParams(0, dp(42), 1));
        page.addView(optionRow);
        mirrorButton.setOnClickListener(v -> { mirror = !mirror; mirrorButton.setText(mirror ? "Зеркало: вкл." : "Зеркало: выкл."); refreshPreview(); });
        watermarkButton.setOnClickListener(v -> { watermark = !watermark; watermarkButton.setText(watermark ? "Самолёт: вкл." : "Самолёт: выкл."); refreshPreview(); });
        chatButton.setOnClickListener(v -> { chatPreview = !chatPreview; chatButton.setText(chatPreview ? "Вид: файл" : "Вид: круг"); previewContainer.invalidateOutline(); });
        TextView resetCrop = text("Сбросить кадрирование", 12, 0xffd7c2ff, true);
        resetCrop.setGravity(Gravity.CENTER);
        resetCrop.setPadding(0, dp(6), 0, dp(6));
        resetCrop.setOnClickListener(v -> { cropZoom=1f; cropPanX=0f; cropPanY=0f; zoomSeek.setProgress(0); refreshPreview(); });
        page.addView(resetCrop);

        clipLabel = text("Фрагмент: 10 секунд · начало 0:00", 12, 0xffaaaab4, false);
        LinearLayout.LayoutParams clipLabelLp = new LinearLayout.LayoutParams(-1, -2);
        clipLabelLp.setMargins(0, dp(12), 0, dp(1));
        page.addView(clipLabel, clipLabelLp);
        startSeek = new SeekBar(this);
        startSeek.setMax(1);
        startSeek.setProgressTintList(android.content.res.ColorStateList.valueOf(0xffd7c2ff));
        startSeek.setThumbTintList(android.content.res.ColorStateList.valueOf(0xffd7c2ff));
        startSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar seekBar, int value, boolean user) {
                selectedStartMs = Math.round(value * 1000.0 / OUTPUT_FPS);
                updateClipText();
                if (user && !previewPlaying) loadPreviewFrame(selectedStartMs, (int)(selectedStartMs * 30L / 1000L));
            }
            public void onStartTrackingTouch(SeekBar seekBar) {}
            public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        page.addView(startSeek);

        LinearLayout durationRow = new LinearLayout(this);
        durationRow.setGravity(Gravity.CENTER_VERTICAL);
        durationRow.addView(text("Длительность", 12, 0xffaaaab4, false), new LinearLayout.LayoutParams(0, -2, 1));
        TextView durationValue = text("10.0 с", 12, 0xfff1eff6, true);
        durationRow.addView(durationValue);
        page.addView(durationRow);
        durationSeek = new SeekBar(this);
        durationSeek.setMax(MAX_CLIP_SECONDS * OUTPUT_FPS - 15);
        durationSeek.setProgress(300 - 15);
        durationSeek.setProgressTintList(android.content.res.ColorStateList.valueOf(0xffd7c2ff));
        durationSeek.setThumbTintList(android.content.res.ColorStateList.valueOf(0xffd7c2ff));
        durationSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar seekBar, int value, boolean user) {
                clipFrames = value + 15;
                durationValue.setText(String.format(Locale.US, "%.1f с", clipDurationMs() / 1000.0));
                updateClipText();
                updateStartLimit();
            }
            public void onStartTrackingTouch(SeekBar seekBar) {}
            public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        page.addView(durationSeek);

        audioButton = text("♫  Звук: включён", 13, 0xffc5c3cd, true);
        audioButton.setPadding(dp(10), dp(9), dp(10), dp(9));
        audioButton.setBackground(roundRect(0xff1a1b20, 10, 0xff393a43));
        audioButton.setOnClickListener(v -> {
            includeAudio = !includeAudio;
            audioButton.setText(includeAudio ? "♫  Звук: включён" : "♫  Без звука");
            audioButton.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK);
        });
        LinearLayout.LayoutParams audioLp = new LinearLayout.LayoutParams(-2, -2);
        audioLp.setMargins(0, dp(8), 0, dp(8));
        page.addView(audioButton, audioLp);

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(0xffd7c2ff));
        progress.setVisibility(View.GONE);
        page.addView(progress, new LinearLayout.LayoutParams(-1, dp(4)));
        progressLabel = text("", 12, 0xffaaaab4, false);
        page.addView(progressLabel);

        createButton = text("Создать кружок", 15, 0xff24163f, true);
        createButton.setGravity(Gravity.CENTER);
        createButton.setBackground(roundRect(0xffd7c2ff, 14, 0xffd7c2ff));
        createButton.setOnClickListener(v -> { if (creating) cancelRequested = true; else createVideo(); });
        LinearLayout.LayoutParams createLp = new LinearLayout.LayoutParams(-1, dp(52));
        createLp.setMargins(0, dp(5), 0, dp(8));
        page.addView(createButton, createLp);
        shareButton = text("Поделиться готовым видео", 14, 0xfff1eff6, true);
        shareButton.setGravity(Gravity.CENTER);
        shareButton.setBackground(roundRect(0xff292a31, 14, 0xff45464f));
        shareButton.setVisibility(View.GONE);
        shareButton.setOnClickListener(v -> shareOutput());
        page.addView(shareButton, new LinearLayout.LayoutParams(-1, dp(48)));
        saveButton = text("Сохранить в файл…", 14, 0xfff1eff6, true);
        saveButton.setGravity(Gravity.CENTER);
        saveButton.setBackground(roundRect(0xff292a31, 14, 0xff45464f));
        saveButton.setVisibility(View.GONE);
        saveButton.setOnClickListener(v -> saveOutput());
        LinearLayout.LayoutParams saveLp = new LinearLayout.LayoutParams(-1, dp(48));
        saveLp.setMargins(0, dp(7), 0, 0);
        page.addView(saveButton, saveLp);

        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.addView(page, new android.widget.ScrollView.LayoutParams(-1, -2));
        setContentView(scroll);
        updateClipText();
    }

    private void recordCameraVideo() {
        Intent intent = new Intent(MediaStore.ACTION_VIDEO_CAPTURE);
        intent.putExtra(MediaStore.EXTRA_DURATION_LIMIT, MAX_CLIP_SECONDS);
        intent.putExtra(MediaStore.EXTRA_VIDEO_QUALITY, 1);
        try { startActivityForResult(intent, RECORD_VIDEO); }
        catch (Exception e) { toast("На устройстве нет приложения камеры для записи видео"); }
    }

    private void pickVideo() {
        Intent intent;
        if (Build.VERSION.SDK_INT >= 33) {
            intent = new Intent(MediaStore.ACTION_PICK_IMAGES);
            intent.setType("video/*");
        } else {
            intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("video/*");
        }
        try { startActivityForResult(intent, PICK_VIDEO); }
        catch (Exception e) {
            Intent fallback = new Intent(Intent.ACTION_GET_CONTENT);
            fallback.setType("video/*");
            startActivityForResult(Intent.createChooser(fallback, "Выберите видео"), PICK_VIDEO);
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == SAVE_OUTPUT) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null && lastOutput != null) {
                Uri destination = data.getData();
                worker.execute(() -> {
                    try (java.io.InputStream in = new java.io.FileInputStream(lastOutput);
                         java.io.OutputStream out = getContentResolver().openOutputStream(destination, "wt")) {
                        if (out == null) throw new IllegalStateException("Не удалось открыть файл назначения");
                        byte[] buffer = new byte[64 * 1024]; int n;
                        while ((n = in.read(buffer)) > 0) out.write(buffer, 0, n);
                        runOnUiThread(() -> toast("MP4 сохранён"));
                    } catch (Exception e) { runOnUiThread(() -> toast("Не удалось сохранить: " + safe(e))); }
                });
            }
            return;
        }
        if ((requestCode != PICK_VIDEO && requestCode != RECORD_VIDEO) || resultCode != RESULT_OK || data == null || data.getData() == null) return;
        selectedVideo = data.getData();
        cropZoom = 1f; cropPanX = 0f; cropPanY = 0f; mirror = false; watermark = true;
        if (zoomSeek != null) zoomSeek.setProgress(0);
        if (mirrorButton != null) mirrorButton.setText("Зеркало: выкл.");
        if (watermarkButton != null) watermarkButton.setText("Самолёт: вкл.");
        try {
            MediaMetadataRetriever retriever = new MediaMetadataRetriever();
            retriever.setDataSource(this, selectedVideo);
            String raw = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            durationMs = raw == null ? 0 : Long.parseLong(raw);
            retriever.release();
            CircleComposer.resetPreviewTemporal();
            String name = "Выбранное видео";
            try (android.database.Cursor cursor = getContentResolver().query(selectedVideo, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (nameIndex >= 0) name = cursor.getString(nameIndex);
                }
            } catch (Exception ignored) {}
            selectedVideoName = name == null || name.trim().isEmpty() ? "video.mp4" : name;
            sendOriginalButton.setEnabled(true);
            fileLabel.setText(name + "  ·  " + formatTime(durationMs));
            int availableFrames = Math.max(15, (int)Math.min(MAX_CLIP_SECONDS * OUTPUT_FPS, durationMs * OUTPUT_FPS / 1000L));
            clipFrames = Math.min(clipFrames, availableFrames);
            durationSeek.setProgress(clipFrames - 15);
            long maxStart = Math.max(0, durationMs - clipDurationMs());
            startSeek.setMax((int)Math.min(Integer.MAX_VALUE, maxStart * OUTPUT_FPS / 1000L));
            selectedStartMs = 0;
            startSeek.setProgress(0);
            updateStartLimit();
            shareButton.setVisibility(View.GONE);
            saveButton.setVisibility(View.GONE);
            lastOutput = null;
            sendRenderedButton.setEnabled(false);
            updateClipText();
            loadPreviewFrame(selectedStartMs, 0);
        } catch (Exception e) {
            selectedVideo = null;
            toast("Не удалось открыть видео: " + safe(e));
        }
    }

    private void setSize(int value) {
        outputSize = value;
        styleChoice(size320, value == 320);
        styleChoice(size360, value == 360);
        styleChoice(size384, value == 384);
        styleChoice(size480, value == 480);
        if (selectedVideo != null) refreshPreview();
    }

    private void styleChoice(TextView view, boolean selected) {
        view.setPadding(dp(11), dp(8), dp(11), dp(8));
        view.setTextColor(selected ? 0xffd7c2ff : 0xffc5c3cd);
        view.setBackground(roundRect(selected ? 0xff292330 : 0xff1a1b20, 9, selected ? 0xff755fa0 : 0xff393a43));
        LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) view.getLayoutParams();
        if (p != null) p.setMargins(dp(5), 0, 0, 0);
    }

    private void refreshPreview() {
        if (selectedVideo != null) loadPreviewFrame(selectedStartMs, (int)(selectedStartMs * 30L / 1000L));
    }

    private void togglePreview() {
        if (selectedVideo == null) { toast("Сначала выберите видео"); return; }
        previewPlaying = !previewPlaying;
        if (previewPlaying) {
            previewPlayOffsetMs = 0;
            previewPlayStartedAt = System.currentTimeMillis();
            previewPlayButton.setText("Ⅱ  Пауза");
            previewTicker.run();
        } else {
            previewPlayButton.setText("▶  Предпросмотр");
            previewHandler.removeCallbacks(previewTicker);
            loadPreviewFrame(selectedStartMs, (int)(selectedStartMs * 30L / 1000L));
        }
    }

    private void loadPreviewFrame(long timeMs, int frame) {
        if (selectedVideo == null) return;
        pendingPreviewTimeMs = Math.max(0, timeMs);
        pendingPreviewFrame = frame;
        previewRequestId++;
        schedulePreviewRender();
    }

    private void schedulePreviewRender() {
        if (!previewTaskRunning.compareAndSet(false, true)) return;
        previewWorker.execute(() -> {
            while (true) {
                final int request = previewRequestId;
                final Uri sourceUri = selectedVideo;
                final long timeMs = pendingPreviewTimeMs;
                final int frame = pendingPreviewFrame;
                final int size = outputSize;
                final float zoom = cropZoom, panX = cropPanX, panY = cropPanY;
                final boolean flip = mirror, drawWatermark = watermark;
                Bitmap result = null;
                try {
                    if (sourceUri == null) {
                        previewTaskRunning.set(false);
                        return;
                    }
                    if (cachedPreviewFrame == null || !sourceUri.equals(cachedPreviewUri) || timeMs != cachedPreviewTimeMs) {
                        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
                        Bitmap decoded;
                        retriever.setDataSource(this, sourceUri);
                        try { decoded = retriever.getFrameAtTime(timeMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST); }
                        finally { retriever.release(); }
                        if (cachedPreviewFrame != null && !cachedPreviewFrame.isRecycled()) cachedPreviewFrame.recycle();
                        cachedPreviewFrame = decoded;
                        cachedPreviewUri = sourceUri;
                        cachedPreviewTimeMs = timeMs;
                    }
                    if (cachedPreviewFrame != null) {
                        result = CircleComposer.createPreview(this, cachedPreviewFrame, size, frame, zoom, panX, panY, flip, drawWatermark);
                    }
                } catch (Exception ignored) { }
                if (result != null) {
                    final Bitmap rendered = result;
                    runOnUiThread(() -> {
                        if (request == previewRequestId && !isFinishing()) {
                            preview.setImageBitmap(rendered);
                            View placeholder = (View)((FrameLayout)preview.getParent()).getTag();
                            if (placeholder != null) placeholder.setVisibility(View.GONE);
                        } else rendered.recycle();
                    });
                }
                if (request == previewRequestId) {
                    previewTaskRunning.set(false);
                    if (request != previewRequestId) schedulePreviewRender();
                    return;
                }
            }
        });
    }

    private void createVideo() {
        if (selectedVideo == null) { pickVideo(); return; }
        creating = true;
        cancelRequested = false;
        createButton.setText("Отменить создание");
        createButton.setAlpha(.8f);
        progress.setVisibility(View.VISIBLE);
        progress.setProgress(0);
        progressLabel.setText("Подготавливаем кадры…");
        shareButton.setVisibility(View.GONE);
        worker.execute(() -> {
            try {
                File output = new File(new File(getCacheDir(), "roundouts"), "round_" + System.currentTimeMillis() + ".mp4");
                CircleComposer.compose(this, selectedVideo, output, outputSize, selectedStartMs, clipDurationMs(), includeAudio,
                    cropZoom, cropPanX, cropPanY, mirror, watermark, () -> cancelRequested,
                    (value, message) -> runOnUiThread(() -> {
                        progress.setProgress(value);
                        progressLabel.setText(message);
                    }));
                lastOutput = output;
                runOnUiThread(() -> {
                    creating = false;
                    createButton.setText("Создать кружок");
                    createButton.setAlpha(1f);
                    progress.setProgress(100);
                    progressLabel.setText("Готово · " + formatBytes(output.length()) + " · MP4");
                    shareButton.setVisibility(View.VISIBLE);
                    saveButton.setVisibility(View.VISIBLE);
                    sendRenderedButton.setEnabled(true);
                    toast("Кружок готов");
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    creating = false;
                    createButton.setText("Создать кружок");
                    createButton.setAlpha(1f);
                    if (e instanceof java.util.concurrent.CancellationException) {
                        progressLabel.setText("Создание отменено");
                    } else {
                        progressLabel.setText("Не удалось обработать видео");
                        toast("Ошибка создания: " + safe(e));
                    }
                });
            }
        });
    }

    private void saveOutput() {
        if (lastOutput == null || !lastOutput.exists()) return;
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("video/mp4");
        intent.putExtra(Intent.EXTRA_TITLE, "krugochek.mp4");
        try { startActivityForResult(intent, SAVE_OUTPUT); }
        catch (Exception e) { toast("Не удалось открыть сохранение файла"); }
    }

    private void sendVideoNote(boolean original) {
        Uri inputUri = selectedVideo;
        File rendered = lastOutput;
        if (original && inputUri == null) { toast("Сначала выберите видео"); return; }
        if (!original && (rendered == null || !rendered.exists())) { toast("Сначала создайте кружок"); return; }
        String token = botTokenInput.getText().toString().trim();
        String chatId = chatIdInput.getText().toString().trim();
        if (!token.matches("[0-9]+:[A-Za-z0-9_-]{20,}")) { toast("Проверьте токен бота"); return; }
        if (chatId.isEmpty()) { toast("Введите chat_id получателя"); return; }
        Button button = original ? sendOriginalButton : sendRenderedButton;
        String oldLabel = button.getText().toString();
        button.setEnabled(false);
        button.setText("Отправляем…");
        worker.execute(() -> {
            String result;
            try {
                boolean ok = postVideoNote(token, chatId, inputUri, rendered, original ? selectedVideoName : "krugochek.mp4", original);
                result = ok ? "Видеосообщение отправлено" : "Telegram не принял видео. Проверьте формат, chat_id и права бота.";
            } catch (Exception e) {
                result = "Не удалось отправить. Проверьте соединение, токен, chat_id и формат файла.";
            }
            String finalResult = result;
            runOnUiThread(() -> {
                button.setEnabled(original ? selectedVideo != null : lastOutput != null && lastOutput.exists());
                button.setText(oldLabel);
                toast(finalResult);
            });
        });
    }

    private boolean postVideoNote(String token, String chatId, Uri inputUri, File rendered,
                                  String fileName, boolean original) throws Exception {
        String boundary = "----RoundVideoStudio" + java.util.UUID.randomUUID().toString().replace("-", "");
        java.net.HttpURLConnection connection = (java.net.HttpURLConnection)
                new java.net.URL("https://api.telegram.org/bot" + token + "/sendVideoNote").openConnection();
        connection.setRequestMethod("POST");
        connection.setDoOutput(true);
        connection.setConnectTimeout(20_000);
        connection.setReadTimeout(180_000);
        connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
        connection.setRequestProperty("Accept", "application/json");
        connection.setChunkedStreamingMode(64 * 1024);
        try {
            try (java.io.OutputStream out = connection.getOutputStream()) {
                writeMultipartField(out, boundary, "chat_id", chatId);
                String safeName = (fileName == null ? "video.mp4" : fileName).replaceAll("[^A-Za-z0-9._-]", "_");
                String mime = original ? getContentResolver().getType(inputUri) : "video/mp4";
                if (mime == null || !mime.startsWith("video/")) mime = "video/mp4";
                writeAscii(out, "--" + boundary + "\r\nContent-Disposition: form-data; name=\"video_note\"; filename=\"" + safeName + "\"\r\nContent-Type: " + mime + "\r\n\r\n");
                try (java.io.InputStream in = original ? getContentResolver().openInputStream(inputUri) : new java.io.FileInputStream(rendered)) {
                    if (in == null) throw new java.io.IOException("Cannot read video");
                    byte[] buffer = new byte[64 * 1024]; int n;
                    while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
                }
                writeAscii(out, "\r\n--" + boundary + "--\r\n");
            }
            int code = connection.getResponseCode();
            java.io.InputStream response = code >= 200 && code < 400 ? connection.getInputStream() : connection.getErrorStream();
            if (response == null) return false;
            String body;
            try (java.io.InputStream in = response; java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream()) {
                byte[] buffer = new byte[4096]; int n;
                while ((n = in.read(buffer)) != -1) bytes.write(buffer, 0, n);
                body = bytes.toString("UTF-8");
            }
            return code >= 200 && code < 300 && body.replaceAll("\\s", "").contains("\"ok\":true");
        } finally { connection.disconnect(); }
    }

    private void writeMultipartField(java.io.OutputStream out, String boundary, String name, String value) throws java.io.IOException {
        writeAscii(out, "--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\n\r\n" + value + "\r\n");
    }

    private void writeAscii(java.io.OutputStream out, String value) throws java.io.IOException {
        out.write(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private android.widget.EditText editText(String hint, boolean secret) {
        android.widget.EditText input = new android.widget.EditText(this);
        input.setSingleLine(true);
        input.setTextSize(13);
        input.setTextColor(0xfff1eff6);
        input.setHintTextColor(0xff85858f);
        input.setHint(hint);
        input.setPadding(dp(10), 0, dp(10), 0);
        input.setBackground(roundRect(0xff101114, 9, 0xff393a43));
        input.setInputType(secret
                ? android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                : android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        input.setSaveEnabled(false);
        if (secret && Build.VERSION.SDK_INT >= 26) input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        return input;
    }

    private void shareOutput() {
        if (lastOutput == null || !lastOutput.exists()) return;
        Uri uri = Uri.parse("content://app.circlestudio.creator.files/video/" + lastOutput.getName());
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("video/mp4");
        send.putExtra(Intent.EXTRA_STREAM, uri);
        send.setClipData(ClipData.newUri(getContentResolver(), "Кружок", uri));
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(send, "Отправить круговое видео"));
    }

    private void updateStartLimit() {
        if (durationMs <= 0) return;
        int maxStart = (int)Math.max(0, (durationMs - clipDurationMs()) * OUTPUT_FPS / 1000L);
        startSeek.setMax(maxStart);
        if (startSeek.getProgress() > maxStart) startSeek.setProgress(maxStart);
        selectedStartMs = Math.round(startSeek.getProgress() * 1000.0 / OUTPUT_FPS);
    }

    private void updateClipText() {
        clipLabel.setText(String.format(Locale.US, "Фрагмент: %.1f с · начало %s", clipDurationMs() / 1000.0, formatTime(selectedStartMs)));
    }

    private TextView optionChip(String label) {
        TextView v = text(label, 11, 0xfff1eff6, true);
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(3), 0, dp(3), 0);
        v.setBackground(roundRect(0xff292a31, 10, 0xff45464f));
        return v;
    }

    private float pointerDistance(android.view.MotionEvent event) {
        float dx = event.getX(0) - event.getX(1), dy = event.getY(0) - event.getY(1);
        return (float)Math.hypot(dx, dy);
    }

    private Button button(String title, boolean primary) {
        Button b = new Button(this);
        b.setText(title);
        b.setTextSize(15);
        b.setAllCaps(false);
        b.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        b.setTextColor(primary ? 0xff24163f : 0xfff1eff6);
        b.setBackground(roundRect(primary ? 0xffd7c2ff : 0xff292a31, 14, primary ? 0xffd7c2ff : 0xff45464f));
        b.setElevation(dp(1));
        return b;
    }

    private TextView text(String value, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER_VERTICAL);
        if (bold) t.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        return t;
    }

    private GradientDrawable roundRect(int color, int radius, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        if (stroke != color) d.setStroke(dp(1), stroke);
        return d;
    }

    private LinearLayout.LayoutParams box(int width, int height) { return new LinearLayout.LayoutParams(dp(width), dp(height)); }
    private int dp(float n) { return (int) (n * getResources().getDisplayMetrics().density + .5f); }
    private String safe(Exception e) { return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage(); }
    private String formatTime(long ms) { long s = Math.max(0, ms / 1000); return String.format(Locale.US, "%d:%02d", s / 60, s % 60); }
    private String formatBytes(long bytes) { return String.format(Locale.US, "%.1f MB", bytes / 1048576.0); }
    private void toast(String message) { Toast.makeText(this, message, Toast.LENGTH_SHORT).show(); }

    @Override protected void onDestroy() {
        previewHandler.removeCallbacks(previewTicker);
        previewRequestId++;
        worker.shutdownNow();
        try {
            previewWorker.execute(() -> {
                if (cachedPreviewFrame != null && !cachedPreviewFrame.isRecycled()) cachedPreviewFrame.recycle();
                cachedPreviewFrame = null;
                cachedPreviewUri = null;
            });
            previewWorker.shutdown();
        } catch (Exception ignored) { previewWorker.shutdownNow(); }
        super.onDestroy();
    }
}
