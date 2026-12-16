package ru.kwmwslsls.tsuyu;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.view.WindowCompat;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Native lobby and chat for the watch-room endpoints in both reference sites. */
public final class RoomActivity extends Activity {
    public static final String EXTRA_TITLE = "room_title_json";
    public static final String EXTRA_CODE = "room_code";

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newFixedThreadPool(2);
    private final Runnable fallbackRefresh = new Runnable() {
        @Override public void run() {
            if (!roomCode.isEmpty() && !isFinishing()) refreshRoom(false);
            main.postDelayed(this, 12000);
        }
    };
    private Title requestedTitle;
    private SiteApiClient.Room room;
    private String roomCode = "";
    private LinearLayout page;
    private LinearLayout content;
    private LinearLayout composer;
    private EditText messageInput;
    private SiteApiClient.RoomStream stream;
    private int refreshGeneration;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), true);
        try {
            String json = getIntent().getStringExtra(EXTRA_TITLE);
            if (json != null) requestedTitle = Title.fromJson(new JSONObject(json));
        } catch (Exception ignored) { }
        roomCode = getIntent().getStringExtra(EXTRA_CODE);
        if (roomCode == null) roomCode = "";
        setContentView(buildPage());
        if (UserStore.apiBase(this).isEmpty()) showApiPrompt();
        else if (!roomCode.trim().isEmpty()) openRoom(roomCode.trim());
        else renderLobby();
    }

    @Override protected void onResume() {
        super.onResume();
        if (!roomCode.isEmpty()) {
            main.removeCallbacks(fallbackRefresh);
            main.postDelayed(fallbackRefresh, 12000);
        }
    }

    @Override protected void onPause() {
        main.removeCallbacks(fallbackRefresh);
        super.onPause();
    }

    @Override protected void onDestroy() {
        main.removeCallbacks(fallbackRefresh);
        if (stream != null) stream.close();
        io.shutdownNow();
        super.onDestroy();
    }

    private View buildPage() {
        page = Ui.column(this);
        page.setBackgroundColor(Ui.BG);
        LinearLayout header = Ui.row(this);
        header.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
        TextView back = Ui.text(this, "‹", 30, Ui.WHITE, false);
        back.setGravity(Gravity.CENTER);
        header.addView(back, new LinearLayout.LayoutParams(Ui.dp(this, 42), Ui.dp(this, 46)));
        back.setOnClickListener(v -> finish());
        LinearLayout titles = Ui.column(this);
        TextView title = Ui.text(this, "Смотреть вместе", 16, Ui.WHITE, true);
        TextView subtitle = Ui.text(this, "Комнаты и общий просмотр", 10, Ui.SECONDARY, false);
        titles.addView(title);
        LinearLayout.LayoutParams subtitleLp = new LinearLayout.LayoutParams(-1, -2);
        subtitleLp.topMargin = Ui.dp(this, 3);
        titles.addView(subtitle, subtitleLp);
        header.addView(titles, new LinearLayout.LayoutParams(0, -2, 1));
        TextView refresh = Ui.text(this, "↻", 23, Ui.BLUE, true);
        refresh.setGravity(Gravity.CENTER);
        header.addView(refresh, new LinearLayout.LayoutParams(Ui.dp(this, 42), Ui.dp(this, 44)));
        refresh.setOnClickListener(v -> { if (roomCode.isEmpty()) loadRoomList(); else refreshRoom(true); });
        page.addView(header);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        content = Ui.column(this);
        content.setPadding(Ui.dp(this, 16), Ui.dp(this, 6), Ui.dp(this, 16), Ui.dp(this, 18));
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));
        page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        composer = Ui.row(this);
        composer.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
        composer.setBackground(Ui.strokeShape(Ui.SURFACE, 15, Ui.LINE, this));
        messageInput = new EditText(this);
        messageInput.setSingleLine(true);
        messageInput.setTextSize(13);
        messageInput.setTextColor(Ui.WHITE);
        messageInput.setHintTextColor(Ui.MUTED);
        messageInput.setHint("Сообщение в комнату…");
        messageInput.setImeOptions(EditorInfo.IME_ACTION_SEND);
        messageInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        messageInput.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        composer.addView(messageInput, new LinearLayout.LayoutParams(0, Ui.dp(this, 42), 1));
        TextView send = Ui.button(this, "➤", true);
        send.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
        composer.addView(send);
        send.setOnClickListener(v -> sendMessage());
        messageInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND) { sendMessage(); return true; }
            return false;
        });
        composer.setVisibility(View.GONE);
        LinearLayout.LayoutParams composerLp = new LinearLayout.LayoutParams(-1, -2);
        composerLp.setMargins(Ui.dp(this, 12), 0, Ui.dp(this, 12), Ui.dp(this, 10));
        page.addView(composer, composerLp);
        return page;
    }

    private void showApiPrompt() {
        content.removeAllViews();
        addText(content, "Подключите сайт", 22, Ui.WHITE, true);
        addText(content, "Комнаты используют API сайта из архива. Укажите корневой HTTPS-адрес в профиле TSUYU, чтобы создавать комнаты и присоединяться по коду.", 13, Ui.SECONDARY, false).setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 16));
        TextView back = Ui.button(this, "Вернуться в TSUYU", true);
        content.addView(back);
        back.setOnClickListener(v -> finish());
    }

    private void renderLobby() {
        roomCode = "";
        if (stream != null) { stream.close(); stream = null; }
        composer.setVisibility(View.GONE);
        content.removeAllViews();
        addText(content, "Смотрите вместе", 22, Ui.WHITE, true);
        addText(content, requestedTitle == null ? "Создайте комнату для совместного просмотра или введите код приглашения." : "Выберите серию и откройте комнату для «" + requestedTitle.title + "». Делитесь кодом с друзьями.", 12, Ui.SECONDARY, false).setPadding(0, Ui.dp(this, 7), 0, Ui.dp(this, 16));

        if (requestedTitle != null) {
            LinearLayout titleCard = Ui.row(this);
            titleCard.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
            titleCard.setBackground(Ui.strokeShape(Ui.SURFACE, 13, Ui.LINE, this));
            addText(titleCard, requestedTitle.title, 14, Ui.WHITE, true);
            LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(-1, -2);
            titleLp.bottomMargin = Ui.dp(this, 10);
            content.addView(titleCard, titleLp);
            TextView create = Ui.button(this, "＋   Создать комнату", true);
            content.addView(create);
            create.setOnClickListener(v -> createRoom());
        }

        LinearLayout join = Ui.row(this);
        EditText code = new EditText(this);
        code.setSingleLine(true);
        code.setTextSize(14);
        code.setTextColor(Ui.WHITE);
        code.setHintTextColor(Ui.MUTED);
        code.setHint("Код комнаты");
        code.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        code.setBackground(Ui.strokeShape(Ui.RAISED, 10, Ui.LINE, this));
        join.addView(code, new LinearLayout.LayoutParams(0, Ui.dp(this, 48), 1));
        TextView joinButton = Ui.button(this, "Войти", true);
        LinearLayout.LayoutParams joinButtonLp = new LinearLayout.LayoutParams(-2, Ui.dp(this, 48));
        joinButtonLp.leftMargin = Ui.dp(this, 8);
        join.addView(joinButton, joinButtonLp);
        LinearLayout.LayoutParams joinLp = new LinearLayout.LayoutParams(-1, -2);
        joinLp.topMargin = Ui.dp(this, 10);
        content.addView(join, joinLp);
        joinButton.setOnClickListener(v -> {
            String value = code.getText().toString().trim().toUpperCase(java.util.Locale.ROOT);
            if (value.length() < 4) Ui.toast(this, "Введите код комнаты");
            else openRoom(value);
        });

        TextView heading = Ui.sectionTitle(this, "Открытые комнаты");
        content.addView(heading);
        loadRoomList();
    }

    private void loadRoomList() {
        if (UserStore.apiBase(this).isEmpty()) return;
        io.execute(() -> {
            List<SiteApiClient.Room> rooms = new ArrayList<>();
            try { rooms = SiteApiClient.rooms(this); } catch (Exception ignored) { }
            List<SiteApiClient.Room> result = rooms;
            main.post(() -> {
                if (!roomCode.isEmpty() || isFinishing()) return;
                for (SiteApiClient.Room room : result) {
                    LinearLayout card = Ui.column(this);
                    card.setPadding(Ui.dp(this, 12), Ui.dp(this, 11), Ui.dp(this, 12), Ui.dp(this, 11));
                    card.setBackground(Ui.strokeShape(Ui.SURFACE, 12, Ui.LINE, this));
                    TextView name = addText(card, room.name, 14, Ui.WHITE, true);
                    TextView meta = addText(card, room.title.title + " · " + room.hostName
                            + " · " + room.onlineCount + " онлайн", 11, Ui.SECONDARY, false);
                    meta.setPadding(0, Ui.dp(this, 5), 0, 0);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                    lp.bottomMargin = Ui.dp(this, 8);
                    content.addView(card, lp);
                    card.setOnClickListener(v -> openRoom(room.code));
                }
                if (result.isEmpty()) addText(content, "Публичных комнат пока нет. Создайте первую и отправьте код.", 12, Ui.MUTED, false).setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 16));
            });
        });
    }

    private void createRoom() {
        if (requestedTitle == null) return;
        TextView button = null;
        if (UserStore.apiBase(this).isEmpty()) { showApiPrompt(); return; }
        Ui.toast(this, "Создаём комнату…");
        io.execute(() -> {
            SiteApiClient.Room created = null;
            String error = "Не удалось создать комнату";
            try {
                Title target = requestedTitle;
                if (!target.backend.startsWith("site")) target = SiteApiClient.resolveTitle(this, target);
                created = SiteApiClient.createRoom(this, target, "", UserStore.apiDisplayName(this),
                        UserStore.progressSeason(this, target), UserStore.progressEpisode(this, target));
                requestedTitle = target;
            } catch (Exception e) { if (e.getMessage() != null) error = e.getMessage(); }
            SiteApiClient.Room result = created;
            String message = error;
            main.post(() -> {
                if (result == null || result.code.trim().isEmpty()) {
                    new AlertDialog.Builder(this).setTitle("Комнату не удалось создать").setMessage(message)
                            .setPositiveButton("ОК", null).show();
                    return;
                }
                openRoom(result.code);
            });
        });
    }

    private void openRoom(String code) {
        roomCode = code == null ? "" : code.trim().toUpperCase(java.util.Locale.ROOT);
        if (roomCode.isEmpty()) { renderLobby(); return; }
        composer.setVisibility(View.VISIBLE);
        refreshRoom(true);
        if (stream != null) stream.close();
        stream = SiteApiClient.openRoomStream(this, roomCode, event -> main.post(() -> {
            if (!roomCode.isEmpty() && !isFinishing()) refreshRoom(false);
        }));
        main.removeCallbacks(fallbackRefresh);
        main.postDelayed(fallbackRefresh, 12000);
    }

    private void refreshRoom(boolean showLoading) {
        if (roomCode.isEmpty()) return;
        final int generation = ++refreshGeneration;
        if (showLoading) {
            content.removeAllViews();
            addText(content, "Подключаемся к комнате " + roomCode + "…", 14, Ui.SECONDARY, false);
        }
        io.execute(() -> {
            SiteApiClient.Room found = null;
            String error = "";
            try { found = SiteApiClient.room(this, roomCode); }
            catch (Exception e) { if (e.getMessage() != null) error = e.getMessage(); }
            SiteApiClient.Room result = found;
            String message = error;
            main.post(() -> {
                if (isFinishing() || generation != refreshGeneration || roomCode.isEmpty()) return;
                if (result == null) {
                    if (showLoading) {
                        content.removeAllViews();
                        addText(content, "Не удалось открыть комнату " + roomCode, 18, Ui.WHITE, true);
                        addText(content, message, 12, Ui.SECONDARY, false).setPadding(0, Ui.dp(this, 8), 0, 0);
                        TextView retry = Ui.button(this, "К списку комнат", false);
                        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                        lp.topMargin = Ui.dp(this, 14);
                        content.addView(retry, lp);
                        retry.setOnClickListener(v -> renderLobby());
                    }
                    return;
                }
                room = result;
                renderRoom();
            });
        });
    }

    private void renderRoom() {
        content.removeAllViews();
        LinearLayout banner = Ui.column(this);
        banner.setPadding(Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14));
        banner.setBackground(Ui.strokeShape(Ui.SURFACE, 15, Ui.LINE, this));
        LinearLayout top = Ui.row(this);
        TextView code = addText(top, room.code, 21, Ui.BLUE, true);
        top.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        TextView share = Ui.text(this, "Поделиться", 11, Ui.BLUE, true);
        share.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 8));
        top.addView(share);
        share.setOnClickListener(v -> shareRoom(room.code));
        banner.addView(top);
        TextView roomTitle = addText(banner, room.name, 14, Ui.WHITE, true);
        roomTitle.setPadding(0, Ui.dp(this, 7), 0, 0);
        TextView details = addText(banner, room.title.title + " · С" + room.season + " Э" + room.episode
                + " · " + room.hostName + " · " + room.onlineCount + " онлайн", 11, Ui.SECONDARY, false);
        details.setPadding(0, Ui.dp(this, 5), 0, 0);
        content.addView(banner);

        LinearLayout controls = Ui.row(this);
        TextView previous = Ui.button(this, "− серия", false);
        TextView next = Ui.button(this, "+ серия", false);
        TextView sync = Ui.button(this, "Синхронизировать", true);
        LinearLayout.LayoutParams controlLp = new LinearLayout.LayoutParams(0, Ui.dp(this, 42), 1);
        controlLp.topMargin = Ui.dp(this, 10);
        controlLp.rightMargin = Ui.dp(this, 6);
        controls.addView(previous, controlLp);
        LinearLayout.LayoutParams nextLp = new LinearLayout.LayoutParams(0, Ui.dp(this, 42), 1);
        nextLp.topMargin = Ui.dp(this, 10);
        nextLp.rightMargin = Ui.dp(this, 6);
        controls.addView(next, nextLp);
        LinearLayout.LayoutParams syncLp = new LinearLayout.LayoutParams(0, Ui.dp(this, 42), 1.25f);
        syncLp.topMargin = Ui.dp(this, 10);
        controls.addView(sync, syncLp);
        content.addView(controls);
        previous.setOnClickListener(v -> syncRoom(room.season, Math.max(1, room.episode - 1), room.isPlaying));
        next.setOnClickListener(v -> syncRoom(room.season, room.episode + 1, room.isPlaying));
        sync.setOnClickListener(v -> syncRoom(room.season, room.episode, room.isPlaying));

        LinearLayout playerRow = Ui.row(this);
        TextView play = Ui.button(this, "▶   Открыть плеер", true);
        playerRow.addView(play);
        TextView back = Ui.button(this, "К списку", false);
        LinearLayout.LayoutParams backLp = new LinearLayout.LayoutParams(-2, -2);
        backLp.leftMargin = Ui.dp(this, 8);
        playerRow.addView(back, backLp);
        LinearLayout.LayoutParams playerLp = new LinearLayout.LayoutParams(-1, -2);
        playerLp.topMargin = Ui.dp(this, 9);
        content.addView(playerRow, playerLp);
        play.setOnClickListener(v -> launchRoomPlayer());
        back.setOnClickListener(v -> renderLobby());

        content.addView(Ui.sectionTitle(this, "Чат комнаты"));
        if (room.messages.isEmpty()) addText(content, "Сообщений пока нет — начните разговор.", 12, Ui.MUTED, false);
        for (JSONObject message : room.messages) {
            LinearLayout card = Ui.column(this);
            card.setPadding(Ui.dp(this, 10), Ui.dp(this, 9), Ui.dp(this, 10), Ui.dp(this, 9));
            card.setBackground(Ui.strokeShape(Ui.SURFACE, 11, Ui.LINE, this));
            LinearLayout authorLine = Ui.row(this);
            addText(authorLine, message.optString("authorName", "Зритель"), 11, Ui.BLUE, true);
            authorLine.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
            String time = message.optString("createdAt", "");
            if (time.length() > 16) time = time.substring(11, 16);
            addText(authorLine, time, 9, Ui.MUTED, false);
            card.addView(authorLine);
            TextView text = addText(card, message.optString("body", ""), 12, Ui.WHITE, false);
            text.setPadding(0, Ui.dp(this, 5), 0, Ui.dp(this, 7));
            LinearLayout reactions = Ui.row(this);
            for (String emoji : new String[]{"🔥", "❤️", "😂"}) {
                JSONObject values = message.optJSONObject("reactions");
                int count = values == null ? 0 : values.optInt(emoji, 0);
                TextView chip = Ui.chip(this, emoji + (count > 0 ? " " + count : ""), false);
                LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(-2, -2);
                chipLp.rightMargin = Ui.dp(this, 5);
                chip.setOnClickListener(v -> react(message.optInt("id", 0), emoji));
                reactions.addView(chip, chipLp);
            }
            card.addView(reactions);
            LinearLayout.LayoutParams messageLp = new LinearLayout.LayoutParams(-1, -2);
            messageLp.bottomMargin = Ui.dp(this, 7);
            content.addView(card, messageLp);
        }
    }

    private void syncRoom(int season, int episode, boolean playing) {
        if (room == null) return;
        int position = season == room.season && episode == room.episode ? room.positionSec : 0;
        io.execute(() -> {
            boolean ok = false;
            try { SiteApiClient.syncRoom(this, room.code, season, episode, playing, position, "Collaps HD"); ok = true; }
            catch (Exception ignored) { }
            boolean result = ok;
            main.post(() -> {
                if (result) refreshRoom(false);
                else Ui.toast(this, "Не удалось синхронизировать комнату");
            });
        });
    }

    private void sendMessage() {
        String text = messageInput.getText().toString().trim();
        if (text.isEmpty()) return;
        if (text.length() > 600) { Ui.toast(this, "Сообщение слишком длинное"); return; }
        messageInput.setEnabled(false);
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(messageInput.getWindowToken(), 0);
        io.execute(() -> {
            boolean ok = false;
            try { SiteApiClient.sendRoomMessage(this, roomCode, text, UserStore.apiDisplayName(this)); ok = true; }
            catch (Exception ignored) { }
            boolean result = ok;
            main.post(() -> {
                messageInput.setEnabled(true);
                if (result) { messageInput.setText(""); refreshRoom(false); }
                else Ui.toast(this, "Не удалось отправить сообщение");
            });
        });
    }

    private void react(int messageId, String emoji) {
        if (messageId <= 0) return;
        io.execute(() -> {
            try { SiteApiClient.reactRoomMessage(this, roomCode, messageId, emoji); } catch (Exception ignored) { }
            main.post(() -> refreshRoom(false));
        });
    }

    private void launchRoomPlayer() {
        if (room == null || room.title == null) return;
        Ui.toast(this, "Получаем ссылку на эпизод…");
        io.execute(() -> {
            String url = room.title.iframeUrl;
            String source = "Источник";
            try {
                List<Title.Variant> variants = SiteApiClient.playerVariants(this, room.title, room.season, room.episode);
                if (!variants.isEmpty()) { url = variants.get(0).url; source = variants.get(0).title; }
            } catch (Exception ignored) { }
            String playerUrl = url;
            String sourceName = source;
            main.post(() -> {
                if (playerUrl == null || playerUrl.trim().isEmpty()) {
                    Ui.toast(this, "В комнате пока нет ссылки на этот источник");
                    return;
                }
                Intent intent = new Intent(this, PlayerActivity.class);
                intent.putExtra(PlayerActivity.EXTRA_TITLE, room.title.toJson().toString());
                intent.putExtra(PlayerActivity.EXTRA_URL, playerUrl);
                intent.putExtra(PlayerActivity.EXTRA_SEASON, room.season);
                intent.putExtra(PlayerActivity.EXTRA_EPISODE, room.episode);
                intent.putExtra(PlayerActivity.EXTRA_EPISODE_TITLE, "Серия " + room.episode + " · " + sourceName);
                intent.putExtra(PlayerActivity.EXTRA_ROOM_CODE, room.code);
                startActivity(intent);
            });
        });
    }

    private void shareRoom(String code) {
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_TEXT, "Присоединяйся к просмотру в TSUYU. Код комнаты: " + code);
        startActivity(Intent.createChooser(send, "Поделиться комнатой"));
    }

    private TextView addText(LinearLayout parent, String text, float size, int color, boolean bold) {
        TextView view = Ui.text(this, text, size, color, bold);
        parent.addView(view);
        return view;
    }
}
