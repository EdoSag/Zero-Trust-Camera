package dev.sagron.zerotrustcamera.capture.zt;

import java.util.ArrayList;
import java.util.List;

/**
 * Slow motion (see SlowMotionActivity): which high-speed modes to offer, and how the recorded
 * clip is stretched. The camera films at 120 or 240 frames a second in real time; the clip's
 * timestamps are then spread out so it plays at 30 frames a second, 4 or 8 times slower.
 * Free of Android so the JVM tests can pin it.
 */
public final class SlowMotionMath {
    private SlowMotionMath() {}

    public static final int PLAYBACK_FPS = 30;
    public static final int MIN_FPS = 120;
    /** Bigger than Full HD isn't asked for: few phones film it fast, and files get huge. */
    public static final long MAX_PIXELS = 1920L * 1080L;

    /** A mode: [width]×[height] at [fps]. */
    public static final class Mode {
        public final int width;
        public final int height;
        public final int fps;

        public Mode(int width, int height, int fps) {
            this.width = width;
            this.height = height;
            this.fps = fps;
        }

        public int slowdown() {
            return SlowMotionMath.slowdown(fps);
        }

        @Override
        public String toString() {
            return width + "x" + height + "@" + fps;
        }
    }

    /**
     * From the camera's high-speed modes ([widths][i]×[heights][i] at fixed [fpsRates][i]), one per
     * frame rate of at least 120: the biggest size up to Full HD. Sorted from slowest to fastest.
     */
    public static List<Mode> choose(int[] widths, int[] heights, int[] fpsRates) {
        List<Mode> out = new ArrayList<>();
        for (int i = 0; i < fpsRates.length; i++) {
            int fps = fpsRates[i];
            long px = (long) widths[i] * heights[i];
            if (fps < MIN_FPS || px > MAX_PIXELS) continue;
            Mode best = null;
            int at = -1;
            for (int k = 0; k < out.size(); k++) {
                if (out.get(k).fps == fps) {
                    best = out.get(k);
                    at = k;
                }
            }
            if (best == null) {
                out.add(new Mode(widths[i], heights[i], fps));
            } else if (px > (long) best.width * best.height) {
                out.set(at, new Mode(widths[i], heights[i], fps));
            }
        }
        out.sort((a, b) -> Integer.compare(a.fps, b.fps));
        return out;
    }

    /** How many times slower a clip filmed at [fps] plays. */
    public static int slowdown(int fps) {
        return Math.max(1, Math.round(fps / (float) PLAYBACK_FPS));
    }

    /** Where a frame filmed at [us] (from the start) goes in the slowed clip. */
    public static long stretch(long us, long firstUs, int fps) {
        return (us - firstUs) * fps / PLAYBACK_FPS;
    }

    /** Bit rate for [mode]: about 0.1 bit a pixel a frame, between 10 and 80 Mbit/s. */
    public static int bitRate(Mode mode) {
        long rate = (long) (mode.width * (long) mode.height * mode.fps * 0.1);
        return (int) Math.max(10_000_000L, Math.min(80_000_000L, rate));
    }

    /** Next mode after [current] in [modes], round. */
    public static int next(int current, int count) {
        return count == 0 ? 0 : (current + 1) % count;
    }
}
