package app.circlestudio.creator;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.BitmapShader;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.media.MediaMuxer;
import android.net.Uri;
import android.os.Build;
import android.view.Surface;
import android.graphics.SurfaceTexture;
import android.opengl.GLES11Ext;
import android.util.Size;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLExt;
import android.opengl.EGLSurface;
import android.opengl.GLES20;
import android.opengl.GLUtils;

import com.airbnb.lottie.LottieComposition;
import com.airbnb.lottie.LottieCompositionFactory;
import com.airbnb.lottie.LottieDrawable;
import com.airbnb.lottie.LottieResult;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/** Small, SDK-only video pipeline with Telegram's published circle-overlay assets/specs. */
final class CircleComposer {
    interface Progress { void update(int percent, String label); }
    private static final int BLUR_SIDE = 48;
    private static final int GAUSSIAN_RADIUS = 4;
    private static final double GAUSSIAN_SIGMA = 1.75;
    private static final int LOGO_FRAMES = 27;
    private static final int FPS = 20;
    private static final long CODEC_TIMEOUT_US = 10_000;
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

    static synchronized void resetPreviewTemporal() {
        if (cachedPreviewOverlay != null) cachedPreviewOverlay.resetTemporal();
    }

    static void compose(Context context, Uri input, File output, int size, long startMs,
                        long durationMs, boolean keepAudio, Progress progress) throws Exception {
        compose(context, input, output, size, startMs, durationMs, keepAudio, 1f, 0f, 0f, false, true, () -> false, progress);
    }

    static void compose(Context context, Uri input, File output, int size, long startMs,
                        long durationMs, boolean keepAudio, float zoom, float panX, float panY,
                        boolean mirror, boolean watermark, BooleanSupplier cancelled, Progress progress) throws Exception {
        long startUs = Math.max(0, startMs) * 1000L;
        long endUs = startUs + Math.max(1000, durationMs) * 1000L;
        int frameCount = Math.max(1, (int) Math.ceil(durationMs * FPS / 1000.0));
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        retriever.setDataSource(context, input);
        Overlay overlay = Overlay.load(context, size);
        ArrayList<AudioSample> audio = keepAudio ? readAacAudio(context, input, startUs, endUs) : new ArrayList<>();
        MediaFormat audioFormat = audioFormat(context, input, keepAudio && !audio.isEmpty());
        MediaCodec encoder = null;
        MediaMuxer muxer = null;
        boolean muxerStarted = false;
        int audioTrack = -1;
        int videoTrack = -1;
        int audioCursor = 0;
        EglBitmapRenderer eglRenderer = null;
        Surface encoderInputSurface = null;
        try {
            output.getParentFile().mkdirs();
            if (output.exists()) output.delete();
            MediaFormat format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, size, size);
            // Matches Telegram's RoundVideoCodecRecorder.createVideoEncoderFormat: surface input,
            // AVC bitrate/FPS and one-second keyframe interval; let the device choose supported profile/level.
            format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
            format.setInteger(MediaFormat.KEY_BIT_RATE, 356_750);
            format.setInteger(MediaFormat.KEY_FRAME_RATE, FPS);
            format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
            encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            encoderInputSurface = encoder.createInputSurface();
            muxer = new MediaMuxer(output.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            encoder.start();
            eglRenderer = new EglBitmapRenderer(context.getApplicationContext(), encoderInputSurface, size);

            long lastOutputPts = -1;
            int encodedFrames = 0;
            for (int frame = 0; frame < frameCount; frame++) {
                if (cancelled.getAsBoolean()) throw new java.util.concurrent.CancellationException("Создание отменено");
                long ptsUs = frame * 1_000_000L / FPS;
                long sourceUs = Math.min(endUs - 1, startUs + ptsUs);
                Bitmap source = retriever.getFrameAtTime(sourceUs, MediaMetadataRetriever.OPTION_CLOSEST);
                if (source == null) throw new IllegalStateException("В выбранном фрагменте не удалось прочитать кадр");
                Bitmap square = renderSourceSquare(source, size, zoom, panX, panY, mirror);
                source.recycle();
                eglRenderer.draw(square, ptsUs * 1000L, watermark);
                square.recycle();
                DrainState state = drainEncoder(encoder, muxer, muxerStarted, videoTrack, audioTrack,
                        audio, audioCursor, ptsUs, false);
                muxerStarted = state.started;
                videoTrack = state.videoTrack;
                audioTrack = state.audioTrack;
                audioCursor = state.audioCursor;
                if (state.lastVideoPts >= 0) lastOutputPts = state.lastVideoPts;
                encodedFrames++;
                if (progress != null && (frame % 3 == 0 || frame == frameCount - 1)) {
                    progress.update(Math.min(95, (frame + 1) * 95 / frameCount),
                            "Кадр " + (frame + 1) + " из " + frameCount + " · " + size + "×" + size);
                }
            }
            encoder.signalEndOfInputStream();
            long eosPts = Math.max(lastOutputPts + 1, frameCount * 1_000_000L / FPS);
            boolean ended = false;
            while (!ended) {
                DrainState state = drainEncoder(encoder, muxer, muxerStarted, videoTrack, audioTrack,
                        audio, audioCursor, eosPts, true);
                muxerStarted = state.started;
                videoTrack = state.videoTrack;
                audioTrack = state.audioTrack;
                audioCursor = state.audioCursor;
                ended = state.ended;
            }
            if (!muxerStarted) throw new IllegalStateException("Не удалось подготовить MP4-файл");
            flushAudio(muxer, audioTrack, audio, audioCursor, Long.MAX_VALUE);
            if (progress != null) progress.update(99, "Финализируем MP4…");
        } finally {
            retriever.release();
            overlay.recycle();
            if (eglRenderer != null) eglRenderer.release();
            if (encoder != null) {
                try { encoder.stop(); } catch (Exception ignored) {}
                encoder.release();
            }
            if (encoderInputSurface != null) encoderInputSurface.release();
            if (muxer != null) {
                if (muxerStarted) try { muxer.stop(); } catch (Exception ignored) {}
                muxer.release();
            }
        }
        if (!output.exists() || output.length() < 256) throw new IllegalStateException("MP4 не был создан");
        enforceTelegramIsomFtyp(output);
        if (progress != null) progress.update(100, "Готово · звук " + (audio.isEmpty() ? "не добавлен" : "сохранён"));
    }

