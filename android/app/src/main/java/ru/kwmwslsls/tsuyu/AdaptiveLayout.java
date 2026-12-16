package ru.kwmwslsls.tsuyu;

/** Pure layout calculations so breakpoint behavior can be unit-tested without Android. */
public final class AdaptiveLayout {
    private AdaptiveLayout() { }

    public static int columns(int availableDp, int minDp, int minimum, int maximum) {
        if (minDp <= 0) return Math.max(1, minimum);
        int columns = Math.max(1, availableDp / minDp);
        return Math.max(Math.min(minimum, maximum), Math.min(maximum, columns));
    }

    public static int contentPadding(int availableDp, int maxDp, int baseDp) {
        if (availableDp <= maxDp) return Math.max(0, baseDp);
        return Math.max(baseDp, (availableDp - maxDp) / 2);
    }

    public static boolean splitPlayer(int widthDp, int heightDp) {
        return widthDp >= 600 && widthDp > heightDp;
    }

    public static int videoHeight(int widthPx, int heightPx, float ratio, boolean portrait) {
        if (widthPx <= 0 || ratio <= 0) return 0;
        int measured = Math.round(widthPx / ratio);
        return portrait && heightPx > 0 ? Math.min(measured, Math.round(heightPx * 0.68f)) : measured;
    }
}
