/*
 * Encoder settings, track layout and frame drawing ported from Telegram for Android
 * (https://github.com/DrKLO/Telegram, GPL-2.0-or-later): InstantCameraView.VideoRecorder (13.2.2),
 * RoundVideoTranscoder and RoundVideoMp4Writer (13.4.6). The camera and microphone are replaced by
 * MediaExtractor/MediaCodec decoders reading the selected file.
 */
package app.circlestudio.creator;

import android.content.Context;
import android.graphics.SurfaceTexture;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLExt;
import android.opengl.EGLSurface;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.view.Surface;

import org.telegram.messenger.video.MP4Builder;
import org.telegram.messenger.video.Mp4Movie;
import org.telegram.ui.Components.InstantCameraVideoEncoderOverlayHelper;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;

final class RoundVideoExporter {
    /** MessagesController defaults: roundVideoSize, roundVideoBitrate, roundAudioBitrate. */
    static final int ROUND_VIDEO_SIZE = 384;
    static final int ROUND_VIDEO_BITRATE = 1000 * 1024;
    static final int ROUND_AUDIO_BITRATE = 64 * 1024;
    /** SharedSettings.roundVideoVideoBitrate, used by Telegram 13.4 for 480x480. */
    private static final int ROUND_VIDEO_BITRATE_480 = 1_200_000;
    /** InstantCameraView.VideoRecorder constants. */
    private static final String VIDEO_MIME_TYPE = "video/avc";
    private static final int FRAME_RATE = 30;
    private static final int IFRAME_INTERVAL = 1;
    /** AudioBufferInfo.MAX_SAMPLES: Telegram writes audio in chunks of ten AAC frames. */
    private static final int AUDIO_CHUNK_SAMPLES = 10;

    private static final long CODEC_TIMEOUT_US = 10_000;
    private static final long FRAME_TIMEOUT_MS = 5_000;
    private static final long STALL_TIMEOUT_MS = 20_000;
    private static final long FRAME_PERIOD_US = 1_000_000L / FRAME_RATE;
    private static final long FRAME_TOLERANCE_US = 4_000;

    private RoundVideoExporter() {}

