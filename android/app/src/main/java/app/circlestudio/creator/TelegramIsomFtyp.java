/*
 * Telegram Android's MP4Builder creates the ftyp box with FileTypeBox("isom", 512,
 * ["isom", "iso2", "avc1", "mp41"]). This adapter uses the same isoparser box class
 * and relocates chunk offsets if MediaMuxer emitted a differently-sized ftyp atom.
 * Upstream MP4Builder: Telegram-Android commit 4a0740dc2a41e53bbb563eee9dafdcf3999bb8d7 (GPL-2.0).
 */
package app.circlestudio.creator;

import com.coremedia.iso.boxes.FileTypeBox;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.channels.WritableByteChannel;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.LinkedList;

final class TelegramIsomFtyp {
    private static final String FTYP = "ftyp";
    private static final String MOOV = "moov";
    private static final String STCO = "stco";
    private static final String CO64 = "co64";
    private static final long UINT32_MAX = 0xffff_ffffL;

    private TelegramIsomFtyp() {}

    static void rewrite(File mp4) throws Exception {
        byte[] expected = telegramFileTypeBox();
        if (expected.length != 32) throw new IOException("Telegram MP4Builder ftyp box unexpectedly has " + expected.length + " bytes");
        File temp = new File(mp4.getParentFile(), mp4.getName() + ".telegram-isom.tmp");
        try {
            long oldSize;
            try (RandomAccessFile input = new RandomAccessFile(mp4, "r")) {
                oldSize = readBoxSize(input, 0, input.length());
                byte[] type = new byte[4]; input.seek(oldSize == 1 ? 4 : 4); input.readFully(type);
                if (!FTYP.equals(new String(type, java.nio.charset.StandardCharsets.US_ASCII))) {
                    throw new IOException("MediaMuxer output does not start with an ftyp atom");
                }
                if (oldSize < 8 || oldSize > input.length()) throw new IOException("Invalid original ftyp size: " + oldSize);
                try (FileOutputStream output = new FileOutputStream(temp)) {
                    output.write(expected);
                    input.seek(oldSize);
                    byte[] buffer = new byte[1024 * 1024];
                    int count;
                    while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
                    output.flush();
                    output.getFD().sync();
                }
            }
            long delta = expected.length - oldSize;
            patchChunkOffsets(temp, delta);
            try {
                Files.move(temp.toPath(), mp4.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException ignored) {
                Files.move(temp.toPath(), mp4.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            if (temp.exists()) temp.delete();
        }
    }

    /** Exact FileTypeBox construction used by Telegram MP4Builder.createFileTypeBox(false). */
    private static byte[] telegramFileTypeBox() throws IOException {
        LinkedList<String> compatibleBrands = new LinkedList<>();
        compatibleBrands.add("isom");
        compatibleBrands.add("iso2");
        compatibleBrands.add("avc1");
        compatibleBrands.add("mp41");
        FileTypeBox box = new FileTypeBox("isom", 512, compatibleBrands);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(32);
        WritableByteChannel channel = Channels.newChannel(bytes);
        box.getBox(channel);
        channel.close();
        return bytes.toByteArray();
    }

    private static long readBoxSize(RandomAccessFile file, long offset, long limit) throws IOException {
        if (offset + 8 > limit) throw new IOException("Truncated MP4 atom");
        file.seek(offset);
        long size = Integer.toUnsignedLong(file.readInt());
        file.skipBytes(4);
        if (size == 1) {
            if (offset + 16 > limit) throw new IOException("Truncated large MP4 atom");
            size = file.readLong();
        } else if (size == 0) {
            size = limit - offset;
        }
        if (size < 8 || offset + size > limit) throw new IOException("Invalid MP4 atom size " + size);
        return size;
    }

    private static void patchChunkOffsets(File file, long delta) throws IOException {
        if (delta == 0) return;
        try (RandomAccessFile mp4 = new RandomAccessFile(file, "rw")) {
            long position = 0;
            boolean foundMovie = false;
            while (position < mp4.length()) {
                long size = readBoxSize(mp4, position, mp4.length());
                byte[] type = new byte[4]; mp4.seek(position + 4); mp4.readFully(type);
                if (MOOV.equals(new String(type, java.nio.charset.StandardCharsets.US_ASCII))) {
                    patchChildren(mp4, position + 8, position + size, delta, 0);
                    foundMovie = true;
                }
                position += size;
            }
            if (!foundMovie) throw new IOException("MP4 has no moov atom to relocate chunk offsets");
            mp4.getFD().sync();
        }
    }

    private static void patchChildren(RandomAccessFile mp4, long start, long end, long delta, int depth) throws IOException {
        if (depth > 16) throw new IOException("MP4 atom nesting is too deep");
        long position = start;
        while (position + 8 <= end) {
            long size = readBoxSize(mp4, position, end);
            byte[] typeBytes = new byte[4]; mp4.seek(position + 4); mp4.readFully(typeBytes);
            String type = new String(typeBytes, java.nio.charset.StandardCharsets.US_ASCII);
            int header = size >= 16 && mp4LargeSize(mp4, position) ? 16 : 8;
            long payload = position + header;
            long boxEnd = position + size;
            if (STCO.equals(type) || CO64.equals(type)) {
                patchOffsetTable(mp4, payload, boxEnd, delta, CO64.equals(type));
            } else if (isContainer(type)) {
                if ("meta".equals(type)) payload += 4; // FullBox version/flags before child atoms.
                patchChildren(mp4, payload, boxEnd, delta, depth + 1);
            }
            position = boxEnd;
        }
        if (position != end) throw new IOException("Malformed child atom list in MP4");
    }

    private static boolean mp4LargeSize(RandomAccessFile mp4, long position) throws IOException {
        mp4.seek(position); return mp4.readInt() == 1;
    }

    private static boolean isContainer(String type) {
        return "moov".equals(type) || "trak".equals(type) || "mdia".equals(type)
                || "minf".equals(type) || "stbl".equals(type) || "edts".equals(type)
                || "dinf".equals(type) || "udta".equals(type) || "mvex".equals(type)
                || "moof".equals(type) || "traf".equals(type) || "mfra".equals(type)
                || "sinf".equals(type) || "schi".equals(type) || "tref".equals(type)
                || "meta".equals(type);
    }

    private static void patchOffsetTable(RandomAccessFile mp4, long payload, long boxEnd, long delta, boolean wide) throws IOException {
        if (payload + 8 > boxEnd) throw new IOException("Truncated chunk-offset table");
        mp4.seek(payload + 4);
        long count = Integer.toUnsignedLong(mp4.readInt());
        int width = wide ? 8 : 4;
        if (count > (boxEnd - payload - 8) / width) throw new IOException("Invalid chunk-offset count");
        for (long i = 0; i < count; i++) {
            long at = payload + 8 + i * width;
            mp4.seek(at);
            if (wide) {
                long value = mp4.readLong();
                mp4.seek(at); mp4.writeLong(Math.addExact(value, delta));
            } else {
                long value = Integer.toUnsignedLong(mp4.readInt());
                long adjusted = Math.addExact(value, delta);
                if (adjusted < 0 || adjusted > UINT32_MAX) throw new IOException("stco offset overflow");
                mp4.seek(at); mp4.writeInt((int) adjusted);
            }
        }
    }
}
