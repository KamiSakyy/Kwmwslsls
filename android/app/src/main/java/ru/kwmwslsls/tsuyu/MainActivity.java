package ru.kwmwslsls.tsuyu;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.View;
import android.widget.*;
import com.chaquo.python.Python;
import com.chaquo.python.android.AndroidPlatform;
import java.io.*;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private EditText editor;
    private TextView output;
    private Button run;
    private final java.util.concurrent.ExecutorService worker = Executors.newSingleThreadExecutor();
    private static final String SAMPLE = "import requests\n\nsession = requests.Session()\nsession.headers.update({\n    'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36'\n})\n\ndata = {\n    'content': '<p>Твой текст здесь</p>',\n    'ttl': '1h',\n    'token': 'any_value',\n}\n\nr = session.post('https://ctxt.io/new', data=data, allow_redirects=False)\nif r.status_code == 302:\n    location = r.headers['location']\n    if location.startswith('/3/'):\n        paste_url = f'https://ctxt.io{location}'\n        print(f'Создано: {paste_url}')\nelse:\n    print(f'Ошибка HTTP: {r.status_code}')\n";
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.rgb(13,18,32)); getWindow().setNavigationBarColor(Color.rgb(13,18,32));
        if (!Python.isStarted()) Python.start(new AndroidPlatform(this));
        LinearLayout page = new LinearLayout(this); page.setOrientation(LinearLayout.VERTICAL); page.setPadding(20,18,20,12); page.setBackgroundColor(Color.rgb(13,18,32));
        TextView title = new TextView(this); title.setText("PyPocket"); title.setTextColor(Color.WHITE); title.setTextSize(28); title.setTypeface(null,Typeface.BOLD); page.addView(title);
        TextView subtitle = new TextView(this); subtitle.setText("Python 3.12 · requests включён"); subtitle.setTextColor(Color.rgb(149,164,191)); subtitle.setTextSize(14); page.addView(subtitle);
        editor = new EditText(this); editor.setGravity(android.view.Gravity.TOP|android.view.Gravity.LEFT); editor.setTypeface(Typeface.MONOSPACE); editor.setTextSize(13); editor.setTextColor(Color.rgb(223,232,247)); editor.setHintTextColor(Color.GRAY); editor.setHint("Введите Python-код…"); editor.setPadding(14,14,14,14); editor.setBackgroundColor(Color.rgb(24,31,49)); editor.setText(SAMPLE); editor.setSingleLine(false);
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(-1,0,1); ep.setMargins(0,18,0,12); page.addView(editor,ep);
        run = new Button(this); run.setText("▶   Запустить скрипт"); page.addView(run);
        TextView outTitle = new TextView(this); outTitle.setText("РЕЗУЛЬТАТ"); outTitle.setTextColor(Color.rgb(117,139,178)); outTitle.setTextSize(12); outTitle.setPadding(2,14,0,5); page.addView(outTitle);
        output = new TextView(this); output.setText("Готово к запуску. Вывод появится здесь."); output.setTextColor(Color.rgb(176,197,225)); output.setTextSize(13); output.setTypeface(Typeface.MONOSPACE); output.setPadding(12,12,12,12); output.setBackgroundColor(Color.rgb(24,31,49)); ScrollView scroll = new ScrollView(this); scroll.addView(output); page.addView(scroll,new LinearLayout.LayoutParams(-1,0,0.65f));
        setContentView(page);
        run.setOnClickListener(v -> execute());
    }
    private void execute() {
        final String code=editor.getText().toString(); if(code.trim().isEmpty()){output.setText("Введите Python-код.");return;}
        run.setEnabled(false); run.setText("Выполняется…"); output.setText("Запуск Python 3.12…");
        worker.execute(() -> {
            String result;
            try {
                Python py=Python.getInstance();
                result=py.getModule("runner").callAttr("run", code).toString();
            } catch(Exception e) { result="Ошибка запуска: "+e; }
            final String shown=result; runOnUiThread(() -> {output.setText(shown);run.setEnabled(true);run.setText("▶   Запустить скрипт");});
        });
    }
    private String quote(String s){return "'"+s.replace("\\","\\\\").replace("'","\\'").replace("\n","\\n").replace("\r","")+"'";}
}
