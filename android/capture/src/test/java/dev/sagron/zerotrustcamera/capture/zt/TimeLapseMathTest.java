package dev.sagron.zerotrustcamera.capture.zt;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class TimeLapseMathTest {
    @Test
    public void intervalsGoRound() {
        assertEquals(1000, TimeLapseMath.nextInterval(500));
        assertEquals(5000, TimeLapseMath.nextInterval(2000));
        assertEquals(500, TimeLapseMath.nextInterval(5000));
        assertEquals(1000, TimeLapseMath.nextInterval(1234));
    }

    @Test
    public void speedAndTiming() {
        assertEquals(15, TimeLapseMath.speedUp(500));
        assertEquals(30, TimeLapseMath.speedUp(1000));
        assertEquals(150, TimeLapseMath.speedUp(5000));
        assertEquals(0, TimeLapseMath.presentationUs(0));
        assertEquals(1_000_000, TimeLapseMath.presentationUs(30));
        assertEquals(33_333, TimeLapseMath.presentationUs(1));
        assertEquals(2, TimeLapseMath.videoSeconds(89));
    }

    @Test
    public void clockReads() {
        assertEquals("0:00", TimeLapseMath.clock(0));
        assertEquals("0:09", TimeLapseMath.clock(9));
        assertEquals("2:05", TimeLapseMath.clock(125));
    }

    @Test
    public void encodeSizeKeepsShapeAndEvenSides() {
        assertArrayEquals(new int[] {1080, 1920}, TimeLapseMath.encodeSize(1080, 1920, 1920));
        assertArrayEquals(new int[] {1080, 1920}, TimeLapseMath.encodeSize(2160, 3840, 1920));
        assertArrayEquals(new int[] {1440, 1920}, TimeLapseMath.encodeSize(3000, 4000, 1920));
        assertArrayEquals(new int[] {720, 960}, TimeLapseMath.encodeSize(721, 961, 1920));
    }
}
