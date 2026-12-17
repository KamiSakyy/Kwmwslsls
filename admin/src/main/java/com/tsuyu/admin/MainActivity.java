package com.tsuyu.admin;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.*;
import androidx.core.content.FileProvider;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.*;

public class MainActivity extends Activity {
    private static final int REQ_PICK_APK = 1001;

    private FrameLayout contentHost;
    private LinearLayout bottomNav;
    private int currentTab = 0;

    // Selected APK file for upload
    private Uri selectedApkUri = null;
    private String selectedApkName = null;
    private long selectedApkSize = 0;
    private TextView apkStatusText = null;

    // Cached telemetry for instant tab switching
    private FirebaseAdmin.DetailedStats cachedStats = null;

    private final android.os.Handler liveHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private Runnable activeTabRefreshRunnable = null;
    private final Runnable autoRefreshLoop = new Runnable() {
        @Override
        public void run() {
            if (activeTabRefreshRunnable != null) {
                activeTabRefreshRunnable.run();
            }
            liveHandler.postDelayed(this, 15_000L);
        }
    };

    @Override
    protected void onResume() {
        super.onResume();
        liveHandler.removeCallbacks(autoRefreshLoop);
        liveHandler.postDelayed(autoRefreshLoop, 15_000L);
    }

    @Override
    protected void onPause() {
        super.onPause();
        liveHandler.removeCallbacks(autoRefreshLoop);
    }

    private static final class StatBox {
        final LinearLayout container;
        final TextView valView;

        StatBox(LinearLayout container, TextView valView) {
            this.container = container;
            this.valView = valView;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            Window w = getWindow();
            w.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS | WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION);
            w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            w.setStatusBarColor(UiAdmin.BG);
            w.setNavigationBarColor(UiAdmin.NAV);
        }

        LinearLayout root = UiAdmin.column(this);
        root.setBackgroundColor(UiAdmin.BG);

        contentHost = new FrameLayout(this);
        root.addView(contentHost, new LinearLayout.LayoutParams(-1, 0, 1.0f));

        bottomNav = createBottomNav();
        root.addView(bottomNav, UiAdmin.lp(this, -1, 64));

