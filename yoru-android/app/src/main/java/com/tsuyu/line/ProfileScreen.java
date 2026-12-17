package com.tsuyu.line;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.webkit.WebView;
import android.widget.FrameLayout;
import com.google.android.material.card.MaterialCardView;
import com.tsuyu.line.databinding.ItemSettingsRowBinding;
import com.tsuyu.line.databinding.ItemSwitchRowBinding;
import com.tsuyu.line.databinding.ViewSettingsScreenBinding;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public final class ProfileScreen extends FrameLayout {
    public interface Actions {
        void run(String action);
    }

    private final Activity activity;
    private final ViewSettingsScreenBinding vb;
    private long cacheBytes;
    private final Handler timer = new Handler(Looper.getMainLooper());
    private boolean attached;
    private boolean refreshing;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            refresh();
            timer.postDelayed(this, 2500);
        }
    };

    public ProfileScreen(Activity a, Actions actions) {
        super(a);
        this.activity = a;
        this.vb = ViewSettingsScreenBinding.inflate(LayoutInflater.from(a), this, true);
        int accent = TsuyuTheme.accent();
        int link = TsuyuTheme.accentLink(accent);
        int soft = TsuyuTheme.accentSoft(accent);
        int surface = TsuyuTheme.surfaceColor();
        int line = TsuyuTheme.lineColor();

        for (MaterialCardView card : new MaterialCardView[]{vb.setCardNet, vb.setCardStability, vb.setCardComfort, vb.setCardStorage, vb.setCardApp}) {
            card.setCardBackgroundColor(surface);
            card.setStrokeColor(line);
            TsuyuMotion.applyCardRadius(card, a, 18f);
        }

        int tilePad = Ui.dp(a, 12);
        vb.setTileMobile.setBackground(TsuyuTheme.box(a, TsuyuTheme.cardColor(), line, 14f, 0.9f));
        vb.setTileMobile.setPadding(tilePad, tilePad, tilePad, tilePad);
        vb.setTileWifi.setBackground(TsuyuTheme.box(a, TsuyuTheme.cardColor(), line, 14f, 0.9f));
        vb.setTileWifi.setPadding(tilePad, tilePad, tilePad, tilePad);
        vb.setWifiVal.setTextColor(link);
        vb.setTrafficReset.setTextColor(link);
        vb.setTrafficReset.setOnClickListener(v -> {
            TsuyuMotion.haptic(v);
            Ui.confirm(a, "Сбросить счётчики?", "Начать отсчёт трафика заново? Коллекция и загрузки не изменятся.", "Сбросить", () -> {
                App.app().traffic.reset();
                refresh();
            }, "Отмена");
        });

        boolean saver = false, wifiDl = false, origTitles = false;
        try {
            if (App.app().store != null && App.app().store.ready()) {
                saver = App.app().store.dataSaver();
                wifiDl = App.app().store.wifiDownloads();
                origTitles = App.app().store.originalTitles();
            }
        } catch (Throwable ignored) {}
        bindSwitch(vb.setSwSaver, "Экономия трафика", "Снижать качество превью и предзагрузку", saver, accent, on -> {
            App.app().store.dataSaver(on);
            App.app().traffic.preferencesChanged();
            Ui.toast(a, on ? "Экономия трафика включена" : "Экономия трафика выключена");
        });
        bindSwitch(vb.setSwWifi, "Загрузки только по Wi-Fi", "Не скачивать серии через мобильную сеть", wifiDl, accent, on -> {
            App.app().store.wifiDownloads(on);
            App.app().downloads().applyRequirements();
            Ui.toast(a, on ? "Загрузки ждут Wi-Fi" : "Мобильная сеть разрешена для загрузок");
        });

        bindRow(vb.setRowAppearance, R.drawable.ic_v_palette, "Внешний вид", "Акцент, обои, шрифты и темы .tsuyu", null, soft, link, () -> actions.run("appearance"));
        bindSwitch(vb.setSwSquare, "Строгая геометрия", "Более прямые углы карточек, кнопок и диалогов", TsuyuTheme.isSquareStyle(a), accent, on -> {
            TsuyuTheme.setSquareStyle(a, on);
            Ui.refreshTheme(a);
            applyTheme();
            if (a instanceof A1) ((A1) a).applyThemeLive(true);
            Ui.toast(a, on ? "Строгая геометрия включена" : "Скруглённый стиль включён");
        });
        bindSwitch(vb.setSwOriginal, "Оригинальные названия", "Показывать японские или ромадзи-названия", origTitles, accent, on -> {
            App.app().store.smartSetting("originalTitles", on);
            Ui.toast(a, "Названия обновятся на экранах");
        });

        vb.setStorageIconWrap.setBackgroundTintList(ColorStateList.valueOf(soft));
        vb.setStorageIcon.setImageTintList(ColorStateList.valueOf(link));
        vb.setOfflineVal.setTextColor(link);
        vb.setStorageBar.setIndicatorColor(accent);
        vb.setClearCache.setOnClickListener(v -> {
            TsuyuMotion.haptic(v);
            clearCache();
        });

        bindRow(vb.setRowPlayback, R.drawable.ic_v_play_circle, "Просмотр", "Озвучка, качество и автопереход", null, soft, link, () -> actions.run("playback"));
        bindRow(vb.setRowAbout, R.drawable.ic_v_info, "О проекте", "Автор и обратная связь", null, soft, link, () -> actions.run("about"));

        vb.setVersion.setText("Tsuyu " + BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")");
        applyTheme();
        TsuyuTheme.applyCustomFont(this);
        refresh();
    }

    public void applyTheme() {
        int accent = TsuyuTheme.accent();
        int link = TsuyuTheme.accentLink(accent);
        int soft = TsuyuTheme.accentSoft(accent);
        int surface = TsuyuTheme.surfaceColor();
        int line = TsuyuTheme.lineColor();
        for (MaterialCardView card : new MaterialCardView[]{vb.setCardNet, vb.setCardStability, vb.setCardComfort, vb.setCardStorage, vb.setCardApp}) {
            card.setCardBackgroundColor(surface);
            card.setStrokeColor(line);
            TsuyuMotion.applyCardRadius(card, activity, 18f);
        }
        int tilePad = Ui.dp(activity, 12);
        vb.setTileMobile.setBackground(TsuyuTheme.box(activity, TsuyuTheme.cardColor(), line, 14f, 0.9f));
        vb.setTileMobile.setPadding(tilePad, tilePad, tilePad, tilePad);
        vb.setTileWifi.setBackground(TsuyuTheme.box(activity, TsuyuTheme.cardColor(), line, 14f, 0.9f));
        vb.setTileWifi.setPadding(tilePad, tilePad, tilePad, tilePad);
        vb.setWifiVal.setTextColor(link);
        vb.setTrafficReset.setTextColor(link);
        vb.setStorageIconWrap.setBackground(TsuyuTheme.isSquareStyle(activity)
                ? TsuyuTheme.box(activity, soft, 0, 8f, 0f)
                : TsuyuTheme.circle(activity, soft, 0, 0f));
        vb.setStorageIcon.setImageTintList(ColorStateList.valueOf(link));
        vb.setOfflineVal.setTextColor(link);
        vb.setStorageBar.setIndicatorColor(accent);
        TsuyuMotion.applyButtonRadius(vb.setClearCache, activity, 14f);
        for (ItemSwitchRowBinding sw : new ItemSwitchRowBinding[]{vb.setSwSaver, vb.setSwWifi, vb.setSwSquare, vb.setSwOriginal}) {
            TsuyuTheme.applySwitchTint(sw.swToggle, accent);
        }
        for (ItemSettingsRowBinding r : new ItemSettingsRowBinding[]{vb.setRowAppearance, vb.setRowPlayback, vb.setRowAbout}) {
            r.setIconWrap.setBackground(TsuyuTheme.isSquareStyle(activity)
                    ? TsuyuTheme.box(activity, soft, 0, 8f, 0f)
                    : TsuyuTheme.circle(activity, soft, 0, 0f));
            r.setIcon.setImageTintList(ColorStateList.valueOf(link));
        }
    }

    private interface Toggle {
        void onChanged(boolean checked);
    }

    private void bindSwitch(ItemSwitchRowBinding row, String title, String sub, boolean checked, int accent, Toggle onChange) {
        row.swTitle.setText(title);
        row.swTitle.setTypeface(Ui.typeface(activity, false));
        row.swSub.setText(sub);
        row.swSub.setVisibility(View.VISIBLE);
        row.swToggle.setChecked(checked);
        TsuyuTheme.applySwitchTint(row.swToggle, accent);
        row.swRoot.setOnClickListener(v -> row.swToggle.setChecked(!row.swToggle.isChecked()));
        row.swToggle.setOnCheckedChangeListener((btn, isChecked) -> {
            TsuyuMotion.hapticTick(btn);
            onChange.onChanged(isChecked);
        });
    }

    private void bindRow(ItemSettingsRowBinding row, int iconRes, String title, String sub, String badge, int soft, int link, Runnable onClick) {
        row.setIconWrap.setBackgroundTintList(ColorStateList.valueOf(soft));
        row.setIcon.setImageResource(iconRes);
        row.setIcon.setImageTintList(ColorStateList.valueOf(link));
        row.setTitle.setText(title);
        row.setTitle.setTypeface(Ui.typeface(activity, false));
        if (sub != null && !sub.isEmpty()) {
            row.setSub.setText(sub);
            row.setSub.setVisibility(View.VISIBLE);
        }
        if (badge != null && !badge.isEmpty()) {
            row.setBadge.setText(badge);
            row.setBadge.setVisibility(View.VISIBLE);
        }
        TsuyuMotion.ripplePress(row.setRowRoot);
        row.setRowRoot.setOnClickListener(v -> {
            TsuyuMotion.haptic(v);
            onClick.run();
        });
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attached = true;
        timer.post(tick);
    }

    @Override
    protected void onDetachedFromWindow() {
        attached = false;
        timer.removeCallbacksAndMessages(null);
        super.onDetachedFromWindow();
    }

    private void refresh() {
        try {
            JSONObject t = App.app().traffic.snapshot();
            boolean supported = t.optBoolean("supported", true);
            vb.setMobileVal.setText(supported ? Ui.bytes(t.optLong("mobile")) : "Нет данных");
            vb.setWifiVal.setText(supported ? Ui.bytes(t.optLong("wifi")) : "Нет данных");
            String since = new SimpleDateFormat("dd.MM.yyyy HH:mm", new Locale("ru")).format(new Date(t.optLong("since", System.currentTimeMillis())));
            vb.setTrafficMeta.setText("Другое: " + Ui.bytes(t.optLong("other")) + " · с " + since);
        } catch (Throwable ignored) {}
        if (refreshing) return;
        refreshing = true;
        App.app().io.execute(() -> {
            long tmp = App.app().mediaCache.temporaryBytes();
            long download = App.app().mediaCache.offlineBytes();
            long remaining = activity.getFilesDir().getUsableSpace();
            App.app().main.post(() -> {
                refreshing = false;
                if (!attached || activity.isFinishing()) return;
                cacheBytes = tmp;
                vb.setCacheVal.setText("Кэш: " + Ui.bytes(tmp));
                vb.setOfflineVal.setText("Скачанные серии: " + Ui.bytes(download));
                vb.setFreeVal.setText("Свободно на устройстве: " + Ui.bytes(remaining));
                long total = Math.max(1L, tmp + download + Math.max(remaining, 0L));
                int pct = (int) Math.max(tmp + download > 0 ? 3 : 0, Math.min(100, ((tmp + download) * 100L) / total));
                vb.setStorageBar.setProgressCompat(pct, true);
                vb.setClearCache.setEnabled(tmp > 0);
                vb.setClearCache.setAlpha(tmp > 0 ? 1f : 0.55f);
            });
        });
    }

    private void clearCache() {
        if (App.app().activePlayers > 0) {
            Ui.toast(activity, "Сначала закройте экран просмотра и окно «картинка в картинке»");
            return;
        }
        Ui.confirm(activity, "Очистить " + Ui.bytes(cacheBytes) + " кэша?", "Скачанные серии, коллекция и история не будут удалены.", "Очистить", () -> {
            try {
                WebView view = new WebView(activity);
                view.clearCache(true);
                view.destroy();
            } catch (Exception ignored) {}
            App.app().io.execute(() -> {
                App.app().mediaCache.clearTemporary();
                App.app().images.clear();
                App.app().api.clearMemory();
                App.app().main.post(() -> {
                    if (attached) {
                        Ui.toast(activity, "Кэш очищен, загрузки сохранены");
                        refresh();
                    }
                });
            });
        }, "Отмена");
    }
}
