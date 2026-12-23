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
    private static final int MAX_CLIP_SECONDS = 60;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService previewWorker = Executors.newSingleThreadExecutor();
    private final Handler previewHandler = new Handler(Looper.getMainLooper());
    private int previewRequestId;
    private boolean previewPlaying;
    private long previewPlayStartedAt;
    private long previewPlayOffsetMs;
    private TextView previewPlayButton;
    private final Runnable previewTicker = new Runnable() {
        @Override public void run() {
            if (!previewPlaying || selectedVideo == null) return;
            long clipOffset = (System.currentTimeMillis() - previewPlayStartedAt + previewPlayOffsetMs) % Math.max(1, clipSeconds * 1000L);
            long atMs = selectedStartMs + clipOffset;
            loadPreviewFrame(atMs, (int)(atMs * 30L / 1000L));
            previewHandler.postDelayed(this, 350);
        }
    };
    private Uri selectedVideo;
    private long durationMs;
    private long selectedStartMs;
    private int clipSeconds = 10;
    private int outputSize = 480;
    private boolean includeAudio = true;
    private ImageView preview;
    private TextView fileLabel, clipLabel, progressLabel, size360, size480, audioButton, createButton, shareButton;
    private SeekBar startSeek, durationSeek;
    private ProgressBar progress;
    private File lastOutput;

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
        circleWrap.setBackground(roundRect(0xff25262d, 180, 0xff474851));
        if (Build.VERSION.SDK_INT >= 21) {
            circleWrap.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View view, Outline outline) {
                    outline.setOval(0, 0, view.getWidth(), view.getHeight());
                }
            });
            circleWrap.setClipToOutline(true);
        }
        preview = new ImageView(this);
        preview.setScaleType(ImageView.ScaleType.CENTER_CROP);
        circleWrap.addView(preview, new FrameLayout.LayoutParams(-1, -1));
        TextView empty = text("▶", 34, 0xffe6defa, true);
        empty.setGravity(Gravity.CENTER);
        circleWrap.addView(empty, new FrameLayout.LayoutParams(-1, -1));
        circleWrap.setTag(empty);
        stageContent.addView(circleWrap, box(232, 232));

        TextView badge = text("360 / 480  ·  1:1  ·  MP4", 12, 0xffd7c2ff, true);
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

        LinearLayout sizeRow = new LinearLayout(this);
        sizeRow.setGravity(Gravity.CENTER_VERTICAL);
        sizeRow.addView(text("Размер круга", 13, 0xffc5c3cd, true), new LinearLayout.LayoutParams(0, -2, 1));
        size360 = text("360 px", 13, 0xffc5c3cd, true);
        size480 = text("480 px", 13, 0xfff1eff6, true);
        styleChoice(size360, false);
        styleChoice(size480, true);
        size360.setOnClickListener(v -> setSize(360));
        size480.setOnClickListener(v -> setSize(480));
        sizeRow.addView(size360);
        sizeRow.addView(size480);
        page.addView(sizeRow);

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
                selectedStartMs = value * 1000L;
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
        TextView durationValue = text("10 с", 12, 0xfff1eff6, true);
        durationRow.addView(durationValue);
        page.addView(durationRow);
        durationSeek = new SeekBar(this);
        durationSeek.setMax(MAX_CLIP_SECONDS - 1);
        durationSeek.setProgress(9);
        durationSeek.setProgressTintList(android.content.res.ColorStateList.valueOf(0xffd7c2ff));
        durationSeek.setThumbTintList(android.content.res.ColorStateList.valueOf(0xffd7c2ff));
        durationSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar seekBar, int value, boolean user) {
                clipSeconds = value + 1;
                durationValue.setText(clipSeconds + " с");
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
        createButton.setOnClickListener(v -> createVideo());
        LinearLayout.LayoutParams createLp = new LinearLayout.LayoutParams(-1, dp(52));
        createLp.setMargins(0, dp(5), 0, dp(8));
        page.addView(createButton, createLp);
        shareButton = text("Поделиться готовым видео", 14, 0xfff1eff6, true);
        shareButton.setGravity(Gravity.CENTER);
        shareButton.setBackground(roundRect(0xff292a31, 14, 0xff45464f));
        shareButton.setVisibility(View.GONE);
        shareButton.setOnClickListener(v -> shareOutput());
        page.addView(shareButton, new LinearLayout.LayoutParams(-1, dp(48)));

        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.addView(page, new android.widget.ScrollView.LayoutParams(-1, -2));
        setContentView(scroll);
        updateClipText();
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
        if (requestCode != PICK_VIDEO || resultCode != RESULT_OK || data == null || data.getData() == null) return;
        selectedVideo = data.getData();
        try {
            MediaMetadataRetriever retriever = new MediaMetadataRetriever();
            retriever.setDataSource(this, selectedVideo);
            String raw = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            durationMs = raw == null ? 0 : Long.parseLong(raw);
            Bitmap thumb = retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            retriever.release();
            if (thumb != null) {
                Bitmap composed = CircleComposer.createPreview(this, thumb, outputSize, 0);
                preview.setImageBitmap(composed);
                thumb.recycle();
                View placeholder = (View) ((FrameLayout) preview.getParent()).getTag();
                if (placeholder != null) placeholder.setVisibility(View.GONE);
            }
            String name = "Выбранное видео";
            try (android.database.Cursor cursor = getContentResolver().query(selectedVideo, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (nameIndex >= 0) name = cursor.getString(nameIndex);
                }
            } catch (Exception ignored) {}
            fileLabel.setText(name + "  ·  " + formatTime(durationMs));
            int availableSeconds = Math.max(1, (int) Math.min(MAX_CLIP_SECONDS, durationMs / 1000L));
            clipSeconds = Math.min(clipSeconds, availableSeconds);
            durationSeek.setProgress(clipSeconds - 1);
            long maxStart = Math.max(0, durationMs - clipSeconds * 1000L);
            startSeek.setMax((int) Math.min(Integer.MAX_VALUE, maxStart / 1000L));
            selectedStartMs = 0;
            startSeek.setProgress(0);
            updateStartLimit();
            shareButton.setVisibility(View.GONE);
            lastOutput = null;
            updateClipText();
            loadPreviewFrame(selectedStartMs, 0);
        } catch (Exception e) {
            selectedVideo = null;
            toast("Не удалось открыть видео: " + safe(e));
        }
    }

    private void setSize(int value) {
        outputSize = value;
        styleChoice(size360, value == 360);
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
        final int request = ++previewRequestId;
        final Uri sourceUri = selectedVideo;
        final int size = outputSize;
        previewWorker.execute(() -> {
            Bitmap source = null;
            try {
                MediaMetadataRetriever retriever = new MediaMetadataRetriever();
                retriever.setDataSource(this, sourceUri);
                source = retriever.getFrameAtTime(Math.max(0, timeMs) * 1000L, MediaMetadataRetriever.OPTION_CLOSEST);
                retriever.release();
                if (source == null) return;
                Bitmap result = CircleComposer.createPreview(this, source, size, frame);
                source.recycle();
                runOnUiThread(() -> {
                    if (request == previewRequestId && !isFinishing()) {
                        preview.setImageBitmap(result);
                        View placeholder = (View)((FrameLayout)preview.getParent()).getTag();
                        if (placeholder != null) placeholder.setVisibility(View.GONE);
                    } else result.recycle();
                });
            } catch (Exception ignored) {
                if (source != null && !source.isRecycled()) source.recycle();
            }
        });
    }

    private void createVideo() {
        if (selectedVideo == null) { pickVideo(); return; }
        createButton.setEnabled(false);
        createButton.setAlpha(.7f);
        progress.setVisibility(View.VISIBLE);
        progress.setProgress(0);
        progressLabel.setText("Подготавливаем кадры…");
        shareButton.setVisibility(View.GONE);
        worker.execute(() -> {
            try {
                File output = new File(new File(getCacheDir(), "roundouts"), "round_" + System.currentTimeMillis() + ".mp4");
                CircleComposer.compose(this, selectedVideo, output, outputSize, selectedStartMs, clipSeconds * 1000L, includeAudio,
                    (value, message) -> runOnUiThread(() -> {
                        progress.setProgress(value);
                        progressLabel.setText(message);
                    }));
                lastOutput = output;
                runOnUiThread(() -> {
                    createButton.setEnabled(true);
                    createButton.setAlpha(1f);
                    progress.setProgress(100);
                    progressLabel.setText("Готово · " + formatBytes(output.length()) + " · MP4");
                    shareButton.setVisibility(View.VISIBLE);
                    toast("Кружок готов");
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    createButton.setEnabled(true);
                    createButton.setAlpha(1f);
                    progressLabel.setText("Не удалось обработать видео");
                    toast("Ошибка создания: " + safe(e));
                });
            }
        });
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
        int maxStart = (int) Math.max(0, (durationMs - clipSeconds * 1000L) / 1000L);
        startSeek.setMax(maxStart);
        if (startSeek.getProgress() > maxStart) startSeek.setProgress(maxStart);
        selectedStartMs = startSeek.getProgress() * 1000L;
    }

    private void updateClipText() {
        clipLabel.setText("Фрагмент: " + clipSeconds + " секунд · начало " + formatTime(selectedStartMs));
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
        worker.shutdownNow();
        previewWorker.shutdownNow();
        super.onDestroy();
    }
}
