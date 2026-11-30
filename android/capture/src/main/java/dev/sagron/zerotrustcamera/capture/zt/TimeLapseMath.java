package dev.sagron.zerotrustcamera.capture.zt;

/** The arithmetic of the time-lapse (see TimeLapseActivity.kt), pinned by the JVM tests. */
public final class TimeLapseMath {
    private TimeLapseMath() {}

    /** Frames a second in the finished video. */
    public static final int FPS = 30;

    /** The choices for how often a frame is taken, in milliseconds. */
    public static final long[] INTERVALS_MS = {500, 1000, 2000, 5000};

    /** The interval after [current], going round. */
    public static long nextInterval(long current) {
        for (int i = 0; i < INTERVALS_MS.length; i++) {
            if (INTERVALS_MS[i] == current) return INTERVALS_MS[(i + 1) % INTERVALS_MS.length];
        }
        return INTERVALS_MS[1];
    }

    /** How many times faster than life the video plays. */
    public static long speedUp(long intervalMs) {
        return Math.max(1, Math.round(intervalMs * FPS / 1000.0));
    }

    /** When frame [index] shows in the video, in microseconds. */
    public static long presentationUs(long index) {
        return index * 1_000_000L / FPS;
    }

    /** How long a video of [frames] frames plays, in whole seconds (rounded down). */
    public static long videoSeconds(long frames) {
        return frames / FPS;
    }

    /** "m:ss" for [seconds]. */
    public static String clock(long seconds) {
        long s = Math.max(0, seconds);
        return (s / 60) + ":" + (s % 60 < 10 ? "0" : "") + (s % 60);
    }

    /**
     * The encoder size for an upright frame of [w] by [h]: no side longer than [maxLong], the
     * shape kept, both sides even (as H.264 needs). Returns {width, height}.
     */
    public static int[] encodeSize(int w, int h, int maxLong) {
        double scale = Math.min(1.0, maxLong / (double) Math.max(w, h));
        int ew = (int) Math.round(w * scale) & ~1;
        int eh = (int) Math.round(h * scale) & ~1;
        return new int[] {Math.max(2, ew), Math.max(2, eh)};
    }
}
