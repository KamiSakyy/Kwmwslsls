package com.tsuyu.line;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Build;
import android.util.Base64;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.widget.*;
import androidx.core.content.FileProvider;
import org.json.JSONObject;

import java.io.*;
import java.lang.ref.SoftReference;
import java.util.Locale;

public final class ThemeManager {
    public static final int COLOR_BLUE   = 0xff0a84ff;
    public static final int COLOR_PURPLE = 0xffc8a7ff;
    public static final int COLOR_CYAN   = 0xff54a9eb;
    public static final int COLOR_MINT   = 0xff5ae4a8;
    public static final int COLOR_AMBER  = 0xffffaa48;
    public static final int COLOR_PINK   = 0xffff7eb3;
    public static final int COLOR_RED    = 0xffff5464;
    public static final int COLOR_ICE    = 0xff64d8cb;

    public static final int[] ACCENT_COLORS = {
            COLOR_BLUE, COLOR_PURPLE, COLOR_CYAN, COLOR_MINT, COLOR_AMBER, COLOR_PINK, COLOR_RED, COLOR_ICE
    };
    public static final String[] ACCENT_NAMES = {
            "Tsuyu Синий", "Фиолетовый", "Телеграм", "Изумрудный", "Янтарь", "Сакура", "Рубиновый", "Лазурный"
    };

    private static final String PREF_NAME = "tsuyu-theme-prefs";

    public static SharedPreferences themePrefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    private static SoftReference<Bitmap> cachedWallpaper;
    private static SoftReference<Bitmap> cachedBlurredWallpaper;
    private static long lastWallpaperMod = -1;
    private static long lastBlurWallpaperMod = -1;

    public static File wallpaperFile(Context c) {
        return new File(c.getFilesDir(), "custom_wallpaper.jpg");
    }

    public static File wallpaperBlurFile(Context c) {
        return new File(c.getFilesDir(), "custom_wallpaper_blur.jpg");
    }

    public static boolean hasCustomWallpaper(Context c) {
        if (c == null) return false;
        try {
            boolean has = themePrefs(c).getBoolean("hasCustomWallpaper", false);
            if (!has && App.app() != null && App.app().store != null) {
                has = App.app().store.hasCustomWallpaper();
                if (has) themePrefs(c).edit().putBoolean("hasCustomWallpaper", true).apply();
            }
            return has && wallpaperFile(c).exists();
        } catch (Throwable t) {
            return wallpaperFile(c).exists();
        }
    }

    public static void setCustomWallpaper(Context c, boolean has) {
        if (c == null) return;
        try {
            themePrefs(c).edit().putBoolean("hasCustomWallpaper", has).apply();
            if (App.app() != null && App.app().store != null) {
                App.app().store.hasCustomWallpaper(has);
            }
        } catch (Throwable ignored) {}
    }

    public static int getTransparency(Context c) {
        if (c == null) return 45;
        try {
            int val = themePrefs(c).getInt("uiTransparency", -1);
            if (val >= 10 && val <= 95) return val;
            if (App.app() != null && App.app().store != null) {
                val = App.app().store.uiTransparency();
                themePrefs(c).edit().putInt("uiTransparency", val).apply();
                return val;
            }
        } catch (Throwable ignored) {}
        return 45;
    }

    public static void setTransparency(Context c, int val) {
        if (c == null) return;
        try {
            themePrefs(c).edit().putInt("uiTransparency", Math.max(10, Math.min(95, val))).apply();
            if (App.app() != null && App.app().store != null) {
                App.app().store.uiTransparency(val);
            }
        } catch (Throwable ignored) {}
    }

    public static int getBlur(Context c) {
        if (c == null) return 25;
        try {
            int val = themePrefs(c).getInt("blurIntensity", -1);
            if (val >= 0 && val <= 100) return val;
            if (App.app() != null && App.app().store != null) {
                val = App.app().store.blurIntensity();
                themePrefs(c).edit().putInt("blurIntensity", val).apply();
                return val;
            }
        } catch (Throwable ignored) {}
        return 25;
    }

    public static void setBlur(Context c, int val) {
        if (c == null) return;
        try {
            themePrefs(c).edit().putInt("blurIntensity", Math.max(0, Math.min(100, val))).apply();
            if (App.app() != null && App.app().store != null) {
                App.app().store.blurIntensity(val);
            }
        } catch (Throwable ignored) {}
    }

