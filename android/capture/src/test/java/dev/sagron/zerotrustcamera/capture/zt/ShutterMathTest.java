package dev.sagron.zerotrustcamera.capture.zt;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ShutterMathTest {
    @Test
    public void palmAnchorsCoverTheGrids() {
        float[] a = ShutterMath.palmAnchors();
        assertEquals(4032, a.length);
        assertEquals(0.5f / 24, a[0], 1e-6f);
        assertEquals(0.5f / 24, a[1], 1e-6f);
        // The first anchor of the 12 by 12 grid follows 24 * 24 * 2 of the first.
        assertEquals(0.5f / 12, a[1152 * 2], 1e-6f);
        assertEquals(11.5f / 12, a[a.length - 2], 1e-6f);
    }

    @Test
    public void bestPalmKeepsTheHighestBigEnoughHand() {
        float[] anchors = ShutterMath.palmAnchors();
        float[] reg = new float[2016 * 18];
        float[] scores = new float[2016];
        java.util.Arrays.fill(scores, -10f);
        assertNull(ShutterMath.bestPalm(reg, scores, anchors, 0.7f, 0.05f));
        // A strong but tiny hand at anchor 3, a good one at anchor 1500.
        scores[3] = 8f;
        reg[3 * 18 + 2] = 4f;
        reg[3 * 18 + 3] = 4f;
        scores[1500] = 3f;
        reg[1500 * 18] = 9.6f;
        reg[1500 * 18 + 2] = 48f;
        reg[1500 * 18 + 3] = 40f;
        float[] p = ShutterMath.bestPalm(reg, scores, anchors, 0.7f, 0.05f);
        assertNotNull(p);
        assertEquals(1f / (1f + (float) Math.exp(-3)), p[0], 1e-5f);
        assertEquals(anchors[3000] + 0.05f, p[1], 1e-5f);
        assertEquals(0.25f, p[3], 1e-6f);
    }

    @Test
    public void holdFiresOnceAfterTheHandStays() {
        ShutterMath.Hold hold = new ShutterMath.Hold(800, 4000);
        assertFalse(hold.feed(true, 0));
        assertFalse(hold.feed(true, 500));
        assertTrue(hold.feed(true, 800));
        // Still there: no second photo, during the cooldown or after it.
        assertFalse(hold.feed(true, 1200));
        assertFalse(hold.feed(true, 4700));
        assertFalse(hold.feed(true, 6500));
        assertFalse(hold.feed(true, 12250));
        // A break restarts the wait.
        assertFalse(hold.feed(false, 13000));
        assertFalse(hold.feed(true, 13100));
        assertFalse(hold.feed(true, 13800));
        assertTrue(hold.feed(true, 13900));
        // Gone and back within the cooldown: still no photo.
        assertFalse(hold.feed(false, 14000));
        assertFalse(hold.feed(true, 14100));
        assertFalse(hold.feed(true, 15000));
    }

    @Test
    public void peakDbOfFullScaleAndSilence() {
        assertEquals(-90f, ShutterMath.peakDb(new short[8], 8), 0f);
        assertEquals(0f, ShutterMath.peakDb(new short[] {0, -32768}, 2), 0.01f);
        assertEquals(-6.02f, ShutterMath.peakDb(new short[] {16384}, 1), 0.01f);
    }

    @Test
    public void clapStandsOutOfTheRoomButSteadyNoiseDoesNot() {
        ShutterMath.Clap clap = new ShutterMath.Clap(20f, -20f, 1500);
        long t = 0;
        for (int i = 0; i < 20; i++) assertFalse(clap.feed(-50f, t += 50));
        assertTrue(clap.feed(-8f, t += 50));
        // The tail of the same clap and anything during the cooldown.
        assertFalse(clap.feed(-10f, t += 50));
        for (int i = 0; i < 10; i++) assertFalse(clap.feed(-50f, t += 50));
        assertFalse(clap.feed(-8f, t += 50));
        // Loud music: the room level climbs, so it stops counting as a clap.
        for (int i = 0; i < 400; i++) clap.feed(-12f, t += 50);
        assertFalse(clap.feed(-6f, t += 50));
        // Too quiet overall, even with a big rise.
        ShutterMath.Clap quiet = new ShutterMath.Clap(20f, -20f, 1500);
        quiet.feed(-80f, 0);
        assertFalse(quiet.feed(-40f, 100));
    }
}
