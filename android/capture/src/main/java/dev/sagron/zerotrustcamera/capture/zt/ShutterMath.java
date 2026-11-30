package dev.sagron.zerotrustcamera.capture.zt;

/**
 * The plain logic of the hands-free shutter (see HandsFreeShutter.kt), free of Android so the JVM
 * tests can pin it: reading MediaPipe's palm detector, deciding when a hand has been held up long
 * enough, and hearing a clap or a loud word.
 */
public final class ShutterMath {
    private ShutterMath() {}

    /** The palm detector's input side, in pixels. */
    public static final int PALM_INPUT = 192;
    private static final int PALM_VALUES = 18;

    /**
     * The palm detector's 2016 anchor centres, x, y pairs in 0 to 1 of its input: a 24 by 24 grid
     * with 2 per cell (stride 8), then a 12 by 12 grid with 6 per cell (strides 16, 16, 16).
     */
    public static float[] palmAnchors() {
        float[] out = new float[2016 * 2];
        int i = 0;
        int[][] layers = {{8, 2}, {16, 6}};
        for (int[] layer : layers) {
            int grid = PALM_INPUT / layer[0];
            for (int y = 0; y < grid; y++) {
                for (int x = 0; x < grid; x++) {
                    for (int a = 0; a < layer[1]; a++) {
                        out[i++] = (x + 0.5f) / grid;
                        out[i++] = (y + 0.5f) / grid;
                    }
                }
            }
        }
        return out;
    }

    /**
     * The best hand in the detector's raw output, as {score, cx, cy, size} in 0 to 1 of its input,
     * or null when none scores at least [minScore] or is smaller than [minSize].
     */
    public static float[] bestPalm(float[] regressors, float[] scores, float[] anchors, float minScore, float minSize) {
        float[] best = null;
        for (int i = 0; i < scores.length; i++) {
            float logit = Math.max(-100f, Math.min(100f, scores[i]));
            float score = (float) (1.0 / (1.0 + Math.exp(-logit)));
            if (score < minScore || (best != null && score <= best[0])) continue;
            float size = Math.max(regressors[i * PALM_VALUES + 2], regressors[i * PALM_VALUES + 3]) / PALM_INPUT;
            if (size < minSize) continue;
            best = new float[] {
                score,
                regressors[i * PALM_VALUES] / PALM_INPUT + anchors[i * 2],
                regressors[i * PALM_VALUES + 1] / PALM_INPUT + anchors[i * 2 + 1],
                size,
            };
        }
        return best;
    }

    /**
     * Fires once a hand has been seen without a break for [holdMs]. After that it waits for the
     * hand to go (at least one frame without it) and for [cooldownMs] to pass, so one raised hand
     * takes one photo however long it stays up.
     */
    public static final class Hold {
        private final long holdMs;
        private final long cooldownMs;
        private long seenSince = -1;
        private long firedAt = Long.MIN_VALUE / 2;
        private boolean latched = false;

        public Hold(long holdMs, long cooldownMs) {
            this.holdMs = holdMs;
            this.cooldownMs = cooldownMs;
        }

        /** Whether to take the photo now, given whether a hand is in this frame at [nowMs]. */
        public boolean feed(boolean seen, long nowMs) {
            if (!seen) {
                seenSince = -1;
                latched = false;
                return false;
            }
            if (latched || nowMs - firedAt < cooldownMs) return false;
            if (seenSince < 0) seenSince = nowMs;
            if (nowMs - seenSince < holdMs) return false;
            firedAt = nowMs;
            seenSince = -1;
            latched = true;
            return true;
        }

        public void reset() {
            seenSince = -1;
            latched = false;
        }
    }

    /** The loudest sample of a buffer, in dB below full scale (0 is the loudest, -90 silence). */
    public static float peakDb(short[] samples, int count) {
        int peak = 0;
        for (int i = 0; i < count; i++) peak = Math.max(peak, Math.abs((int) samples[i]));
        if (peak == 0) return -90f;
        return (float) Math.max(-90.0, 20 * Math.log10(peak / 32768.0));
    }

    /**
     * Hears a clap or a short loud word: a buffer at least [riseDb] louder than the room has been
     * lately and louder than [minDb] overall. The room's level follows quieter buffers quickly and
     * louder ones slowly, so steady noise (traffic, music) doesn't keep firing it. After a hit it
     * stays quiet for [cooldownMs].
     */
    public static final class Clap {
        private final float riseDb;
        private final float minDb;
        private final long cooldownMs;
        private float room = Float.NaN;
        private long firedAt = Long.MIN_VALUE / 2;

        public Clap(float riseDb, float minDb, long cooldownMs) {
            this.riseDb = riseDb;
            this.minDb = minDb;
            this.cooldownMs = cooldownMs;
        }

        public boolean feed(float db, long nowMs) {
            if (Float.isNaN(room)) {
                room = db;
                return false;
            }
            boolean hit = db >= minDb && db - room >= riseDb && nowMs - firedAt >= cooldownMs;
            room += (db - room) * (db < room ? 0.3f : 0.02f);
            if (hit) firedAt = nowMs;
            return hit;
        }
    }
}
