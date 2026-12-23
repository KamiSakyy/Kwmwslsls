package ru.kwmwslsls.tsuyu;

import ru.kwmwslsls.pybox.R;
import ru.kwmwslsls.pybox.BuildConfig;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.content.Context;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.chaquo.python.Python;
import com.chaquo.python.android.AndroidPlatform;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Native, offline-first Python workbench. */
public class MainActivity extends Activity {
    private static final int BG = Color.rgb(11, 15, 27);
    private static final int SURFACE = Color.rgb(19, 25, 42);
    private static final int SURFACE_2 = Color.rgb(26, 34, 55);
    private static final int BORDER = Color.rgb(43, 54, 79);
    private static final int TEXT = Color.rgb(237, 242, 255);
    private static final int MUTED = Color.rgb(139, 153, 181);
    private static final int PURPLE = Color.rgb(167, 139, 250);
    private static final int MINT = Color.rgb(94, 234, 212);
    private static final int RED = Color.rgb(251, 113, 133);
    private static final String PREFS = "pypocket_workspace_v2";
    private static final int IMPORT_REQUEST = 41;
    private static final int EXPORT_REQUEST = 42;
    private static final String STARTER = "import requests\n\n# Быстрая проверка Python и сети\nprint('Python готов!')\nprint('requests:', requests.__version__)\n\ntry:\n    response = requests.get('https://httpbin.org/get', timeout=15)\n    print('HTTP:', response.status_code)\n    print('Соединение:', 'успешно' if response.ok else 'ошибка')\nexcept requests.RequestException as error:\n    print('Сетевая ошибка:', error)\n";

    private static final class Script {
        String id;
        String name;
        String code;
        Script(String id, String name, String code) { this.id = id; this.name = name; this.code = code; }
    }

    private final ArrayList<Script> scripts = new ArrayList<>();
    private final ExecutorService pythonQueue = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int activeIndex = 0;
    private boolean keepVariables = true;
    private boolean pythonReady = false;
    private boolean busy = false;
    private int editRevision = 0;
    private LinearLayout root, tabs, gutter;
    private EditText editor;
    private TextView lineNumbers, fileTitle, errorBar, consoleText, consoleState, variableChip, pythonVersionLabel, runCurrent, runAll;
    private ScrollView consoleScroll;
    private View editorCard;
    private final Runnable persistRunnable = this::persistWorkspace;
    private final Runnable highlightRunnable = this::highlightAndValidate;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        if (android.os.Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        getWindow().getDecorView().setSystemUiVisibility(0);
        loadWorkspace();
        buildInterface();
        bindActiveScript();
        renderTabs();
        renderLines();
        setContentView(root);
        setStatus("Подготавливаем Python 3.12…", MUTED);
        pythonQueue.execute(() -> {
            try {
                if (!Python.isStarted()) Python.start(new AndroidPlatform(getApplicationContext()));
                String version = Python.getInstance().getModule("sys").get("version").toString();
                final String shortVersion = version.split("\\s+", 2)[0];
                runOnUiThread(() -> {
                    pythonReady = true;
                    pythonVersionLabel.setText("PyPocket " + BuildConfig.VERSION_NAME + " · Python " + shortVersion);
                    setStatus("CPython " + shortVersion + " готов · requests подключён", MINT);
                    validateActiveCode();
                });
            } catch (Throwable error) {
                runOnUiThread(() -> {
                    pythonReady = false;
                    setStatus("Не удалось запустить Python", RED);
                    appendLog("✕ Ошибка инициализации Python\n" + error.getClass().getSimpleName() + ": " + safeMessage(error));
                });
            }
        });
    }

