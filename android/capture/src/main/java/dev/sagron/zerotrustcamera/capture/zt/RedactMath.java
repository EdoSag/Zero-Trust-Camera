package dev.sagron.zerotrustcamera.capture.zt;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The plain arithmetic behind finding faces and number plates to blur (see Redact.kt), kept free
 * of Android so the JVM tests can pin it. Boxes are float[4] {left, top, right, bottom}.
 */
public final class RedactMath {
    private RedactMath() {}

    /** The BlazeFace short-range model's input side, in pixels. */
    public static final int FACE_INPUT = 128;

    /**
     * The 896 anchor centres of the BlazeFace short-range model, as x, y pairs in 0 to 1 units of
     * its input: a 16 by 16 grid with 2 anchors per cell (stride 8), then an 8 by 8 grid with 6
     * per cell (strides 16, 16 and 16 share it).
     */
    public static float[] faceAnchors() {
        float[] out = new float[896 * 2];
        int i = 0;
        int[][] layers = {{8, 2}, {16, 6}};
        for (int[] layer : layers) {
            int grid = FACE_INPUT / layer[0];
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
     * Face boxes from the model's raw outputs: [regressors] holds 16 values per anchor (box centre
     * and size first), [scores] one logit per anchor. Boxes are in 0 to 1 units of the model's
     * input, kept when their score is at least [minScore], overlaps removed.
     */
    public static List<float[]> decodeFaces(float[] regressors, float[] scores, float[] anchors, float minScore) {
        List<float[]> boxes = new ArrayList<>();
        List<Float> kept = new ArrayList<>();
        int n = scores.length;
        for (int i = 0; i < n; i++) {
            float logit = Math.max(-100f, Math.min(100f, scores[i]));
            float score = (float) (1.0 / (1.0 + Math.exp(-logit)));
            if (score < minScore) continue;
            float cx = regressors[i * 16] / FACE_INPUT + anchors[i * 2];
            float cy = regressors[i * 16 + 1] / FACE_INPUT + anchors[i * 2 + 1];
            float w = regressors[i * 16 + 2] / FACE_INPUT;
            float h = regressors[i * 16 + 3] / FACE_INPUT;
            if (w <= 0 || h <= 0) continue;
            boxes.add(new float[] {cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2});
            kept.add(score);
        }
        float[] s = new float[kept.size()];
        for (int i = 0; i < s.length; i++) s[i] = kept.get(i);
        return suppress(boxes, s, 0.3f);
    }

    /** Overlap of two boxes: shared area over joined area. */
    public static float iou(float[] a, float[] b) {
        float w = Math.min(a[2], b[2]) - Math.max(a[0], b[0]);
        float h = Math.min(a[3], b[3]) - Math.max(a[1], b[1]);
        if (w <= 0 || h <= 0) return 0f;
        float shared = w * h;
        float joined = (a[2] - a[0]) * (a[3] - a[1]) + (b[2] - b[0]) * (b[3] - b[1]) - shared;
        return joined <= 0 ? 0f : shared / joined;
    }

    /** Keeps the best-scoring box of each group overlapping more than [maxIou]. */
    public static List<float[]> suppress(List<float[]> boxes, float[] scores, float maxIou) {
        Integer[] order = new Integer[boxes.size()];
        for (int i = 0; i < order.length; i++) order[i] = i;
        Arrays.sort(order, (x, y) -> Float.compare(scores[y], scores[x]));
        List<float[]> out = new ArrayList<>();
        for (int i : order) {
            float[] box = boxes.get(i);
            boolean overlaps = false;
            for (float[] k : out) {
                if (iou(k, box) > maxIou) {
                    overlaps = true;
                    break;
                }
            }
            if (!overlaps) out.add(box);
        }
        return out;
    }

    /**
     * Joins boxes found by different passes (whole photo, tiles, Android's detector): boxes that
     * mostly cover the same face become one box around both. All in the same units.
     */
    public static List<float[]> merge(List<float[]> boxes) {
        List<float[]> out = new ArrayList<>();
        for (float[] b : boxes) {
            float[] cur = b.clone();
            boolean joined = true;
            while (joined) {
                joined = false;
                for (int i = 0; i < out.size(); i++) {
                    float[] k = out.get(i);
                    if (iou(k, cur) > 0.3f || inside(k, cur) || inside(cur, k)) {
                        cur = new float[] {
                            Math.min(k[0], cur[0]), Math.min(k[1], cur[1]),
                            Math.max(k[2], cur[2]), Math.max(k[3], cur[3]),
                        };
                        out.remove(i);
                        joined = true;
                        break;
                    }
                }
            }
            out.add(cur);
        }
        return out;
    }

    /** Whether most of [inner] lies within [outer]. */
    private static boolean inside(float[] outer, float[] inner) {
        float w = Math.min(outer[2], inner[2]) - Math.max(outer[0], inner[0]);
        float h = Math.min(outer[3], inner[3]) - Math.max(outer[1], inner[1]);
        if (w <= 0 || h <= 0) return false;
        float area = (inner[2] - inner[0]) * (inner[3] - inner[1]);
        return area > 0 && w * h / area > 0.8f;
    }

    /**
     * Grows a face box so the mosaic also covers hair, ears and chin, and clamps it to 0 to 1.
     */
    public static float[] padFace(float[] b) {
        float w = b[2] - b[0];
        float h = b[3] - b[1];
        return clamp(new float[] {b[0] - w * 0.2f, b[1] - h * 0.35f, b[2] + w * 0.2f, b[3] + h * 0.2f});
    }

    /** Grows a plate box a little, so the edges of the characters are covered too. */
    public static float[] padPlate(float[] b) {
        float w = b[2] - b[0];
        float h = b[3] - b[1];
        return clamp(new float[] {b[0] - w * 0.08f, b[1] - h * 0.3f, b[2] + w * 0.08f, b[3] + h * 0.3f});
    }

    private static float[] clamp(float[] b) {
        for (int i = 0; i < 4; i++) b[i] = Math.max(0f, Math.min(1f, b[i]));
        return b;
    }

    /**
     * Whether a line of text read in a photo looks like a number plate: 5 to 9 letters and digits
     * once spaces and dashes are taken out, at least 3 of them digits, mostly digits or with
     * a separator, and nothing else in it. "12-345-67", "123 45 678", "AB 123 CD" and "B MW 1234"
     * do; words, prices and long numbers don't.
     */
    public static boolean looksLikePlate(String text) {
        if (text == null) return false;
        String t = text.trim().toUpperCase(java.util.Locale.ROOT);
        if (t.isEmpty() || t.length() > 14) return false;
        boolean separator = false;
        int digits = 0;
        int letters = 0;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c >= '0' && c <= '9') digits++;
            else if (c >= 'A' && c <= 'Z') letters++;
            else if (c == ' ' || c == '-') separator = true;
            else return false;
        }
        int len = digits + letters;
        if (len < 5 || len > 9 || digits < 3) return false;
        // Plain numbers of 7 or 8 digits are Israeli plates; other plain runs (years, prices) are not.
        if (letters == 0 && !separator) return len == 7 || len == 8;
        return letters <= 4;
    }
}