        setContentView(root);
        switchTab(0);
    }

    private void pickApk() {
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType("application/vnd.android.package-archive");
        try {
            startActivityForResult(Intent.createChooser(intent, "Выберите APK"), REQ_PICK_APK);
        } catch (Throwable t) {
            intent.setType("*/*");
            startActivityForResult(Intent.createChooser(intent, "Выберите APK"), REQ_PICK_APK);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_APK && resultCode == RESULT_OK && data != null && data.getData() != null) {
            selectedApkUri = data.getData();
            resolveApkInfo(selectedApkUri);
            if (apkStatusText != null) {
                apkStatusText.setText("Выбран файл: " + selectedApkName + " (" + UiAdmin.bytes(selectedApkSize) + ")");
                apkStatusText.setTextColor(UiAdmin.GREEN);
            }
        }
    }

    private void resolveApkInfo(Uri uri) {
        selectedApkName = "update.apk";
        selectedApkSize = 0;
        try (Cursor c = getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                int sizeIdx = c.getColumnIndex(OpenableColumns.SIZE);
                if (nameIdx >= 0) selectedApkName = c.getString(nameIdx);
                if (sizeIdx >= 0) selectedApkSize = c.getLong(sizeIdx);
            }
        } catch (Throwable ignored) {}
    }

    private LinearLayout createBottomNav() {
        LinearLayout nav = UiAdmin.row(this);
        nav.setBackgroundColor(UiAdmin.NAV);
        nav.setGravity(Gravity.CENTER);
        return nav;
    }

    private void renderBottomNav() {
        bottomNav.removeAllViews();
        String[] titles = {"Статистика", "Слежение", "Комнаты", "Релизы", "Отзывы"};
        String[] icons = {"stats", "users", "rooms", "upload", "reviews"};

        for (int i = 0; i < titles.length; i++) {
            final int index = i;
            boolean active = (currentTab == index);

            LinearLayout item = UiAdmin.column(this);
            item.setGravity(Gravity.CENTER);
            item.setPadding(UiAdmin.dp(this, 6), UiAdmin.dp(this, 6), UiAdmin.dp(this, 6), UiAdmin.dp(this, 6));

            LinearLayout pill = UiAdmin.column(this);
            pill.setGravity(Gravity.CENTER);
            pill.setPadding(UiAdmin.dp(this, 12), UiAdmin.dp(this, 4), UiAdmin.dp(this, 12), UiAdmin.dp(this, 4));
            if (active) {
                pill.setBackground(UiAdmin.shape(0xff2b2138, 999, this));
            }

            UiAdmin.Icon icon = new UiAdmin.Icon(this, icons[i]);
            icon.color = active ? UiAdmin.PURPLE : UiAdmin.MUTED;
            pill.addView(icon, UiAdmin.lp(this, 22, 22));

            item.addView(pill);

            TextView label = UiAdmin.text(this, titles[i], 10, active ? UiAdmin.PURPLE : UiAdmin.MUTED, active);
            label.setPadding(0, UiAdmin.dp(this, 2), 0, 0);
            item.addView(label);

            UiAdmin.press(item);
            item.setOnClickListener(v -> switchTab(index));

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1.0f);
            bottomNav.addView(item, lp);
        }
    }

    private void switchTab(int tab) {
        currentTab = tab;
        activeTabRefreshRunnable = null;
        renderBottomNav();
        contentHost.removeAllViews();

        switch (tab) {
            case 0:
                contentHost.addView(createStatsView());
                break;
            case 1:
                contentHost.addView(createUsersView());
                break;
            case 2:
                contentHost.addView(createRoomsView());
                break;
            case 3:
                contentHost.addView(createUpdatesView());
                break;
            case 4:
                contentHost.addView(createReviewsView());
                break;
        }
    }

    // ==========================================
    // TAB 2: ROOM MANAGEMENT (УПРАВЛЕНИЕ КОМНАТАМИ)
    // ==========================================
    private View createRoomsView() {
        ScrollView sc = new ScrollView(this);
        sc.setFillViewport(true);

        LinearLayout col = UiAdmin.column(this);
        col.setPadding(UiAdmin.dp(this, 18), UiAdmin.dp(this, 16), UiAdmin.dp(this, 18), UiAdmin.dp(this, 24));

        LinearLayout top = UiAdmin.row(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = UiAdmin.text(this, "Комнаты эфира", 22, UiAdmin.TEXT, true);
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1.0f));

        TextView refreshBtn = UiAdmin.button(this, "Обновить", false, null);
        top.addView(refreshBtn);
        col.addView(top);

        UiAdmin.space(col, 6);
        TextView countText = UiAdmin.text(this, "Всего комнат: 0 • Загружаем…", 11, UiAdmin.PURPLE, false);
        col.addView(countText);

        UiAdmin.space(col, 16);

        LinearLayout roomsList = UiAdmin.column(this);
        col.addView(roomsList);

        sc.addView(col, new ScrollView.LayoutParams(-1, -2));

        SimpleDateFormat sdf = new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault());
        sdf.setTimeZone(TimeZone.getTimeZone("GMT+3"));

        final Runnable[] loaderRef = new Runnable[1];
        loaderRef[0] = () -> FirebaseAdmin.fetchAllRooms(new FirebaseAdmin.Callback<List<FirebaseAdmin.AdminRoomItem>>() {
            @Override
            public void onSuccess(List<FirebaseAdmin.AdminRoomItem> list) {
                roomsList.removeAllViews();
                int totalOnline = 0;
                for (FirebaseAdmin.AdminRoomItem r : list) totalOnline += r.onlineCount;
                countText.setText("Активных комнат: " + list.size() + " • Всего зрителей: " + totalOnline);

                if (list.isEmpty()) {
                    TextView empty = UiAdmin.text(MainActivity.this, "Активных комнат сейчас нет", 13, UiAdmin.MUTED, false);
                    empty.setGravity(Gravity.CENTER);
                    empty.setPadding(0, UiAdmin.dp(MainActivity.this, 40), 0, 0);
                    roomsList.addView(empty);
                    return;
                }

                for (FirebaseAdmin.AdminRoomItem r : list) {
                    LinearLayout card = UiAdmin.column(MainActivity.this);
                    card.setPadding(UiAdmin.dp(MainActivity.this, 14), UiAdmin.dp(MainActivity.this, 12), UiAdmin.dp(MainActivity.this, 14), UiAdmin.dp(MainActivity.this, 12));
                    card.setBackground(UiAdmin.stroke(UiAdmin.CARD, 14, MainActivity.this));

                    // Row 1: Title + Status Badge
                    LinearLayout r1 = UiAdmin.row(MainActivity.this);
                    r1.setGravity(Gravity.CENTER_VERTICAL);

                    String tText = !r.animeTitle.isEmpty() ? r.animeTitle : (!r.title.isEmpty() ? r.title : "Комната совместного просмотра");
                    TextView t = UiAdmin.text(MainActivity.this, tText, 14, UiAdmin.TEXT, true);
                    t.setMaxLines(1);
                    t.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    r1.addView(t, new LinearLayout.LayoutParams(0, -2, 1.0f));

                    TextView badge = UiAdmin.text(MainActivity.this, r.isPrivate ? "Приватная" : "Открытая", 10, r.isPrivate ? UiAdmin.AMBER : UiAdmin.GREEN, true);
                    badge.setBackground(UiAdmin.shape(r.isPrivate ? 0x22f59e0b : 0x2210b981, 6, MainActivity.this));
                    badge.setPadding(UiAdmin.dp(MainActivity.this, 8), UiAdmin.dp(MainActivity.this, 3), UiAdmin.dp(MainActivity.this, 8), UiAdmin.dp(MainActivity.this, 3));
                    r1.addView(badge);
                    card.addView(r1);

                    UiAdmin.space(card, 6);

                    // Row 2: Series & Voice
                    String epVoice = "Серия " + (r.episode == Math.floor(r.episode) ? String.valueOf((int)r.episode) : String.valueOf(r.episode)) + " • " + (r.voice.isEmpty() ? "Оригинал" : r.voice);
                    card.addView(UiAdmin.text(MainActivity.this, epVoice, 12, UiAdmin.MUTED, false));

                    UiAdmin.space(card, 4);

                    // Row 3: Online & Start time
                    long now = System.currentTimeMillis();
                    String timeStr = now >= r.startTimeMsk ? "Эфир идёт" : ("Старт: " + sdf.format(new Date(r.startTimeMsk)) + " (МСК)");
                    String meta = "● " + r.onlineCount + "/" + r.maxMembers + " зрителей • " + timeStr;
                    card.addView(UiAdmin.text(MainActivity.this, meta, 11, now >= r.startTimeMsk ? UiAdmin.GREEN : UiAdmin.PURPLE, false));

                    UiAdmin.space(card, 10);

                    // Row 4: Actions (Copy code + Delete room)
                    LinearLayout actRow = UiAdmin.row(MainActivity.this);
                    actRow.setGravity(Gravity.CENTER_VERTICAL);

                    TextView codeView = UiAdmin.text(MainActivity.this, "Код: " + r.id, 12, UiAdmin.PURPLE, true);
                    codeView.setBackground(UiAdmin.stroke(UiAdmin.SURFACE, 8, MainActivity.this));
                    codeView.setPadding(UiAdmin.dp(MainActivity.this, 10), UiAdmin.dp(MainActivity.this, 6), UiAdmin.dp(MainActivity.this, 10), UiAdmin.dp(MainActivity.this, 6));
                    UiAdmin.press(codeView);
                    codeView.setOnClickListener(v -> {
                        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                        if (cm != null) {
                            cm.setPrimaryClip(ClipData.newPlainText("Код комнаты", r.id));
                            UiAdmin.toast(MainActivity.this, "Код " + r.id + " скопирован");
                        }
                    });
                    actRow.addView(codeView);

                    actRow.addView(new View(MainActivity.this), new LinearLayout.LayoutParams(0, 1, 1.0f));

                    TextView delBtn = UiAdmin.text(MainActivity.this, "Удалить комнату", 11, 0xffef4444, true);
                    delBtn.setBackground(UiAdmin.stroke(0x33ef4444, 8, MainActivity.this));
                    delBtn.setPadding(UiAdmin.dp(MainActivity.this, 12), UiAdmin.dp(MainActivity.this, 6), UiAdmin.dp(MainActivity.this, 12), UiAdmin.dp(MainActivity.this, 6));
                    UiAdmin.press(delBtn);
                    delBtn.setOnClickListener(v -> {
                        String name = !r.animeTitle.isEmpty() ? r.animeTitle : r.title;
                        UiAdmin.confirm(MainActivity.this, "Удалить комнату?", "Комната " + r.id + " («" + name + "») будет немедленно удалена из базы данных.", "Удалить", () -> {
                            UiAdmin.Progress prog = new UiAdmin.Progress(MainActivity.this, "Удаляем комнату…");
                            FirebaseAdmin.deleteRoom(r.id, new FirebaseAdmin.Callback<Boolean>() {
                                @Override
                                public void onSuccess(Boolean result) {
                                    prog.dismiss();
                                    UiAdmin.toast(MainActivity.this, "Комната " + r.id + " удалена");
                                    if (loaderRef[0] != null) loaderRef[0].run();
                                }
                                @Override
                                public void onError(String error) {
                                    prog.dismiss();
                                    UiAdmin.toast(MainActivity.this, "Ошибка удаления: " + error);
                                }
                            });
                        });
                    });
                    actRow.addView(delBtn);

                    card.addView(actRow);
                    roomsList.addView(card);
                    UiAdmin.space(roomsList, 10);
                }
            }

            @Override
            public void onError(String error) {
                countText.setText("Ошибка загрузки комнат: " + error);
            }
        });

        refreshBtn.setOnClickListener(v -> {
            if (loaderRef[0] != null) loaderRef[0].run();
        });
        activeTabRefreshRunnable = loaderRef[0];
        loaderRef[0].run();

        return sc;
    }

    private StatBox makeStatBox(String title, String val, int color) {
        LinearLayout b = UiAdmin.column(this);
        b.setPadding(UiAdmin.dp(this, 12), UiAdmin.dp(this, 10), UiAdmin.dp(this, 12), UiAdmin.dp(this, 10));
        b.setBackground(UiAdmin.stroke(UiAdmin.CARD, 14, this));

        TextView tvTitle = UiAdmin.label(this, title);
        b.addView(tvTitle);
        UiAdmin.space(b, 4);

        TextView tvVal = UiAdmin.text(this, val, 18, color, true);
        b.addView(tvVal);

        return new StatBox(b, tvVal);
    }

    // ==========================================
    // TAB 0: DETAILED ALL-TIME STATS & CHART
    // ==========================================
    private View createStatsView() {
        ScrollView sc = new ScrollView(this);
        sc.setFillViewport(true);

        LinearLayout col = UiAdmin.column(this);
        col.setPadding(UiAdmin.dp(this, 18), UiAdmin.dp(this, 16), UiAdmin.dp(this, 18), UiAdmin.dp(this, 24));

        LinearLayout top = UiAdmin.row(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = UiAdmin.text(this, "Аналитика Tsuyu", 22, UiAdmin.TEXT, true);
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1.0f));

        TextView liveBadge = UiAdmin.text(this, "🟢 СЛЕЖЕНИЕ 15с", 10, UiAdmin.GREEN, true);
        liveBadge.setBackground(UiAdmin.shape(0x2210b981, 6, this));
        liveBadge.setPadding(UiAdmin.dp(this, 8), UiAdmin.dp(this, 4), UiAdmin.dp(this, 8), UiAdmin.dp(this, 4));
        top.addView(liveBadge);
        UiAdmin.space(top, 8);

        TextView refreshBtn = UiAdmin.button(this, "Обновить", false, null);
        top.addView(refreshBtn);
        col.addView(top);

        UiAdmin.space(col, 6);
        TextView encNote = UiAdmin.text(this, "🔐 Вся телеметрия зашифрована RSA-2048 + AES-256. Полная история без удалений.", 11, UiAdmin.PURPLE, false);
        col.addView(encNote);

        UiAdmin.space(col, 16);

        // Grid Row 1
        LinearLayout r1 = UiAdmin.row(this);
        StatBox cardAll = makeStatBox("ВСЕГО ЗА ВСЁ ВРЕМЯ", "...", UiAdmin.CYAN);
        StatBox cardNow = makeStatBox("ОНЛАЙН СЕЙЧАС", "...", UiAdmin.GREEN);
        StatBox cardHour = makeStatBox("ЗА ЧАС", "...", UiAdmin.PURPLE);

        LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(0, -2, 1.0f);
        p1.rightMargin = UiAdmin.dp(this, 6);
        r1.addView(cardAll.container, p1);

        LinearLayout.LayoutParams p2 = new LinearLayout.LayoutParams(0, -2, 1.0f);
        p2.rightMargin = UiAdmin.dp(this, 6);
        r1.addView(cardNow.container, p2);

        LinearLayout.LayoutParams p3 = new LinearLayout.LayoutParams(0, -2, 1.0f);
        r1.addView(cardHour.container, p3);
        col.addView(r1);

        UiAdmin.space(col, 8);

        // Grid Row 2
        LinearLayout r2 = UiAdmin.row(this);
        StatBox cardToday = makeStatBox("СЕГОДНЯ УНИКАЛЬНЫХ", "...", UiAdmin.GOLD);
        StatBox cardWeek = makeStatBox("АКТИВНЫХ ЗА 7 ДНЕЙ", "...", 0xff48dbfb);
        StatBox cardReviews = makeStatBox("ОТЗЫВЫ / РЕЙТИНГ", "...", UiAdmin.GOLD);

        LinearLayout.LayoutParams p4 = new LinearLayout.LayoutParams(0, -2, 1.0f);
        p4.rightMargin = UiAdmin.dp(this, 6);
        r2.addView(cardToday.container, p4);

        LinearLayout.LayoutParams p5 = new LinearLayout.LayoutParams(0, -2, 1.0f);
        p5.rightMargin = UiAdmin.dp(this, 6);
        r2.addView(cardWeek.container, p5);

        LinearLayout.LayoutParams p6 = new LinearLayout.LayoutParams(0, -2, 1.0f);
        r2.addView(cardReviews.container, p6);
        col.addView(r2);

        UiAdmin.space(col, 20);

        // Activity Chart Card
        LinearLayout chartCard = UiAdmin.column(this);
        chartCard.setPadding(UiAdmin.dp(this, 16), UiAdmin.dp(this, 16), UiAdmin.dp(this, 16), UiAdmin.dp(this, 16));
        chartCard.setBackground(UiAdmin.stroke(UiAdmin.CARD, 16, this));

        TextView chartTitle = UiAdmin.text(this, "Динамика активности (за 7 дней)", 15, UiAdmin.TEXT, true);
        chartCard.addView(chartTitle);
        UiAdmin.space(chartCard, 4);

        TextView chartSub = UiAdmin.text(this, "Количество активных зрителей по суткам. Коснитесь точки для просмотра.", 11, UiAdmin.MUTED, false);
        chartCard.addView(chartSub);
        UiAdmin.space(chartCard, 14);

        UiAdmin.ActivityChartView chartView = new UiAdmin.ActivityChartView(this);
        chartCard.addView(chartView, new LinearLayout.LayoutParams(-1, UiAdmin.dp(this, 180)));

        col.addView(chartCard);
        UiAdmin.space(col, 16);

        // Security / Architecture Card
        LinearLayout secCard = UiAdmin.column(this);
        secCard.setPadding(UiAdmin.dp(this, 16), UiAdmin.dp(this, 14), UiAdmin.dp(this, 16), UiAdmin.dp(this, 14));
        secCard.setBackground(UiAdmin.stroke(UiAdmin.CARD, 16, this));

        TextView secTitle = UiAdmin.text(this, "🛡️ Архитектура нулевого доверия и свобода доступа", 14, UiAdmin.TEXT, true);
        secCard.addView(secTitle);
        UiAdmin.space(secCard, 6);

        String secExpl = "• Все пользовательские отзывы и технические логи шифруются на устройствах зрителей публичным ключом RSA-2048 + AES-256-GCM. Firebase RTDB хранит исключительно шифротекст.\n"
                       + "• Система банов полностью устранена: в приложении нет механизмов ограничений пользователей.\n"
                       + "• База пользователей /users/all перманентна и сохраняет исторические записи без удалений.";
        TextView secText = UiAdmin.text(this, secExpl, 11, UiAdmin.MUTED, false);
        secCard.addView(secText);
        col.addView(secCard);

        sc.addView(col, new ScrollView.LayoutParams(-1, -2));

        Runnable loader = () -> FirebaseAdmin.fetchDetailedStats(new FirebaseAdmin.Callback<FirebaseAdmin.DetailedStats>() {
            @Override
            public void onSuccess(FirebaseAdmin.DetailedStats stats) {
                cachedStats = stats;
                cardAll.valView.setText(String.valueOf(stats.totalUsersAllTime));
                cardNow.valView.setText(String.valueOf(stats.activeNow));
                cardHour.valView.setText(String.valueOf(stats.lastHour));
                cardToday.valView.setText(String.valueOf(stats.todayUnique));
                cardWeek.valView.setText(String.valueOf(stats.weekUnique));
                cardReviews.valView.setText(stats.totalReviews + " (" + String.format(Locale.US, "%.1f★", stats.avgStars) + ")");

                chartView.setData(stats.chartLabels, stats.chartValues);
            }

            @Override
            public void onError(String error) {
                UiAdmin.toast(MainActivity.this, "Ошибка загрузки статистики: " + error);
            }
        });

        activeTabRefreshRunnable = loader;
        refreshBtn.setOnClickListener(v -> loader.run());
        loader.run();

        return sc;
    }

    // ==========================================
    // TAB 1: ALL-TIME USERS REGISTRY & LIVE TRACKING
    // ==========================================
    private View createUsersView() {
        LinearLayout root = UiAdmin.column(this);
        root.setPadding(UiAdmin.dp(this, 18), UiAdmin.dp(this, 16), UiAdmin.dp(this, 18), 0);

        LinearLayout top = UiAdmin.row(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = UiAdmin.text(this, "Слежение в реальном времени", 20, UiAdmin.TEXT, true);
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1.0f));

        TextView liveBadge = UiAdmin.text(this, "🟢 LIVE 15с", 10, UiAdmin.GREEN, true);
        liveBadge.setBackground(UiAdmin.shape(0x2210b981, 6, this));
        liveBadge.setPadding(UiAdmin.dp(this, 8), UiAdmin.dp(this, 4), UiAdmin.dp(this, 8), UiAdmin.dp(this, 4));
        top.addView(liveBadge);
        UiAdmin.space(top, 8);

        TextView refreshBtn = UiAdmin.button(this, "Обновить", false, null);
        top.addView(refreshBtn);
        root.addView(top);

        UiAdmin.space(root, 4);
        TextView sub = UiAdmin.text(this, "Мониторинг пользователей Tsuyu и устройств онлайн без удалений", 11, UiAdmin.MUTED, false);
        root.addView(sub);
        UiAdmin.space(root, 12);

        // Search Bar
        LinearLayout searchBox = UiAdmin.row(this);
        searchBox.setPadding(UiAdmin.dp(this, 12), UiAdmin.dp(this, 4), UiAdmin.dp(this, 12), UiAdmin.dp(this, 4));
        searchBox.setBackground(UiAdmin.stroke(UiAdmin.SURFACE, 12, this));

        UiAdmin.Icon sIcon = new UiAdmin.Icon(this, "search");
        sIcon.color = UiAdmin.MUTED;
        searchBox.addView(sIcon, UiAdmin.lp(this, 18, 18));

        EditText etSearch = new EditText(this);
        etSearch.setHint("Поиск по UID, устройству или версии...");
        etSearch.setHintTextColor(UiAdmin.MUTED);
        etSearch.setTextColor(UiAdmin.TEXT);
        etSearch.setTextSize(13);
        etSearch.setBackgroundColor(Color.TRANSPARENT);
        etSearch.setSingleLine(true);
        etSearch.setPadding(UiAdmin.dp(this, 8), UiAdmin.dp(this, 6), UiAdmin.dp(this, 8), UiAdmin.dp(this, 6));
        searchBox.addView(etSearch, new LinearLayout.LayoutParams(0, -2, 1.0f));
        root.addView(searchBox);

        UiAdmin.space(root, 10);

        // Filter chips: All, Online, Offline
        final int[] filterMode = {0}; // 0 = all, 1 = online, 2 = offline
        LinearLayout chipsRow = UiAdmin.row(this);
        TextView chipAll = createFilterChip("Все", true);
        TextView chipOnline = createFilterChip("В сети", false);
        TextView chipOffline = createFilterChip("Офлайн", false);
        chipsRow.addView(chipAll);
        UiAdmin.space(chipsRow, 8);
        chipsRow.addView(chipOnline);
        UiAdmin.space(chipsRow, 8);
        chipsRow.addView(chipOffline);
        root.addView(chipsRow);

        UiAdmin.space(root, 12);

        ScrollView sc = new ScrollView(this);
        sc.setFillViewport(true);
        LinearLayout usersList = UiAdmin.column(this);
        usersList.setPadding(0, 0, 0, UiAdmin.dp(this, 24));
        sc.addView(usersList, new ScrollView.LayoutParams(-1, -2));
        root.addView(sc, new LinearLayout.LayoutParams(-1, 0, 1.0f));

        final SimpleDateFormat dateFmt = new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault());

        final Runnable renderUsers = () -> {
            usersList.removeAllViews();
            if (cachedStats == null || cachedStats.allUsers.isEmpty()) {
                TextView empty = UiAdmin.text(this, "Пользователей пока нет или данные загружаются…", 13, UiAdmin.MUTED, false);
                usersList.addView(empty);
                return;
            }

            String q = etSearch.getText().toString().trim().toLowerCase(Locale.ROOT);
            int count = 0;

            for (FirebaseAdmin.UserInfo u : cachedStats.allUsers) {
                if (filterMode[0] == 1 && !u.isOnline) continue;
                if (filterMode[0] == 2 && u.isOnline) continue;

                if (!q.isEmpty()) {
                    boolean match = (u.uid != null && u.uid.toLowerCase(Locale.ROOT).contains(q))
                            || (u.device != null && u.device.toLowerCase(Locale.ROOT).contains(q))
                            || (u.version != null && u.version.toLowerCase(Locale.ROOT).contains(q));
                    if (!match) continue;
                }

                count++;
                LinearLayout card = UiAdmin.column(this);
                card.setPadding(UiAdmin.dp(this, 14), UiAdmin.dp(this, 12), UiAdmin.dp(this, 14), UiAdmin.dp(this, 12));
                card.setBackground(UiAdmin.stroke(UiAdmin.CARD, 14, this));

                LinearLayout topR = UiAdmin.row(this);

                // Online indicator dot
                View dot = new View(this);
                dot.setBackground(UiAdmin.shape(u.isOnline ? UiAdmin.GREEN : 0xff555566, 999, this));
                topR.addView(dot, UiAdmin.lp(this, 9, 9));

                // Device + version
                TextView devText = UiAdmin.text(this, u.device + " · v" + u.version + " (" + u.versionCode + ")", 13, UiAdmin.TEXT, true);
                LinearLayout.LayoutParams lpDev = new LinearLayout.LayoutParams(0, -2, 1.0f);
                lpDev.leftMargin = UiAdmin.dp(this, 8);
                topR.addView(devText, lpDev);

                // Status badge
                int statusColor = u.isOnline ? UiAdmin.GREEN : UiAdmin.MUTED;
                TextView statusBadge = UiAdmin.text(this, u.statusText, 11, statusColor, u.isOnline);
                topR.addView(statusBadge);

                card.addView(topR);
                UiAdmin.space(card, 8);

                // UID row with click to copy
                LinearLayout uidRow = UiAdmin.row(this);
                TextView uidTv = UiAdmin.text(this, "UID: " + u.uid, 11, UiAdmin.MUTED, false);
                uidTv.setTextIsSelectable(true);
                uidRow.addView(uidTv, new LinearLayout.LayoutParams(0, -2, 1.0f));

                TextView copyBtn = UiAdmin.text(this, "Копировать", 10, UiAdmin.PURPLE, true);
                copyBtn.setPadding(UiAdmin.dp(this, 8), UiAdmin.dp(this, 2), UiAdmin.dp(this, 8), UiAdmin.dp(this, 2));
                copyBtn.setBackground(UiAdmin.shape(0x22a855f7, 6, this));
                UiAdmin.press(copyBtn);
                copyBtn.setOnClickListener(v -> {
                    ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(ClipData.newPlainText("UID", u.uid));
                    UiAdmin.toast(this, "UID скопирован: " + u.uid);
                });
                uidRow.addView(copyBtn);
                card.addView(uidRow);

                UiAdmin.space(card, 6);

                // Seen dates
                LinearLayout datesRow = UiAdmin.row(this);
                String firstSeenStr = u.firstSeen > 0 ? dateFmt.format(new Date(u.firstSeen)) : "Ранее";
                String lastSeenStr = u.lastSeen > 0 ? dateFmt.format(new Date(u.lastSeen)) : "Сейчас";

                TextView tvDates = UiAdmin.text(this, "Регистрация: " + firstSeenStr + " · Посл. вход: " + lastSeenStr, 10, UiAdmin.MUTED, false);
                datesRow.addView(tvDates);
                card.addView(datesRow);

                usersList.addView(card);
                UiAdmin.space(usersList, 8);
            }

            if (count == 0) {
                TextView notFound = UiAdmin.text(this, "По запросу ничего не найдено", 12, UiAdmin.MUTED, false);
                usersList.addView(notFound);
            }
        };

        // Filter button clicks
        chipAll.setOnClickListener(v -> {
            filterMode[0] = 0;
            updateChips(chipAll, chipOnline, chipOffline, 0);
            renderUsers.run();
        });
        chipOnline.setOnClickListener(v -> {
            filterMode[0] = 1;
            updateChips(chipAll, chipOnline, chipOffline, 1);
            renderUsers.run();
        });
        chipOffline.setOnClickListener(v -> {
            filterMode[0] = 2;
            updateChips(chipAll, chipOnline, chipOffline, 2);
            renderUsers.run();
        });

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int count, int after) {
                renderUsers.run();
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        Runnable loader = () -> FirebaseAdmin.fetchDetailedStats(new FirebaseAdmin.Callback<FirebaseAdmin.DetailedStats>() {
            @Override
            public void onSuccess(FirebaseAdmin.DetailedStats stats) {
                cachedStats = stats;
                renderUsers.run();
            }
            @Override
            public void onError(String error) {
                UiAdmin.toast(MainActivity.this, "Ошибка загрузки пользователей: " + error);
            }
        });

        activeTabRefreshRunnable = loader;
        refreshBtn.setOnClickListener(v -> loader.run());
        if (cachedStats != null) {
            renderUsers.run();
        } else {
            loader.run();
        }

        return root;
    }

    private TextView createFilterChip(String text, boolean active) {
        TextView chip = UiAdmin.text(this, text, 12, active ? Color.WHITE : UiAdmin.MUTED, active);
        chip.setPadding(UiAdmin.dp(this, 14), UiAdmin.dp(this, 6), UiAdmin.dp(this, 14), UiAdmin.dp(this, 6));
        chip.setBackground(UiAdmin.shape(active ? UiAdmin.PURPLE : UiAdmin.SURFACE, 14, this));
        UiAdmin.press(chip);
        return chip;
    }

    private void updateChips(TextView all, TextView on, TextView off, int mode) {
        all.setBackground(UiAdmin.shape(mode == 0 ? UiAdmin.PURPLE : UiAdmin.SURFACE, 14, this));
        all.setTextColor(mode == 0 ? Color.WHITE : UiAdmin.MUTED);

        on.setBackground(UiAdmin.shape(mode == 1 ? UiAdmin.PURPLE : UiAdmin.SURFACE, 14, this));
        on.setTextColor(mode == 1 ? Color.WHITE : UiAdmin.MUTED);

        off.setBackground(UiAdmin.shape(mode == 2 ? UiAdmin.PURPLE : UiAdmin.SURFACE, 14, this));
        off.setTextColor(mode == 2 ? Color.WHITE : UiAdmin.MUTED);
    }

    // ==========================================
    // TAB 2: RELEASES & UPDATES
    // ==========================================
    private View createUpdatesView() {
        ScrollView sc = new ScrollView(this);
        sc.setFillViewport(true);

        LinearLayout col = UiAdmin.column(this);
        col.setPadding(UiAdmin.dp(this, 18), UiAdmin.dp(this, 16), UiAdmin.dp(this, 18), UiAdmin.dp(this, 28));

        TextView title = UiAdmin.text(this, "Управление обновлениями Tsuyu", 22, UiAdmin.TEXT, true);
        col.addView(title);
        UiAdmin.space(col, 6);

        TextView sub = UiAdmin.text(this, "Публикация новых версий, Base64 APK в базе и принудительные апдейты", 12, UiAdmin.MUTED, false);
        col.addView(sub);
        UiAdmin.space(col, 18);

        // --- Card 0: Currently Active Update Status & Delete Action ---
        LinearLayout currentCard = UiAdmin.column(this);
        currentCard.setPadding(UiAdmin.dp(this, 16), UiAdmin.dp(this, 16), UiAdmin.dp(this, 16), UiAdmin.dp(this, 16));
        currentCard.setBackground(UiAdmin.stroke(UiAdmin.CARD, 16, this));

        LinearLayout curHeader = UiAdmin.row(this);
        TextView curTitle = UiAdmin.text(this, "📦 Текущее обновление в базе", 15, UiAdmin.TEXT, true);
        curHeader.addView(curTitle, new LinearLayout.LayoutParams(0, -2, 1));
        TextView refreshCurBtn = UiAdmin.button(this, "Обновить", false, null);
        curHeader.addView(refreshCurBtn);
        currentCard.addView(curHeader);
        UiAdmin.space(currentCard, 10);

        TextView curStatus = UiAdmin.text(this, "Проверка активного обновления…", 12, UiAdmin.MUTED, false);
        currentCard.addView(curStatus);
        UiAdmin.space(currentCard, 12);

        TextView deleteUpdateBtn = UiAdmin.dangerButton(this, "🗑️ Удалить обновление из базы", null);
        deleteUpdateBtn.setVisibility(View.GONE);
        currentCard.addView(deleteUpdateBtn);

        final Runnable refreshCurrentUpdate = new Runnable() {
            @Override
            public void run() {
                curStatus.setText("Загрузка статуса обновления…");
                FirebaseAdmin.getLatestUpdate(new FirebaseAdmin.Callback<FirebaseAdmin.UpdateMeta>() {
                    @Override
                    public void onSuccess(FirebaseAdmin.UpdateMeta meta) {
                        if (meta == null || meta.versionCode <= 0) {
                            curStatus.setText("⚪ В базе нет активных обновлений (удалено).\nКлиенты Tsuyu при проверке видят, что у них самая последняя версия.");
                            curStatus.setTextColor(UiAdmin.MUTED);
                            deleteUpdateBtn.setVisibility(View.GONE);
                        } else {
                            StringBuilder sb = new StringBuilder();
                            sb.append("🟢 Версия: v").append(meta.version).append(" (код ").append(meta.versionCode).append(")\n");
                            if (meta.forced) {
                                sb.append("⚡ Тип: ПРИНУДИТЕЛЬНОЕ (блокирует приложение до обновления)\n");
                            } else {
                                sb.append("ℹ️ Тип: Обычное (пользователь может обновиться позже)\n");
                            }
                            if (meta.hasBase64) {
                                sb.append("💾 Хранилище: Загружен Base64 APK в Realtime Database (").append(UiAdmin.bytes(meta.sizeBytes)).append(")\n");
                            } else if (meta.url != null && !meta.url.isEmpty()) {
                                sb.append("🔗 Ссылка: ").append(meta.url).append("\n");
                            }
                            if (meta.description != null && !meta.description.isEmpty()) {
                                sb.append("📝 Список изменений: ").append(meta.description).append("\n");
                            }
                            if (meta.publishedAt > 0) {
                                SimpleDateFormat fmt = new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault());
                                sb.append("📅 Дата публикации: ").append(fmt.format(new Date(meta.publishedAt)));
                            }
                            curStatus.setText(sb.toString().trim());
                            curStatus.setTextColor(UiAdmin.TEXT);
                            deleteUpdateBtn.setVisibility(View.VISIBLE);
                        }
                    }

                    @Override
                    public void onError(String error) {
                        curStatus.setText("Ошибка загрузки метаданных обновления: " + error);
                        curStatus.setTextColor(UiAdmin.RED);
                        deleteUpdateBtn.setVisibility(View.GONE);
                    }
                });
            }
        };

        deleteUpdateBtn.setOnClickListener(v -> {
            UiAdmin.confirm(this, "Удаление обновления", "Вы уверены, что хотите удалить активное обновление из базы данных?\n\nПосле этого клиенты Tsuyu не будут получать уведомление об обновлении.", "Удалить", () -> {
                UiAdmin.Progress p = new UiAdmin.Progress(this, "Удаление обновления…");
                FirebaseAdmin.deleteUpdate(new FirebaseAdmin.Callback<Boolean>() {
                    @Override
                    public void onSuccess(Boolean result) {
                        p.dismiss();
                        UiAdmin.toast(MainActivity.this, "Обновление успешно удалено");
                        refreshCurrentUpdate.run();
                    }

                    @Override
                    public void onError(String error) {
                        p.dismiss();
                        UiAdmin.toast(MainActivity.this, "Ошибка удаления: " + error);
                    }
                });
            });
        });
        refreshCurBtn.setOnClickListener(v -> refreshCurrentUpdate.run());
        refreshCurrentUpdate.run();
        col.addView(currentCard);
        UiAdmin.space(col, 20);

        // --- Card 1: Direct Base64 RTDB APK Upload ---
        LinearLayout base64Card = UiAdmin.column(this);
        base64Card.setPadding(UiAdmin.dp(this, 16), UiAdmin.dp(this, 16), UiAdmin.dp(this, 16), UiAdmin.dp(this, 16));
        base64Card.setBackground(UiAdmin.stroke(UiAdmin.CARD, 16, this));

        TextView b64Title = UiAdmin.text(this, "📦 Загрузка APK в Realtime Database (Base64)", 15, UiAdmin.TEXT, true);
        base64Card.addView(b64Title);
        UiAdmin.space(base64Card, 6);

        TextView b64Desc = UiAdmin.text(this, "Клиенты Tsuyu смогут скачивать и устанавливать обновление напрямую из базы без внешних серверов.", 11, UiAdmin.MUTED, false);
        base64Card.addView(b64Desc);
        UiAdmin.space(base64Card, 14);

        TextView pickApkBtn = UiAdmin.button(this, "Выбрать .apk файл на устройстве", false, this::pickApk);
        base64Card.addView(pickApkBtn);
        UiAdmin.space(base64Card, 8);

        apkStatusText = UiAdmin.text(this, selectedApkUri != null ? ("Выбран: " + selectedApkName + " (" + UiAdmin.bytes(selectedApkSize) + ")") : "Файл не выбран", 11, selectedApkUri != null ? UiAdmin.GREEN : UiAdmin.MUTED, false);
        base64Card.addView(apkStatusText);
        UiAdmin.space(base64Card, 14);

        EditText etVer = createInput("Версия (например: 1.65)", "1.65");
        base64Card.addView(etVer);
        UiAdmin.space(base64Card, 10);

        EditText etCode = createInput("Version Code (например: 69)", "69");
        etCode.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        base64Card.addView(etCode);
        UiAdmin.space(base64Card, 10);

        EditText etDesc = createInput("Описание изменений", "Умный поиск с учетом сезонов и годов, мгновенная синхронизация загрузок и оптимизация");
        base64Card.addView(etDesc);
        UiAdmin.space(base64Card, 12);

        CheckBox cbForcedB64 = new CheckBox(this);
        cbForcedB64.setText("Принудительное обновление (пользователь обязан обновиться)");
        cbForcedB64.setTextColor(UiAdmin.TEXT);
        cbForcedB64.setTextSize(12);
        base64Card.addView(cbForcedB64);
        UiAdmin.space(base64Card, 16);

        TextView uploadBtn = UiAdmin.button(this, "🚀 Загрузить APK в Realtime Database", true, () -> {
            if (selectedApkUri == null) {
                UiAdmin.toast(this, "Пожалуйста, выберите APK файл");
                return;
            }
            String v = etVer.getText().toString().trim();
            int c = 69;
            try { c = Integer.parseInt(etCode.getText().toString().trim()); } catch (Throwable ignored) {}
            String d = etDesc.getText().toString().trim();
            boolean forced = cbForcedB64.isChecked();

            UiAdmin.Progress p = new UiAdmin.Progress(this, "Кодирование и отправка APK в Firebase…");
            final int fCode = c;

            AdminApp.get().io.execute(() -> {
                try {
                    InputStream is = getContentResolver().openInputStream(selectedApkUri);
                    if (is == null) throw new Exception("Не удалось открыть файл");

                    ByteArrayOutputStream baos = new ByteArrayOutputStream();
                    byte[] buf = new byte[8192];
                    int r;
                    while ((r = is.read(buf)) != -1) baos.write(buf, 0, r);
                    is.close();

                    byte[] bytes = baos.toByteArray();
                    String base64 = Base64.encodeToString(bytes, Base64.NO_WRAP);

                    runOnUiThread(() -> p.setMessage("Отправка в Realtime Database (" + UiAdmin.bytes(bytes.length) + ")…"));

                    FirebaseAdmin.uploadApkBase64(base64, v, fCode, d, forced, new FirebaseAdmin.Callback<Boolean>() {
                        @Override
                        public void onSuccess(Boolean result) {
                            p.dismiss();
                            refreshCurrentUpdate.run();
                            UiAdmin.confirm(MainActivity.this, "Успешно!", "Файл APK (" + UiAdmin.bytes(bytes.length) + ") и версия v" + v + (forced ? " (ПРИНУДИТЕЛЬНОЕ)" : "") + " успешно опубликованы в Realtime Database!", "Отлично", null);
                        }

                        @Override
                        public void onError(String error) {
                            p.dismiss();
                            UiAdmin.toast(MainActivity.this, "Ошибка загрузки: " + error);
                        }
                    });
                } catch (Throwable t) {
                    runOnUiThread(() -> {
                        p.dismiss();
                        UiAdmin.toast(MainActivity.this, "Ошибка чтения APK: " + t.getMessage());
                    });
                }
            });
        });
        base64Card.addView(uploadBtn);
        col.addView(base64Card);

        UiAdmin.space(col, 20);

        // --- Card 2: Test Download & Install from RTDB ---
        LinearLayout testCard = UiAdmin.column(this);
        testCard.setPadding(UiAdmin.dp(this, 16), UiAdmin.dp(this, 16), UiAdmin.dp(this, 16), UiAdmin.dp(this, 16));
        testCard.setBackground(UiAdmin.stroke(UiAdmin.CARD, 16, this));

        TextView testTitle = UiAdmin.text(this, "📥 Тестирование загрузки из RTDB", 15, UiAdmin.TEXT, true);
        testCard.addView(testTitle);
        UiAdmin.space(testCard, 6);

        TextView testDesc = UiAdmin.text(this, "Скачайте APK прямо из Realtime Database и запустите установщик для проверки целостности файла.", 11, UiAdmin.MUTED, false);
        testCard.addView(testDesc);
        UiAdmin.space(testCard, 14);

        TextView dlTestBtn = UiAdmin.button(this, "Скачать и запустить установку APK из базы", false, () -> {
            UiAdmin.Progress p = new UiAdmin.Progress(this, "Скачивание APK из Realtime Database…");
            FirebaseAdmin.downloadApkBase64(new FirebaseAdmin.Callback<byte[]>() {
                @Override
                public void onSuccess(byte[] bytes) {
                    p.setMessage("Сохранение файла (" + UiAdmin.bytes(bytes.length) + ")…");
                    AdminApp.get().io.execute(() -> {
                        try {
                            File dir = new File(getCacheDir(), "updates");
                            dir.mkdirs();
                            File apkFile = new File(dir, "tsuyu_test_update.apk");
                            try (FileOutputStream fos = new FileOutputStream(apkFile)) {
                                fos.write(bytes);
                            }
                            runOnUiThread(() -> {
                                p.dismiss();
                                installApkFile(apkFile);
                            });
                        } catch (Throwable t) {
                            runOnUiThread(() -> {
                                p.dismiss();
                                UiAdmin.toast(MainActivity.this, "Ошибка сохранения: " + t.getMessage());
                            });
                        }
                    });
                }

                @Override
                public void onError(String error) {
                    p.dismiss();
                    UiAdmin.toast(MainActivity.this, "Ошибка скачивания: " + error);
                }
            });
        });
        testCard.addView(dlTestBtn);
        col.addView(testCard);

        UiAdmin.space(col, 20);

        // --- Card 3: Publish via Direct URL ---
        LinearLayout urlCard = UiAdmin.column(this);
        urlCard.setPadding(UiAdmin.dp(this, 16), UiAdmin.dp(this, 16), UiAdmin.dp(this, 16), UiAdmin.dp(this, 16));
        urlCard.setBackground(UiAdmin.stroke(UiAdmin.CARD, 16, this));

        TextView urlTitle = UiAdmin.text(this, "🔗 Публикация обновления по прямой ссылке", 15, UiAdmin.TEXT, true);
        urlCard.addView(urlTitle);
        UiAdmin.space(urlCard, 6);

        TextView urlSub = UiAdmin.text(this, "Укажите прямую ссылку на APK (например GitHub Releases, raw.githubusercontent.com или S3).", 11, UiAdmin.MUTED, false);
        urlCard.addView(urlSub);
        UiAdmin.space(urlCard, 14);

        EditText etUrlVer = createInput("Версия (например: 1.65)", "1.65");
        urlCard.addView(etUrlVer);
        UiAdmin.space(urlCard, 10);

        EditText etUrlCode = createInput("Version Code (например: 69)", "69");
        etUrlCode.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        urlCard.addView(etUrlCode);
        UiAdmin.space(urlCard, 10);

        EditText etUrlLink = createInput("Прямая ссылка на APK", "https://raw.githubusercontent.com/KamiSakyy/Kslsoxmnamlq/arena/01a0c841-kslsoxmnamlq/apk-output/Tsuyu-1.65-release.apk");
        urlCard.addView(etUrlLink);
        UiAdmin.space(urlCard, 10);

        EditText etUrlDesc = createInput("Описание изменений", "Умный поиск с учетом сезонов и годов, мгновенная синхронизация загрузок и оптимизация");
        urlCard.addView(etUrlDesc);
        UiAdmin.space(urlCard, 12);

        CheckBox cbForcedUrl = new CheckBox(this);
        cbForcedUrl.setText("Принудительное обновление (пользователь обязан обновиться)");
        cbForcedUrl.setTextColor(UiAdmin.TEXT);
        cbForcedUrl.setTextSize(12);
        urlCard.addView(cbForcedUrl);
        UiAdmin.space(urlCard, 16);

        TextView pubUrlBtn = UiAdmin.button(this, "Опубликовать по ссылке", true, () -> {
            String v = etUrlVer.getText().toString().trim();
            int c = 69;
            try { c = Integer.parseInt(etUrlCode.getText().toString().trim()); } catch (Throwable ignored) {}
            String link = etUrlLink.getText().toString().trim();
            String desc = etUrlDesc.getText().toString().trim();
            boolean forced = cbForcedUrl.isChecked();

            if (link.isEmpty()) {
                UiAdmin.toast(this, "Укажите ссылку на APK");
                return;
            }

            UiAdmin.Progress p = new UiAdmin.Progress(this, "Публикация обновления…");
            FirebaseAdmin.publishUpdate(v, c, link, desc, forced, new FirebaseAdmin.Callback<Boolean>() {
                @Override
                public void onSuccess(Boolean result) {
                    p.dismiss();
                    refreshCurrentUpdate.run();
                    UiAdmin.confirm(MainActivity.this, "Успешно!", "Обновление v" + v + (forced ? " (ПРИНУДИТЕЛЬНОЕ)" : "") + " опубликовано!", "Отлично", null);
                }

                @Override
                public void onError(String error) {
                    p.dismiss();
                    UiAdmin.toast(MainActivity.this, "Ошибка публикации: " + error);
                }
            });
        });
        urlCard.addView(pubUrlBtn);
        col.addView(urlCard);

        sc.addView(col, new ScrollView.LayoutParams(-1, -2));
        return sc;
    }

    private void installApkFile(File file) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            Uri uri;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                uri = FileProvider.getUriForFile(this, getPackageName() + ".provider", file);
            } else {
                uri = Uri.fromFile(file);
            }
            intent.setDataAndType(uri, "application/vnd.android.package-archive");
            startActivity(intent);
        } catch (Throwable t) {
            UiAdmin.toast(this, "Ошибка запуска установщика: " + t.getMessage());
        }
    }

    // ==========================================
    // TAB 3: REVIEWS (ENCRYPTED IN DATABASE)
    // ==========================================
    private View createReviewsView() {
        ScrollView sc = new ScrollView(this);
        sc.setFillViewport(true);

        LinearLayout col = UiAdmin.column(this);
        col.setPadding(UiAdmin.dp(this, 18), UiAdmin.dp(this, 16), UiAdmin.dp(this, 18), UiAdmin.dp(this, 24));

        LinearLayout top = UiAdmin.row(this);
        TextView title = UiAdmin.text(this, "Отзывы зрителей", 22, UiAdmin.TEXT, true);
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1.0f));

        TextView refreshBtn = UiAdmin.button(this, "Обновить", false, null);
        top.addView(refreshBtn);
        col.addView(top);

        UiAdmin.space(col, 6);
        TextView encNote = UiAdmin.text(this, "🔐 Отзывы зашифрованы в базе данных и расшифрованы вашим ключом", 11, UiAdmin.PURPLE, false);
        col.addView(encNote);

        UiAdmin.space(col, 16);

        LinearLayout reviewsList = UiAdmin.column(this);
        col.addView(reviewsList);

        sc.addView(col, new ScrollView.LayoutParams(-1, -2));

        Runnable loader = () -> FirebaseAdmin.fetchReviews(new FirebaseAdmin.Callback<List<FirebaseAdmin.ReviewItem>>() {
            @Override
            public void onSuccess(List<FirebaseAdmin.ReviewItem> list) {
                reviewsList.removeAllViews();
                if (list.isEmpty()) {
                    TextView empty = UiAdmin.text(MainActivity.this, "Пока нет отзывов от зрителей", 13, UiAdmin.MUTED, false);
                    reviewsList.addView(empty);
                    return;
                }
                SimpleDateFormat fmt = new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault());
                for (FirebaseAdmin.ReviewItem r : list) {
                    LinearLayout card = UiAdmin.column(MainActivity.this);
                    card.setPadding(UiAdmin.dp(MainActivity.this, 14), UiAdmin.dp(MainActivity.this, 12), UiAdmin.dp(MainActivity.this, 14), UiAdmin.dp(MainActivity.this, 12));
                    card.setBackground(UiAdmin.stroke(UiAdmin.CARD, 14, MainActivity.this));

                    LinearLayout rTop = UiAdmin.row(MainActivity.this);
                    StringBuilder stars = new StringBuilder();
                    for (int s = 0; s < r.stars; s++) stars.append("★");
                    TextView tvStars = UiAdmin.text(MainActivity.this, stars.toString(), 14, UiAdmin.GOLD, true);
                    rTop.addView(tvStars);

                    TextView tvMeta = UiAdmin.text(MainActivity.this, " · " + r.device + " (v" + r.version + ")", 11, UiAdmin.MUTED, false);
                    rTop.addView(tvMeta, new LinearLayout.LayoutParams(0, -2, 1.0f));

                    TextView delBtn = UiAdmin.text(MainActivity.this, "Удалить", 11, UiAdmin.MUTED, true);
                    delBtn.setPadding(UiAdmin.dp(MainActivity.this, 8), UiAdmin.dp(MainActivity.this, 4), UiAdmin.dp(MainActivity.this, 8), UiAdmin.dp(MainActivity.this, 4));
                    delBtn.setBackground(UiAdmin.stroke(UiAdmin.SURFACE, 8, MainActivity.this));
                    UiAdmin.press(delBtn);
                    delBtn.setOnClickListener(v -> UiAdmin.confirm(MainActivity.this, "Удаление отзыва", "Удалить этот отзыв из базы данных?", "Удалить", () -> {
                        FirebaseAdmin.deleteReview(r.id, new FirebaseAdmin.Callback<Boolean>() {
                            @Override public void onSuccess(Boolean result) {
                                UiAdmin.toast(MainActivity.this, "Отзыв удален");
                                reviewsList.removeView(card);
                            }
                            @Override public void onError(String error) {
                                UiAdmin.toast(MainActivity.this, "Ошибка удаления: " + error);
                            }
                        });
                    }));
                    rTop.addView(delBtn);

                    card.addView(rTop);

                    if (r.comment != null && !r.comment.isEmpty()) {
                        UiAdmin.space(card, 8);
                        TextView tvComment = UiAdmin.text(MainActivity.this, r.comment, 13, UiAdmin.TEXT, false);
                        card.addView(tvComment);
                    }

                    UiAdmin.space(card, 6);
                    LinearLayout footerRow = UiAdmin.row(MainActivity.this);
                    String dateStr = r.timestamp > 0 ? fmt.format(new Date(r.timestamp)) : "";
                    TextView tvDate = UiAdmin.text(MainActivity.this, dateStr, 10, UiAdmin.MUTED, false);
                    footerRow.addView(tvDate, new LinearLayout.LayoutParams(0, -2, 1.0f));

                    TextView tvDevId = UiAdmin.text(MainActivity.this, "ID: " + r.deviceId, 10, UiAdmin.MUTED, false);
                    footerRow.addView(tvDevId);

                    card.addView(footerRow);

                    reviewsList.addView(card);
                    UiAdmin.space(reviewsList, 10);
                }
            }

            @Override
            public void onError(String error) {
                UiAdmin.toast(MainActivity.this, "Ошибка загрузки отзывов: " + error);
            }
        });

        refreshBtn.setOnClickListener(v -> loader.run());
        loader.run();

        return sc;
    }

    private EditText createInput(String hint, String defaultText) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setHintTextColor(UiAdmin.MUTED);
        et.setText(defaultText != null ? defaultText : "");
        et.setTextColor(UiAdmin.TEXT);
        et.setTextSize(13);
        et.setBackground(UiAdmin.stroke(UiAdmin.SURFACE, 10, this));
        et.setPadding(UiAdmin.dp(this, 12), UiAdmin.dp(this, 10), UiAdmin.dp(this, 12), UiAdmin.dp(this, 10));
        return et;
    }
}
