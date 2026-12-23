package app.circlestudio.creator;

import android.content.Context;
import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.os.SystemClock;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;

/**
 * Re-encodes any source audio to Telegram's round-video track: AAC-LC, 48 kHz, mono.
 * Telegram always writes an audio track, so silence is encoded when there is no source audio.
 */
final class RoundAudioTranscoder {
    private static final String AUDIO_MIME_TYPE = "audio/mp4a-latm";
    private static final int SAMPLE_RATE = 48_000;
    private static final int FRAMES_PER_INPUT = 1024;
    private static final long CODEC_TIMEOUT_US = 10_000;
    private static final long STALL_TIMEOUT_MS = 20_000;

    static final class Sample {
        final ByteBuffer data;
        final MediaCodec.BufferInfo info;
        Sample(ByteBuffer data, MediaCodec.BufferInfo info) { this.data = data; this.info = info; }
    }

    static final class Result {
        final MediaFormat format;
        final List<Sample> samples;
        final boolean hasSourceAudio;
        Result(MediaFormat format, List<Sample> samples, boolean hasSourceAudio) {
            this.format = format; this.samples = samples; this.hasSourceAudio = hasSourceAudio;
        }
    }

    private RoundAudioTranscoder() {}

    static Result transcode(Context context, Uri input, long startUs, long endUs, boolean keepAudio,
                            int bitrate, BooleanSupplier cancelled) throws Exception {
        PcmSink pcm = new PcmSink((int) ((endUs - startUs) * SAMPLE_RATE / 1_000_000L));
        boolean decoded = keepAudio && decode(context, input, startUs, endUs, pcm, cancelled);
        return encode(pcm.output, bitrate, decoded, cancelled);
    }

