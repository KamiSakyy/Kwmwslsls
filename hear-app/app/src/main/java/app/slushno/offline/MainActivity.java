package app.slushno.offline;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Bundle;
import android.os.Handler;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Locale;

/** Offline-first microphone level meter and on-device speech transcription. */
public class MainActivity extends Activity {
    private static final int REQ_MIC = 42;
    private final Handler handler = new Handler();
    private TextView level, volume, transcript, state;
    private ProgressBar meter;
    private Button toggle;
    private volatile boolean measuring;
    private AudioRecord recorder;
    private SpeechRecognizer speech;
    private boolean running;

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(Color.rgb(10, 17, 31));
        getWindow().setNavigationBarColor(Color.rgb(10, 17, 31));
        getWindow().getDecorView().setSystemUiVisibility(0);
        buildUi();
        if (!SpeechRecognizer.isRecognitionAvailable(this)) state.setText("Уровень микрофона работает офлайн. Распознавание речи недоступно на этом устройстве.");
    }

    private int dp(float n) { return (int)(n * getResources().getDisplayMetrics().density + .5f); }
    private TextView text(String s, int size, int color) {
        TextView v = new TextView(this); v.setText(s); v.setTextSize(size); v.setTextColor(color); return v;
    }
    private void buildUi() {
        int bg=Color.rgb(10,17,31), card=Color.rgb(22,33,53), white=Color.rgb(243,247,255), muted=Color.rgb(160,177,202), cyan=Color.rgb(71,220,198);
        ScrollView scroll=new ScrollView(this); scroll.setBackgroundColor(bg);
        LinearLayout root=new LinearLayout(this); root.setOrientation(1); root.setPadding(dp(24),dp(34),dp(24),dp(28)); scroll.addView(root);
        TextView brand=text("СЛЫШУ",14,cyan); brand.setTypeface(null,Typeface.BOLD); root.addView(brand);
        TextView title=text("Твой голос.\nВ твоём темпе.",32,white); title.setTypeface(null,Typeface.BOLD); title.setPadding(0,dp(12),0,dp(8)); root.addView(title);
        TextView intro=text("Измеряй громкость и превращай речь в текст — спокойно и без оценок.",16,muted); root.addView(intro);
        LinearLayout panel=new LinearLayout(this); panel.setOrientation(1); panel.setPadding(dp(20),dp(18),dp(20),dp(20)); panel.setBackgroundColor(card);
        LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(-1,-2); pp.topMargin=dp(28); root.addView(panel,pp);
        TextView cap=text("ГРОМКОСТЬ ГОЛОСА",12,muted); cap.setTypeface(null,Typeface.BOLD); panel.addView(cap);
        level=text("Готов слушать",24,white); level.setTypeface(null,Typeface.BOLD); level.setPadding(0,dp(12),0,dp(2)); panel.addView(level);
        volume=text("Говори или шепчи — шкала покажет уровень",14,muted); panel.addView(volume);
        meter=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal); meter.setMax(100); meter.setProgressTintList(android.content.res.ColorStateList.valueOf(cyan)); meter.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(48,63,83)));
        LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(-1,dp(10)); mp.topMargin=dp(18); panel.addView(meter,mp);
        toggle=new Button(this); toggle.setText("Начать проверку"); toggle.setTextColor(bg); toggle.setAllCaps(false); toggle.setTextSize(16); toggle.setBackgroundTintList(android.content.res.ColorStateList.valueOf(cyan));
        LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-1,dp(56)); bp.topMargin=dp(18); panel.addView(toggle,bp); toggle.setOnClickListener(v -> toggle());
        LinearLayout transcriptPanel=new LinearLayout(this); transcriptPanel.setOrientation(1); transcriptPanel.setPadding(dp(20),dp(18),dp(20),dp(20)); transcriptPanel.setBackgroundColor(card);
        LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(-1,-2); tp.topMargin=dp(16); root.addView(transcriptPanel,tp);
        TextView ct=text("ТЕКСТ РЕЧИ",12,muted); ct.setTypeface(null,Typeface.BOLD); transcriptPanel.addView(ct);
        transcript=text("Здесь появится распознанная речь…",18,white); transcript.setPadding(0,dp(14),0,dp(8)); transcriptPanel.addView(transcript);
        state=text("Работа без интернета зависит от наличия офлайн-пакета распознавания речи на телефоне.",13,muted); state.setPadding(0,dp(8),0,0); transcriptPanel.addView(state);
        TextView foot=text("Это не медицинский тест слуха. Уровень микрофона показывает громкость рядом с телефоном, а не чувствительность слуха.",13,muted); foot.setPadding(0,dp(20),0,0); root.addView(foot);
        setContentView(scroll);
    }
    private void toggle() {
        if (running) { stop(); return; }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED) { requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},REQ_MIC); return; }
        start();
    }
    @Override public void onRequestPermissionsResult(int r,String[] p,int[] g) { super.onRequestPermissionsResult(r,p,g); if(r==REQ_MIC && g.length>0 && g[0]==PackageManager.PERMISSION_GRANTED) start(); }
    private void start() {
        running=true; toggle.setText("Остановить"); state.setText("Микрофон активен. Можно говорить тихо или шёпотом.");
        beginMeter(); beginSpeech();
    }
    private void beginMeter() {
        measuring=true;
        new Thread(() -> {
            try {
                int rate=16000, min=AudioRecord.getMinBufferSize(rate,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
                recorder=new AudioRecord(MediaRecorder.AudioSource.MIC,rate,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,Math.max(min,rate));
                if(recorder.getState()!=AudioRecord.STATE_INITIALIZED) throw new IllegalStateException();
                short[] data=new short[Math.max(512,min/2)]; recorder.startRecording();
                while(measuring) {
                    int n=recorder.read(data,0,data.length); double sum=0;
                    for(int i=0;i<n;i++) sum+=(double)data[i]*data[i];
                    final double rms=n>0?Math.sqrt(sum/n):0; final double db=rms>0?20*Math.log10(rms/32768.0):-90;
                    final int value=(int)Math.max(0,Math.min(100,(db+65)*1.6));
                    handler.post(() -> showLevel(value,db));
                }
            } catch(Exception e) { handler.post(() -> state.setText("Не удалось получить доступ к микрофону.")); }
            finally { if(recorder!=null) { try{recorder.stop();}catch(Exception ignored){} recorder.release(); recorder=null; } }
        },"audio-meter").start();
    }
    private void showLevel(int v,double db) {
        meter.setProgress(v); volume.setText(String.format(Locale.getDefault(),"Уровень: %d%% · примерно %.0f дБFS",v,db));
        level.setText(v<12?"Очень тихо / шёпот":v<42?"Тихий голос":v<75?"Обычная громкость":"Громко");
    }
    private void beginSpeech() {
        if(!SpeechRecognizer.isRecognitionAvailable(this)) return;
        try {
            speech=SpeechRecognizer.createSpeechRecognizer(this);
            speech.setRecognitionListener(new RecognitionListener() {
                public void onReadyForSpeech(Bundle b) { state.setText("Слушаю… если нет текста, проверь офлайн-пакет языка в настройках телефона."); }
                public void onBeginningOfSpeech(){} public void onRmsChanged(float r){} public void onBufferReceived(byte[] b){} public void onEndOfSpeech(){}
                public void onError(int e) { if(running) { state.setText("Распознавание остановилось. Попробуй ещё раз или установи офлайн-пакет русского языка."); handler.postDelayed(() -> { if(running) listen(); },700); } }
                public void onResults(Bundle b) { display(b); if(running) handler.postDelayed(() -> { if(running) listen(); },250); }
                public void onPartialResults(Bundle b) { display(b); } public void onEvent(int t,Bundle b){}
            }); listen();
        } catch(Exception e) { state.setText("Служба распознавания не поддерживается. Измерение громкости продолжит работать."); }
    }
    private void listen() {
        if(speech==null || !running)return;
        Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH); i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM); i.putExtra(RecognizerIntent.EXTRA_LANGUAGE,"ru-RU"); i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,true); i.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true); i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,1);
        try{speech.startListening(i);}catch(Exception ignored){}
    }
    private void display(Bundle b) { ArrayList<String> a=b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION); if(a!=null&&!a.isEmpty()) transcript.setText(a.get(0)); }
    private void stop() { running=false; measuring=false; if(speech!=null){speech.cancel();speech.destroy();speech=null;} toggle.setText("Начать проверку"); level.setText("Готов слушать"); state.setText("Проверка остановлена. Записи аудио приложением не сохраняются."); }
    @Override protected void onDestroy(){stop();super.onDestroy();}
}
