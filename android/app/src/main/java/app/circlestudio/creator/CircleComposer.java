package app.circlestudio.creator;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.BitmapShader;
import android.graphics.Rect;
import android.graphics.RectF;
import android.net.Uri;

import com.airbnb.lottie.LottieComposition;
import com.airbnb.lottie.LottieCompositionFactory;
import com.airbnb.lottie.LottieDrawable;
import com.airbnb.lottie.LottieResult;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.util.function.BooleanSupplier;

/** Still-frame preview of the Telegram overlay; the MP4 itself is produced by {@link RoundVideoExporter}. */
final class CircleComposer {
    interface Progress { void update(int percent, String label); }
    private static final int BLUR_SIDE = 48;
    private static final int GAUSSIAN_RADIUS = 4;
    private static final int LOGO_FRAMES = 27;
    private static final Paint FILTER = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private static Overlay cachedPreviewOverlay;

    private CircleComposer() {}

    static Bitmap createPreview(Context context, Bitmap source, int size, int frame) throws Exception {
        return createPreview(context, source, size, frame, 1f, 0f, 0f, false, true);
    }

    static synchronized Bitmap createPreview(Context context, Bitmap source, int size, int frame,
                                float zoom, float panX, float panY, boolean mirror, boolean watermark) throws Exception {
        if (cachedPreviewOverlay == null) cachedPreviewOverlay = Overlay.load(context, size);
        return renderFrame(source, size, frame, cachedPreviewOverlay, zoom, panX, panY, mirror, watermark);
    }

    static void compose(Context context, Uri input, File output, int size, long startMs,
                        long durationMs, boolean keepAudio, float zoom, float panX, float panY,
                        boolean mirror, boolean watermark, BooleanSupplier cancelled, Progress progress) throws Exception {
        RoundVideoExporter.export(context, input, output, size, startMs, durationMs, keepAudio,
                zoom, panX, panY, mirror, watermark, cancelled, progress);
    }

    private static int clamp(int value) { return Math.max(0, Math.min(255, value)); }

