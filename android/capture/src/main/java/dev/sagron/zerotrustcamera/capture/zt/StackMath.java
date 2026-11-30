package dev.sagron.zerotrustcamera.capture.zt;

/**
 * Long exposure by stacking frames (see LongExposureActivity.kt), free of Android so the JVM tests
 * can pin it. Pixels are packed ARGB ints, all frames the same size.
 * - Blend: the average of every frame, so moving water or crowds turn smooth, as a long shutter does.
 * - Light trails: the brightest each pixel ever was, so car lights and stars draw lines.
 */
public final class StackMath {
    private StackMath() {}

    public static final int BLEND = 0;
    public static final int TRAILS = 1;

    /** Collects frames for one mode. */
    public static final class Stack {
        private final int mode;
        private final int size;
        private final int[] sum;
        private final int[] max;
        private int frames;

        public Stack(int mode, int pixels) {
            this.mode = mode;
            this.size = pixels;
            sum = mode == BLEND ? new int[pixels * 3] : null;
            max = mode == TRAILS ? new int[pixels] : null;
        }

        public int frames() {
            return frames;
        }

        /** Adds one frame of [size] pixels. Up to 8 million frames before the sums could overflow. */
        public void add(int[] argb) {
            if (argb.length != size) throw new IllegalArgumentException("frame size changed");
            if (mode == BLEND) {
                for (int i = 0, j = 0; i < size; i++, j += 3) {
                    int p = argb[i];
                    sum[j] += (p >> 16) & 0xff;
                    sum[j + 1] += (p >> 8) & 0xff;
                    sum[j + 2] += p & 0xff;
                }
            } else {
                for (int i = 0; i < size; i++) {
                    int p = argb[i];
                    int m = frames == 0 ? 0 : max[i];
                    int r = Math.max((m >> 16) & 0xff, (p >> 16) & 0xff);
                    int g = Math.max((m >> 8) & 0xff, (p >> 8) & 0xff);
                    int b = Math.max(m & 0xff, p & 0xff);
                    max[i] = (r << 16) | (g << 8) | b;
                }
            }
            frames++;
        }

        /** The stacked picture, opaque. Empty frames give black. */
        public int[] result() {
            int[] out = new int[size];
            if (frames == 0) {
                java.util.Arrays.fill(out, 0xff000000);
                return out;
            }
            if (mode == BLEND) {
                int half = frames / 2;
                for (int i = 0, j = 0; i < size; i++, j += 3) {
                    int r = (sum[j] + half) / frames;
                    int g = (sum[j + 1] + half) / frames;
                    int b = (sum[j + 2] + half) / frames;
                    out[i] = 0xff000000 | (r << 16) | (g << 8) | b;
                }
            } else {
                for (int i = 0; i < size; i++) out[i] = 0xff000000 | max[i];
            }
            return out;
        }
    }
}
