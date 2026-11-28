package dev.sagron.zerotrustcamera.capture.zt;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class StackMathTest {
    private static int rgb(int r, int g, int b) {
        return 0xff000000 | (r << 16) | (g << 8) | b;
    }

    @Test
    public void blendAveragesEveryFrame() {
        StackMath.Stack s = new StackMath.Stack(StackMath.BLEND, 2);
        s.add(new int[] {rgb(0, 0, 0), rgb(255, 10, 0)});
        s.add(new int[] {rgb(100, 0, 0), rgb(255, 20, 0)});
        s.add(new int[] {rgb(200, 0, 0), rgb(255, 31, 0)});
        assertEquals(3, s.frames());
        assertArrayEquals(new int[] {rgb(100, 0, 0), rgb(255, 20, 0)}, s.result());
    }

    @Test
    public void trailsKeepTheBrightest() {
        StackMath.Stack s = new StackMath.Stack(StackMath.TRAILS, 2);
        s.add(new int[] {rgb(10, 200, 0), rgb(0, 0, 0)});
        s.add(new int[] {rgb(50, 0, 7), rgb(255, 255, 255)});
        s.add(new int[] {rgb(20, 20, 3), rgb(0, 0, 0)});
        assertArrayEquals(new int[] {rgb(50, 200, 7), rgb(255, 255, 255)}, s.result());
    }

    @Test
    public void emptyIsBlackAndSizeIsChecked() {
        assertArrayEquals(new int[] {rgb(0, 0, 0)}, new StackMath.Stack(StackMath.BLEND, 1).result());
        try {
            new StackMath.Stack(StackMath.TRAILS, 2).add(new int[3]);
            org.junit.Assert.fail();
        } catch (IllegalArgumentException expected) {
            // ok
        }
    }
}