    private static boolean decode(Context context, Uri input, long startUs, long endUs, PcmSink pcm,
                                  BooleanSupplier cancelled) throws Exception {
        MediaExtractor extractor = new MediaExtractor();
        MediaCodec decoder = null;
        try {
            extractor.setDataSource(context, input, null);
            int track = RoundVideoExporter.findTrack(extractor, "audio/");
            if (track < 0) return false;
            extractor.selectTrack(track);
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            MediaFormat format = extractor.getTrackFormat(track);
            pcm.setFormat(format);
            decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME));
            decoder.configure(format, null, null, 0);
            decoder.start();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inputDone = false;
            long lastProgressMs = SystemClock.elapsedRealtime();
            while (true) {
                checkRunning(cancelled, lastProgressMs);
                if (!inputDone) {
                    int index = decoder.dequeueInputBuffer(0);
                    if (index >= 0) {
                        long timeUs = extractor.getSampleTime();
                        ByteBuffer buffer = decoder.getInputBuffer(index);
                        int bytes = timeUs < 0 || timeUs >= endUs || buffer == null
                                ? -1 : extractor.readSampleData(buffer, 0);
                        if (bytes < 0) {
                            decoder.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            decoder.queueInputBuffer(index, 0, bytes, timeUs, 0);
                            extractor.advance();
                        }
                        lastProgressMs = SystemClock.elapsedRealtime();
                    }
                }
                int index = decoder.dequeueOutputBuffer(info, CODEC_TIMEOUT_US);
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    pcm.setFormat(decoder.getOutputFormat());
                } else if (index >= 0) {
                    ByteBuffer data = decoder.getOutputBuffer(index);
                    if (data != null && info.size > 0) {
                        data.limit(info.offset + info.size).position(info.offset);
                        pcm.write(data, info.presentationTimeUs - startUs);
                    }
                    decoder.releaseOutputBuffer(index, false);
                    lastProgressMs = SystemClock.elapsedRealtime();
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
                }
            }
            return pcm.hasAudio;
        } finally {
            RoundVideoExporter.releaseCodec(decoder);
            extractor.release();
        }
    }

    private static Result encode(short[] pcm, int bitrate, boolean decoded, BooleanSupplier cancelled) throws Exception {
        MediaFormat format = MediaFormat.createAudioFormat(AUDIO_MIME_TYPE, SAMPLE_RATE, 1);
        format.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
        format.setInteger(MediaFormat.KEY_BIT_RATE, bitrate);
        format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 2048 * 10);
        MediaCodec encoder = MediaCodec.createEncoderByType(AUDIO_MIME_TYPE);
        try {
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            encoder.start();
            ArrayList<Sample> samples = new ArrayList<>();
            MediaFormat outputFormat = null;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            int position = 0;
            boolean inputDone = false;
            long lastProgressMs = SystemClock.elapsedRealtime();
            while (true) {
                checkRunning(cancelled, lastProgressMs);
                if (!inputDone) {
                    int index = encoder.dequeueInputBuffer(0);
                    ByteBuffer buffer = index < 0 ? null : encoder.getInputBuffer(index);
                    if (buffer != null) {
                        int count = Math.min(FRAMES_PER_INPUT, pcm.length - position);
                        buffer.clear();
                        buffer.order(ByteOrder.nativeOrder()).asShortBuffer().put(pcm, position, count);
                        long timeUs = position * 1_000_000L / SAMPLE_RATE;
                        position += count;
                        inputDone = position >= pcm.length;
                        encoder.queueInputBuffer(index, 0, count * 2, timeUs,
                                inputDone ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                        lastProgressMs = SystemClock.elapsedRealtime();
                    }
                }
                int index = encoder.dequeueOutputBuffer(info, CODEC_TIMEOUT_US);
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    outputFormat = encoder.getOutputFormat();
                } else if (index >= 0) {
                    ByteBuffer data = encoder.getOutputBuffer(index);
                    if (data != null && info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        ByteBuffer copy = ByteBuffer.allocate(info.size);
                        data.limit(info.offset + info.size).position(info.offset);
                        copy.put(data).flip();
                        MediaCodec.BufferInfo copyInfo = new MediaCodec.BufferInfo();
                        // One AAC frame is 1024 samples; some encoders jitter or repeat the reported time.
                        copyInfo.set(0, info.size, samples.size() * 1024L * 1_000_000L / SAMPLE_RATE, info.flags);
                        samples.add(new Sample(copy, copyInfo));
                    }
                    encoder.releaseOutputBuffer(index, false);
                    lastProgressMs = SystemClock.elapsedRealtime();
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
                }
            }
            if (outputFormat == null || samples.isEmpty()) throw new IOException("AAC-кодек не вернул звук");
            return new Result(outputFormat, samples, decoded);
        } finally {
            RoundVideoExporter.releaseCodec(encoder);
        }
    }

    private static void checkRunning(BooleanSupplier cancelled, long lastProgressMs) throws IOException {
        if (cancelled.getAsBoolean()) throw new CancellationException("Создание отменено");
        if (SystemClock.elapsedRealtime() - lastProgressMs > STALL_TIMEOUT_MS) throw new IOException("Аудиокодек перестал отвечать");
    }

    /** Places decoded PCM on the clip timeline as 48 kHz mono, cubic interpolated. */
    private static final class PcmSink {
        final short[] output;
        boolean hasAudio;
        private int rate = SAMPLE_RATE, channels = 1, encoding = AudioFormat.ENCODING_PCM_16BIT;
        private final float[] history = new float[4];
        private long inputIndex;
        private long outputIndex;
        private double originFrames;
        private boolean started;

        PcmSink(int length) { output = new short[Math.max(1, length)]; }

        void setFormat(MediaFormat format) {
            int newRate = RoundVideoExporter.getInteger(format, MediaFormat.KEY_SAMPLE_RATE, rate);
            if (newRate != rate) started = false;
            rate = newRate;
            channels = Math.max(1, RoundVideoExporter.getInteger(format, MediaFormat.KEY_CHANNEL_COUNT, channels));
            encoding = RoundVideoExporter.getInteger(format, MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT);
        }

        void write(ByteBuffer data, long timeUs) throws IOException {
            data.order(ByteOrder.nativeOrder());
            double expectedUs = started ? originFrames / SAMPLE_RATE * 1e6 + inputIndex * 1e6 / rate : 0;
            // Re-anchor on the first buffer and on real gaps in the source timeline.
            if (!started || Math.abs(expectedUs - timeUs) > 100_000) {
                originFrames = timeUs * (SAMPLE_RATE / 1e6);
                inputIndex = 0;
                outputIndex = Math.max(0, (long) Math.ceil(originFrames));
                java.util.Arrays.fill(history, 0f);
                started = true;
            }
            int bytes = encoding == AudioFormat.ENCODING_PCM_FLOAT ? 4 : 2;
            if (encoding != AudioFormat.ENCODING_PCM_FLOAT && encoding != AudioFormat.ENCODING_PCM_16BIT) {
                throw new IOException("Неподдерживаемый формат PCM: " + encoding);
            }
            double ratio = SAMPLE_RATE / (double) rate;
            while (data.remaining() >= bytes * channels) {
                float sum = 0;
                for (int c = 0; c < channels; c++) sum += bytes == 4 ? data.getFloat() * 32768f : data.getShort();
                history[0] = history[1]; history[1] = history[2]; history[2] = history[3];
                history[3] = sum / channels;
                inputIndex++;
                // history[1] and history[2] are input frames inputIndex-3 and inputIndex-2.
                double left = originFrames + (inputIndex - 3) * ratio, right = left + ratio;
                while (outputIndex < output.length && outputIndex < right) {
                    float t = (float) Math.max(0, (outputIndex - left) / ratio);
                    float a = history[0], b = history[1], c = history[2], d = history[3];
                    float value = b + 0.5f * t * (c - a + t * (2 * a - 5 * b + 4 * c - d + t * (3 * (b - c) + d - a)));
                    output[(int) outputIndex++] = (short) Math.max(-32768, Math.min(32767, Math.round(value)));
                    hasAudio = true;
                }
            }
        }
    }
}