    private static Bitmap renderFrame(Bitmap source, int outputSize, int frame, Overlay overlay,
                                       float zoom, float panX, float panY, boolean mirror, boolean watermark) {
        Bitmap square = Bitmap.createBitmap(outputSize, outputSize, Bitmap.Config.ARGB_8888);
        Canvas squareCanvas = new Canvas(square);
        drawCenterCrop(squareCanvas, source, outputSize, outputSize, FILTER, zoom, panX, panY, mirror);
        Bitmap low = Bitmap.createBitmap(BLUR_SIDE, BLUR_SIDE, Bitmap.Config.ARGB_8888);
        drawCenterCrop(new Canvas(low), source, BLUR_SIDE, BLUR_SIDE, FILTER, zoom, panX, panY, mirror);
        gaussianBlur(low);
        Bitmap out = Bitmap.createBitmap(outputSize, outputSize, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        Paint dim = new Paint(Paint.FILTER_BITMAP_FLAG);
        ColorMatrix matrix = new ColorMatrix(); matrix.setScale(.25f,.25f,.25f,1f);
        dim.setColorFilter(new ColorMatrixColorFilter(matrix));
        canvas.drawBitmap(low, null, new Rect(0,0,outputSize,outputSize), dim);
        float center=outputSize*.5f, radius=center+.5f;
        BitmapShader sharpShader = new BitmapShader(square, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        Paint sharpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        sharpPaint.setShader(sharpShader);
        canvas.drawCircle(center, center, radius, sharpPaint);
        if (watermark) {
            int markSize=Math.round(outputSize*372f/1536f);
            canvas.drawBitmap(overlay.wordmark, null, new Rect(outputSize-markSize, outputSize-markSize, outputSize, outputSize), FILTER);
            int planeSize=Math.round(outputSize*.2f);
            int planeOffset=Math.round(outputSize*28f/1536f);
            overlay.plane.setBounds(-planeOffset, outputSize-planeSize+planeOffset, planeSize-planeOffset, outputSize+planeOffset);
            // The upstream Lottie composition starts at frame 20 (ip=20); setFrame is absolute.
            overlay.plane.setFrame(20 + (frame%LOGO_FRAMES)*2);
            overlay.plane.draw(canvas);
        }
        square.recycle(); low.recycle();
        return out;
    }

    private static void drawCenterCrop(Canvas canvas, Bitmap bitmap, int width, int height, Paint paint) {
        drawCenterCrop(canvas, bitmap, width, height, paint, 1f, 0f, 0f, false);
    }

    private static void drawCenterCrop(Canvas canvas, Bitmap bitmap, int width, int height, Paint paint,
                                       float zoom, float panX, float panY, boolean mirror) {
        float base = Math.max(width/(float)bitmap.getWidth(),height/(float)bitmap.getHeight());
        float scale = base * Math.max(1f, Math.min(4f, zoom));
        float w=bitmap.getWidth()*scale,h=bitmap.getHeight()*scale;
        float slackX=Math.max(0f,w-width), slackY=Math.max(0f,h-height);
        float cx=width*.5f - Math.max(-1f,Math.min(1f,panX))*slackX*.5f;
        float cy=height*.5f - Math.max(-1f,Math.min(1f,panY))*slackY*.5f;
        RectF dst=new RectF(cx-w*.5f,cy-h*.5f,cx+w*.5f,cy+h*.5f);
        if (mirror) {
            canvas.save();
            canvas.scale(-1f, 1f, width*.5f, height*.5f);
            canvas.drawBitmap(bitmap,null,dst,paint);
            canvas.restore();
        } else canvas.drawBitmap(bitmap,null,dst,paint);
    }

    /** Same 9-tap kernel as Telegram's round_blur_stage_1_frag.glsl (the 1/2 factors are applied as the .25 dim). */
    private static void gaussianBlur(Bitmap bitmap) {
        int w=bitmap.getWidth(),h=bitmap.getHeight();
        int[] src=new int[w*h],tmp=new int[w*h],out=new int[w*h];
        bitmap.getPixels(src,0,w,0,0,w,h);
        double[] weights={.016216,.054054,.1216216,.1945946,.227027,.1945946,.1216216,.054054,.016216};
        for(int y=0;y<h;y++)for(int x=0;x<w;x++)tmp[y*w+x]=convolve(src,w,h,x,y,weights,true);
        for(int y=0;y<h;y++)for(int x=0;x<w;x++)out[y*w+x]=convolve(tmp,w,h,x,y,weights,false);
        bitmap.setPixels(out,0,w,0,0,w,h);
    }
    private static int convolve(int[] src,int w,int h,int x,int y,double[] weights,boolean horizontal){
        double r=0,g=0,b=0;
        for(int k=-GAUSSIAN_RADIUS;k<=GAUSSIAN_RADIUS;k++){
            int xx=horizontal?Math.max(0,Math.min(w-1,x+k)):x;
            int yy=horizontal?y:Math.max(0,Math.min(h-1,y+k));
            int p=src[yy*w+xx]; double a=weights[k+GAUSSIAN_RADIUS];
            r+=((p>>16)&255)*a;g+=((p>>8)&255)*a;b+=(p&255)*a;
        }
        return 0xff000000|(clamp((int)Math.round(r))<<16)|(clamp((int)Math.round(g))<<8)|clamp((int)Math.round(b));
    }

    private static final class Overlay {
        final Bitmap wordmark; final LottieDrawable plane;
        Overlay(Bitmap wordmark,LottieDrawable plane){this.wordmark=wordmark;this.plane=plane;}
        static Overlay load(Context context,int size) throws Exception {
            Bitmap mark;
            try(InputStream in=context.getAssets().open("round_blur_overlay_text.png")){mark=BitmapFactory.decodeStream(in);}
            String json;
            try(InputStream in=context.getAssets().open("plane_logo_plain.json"); ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] buf=new byte[4096];int n;while((n=in.read(buf))>0)out.write(buf,0,n);json=out.toString("UTF-8");
            }
            LottieResult<LottieComposition> result=LottieCompositionFactory.fromJsonStringSync(json,"round-plane-v1");
            LottieComposition composition=result.getValue();
            if(composition==null)throw new IllegalStateException("Не удалось загрузить анимацию самолётика");
            LottieDrawable plane=new LottieDrawable();plane.setComposition(composition);plane.setRepeatCount(0);plane.setBounds(0,0,Math.round(size*.2f),Math.round(size*.2f));
            return new Overlay(mark,plane);
        }
        void recycle(){if(wordmark!=null&&!wordmark.isRecycled())wordmark.recycle();}
    }
}
