package com.tsuyu.line;

import androidx.appcompat.app.AppCompatActivity;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.io.*;

public final class A4 extends AppCompatActivity {
    private ZoomImage image;

    @Override public void onCreate(Bundle b) {
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        super.onCreate(b);
        if (!Ui.allow(this)) return;
        getWindow().setStatusBarColor(Color.BLACK);
        getWindow().setNavigationBarColor(Color.BLACK);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        setContentView(root);

        image = new ZoomImage(this);
        image.setBackgroundColor(Color.BLACK);
        root.addView(image, new FrameLayout.LayoutParams(-1, -1));

        String url = getIntent().getStringExtra("url");
        String title = getIntent().getStringExtra("title");
        App.app().images.load(image, url == null ? "" : url, "image-viewer");

        LinearLayout top = Ui.row(this);
        top.setPadding(Ui.dp(this, 14), Ui.dp(this, 22), Ui.dp(this, 14), Ui.dp(this, 8));
        top.setBackgroundColor(0x66000000);
        top.addView(Ui.iconButton(this, "back", "Назад", this::finish), Ui.lp(this, 46, 46));

        TextView name = Ui.text(this, title == null || title.isEmpty() ? "Изображение" : title, 14, Ui.TEXT, true);
        name.setMaxLines(1);
        name.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, -2, 1);
        np.leftMargin = Ui.dp(this, 12);
        np.rightMargin = Ui.dp(this, 12);
        top.addView(name, np);