    public static int getAccent(Context c) {
        if (c == null) return COLOR_BLUE;
        try {
            SharedPreferences sp = themePrefs(c);
            boolean migrated = sp.getBoolean("theme_v2_migrated", false);
            int val = sp.getInt("accentColor", 0);
            if (!migrated) {
                if (val == 0 && App.app() != null && App.app().store != null) {
                    val = App.app().store.accentColor();
                }
                if (val == 0 || val == COLOR_PURPLE) {
                    val = COLOR_BLUE;
                    if (App.app() != null && App.app().store != null) {
                        App.app().store.accentColor(val);
                    }
                }
                sp.edit().putInt("accentColor", val).putBoolean("theme_v2_migrated", true).putBoolean("theme_v21_migrated", true).apply();
                return val;
            }
            if (!sp.getBoolean("theme_v21_migrated", false)) {
                if (val == 0xff0a74ff || val == 0) {
                    val = COLOR_BLUE;
                    if (App.app() != null && App.app().store != null) {
                        App.app().store.accentColor(val);
                    }
                }
                sp.edit().putInt("accentColor", val).putBoolean("theme_v21_migrated", true).apply();
                return val;
            }
            if (val != 0) return val;
            if (App.app() != null && App.app().store != null) {
                val = App.app().store.accentColor();
                sp.edit().putInt("accentColor", val).apply();
                return val;
            }
        } catch (Throwable ignored) {}
        return COLOR_BLUE;
    }

    public static void setAccent(Context c, int val) {
        if (c == null) return;
        try {
            themePrefs(c).edit().putInt("accentColor", val).apply();
            if (App.app() != null && App.app().store != null) {
                App.app().store.accentColor(val);
            }
        } catch (Throwable ignored) {}
    }

    public static int getCardScale(Context c) {
        if (c == null) return 100;
        try {
            int val = themePrefs(c).getInt("cardScale", -1);
            if (val >= 70 && val <= 130) return val;
            if (App.app() != null && App.app().store != null) {
                val = App.app().store.cardScale();
                themePrefs(c).edit().putInt("cardScale", val).apply();
                return val;
            }
        } catch (Throwable ignored) {}
        return 100;
    }

    public static void setCardScale(Context c, int val) {
        if (c == null) return;
        try {
            themePrefs(c).edit().putInt("cardScale", Math.max(70, Math.min(130, val))).apply();
            if (App.app() != null && App.app().store != null) {
                App.app().store.cardScale(val);
            }
        } catch (Throwable ignored) {}
    }

    public static int getIconScale(Context c) {
        if (c == null) return 100;
        try {
            int val = themePrefs(c).getInt("iconScale", -1);
            if (val >= 75 && val <= 135) return val;
            if (App.app() != null && App.app().store != null) {
                val = App.app().store.iconScale();
                themePrefs(c).edit().putInt("iconScale", val).apply();
                return val;
            }
        } catch (Throwable ignored) {}
        return 100;
    }

    public static void setIconScale(Context c, int val) {
        if (c == null) return;
        try {
            themePrefs(c).edit().putInt("iconScale", Math.max(75, Math.min(135, val))).apply();
            if (App.app() != null && App.app().store != null) {
                App.app().store.iconScale(val);
            }
        } catch (Throwable ignored) {}
    }

    public static void clearWallpaper(Context c) {
        try {
            setCustomWallpaper(c, false);
            File f1 = wallpaperFile(c);
            if (f1.exists()) f1.delete();
            File f2 = wallpaperBlurFile(c);
            if (f2.exists()) f2.delete();
            cachedWallpaper = null;
            cachedBlurredWallpaper = null;
            lastWallpaperMod = -1;
            lastBlurWallpaperMod = -1;
        } catch (Throwable ignored) {}
    }

    public static synchronized void invalidateWallpaperCache() {
        cachedWallpaper = null;
        cachedBlurredWallpaper = null;
        lastWallpaperMod = -1;
        lastBlurWallpaperMod = -1;
    }

    public static synchronized Bitmap getCachedWallpaperBitmap(Context c, boolean blurred) {
        if (c == null) return null;
        File file = blurred ? wallpaperBlurFile(c) : wallpaperFile(c);
        if (!file.exists()) {
            file = wallpaperFile(c);
            if (!file.exists()) return null;
            blurred = false;
        }
        long mod = file.lastModified();
        if (blurred && cachedBlurredWallpaper != null) {
            Bitmap b = cachedBlurredWallpaper.get();
            if (b != null && !b.isRecycled() && lastBlurWallpaperMod == mod) return b;
        } else if (!blurred && cachedWallpaper != null) {
            Bitmap b = cachedWallpaper.get();
            if (b != null && !b.isRecycled() && lastWallpaperMod == mod) return b;
        }
        return null;
    }