    private void buildInterface() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(17), dp(10), dp(17), dp(10));
        GradientDrawable backdrop = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{Color.rgb(15, 19, 35), BG, BG});
        root.setBackground(backdrop);
        final int horizontalInset = dp(17);
        final int verticalInset = dp(10);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            int topInset;
            int bottomInset;
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(android.view.WindowInsets.Type.systemBars());
                topInset = bars.top;
                bottomInset = bars.bottom;
            } else {
                topInset = insets.getSystemWindowInsetTop();
                bottomInset = insets.getSystemWindowInsetBottom();
            }
            view.setPadding(horizontalInset, verticalInset + topInset, horizontalInset, verticalInset + bottomInset);
            return insets;
        });

        LinearLayout appBar = new LinearLayout(this);
        appBar.setGravity(Gravity.CENTER_VERTICAL);
        appBar.setPadding(0, dp(3), 0, dp(8));
        ImageButton logo = iconButton(R.drawable.ic_pypocket_logo, 44);
        logo.setBackground(background(PURPLE, 16, PURPLE));
        appBar.addView(logo, lp(44, 44));
        LinearLayout brand = column();
        brand.setPadding(dp(11), 0, 0, 0);
        TextView title = label("PyPocket", 20, TEXT, true);
        brand.addView(title);
        TextView caption = label("PYTHON WORKSPACE", 9, MUTED, true);
        caption.setLetterSpacing(.12f);
        brand.addView(caption);
        appBar.addView(brand, new LinearLayout.LayoutParams(0, -2, 1));
        variableChip = label("●  ПЕРЕМЕННЫЕ: ВКЛ", 10, MINT, true);
        variableChip.setPadding(dp(10), dp(9), dp(10), dp(9));
        variableChip.setBackground(background(Color.rgb(18, 48, 53), 20, Color.rgb(35, 86, 88)));
        variableChip.setText(keepVariables ? "●  ПЕРЕМЕННЫЕ: ВКЛ" : "○  ПЕРЕМЕННЫЕ: ВЫКЛ");
        variableChip.setTextColor(keepVariables ? MINT : MUTED);
        variableChip.setOnClickListener(v -> toggleVariables());
        appBar.addView(variableChip);
        ImageButton more = iconButton(R.drawable.ic_more, 42);
        more.setOnClickListener(this::showMenu);
        appBar.addView(more, lp(42, 42));
        root.addView(appBar);

        LinearLayout status = new LinearLayout(this);
        status.setGravity(Gravity.CENTER_VERTICAL);
        TextView statusDot = label("●", 10, MINT, true);
        status.addView(statusDot);
        consoleState = label("  Python готовится…", 12, MUTED, false);
        status.addView(consoleState, new LinearLayout.LayoutParams(0, -2, 1));
        pythonVersionLabel = label("Python 3.12", 10, PURPLE, true);
        pythonVersionLabel.setPadding(dp(10), dp(5), dp(10), dp(5));
        pythonVersionLabel.setBackground(background(Color.rgb(36, 31, 63), 18, Color.rgb(71, 59, 111)));
        status.addView(pythonVersionLabel);
        root.addView(status);

        LinearLayout fileRow = new LinearLayout(this);
        fileRow.setGravity(Gravity.CENTER_VERTICAL);
        fileRow.setPadding(dp(2), dp(12), 0, dp(7));
        fileTitle = label("script.py", 13, TEXT, true);
        fileRow.addView(fileTitle, new LinearLayout.LayoutParams(0, -2, 1));
        TextView saveHint = label("АВТОСОХРАНЕНИЕ", 9, MUTED, true);
        fileRow.addView(saveHint);
        root.addView(fileRow);

        HorizontalScrollView tabScroller = new HorizontalScrollView(this);
        tabScroller.setHorizontalScrollBarEnabled(false);
        tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabScroller.addView(tabs);
        root.addView(tabScroller, lp(-1, 45));

        editorCard = new LinearLayout(this);
        ((LinearLayout) editorCard).setOrientation(LinearLayout.VERTICAL);
        editorCard.setBackground(background(SURFACE, 20, BORDER));
        editorCard.setClipToOutline(true);
        LinearLayout editorToolbar = new LinearLayout(this);
        editorToolbar.setGravity(Gravity.CENTER_VERTICAL);
        editorToolbar.setPadding(dp(13), dp(8), dp(10), dp(8));
        TextView fileIcon = label("‹/›", 13, PURPLE, true);
        editorToolbar.addView(fileIcon);
        TextView language = label("  Python", 12, TEXT, true);
        editorToolbar.addView(language, new LinearLayout.LayoutParams(0, -2, 1));
        TextView add = label("＋", 21, MUTED, false);
        add.setGravity(Gravity.CENTER);
        add.setOnClickListener(v -> createScript());
        editorToolbar.addView(add, lp(40, 34));
        TextView menu = label("···", 22, MUTED, true);
        menu.setGravity(Gravity.CENTER);
        menu.setOnClickListener(this::showMenu);
        editorToolbar.addView(menu, lp(40, 34));
        ((LinearLayout) editorCard).addView(editorToolbar);

        LinearLayout codeRow = new LinearLayout(this);
        codeRow.setGravity(Gravity.TOP);
        codeRow.setBackground(background(Color.rgb(14, 19, 33), 0, Color.rgb(14, 19, 33)));
        gutter = new LinearLayout(this);
        gutter.setOrientation(LinearLayout.VERTICAL);
        gutter.setGravity(Gravity.TOP | Gravity.RIGHT);
        gutter.setPadding(dp(9), dp(11), dp(8), dp(10));
        gutter.setBackgroundColor(Color.rgb(17, 23, 38));
        lineNumbers = label("1", 13, Color.rgb(96, 111, 142), false);
        lineNumbers.setTypeface(Typeface.MONOSPACE);
        lineNumbers.setGravity(Gravity.TOP | Gravity.RIGHT);
        gutter.addView(lineNumbers);
        codeRow.addView(gutter, lp(43, -1));
        editor = new EditText(this);
        editor.setGravity(Gravity.TOP | Gravity.LEFT);
        editor.setTextSize(13);
        editor.setTypeface(Typeface.MONOSPACE);
        editor.setTextColor(TEXT);
        editor.setHintTextColor(MUTED);
        editor.setHint("# Напишите Python-код…");
        editor.setPadding(dp(12), dp(11), dp(12), dp(12));
        editor.setBackgroundColor(Color.TRANSPARENT);
        editor.setSingleLine(false);
        editor.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        editor.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        editor.setHorizontallyScrolling(true);
        editor.setMinLines(8);
        codeRow.addView(editor, new LinearLayout.LayoutParams(0, -1, 1));
        ((LinearLayout) editorCard).addView(codeRow, new LinearLayout.LayoutParams(-1, 0, 1));
        errorBar = label("✓  Синтаксис проверяется по мере ввода", 11, MUTED, false);
        errorBar.setPadding(dp(13), dp(8), dp(13), dp(10));
        ((LinearLayout) editorCard).addView(errorBar);
        LinearLayout.LayoutParams editorCardParams = new LinearLayout.LayoutParams(-1, 0, 1.35f);
        editorCardParams.setMargins(0, dp(6), 0, dp(11));
        root.addView(editorCard, editorCardParams);

        LinearLayout consoleHeader = new LinearLayout(this);
        consoleHeader.setGravity(Gravity.CENTER_VERTICAL);
        TextView consoleTitle = label("ЖУРНАЛ  /  КОНСОЛЬ", 10, MUTED, true);
        consoleTitle.setLetterSpacing(.12f);
        consoleHeader.addView(consoleTitle, new LinearLayout.LayoutParams(0, -2, 1));
        TextView copy = label("КОПИРОВАТЬ", 9, PURPLE, true);
        copy.setPadding(dp(7), dp(7), dp(6), dp(7));
        copy.setOnClickListener(v -> copyConsole());
        consoleHeader.addView(copy);
        TextView clear = label("ОЧИСТИТЬ", 9, MUTED, true);
        clear.setPadding(dp(8), dp(7), dp(4), dp(7));
        clear.setOnClickListener(v -> consoleText.setText("Запусти скрипт — вывод и ошибки появятся здесь."));
        consoleHeader.addView(clear);
        root.addView(consoleHeader);

        consoleScroll = new ScrollView(this);
        consoleScroll.setFillViewport(true);
        consoleScroll.setBackground(background(SURFACE, 16, BORDER));
        consoleText = label("Запусти скрипт — вывод и ошибки появятся здесь.", 12, MUTED, false);
        consoleText.setTypeface(Typeface.MONOSPACE);
        consoleText.setGravity(Gravity.TOP | Gravity.LEFT);
        consoleText.setPadding(dp(13), dp(12), dp(13), dp(14));
        consoleScroll.addView(consoleText);
        LinearLayout.LayoutParams consoleParams = new LinearLayout.LayoutParams(-1, 0, .8f);
        consoleParams.setMargins(0, dp(7), 0, dp(11));
        root.addView(consoleScroll, consoleParams);

        LinearLayout actions = new LinearLayout(this);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        runCurrent = actionButton("▶   Запустить", PURPLE, BG);
        runAll = actionButton("⏵  Запустить всё", SURFACE_2, TEXT);
        LinearLayout.LayoutParams runParams = new LinearLayout.LayoutParams(0, dp(50), 1.08f);
        runParams.setMargins(0, 0, dp(8), 0);
        actions.addView(runCurrent, runParams);
        actions.addView(runAll, new LinearLayout.LayoutParams(0, dp(50), 1));
        root.addView(actions);
        runCurrent.setOnClickListener(v -> runScripts(false));
        runAll.setOnClickListener(v -> runScripts(true));

        editor.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                editRevision++;
                if (activeIndex < scripts.size()) scripts.get(activeIndex).code = s.toString();
                renderLines();
                handler.removeCallbacks(persistRunnable);
                handler.postDelayed(persistRunnable, 350);
                handler.removeCallbacks(highlightRunnable);
                handler.postDelayed(highlightRunnable, 450);
            }
            @Override public void afterTextChanged(Editable s) {}
        });
    }

    private void bindActiveScript() {
        if (scripts.isEmpty()) return;
        Script script = scripts.get(activeIndex);
        editor.setText(script.code);
        fileTitle.setText(script.name);
        editor.setSelection(editor.length());
        clearError();
    }

    private void renderTabs() {
        if (tabs == null) return;
        tabs.removeAllViews();
        for (int i = 0; i < scripts.size(); i++) {
            final int index = i;
            Script script = scripts.get(i);
            LinearLayout tab = new LinearLayout(this);
            tab.setGravity(Gravity.CENTER_VERTICAL);
            boolean selected = i == activeIndex;
            tab.setPadding(dp(12), 0, dp(8), 0);
            tab.setBackground(background(selected ? SURFACE_2 : BG, 14, selected ? BORDER : BG));
            TextView name = label(script.name, 11, selected ? TEXT : MUTED, selected);
            tab.addView(name);
            TextView close = label("×", 16, selected ? PURPLE : MUTED, false);
            close.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams closeLp = lp(25, 34);
            closeLp.setMargins(dp(5), 0, 0, 0);
            tab.addView(close, closeLp);
            close.setOnClickListener(v -> deleteScript(index));
            tab.setOnClickListener(v -> selectScript(index));
            LinearLayout.LayoutParams tabLp = lp(-2, 36);
            tabLp.setMargins(0, 0, dp(7), 0);
            tabs.addView(tab, tabLp);
        }
        TextView plus = label("＋", 19, MINT, true);
        plus.setGravity(Gravity.CENTER);
        plus.setBackground(background(Color.rgb(18, 48, 53), 13, Color.rgb(35, 86, 88)));
        plus.setOnClickListener(v -> createScript());
        tabs.addView(plus, lp(38, 36));
    }

    private void selectScript(int index) {
        if (index < 0 || index >= scripts.size() || index == activeIndex) return;
        saveEditorToModel();
        activeIndex = index;
        bindActiveScript();
        renderTabs();
        validateActiveCode();
    }

    private void createScript() {
        saveEditorToModel();
        final int number = scripts.size() + 1;
        String name = String.format(Locale.US, "script_%02d.py", number);
        scripts.add(new Script(java.util.UUID.randomUUID().toString(), name, "# " + name + "\n\n"));
        activeIndex = scripts.size() - 1;
        bindActiveScript();
        renderTabs();
        persistWorkspace();
        editor.requestFocus();
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(editor, InputMethodManager.SHOW_IMPLICIT);
    }

    private void deleteScript(int index) {
        if (scripts.size() <= 1) {
            toast("Нужен хотя бы один скрипт в проекте");
            return;
        }
        Script doomed = scripts.get(index);
        new AlertDialog.Builder(this)
            .setTitle("Удалить «" + doomed.name + "»?")
            .setMessage("Скрипт будет удалён из локального проекта.")
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Удалить", (d, w) -> {
                scripts.remove(index);
                if (activeIndex > index) activeIndex--;
                else if (activeIndex == index) activeIndex = Math.min(index, scripts.size() - 1);
                bindActiveScript();
                renderTabs();
                persistWorkspace();
            }).show();
    }

    private void showMenu(View anchor) {
        PopupMenu popup = new PopupMenu(this, anchor);
        popup.getMenu().add("＋  Новый скрипт");
        popup.getMenu().add("✎  Переименовать текущий");
        popup.getMenu().add("▣  Дублировать текущий");
        popup.getMenu().add("↑  Переместить выше в очереди");
        popup.getMenu().add("↓  Переместить ниже в очереди");
        popup.getMenu().add("⇧  Открыть .py файл");
        popup.getMenu().add("⇩  Сохранить как .py");
        popup.getMenu().add("⟳  Сбросить переменные Python");
        popup.getMenu().add("ⓘ  О приложении");
        popup.setOnMenuItemClickListener(item -> {
            String title = item.getTitle().toString();
            if (title.contains("Новый")) createScript();
            else if (title.contains("Переименовать")) renameScript();
            else if (title.contains("Дублировать")) duplicateScript();
            else if (title.contains("выше")) moveScript(-1);
            else if (title.contains("ниже")) moveScript(1);
            else if (title.contains("Открыть")) openPythonFile();
            else if (title.contains("Сохранить")) savePythonFile();
            else if (title.contains("Сбросить")) resetPythonNamespace();
            else if (title.contains("О приложении")) showAbout();
            return true;
        });
        popup.show();
    }


    private void duplicateScript() {
        saveEditorToModel();
        Script source = scripts.get(activeIndex);
        String name = source.name.endsWith(".py") ? source.name.substring(0, source.name.length() - 3) + "_copy.py" : source.name + "_copy.py";
        scripts.add(activeIndex + 1, new Script(java.util.UUID.randomUUID().toString(), name, source.code));
        activeIndex++;
        bindActiveScript();
        renderTabs();
        persistWorkspace();
        toast("Копия добавлена в очередь");
    }

    private void moveScript(int delta) {
        int destination = activeIndex + delta;
        if (destination < 0 || destination >= scripts.size()) {
            toast(delta < 0 ? "Скрипт уже первый в очереди" : "Скрипт уже последний в очереди");
            return;
        }
        saveEditorToModel();
        java.util.Collections.swap(scripts, activeIndex, destination);
        activeIndex = destination;
        renderTabs();
        persistWorkspace();
        toast("Порядок очереди обновлён");
    }

    private void renameScript() {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(scripts.get(activeIndex).name);
        input.setSelectAllOnFocus(true);
        input.setPadding(dp(16), dp(12), dp(16), dp(12));
        new AlertDialog.Builder(this).setTitle("Имя скрипта")
            .setView(input).setNegativeButton("Отмена", null)
            .setPositiveButton("Готово", (d, w) -> {
                String value = input.getText().toString().trim();
                if (!value.isEmpty()) {
                    if (!value.toLowerCase(Locale.ROOT).endsWith(".py")) value += ".py";
                    scripts.get(activeIndex).name = value;
                    fileTitle.setText(value);
                    renderTabs();
                    persistWorkspace();
                }
            }).show();
    }

    private void openPythonFile() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("text/x-python");
        startActivityForResult(intent, IMPORT_REQUEST);
    }

    private void savePythonFile() {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("text/x-python");
        intent.putExtra(Intent.EXTRA_TITLE, scripts.get(activeIndex).name);
        startActivityForResult(intent, EXPORT_REQUEST);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        try {
            if (requestCode == IMPORT_REQUEST) {
                StringBuilder text = new StringBuilder();
                try (InputStream in = getContentResolver().openInputStream(uri);
                     BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) text.append(line).append('\n');
                }
                String name = uri.getLastPathSegment();
                if (name == null || name.trim().isEmpty()) name = "imported.py";
                scripts.add(new Script(java.util.UUID.randomUUID().toString(), name, text.toString()));
                activeIndex = scripts.size() - 1;
                bindActiveScript();
                renderTabs();
                persistWorkspace();
                toast("Скрипт добавлен в проект");
            } else if (requestCode == EXPORT_REQUEST) {
                saveEditorToModel();
                try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                    out.write(scripts.get(activeIndex).code.getBytes(StandardCharsets.UTF_8));
                }
                toast("Файл сохранён");
            }
        } catch (Exception e) { toast("Не удалось обработать файл: " + safeMessage(e)); }
    }

    private void runScripts(boolean all) {
        if (busy) return;
        if (!pythonReady) { toast("Python ещё запускается — подожди пару секунд"); return; }
        saveEditorToModel();
        ArrayList<Script> batch = new ArrayList<>();
        if (all) batch.addAll(scripts); else batch.add(scripts.get(activeIndex));
        JSONArray request = new JSONArray();
        for (Script script : batch) {
            JSONObject obj = new JSONObject();
            try { obj.put("id", script.id); obj.put("name", script.name); obj.put("code", script.code); }
            catch (Exception ignored) {}
            request.put(obj);
        }
        final boolean resetNamespace = !keepVariables;
        busy = true;
        setButtonsEnabled(false);
        clearError();
        consoleText.setText("▶  Запуск " + (all ? batch.size() + " скриптов по порядку" : batch.get(0).name) + "…\n");
        setStatus(all ? "Последовательный запуск…" : "Скрипт выполняется…", PURPLE);
        final int revision = editRevision;
        pythonQueue.execute(() -> {
            String raw;
            try {
                raw = Python.getInstance().getModule("runner")
                    .callAttr("run_scripts", request.toString(), resetNamespace).toString();
            } catch (Throwable t) {
                raw = "[{\"ok\":false,\"name\":\"Python\",\"output\":\"" + jsonEscape(t.getClass().getSimpleName() + ": " + safeMessage(t)) + "\",\"line\":0,\"error\":\"Ошибка исполнения Python\"}]";
            }
            final String resultJson = raw;
            runOnUiThread(() -> finishRun(batch, resultJson, revision));
        });
    }

    private void finishRun(List<Script> batch, String json, int startRevision) {
        busy = false;
        setButtonsEnabled(true);
        StringBuilder log = new StringBuilder();
        String stamp = new java.text.SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new java.util.Date());
        log.append("●  ").append(stamp).append("  ·  ").append(batch.size() == 1 ? "Запуск скрипта" : "Последовательный запуск").append("\n\n");
        String firstError = null;
        int errorLine = 0;
        String errorName = "";
        int completed = 0;
        try {
            JSONArray results = new JSONArray(json);
            for (int i = 0; i < results.length(); i++) {
                JSONObject result = results.getJSONObject(i);
                boolean ok = result.optBoolean("ok", false);
                String name = result.optString("name", "script.py");
                String output = result.optString("output", "");
                log.append(ok ? "✓  " : "✕  ").append(name).append('\n');
                if (!ok && !result.optString("error", "").isEmpty()) log.append("   Ошибка: ").append(friendlyError(result.optString("error"))).append('\n');
                if (!output.isEmpty()) log.append(output.endsWith("\n") ? output : output + "\n");
                log.append('\n');
                if (ok) completed++;
                else if (firstError == null) {
                    firstError = result.optString("error", "Ошибка выполнения");
                    errorLine = result.optInt("line", 0);
                    errorName = name;
                }
            }
        } catch (Exception e) { log.append("✕  Не удалось прочитать результат: ").append(safeMessage(e)); }
        String finalLog = log.toString().trim().isEmpty() ? "Выполнение завершено без вывода." : log.toString();
        SpannableString styledLog = new SpannableString(finalLog);
        int cursor = 0;
        while (cursor < finalLog.length()) {
            int lineEnd = finalLog.indexOf('\n', cursor);
            if (lineEnd < 0) lineEnd = finalLog.length();
            int color = finalLog.startsWith("✓  ", cursor) ? MINT : (finalLog.startsWith("✕  ", cursor) ? RED : Color.rgb(203, 213, 232));
            if (lineEnd > cursor) styledLog.setSpan(new ForegroundColorSpan(color), cursor, lineEnd, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            cursor = lineEnd + 1;
        }
        consoleText.setText(styledLog);
        consoleScroll.post(() -> consoleScroll.fullScroll(View.FOCUS_DOWN));
        if (firstError != null) {
            setStatus("Выполнение остановлено · ошибка в " + errorName, RED);
            if (errorName.equals(scripts.get(activeIndex).name) && errorLine > 0 && startRevision == editRevision) showError(errorName, errorLine, firstError, true);
            else {
                int failed = findScript(errorName);
                if (failed >= 0) selectScript(failed);
                if (errorLine > 0) showError(errorName, errorLine, firstError, true);
            }
        } else {
            setStatus("Готово · успешно выполнено: " + completed, MINT);
            clearError();
        }
        persistWorkspace();
    }

    private void highlightAndValidate() {
        if (editor == null || !pythonReady) { highlightJava(); return; }
        highlightJava();
        validateActiveCode();
    }

    private void highlightJava() {
        Editable text = editor.getText();
        ForegroundColorSpan[] old = text.getSpans(0, text.length(), ForegroundColorSpan.class);
        for (ForegroundColorSpan span : old) text.removeSpan(span);
        String value = text.toString();
        applyPattern(text, value, "(?m)#.*$", Color.rgb(115, 132, 158));
        applyPattern(text, value, "(?s)(\"\"\".*?\"\"\"|'''.*?'''|\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*')", Color.rgb(250, 204, 140));
        applyPattern(text, value, "\\b(?:False|None|True|and|as|assert|async|await|break|class|continue|def|del|elif|else|except|finally|for|from|global|if|import|in|is|lambda|nonlocal|not|or|pass|raise|return|try|while|with|yield)\\b", PURPLE);
        applyPattern(text, value, "\\b(?:print|len|range|str|int|float|list|dict|set|tuple|bool|open|type|super|enumerate|zip|map|filter|sum|min|max|abs|any|all|sorted|reversed|isinstance|issubclass|Exception|ValueError|TypeError|RuntimeError)\\b", MINT);
        applyPattern(text, value, "\\b\\d+(?:\\.\\d+)?\\b", Color.rgb(125, 211, 252));
        applyPattern(text, value, "(?<=def )[_\\p{L}][\\w]*|(?<=class )[_\\p{L}][\\w]*", Color.rgb(253, 224, 71));
    }

    private void applyPattern(Editable target, String text, String regex, int color) {
        try {
            Matcher matcher = Pattern.compile(regex).matcher(text);
            while (matcher.find()) target.setSpan(new ForegroundColorSpan(color), matcher.start(), matcher.end(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        } catch (Exception ignored) {}
    }

    private void validateActiveCode() {
        if (!pythonReady || scripts.isEmpty()) return;
        final String source = editor.getText().toString();
        final int revision = editRevision;
        pythonQueue.execute(() -> {
            try {
                String result = Python.getInstance().getModule("runner").callAttr("validate", source).toString();
                JSONObject check = new JSONObject(result);
                runOnUiThread(() -> {
                    if (revision != editRevision || busy) return;
                    if (check.optBoolean("ok", true)) clearError();
                    else showError(scripts.get(activeIndex).name, check.optInt("line", 1), check.optString("error", "Синтаксическая ошибка"), false);
                });
            } catch (Throwable ignored) {}
        });
    }

    private void showError(String file, int line, String message, boolean jumpToLine) {
        if (errorBar == null) return;
        errorBar.setText("✕  " + file + " · строка " + Math.max(1, line) + " · " + friendlyError(message));
        errorBar.setTextColor(RED);
        errorBar.setBackgroundColor(Color.rgb(54, 25, 40));
        if (file.equals(scripts.get(activeIndex).name)) {
            int offset = lineStart(editor.getText().toString(), line);
            if (jumpToLine) {
                editor.requestFocus();
                editor.setSelection(Math.min(offset, editor.length()));
            }
            editor.setError("Ошибка в строке " + line);
            int start = Math.max(0, offset);
            int end = editor.getText().toString().indexOf('\n', start);
            if (end < 0) end = editor.length();
            if (end > start) editor.getText().setSpan(new android.text.style.BackgroundColorSpan(Color.rgb(65, 28, 43)), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    private void clearError() {
        if (errorBar == null) return;
        errorBar.setText("✓  Синтаксис Python проверяется по мере ввода");
        errorBar.setTextColor(MUTED);
        errorBar.setBackgroundColor(Color.TRANSPARENT);
        editor.setError(null);
        android.text.style.BackgroundColorSpan[] spans = editor.getText().getSpans(0, editor.length(), android.text.style.BackgroundColorSpan.class);
        for (android.text.style.BackgroundColorSpan span : spans) editor.getText().removeSpan(span);
    }

    private int lineStart(String source, int line) {
        int pos = 0;
        for (int i = 1; i < Math.max(1, line); i++) {
            int next = source.indexOf('\n', pos);
            if (next < 0) return source.length();
            pos = next + 1;
        }
        return pos;
    }

    private void renderLines() {
        if (editor == null) return;
        int count = Math.max(1, editor.getText().toString().split("\\n", -1).length);
        StringBuilder numbers = new StringBuilder();
        for (int i = 1; i <= count; i++) numbers.append(i).append(i == count ? "" : "\n");
        lineNumbers.setText(numbers.toString());
    }

    private void toggleVariables() {
        keepVariables = !keepVariables;
        variableChip.setText(keepVariables ? "●  ПЕРЕМЕННЫЕ: ВКЛ" : "○  ПЕРЕМЕННЫЕ: ВЫКЛ");
        variableChip.setTextColor(keepVariables ? MINT : MUTED);
        variableChip.setBackground(background(keepVariables ? Color.rgb(18, 48, 53) : SURFACE_2, 20, BORDER));
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean("keep_variables", keepVariables).apply();
        toast(keepVariables ? "Общие переменные включены" : "Скрипты будут запускаться в чистом окружении");
    }

    private void resetPythonNamespace() {
        if (!pythonReady) return;
        pythonQueue.execute(() -> {
            try { Python.getInstance().getModule("runner").callAttr("reset_namespace"); }
            catch (Throwable ignored) {}
            runOnUiThread(() -> {
                appendLog("⟳  Переменные Python очищены");
                setStatus("Окружение Python сброшено", MUTED);
            });
        });
    }

    private void copyConsole() {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(ClipData.newPlainText("PyPocket console", consoleText.getText()));
        toast("Журнал скопирован");
    }

    private void showAbout() {
        new AlertDialog.Builder(this).setTitle("PyPocket · Python для Android")
            .setMessage("Python 3.12 · requests\nНесколько скриптов · последовательный запуск\nАвтосохранение · подсветка синтаксиса · диагностика ошибок\n\nСкрипты работают локально на устройстве. Сеть доступна при наличии интернет-разрешения.")
            .setPositiveButton("Понятно", null).show();
    }

    private void setButtonsEnabled(boolean enabled) {
        runCurrent.setEnabled(enabled);
        runAll.setEnabled(enabled);
        runCurrent.setAlpha(enabled ? 1f : .55f);
        runAll.setAlpha(enabled ? 1f : .55f);
        runCurrent.setText(enabled ? "▶   Запустить" : "◌   Выполняется…");
        runAll.setText(enabled ? "⏵  Запустить всё" : "Выполняется очередь…");
    }

    private void setStatus(String text, int color) { consoleState.setText("  " + text); consoleState.setTextColor(color); }

    private void appendLog(String message) {
        String before = consoleText.getText().toString();
        if (before.startsWith("Запусти скрипт")) before = "";
        consoleText.setText(before + (before.isEmpty() ? "" : "\n") + message + "\n");
        consoleScroll.post(() -> consoleScroll.fullScroll(View.FOCUS_DOWN));
    }

    private void saveEditorToModel() {
        if (editor != null && activeIndex >= 0 && activeIndex < scripts.size()) scripts.get(activeIndex).code = editor.getText().toString();
    }

    private void loadWorkspace() {
        keepVariables = getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean("keep_variables", true);
        if (variableChip != null) {
            variableChip.setText(keepVariables ? "●  ПЕРЕМЕННЫЕ: ВКЛ" : "○  ПЕРЕМЕННЫЕ: ВЫКЛ");
            variableChip.setTextColor(keepVariables ? MINT : MUTED);
        }
        String json = getSharedPreferences(PREFS, MODE_PRIVATE).getString("scripts", null);
        try {
            JSONArray array = json == null ? new JSONArray() : new JSONArray(json);
            for (int i = 0; i < array.length(); i++) {
                JSONObject obj = array.getJSONObject(i);
                scripts.add(new Script(obj.optString("id", java.util.UUID.randomUUID().toString()), obj.optString("name", "script.py"), obj.optString("code", "")));
            }
            activeIndex = Math.max(0, Math.min(getSharedPreferences(PREFS, MODE_PRIVATE).getInt("active", 0), scripts.size() - 1));
        } catch (Exception ignored) { scripts.clear(); }
        if (scripts.isEmpty()) scripts.add(new Script(java.util.UUID.randomUUID().toString(), "quick_test.py", STARTER));
    }

    private void persistWorkspace() {
        saveEditorToModel();
        JSONArray array = new JSONArray();
        for (Script script : scripts) {
            JSONObject obj = new JSONObject();
            try { obj.put("id", script.id); obj.put("name", script.name); obj.put("code", script.code); }
            catch (Exception ignored) {}
            array.put(obj);
        }
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putString("scripts", array.toString()).putInt("active", activeIndex).putBoolean("keep_variables", keepVariables).apply();
    }

    private int findScript(String name) {
        for (int i = 0; i < scripts.size(); i++) if (scripts.get(i).name.equals(name)) return i;
        return -1;
    }

    private void toast(String message) { Toast.makeText(this, message, Toast.LENGTH_SHORT).show(); }
    private int dp(float value) { return (int) (value * getResources().getDisplayMetrics().density + .5f); }
    private LinearLayout column() { LinearLayout view = new LinearLayout(this); view.setOrientation(LinearLayout.VERTICAL); return view; }
    private LinearLayout.LayoutParams lp(int width, int height) { return new LinearLayout.LayoutParams(width < 0 ? width : dp(width), height < 0 ? height : dp(height)); }
    private TextView label(String text, float size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(text); view.setTextSize(size); view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        view.setGravity(Gravity.CENTER_VERTICAL);
        return view;
    }
    private GradientDrawable background(int color, int radius, int stroke) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color); shape.setCornerRadius(dp(radius));
        if (stroke != color && stroke != BG) shape.setStroke(dp(1), stroke);
        return shape;
    }
    private ImageButton iconButton(int icon, int size) {
        ImageButton button = new ImageButton(this);
        button.setImageResource(icon); button.setScaleType(android.widget.ImageView.ScaleType.CENTER);
        button.setBackground(background(SURFACE, 16, BORDER));
        button.setPadding(dp(10), dp(10), dp(10), dp(10));
        return button;
    }
    private TextView actionButton(String text, int color, int textColor) {
        TextView button = label(text, 13, textColor, true);
        button.setGravity(Gravity.CENTER);
        button.setCompoundDrawablesWithIntrinsicBounds(text.startsWith("▶") ? R.drawable.ic_run : R.drawable.ic_sequence, 0, 0, 0);
        button.setCompoundDrawablePadding(dp(8));
        button.setBackground(background(color, 16, color == SURFACE_2 ? BORDER : color));
        button.setClickable(true); button.setFocusable(true);
        return button;
    }
    private String friendlyError(String message) {
        String value = message == null ? "" : message;
        String lower = value.toLowerCase(Locale.ROOT);
        if (lower.contains("invalid syntax")) return "Неверный синтаксис Python";
        if (lower.contains("expected ':'") || lower.contains("expected :")) return "Ожидалось двоеточие «:»";
        if (lower.contains("unexpected indent")) return "Лишний отступ перед этой строкой";
        if (lower.contains("unindent does not match")) return "Отступы не совпадают — проверь пробелы";
        if (lower.contains("was never closed")) return "Не закрыта скобка или кавычка";
        if (lower.contains("name '") && lower.contains("is not defined")) return "Переменная не объявлена: " + value;
        return value;
    }

    private String safeMessage(Throwable error) {
        String message = error.getMessage();
        if (message == null || message.trim().isEmpty()) return "Подробности в журнале";
        return message.length() > 240 ? message.substring(0, 240) + "…" : message;
    }
    private String jsonEscape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "");
    }

    @Override protected void onPause() { persistWorkspace(); super.onPause(); }
    @Override protected void onDestroy() { handler.removeCallbacksAndMessages(null); pythonQueue.shutdown(); super.onDestroy(); }
}
