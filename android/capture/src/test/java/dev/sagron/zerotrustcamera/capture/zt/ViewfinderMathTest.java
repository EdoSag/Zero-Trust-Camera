package dev.sagron.zerotrustcamera.capture.zt;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ViewfinderMathTest {
    private static int grey(int v) {
        return 0xff000000 | (v << 16) | (v << 8) | v;
    }

    @Test
    public void lumaWeighsGreenMost() {
        assertEquals(0, ViewfinderMath.luma(grey(0)));
        assertEquals(255, ViewfinderMath.luma(grey(255)));
        assertTrue(ViewfinderMath.luma(0xff00ff00) > ViewfinderMath.luma(0xffff0000));
        assertTrue(ViewfinderMath.luma(0xffff0000) > ViewfinderMath.luma(0xff0000ff));
    }

    @Test
    public void histogramCountsEachStep() {
        int[] px = {grey(0), grey(10), grey(128), grey(255), grey(255)};
        int[] h = ViewfinderMath.histogram(px, 4);
        assertArrayEquals(new int[] {2, 0, 1, 2}, h);
    }

    @Test
    public void barsIgnoreSpikesAtTheEnds() {
        float[] b = ViewfinderMath.bars(new int[] {1000, 10, 20, 5, 1000});
        assertEquals(1f, b[0], 0f);
        assertEquals(0.5f, b[1], 1e-6f);
        assertEquals(1f, b[2], 0f);
        assertEquals(1f, b[4], 0f);
        assertArrayEquals(new float[3], ViewfinderMath.bars(new int[3]), 0f);
    }

    @Test
    public void peakingMarksOnlyTheSharpEdge() {
        int w = 8;
        int h = 6;
        int[] px = new int[w * h];
        // Left half black, right half white: one hard vertical edge.
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) px[y * w + x] = grey(x < 4 ? 0 : 255);
        boolean[] out = new boolean[w * h];
        int marked = ViewfinderMath.peaking(px, w, h, 400, out);
        assertEquals((h - 2) * 2, marked);
        for (int y = 1; y < h - 1; y++) {
            assertTrue(out[y * w + 3]);
            assertTrue(out[y * w + 4]);
            assertFalse(out[y * w + 1]);
            assertFalse(out[y * w + 6]);
        }
        // A soft ramp is not an edge.
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) px[y * w + x] = grey(x * 10);
        assertEquals(0, ViewfinderMath.peaking(px, w, h, 400, out));
    }
}