    public static synchronized Bitmap getWallpaperBitmap(Context c, boolean blurred) {
        File file = blurred ? wallpaperBlurFile(c) : wallpaperFile(c);
        boolean isBlurFile = blurred;
        if (!file.exists()) {
            file = wallpaperFile(c);
            isBlurFile = false;
            if (!file.exists()) return null;
        }
        long mod = file.lastModified();
        if (isBlurFile && cachedBlurredWallpaper != null) {
            Bitmap b = cachedBlurredWallpaper.get();
            if (b != null && !b.isRecycled() && lastBlurWallpaperMod == mod) return b;
        } else if (!isBlurFile && cachedWallpaper != null) {
            Bitmap b = cachedWallpaper.get();
            if (b != null && !b.isRecycled() && lastWallpaperMod == mod) return b;
        }
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
            int maxDim = 1440;
            try {
                if (c != null && c.getResources() != null) {
                    android.util.DisplayMetrics dm = c.getResources().getDisplayMetrics();
                    maxDim = Math.max(720, Math.min(1600, Math.max(dm.widthPixels, dm.heightPixels)));
                }
            } catch (Throwable ignored) {}
            int sample = 1;
            int bw = bounds.outWidth;
            int bh = bounds.outHeight;
            while (bw > 0 && bh > 0 && (bw / sample > maxDim * 2 || bh / sample > maxDim * 2)) {
                sample <<= 1;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inPreferredConfig = Bitmap.Config.RGB_565;
            opts.inSampleSize = sample;
            Bitmap b = BitmapFactory.decodeFile(file.getAbsolutePath(), opts);
            if (b != null) {
                if (isBlurFile) {
                    lastBlurWallpaperMod = mod;
                    cachedBlurredWallpaper = new SoftReference<>(b);
                } else {
                    lastWallpaperMod = mod;
                    cachedWallpaper = new SoftReference<>(b);
                }
            }
            return b;
        } catch (Throwable t) {
            return null;
        }
    }

    public static void openWallpaperPicker(Activity a) {
        try {
            Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
            pick.setType("image/*");
            pick.addCategory(Intent.CATEGORY_OPENABLE);
            a.startActivityForResult(Intent.createChooser(pick, "Выберите обои"), 104);
        } catch (Throwable t) {
            Ui.toast(a, "Не удалось открыть выбор фото");
        }
    }

    public static void openWallpaperCropper(Activity a, Uri uri) {
        Ui.Progress wait = Ui.progress(a, "Подготовка изображения…", false, null);
        App.app().io.execute(() -> {
            try {
                Bitmap bitmap = decodeSampledBitmap(a, uri, 1440, 2560);
                App.app().main.post(() -> {
                    wait.dismiss();
                    if (bitmap == null) {
                        Ui.toast(a, "Не удалось открыть изображение");
                        return;
                    }
                    showCropperDialog(a, bitmap);
                });
            } catch (Throwable t) {
                App.app().main.post(() -> {
                    wait.dismiss();
                    Ui.toast(a, "Ошибка при чтении изображения");
                });
            }
        });
    }

    private static Bitmap decodeSampledBitmap(Context c, Uri uri, int reqWidth, int reqHeight) throws IOException {
        InputStream in = c.getContentResolver().openInputStream(uri);
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeStream(in, null, options);
        if (in != null) in.close();

        int inSampleSize = 1;
        if (options.outHeight > reqHeight || options.outWidth > reqWidth) {
            final int halfHeight = options.outHeight / 2;
            final int halfWidth = options.outWidth / 2;
            while ((halfHeight / inSampleSize) >= reqHeight && (halfWidth / inSampleSize) >= reqWidth) {
                inSampleSize *= 2;
            }
        }
        options.inSampleSize = Math.max(1, inSampleSize);
        options.inJustDecodeBounds = false;
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        in = c.getContentResolver().openInputStream(uri);
        Bitmap b = BitmapFactory.decodeStream(in, null, options);
        if (in != null) in.close();
        return b;
    }