        top.addView(Ui.iconButton(this, "download", "Скачать", this::saveImage), Ui.lp(this, 46, 46));
        root.addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        TextView hint = Ui.text(this, "Разведите пальцы или нажмите дважды, чтобы приблизить", 11, Ui.ZINC, false);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 22));
        hint.setBackgroundColor(0x44000000);
        root.addView(hint, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
    }

    private void saveImage() {
        final String titleExtra = getIntent().getStringExtra("title");
        final String urlExtra = getIntent().getStringExtra("url");
        final String rawTitle = (titleExtra != null && !titleExtra.trim().isEmpty()) ? titleExtra.trim() : "Anime";
        final String cleanName = rawTitle.replaceAll("[\\\\/:*?\"<>|\\r\\n\\t]", "_").replaceAll("\\s+", " ").trim();
        final String fileName = (cleanName.isEmpty() ? "Anime" : cleanName) + ".jpg";

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            if (checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, 201);
                return;
            }
        }

        Ui.toast(this, "Сохраняем…");
        App.app().io.execute(() -> {
            Bitmap bm = null;
            if (urlExtra != null && !urlExtra.isEmpty()) {
                bm = App.app().images.get(urlExtra);
            }
            if (bm == null && image != null) {
                android.graphics.drawable.Drawable d = image.getDrawable();
                if (d instanceof android.graphics.drawable.BitmapDrawable) {
                    bm = ((android.graphics.drawable.BitmapDrawable) d).getBitmap();
                }
            }
            if (bm == null) {
                App.app().main.post(() -> Ui.toast(this, "Не удалось загрузить изображение"));
                return;
            }

            ByteArrayOutputStream cleanOut = new ByteArrayOutputStream();
            bm.compress(Bitmap.CompressFormat.JPEG, 96, cleanOut);
            byte[] cleanBytes = cleanOut.toByteArray();

            boolean saved = false;
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ContentValues cv = new ContentValues();
                    cv.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
                    cv.put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg");
                    cv.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                    Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                    if (uri == null) {
                        uri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
                    }
                    if (uri != null) {
                        try (OutputStream os = getContentResolver().openOutputStream(uri)) {
                            if (os != null) {
                                os.write(cleanBytes);
                                os.flush();
                                saved = true;
                            }
                        }
                    }
                } else {
                    File dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
                    if (dir != null && (dir.exists() || dir.mkdirs())) {
                        File file = new File(dir, fileName);
                        int count = 1;
                        String base = cleanName.isEmpty() ? "Anime" : cleanName;
                        while (file.exists()) {
                            file = new File(dir, base + " (" + count + ").jpg");
                            count++;
                        }
                        try (FileOutputStream fos = new FileOutputStream(file)) {
                            fos.write(cleanBytes);
                            fos.flush();
                            saved = true;
                            MediaScannerConnection.scanFile(this, new String[]{file.getAbsolutePath()}, new String[]{"image/jpeg"}, null);
                        }
                    }
                }
            } catch (Exception ignored) {
                saved = false;
            }
            final boolean ok = saved;
            App.app().main.post(() -> Ui.toast(this, ok ? "Изображение сохранено в Загрузки" : "Не удалось сохранить"));
        });
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 201 && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            saveImage();
        }
    }

    public static final class ZoomImage extends ImageView {
        private final Matrix matrix = new Matrix();
        private final float[] values = new float[9];
        private final ScaleGestureDetector scale;
        private final GestureDetector gesture;
        private float lastX, lastY, minScale = 1f;
        private boolean drag;

        public ZoomImage(Context c) {
            super(c);
            setScaleType(ScaleType.MATRIX);
            scale = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override public boolean onScale(ScaleGestureDetector d) {
                    float factor = d.getScaleFactor();
                    float current = currentScale();
                    float max = Math.max(5f, minScale * 5f);
                    float next = Math.max(minScale, Math.min(max, current * factor));
                    float real = current <= 0 ? 1f : next / current;
                    matrix.postScale(real, real, d.getFocusX(), d.getFocusY());
                    fitBounds();
                    setImageMatrix(matrix);
                    return true;
                }
            });
            gesture = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
                @Override public boolean onDoubleTap(MotionEvent e) {
                    float cur = currentScale();
                    if (cur > minScale + 0.15f) {
                        reset();
                    } else {
                        float target = Math.min(minScale * 2.8f, Math.max(5f, minScale * 5f));
                        matrix.postScale(target / cur, target / cur, e.getX(), e.getY());
                        fitBounds();
                        setImageMatrix(matrix);
                    }
                    return true;
                }
            });
        }

        @Override public void setImageBitmap(Bitmap bm) {
            super.setImageBitmap(bm);
            post(this::reset);
        }

        @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            post(this::reset);
        }

        private float currentScale() {
            matrix.getValues(values);
            return values[Matrix.MSCALE_X] <= 0 ? 1f : values[Matrix.MSCALE_X];
        }

        private void reset() {
            android.graphics.drawable.Drawable d = getDrawable();
            if (d == null || getWidth() == 0 || getHeight() == 0) return;
            matrix.reset();
            float dw = d.getIntrinsicWidth(), dh = d.getIntrinsicHeight();
            if (dw <= 0 || dh <= 0) return;
            float scaleFactor = Math.min(getWidth() / dw, getHeight() / dh);
            minScale = scaleFactor;
            float dx = (getWidth() - dw * scaleFactor) / 2f, dy = (getHeight() - dh * scaleFactor) / 2f;
            matrix.postScale(scaleFactor, scaleFactor);
            matrix.postTranslate(dx, dy);
            setImageMatrix(matrix);
        }

        private void fitBounds() {
            android.graphics.drawable.Drawable d = getDrawable();
            if (d == null) return;
            RectF r = new RectF(0, 0, d.getIntrinsicWidth(), d.getIntrinsicHeight());
            matrix.mapRect(r);
            float dx = 0, dy = 0;
            if (r.width() <= getWidth()) dx = getWidth() / 2f - r.centerX();
            else if (r.left > 0) dx = -r.left;
            else if (r.right < getWidth()) dx = getWidth() - r.right;
            if (r.height() <= getHeight()) dy = getHeight() / 2f - r.centerY();
            else if (r.top > 0) dy = -r.top;
            else if (r.bottom < getHeight()) dy = getHeight() - r.bottom;
            matrix.postTranslate(dx, dy);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            scale.onTouchEvent(e);
            gesture.onTouchEvent(e);
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    lastX = e.getX();
                    lastY = e.getY();
                    drag = true;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (drag && !scale.isInProgress()) {
                        float dx = e.getX() - lastX, dy = e.getY() - lastY;
                        matrix.postTranslate(dx, dy);
                        fitBounds();
                        setImageMatrix(matrix);
                        lastX = e.getX();
                        lastY = e.getY();
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    drag = false;
                    return true;
            }
            return true;
        }
    }
}