    static void export(Context context, Uri input, File output, int size, long startMs, long durationMs,
                       boolean keepAudio, float zoom, float panX, float panY, boolean mirror,
                       boolean watermark, BooleanSupplier cancelled, CircleComposer.Progress progress) throws Exception {
        TelegramResources.init(context);
        File parent = output.getParentFile();
        if (parent != null) parent.mkdirs();
        if (output.exists() && !output.delete()) throw new IOException("Не удалось заменить старый файл");
        boolean complete = false;
        MediaExtractor extractor = new MediaExtractor();
        MediaCodec decoder = null;
        MediaCodec encoder = null;
        Surface encoderSurface = null;
        FrameRenderer renderer = null;
        try {
            extractor.setDataSource(context, input, null);
            int track = findTrack(extractor, "video/");
            if (track < 0) throw new IOException("В файле нет видеодорожки");
            extractor.selectTrack(track);
            MediaFormat inputFormat = extractor.getTrackFormat(track);
            long startUs = firstFrameTimeUs(extractor, Math.max(0, startMs) * 1000L);
            long requestedEndUs = Math.max(0, startMs) * 1000L + Math.max(1, durationMs) * 1000L;
            long endUs = Math.min(requestedEndUs, startUs + 60_000_000L);
            if (endUs <= startUs) throw new IOException("В выбранном фрагменте нет кадров");
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);

            if (progress != null) progress.update(1, "Готовим звук…");
            RoundAudioTranscoder.Result audio = RoundAudioTranscoder.transcode(
                    context, input, startUs, endUs, keepAudio, ROUND_AUDIO_BITRATE, cancelled);

            encoder = createEncoder(size, size == 480 ? ROUND_VIDEO_BITRATE_480 : ROUND_VIDEO_BITRATE);
            encoderSurface = encoder.createInputSurface();
            encoder.start();

            int rotation = getInteger(inputFormat, MediaFormat.KEY_ROTATION, 0);
            renderer = new FrameRenderer(encoderSurface, size, displaySize(inputFormat), rotation,
                    zoom, panX, panY, mirror, watermark);
            if (Build.VERSION.SDK_INT >= 31) {
                int transfer = getInteger(inputFormat, MediaFormat.KEY_COLOR_TRANSFER, 0);
                if (transfer == MediaFormat.COLOR_TRANSFER_HLG || transfer == MediaFormat.COLOR_TRANSFER_ST2084) {
                    inputFormat.setInteger(MediaFormat.KEY_COLOR_TRANSFER_REQUEST, MediaFormat.COLOR_TRANSFER_SDR_VIDEO);
                }
            }
            decoder = MediaCodec.createDecoderByType(inputFormat.getString(MediaFormat.KEY_MIME));
            decoder.configure(inputFormat, renderer.getInputSurface(), null, 0);
            decoder.start();

            Writer writer = new Writer(output, size, audio);
            int frames = run(extractor, decoder, encoder, renderer, startUs, endUs, writer, cancelled, progress);
            if (frames == 0) throw new IOException("В выбранном фрагменте не удалось прочитать кадры");
            writer.finish();
            complete = true;
            if (progress != null) {
                progress.update(100, "Готово · звук " + (audio.hasSourceAudio ? "сохранён" : "не добавлен"));
            }
        } finally {
            releaseCodec(decoder);
            if (renderer != null) renderer.release();
            releaseCodec(encoder);
            if (encoderSurface != null) encoderSurface.release();
            extractor.release();
            if (!complete) output.delete();
        }
    }

    /**
     * InstantCameraView.VideoRecorder.prepareEncoder. Telegram leaves profile, level and colour to the
     * device, which gave Baseline@L2 / BT.601 limited in the reference file. Those are requested first
     * so other devices match it; an encoder that refuses gets exactly Telegram's own format.
     */
    private static MediaCodec createEncoder(int size, int bitrate) throws IOException {
        for (int attempt = 0; ; attempt++) {
            MediaFormat format = MediaFormat.createVideoFormat(VIDEO_MIME_TYPE, size, size);
            format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
            format.setInteger(MediaFormat.KEY_BIT_RATE, bitrate);
            format.setInteger(MediaFormat.KEY_FRAME_RATE, FRAME_RATE);
            format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, IFRAME_INTERVAL);
            if (attempt == 0) {
                format.setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AVCProfileBaseline);
                format.setInteger(MediaFormat.KEY_LEVEL, MediaCodecInfo.CodecProfileLevel.AVCLevel2);
                format.setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT601_NTSC);
                format.setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED);
                format.setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO);
            }
            MediaCodec codec = MediaCodec.createEncoderByType(VIDEO_MIME_TYPE);
            try {
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
                return codec;
            } catch (IllegalStateException | IllegalArgumentException e) {
                codec.release();
                if (attempt > 0) throw new IOException("Кодек H.264 не поддерживает " + size + "×" + size, e);
            }
        }
    }

    /** Decode, draw and encode loop, after RoundVideoTranscoder.run. */
    private static int run(MediaExtractor extractor, MediaCodec decoder, MediaCodec encoder,
                           FrameRenderer renderer, long startUs, long endUs, Writer writer,
                           BooleanSupplier cancelled, CircleComposer.Progress progress) throws Exception {
        MediaCodec.BufferInfo decoderInfo = new MediaCodec.BufferInfo();
        MediaCodec.BufferInfo encoderInfo = new MediaCodec.BufferInfo();
        boolean inputDone = false, decoderDone = false, encoderDone = false;
        long nextDueUs = 0;
        int frames = 0;
        long lastProgressMs = SystemClock.elapsedRealtime();
        while (!encoderDone) {
            if (cancelled.getAsBoolean()) throw new CancellationException("Создание отменено");
            boolean advanced = false;
            if (!inputDone) {
                int index = decoder.dequeueInputBuffer(0);
                if (index >= 0) {
                    long timeUs = extractor.getSampleTime();
                    boolean sync = (extractor.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0;
                    ByteBuffer buffer = decoder.getInputBuffer(index);
                    // Stop on a sync sample so frames reordered before it are still decoded.
                    int bytes = timeUs < 0 || timeUs >= endUs && sync || buffer == null
                            ? -1 : extractor.readSampleData(buffer, 0);
                    if (bytes < 0) {
                        decoder.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                        inputDone = true;
                    } else {
                        decoder.queueInputBuffer(index, 0, bytes, timeUs, 0);
                        extractor.advance();
                    }
                    advanced = true;
                }
            }
            if (!decoderDone) {
                int index = decoder.dequeueOutputBuffer(decoderInfo, CODEC_TIMEOUT_US);
                if (index >= 0) {
                    long timeUs = decoderInfo.presentationTimeUs - startUs;
                    boolean inRange = decoderInfo.size > 0 && timeUs >= 0 && timeUs < endUs - startUs;
                    // Source timing is kept (variable frame rate, like the camera) up to 30 fps.
                    boolean draw = inRange && timeUs + FRAME_TOLERANCE_US >= nextDueUs;
                    decoder.releaseOutputBuffer(index, draw);
                    if (draw) {
                        nextDueUs = Math.max(nextDueUs, timeUs - FRAME_PERIOD_US) + FRAME_PERIOD_US;
                        renderer.awaitFrame();
                        renderer.drawFrame(timeUs * 1000L);
                        frames++;
                        if (progress != null && frames % 5 == 0) {
                            progress.update((int) (2 + 96 * timeUs / (endUs - startUs)), "Кадр " + frames);
                        }
                    }
                    if ((decoderInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        encoder.signalEndOfInputStream();
                        decoderDone = true;
                    }
                    advanced = true;
                }
            }
            int index = encoder.dequeueOutputBuffer(encoderInfo, decoderDone ? CODEC_TIMEOUT_US : 0);
            while (index != MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    writer.setVideoFormat(encoder.getOutputFormat());
                } else if (index >= 0) {
                    ByteBuffer data = encoder.getOutputBuffer(index);
                    if (data != null && encoderInfo.size > 0
                            && (encoderInfo.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        writer.writeVideo(data, encoderInfo);
                    }
                    encoderDone = (encoderInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                    encoder.releaseOutputBuffer(index, false);
                    if (encoderDone) break;
                }
                advanced = true;
                index = encoder.dequeueOutputBuffer(encoderInfo, 0);
            }
            long nowMs = SystemClock.elapsedRealtime();
            if (advanced) lastProgressMs = nowMs;
            else if (nowMs - lastProgressMs > STALL_TIMEOUT_MS) throw new IOException("Кодек перестал отвечать");
        }
        return frames;
    }

    /** Presentation time of the first frame at or after the requested start. */
    private static long firstFrameTimeUs(MediaExtractor extractor, long startUs) throws IOException {
        extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
        long best = Long.MAX_VALUE;
        // Samples are in decode order; look a little further for reordered frames.
        for (int after = 0; after < 16 && extractor.getSampleTime() >= 0; extractor.advance()) {
            long timeUs = extractor.getSampleTime();
            if (timeUs >= startUs) {
                best = Math.min(best, timeUs);
                after++;
            }
        }
        if (best == Long.MAX_VALUE) throw new IOException("В выбранном фрагменте нет кадров");
        return best;
    }

    static int findTrack(MediaExtractor extractor, String prefix) {
        for (int i = 0; i < extractor.getTrackCount(); i++) {
            String mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
            if (mime != null && mime.startsWith(prefix)) return i;
        }
        return -1;
    }

    static int getInteger(MediaFormat format, String key, int fallback) {
        return format.containsKey(key) ? format.getInteger(key) : fallback;
    }

    /** Unrotated visible size. */
    private static int[] displaySize(MediaFormat format) {
        int width = format.getInteger(MediaFormat.KEY_WIDTH), height = format.getInteger(MediaFormat.KEY_HEIGHT);
        if (format.containsKey("crop-left") && format.containsKey("crop-right")
                && format.containsKey("crop-top") && format.containsKey("crop-bottom")) {
            width = format.getInteger("crop-right") - format.getInteger("crop-left") + 1;
            height = format.getInteger("crop-bottom") - format.getInteger("crop-top") + 1;
        }
        return new int[]{width, height};
    }

    static void releaseCodec(MediaCodec codec) {
        if (codec == null) return;
        try { codec.stop(); } catch (IllegalStateException ignored) {}
        codec.release();
    }

    /** Telegram's MP4Builder with the reference layout: audio is track 1, video is track 2. */
    private static final class Writer {
        private final MP4Builder builder;
        private final List<RoundAudioTranscoder.Sample> audio;
        private final int audioTrack;
        private final int size;
        private int videoTrack = -1;
        private int audioCursor;
        private ByteBuffer converted = ByteBuffer.allocateDirect(64 * 1024);

        Writer(File file, int size, RoundAudioTranscoder.Result audio) throws Exception {
            this.size = size;
            Mp4Movie movie = new Mp4Movie();
            movie.setCacheFile(file);
            movie.setRotation(0);
            movie.setSize(size, size);
            builder = new MP4Builder().createMovie(movie, false, false);
            builder.setAllowSyncFiles(false);
            this.audio = audio.samples;
            audioTrack = builder.addTrack(audio.format, true);
        }

        void setVideoFormat(MediaFormat format) throws IOException {
            if (videoTrack >= 0) return;
            ByteBuffer sps = format.getByteBuffer("csd-0");
            if (sps == null || format.getByteBuffer("csd-1") == null) throw new IOException("Кодек не вернул SPS/PPS");
            if (size == ROUND_VIDEO_SIZE && (sps.get(5) & 0xff) == 66) {
                // Telegram's reference declares Constrained Baseline, level 2.0 at 384x384. Encoders may
                // signal a higher level for the same stream; only these SPS header bytes differ.
                ByteBuffer patched = ByteBuffer.allocate(sps.limit());
                ByteBuffer original = sps.duplicate();
                original.position(0);
                patched.put(original).flip();
                patched.put(6, (byte) 0xc0);
                patched.put(7, (byte) 20);
                sps = patched;
                format.setByteBuffer("csd-0", patched);
                format.setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AVCProfileBaseline);
                format.setInteger(MediaFormat.KEY_LEVEL, MediaCodecInfo.CodecProfileLevel.AVCLevel2);
            }
            // Track falls back to High when the encoder does not report its profile.
            if (!format.containsKey(MediaFormat.KEY_PROFILE)) {
                int profile = sps.get(5) & 0xff;
                format.setInteger(MediaFormat.KEY_PROFILE, profile == 66
                        ? MediaCodecInfo.CodecProfileLevel.AVCProfileBaseline
                        : profile == 77 ? MediaCodecInfo.CodecProfileLevel.AVCProfileMain
                        : MediaCodecInfo.CodecProfileLevel.AVCProfileHigh);
            }
            videoTrack = builder.addTrack(format, false);
        }

        void writeVideo(ByteBuffer source, MediaCodec.BufferInfo info) throws Exception {
            if (videoTrack < 0) throw new IOException("Кодек не вернул формат видео");
            toLengthPrefixed(source, info);
            MediaCodec.BufferInfo sample = new MediaCodec.BufferInfo();
            sample.set(0, converted.remaining(), info.presentationTimeUs, info.flags);
            builder.writeSampleData(videoTrack, converted, sample, false);
            writeAudioThrough(info.presentationTimeUs);
        }

        void finish() throws Exception {
            writeAudioThrough(Long.MAX_VALUE);
            builder.finishMovie();
        }

        private void writeAudioThrough(long timeUs) throws Exception {
            while (audioCursor < audio.size()) {
                int end = Math.min(audio.size(), audioCursor + AUDIO_CHUNK_SAMPLES);
                if (audio.get(end - 1).info.presentationTimeUs > timeUs) return;
                for (; audioCursor < end; audioCursor++) {
                    RoundAudioTranscoder.Sample sample = audio.get(audioCursor);
                    builder.writeSampleData(audioTrack, sample.data, sample.info, false);
                }
            }
        }

        /** RoundVideoMp4Writer.normalizeVideoSample, also dropping SPS/PPS repeated before sync frames. */
        private void toLengthPrefixed(ByteBuffer source, MediaCodec.BufferInfo info) throws IOException {
            int end = info.offset + info.size;
            source.limit(end);
            if (converted.capacity() < info.size * 2) converted = ByteBuffer.allocateDirect(info.size * 2);
            converted.clear();
            int start = findStartCode(source, info.offset, end);
            if (start != info.offset) {
                source.position(info.offset);
                converted.put(source).flip();
                return;
            }
            while (start >= 0) {
                int nalStart = start + (source.get(start + 2) == 0 ? 4 : 3);
                int next = findStartCode(source, nalStart, end);
                int nalEnd = next < 0 ? end : next;
                if (nalEnd > nalStart) {
                    int type = source.get(nalStart) & 0x1f;
                    if (type != 7 && type != 8) {
                        converted.putInt(nalEnd - nalStart);
                        source.limit(nalEnd).position(nalStart);
                        converted.put(source);
                        source.limit(end);
                    }
                }
                start = next;
            }
            converted.flip();
            if (!converted.hasRemaining()) throw new IOException("Пустой кадр H.264");
        }

        private static int findStartCode(ByteBuffer buffer, int start, int end) {
            for (int i = start; i + 2 < end; i++) {
                if (buffer.get(i) != 0 || buffer.get(i + 1) != 0) continue;
                if (buffer.get(i + 2) == 1) return i;
                if (i + 3 < end && buffer.get(i + 2) == 0 && buffer.get(i + 3) == 1) return i;
            }
            return -1;
        }
    }

    /** EGL encoder surface plus InstantCameraView.VideoRecorder.handleVideoFrameAvailable drawing. */
    private static final class FrameRenderer {
        private static final int EGL_RECORDABLE_ANDROID = 0x3142;
        private static final String VERTEX_SHADER =
                "uniform mat4 uMVPMatrix;\n" +
                "uniform mat4 uSTMatrix;\n" +
                "attribute vec4 aPosition;\n" +
                "attribute vec4 aTextureCoord;\n" +
                "varying vec2 vTextureCoord;\n" +
                "void main() {\n" +
                "   gl_Position = uMVPMatrix * aPosition;\n" +
                "   vTextureCoord = (uSTMatrix * aTextureCoord).xy;\n" +
                "}\n";
        /** InstantCameraView.createFragmentShaderV2. */
        private static final String FRAGMENT_SHADER =
                "#extension GL_OES_EGL_image_external : require\n" +
                "precision highp float;\n" +
                "varying vec2 vTextureCoord;\n" +
                "uniform vec2 preview;\n" +
                "uniform float alpha;\n" +
                "uniform samplerExternalOES sTexture;\n" +
                "void main() {\n" +
                "   vec2 c_textureSize = preview;\n" +
                "   vec2 c_onePixel = (1.0 / c_textureSize);\n" +
                "   vec2 uv = vTextureCoord;\n" +
                "   vec2 pixel = uv * c_textureSize + 0.5;\n" +
                "   vec2 frac = fract(pixel);\n" +
                "   pixel = (floor(pixel) / c_textureSize) - vec2(c_onePixel);\n" +
                "   vec4 tl = texture2D(sTexture, pixel + vec2(0.0         , 0.0));\n" +
                "   vec4 tr = texture2D(sTexture, pixel + vec2(c_onePixel.x, 0.0));\n" +
                "   vec4 bl = texture2D(sTexture, pixel + vec2(0.0         , c_onePixel.y));\n" +
                "   vec4 br = texture2D(sTexture, pixel + vec2(c_onePixel.x, c_onePixel.y));\n" +
                "   vec4 x1 = mix(tl, tr, frac.x);\n" +
                "   vec4 x2 = mix(bl, br, frac.x);\n" +
                "   gl_FragColor = mix(x1, x2, frac.y) * alpha;\n" +
                "}\n";
        /**
         * Telegram's camera stream is already scaled close to the output size. A 1080p/4K file is not,
         * so it gets a box filter over each output pixel instead, which avoids shimmering edges.
         */
        private static final String DOWNSCALE_FRAGMENT_SHADER =
                "#extension GL_OES_EGL_image_external : require\n" +
                "precision highp float;\n" +
                "varying vec2 vTextureCoord;\n" +
                "uniform vec2 stepX;\n" +
                "uniform vec2 stepY;\n" +
                "uniform float alpha;\n" +
                "uniform samplerExternalOES sTexture;\n" +
                "void main() {\n" +
                "   vec4 sum = vec4(0.0);\n" +
                "   for (int y = 0; y < 4; y++) {\n" +
                "      for (int x = 0; x < 4; x++) {\n" +
                "         vec2 offset = (vec2(float(x), float(y)) - 1.5) * 0.25;\n" +
                "         sum += texture2D(sTexture, vTextureCoord + stepX * offset.x + stepY * offset.y);\n" +
                "      }\n" +
                "   }\n" +
                "   gl_FragColor = sum * 0.0625 * alpha;\n" +
                "}\n";

        private final int size;
        private final int[] inputSize;
        private final boolean downscale;
        private final float cropU, cropV;
        private final FloatBuffer vertexBuffer, textureBuffer;
        private final float[] identity = new float[16];
        private final float[] textureMatrix = new float[16];
        private final Object frameLock = new Object();
        private final HandlerThread listenerThread = new HandlerThread("RoundVideoFrames");
        private EGLDisplay display = EGL14.EGL_NO_DISPLAY;
        private EGLContext context = EGL14.EGL_NO_CONTEXT;
        private EGLSurface surface = EGL14.EGL_NO_SURFACE;
        private int program, textureId;
        private SurfaceTexture surfaceTexture;
        private Surface inputSurface;
        private InstantCameraVideoEncoderOverlayHelper overlayHelper;
        private boolean frameAvailable;

        FrameRenderer(Surface encoderSurface, int size, int[] inputSize, int rotation, float zoom,
                      float panX, float panY, boolean mirror, boolean watermark) {
            this.size = size;
            this.inputSize = inputSize;
            boolean swapped = rotation % 180 != 0;
            float width = inputSize[swapped ? 1 : 0], height = inputSize[swapped ? 0 : 1];
            float crop = Math.min(width, height) / clamp(zoom, 1f, 4f);
            downscale = crop > size * 2f;
            cropU = crop / width;
            cropV = crop / height;
            float centerU = 0.5f + clamp(panX, -1f, 1f) * (1f - cropU) / 2f;
            float centerV = 0.5f - clamp(panY, -1f, 1f) * (1f - cropV) / 2f;
            float tX = (mirror ? -cropU : cropU) / 2f, tY = cropV / 2f;
            vertexBuffer = buffer(-1f, -1f, 0f, 1f, -1f, 0f, -1f, 1f, 0f, 1f, 1f, 0f);
            textureBuffer = buffer(centerU - tX, centerV - tY, centerU + tX, centerV - tY,
                    centerU - tX, centerV + tY, centerU + tX, centerV + tY);
            android.opengl.Matrix.setIdentityM(identity, 0);
            listenerThread.start();
            try {
                initializeEgl(encoderSurface);
                GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA);
                overlayHelper = new InstantCameraVideoEncoderOverlayHelper(size, size);
                overlayHelper.setWatermarkEnabled(watermark);
                program = createProgram(downscale ? DOWNSCALE_FRAGMENT_SHADER : FRAGMENT_SHADER);
                int[] ids = new int[1];
                GLES20.glGenTextures(1, ids, 0);
                textureId = ids[0];
                GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId);
                GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
                GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
                GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
                GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
                surfaceTexture = new SurfaceTexture(textureId);
                surfaceTexture.setOnFrameAvailableListener(texture -> {
                    synchronized (frameLock) {
                        frameAvailable = true;
                        frameLock.notifyAll();
                    }
                }, new Handler(listenerThread.getLooper()));
                inputSurface = new Surface(surfaceTexture);
            } catch (RuntimeException e) {
                release();
                throw e;
            }
        }

        Surface getInputSurface() { return inputSurface; }

        void awaitFrame() throws Exception {
            synchronized (frameLock) {
                long deadline = SystemClock.elapsedRealtime() + FRAME_TIMEOUT_MS;
                while (!frameAvailable) {
                    long remaining = deadline - SystemClock.elapsedRealtime();
                    if (remaining <= 0) throw new IOException("Декодер не вернул кадр");
                    frameLock.wait(remaining);
                }
                frameAvailable = false;
            }
            surfaceTexture.updateTexImage();
            surfaceTexture.getTransformMatrix(textureMatrix);
        }

        void drawFrame(long presentationTimeNs) {
            overlayHelper.bind();
            GLES20.glUseProgram(program);
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            int position = GLES20.glGetAttribLocation(program, "aPosition");
            int coordinate = GLES20.glGetAttribLocation(program, "aTextureCoord");
            GLES20.glVertexAttribPointer(position, 3, GLES20.GL_FLOAT, false, 12, vertexBuffer);
            GLES20.glEnableVertexAttribArray(position);
            GLES20.glVertexAttribPointer(coordinate, 2, GLES20.GL_FLOAT, false, 8, textureBuffer);
            GLES20.glEnableVertexAttribArray(coordinate);
            GLES20.glUniformMatrix4fv(uniform("uMVPMatrix"), 1, false, identity, 0);
            GLES20.glUniformMatrix4fv(uniform("uSTMatrix"), 1, false, textureMatrix, 0);
            GLES20.glUniform1f(uniform("alpha"), 1f);
            if (downscale) {
                float u = cropU / size, v = cropV / size;
                GLES20.glUniform2f(uniform("stepX"), textureMatrix[0] * u, textureMatrix[1] * u);
                GLES20.glUniform2f(uniform("stepY"), textureMatrix[4] * v, textureMatrix[5] * v);
            } else {
                GLES20.glUniform2f(uniform("preview"), inputSize[0], inputSize[1]);
            }
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
            GLES20.glDisableVertexAttribArray(position);
            GLES20.glDisableVertexAttribArray(coordinate);
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, 0);
            GLES20.glUseProgram(0);
            overlayHelper.render();
            EGLExt.eglPresentationTimeANDROID(display, surface, presentationTimeNs);
            if (!EGL14.eglSwapBuffers(display, surface)) {
                throw new IllegalStateException("eglSwapBuffers failed: 0x" + Integer.toHexString(EGL14.eglGetError()));
            }
        }

        void release() {
            if (display != EGL14.EGL_NO_DISPLAY) {
                if (context != EGL14.EGL_NO_CONTEXT && surface != EGL14.EGL_NO_SURFACE) {
                    EGL14.eglMakeCurrent(display, surface, surface, context);
                    if (overlayHelper != null) overlayHelper.destroy();
                    if (program != 0) GLES20.glDeleteProgram(program);
                    if (textureId != 0) GLES20.glDeleteTextures(1, new int[]{textureId}, 0);
                }
                EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
                if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface);
                if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context);
                EGL14.eglReleaseThread();
                display = EGL14.EGL_NO_DISPLAY;
            }
            if (inputSurface != null) inputSurface.release();
            if (surfaceTexture != null) surfaceTexture.release();
            listenerThread.quitSafely();
        }

        private int uniform(String name) { return GLES20.glGetUniformLocation(program, name); }

        private void initializeEgl(Surface encoderSurface) {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
            int[] version = new int[2];
            if (display == EGL14.EGL_NO_DISPLAY || !EGL14.eglInitialize(display, version, 0, version, 1)) {
                throw new IllegalStateException("Unable to initialize EGL");
            }
            int[] attributes = {
                    EGL14.EGL_RED_SIZE, 8,
                    EGL14.EGL_GREEN_SIZE, 8,
                    EGL14.EGL_BLUE_SIZE, 8,
                    EGL14.EGL_ALPHA_SIZE, 8,
                    EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                    EGL_RECORDABLE_ANDROID, 1,
                    EGL14.EGL_NONE
            };
            EGLConfig[] configs = new EGLConfig[1];
            int[] count = new int[1];
            if (!EGL14.eglChooseConfig(display, attributes, 0, configs, 0, 1, count, 0) || count[0] == 0) {
                throw new IllegalStateException("Unable to find a suitable EGLConfig");
            }
            context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT,
                    new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE}, 0);
            surface = EGL14.eglCreateWindowSurface(display, configs[0], encoderSurface, new int[]{EGL14.EGL_NONE}, 0);
            if (context == EGL14.EGL_NO_CONTEXT || surface == EGL14.EGL_NO_SURFACE
                    || !EGL14.eglMakeCurrent(display, surface, surface, context)) {
                throw new IllegalStateException("eglMakeCurrent failed");
            }
        }

        private static int createProgram(String fragmentSource) {
            int vertex = loadShader(GLES20.GL_VERTEX_SHADER, VERTEX_SHADER);
            int fragment = loadShader(GLES20.GL_FRAGMENT_SHADER, fragmentSource);
            int program = GLES20.glCreateProgram();
            GLES20.glAttachShader(program, vertex);
            GLES20.glAttachShader(program, fragment);
            GLES20.glLinkProgram(program);
            GLES20.glDeleteShader(vertex);
            GLES20.glDeleteShader(fragment);
            int[] status = new int[1];
            GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, status, 0);
            if (status[0] == 0) throw new IllegalStateException("Link failed: " + GLES20.glGetProgramInfoLog(program));
            return program;
        }

        private static int loadShader(int type, String source) {
            int shader = GLES20.glCreateShader(type);
            GLES20.glShaderSource(shader, source);
            GLES20.glCompileShader(shader);
            int[] status = new int[1];
            GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0);
            if (status[0] == 0) throw new IllegalStateException("Compile failed: " + GLES20.glGetShaderInfoLog(shader));
            return shader;
        }

        private static FloatBuffer buffer(float... values) {
            FloatBuffer result = ByteBuffer.allocateDirect(values.length * 4)
                    .order(ByteOrder.nativeOrder()).asFloatBuffer();
            result.put(values).position(0);
            return result;
        }

        private static float clamp(float value, float min, float max) {
            return Math.max(min, Math.min(max, value));
        }
    }
}
