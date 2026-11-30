package dev.sagron.zerotrustcamera.capture.zt;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class RedactMathTest {
    @Test
    public void anchorsMatchTheModel() {
        float[] a = RedactMath.faceAnchors();
        assertEquals(896 * 2, a.length);
        // First cell of the 16 by 16 grid, twice; first cell of the 8 by 8 grid after 512.
        assertEquals(1f / 32, a[0], 1e-6);
        assertEquals(1f / 32, a[2], 1e-6);
        assertEquals(1f / 16, a[512 * 2], 1e-6);
        assertEquals(15f / 16, a[895 * 2], 1e-6);
    }

    @Test
    public void decodesOneConfidentFaceAndDropsTheRest() {
        float[] anchors = RedactMath.faceAnchors();
        float[] reg = new float[896 * 16];
        float[] cls = new float[896];
        Arrays.fill(cls, -10f);
        // Anchor 600 sits in the 8 by 8 grid; a 32-pixel face around it, and a near copy.
        for (int i : new int[] {600, 601}) {
            cls[i] = 5f;
            reg[i * 16 + 2] = 32f;
            reg[i * 16 + 3] = 32f;
        }
        cls[601] = 4f;
        List<float[]> faces = RedactMath.decodeFaces(reg, cls, anchors, 0.5f);
        assertEquals(1, faces.size());
        float[] f = faces.get(0);
        assertEquals(0.25f, f[2] - f[0], 1e-5);
        assertEquals(anchors[1200], (f[0] + f[2]) / 2, 1e-5);
    }

    @Test
    public void mergeJoinsOverlapsAndKeepsSeparateFaces() {
        List<float[]> merged = RedactMath.merge(Arrays.asList(
            new float[] {0.1f, 0.1f, 0.3f, 0.3f},
            new float[] {0.12f, 0.12f, 0.31f, 0.32f},
            new float[] {0.15f, 0.15f, 0.2f, 0.2f},
            new float[] {0.6f, 0.6f, 0.7f, 0.7f}));
        assertEquals(2, merged.size());
    }

    @Test
    public void paddingStaysInsideThePhoto() {
        float[] p = RedactMath.padFace(new float[] {0f, 0f, 0.2f, 0.2f});
        assertEquals(0f, p[0], 0f);
        assertEquals(0f, p[1], 0f);
        assertTrue(p[2] > 0.2f && p[3] > 0.2f);
    }

    @Test
    public void platesAndNotPlates() {
        for (String s : new String[] {"12-345-67", "123 45 678", "1234567", "AB 123 CD", "B MW 1234"}) {
            assertTrue(s, RedactMath.looksLikePlate(s));
        }
        for (String s : new String[] {"2026", "Hello", "054-123-4567", "28.11.2026", "12345", "$12.50", "STOP", ""}) {
            assertFalse(s, RedactMath.looksLikePlate(s));
        }
    }
}
