package com.tsuyu.line;

public final class ImgProc {
    static boolean loaded;
    static {
        try {
            System.loadLibrary("c++_shared");
            loaded = true;
        } catch (Throwable ignored) {
            loaded = false;
        }
    }

    static native String[] table();
    static native String fbKey();
    static native String fbDb();
    static native String fbBucket();
    static native String fbProj();
    static native String buildId();
    static native byte[] themeKey();
    static native byte[] themeHmacKey();

    public static String getFbKey() {
        if (loaded) try { return fbKey(); } catch (Throwable ignored) {}
        return "AIzaSyBm0mIvHVznIeF2PoFk6dtdaiT5r877wyA";
    }

    public static String getFbDb() {
        if (loaded) try { return fbDb(); } catch (Throwable ignored) {}
        return "https://meow-874ce-default-rtdb.europe-west1.firebasedatabase.app";
    }

    public static String getFbBucket() {
        if (loaded) try { return fbBucket(); } catch (Throwable ignored) {}
        return "meow-874ce.firebasestorage.app";
    }

    public static String getFbProj() {
        if (loaded) try { return fbProj(); } catch (Throwable ignored) {}
        return "meow-874ce";
    }

    public static String getBuildId() {
        if (loaded) try { return buildId(); } catch (Throwable ignored) {}
        return "TSUYU_V161_DUROV_9F4B2A8C";
    }

    public static byte[] getThemeKey() {
        if (loaded) try { return themeKey(); } catch (Throwable ignored) {}
        return new byte[]{
            0x17, 0x17, (byte)0xE5, (byte)0x87, (byte)0xB8, (byte)0xE0, 0x77, 0x06,
            (byte)0xA7, 0x20, 0x59, (byte)0xBB, (byte)0xD5, 0x20, 0x52, (byte)0xF7,
            0x0A, 0x5F, (byte)0xDC, (byte)0xE9, (byte)0xF3, (byte)0xBC, 0x15, 0x6C,
            0x4D, 0x6B, 0x42, (byte)0xF0, 0x35, 0x76, 0x1F, 0x0C
        };
    }

    public static byte[] getThemeHmacKey() {
        if (loaded) try { return themeHmacKey(); } catch (Throwable ignored) {}
        return new byte[]{
            (byte)0xEC, (byte)0xAA, (byte)0xF1, (byte)0x82, 0x33, (byte)0xF0, 0x12, 0x22,
            (byte)0xE0, 0x7C, 0x48, 0x49, (byte)0xBF, 0x08, (byte)0xB3, (byte)0xBE,
            0x34, 0x5E, (byte)0x81, (byte)0x8A, (byte)0x82, 0x54, (byte)0xCC, (byte)0xAF,
            (byte)0xE2, 0x65, 0x33, 0x1A, 0x4C, (byte)0xB6, (byte)0xA8, 0x3F
        };
    }
}
