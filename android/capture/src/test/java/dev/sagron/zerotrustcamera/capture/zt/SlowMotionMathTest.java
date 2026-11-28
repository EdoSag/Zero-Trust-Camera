package dev.sagron.zerotrustcamera.capture.zt;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.junit.Test;

public class SlowMotionMathTest {
    @Test
    public void picksTheBiggestFullHdOrSmallerSizePerRate() {
        int[] w = {3840, 1920, 1280, 1280, 1920, 1280};
        int[] h = {2160, 1080, 720, 720, 1080, 720};
        int[] fps = {120, 120, 120, 240, 60, 480};
        List<SlowMotionMath.Mode> modes = SlowMotionMath.choose(w, h, fps);
        assertEquals("[1920x1080@120, 1280x720@240, 1280x720@480]", modes.toString());
        assertEquals(4, modes.get(0).slowdown());
        assertEquals(8, modes.get(1).slowdown());
    }

    @Test
    public void nothingFastEnoughMeansNoModes() {
        assertTrue(SlowMotionMath.choose(new int[] {1920}, new int[] {1080}, new int[] {60}).isEmpty());
    }

    @Test
    public void stretchesTime() {
        // one second filmed at 240 plays for 8 seconds
        assertEquals(8_000_000L, SlowMotionMath.stretch(1_500_000L, 500_000L, 240));
        assertEquals(0L, SlowMotionMath.stretch(500_000L, 500_000L, 240));
        assertEquals(4_000_000L, SlowMotionMath.stretch(1_000_000L, 0L, 120));
    }

    @Test
    public void bitRateAndCycling() {
        assertEquals(49_766_400, SlowMotionMath.bitRate(new SlowMotionMath.Mode(1920, 1080, 240)));
        assertEquals(10_000_000, SlowMotionMath.bitRate(new SlowMotionMath.Mode(640, 480, 120)));
        assertEquals(80_000_000, SlowMotionMath.bitRate(new SlowMotionMath.Mode(1920, 1080, 960)));
        assertEquals(0, SlowMotionMath.next(1, 2));
        assertEquals(0, SlowMotionMath.next(0, 0));
    }
}
