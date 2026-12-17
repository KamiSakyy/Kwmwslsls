package com.tsuyu.line;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import androidx.core.app.ActivityOptionsCompat;
import androidx.core.view.ViewCompat;
import com.google.android.material.snackbar.Snackbar;
import com.tsuyu.line.databinding.DialogTsuyuBinding;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.NestedScrollView;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.tsuyu.line.databinding.ItemChoiceRowBinding;
import com.tsuyu.line.databinding.ItemPickerFieldBinding;
import com.tsuyu.line.databinding.ItemSwitchRowBinding;
import com.tsuyu.line.databinding.ViewDialogProgressBinding;
import org.json.*;
import java.io.File;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

public final class Ui {
    public static int BG=0xff07080a,CARD=0xff15181f,SURFACE=0xff101216,PURPLE=0xff0a84ff,TEXT=0xfff7f9fc,MUTED=0xff848c99,LINE=0xff222732;
    public static final int WHITE=0xffffffff,ZINC=0xffd4d9e2,ZINC4=0xff9aa3b2,ZINC6=0xff525966,AMBER=0xffffc107,EMERALD=0xff34d399;
    public static int NAV=0xff0c0e12;
    private static final Typeface SANS_NORMAL=Typeface.create("sans-serif",Typeface.NORMAL);
    private static final Typeface SANS_BOLD=Typeface.create("sans-serif-medium",Typeface.NORMAL);
    private static Typeface customNormal,customBold;private static long customFontAt;
    public interface Choice {void pick(int index);}
    public interface MultiChoice {void pick(boolean[] checked);}
    private static final android.util.LongSparseArray<Drawable.ConstantState> shapeCache = new android.util.LongSparseArray<>(128);
    private static final android.util.LongSparseArray<Drawable.ConstantState> strokeCache = new android.util.LongSparseArray<>(128);
    private static final android.util.LongSparseArray<Drawable.ConstantState> gradientCache = new android.util.LongSparseArray<>(64);
    private static float density(Context c){try{if(c!=null&&c.getResources()!=null){float d=c.getResources().getDisplayMetrics().density;if(d>0f)return d;}}catch(Throwable ignored){}return 2f;}
    private static int densityKey(Context c){return Math.round(density(c)*100f)&0xffff;}
    public static int dp(Context c,float n){return (int)(n*density(c)+(n>=0f?.5f:-.5f));}
    private static float effRadius(float radius,Context c){return (radius<=0f||radius>=90f)?radius:TsuyuTheme.radius(c,radius);}
    public static GradientDrawable shape(int color,float radius,Context c){float r=effRadius(radius,c);int dk=densityKey(c);long key=(((long)color)<<32)^(((long)dk)<<16)^(Float.floatToIntBits(r)&0xFFFFFFFFL);Drawable.ConstantState cs;synchronized(shapeCache){cs=shapeCache.get(key);}if(cs!=null){Drawable d=cs.newDrawable();if(d instanceof GradientDrawable)return (GradientDrawable)d;}GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(c,r));synchronized(shapeCache){shapeCache.put(key,d.getConstantState());}return d;}
    public static GradientDrawable stroke(int color,float radius,Context c){float r=effRadius(radius,c);int dk=densityKey(c);long key=(((long)color)<<32)^(((long)dk)<<16)^(Float.floatToIntBits(r)&0xFFFFFFFFL);Drawable.ConstantState cs;synchronized(strokeCache){cs=strokeCache.get(key);}if(cs!=null){Drawable d=cs.newDrawable();if(d instanceof GradientDrawable)return (GradientDrawable)d;}GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(c,r));d.setStroke(Math.max(1,dp(c,1)),LINE);synchronized(strokeCache){strokeCache.put(key,d.getConstantState());}return d;}
    public static GradientDrawable gradient(int top,int bottom,float radius,Context c){float r=effRadius(radius,c);int dk=densityKey(c);long key=(((long)top)<<32)^(((long)bottom)^(((long)dk)<<12)^Float.floatToIntBits(r));Drawable.ConstantState cs;synchronized(gradientCache){cs=gradientCache.get(key);}if(cs!=null){Drawable d=cs.newDrawable();if(d instanceof GradientDrawable)return (GradientDrawable)d;}GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{top,bottom});d.setCornerRadius(dp(c,r));synchronized(gradientCache){gradientCache.put(key,d.getConstantState());}return d;}
    public static Typeface typeface(Context c,boolean bold){try{App app=App.app();if(app!=null&&app.store!=null&&app.store.ready()&&app.store.customFont()&&c!=null){File file=new File(c.getFilesDir(),"yoru-custom-font.ttf");long at=file.lastModified();if(at>0){if(customNormal==null||customFontAt!=at){Typeface base=Typeface.createFromFile(file);customNormal=Typeface.create(base,Typeface.NORMAL);customBold=Typeface.create(base,Typeface.BOLD);customFontAt=at;}return bold?customBold:customNormal;}}}catch(Throwable ignored){}return bold?SANS_BOLD:SANS_NORMAL;}
    private static float scaled(int size){try{App app=App.app();if(app!=null&&app.store!=null&&app.store.ready()){float raw=app.store.fontScale();float adj=raw>115f?115f+(raw-115f)*0.55f:raw;adj=Math.max(82f,Math.min(138f,adj));return size*adj/100f;}}catch(Throwable ignored){}return size;}
    public static void refreshTheme(Context c){try{PURPLE=ThemeManager.getAccent(c);boolean customWp=ThemeManager.hasCustomWallpaper(c);if(customWp){int trans=ThemeManager.getTransparency(c);int alpha=Math.max(30,Math.min(230,(int)(255*(100-trans)/100f)));BG=(alpha/3<<24)|0x0007080a;CARD=(Math.max(55,alpha)<<24)|0x0015181f;SURFACE=(Math.max(45,(int)(alpha*0.88f))<<24)|0x00101216;NAV=(Math.max(140,(int)(alpha*1.15f))<<24)|0x000c0e12;LINE=(Math.max(45,(int)(alpha*0.9f))<<24)|0x00222732;}else{BG=TsuyuTheme.BG;CARD=TsuyuTheme.CARD;SURFACE=TsuyuTheme.SURFACE;NAV=TsuyuTheme.NAV;LINE=TsuyuTheme.LINE;}synchronized(shapeCache){shapeCache.clear();}synchronized(strokeCache){strokeCache.clear();}synchronized(gradientCache){gradientCache.clear();}}catch(Throwable ignored){}}
    public static TextView text(Context c,String s,int size,int color,boolean bold){TextView t=new TextView(c);t.setText(s);t.setTextSize(scaled(size));t.setTextColor(color);t.setTypeface(typeface(c,bold));t.setFontFeatureSettings("kern");t.setIncludeFontPadding(true);t.setLineSpacing(0f,1.12f);return t;}
    public static TextView label(Context c,String s){TextView t=text(c,s,10,MUTED,true);t.setLetterSpacing(.08f);return t;}
    public static LinearLayout column(Context c){LinearLayout v=new LinearLayout(c);v.setOrientation(LinearLayout.VERTICAL);return v;}
    public static LinearLayout row(Context c){LinearLayout v=new LinearLayout(c);v.setOrientation(LinearLayout.HORIZONTAL);v.setGravity(Gravity.CENTER_VERTICAL);return v;}
    public static LinearLayout.LayoutParams lp(Context c,int width,int height){return new LinearLayout.LayoutParams(width<0?width:dp(c,width),height<0?height:dp(c,height));}
    public static void space(LinearLayout v,int height){View a=new View(v.getContext());v.addView(a,lp(v.getContext(),1,height));}
    public static void press(View v){TsuyuMotion.ripplePress(v);}
    public static TextView button(Context c,String title,boolean primary,Runnable action){float r=TsuyuTheme.radius(c,14);TextView t=text(c,title,13,primary?TsuyuTheme.onAccent(PURPLE):TEXT,true);t.setGravity(Gravity.CENTER);t.setPadding(dp(c,14),dp(c,9),dp(c,14),dp(c,9));t.setMinHeight(dp(c,44));t.setMinWidth(dp(c,68));t.setMaxLines(2);t.setEllipsize(TextUtils.TruncateAt.END);t.setAutoSizeTextTypeUniformWithConfiguration(11,14,1,android.util.TypedValue.COMPLEX_UNIT_SP);t.setBackground(primary?shape(PURPLE,r,c):stroke(CARD,r,c));press(t);t.setOnClickListener(v->{if(action!=null)action.run();});return t;}
    public static TextView chip(Context c,String title,boolean selected,Runnable action){TextView t=text(c,title,12,selected?TEXT:MUTED,selected);t.setSingleLine(true);t.setEllipsize(TextUtils.TruncateAt.END);t.setMaxWidth(dp(c,210));t.setGravity(Gravity.CENTER);t.setPadding(dp(c,14),dp(c,7),dp(c,14),dp(c,7));t.setMinHeight(dp(c,36));t.setMinWidth(dp(c,48));t.setBackground(selected?TsuyuTheme.box(c,TsuyuTheme.accentSoft(PURPLE),TsuyuTheme.accentBorder(PURPLE),18,1f):stroke(SURFACE,18,c));press(t);t.setOnClickListener(v->{if(action!=null)action.run();});return t;}
    public static View iconButton(Context c,String name,String desc,Runnable action){Icon i=new Icon(c,name);i.color=TEXT;i.setContentDescription(desc);i.setBackground(stroke(CARD,20,c));press(i);i.setOnClickListener(v->{if(action!=null)action.run();});return i;}
    public static void gap(LinearLayout row,View child,int width,int height,int left){LinearLayout.LayoutParams p=lp(row.getContext(),width,height);p.leftMargin=dp(row.getContext(),left);row.addView(child,p);}
    public static void toast(Context c, String s) {
        if (s == null || s.isEmpty()) return;
        Runnable show = () -> {
            try {
                Activity act = unwrapActivity(c);
                if (act == null || act.isFinishing() || act.isDestroyed()) act = App.resumedActivity();
                if (act != null) {
                    View anchor = act.findViewById(android.R.id.content);
                    if (anchor != null) {
                        Snackbar sb = Snackbar.make(anchor, "", Snackbar.LENGTH_SHORT);
                        View sv = sb.getView();
                        sv.setBackgroundColor(Color.TRANSPARENT);
                        sv.setElevation(0f);
                        int navInset = 0;
                        try {
                            WindowInsetsCompat wi = ViewCompat.getRootWindowInsets(anchor);
                            if (wi != null) navInset = wi.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom;
                        } catch (Throwable ignored) {}
                        boolean hasBottomNav = !(act instanceof A2) && !(act instanceof A4) && !TsuyuMotion.useNavRail(act);
                        sv.setPadding(dp(act, 14), 0, dp(act, 14), dp(act, hasBottomNav ? 78 : 18) + navInset);
                        if (sv instanceof ViewGroup) {
                            ViewGroup sl = (ViewGroup) sv;
                            sl.removeAllViews();
                            View custom = LayoutInflater.from(act).inflate(R.layout.view_snackbar, sl, false);
                            TextView tv = custom.findViewById(R.id.sb_text);
                            tv.setText(s);
                            tv.setTypeface(typeface(act, true));
                            View wrap = custom.findViewById(R.id.sb_icon_wrap);
                            ImageView ic = custom.findViewById(R.id.sb_icon);
                            String low = s.toLowerCase(Locale.ROOT);
                            boolean isOk = low.contains("сохран") || low.contains("добавлен") || low.contains("готов") || low.contains("очищен") || low.contains("обновлен") || low.contains("прочитан") || low.contains("скопир") || low.contains("актуальн") || low.contains("скачан");
                            boolean isErr = low.contains("ошиб") || low.contains("не удал") || low.contains("нет ") || low.contains("недоступ") || low.contains("убрано");
                            int tint = isErr ? 0xfff59e0b : (isOk ? EMERALD : TsuyuTheme.accent());
                            int bg = isErr ? 0x26f59e0b : (isOk ? 0x2434d399 : TsuyuTheme.accentSoft(TsuyuTheme.accent()));
                            if (wrap != null) wrap.setBackgroundTintList(ColorStateList.valueOf(bg));
                            if (ic != null) {
                                ic.setImageResource(isOk ? R.drawable.ic_v_check_circle : (isErr ? R.drawable.ic_v_info : R.drawable.ic_v_bell));
                                ic.setImageTintList(ColorStateList.valueOf(tint));
                            }
                            sl.addView(custom);
                        }
                        sb.show();
                        return;
                    }
                }
            } catch (Throwable ignored) {}
            try { if (c != null) Toast.makeText(c.getApplicationContext(), s, Toast.LENGTH_SHORT).show(); } catch (Throwable ignored) {}
        };
        if (Looper.myLooper() == Looper.getMainLooper()) show.run();
        else if (App.app() != null) App.app().main.post(show);
    }
    private static Activity unwrapActivity(Context c){Context cur=c;while(cur instanceof ContextWrapper){if(cur instanceof Activity)return (Activity)cur;cur=((ContextWrapper)cur).getBaseContext();}return null;}
    public static LinearLayout base(Activity a){refreshTheme(a);TsuyuMotion.applyEdgeToEdge(a);boolean wp=ThemeManager.hasCustomWallpaper(a);FrameLayout host=new FrameLayout(a);host.setBackgroundColor(TsuyuTheme.BG);ImageView bgView=null;View tint=null;if(wp){bgView=new ImageView(a);bgView.setScaleType(ImageView.ScaleType.CENTER_CROP);host.addView(bgView,new FrameLayout.LayoutParams(-1,-1));tint=new View(a);host.addView(tint,new FrameLayout.LayoutParams(-1,-1));}LinearLayout root=column(a);TsuyuMotion.applySurfaceTheme(a,bgView,tint,root);TsuyuMotion.applySystemInsetsPadding(root,true,true,true,true);host.addView(root,new FrameLayout.LayoutParams(-1,-1));a.setContentView(host);ViewCompat.requestApplyInsets(root);root.setAlpha(1f);TsuyuMotion.installBackBridge(a);return root;}
    public static boolean allow(Activity a){return true;}
    private static final AtomicInteger ANIME_STASH_SEQ = new AtomicInteger(1);
    private static final LinkedHashMap<String, Anime> ANIME_STASH = new LinkedHashMap<String, Anime>(24, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Anime> eldest) { return size() > 24; }
    };
    private static String stashAnime(Anime a) {
        if (a == null) return "";
        String token = "a" + ANIME_STASH_SEQ.getAndIncrement();
        synchronized (ANIME_STASH) { ANIME_STASH.put(token, a); }
        return token;
    }
    private static String compactAnimeJson(Anime a) {
        if (a == null) return "{}";
        try {
            JSONObject j = a.json();
            j.remove("episodes");
            j.remove("episodeList");
            j.remove("screenshots");
            j.remove("related");
            j.remove("similar");
            String desc = j.optString("description", "");
            if (desc.length() > 800) j.put("description", desc.substring(0, 800));
            return j.toString();
        } catch (Throwable ignored) {
            return "{}";
        }
    }
    private static boolean hasPlayableEpisodeList(Anime a) {
        if (a == null || a.episodeList == null || a.episodeList.isEmpty()) return false;
        for (Anime.Episode ep : a.episodeList) {
            if (ep != null && (ep.hasContent() || !ep.variants.isEmpty() || !ep.streams.isEmpty())) return true;
        }
        return false;
    }
    private static void putAnimeExtras(Intent i, Anime a) {
        if (i == null || a == null) return;
        i.putExtra("anime_token", stashAnime(a));
        i.putExtra("anime", compactAnimeJson(a));
    }
    public static void openDetails(Context c,Anime a){openDetails(c,a,null);}
    public static void openDetails(Context c,Anime a,View sharedView){if(c==null||a==null)return;Intent i=new Intent(c,A3.class);putAnimeExtras(i,a);Activity act=unwrapActivity(c);if(act!=null&&sharedView!=null&&sharedView.isAttachedToWindow()&&TsuyuMotion.animationsEnabled(act)){try{Bundle opts=ActivityOptionsCompat.makeSceneTransitionAnimation(act,sharedView,"hero_preview").toBundle();act.startActivity(i,opts);return;}catch(Throwable ignored){}}if(act==null)i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);c.startActivity(i);if(act!=null)TsuyuMotion.applyEnterTransition(act);}
    public static void openImage(Context c,String url,String title){Intent i=new Intent(c,A4.class).putExtra("url",url).putExtra("title",title);Activity act=unwrapActivity(c);if(act==null)i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);c.startActivity(i);if(act!=null)TsuyuMotion.applyEnterTransition(act);}
    public static void openPlayer(Context c,Anime a,String mode,double episode){openPlayer(c,a,mode,episode,-1);}
    public static void openPlayer(Context c,Anime a,String mode,double episode,long seekMs){if(c==null||a==null)return;if(mode==null||mode.equals("auto")||mode.equals("offline")){try{androidx.media3.exoplayer.offline.Download d=App.app().downloads().findCompleted(a,episode);if(d!=null){openOffline(c,d.request.id,a,episode,seekMs);return;}}catch(Throwable ignored){}}if(hasPlayableEpisodeList(a)){try{Anime.Playback p=new Anime.Playback();p.catalog=a;p.video=a;p.provider=LiveActionCatalog.isSource(a)?LiveActionCatalog.SOURCE:("henta".equals(a.source)?"henta":"yoru");App.app().api.cachePlayback(a,p);}catch(Exception ignored){}}Intent i=new Intent(c,A2.class);putAnimeExtras(i,a);i.putExtra("mode",mode).putExtra("episode",episode);if(seekMs>=0)i.putExtra("seekMs",seekMs);Activity act=unwrapActivity(c);if(act==null)i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);c.startActivity(i);if(act!=null)TsuyuMotion.applyEnterTransition(act);}
    public static Anime intentAnime(Activity a){try{Intent it=a==null?null:a.getIntent();if(it==null)return new Anime();String token=it.getStringExtra("anime_token");if(token!=null&&!token.isEmpty()){synchronized(ANIME_STASH){Anime hit=ANIME_STASH.get(token);if(hit!=null)return hit;}}String raw=it.getStringExtra("anime");return raw==null||raw.isEmpty()?new Anime():Anime.from(new JSONObject(raw));}catch(Exception e){return new Anime();}}
    public static String time(int sec){sec=Math.max(0,sec);return String.format(Locale.ROOT,"%d:%02d",sec/60,sec%60);}
    public static boolean isAlive(Activity a) {
        return a != null && !a.isFinishing() && !a.isDestroyed();
    }

    public static void safeDismiss(Dialog d) {
        if (d == null) return;
        try {
            if (d.isShowing()) d.dismiss();
        } catch (Throwable ignored) {}
    }

    public static void configureDialogWindow(Activity a, Dialog d, boolean hasWp, int maxWidthDp) {
        if (a == null || d == null) return;
        Window w = d.getWindow();
        if (w == null) return;
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.setGravity(Gravity.CENTER);
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        WindowManager.LayoutParams p = w.getAttributes();
        p.dimAmount = hasWp ? 0.44f : 0.68f;
        w.setAttributes(p);
        w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        int screenW = a.getResources().getDisplayMetrics().widthPixels;
        int width = Math.max(dp(a, 240), Math.min(screenW - dp(a, 24), dp(a, maxWidthDp)));
        w.setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT);
    }

    public static Dialog custom(Activity a,String title,View content,String positive,Runnable onPositive,String neutral,Runnable onNeutral,String negative){return buildDialog(a,title,content,positive,onPositive,neutral,onNeutral,negative,false);}
    public static Dialog customX(Activity a,String title,View content,String positive,Runnable onPositive,String neutral,Runnable onNeutral){return buildDialog(a,title,content,positive,onPositive,neutral,onNeutral,null,true);}
    private static Dialog buildDialog(Activity a, String title, View content, String positive, Runnable onPositive, String neutral, Runnable onNeutral, String negative, boolean showClose) {
        if (!isAlive(a)) return null;
        Dialog d = new Dialog(a, R.style.TsuyuDialog);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.setCancelable(true);
        d.setCanceledOnTouchOutside(true);
        DialogTsuyuBinding b = DialogTsuyuBinding.inflate(LayoutInflater.from(a));
        boolean hasWp = ThemeManager.hasCustomWallpaper(a);
        b.dlgCard.setCardBackgroundColor(hasWp ? 0xeb12161e : 0xff12161e);
        b.dlgCard.setStrokeColor(LINE);
        b.dlgCard.setRadius(dp(a, TsuyuTheme.radius(a, 24f)));
        String t = title == null ? "" : title;
        b.dlgTitle.setText(t);
        b.dlgTitle.setVisibility(t.isEmpty() ? View.GONE : View.VISIBLE);
        b.dlgTitle.setTypeface(typeface(a, true));
        if (showClose) {
            b.dlgClose.setVisibility(View.VISIBLE);
            b.dlgClose.setBackground(TsuyuTheme.box(a, TsuyuTheme.cardColor(), TsuyuTheme.lineColor(), 18f, 0.8f));
            b.dlgClose.setOnClickListener(v -> safeDismiss(d));
        }
        if (content != null) {
            b.dlgBody.setVisibility(View.VISIBLE);
            ViewParent parent = content.getParent();
            if (parent instanceof ViewGroup) ((ViewGroup) parent).removeView(content);
            ViewGroup.LayoutParams cp = content.getLayoutParams();
            b.dlgBody.addView(content, cp != null ? new FrameLayout.LayoutParams(cp.width, cp.height) : new FrameLayout.LayoutParams(-1, -2));
        }
        int count = (negative != null && !negative.isEmpty() ? 1 : 0) + (neutral != null && !neutral.isEmpty() ? 1 : 0) + (positive != null && !positive.isEmpty() ? 1 : 0);
        b.dlgActions.setVisibility(count > 0 ? View.VISIBLE : View.GONE);
        b.dlgActions.setGravity(count == 1 ? Gravity.CENTER : (Gravity.END | Gravity.CENTER_VERTICAL));
        int gap = dp(a, count >= 3 ? 6 : 8);
        if (negative != null && !negative.isEmpty()) {
            TextView btn = button(a, negative, false, () -> safeDismiss(d));
            if (count >= 3) btn.setPadding(dp(a, 8), btn.getPaddingTop(), dp(a, 8), btn.getPaddingBottom());
            else if (count == 1) {
                btn.setMinWidth(dp(a, 168));
                btn.setPadding(dp(a, 28), btn.getPaddingTop(), dp(a, 28), btn.getPaddingBottom());
            }
            b.dlgActions.addView(btn, count >= 2 ? new LinearLayout.LayoutParams(0, -2, 1) : new LinearLayout.LayoutParams(-2, -2));
        }
        if (neutral != null && !neutral.isEmpty()) {
            TextView btn = button(a, neutral, false, () -> {
                safeDismiss(d);
                if (onNeutral != null) {
                    try { onNeutral.run(); } catch (Throwable err) { toast(a, "Не удалось выполнить действие"); }
                }
            });
            if (count >= 3) btn.setPadding(dp(a, 8), btn.getPaddingTop(), dp(a, 8), btn.getPaddingBottom());
            else if (count == 1) {
                btn.setMinWidth(dp(a, 168));
                btn.setPadding(dp(a, 28), btn.getPaddingTop(), dp(a, 28), btn.getPaddingBottom());
            }
            LinearLayout.LayoutParams p = count >= 2 ? new LinearLayout.LayoutParams(0, -2, count >= 3 ? 1.1f : 1) : new LinearLayout.LayoutParams(-2, -2);
            if (b.dlgActions.getChildCount() > 0) p.leftMargin = gap;
            b.dlgActions.addView(btn, p);
        }
        if (positive != null && !positive.isEmpty()) {
            TextView btn = button(a, positive, true, () -> {
                safeDismiss(d);
                if (onPositive != null) {
                    try { onPositive.run(); } catch (Throwable err) { toast(a, "Не удалось выполнить действие"); }
                }
            });
            if (count >= 3) btn.setPadding(dp(a, 8), btn.getPaddingTop(), dp(a, 8), btn.getPaddingBottom());
            else if (count == 1) {
                btn.setMinWidth(dp(a, 168));
                btn.setPadding(dp(a, 28), btn.getPaddingTop(), dp(a, 28), btn.getPaddingBottom());
            }
            LinearLayout.LayoutParams p = count >= 2 ? new LinearLayout.LayoutParams(0, -2, 1.15f) : new LinearLayout.LayoutParams(-2, -2);
            if (b.dlgActions.getChildCount() > 0) p.leftMargin = gap;
            b.dlgActions.addView(btn, p);
        }
        TsuyuTheme.applyCustomFont(b.getRoot());
        d.setContentView(b.getRoot());
        configureDialogWindow(a, d, hasWp, 520);
        try {
            d.show();
        } catch (Throwable ignored) {
            return null;
        }
        return d;
    }

    public static Dialog choiceDialog(Activity a, String title, String[] items, int selected, Choice choice) {
        if (!isAlive(a)) return null;
        String[] safe = items == null ? new String[0] : items;
        int cur = safe.length == 0 ? 0 : Math.max(0, Math.min(safe.length - 1, selected));
        LinearLayout list = column(a);
        AtomicReference<Dialog> ref = new AtomicReference<>();
        View[] selectedRow = new View[1];
        for (int i = 0; i < safe.length; i++) {
            final int pos = i;
            ItemChoiceRowBinding rb = bindChoiceRow(a, list, safe[i], null, 0, i == cur);
            if (i == cur) selectedRow[0] = rb.getRoot();
            rb.crRoot.setOnClickListener(v -> {
                TsuyuMotion.hapticTick(v);
                safeDismiss(ref.get());
                if (choice != null) {
                    try { choice.pick(pos); } catch (Throwable ignored) {}
                }
            });
            list.addView(rb.getRoot());
        }
        View wrapped = wrapChoiceList(a, list, 420);
        if (selectedRow[0] != null && wrapped instanceof NestedScrollView) {
            NestedScrollView sc = (NestedScrollView) wrapped;
            sc.post(() -> {
                int y = Math.max(0, selectedRow[0].getTop() - dp(a, 80));
                sc.scrollTo(0, y);
            });
        }
        Dialog d = buildDialog(a, title, wrapped, null, null, null, null, "Отмена", true);
        ref.set(d);
        return d;
    }

    public static ItemChoiceRowBinding bindChoiceRow(Activity a, ViewGroup parent, String title, String sub, int iconRes, boolean active) {
        ItemChoiceRowBinding rb = ItemChoiceRowBinding.inflate(LayoutInflater.from(a), parent, false);
        rb.crTitle.setText(title == null ? "" : title);
        rb.crTitle.setTypeface(typeface(a, active));
        if (sub != null && !sub.isEmpty()) {
            rb.crSub.setText(sub);
            rb.crSub.setVisibility(View.VISIBLE);
        } else {
            rb.crSub.setVisibility(View.GONE);
        }
        if (iconRes != 0) {
            rb.crIconWrap.setVisibility(View.VISIBLE);
            rb.crIcon.setImageResource(iconRes);
        } else {
            rb.crIconWrap.setVisibility(View.GONE);
        }
        styleChoiceRow(a, rb, active);
        return rb;
    }

    public static void styleChoiceRow(Context c, ItemChoiceRowBinding rb, boolean active) {
        int acc = TsuyuTheme.accent();
        int ps = rb.crRoot.getPaddingStart(), pt = rb.crRoot.getPaddingTop(), pe = rb.crRoot.getPaddingEnd(), pb = rb.crRoot.getPaddingBottom();
        GradientDrawable bg = TsuyuTheme.box(c, active ? TsuyuTheme.accentSoft(acc) : TsuyuTheme.cardColor(), active ? TsuyuTheme.accentBorder(acc) : TsuyuTheme.lineColor(), 14f, active ? 1.2f : 0.9f);
        rb.crRoot.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(active ? TsuyuTheme.accentSoft(acc) : 0x26ffffff), bg, null));
        rb.crRoot.setPaddingRelative(ps, pt, pe, pb);
        rb.crTitle.setTextColor(active ? TEXT : ZINC);
        rb.crTitle.setTypeface(typeface(c, active));
        rb.crCheck.setVisibility(active ? View.VISIBLE : View.GONE);
        rb.crCheck.setImageTintList(ColorStateList.valueOf(acc));
        if (rb.crIconWrap.getVisibility() == View.VISIBLE) {
            rb.crIconWrap.setBackgroundTintList(ColorStateList.valueOf(active ? TsuyuTheme.accentSoft(acc) : ELEVATED()));
            rb.crIcon.setImageTintList(ColorStateList.valueOf(active ? acc : ZINC4));
        }
    }

    private static int ELEVATED() { return 0xff1c2028; }

    public static MaterialSwitch switchRow(Activity a, ViewGroup host, String title, String sub, boolean checked) {
        ItemSwitchRowBinding b = ItemSwitchRowBinding.inflate(LayoutInflater.from(a), host, false);
        b.swTitle.setText(title == null ? "" : title);
        b.swTitle.setTypeface(typeface(a, false));
        if (sub != null && !sub.isEmpty()) {
            b.swSub.setText(sub);
            b.swSub.setVisibility(View.VISIBLE);
        }
        b.swToggle.setChecked(checked);
        TsuyuTheme.applySwitchTint(b.swToggle, TsuyuTheme.accent());
        b.swRoot.setOnClickListener(v -> {
            b.swToggle.setChecked(!b.swToggle.isChecked());
            TsuyuMotion.hapticTick(v);
        });
        host.addView(b.getRoot());
        return b.swToggle;
    }

    public static final class PickerField {
        private final Activity activity;
        private final String label;
        private final ItemPickerFieldBinding vb;
        private String[] options = new String[0];
        private int selectedIndex;
        private Choice onChange;

        PickerField(Activity a, ViewGroup host, String label, String[] items, int selected, Choice onChange) {
            this.activity = a;
            this.label = label == null ? "" : label;
            this.onChange = onChange;
            this.vb = ItemPickerFieldBinding.inflate(LayoutInflater.from(a), host, false);
            vb.pfLabel.setText(this.label);
            vb.pfLabel.setVisibility(this.label.isEmpty() ? View.GONE : View.VISIBLE);
            vb.pfValue.setTypeface(typeface(a, true));
            vb.pfBox.setBackground(TsuyuTheme.box(a, TsuyuTheme.cardColor(), TsuyuTheme.lineColor(), 12f, 0.9f));
            vb.pfBox.setPaddingRelative(dp(a, 14), dp(a, 10), dp(a, 14), dp(a, 10));
            setOptions(items, selected);
            vb.pfBox.setOnClickListener(v -> {
                if (options.length == 0 || !isAlive(activity)) return;
                TsuyuMotion.haptic(v);
                choiceDialog(activity, this.label.isEmpty() ? "Выбор" : this.label, options, selectedIndex, pos -> {
                    selectedIndex = pos;
                    refreshText();
                    if (this.onChange != null) this.onChange.pick(pos);
                });
            });
            if (host != null) host.addView(vb.getRoot());
        }

        public View view() { return vb.getRoot(); }
        public int selected() { return selectedIndex; }
        public void setOnChange(Choice c) { this.onChange = c; }
        public void setOptions(String[] items, int selected) {
            this.options = items == null ? new String[0] : Arrays.copyOf(items, items.length);
            this.selectedIndex = this.options.length == 0 ? 0 : Math.max(0, Math.min(this.options.length - 1, selected));
            refreshText();
        }
        private void refreshText() {
            vb.pfValue.setText(options.length > 0 ? options[selectedIndex] : "—");
        }
    }

    public static PickerField pickerField(Activity a, ViewGroup host, String label, String[] items, int selected, Choice onChange) {
        return new PickerField(a, host, label, items, selected, onChange);
    }

    public static View wrapChoiceList(Activity a, LinearLayout list, int maxDp) {
        final int cap = Math.min(dp(a, maxDp), (int) (a.getResources().getDisplayMetrics().heightPixels * 0.56f));
        NestedScrollView sc = new NestedScrollView(a) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(cap, MeasureSpec.AT_MOST));
            }
        };
        sc.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sc.setVerticalScrollBarEnabled(false);
        sc.addView(list, new FrameLayout.LayoutParams(-1, -2));
        sc.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        return sc;
    }
    public static Dialog message(Activity a,String title,String message){return message(a,title,message,"Понятно",null);}
    public static Dialog message(Activity a,String title,String message,String ok,Runnable done){TextView body=text(a,message,13,MUTED,false);body.setLineSpacing(0f,1.2f);return custom(a,title,body,ok,done,null,null,null);}
    public static Dialog confirm(Activity a,String title,String message,String positive,Runnable yes,String negative){TextView body=text(a,message,13,MUTED,false);body.setLineSpacing(0f,1.2f);return custom(a,title,body,positive,yes,null,null,negative==null?"Отмена":negative);}
    public static Dialog choices(Activity a, String title, String[] items, Choice choice) {
        if (!isAlive(a)) return null;
        String[] safe = items == null ? new String[0] : items;
        LinearLayout list = column(a);
        AtomicReference<BottomSheetDialog> ref = new AtomicReference<>();
        for (int i = 0; i < safe.length; i++) {
            final int pos = i;
            ItemChoiceRowBinding rb = bindChoiceRow(a, list, safe[i], null, 0, false);
            rb.crRoot.setOnClickListener(v -> {
                TsuyuMotion.haptic(v);
                safeDismiss(ref.get());
                if (choice != null) {
                    try { choice.pick(pos); } catch (Throwable err) { toast(a, "Не удалось выполнить действие"); }
                }
            });
            list.addView(rb.getRoot());
        }
        BottomSheetDialog d = TsuyuChrome.showBottomSheet(a, title, wrapChoiceList(a, list, 440));
        ref.set(d);
        return d;
    }
    public static Dialog singleChoice(Activity a, String title, String[] items, int selected, String positive, Choice choice) {
        if (!isAlive(a)) return null;
        String[] safe = items == null ? new String[0] : items;
        final int[] current = {safe.length == 0 ? 0 : Math.max(0, Math.min(safe.length - 1, selected))};
        final boolean instant = positive == null || positive.isEmpty();
        LinearLayout list = column(a);
        ArrayList<ItemChoiceRowBinding> rows = new ArrayList<>(safe.length);
        AtomicReference<BottomSheetDialog> ref = new AtomicReference<>();
        for (int i = 0; i < safe.length; i++) {
            final int pos = i;
            ItemChoiceRowBinding rb = bindChoiceRow(a, list, safe[i], null, 0, pos == current[0]);
            rb.crRoot.setOnClickListener(v -> {
                TsuyuMotion.hapticTick(v);
                current[0] = pos;
                for (int j = 0; j < rows.size(); j++) styleChoiceRow(a, rows.get(j), j == pos);
                if (instant) {
                    safeDismiss(ref.get());
                    if (choice != null) {
                        try { choice.pick(pos); } catch (Throwable err) { toast(a, "Не удалось выполнить действие"); }
                    }
                }
            });
            rows.add(rb);
            list.addView(rb.getRoot());
        }
        View body = wrapChoiceList(a, list, 410);
        if (!instant) {
            LinearLayout root = column(a);
            root.addView(body);
            space(root, 10);
            LinearLayout actions = row(a);
            TextView cancel = button(a, "Отмена", false, () -> safeDismiss(ref.get()));
            TextView ok = button(a, positive, true, () -> {
                safeDismiss(ref.get());
                if (choice != null && safe.length > 0) {
                    try { choice.pick(current[0]); } catch (Throwable err) { toast(a, "Не удалось выполнить действие"); }
                }
            });
            actions.addView(cancel, new LinearLayout.LayoutParams(0, -2, 1));
            LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(0, -2, 1.2f);
            op.leftMargin = dp(a, 8);
            actions.addView(ok, op);
            root.addView(actions, lp(a, -1, -2));
            body = root;
        }
        BottomSheetDialog d = TsuyuChrome.showBottomSheet(a, title, body);
        ref.set(d);
        return d;
    }
    public static Dialog multiChoice(Activity a, String title, String[] items, boolean[] checked, String positive, MultiChoice choice) {
        if (!isAlive(a)) return null;
        String[] safe = items == null ? new String[0] : items;
        boolean[] state = checked == null ? new boolean[safe.length] : Arrays.copyOf(checked, safe.length);
        LinearLayout list = column(a);
        AtomicReference<BottomSheetDialog> ref = new AtomicReference<>();
        for (int i = 0; i < safe.length; i++) {
            final int pos = i;
            ItemChoiceRowBinding rb = bindChoiceRow(a, list, safe[i], null, 0, state[pos]);
            rb.crRoot.setOnClickListener(v -> {
                TsuyuMotion.hapticTick(v);
                state[pos] = !state[pos];
                styleChoiceRow(a, rb, state[pos]);
            });
            list.addView(rb.getRoot());
        }
        LinearLayout root = column(a);
        root.addView(wrapChoiceList(a, list, 410));
        space(root, 10);
        LinearLayout actions = row(a);
        TextView cancel = button(a, "Отмена", false, () -> safeDismiss(ref.get()));
        TextView ok = button(a, positive == null || positive.isEmpty() ? "Готово" : positive, true, () -> {
            safeDismiss(ref.get());
            if (choice != null) {
                try { choice.pick(state); } catch (Throwable err) { toast(a, "Не удалось выполнить действие"); }
            }
        });
        actions.addView(cancel, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(0, -2, 1.2f);
        op.leftMargin = dp(a, 8);
        actions.addView(ok, op);
        root.addView(actions, lp(a, -1, -2));
        BottomSheetDialog d = TsuyuChrome.showBottomSheet(a, title, root);
        ref.set(d);
        return d;
    }
    public static Progress progress(Activity a,String message,boolean cancelable,Runnable cancel){return new Progress(a,message,cancelable,cancel);}
    public static void bucketDialog(Activity a, Anime anime, Runnable done) {
        if (!isAlive(a)) return;
        SecureStore store = App.app().store;
        String current = "";
        try { current = store.bucket(anime); } catch (Exception ignored) {}
        final String activeBucket = current;
        LinearLayout col = column(a);
        AtomicReference<BottomSheetDialog> ref = new AtomicReference<>();
        String[] buckets = SecureStore.BUCKETS, labels = SecureStore.BUCKET_LABELS;
        for (int i = 0; i < buckets.length && i < labels.length; i++) {
            final String bucket = buckets[i], label = labels[i];
            boolean on = bucket.equals(activeBucket);
            ItemChoiceRowBinding rb = bindChoiceRow(a, col, label, null, R.drawable.ic_v_bookmark, on);
            rb.crRoot.setOnClickListener(v -> {
                TsuyuMotion.hapticTick(v);
                safeDismiss(ref.get());
                saveBucket(a, anime, bucket, label, done);
            });
            col.addView(rb.getRoot());
        }
        space(col, 4);
        ItemChoiceRowBinding folders = bindChoiceRow(a, col, "Папки и полки", "Дополнительные подборки", R.drawable.ic_v_playlist, false);
        folders.crRoot.setOnClickListener(v -> {
            safeDismiss(ref.get());
            folderDialog(a, anime, done);
        });
        col.addView(folders.getRoot());
        if (!activeBucket.isEmpty()) {
            ItemChoiceRowBinding remove = bindChoiceRow(a, col, "Убрать из коллекции", null, R.drawable.ic_v_close, false);
            remove.crTitle.setTextColor(0xfff87171);
            remove.crIcon.setImageTintList(ColorStateList.valueOf(0xfff87171));
            remove.crRoot.setOnClickListener(v -> {
                safeDismiss(ref.get());
                saveBucket(a, anime, "", "", done);
            });
            col.addView(remove.getRoot());
        }
        ref.set(TsuyuChrome.showBottomSheet(a, "Моя коллекция", YoruBrain.title(anime), col, null, null));
    }
    private static void saveBucket(Activity a,Anime anime,String bucket,String label,Runnable done){try{App.app().store.favorite(anime,bucket);if(!bucket.isEmpty()){if(Build.VERSION.SDK_INT>=33&&a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)a.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},4201);R1.checkNow(a);}toast(a,bucket.isEmpty()?"Убрано из коллекции":"Добавлено: "+label);if(done!=null)done.run();}catch(Throwable t){toast(a,"Не удалось сохранить коллекцию");}}
    private static void folderDialog(Activity a, Anime anime, Runnable done) {
        SecureStore store = App.app().store;
        ArrayList<String> folders = store.libraryFolders();
        ArrayList<String> current = store.folders(anime);
        boolean[] state = new boolean[folders.size()];
        for (int i = 0; i < folders.size(); i++) state[i] = current.contains(folders.get(i));
        LinearLayout col = column(a);
        if (!folders.isEmpty()) {
            LinearLayout list = column(a);
            for (int i = 0; i < folders.size(); i++) {
                final int pos = i;
                ItemChoiceRowBinding rb = bindChoiceRow(a, list, folders.get(i), null, R.drawable.ic_v_playlist, state[pos]);
                rb.crRoot.setOnClickListener(v -> {
                    TsuyuMotion.hapticTick(v);
                    state[pos] = !state[pos];
                    styleChoiceRow(a, rb, state[pos]);
                });
                list.addView(rb.getRoot());
            }
            col.addView(wrapChoiceList(a, list, 240));
            space(col, 8);
        } else {
            TextView empty = text(a, "Пока нет созданных папок — задайте первую ниже", 12, MUTED, false);
            col.addView(empty);
            space(col, 10);
        }
        EditText input = new EditText(a);
        input.setSingleLine(false);
        input.setMinLines(1);
        input.setMaxLines(2);
        input.setTextColor(TEXT);
        input.setHintTextColor(MUTED);
        input.setHint("Новая папка или несколько через запятую");
        input.setTextSize(13);
        input.setTypeface(typeface(a, false));
        input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(96)});
        input.setBackground(TsuyuTheme.box(a, TsuyuTheme.cardColor(), TsuyuTheme.lineColor(), 12f, 0.9f));
        input.setPadding(dp(a, 14), dp(a, 12), dp(a, 14), dp(a, 12));
        col.addView(input, lp(a, -1, -2));
        space(col, 14);
        AtomicReference<BottomSheetDialog> ref = new AtomicReference<>();
        LinearLayout actions = row(a);
        if (!current.isEmpty()) {
            TextView clr = button(a, "Очистить", false, () -> {
                safeDismiss(ref.get());
                try {
                    store.favoriteFolders(anime, new ArrayList<>());
                    toast(a, "Папки очищены");
                    if (done != null) done.run();
                } catch (Throwable t) { toast(a, "Не удалось обновить папки"); }
            });
            actions.addView(clr, new LinearLayout.LayoutParams(0, -2, 1));
        }
        TextView save = button(a, "Сохранить", true, () -> {
            safeDismiss(ref.get());
            try {
                ArrayList<String> selected = new ArrayList<>();
                for (int i = 0; i < folders.size(); i++) if (state[i]) selected.add(folders.get(i));
                String extra = input.getText() == null ? "" : input.getText().toString();
                for (String part : extra.split(",")) {
                    String v = part.trim();
                    if (!v.isEmpty()) selected.add(v);
                }
                store.favoriteFolders(anime, selected);
                if (Build.VERSION.SDK_INT >= 33 && a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    a.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 4201);
                }
                R1.checkNow(a);
                toast(a, selected.isEmpty() ? "Папки очищены" : "Папки обновлены");
                if (done != null) done.run();
            } catch (Throwable t) { toast(a, "Не удалось сохранить папки"); }
        });
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, -2, 1.2f);
        if (actions.getChildCount() > 0) sp.leftMargin = dp(a, 8);
        actions.addView(save, sp);
        col.addView(actions, lp(a, -1, -2));
        ref.set(TsuyuChrome.showBottomSheet(a, "Папки", "Один тайтл можно добавить в несколько полок", col, null, null));
    }
    public static final class Progress {
        private final Dialog dialog;
        private final TextView text;
        Progress(Activity a, String msg, boolean cancelable, Runnable cancel) {
            if (!isAlive(a)) {
                dialog = null;
                text = null;
                return;
            }
            dialog = new Dialog(a, R.style.TsuyuDialog);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            ViewDialogProgressBinding vb = ViewDialogProgressBinding.inflate(LayoutInflater.from(a));
            boolean hasWp = ThemeManager.hasCustomWallpaper(a);
            vb.progCard.setCardBackgroundColor(hasWp ? 0xeb12161e : 0xff12161e);
            vb.progCard.setStrokeColor(LINE);
            vb.progCard.setRadius(dp(a, TsuyuTheme.radius(a, 22f)));
            vb.progSpinner.setIndicatorColor(TsuyuTheme.accent());
            text = vb.progText;
            text.setText(msg == null ? "" : msg);
            text.setTypeface(typeface(a, true));
            dialog.setContentView(vb.getRoot());
            dialog.setCancelable(cancelable);
            dialog.setCanceledOnTouchOutside(cancelable);
            if (cancelable && cancel != null) dialog.setOnCancelListener(d -> {
                try { cancel.run(); } catch (Throwable ignored) {}
            });
            configureDialogWindow(a, dialog, hasWp, 380);
            try { dialog.show(); } catch (Throwable ignored) {}
        }
        public void setMessage(String s) { if (text != null) text.setText(s == null ? "" : s); }
        public void dismiss() { safeDismiss(dialog); }
        public boolean isShowing() {
            try { return dialog != null && dialog.isShowing(); } catch (Throwable ignored) { return false; }
        }
    }

    public static final class Card extends LinearLayout {private final ImageView image;private final TextView title,meta,tag,voice;public Card(Context c,int imageHeight){super(c);setOrientation(VERTICAL);setPadding(dp(c,4),dp(c,4),dp(c,4),dp(c,10));float r=TsuyuTheme.radius(c,12);FrameLayout frame=new FrameLayout(c);frame.setBackground(stroke(CARD,r,c));frame.setClipToOutline(true);image=new ImageView(c);image.setScaleType(ImageView.ScaleType.CENTER_CROP);frame.addView(image,new FrameLayout.LayoutParams(-1,-1));View fade=new View(c);fade.setBackground(gradient(0x0007080a,0xdd07080a,r,c));frame.addView(fade,new FrameLayout.LayoutParams(-1,-1));tag=text(c,"",10,TsuyuTheme.onAccent(PURPLE),true);tag.setPadding(dp(c,8),dp(c,5),dp(c,8),dp(c,5));tag.setBackground(shape(PURPLE,8,c));FrameLayout.LayoutParams label=new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.START);label.leftMargin=dp(c,8);label.bottomMargin=dp(c,8);frame.addView(tag,label);voice=text(c,"",10,TEXT,true);voice.setPadding(dp(c,7),dp(c,4),dp(c,7),dp(c,4));voice.setBackground(shape(0xcc090b0f,7,c));FrameLayout.LayoutParams vp=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.START);vp.topMargin=dp(c,7);vp.leftMargin=dp(c,7);frame.addView(voice,vp);addView(frame,new LinearLayout.LayoutParams(-1,dp(c,imageHeight)));title=text(c,"",13,TEXT,true);title.setMaxLines(2);title.setEllipsize(TextUtils.TruncateAt.END);title.setMinHeight(dp(c,36));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,LayoutParams.WRAP_CONTENT);p.topMargin=dp(c,8);addView(title,p);meta=text(c,"",11,MUTED,false);meta.setSingleLine();meta.setEllipsize(TextUtils.TruncateAt.END);addView(meta,new LinearLayout.LayoutParams(-1,-2));press(this);}public void bind(Anime a){title.setText(YoruBrain.title(a));meta.setText(a.cardMeta());String chip=YoruBrain.chip(a);tag.setText(chip);tag.setVisibility(chip.isEmpty()?View.GONE:View.VISIBLE);if(chip.startsWith("Продолжить")){tag.setBackground(shape(PURPLE,8,getContext()));tag.setTextColor(TsuyuTheme.onAccent(PURPLE));press(tag);tag.setOnClickListener(v->{JSONObject h=App.app().store.progress(a);openPlayer(getContext(),a,h.optString("playerMode","auto"),h.optDouble("episode",1));});}else{tag.setBackground(shape(0xcc090b0f,8,getContext()));tag.setTextColor(TEXT);tag.setOnClickListener(null);tag.setClickable(false);}String score=a.score>0?String.format(Locale.US,"★ %.1f",a.score):"";voice.setText(score);voice.setVisibility(score.isEmpty()?View.GONE:View.VISIBLE);App.app().images.load(image,a);setOnClickListener(vv->openDetails(getContext(),a,image));title.setOnClickListener(vv->openDetails(getContext(),a,image));image.setOnClickListener(vv->openDetails(getContext(),a,image));setContentDescription(YoruBrain.title(a)+". "+a.cardMeta());}}
    public static final class Icon extends View {private final Paint p=new Paint(3);private String kind;public int color=MUTED;public boolean filled=false;public Icon(Context c,String type){super(c);kind=type;}public void setKind(String type){kind=type;invalidate();}@Override protected void onDraw(Canvas c){super.onDraw(c);c.save();float iconScale=1.0f;try{iconScale=ThemeManager.getIconScale(getContext())/100f;}catch(Throwable ignored){}float size=Math.min(getWidth(),getHeight())*.62f*iconScale;c.translate((getWidth()-size)/2,(getHeight()-size)/2);c.scale(size/24,size/24);p.setColor(color);p.setStrokeWidth(2.0f);p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);Path x=new Path();switch(kind){case "download":c.drawLine(12,3,12,16,p);c.drawLine(7,11,12,16,p);c.drawLine(17,11,12,16,p);x.moveTo(4,17);x.lineTo(4,21);x.lineTo(20,21);x.lineTo(20,17);c.drawPath(x,p);break;case "calendar":c.drawRoundRect(4,5,20,21,2,2,p);c.drawLine(4,10,20,10,p);c.drawLine(8,3,8,7,p);c.drawLine(16,3,16,7,p);c.drawLine(8,14,8,14,p);c.drawLine(12,14,12,14,p);c.drawLine(16,14,16,14,p);c.drawLine(8,18,8,18,p);c.drawLine(12,18,12,18,p);c.drawLine(16,18,16,18,p);break;case "search":c.drawCircle(10,10,6.3f,p);c.drawLine(15,15,21,21,p);break;case "back":x.moveTo(14,5);x.lineTo(7,12);x.lineTo(14,19);c.drawPath(x,p);break;case "close":c.drawLine(6,6,18,18,p);c.drawLine(18,6,6,18,p);break;case "play":x.moveTo(7.5f,4.5f);x.lineTo(19.5f,12);x.lineTo(7.5f,19.5f);x.close();if(filled)p.setStyle(Paint.Style.FILL);c.drawPath(x,p);p.setStyle(Paint.Style.STROKE);break;case "heart":x.moveTo(12,20.2f);x.cubicTo(3,14.5f,2.2f,6.2f,7.2f,4.4f);x.cubicTo(9.8f,3.5f,11.3f,5.1f,12,6.4f);x.cubicTo(12.7f,5.1f,14.2f,3.5f,16.8f,4.4f);x.cubicTo(21.8f,6.2f,21,14.5f,12,20.2f);x.close();if(filled)p.setStyle(Paint.Style.FILL);c.drawPath(x,p);p.setStyle(Paint.Style.STROKE);break;case "home":if(filled){x.moveTo(3,11.2f);x.lineTo(12,3.2f);x.lineTo(21,11.2f);x.lineTo(18.5f,11.2f);x.lineTo(18.5f,20.5f);x.lineTo(14.5f,20.5f);x.lineTo(14.5f,14.8f);x.lineTo(9.5f,14.8f);x.lineTo(9.5f,20.5f);x.lineTo(5.5f,20.5f);x.lineTo(5.5f,11.2f);x.close();p.setStyle(Paint.Style.FILL);c.drawPath(x,p);p.setStyle(Paint.Style.STROKE);}else{x.moveTo(3,11);x.lineTo(12,3.2f);x.lineTo(21,11);x.moveTo(5.5f,10.2f);x.lineTo(5.5f,20.5f);x.lineTo(18.5f,20.5f);x.lineTo(18.5f,10.2f);c.drawPath(x,p);}break;case "grid":for(int i=0;i<2;i++)for(int j=0;j<2;j++)c.drawRoundRect(3+i*11,3+j*11,10+i*11,10+j*11,1.5f,1.5f,p);break;case "sources":x.moveTo(12,3);x.lineTo(22,8);x.lineTo(12,13);x.lineTo(2,8);x.close();x.moveTo(2,13);x.lineTo(12,18);x.lineTo(22,13);x.moveTo(2,18);x.lineTo(12,23);x.lineTo(22,18);c.drawPath(x,p);break;case "history":c.drawArc(4,4,21,21,-150,300,false,p);c.drawLine(3,4,3,10,p);c.drawLine(3,10,9,10,p);c.drawLine(12,8,12,13,p);c.drawLine(12,13,16,15,p);break;case "settings":c.drawCircle(12,12,6.1f,p);c.drawCircle(12,12,1.9f,p);for(int i=0;i<8;i++){c.save();c.rotate(i*45,12,12);c.drawLine(12,3.1f,12,5.6f,p);c.restore();}break;case "filter":c.drawLine(3,5,21,5,p);c.drawLine(6,12,18,12,p);c.drawLine(9,19,15,19,p);break;case "expand":c.drawLine(3,9,3,3,p);c.drawLine(3,3,9,3,p);c.drawLine(15,3,21,3,p);c.drawLine(21,3,21,9,p);c.drawLine(21,15,21,21,p);c.drawLine(21,21,15,21,p);c.drawLine(9,21,3,21,p);c.drawLine(3,21,3,15,p);break;case "shrink":c.drawLine(9,3,9,9,p);c.drawLine(9,9,3,9,p);c.drawLine(15,3,15,9,p);c.drawLine(15,9,21,9,p);c.drawLine(15,21,15,15,p);c.drawLine(15,15,21,15,p);c.drawLine(9,21,9,15,p);c.drawLine(9,15,3,15,p);break;case "pause":if(filled){p.setStyle(Paint.Style.FILL);c.drawRoundRect(6.5f,4.5f,10.5f,19.5f,1.5f,1.5f,p);c.drawRoundRect(13.5f,4.5f,17.5f,19.5f,1.5f,1.5f,p);p.setStyle(Paint.Style.STROKE);}else{c.drawLine(9,5,9,19,p);c.drawLine(15,5,15,19,p);}break;case "trash":c.drawLine(10,4.2f,14,4.2f,p);c.drawLine(5.5f,6.8f,18.5f,6.8f,p);x.moveTo(7.2f,6.8f);x.lineTo(8.0f,18.6f);x.quadTo(8.1f,20.2f,9.8f,20.2f);x.lineTo(14.2f,20.2f);x.quadTo(15.9f,20.2f,16.0f,18.6f);x.lineTo(16.8f,6.8f);c.drawPath(x,p);c.drawLine(10.2f,10.2f,10.2f,16.8f,p);c.drawLine(13.8f,10.2f,13.8f,16.8f,p);break;case "retry":c.drawArc(5,5,19,19,-35,285,false,p);x.moveTo(18,5);x.lineTo(20,11);x.lineTo(14,9);c.drawPath(x,p);break;case "refresh":c.drawArc(5,5,19,19,35,285,false,p);x.moveTo(18,5);x.lineTo(20,11);x.lineTo(14,9);c.drawPath(x,p);break;case "pip":c.drawRoundRect(3,5,21,19,2,2,p);c.drawRoundRect(12,12,19,17,1.5f,1.5f,p);break;case "rewind":x.moveTo(11,6);x.lineTo(4,12);x.lineTo(11,18);x.close();c.drawPath(x,p);x.reset();x.moveTo(20,6);x.lineTo(13,12);x.lineTo(20,18);x.close();c.drawPath(x,p);break;case "forward":x.moveTo(4,6);x.lineTo(11,12);x.lineTo(4,18);x.close();c.drawPath(x,p);x.reset();x.moveTo(13,6);x.lineTo(20,12);x.lineTo(13,18);x.close();c.drawPath(x,p);break;case "prevEpisode":c.drawLine(6,5,6,19,p);x.moveTo(18,5);x.lineTo(8,12);x.lineTo(18,19);x.close();c.drawPath(x,p);break;case "nextEpisode":c.drawLine(18,5,18,19,p);x.moveTo(6,5);x.lineTo(16,12);x.lineTo(6,19);x.close();c.drawPath(x,p);break;case "fit":c.drawRoundRect(4,6,20,18,2,2,p);c.drawLine(8,10,8,14,p);c.drawLine(16,10,16,14,p);break;case "crop_free":case "smartfill":c.drawRoundRect(3.5f,5,20.5f,19,3,3,p);x.moveTo(8,9);x.lineTo(5.5f,9);x.lineTo(5.5f,6.5f);x.moveTo(16,9);x.lineTo(18.5f,9);x.lineTo(18.5f,6.5f);x.moveTo(8,15);x.lineTo(5.5f,15);x.lineTo(5.5f,17.5f);x.moveTo(16,15);x.lineTo(18.5f,15);x.lineTo(18.5f,17.5f);c.drawPath(x,p);break;case "telegram":x.moveTo(21,4);x.lineTo(3.4f,11.3f);x.lineTo(9.4f,13.7f);x.lineTo(11.9f,19.9f);x.lineTo(14.6f,15.1f);x.lineTo(20.4f,16.7f);x.close();c.drawPath(x,p);x.reset();x.moveTo(9.4f,13.7f);x.lineTo(16.2f,8.2f);c.drawPath(x,p);break;case "bell":x.moveTo(18,10);x.cubicTo(18,5.2f,15.3f,2.7f,12,2.7f);x.cubicTo(8.7f,2.7f,6,5.2f,6,10);x.lineTo(6,14);x.lineTo(4.6f,16.6f);x.lineTo(19.4f,16.6f);x.lineTo(18,14);x.close();if(filled){p.setStyle(Paint.Style.FILL);c.drawPath(x,p);p.setStyle(Paint.Style.STROKE);}else c.drawPath(x,p);x.reset();x.moveTo(10,19.4f);x.cubicTo(10.5f,20.7f,13.5f,20.7f,14,19.4f);c.drawPath(x,p);break;case "tiktok":x.moveTo(15,4);x.lineTo(15,14);x.moveTo(15,4);x.cubicTo(17,7,19,8,21,8);c.drawPath(x,p);c.drawCircle(11,15,3.8f,p);break;case "share":c.drawCircle(18,5,2.5f,p);c.drawCircle(6,12,2.5f,p);c.drawCircle(18,19,2.5f,p);c.drawLine(8.2f,10.9f,15.8f,6.1f,p);c.drawLine(8.2f,13.1f,15.8f,17.9f,p);break;case "volume":x.moveTo(5,9);x.lineTo(9,9);x.lineTo(14,5);x.lineTo(14,19);x.lineTo(9,15);x.lineTo(5,15);x.close();c.drawPath(x,p);c.drawArc(12,8,20,16,-60,120,false,p);break;case "mute":x.moveTo(5,9);x.lineTo(9,9);x.lineTo(14,5);x.lineTo(14,19);x.lineTo(9,15);x.lineTo(5,15);x.close();c.drawPath(x,p);c.drawLine(17,9,21,15,p);c.drawLine(21,9,17,15,p);break;case "bookmark":x.moveTo(6,4);x.lineTo(18,4);x.lineTo(18,20);x.lineTo(12,15.2f);x.lineTo(6,20);x.close();if(filled)p.setStyle(Paint.Style.FILL);c.drawPath(x,p);p.setStyle(Paint.Style.STROKE);break;case "autoswipe":c.drawArc(4,4,20,20,-50,280,false,p);x.moveTo(17,3);x.lineTo(21,6);x.lineTo(17,9);c.drawPath(x,p);x.reset();x.moveTo(10.5f,9);x.lineTo(15.5f,12);x.lineTo(10.5f,15);x.close();p.setStyle(Paint.Style.FILL);c.drawPath(x,p);p.setStyle(Paint.Style.STROKE);break;case "mic":c.drawRoundRect(9,3,15,13,3,3,p);c.drawArc(6,6,18,15,0,180,false,p);c.drawLine(12,15,12,20,p);c.drawLine(8,20,16,20,p);break;case "music":c.drawCircle(8,16,3.2f,p);c.drawCircle(18,14,3.2f,p);c.drawLine(11.2f,16,11.2f,6,p);c.drawLine(21.2f,14,21.2f,4,p);c.drawLine(11.2f,6,21.2f,4,p);c.drawLine(11.2f,9,21.2f,7,p);break;case "users":c.drawCircle(8,8,3.2f,p);x.moveTo(3,19);x.cubicTo(3,14,13,14,13,19);c.drawPath(x,p);x.reset();c.drawCircle(16,7,2.7f,p);x.moveTo(13,18);x.cubicTo(13,13.5f,21,13.5f,21,18);c.drawPath(x,p);break;case "camera":case "photos":x.moveTo(4,8);x.lineTo(8,8);x.lineTo(10,5);x.lineTo(14,5);x.lineTo(16,8);x.lineTo(20,8);x.quadTo(21,8,21,9);x.lineTo(21,18);x.quadTo(21,19,20,19);x.lineTo(4,19);x.quadTo(3,19,3,18);x.lineTo(3,9);x.quadTo(3,8,4,8);c.drawPath(x,p);c.drawCircle(12,13,3.5f,p);break;case "arrow_left":c.drawLine(19,12,5,12,p);x.moveTo(11,6);x.lineTo(5,12);x.lineTo(11,18);c.drawPath(x,p);break;case "clips":if(filled){p.setStyle(Paint.Style.FILL);c.drawRoundRect(3.2f,4.0f,20.8f,20.0f,4.5f,4.5f,p);p.setColor(TsuyuTheme.onAccent(color));x.moveTo(9.8f,8.8f);x.lineTo(16.2f,12);x.lineTo(9.8f,15.2f);x.close();c.drawPath(x,p);p.setColor(color);p.setStyle(Paint.Style.STROKE);}else{c.drawRoundRect(3.2f,4.0f,20.8f,20.0f,4.5f,4.5f,p);x.moveTo(10,9);x.lineTo(15.6f,12);x.lineTo(10,15);x.close();c.drawPath(x,p);}break;case "plus_box":c.drawRoundRect(3.5f,3.5f,20.5f,20.5f,4.5f,4.5f,p);c.drawLine(12,8,12,16,p);c.drawLine(8,12,16,12,p);break;case "subscriptions":if(filled){p.setStyle(Paint.Style.FILL);c.drawRoundRect(3.0f,6.5f,21.0f,19.8f,3.5f,3.5f,p);p.setColor(TsuyuTheme.onAccent(color));x.moveTo(10,10.2f);x.lineTo(15.6f,13.2f);x.lineTo(10,16.2f);x.close();c.drawPath(x,p);p.setColor(color);p.setStyle(Paint.Style.STROKE);}else{c.drawRoundRect(3.0f,6.5f,21.0f,19.8f,3.5f,3.5f,p);x.moveTo(10,10.2f);x.lineTo(15.6f,13.2f);x.lineTo(10,16.2f);x.close();c.drawPath(x,p);}c.drawLine(6.5f,3.6f,17.5f,3.6f,p);break;case "user":if(filled){p.setStyle(Paint.Style.FILL);c.drawCircle(12,12,9.2f,p);p.setColor(TsuyuTheme.onAccent(color));c.drawCircle(12,9.1f,2.9f,p);x.moveTo(6.8f,17.5f);x.cubicTo(7.4f,13.8f,16.6f,13.8f,17.2f,17.5f);x.close();c.drawPath(x,p);p.setColor(color);p.setStyle(Paint.Style.STROKE);}else{c.drawCircle(12,12,9.0f,p);c.drawCircle(12,9.2f,2.8f,p);x.moveTo(6.6f,18.2f);x.cubicTo(7.6f,14.4f,16.4f,14.4f,17.4f,18.2f);c.drawPath(x,p);}break;case "channel_user":c.drawCircle(12,8,3.6f,p);x.moveTo(5,19.5f);x.cubicTo(5.8f,14.8f,18.2f,14.8f,19,19.5f);c.drawPath(x,p);break;case "play_circle":c.drawCircle(12,12,8.8f,p);x.moveTo(10,8.5f);x.lineTo(15.8f,12);x.lineTo(10,15.5f);x.close();c.drawPath(x,p);break;case "playlist":c.drawLine(8,6.5f,20,6.5f,p);c.drawLine(8,12,20,12,p);c.drawLine(8,17.5f,20,17.5f,p);p.setStyle(Paint.Style.FILL);c.drawCircle(4.8f,6.5f,1.2f,p);c.drawCircle(4.8f,12,1.2f,p);c.drawCircle(4.8f,17.5f,1.2f,p);p.setStyle(Paint.Style.STROKE);break;case "sliders":c.drawLine(4,6.5f,20,6.5f,p);c.drawLine(4,12,20,12,p);c.drawLine(4,17.5f,20,17.5f,p);p.setStyle(Paint.Style.FILL);c.drawCircle(9,6.5f,2.1f,p);c.drawCircle(15,12,2.1f,p);c.drawCircle(10.5f,17.5f,2.1f,p);p.setStyle(Paint.Style.STROKE);break;case "more":p.setStyle(Paint.Style.FILL);c.drawCircle(12,5.8f,1.6f,p);c.drawCircle(12,12,1.6f,p);c.drawCircle(12,18.2f,1.6f,p);p.setStyle(Paint.Style.STROKE);break;case "chevron_right":x.moveTo(9,6);x.lineTo(15,12);x.lineTo(9,18);c.drawPath(x,p);break;case "chevron_down":x.moveTo(6,9);x.lineTo(12,15);x.lineTo(18,9);c.drawPath(x,p);break;case "chevron_up":x.moveTo(6,15);x.lineTo(12,9);x.lineTo(18,15);c.drawPath(x,p);break;case "clock":c.drawCircle(12,12,8.5f,p);c.drawLine(12,7.2f,12,12.2f,p);c.drawLine(12,12.2f,15.6f,14.2f,p);break;case "check_circle":p.setStyle(Paint.Style.FILL);c.drawCircle(12,12,9.5f,p);p.setColor(TsuyuTheme.onAccent(color));p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2.4f);x.moveTo(7.6f,12.2f);x.lineTo(10.6f,15.2f);x.lineTo(16.6f,9.0f);c.drawPath(x,p);p.setColor(color);break;case "comment":x.moveTo(4,6.5f);x.quadTo(4,4,6.5f,4);x.lineTo(17.5f,4);x.quadTo(20,4,20,6.5f);x.lineTo(20,14.8f);x.quadTo(20,17.2f,17.5f,17.2f);x.lineTo(10,17.2f);x.lineTo(5.5f,20.5f);x.lineTo(6.2f,17.2f);x.quadTo(4,17.2f,4,14.8f);x.close();if(filled){p.setStyle(Paint.Style.FILL);c.drawPath(x,p);p.setColor(0xff0b0d12);c.drawCircle(8.5f,10.6f,1.2f,p);c.drawCircle(12,10.6f,1.2f,p);c.drawCircle(15.5f,10.6f,1.2f,p);p.setColor(color);p.setStyle(Paint.Style.STROKE);}else{c.drawPath(x,p);p.setStyle(Paint.Style.FILL);c.drawCircle(8.5f,10.6f,1.1f,p);c.drawCircle(12,10.6f,1.1f,p);c.drawCircle(15.5f,10.6f,1.1f,p);p.setStyle(Paint.Style.STROKE);}break;case "skip_back_10":c.drawArc(4.2f,4.5f,19.8f,20.1f,-75,305,false,p);x.moveTo(9.5f,2.6f);x.lineTo(5.8f,5.6f);x.lineTo(10.0f,7.6f);c.drawPath(x,p);p.setStyle(Paint.Style.FILL);p.setTextSize(8.2f);p.setTextAlign(Paint.Align.CENTER);p.setFakeBoldText(true);c.drawText("10",12,15.3f,p);p.setFakeBoldText(false);p.setStyle(Paint.Style.STROKE);break;case "skip_fwd_10":c.drawArc(4.2f,4.5f,19.8f,20.1f,-105,-305,false,p);x.moveTo(14.5f,2.6f);x.lineTo(18.2f,5.6f);x.lineTo(14.0f,7.6f);c.drawPath(x,p);p.setStyle(Paint.Style.FILL);p.setTextSize(8.2f);p.setTextAlign(Paint.Align.CENTER);p.setFakeBoldText(true);c.drawText("10",12,15.3f,p);p.setFakeBoldText(false);p.setStyle(Paint.Style.STROKE);break;case "share_arrow":x.moveTo(14,5);x.lineTo(20.5f,11);x.lineTo(14,17);x.lineTo(14,13.4f);x.cubicTo(9,13.2f,6.2f,15,4.2f,18.8f);x.cubicTo(4.6f,12.8f,8.2f,8.8f,14,8.6f);x.close();if(filled)p.setStyle(Paint.Style.FILL);c.drawPath(x,p);p.setStyle(Paint.Style.STROKE);break;case "plus":c.drawLine(12,5,12,19,p);c.drawLine(5,12,19,12,p);break;case "cc":c.drawRoundRect(3,5.5f,21,18.5f,3,3,p);c.drawArc(6.4f,9.4f,11.2f,14.6f,40,280,false,p);c.drawArc(12.8f,9.4f,17.6f,14.6f,40,280,false,p);break;default:c.drawCircle(12,12,8,p);c.drawLine(12,8,12,13,p);c.drawPoint(12,17,p);}c.restore();}}
    public static void openOffline(Context c,String id,Anime a,double episode){openOffline(c,id,a,episode,-1);}
    public static void openOffline(Context c,String id,Anime a,double episode,long seekMs){Intent i=new Intent(c,A2.class).putExtra("downloadId",id).putExtra("episode",episode);putAnimeExtras(i,a);if(seekMs>=0)i.putExtra("seekMs",seekMs);Activity act=unwrapActivity(c);if(act==null)i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);c.startActivity(i);if(act!=null)TsuyuMotion.applyEnterTransition(act);}
    public static String bytes(long n){if(n<0)return "—";if(n>=1024L*1024*1024)return String.format(new java.util.Locale("ru"),"%.2f ГБ",n/(1024.0*1024*1024));if(n>=1024L*1024)return String.format(new java.util.Locale("ru"),"%.1f МБ",n/(1024.0*1024));if(n>=1024)return String.format(new java.util.Locale("ru"),"%.0f КБ",n/1024.0);return n+" Б";}
    public static String videoSizeHint(int quality,int seconds){int q=quality<=0?720:quality;int duration=seconds>90?seconds:24*60;double mbPerMin=q<=360?3.2:q<=480?5.0:q<=720?8.5:q<=1080?15.0:q<=1440?25.0:38.0;long low=Math.max(20,Math.round(duration/60.0*mbPerMin*.75));long high=Math.max(low+10,Math.round(duration/60.0*mbPerMin*1.35));return "примерно "+bytes(low*1024L*1024L)+"–"+bytes(high*1024L*1024L);}
    public static String number(double n){return n==Math.floor(n)?String.valueOf((int)n):String.valueOf(n);}
}