    private static void showCropperDialog(Activity a, Bitmap original) {
        Dialog dialog = new Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        FrameLayout root = new FrameLayout(a);
        root.setBackgroundColor(TsuyuTheme.BG);

        PanZoomView zoomView = new PanZoomView(a);
        zoomView.setBitmap(original);
        root.addView(zoomView, new FrameLayout.LayoutParams(-1, -1));

        // Overlaid live Tsuyu mockup container
        FrameLayout mockContainer = new FrameLayout(a);
        root.addView(mockContainer, new FrameLayout.LayoutParams(-1, -1));

        // Top bar mock
        LinearLayout mockHeader = Ui.row(a);
        mockHeader.setPadding(Ui.dp(a, 18), Ui.dp(a, 36), Ui.dp(a, 18), Ui.dp(a, 12));
        ImageView logo = new ImageView(a);
        logo.setImageResource(R.drawable.ic_tsuyu);
        mockHeader.addView(logo, Ui.lp(a, 30, 30));
        TextView brand = Ui.text(a, "Tsuyu 1.60", 17, Ui.TEXT, true);
        LinearLayout.LayoutParams bp = Ui.lp(a, 0, -2);
        bp.weight = 1;
        bp.leftMargin = Ui.dp(a, 9);
        mockHeader.addView(brand, bp);
        Ui.gap(mockHeader, new Ui.Icon(a, "search"), 32, 32, 0);
        Ui.gap(mockHeader, new Ui.Icon(a, "settings"), 32, 32, 8);
        mockContainer.addView(mockHeader, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        // Mock anime card in center
        LinearLayout mockCenter = Ui.column(a);
        mockCenter.setPadding(Ui.dp(a, 20), 0, Ui.dp(a, 20), 0);
        mockCenter.setGravity(Gravity.CENTER);
        LinearLayout card = Ui.column(a);
        card.setPadding(Ui.dp(a, 16), Ui.dp(a, 16), Ui.dp(a, 16), Ui.dp(a, 16));
        card.setBackground(Ui.stroke(Ui.CARD, 18, a));
        card.addView(Ui.text(a, "Так будет выглядеть интерфейс", 16, Ui.TEXT, true));
        Ui.space(card, 8);
        card.addView(Ui.text(a, "Масштабируйте и двигайте обои двумя пальцами для идеального вида", 12, Ui.MUTED, false));
        Ui.space(card, 14);
        TextView previewBtn = Ui.button(a, "Пример адаптивной кнопки", true, null);
        card.addView(previewBtn, Ui.lp(a, -1, -2));
        mockCenter.addView(card, Ui.lp(a, -1, -2));
        FrameLayout.LayoutParams mcp = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER);
        mockContainer.addView(mockCenter, mcp);

        // Mock bottom bar
        LinearLayout mockBottom = Ui.row(a);
        mockBottom.setPadding(Ui.dp(a, 12), Ui.dp(a, 8), Ui.dp(a, 12), Ui.dp(a, 18));
        mockBottom.setBackgroundColor(Ui.NAV);
        String[] icons = {"home", "grid", "heart", "download", "calendar"};
        for (int i = 0; i < icons.length; i++) {
            LinearLayout cell = Ui.column(a);
            cell.setGravity(Gravity.CENTER);
            Ui.Icon ic = new Ui.Icon(a, icons[i]);
            ic.color = (i == 0) ? Ui.PURPLE : Ui.ZINC4;
            cell.addView(ic, Ui.lp(a, 28, 28));
            mockBottom.addView(cell, new LinearLayout.LayoutParams(0, -2, 1));
        }
        FrameLayout.LayoutParams mbp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        mbp.bottomMargin = Ui.dp(a, 240);
        mockContainer.addView(mockBottom, mbp);

        // Control bottom sheet
        ScrollView sheetScroll = new ScrollView(a);
        sheetScroll.setFillViewport(true);
        LinearLayout sheet = Ui.column(a);
        sheet.setPadding(Ui.dp(a, 18), Ui.dp(a, 16), Ui.dp(a, 18), Ui.dp(a, 20));
        sheet.setBackground(Ui.shape(0xf0101216, 24, a));

        TextView sheetTitle = Ui.text(a, "Настройка темы Tsuyu", 17, Ui.TEXT, true);
        sheet.addView(sheetTitle);
        Ui.space(sheet, 12);

        int currentTrans = App.app().store.uiTransparency();
        int currentBlur = App.app().store.blurIntensity();
        int[] chosenAccent = {App.app().store.accentColor()};

        TextView transLabel = Ui.text(a, "Прозрачность интерфейса: " + currentTrans + "%", 12, Ui.MUTED, true);
        sheet.addView(transLabel);
        SeekBar transBar = new SeekBar(a);
        transBar.setMax(75); // 15 to 90
        transBar.setProgress(currentTrans - 15);
        sheet.addView(transBar, Ui.lp(a, -1, 38));

        TextView blurLabel = Ui.text(a, "Размытие фона (Блюр): " + currentBlur + "%", 12, Ui.MUTED, true);
        sheet.addView(blurLabel);
        SeekBar blurBar = new SeekBar(a);
        blurBar.setMax(100);
        blurBar.setProgress(currentBlur);
        sheet.addView(blurBar, Ui.lp(a, -1, 38));

        Runnable updateMockAlpha = () -> {
            int trans = 15 + transBar.getProgress();
            int alpha = (int) (255 * (100 - trans) / 100f * 0.85f);
            mockContainer.setBackgroundColor(Color.argb(alpha, 13, 11, 18));
            card.setBackground(Ui.stroke((Math.max(50, alpha) << 24) | 0x0015181f, 18, a));
            mockBottom.setBackgroundColor((Math.max(110, alpha) << 24) | 0x000c0e12);
        };
        updateMockAlpha.run();

        transBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar b, int p, boolean fromUser) {
                int trans = 15 + p;
                transLabel.setText("Прозрачность интерфейса: " + trans + "%");
                updateMockAlpha.run();
            }
            public void onStartTrackingTouch(SeekBar b) {}
            public void onStopTrackingTouch(SeekBar b) {}
        });

        blurBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar b, int p, boolean fromUser) {
                blurLabel.setText("Размытие фона (Блюр): " + p + "%");
            }
            public void onStartTrackingTouch(SeekBar b) {}
            public void onStopTrackingTouch(SeekBar b) {}
        });

        Ui.space(sheet, 6);
        TextView accentLabel = Ui.text(a, "Акцентный цвет иконок и кнопок:", 12, Ui.MUTED, true);
        sheet.addView(accentLabel);
        Ui.space(sheet, 8);

        HorizontalScrollView accentScroll = new HorizontalScrollView(a);
        accentScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout accentRow = Ui.row(a);
        for (int i = 0; i < ACCENT_COLORS.length; i++) {
            final int color = ACCENT_COLORS[i];
            FrameLayout swatch = new FrameLayout(a);
            swatch.setBackground(Ui.shape(color, 999, a));
            if (color == chosenAccent[0]) {
                TextView check = Ui.text(a, "✓", 13, TsuyuTheme.onAccent(color), true);
                check.setGravity(Gravity.CENTER);
                swatch.addView(check, new FrameLayout.LayoutParams(-1, -1));
            }
            Ui.press(swatch);
            swatch.setOnClickListener(v -> {
                chosenAccent[0] = color;
                previewBtn.setBackground(Ui.gradient(0xffffffff, color, 14, a));
                for (int cIdx = 0; cIdx < accentRow.getChildCount(); cIdx++) {
                    View cv = accentRow.getChildAt(cIdx);
                    if (cv instanceof FrameLayout) {
                        ((FrameLayout) cv).removeAllViews();
                        if (cIdx < ACCENT_COLORS.length && ACCENT_COLORS[cIdx] == color) {
                            TextView ch = Ui.text(a, "✓", 13, TsuyuTheme.onAccent(color), true);
                            ch.setGravity(Gravity.CENTER);
                            ((FrameLayout) cv).addView(ch, new FrameLayout.LayoutParams(-1, -1));
                        }
                    }
                }
            });
            LinearLayout.LayoutParams sp = Ui.lp(a, 36, 36);
            sp.rightMargin = Ui.dp(a, 10);
            accentRow.addView(swatch, sp);
        }
        accentScroll.addView(accentRow);
        sheet.addView(accentScroll, Ui.lp(a, -1, -2));

        Ui.space(sheet, 16);
        LinearLayout actions = Ui.row(a);
        actions.addView(Ui.button(a, "Отмена", false, dialog::dismiss), new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams ap = Ui.lp(a, 0, -2);
        ap.weight = 1.4f;
        ap.leftMargin = Ui.dp(a, 10);
        actions.addView(Ui.button(a, "Применить обои", true, () -> {
            Bitmap cropped = zoomView.getCroppedBitmap();
            int selectedTrans = 15 + transBar.getProgress();
            int selectedBlur = blurBar.getProgress();
            int selectedColor = chosenAccent[0];
            dialog.dismiss();

            Ui.Progress wait = Ui.progress(a, "Применяем оформление…", false, null);
            App.app().io.execute(() -> {
                try {
                    File wpFile = wallpaperFile(a);
                    try (FileOutputStream fos = new FileOutputStream(wpFile)) {
                        cropped.compress(Bitmap.CompressFormat.JPEG, 92, fos);
                    }
                    if (selectedBlur > 0) {
                        int bw = Math.min(720, cropped.getWidth());
                        int bh = (int) ((float) cropped.getHeight() * bw / cropped.getWidth());
                        Bitmap downscaled = Bitmap.createScaledBitmap(cropped, bw, bh, true);
                        int radius = Math.max(1, Math.min(25, selectedBlur / 4));
                        Bitmap blurred = stackBlur(downscaled, radius, true);
                        File blurFile = wallpaperBlurFile(a);
                        try (FileOutputStream bfos = new FileOutputStream(blurFile)) {
                            blurred.compress(Bitmap.CompressFormat.JPEG, 88, bfos);
                        }
                    } else {
                        File blurFile = wallpaperBlurFile(a);
                        if (blurFile.exists()) blurFile.delete();
                    }
                    setCustomWallpaper(a, true);
                    setTransparency(a, selectedTrans);
                    setBlur(a, selectedBlur);
                    setAccent(a, selectedColor);
                    cachedWallpaper = null;
                    cachedBlurredWallpaper = null;
                    lastWallpaperMod = -1;
                    lastBlurWallpaperMod = -1;

                    App.app().main.post(() -> {
                        wait.dismiss();
                        if (!Ui.isAlive(a)) return;
                        Ui.refreshTheme(a);
                        Ui.toast(a, "Обои и стиль успешно применены!");
                        if (a instanceof A1) ((A1) a).applyThemeLive(true);
                        else a.recreate();
                    });
                } catch (Throwable t) {
                    App.app().main.post(() -> {
                        wait.dismiss();
                        if (!Ui.isAlive(a)) return;
                        Ui.toast(a, "Не удалось сохранить обои");
                    });
                }
            });
        }), ap);
        sheet.addView(actions, Ui.lp(a, -1, -2));

        sheetScroll.addView(sheet, new ScrollView.LayoutParams(-1, -2));
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(-1, Ui.dp(a, 240), Gravity.BOTTOM);
        root.addView(sheetScroll, sp);

        dialog.setContentView(root);
        dialog.show();
    }

    public static void openCurrentWallpaperCropper(Activity a) {
        if (!hasCustomWallpaper(a)) {
            Ui.toast(a, "Пользовательские обои не установлены");
            return;
        }
        File wf = wallpaperFile(a);
        if (!wf.exists()) {
            Ui.toast(a, "Файл обоев не найден на устройстве");
            return;
        }
        openWallpaperCropper(a, Uri.fromFile(wf));
    }

    public static void exportTheme(Activity a) {
        Ui.Progress wait = Ui.progress(a, "Создаём тему .tsuyu…", false, null);
        App.app().io.execute(() -> {
            try {
                JSONObject theme = new JSONObject();
                theme.put("format", "tsuyu.theme.v2.aes256");
                theme.put("version", "1.61");
                theme.put("name", "Tsuyu Custom");
                theme.put("accentColor", getAccent(a));
                theme.put("iconScale", getIconScale(a));
                theme.put("cardScale", getCardScale(a));
                theme.put("uiTransparency", getTransparency(a));
                theme.put("blurIntensity", getBlur(a));
                theme.put("fontScale", App.app().store.fontScale());

                boolean hasWp = hasCustomWallpaper(a);
                theme.put("hasWallpaper", hasWp);
                if (hasWp) {
                    File wf = wallpaperFile(a);
                    if (wf.exists()) {
                        byte[] bytes = new byte[(int) wf.length()];
                        try (FileInputStream fis = new FileInputStream(wf)) {
                            fis.read(bytes);
                        }
                        theme.put("wallpaperBase64", Base64.encodeToString(bytes, Base64.NO_WRAP));
                    }
                }

                byte[] plainJson = theme.toString(2).getBytes(java.nio.charset.StandardCharsets.UTF_8);
                byte[] encrypted = ThemeCrypto.encryptTheme(plainJson);

                File themesDir = new File(a.getCacheDir(), "themes");
                themesDir.mkdirs();
                File themeFile = new File(themesDir, "theme_tsuyu.tsuyu");
                try (FileOutputStream fos = new FileOutputStream(themeFile)) {
                    fos.write(encrypted);
                }

                Uri contentUri = FileProvider.getUriForFile(a, a.getPackageName() + ".files", themeFile);
                App.app().main.post(() -> {
                    wait.dismiss();
                    Intent share = new Intent(Intent.ACTION_SEND);
                    share.setType("application/octet-stream");
                    share.putExtra(Intent.EXTRA_STREAM, contentUri);
                    share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    a.startActivity(Intent.createChooser(share, "Поделиться темой .tsuyu"));
                });
            } catch (Throwable t) {
                App.app().main.post(() -> {
                    wait.dismiss();
                    Ui.toast(a, "Не удалось экспортировать тему");
                });
            }
        });
    }

    public static void importTheme(Activity a, Uri uri, Runnable onDone) {
        Ui.Progress wait = Ui.progress(a, "Импортируем тему .tsuyu…", false, null);
        App.app().io.execute(() -> {
            try {
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                try (InputStream in = a.getContentResolver().openInputStream(uri)) {
                    if (in == null) throw new IOException("Stream null");
                    byte[] buf = new byte[8192];
                    int r;
                    while ((r = in.read(buf)) != -1) baos.write(buf, 0, r);
                }
                byte[] raw = baos.toByteArray();
                byte[] decrypted;
                try {
                    decrypted = ThemeCrypto.decryptTheme(raw);
                } catch (SecurityException se) {
                    App.app().main.post(() -> {
                        wait.dismiss();
                        Ui.toast(a, se.getMessage());
                    });
                    return;
                }
                String jsonStr = new String(decrypted, java.nio.charset.StandardCharsets.UTF_8);
                JSONObject obj = new JSONObject(jsonStr);
                if (!obj.optString("format").startsWith("tsuyu.theme")) {
                    throw new Exception("Неверный формат темы Tsuyu");
                }
                int accent = obj.optInt("accentColor", COLOR_PURPLE);
                int iconScale = Math.max(60, Math.min(140, obj.optInt("iconScale", 100)));
                int cardScale = Math.max(60, Math.min(140, obj.optInt("cardScale", 100)));
                int trans = Math.max(0, Math.min(100, obj.optInt("uiTransparency", 45)));
                int blur = Math.max(0, Math.min(100, obj.optInt("blurIntensity", 25)));
                int fontScale = Math.max(70, Math.min(150, obj.optInt("fontScale", 100)));

                setAccent(a, accent);
                setIconScale(a, iconScale);
                setCardScale(a, cardScale);
                setTransparency(a, trans);
                setBlur(a, blur);
                App.app().store.appearance(fontScale, App.app().store.customFont(), App.app().store.fontName());

                boolean hasWp = obj.optBoolean("hasWallpaper", false);
                String b64 = obj.optString("wallpaperBase64", "");
                if (hasWp && !b64.isEmpty() && b64.length() < 20 * 1024 * 1024) {
                    byte[] bytes = Base64.decode(b64, Base64.DEFAULT);
                    Bitmap src = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                    if (src != null && src.getWidth() > 0 && src.getHeight() > 0) {
                        File wpFile = wallpaperFile(a);
                        try (FileOutputStream fos = new FileOutputStream(wpFile)) {
                            fos.write(bytes);
                        }
                        if (blur > 0) {
                            int bw = Math.min(720, src.getWidth());
                            int bh = (int) ((float) src.getHeight() * bw / src.getWidth());
                            Bitmap downscaled = Bitmap.createScaledBitmap(src, bw, bh, true);
                            int radius = Math.max(1, Math.min(25, blur / 4));
                            Bitmap blurred = stackBlur(downscaled, radius, true);
                            File blurFile = wallpaperBlurFile(a);
                            try (FileOutputStream bfos = new FileOutputStream(blurFile)) {
                                blurred.compress(Bitmap.CompressFormat.JPEG, 88, bfos);
                            }
                        }
                        setCustomWallpaper(a, true);
                    }
                } else if (!hasWp) {
                    clearWallpaper(a);
                }
                cachedWallpaper = null;
                cachedBlurredWallpaper = null;
                lastWallpaperMod = -1;
                lastBlurWallpaperMod = -1;

                App.app().main.post(() -> {
                    wait.dismiss();
                    if (!Ui.isAlive(a)) return;
                    Ui.refreshTheme(a);
                    Ui.toast(a, "Тема успешно импортирована!");
                    if (onDone != null) onDone.run();
                });
            } catch (Throwable t) {
                App.app().main.post(() -> {
                    wait.dismiss();
                    if (!Ui.isAlive(a)) return;
                    Ui.toast(a, "Ошибка импорта темы: файл повреждён");
                });
            }
        });
    }

    public static Bitmap stackBlur(Bitmap sentBitmap, int radius, boolean canReuseInBitmap) {
        Bitmap bitmap;
        if (canReuseInBitmap) {
            bitmap = sentBitmap;
        } else {
            bitmap = sentBitmap.copy(sentBitmap.getConfig(), true);
        }
        if (radius < 1) {
            return bitmap;
        }
        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        int[] pix = new int[w * h];
        bitmap.getPixels(pix, 0, w, 0, 0, w, h);
        int wm = w - 1;
        int hm = h - 1;
        int wh = w * h;
        int div = radius + radius + 1;
        int[] r = new int[wh];
        int[] g = new int[wh];
        int[] b = new int[wh];
        int rsum, gsum, bsum, x, y, i, p, yp, yi, yw;
        int[] vmin = new int[Math.max(w, h)];
        int divsum = (div + 1) >> 1;
        divsum *= divsum;
        int[] dv = new int[256 * divsum];
        for (i = 0; i < 256 * divsum; i++) {
            dv[i] = (i / divsum);
        }
        yw = yi = 0;
        int[][] stack = new int[div][3];
        int stackpointer;
        int stackstart;
        int[] sir;
        int rbs;
        int r1 = radius + 1;
        int routsum, goutsum, boutsum;
        int rinsum, ginsum, binsum;
        for (y = 0; y < h; y++) {
            rinsum = ginsum = binsum = routsum = goutsum = boutsum = rsum = gsum = bsum = 0;
            for (i = -radius; i <= radius; i++) {
                p = pix[yi + Math.min(wm, Math.max(i, 0))];
                sir = stack[i + radius];
                sir[0] = (p & 0xff0000) >> 16;
                sir[1] = (p & 0x00ff00) >> 8;
                sir[2] = (p & 0x0000ff);
                rbs = r1 - Math.abs(i);
                rsum += sir[0] * rbs;
                gsum += sir[1] * rbs;
                bsum += sir[2] * rbs;
                if (i > 0) {
                    rinsum += sir[0];
                    ginsum += sir[1];
                    binsum += sir[2];
                } else {
                    routsum += sir[0];
                    goutsum += sir[1];
                    boutsum += sir[2];
                }
            }
            stackpointer = radius;
            for (x = 0; x < w; x++) {
                r[yi] = dv[rsum];
                g[yi] = dv[gsum];
                b[yi] = dv[bsum];
                rsum -= routsum;
                gsum -= goutsum;
                bsum -= boutsum;
                stackstart = stackpointer - radius + div;
                sir = stack[stackstart % div];
                routsum -= sir[0];
                goutsum -= sir[1];
                boutsum -= sir[2];
                if (y == 0) {
                    vmin[x] = Math.min(x + radius + 1, wm);
                }
                p = pix[yw + vmin[x]];
                sir[0] = (p & 0xff0000) >> 16;
                sir[1] = (p & 0x00ff00) >> 8;
                sir[2] = (p & 0x0000ff);
                rinsum += sir[0];
                ginsum += sir[1];
                binsum += sir[2];
                rsum += rinsum;
                gsum += ginsum;
                bsum += binsum;
                stackpointer = (stackpointer + 1) % div;
                sir = stack[(stackpointer) % div];
                routsum += sir[0];
                goutsum += sir[1];
                boutsum += sir[2];
                rinsum -= sir[0];
                ginsum -= sir[1];
                binsum -= sir[2];
                yi++;
            }
            yw += w;
        }
        for (x = 0; x < w; x++) {
            rinsum = ginsum = binsum = routsum = goutsum = boutsum = rsum = gsum = bsum = 0;
            yp = -radius * w;
            for (i = -radius; i <= radius; i++) {
                yi = Math.max(0, yp) + x;
                sir = stack[i + radius];
                sir[0] = r[yi];
                sir[1] = g[yi];
                sir[2] = b[yi];
                rbs = r1 - Math.abs(i);
                rsum += r[yi] * rbs;
                gsum += g[yi] * rbs;
                bsum += b[yi] * rbs;
                if (i > 0) {
                    rinsum += sir[0];
                    ginsum += sir[1];
                    binsum += sir[2];
                } else {
                    routsum += sir[0];
                    goutsum += sir[1];
                    boutsum += sir[2];
                }
                if (i < hm) {
                    yp += w;
                }
            }
            yi = x;
            stackpointer = radius;
            for (y = 0; y < h; y++) {
                pix[yi] = (0xff000000 & pix[yi]) | (dv[rsum] << 16) | (dv[gsum] << 8) | dv[bsum];
                rsum -= routsum;
                gsum -= goutsum;
                bsum -= boutsum;
                stackstart = stackpointer - radius + div;
                sir = stack[stackstart % div];
                routsum -= sir[0];
                goutsum -= sir[1];
                boutsum -= sir[2];
                if (x == 0) {
                    vmin[y] = Math.min(y + r1, hm) * w;
                }
                p = x + vmin[y];
                sir[0] = r[p];
                sir[1] = g[p];
                sir[2] = b[p];
                rinsum += sir[0];
                ginsum += sir[1];
                binsum += sir[2];
                rsum += rinsum;
                gsum += ginsum;
                bsum += binsum;
                stackpointer = (stackpointer + 1) % div;
                sir = stack[stackpointer % div];
                routsum += sir[0];
                goutsum += sir[1];
                boutsum += sir[2];
                rinsum -= sir[0];
                ginsum -= sir[1];
                binsum -= sir[2];
                yi += w;
            }
        }
        bitmap.setPixels(pix, 0, w, 0, 0, w, h);
        return bitmap;
    }

    public static class PanZoomView extends View {
        private Bitmap bitmap;
        private final Matrix matrix = new Matrix();
        private final Matrix savedMatrix = new Matrix();
        private final PointF start = new PointF();
        private final PointF mid = new PointF();
        private float oldDist = 1f;
        private int mode = 0; // 0=NONE, 1=DRAG, 2=ZOOM
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);

        public PanZoomView(Context c) {
            super(c);
        }

        public void setBitmap(Bitmap b) {
            this.bitmap = b;
            fitBitmap();
            invalidate();
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            fitBitmap();
        }

        private void fitBitmap() {
            if (bitmap == null || getWidth() == 0 || getHeight() == 0) return;
            int bw = bitmap.getWidth();
            int bh = bitmap.getHeight();
            int vw = getWidth();
            int vh = getHeight();
            float scale = Math.max((float) vw / bw, (float) vh / bh);
            matrix.reset();
            matrix.postScale(scale, scale);
            matrix.postTranslate((vw - bw * scale) / 2f, (vh - bh * scale) / 2f);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            switch (event.getAction() & MotionEvent.ACTION_MASK) {
                case MotionEvent.ACTION_DOWN:
                    savedMatrix.set(matrix);
                    start.set(event.getX(), event.getY());
                    mode = 1;
                    break;
                case MotionEvent.ACTION_POINTER_DOWN:
                    oldDist = spacing(event);
                    if (oldDist > 10f) {
                        savedMatrix.set(matrix);
                        midPoint(mid, event);
                        mode = 2;
                    }
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_POINTER_UP:
                    mode = 0;
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (mode == 1) {
                        matrix.set(savedMatrix);
                        matrix.postTranslate(event.getX() - start.x, event.getY() - start.y);
                        invalidate();
                    } else if (mode == 2) {
                        float newDist = spacing(event);
                        if (newDist > 10f) {
                            matrix.set(savedMatrix);
                            float scale = newDist / oldDist;
                            matrix.postScale(scale, scale, mid.x, mid.y);
                            invalidate();
                        }
                    }
                    break;
            }
            return true;
        }

        private float spacing(MotionEvent event) {
            if (event.getPointerCount() < 2) return 0f;
            float x = event.getX(0) - event.getX(1);
            float y = event.getY(0) - event.getY(1);
            return (float) Math.sqrt(x * x + y * y);
        }

        private void midPoint(PointF point, MotionEvent event) {
            if (event.getPointerCount() < 2) return;
            float x = event.getX(0) + event.getX(1);
            float y = event.getY(0) + event.getY(1);
            point.set(x / 2f, y / 2f);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (bitmap != null && !bitmap.isRecycled()) {
                canvas.drawBitmap(bitmap, matrix, paint);
            }
        }

        public Bitmap getCroppedBitmap() {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return bitmap;
            Bitmap cropped = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(cropped);
            draw(c);
            return cropped;
        }
    }
}
