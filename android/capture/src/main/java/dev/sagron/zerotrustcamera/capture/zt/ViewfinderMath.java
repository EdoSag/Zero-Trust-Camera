package dev.sagron.zerotrustcamera.capture.zt;

/**
 * The arithmetic behind the viewfinder's histogram and focus peaking (see ViewfinderAids.kt),
 * kept free of Android so the JVM tests can pin it. Pixels are packed ARGB ints.
 */
public final class ViewfinderMath {
    private ViewfinderMath() {}

    /** Brightness of a pixel, 0 to 255, weighted the way eyes see it (Rec. 709). */
    public static int luma(int argb) {
        int r = (argb >> 16) & 0xff;
        int g = (argb >> 8) & 0xff;
        int b = argb & 0xff;
        return (54 * r + 183 * g + 19 * b) >> 8;
    }

    /** How many pixels fall in each of [bins] equal brightness steps, darkest first. */
    public static int[] histogram(int[] argb, int bins) {
        int[] out = new int[bins];
        for (int p : argb) out[luma(p) * bins / 256]++;
        return out;
    }

    /**
     * The histogram's bars as heights from 0 to 1. The tallest bar sets the scale, except a spike
     * in the first or last bar (a black sky or a blown window), which is capped at the full height
     * so it doesn't flatten everything else.
     */
    public static float[] bars(int[] histogram) {
        int n = histogram.length;
        float[] out = new float[n];
        int max = 0;
        for (int i = 1; i < n - 1; i++) max = Math.max(max, histogram[i]);
        if (max == 0) for (int v : histogram) max = Math.max(max, v);
        if (max == 0) return out;
        for (int i = 0; i < n; i++) out[i] = Math.min(1f, histogram[i] / (float) max);
        return out;
    }

    /**
     * Focus peaking: marks in [out] the pixels on a sharp edge, where the Sobel gradient of the
     * brightness (|gx| + |gy|, up to 2040) is at least [threshold]. Edge pixels of the frame are
     * never marked. Returns how many were marked.
     */
    public static int peaking(int[] argb, int w, int h, int threshold, boolean[] out) {
        int[] l = new int[w * h];
        for (int i = 0; i < l.length; i++) l[i] = luma(argb[i]);
        java.util.Arrays.fill(out, false);
        int marked = 0;
        for (int y = 1; y < h - 1; y++) {
            int row = y * w;
            for (int x = 1; x < w - 1; x++) {
                int i = row + x;
                int tl = l[i - w - 1], t = l[i - w], tr = l[i - w + 1];
                int ml = l[i - 1], mr = l[i + 1];
                int bl = l[i + w - 1], b = l[i + w], br = l[i + w + 1];
                int gx = (tr + 2 * mr + br) - (tl + 2 * ml + bl);
                int gy = (bl + 2 * b + br) - (tl + 2 * t + tr);
                if (Math.abs(gx) + Math.abs(gy) >= threshold) {
                    out[i] = true;
                    marked++;
                }
            }
        }
        return marked;
    }
}