    /** Pins the MP4 brand box to the exact Telegram sample signature after MediaMuxer finalizes it. */
    private static void enforceTelegramIsomFtyp(File file) throws Exception {
        byte[] brands = new byte[]{'i','s','o','m','i','s','o','2','a','v','c','1','m','p','4','1'};
        try (java.io.RandomAccessFile mp4 = new java.io.RandomAccessFile(file, "rw")) {
            if (mp4.length() < 32) throw new IllegalStateException("MP4 is too short for an ftyp box");
            mp4.seek(0);
            int boxSize = mp4.readInt();
            int boxType = mp4.readInt();
            if (boxType != 0x66747970 || boxSize != 32) {
                throw new IllegalStateException("Android muxer ftyp layout is not the required 32-byte Telegram isom box (size=" + boxSize + ")");
            }
            mp4.seek(8);
            mp4.write(new byte[]{'i','s','o','m'});
            mp4.writeInt(512);
            mp4.write(brands);
            mp4.getFD().sync();
        }
    }

    private static final class DrainState {
        boolean started, ended;
        int videoTrack, audioTrack, audioCursor;
        long lastVideoPts = -1;
    }

    private static DrainState drainEncoder(MediaCodec encoder, MediaMuxer muxer, boolean started,
            int videoTrack, int audioTrack, List<AudioSample> audio, int audioCursor,
            long targetPtsUs, boolean waitForEos) throws Exception {
        DrainState state = new DrainState();
        state.started = started; state.videoTrack = videoTrack; state.audioTrack = audioTrack;
        state.audioCursor = audioCursor;
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        long eosDeadline = System.currentTimeMillis() + 10_000;
        while (true) {
            if (waitForEos && System.currentTimeMillis() > eosDeadline) throw new IllegalStateException("H.264-кодек не завершил MP4 вовремя");
            int index = encoder.dequeueOutputBuffer(info, waitForEos ? CODEC_TIMEOUT_US : 0);
            if (index == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (waitForEos) continue;
                break;
            }
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                MediaFormat outFormat = encoder.getOutputFormat();
                state.videoTrack = muxer.addTrack(outFormat);
                if (!audio.isEmpty()) state.audioTrack = muxer.addTrack(audio.get(0).format);
                muxer.start();
                state.started = true;
                state.audioCursor = 0;
                continue;
            }
            if (index < 0) continue;
            ByteBuffer data = encoder.getOutputBuffer(index);
            boolean config = (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0;
            if (data != null && info.size > 0 && !config && state.started) {
                state.audioCursor = flushAudio(muxer, state.audioTrack, audio, state.audioCursor, info.presentationTimeUs);
                data.position(info.offset);
                data.limit(info.offset + info.size);
                MediaCodec.BufferInfo clean = new MediaCodec.BufferInfo();
                clean.set(0, info.size, Math.max(0, info.presentationTimeUs), info.flags);
                muxer.writeSampleData(state.videoTrack, data, clean);
                state.lastVideoPts = info.presentationTimeUs;
            }
            if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) state.ended = true;
            encoder.releaseOutputBuffer(index, false);
            if (state.ended) break;
        }
        if (state.started && state.ended) state.audioCursor = flushAudio(muxer, state.audioTrack, audio, state.audioCursor, Long.MAX_VALUE);
        return state;
    }

    private static int flushAudio(MediaMuxer muxer, int track, List<AudioSample> samples, int cursor, long throughUs) {
        if (track < 0) return cursor;
        while (cursor < samples.size() && samples.get(cursor).ptsUs <= throughUs) {
            AudioSample sample = samples.get(cursor++);
            try {
                ByteBuffer data = ByteBuffer.wrap(sample.data);
                MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
                info.set(0, sample.data.length, sample.ptsUs, sample.flags);
                muxer.writeSampleData(track, data, info);
            } catch (Exception ignored) { }
        }
        return cursor;
    }

    private static final class AudioSample {
        final byte[] data; final long ptsUs; final int flags; final MediaFormat format;
        AudioSample(byte[] data, long ptsUs, int flags, MediaFormat format) { this.data = data; this.ptsUs = ptsUs; this.flags = flags; this.format = format; }
    }

    private static MediaFormat audioFormat(Context context, Uri uri, boolean wanted) {
        if (!wanted) return null;
        MediaExtractor extractor = new MediaExtractor();
        try {
            extractor.setDataSource(context, uri, null);
            for (int i=0; i<extractor.getTrackCount(); i++) {
                MediaFormat f = extractor.getTrackFormat(i);
                if (f.getString(MediaFormat.KEY_MIME).startsWith("audio/")) {
                    return MediaFormat.MIMETYPE_AUDIO_AAC.equals(f.getString(MediaFormat.KEY_MIME)) ? f : null;
                }
            }
        } catch (Exception ignored) { }
        finally { extractor.release(); }
        return null;
    }

    private static ArrayList<AudioSample> readAacAudio(Context context, Uri uri, long startUs, long endUs) {
        ArrayList<AudioSample> samples = new ArrayList<>();
        MediaExtractor extractor = new MediaExtractor();
        try {
            extractor.setDataSource(context, uri, null);
            int track = -1; MediaFormat format = null;
            for (int i=0; i<extractor.getTrackCount(); i++) {
                MediaFormat f = extractor.getTrackFormat(i);
                if (MediaFormat.MIMETYPE_AUDIO_AAC.equals(f.getString(MediaFormat.KEY_MIME))) { track=i; format=f; break; }
            }
            if (track < 0) return samples;
            extractor.selectTrack(track);
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            int max = format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE) ? format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) : 256 * 1024;
            ByteBuffer buffer = ByteBuffer.allocateDirect(Math.max(max, 32 * 1024));
            while (extractor.getSampleTime() >= 0 && extractor.getSampleTime() < endUs) {
                long pts = extractor.getSampleTime();
                buffer.clear();
                int bytes = extractor.readSampleData(buffer, 0);
                if (bytes < 0) break;
                if (pts >= startUs) {
                    byte[] copy = new byte[bytes];
                    buffer.position(0); buffer.get(copy, 0, bytes);
                    samples.add(new AudioSample(copy, pts - startUs, extractor.getSampleFlags(), format));
                }
                extractor.advance();
            }
        } catch (Exception ignored) { samples.clear(); }
        finally { extractor.release(); }
        return samples;
    }

    private static void bitmapToYuv420(Bitmap bitmap, android.media.Image image) {
        int width = image.getWidth(), height = image.getHeight();
        int[] pixels = new int[width * height];
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height);
        android.media.Image.Plane[] planes = image.getPlanes();
        ByteBuffer yPlane = planes[0].getBuffer(), uPlane = planes[1].getBuffer(), vPlane = planes[2].getBuffer();
        int yRow=planes[0].getRowStride(), yPixel=planes[0].getPixelStride();
        int uRow=planes[1].getRowStride(), uPixel=planes[1].getPixelStride();
        int vRow=planes[2].getRowStride(), vPixel=planes[2].getPixelStride();
        for (int row=0; row<height; row++) for (int col=0; col<width; col++) {
            int c=pixels[row*width+col], r=(c>>16)&255, g=(c>>8)&255, b=c&255;
            int yy=clamp((66*r+129*g+25*b+128>>8)+16);
            yPlane.put(row*yRow+col*yPixel, (byte)yy);
            if ((row&1)==0 && (col&1)==0) {
                int uu=clamp((-38*r-74*g+112*b+128>>8)+128);
                int vv=clamp((112*r-94*g-18*b+128>>8)+128);
                uPlane.put((row/2)*uRow+(col/2)*uPixel, (byte)uu);
                vPlane.put((row/2)*vRow+(col/2)*vPixel, (byte)vv);
            }
        }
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
        overlay.temporalSmooth(low, frame);
        Bitmap out = Bitmap.createBitmap(outputSize, outputSize, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        Paint dim = new Paint(Paint.FILTER_BITMAP_FLAG);
        ColorMatrix matrix = new ColorMatrix(); matrix.setScale(.25f,.25f,.25f,1f);
        dim.setColorFilter(new ColorMatrixColorFilter(matrix));
        canvas.drawBitmap(low, null, new Rect(0,0,outputSize,outputSize), dim);
        float center=outputSize*.5f, radius=center+2f;
        BitmapShader sharpShader = new BitmapShader(square, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        Paint sharpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        sharpPaint.setShader(sharpShader);
        canvas.drawCircle(center, center, radius, sharpPaint);
        if (watermark) {
            int markSize=Math.round(outputSize*372f/1536f);
            canvas.drawBitmap(overlay.wordmark, null, new Rect(outputSize-markSize, outputSize-markSize, outputSize, outputSize), FILTER);
            int planeSize=Math.round(outputSize*.2f);
            overlay.plane.setBounds(0, outputSize-planeSize, planeSize, outputSize);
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

    /** Separable radius-4 Gaussian blur (sigma 1.75), matching Telegram's 48px background pass. */
    private static void gaussianBlur(Bitmap bitmap) {
        int w=bitmap.getWidth(),h=bitmap.getHeight();
        int[] src=new int[w*h],tmp=new int[w*h],out=new int[w*h];
        bitmap.getPixels(src,0,w,0,0,w,h);
        double[] weights=new double[2*GAUSSIAN_RADIUS+1]; double total=0;
        for(int i=-GAUSSIAN_RADIUS;i<=GAUSSIAN_RADIUS;i++){double q=Math.exp(-(i*i)/(2*GAUSSIAN_SIGMA*GAUSSIAN_SIGMA));weights[i+GAUSSIAN_RADIUS]=q;total+=q;}
        for(int i=0;i<weights.length;i++)weights[i]/=total;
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

    /** Runs Telegram's ported RoundVideoOverlayRenderer on an EGL AVC input surface. */
    private static final class EglBitmapRenderer {
        private static final int EGL_RECORDABLE_ANDROID = 0x3142;
        private final EGLDisplay display;
        private final EGLContext context;
        private final EGLSurface eglSurface;
        private final int textureId;
        private final int outputSize;
        private final SurfaceTexture surfaceTexture;
        private final Surface sourceSurface;
        private final RoundVideoOverlayRenderer telegramRenderer;
        private final float[] textureMatrix = new float[16];
        EglBitmapRenderer(Context appContext, Surface encoderSurface, int size) {
            outputSize = size;
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
            int[] version = new int[2];
            if (display == EGL14.EGL_NO_DISPLAY || !EGL14.eglInitialize(display, version, 0, version, 1)) throw new IllegalStateException("EGL initialization failed");
            int[] attrs = {EGL14.EGL_RED_SIZE,8,EGL14.EGL_GREEN_SIZE,8,EGL14.EGL_BLUE_SIZE,8,EGL14.EGL_ALPHA_SIZE,8,EGL14.EGL_SURFACE_TYPE,EGL14.EGL_WINDOW_BIT,EGL14.EGL_RENDERABLE_TYPE,EGL14.EGL_OPENGL_ES2_BIT,EGL_RECORDABLE_ANDROID,1,EGL14.EGL_NONE};
            EGLConfig[] configs = new EGLConfig[1]; int[] count = new int[1];
            if (!EGL14.eglChooseConfig(display, attrs, 0, configs, 0, 1, count, 0) || count[0] == 0) throw new IllegalStateException("EGL config unavailable");
            int[] contextAttrs = {EGL14.EGL_CONTEXT_CLIENT_VERSION,2,EGL14.EGL_NONE};
            context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, contextAttrs, 0);
            int[] surfaceAttrs = {EGL14.EGL_NONE};
            eglSurface = EGL14.eglCreateWindowSurface(display, configs[0], encoderSurface, surfaceAttrs, 0);
            if (context == EGL14.EGL_NO_CONTEXT || eglSurface == EGL14.EGL_NO_SURFACE || !EGL14.eglMakeCurrent(display, eglSurface, eglSurface, context)) throw new IllegalStateException("Unable to bind EGL encoder surface");
            int[] ids = new int[1]; GLES20.glGenTextures(1, ids, 0); textureId = ids[0];
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_MIN_FILTER,GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_MAG_FILTER,GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_WRAP_S,GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_WRAP_T,GLES20.GL_CLAMP_TO_EDGE);
            surfaceTexture = new SurfaceTexture(textureId);
            surfaceTexture.setDefaultBufferSize(size, size);
            sourceSurface = new Surface(surfaceTexture);
            telegramRenderer = new RoundVideoOverlayRenderer(appContext, size, new Size(size, size), size, true);
        }
        void draw(Bitmap square, long presentationTimeNs, boolean watermark) {
            try {
                Canvas canvas = sourceSurface.lockCanvas(null);
                canvas.drawColor(Color.BLACK);
                canvas.drawBitmap(square, null, new Rect(0, 0, outputSize, outputSize), FILTER);
                sourceSurface.unlockCanvasAndPost(canvas);
            } catch (Exception e) { throw new IllegalStateException("Unable to submit frame to Telegram GL renderer", e); }
            surfaceTexture.updateTexImage();
            surfaceTexture.getTransformMatrix(textureMatrix);
            GLES20.glViewport(0, 0, outputSize, outputSize);
            telegramRenderer.render(textureId, textureMatrix, presentationTimeNs, outputSize, outputSize, watermark);
            EGLExt.eglPresentationTimeANDROID(display, eglSurface, presentationTimeNs);
            if (!EGL14.eglSwapBuffers(display, eglSurface)) throw new IllegalStateException("EGL swap failed");
        }
        void release() {
            telegramRenderer.release();
            sourceSurface.release();
            surfaceTexture.release();
            EGL14.eglMakeCurrent(display,eglSurface,eglSurface,context);
            GLES20.glDeleteTextures(1,new int[]{textureId},0);
            EGL14.eglMakeCurrent(display,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_CONTEXT);
            EGL14.eglDestroySurface(display,eglSurface); EGL14.eglDestroyContext(display,context); EGL14.eglReleaseThread();
        }
    }

    private static Bitmap renderSourceSquare(Bitmap source, int size, float zoom, float panX, float panY, boolean mirror) {
        Bitmap square = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(square);
        canvas.drawColor(Color.BLACK);
        drawCenterCrop(canvas, source, size, size, FILTER, zoom, panX, panY, mirror);
        return square;
    }

    private static final class Overlay {
        final Bitmap wordmark; final LottieDrawable plane;
        private int[] previousBackground;
        private long lastFrameNs;
        Overlay(Bitmap wordmark,LottieDrawable plane){this.wordmark=wordmark;this.plane=plane;}
        void resetTemporal() { previousBackground = null; lastFrameNs = 0; }
        void temporalSmooth(Bitmap current, int frame) {
            int w=current.getWidth(),h=current.getHeight();
            int[] pixels=new int[w*h]; current.getPixels(pixels,0,w,0,0,w,h);
            long timeNs=frame*1_000_000_000L/FPS;
            long delta=timeNs-lastFrameNs;
            if(previousBackground!=null && delta>0 && delta<=100_000_000L) {
                double base=Math.exp(-delta/280_000_000.0);
                for(int i=0;i<pixels.length;i++) {
                    int a=pixels[i],b=previousBackground[i];
                    double difference=(Math.abs(((a>>16)&255)-((b>>16)&255))
                            +Math.abs(((a>>8)&255)-((b>>8)&255))
                            +Math.abs((a&255)-(b&255)))/(3.0*255.0);
                    double t=Math.max(0,Math.min(1,(difference-.035)/(.18-.035)));
                    double motion=t*t*(3-2*t);
                    double weight=base*(1-.35*motion);
                    int r=(int)Math.round(((a>>16)&255)*(1-weight)+((b>>16)&255)*weight);
                    int g=(int)Math.round(((a>>8)&255)*(1-weight)+((b>>8)&255)*weight);
                    int bl=(int)Math.round((a&255)*(1-weight)+(b&255)*weight);
                    pixels[i]=0xff000000|(r<<16)|(g<<8)|bl;
                }
                current.setPixels(pixels,0,w,0,0,w,h);
            }
            previousBackground=pixels;
            lastFrameNs=timeNs;
        }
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
