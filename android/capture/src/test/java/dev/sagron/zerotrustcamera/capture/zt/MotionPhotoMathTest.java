package dev.sagron.zerotrustcamera.capture.zt;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.junit.Test;

public class MotionPhotoMathTest {
    /** SOI, an EXIF-like APP1, a DQT segment, some data, EOI. */
    private static byte[] jpeg() {
        return new byte[] {
            (byte) 0xFF, (byte) 0xD8,
            (byte) 0xFF, (byte) 0xE1, 0, 8, 'E', 'x', 'i', 'f', 0, 0,
            (byte) 0xFF, (byte) 0xDB, 0, 4, 1, 2,
            9, 9, 9,
            (byte) 0xFF, (byte) 0xD9,
        };
    }

    @Test
    public void xmpGoesAfterExifAndVideoAtTheEnd() {
        byte[] j = jpeg();
        byte[] mp4 = {0, 0, 0, 24, 'f', 't', 'y', 'p', 'm', 'p', '4', '2'};
        byte[] out = MotionPhotoMath.build(j, mp4, 1_500_000);
        // SOI and EXIF untouched
        assertArrayEquals(Arrays.copyOfRange(j, 0, 12), Arrays.copyOfRange(out, 0, 12));
        // then the XMP APP1
        assertEquals(0xFF, out[12] & 0xFF);
        assertEquals(0xE1, out[13] & 0xFF);
        int len = ((out[14] & 0xFF) << 8) | (out[15] & 0xFF);
        String xmp = new String(out, 16, len - 2, StandardCharsets.UTF_8);
        assertTrue(xmp.startsWith(MotionPhotoMath.XMP_HEADER));
        assertTrue(xmp.contains("GCamera:MotionPhoto=\"1\""));
        assertTrue(xmp.contains("GCamera:MicroVideoOffset=\"" + mp4.length + "\""));
        assertTrue(xmp.contains("Item:Semantic=\"MotionPhoto\" Item:Length=\"" + mp4.length + "\""));
        assertTrue(xmp.contains("PresentationTimestampUs=\"1500000\""));
        // then the rest of the JPEG, ending in EOI, then the video
        int rest = 14 + len;
        assertArrayEquals(Arrays.copyOfRange(j, 12, j.length), Arrays.copyOfRange(out, rest, rest + j.length - 12));
        assertArrayEquals(mp4, Arrays.copyOfRange(out, out.length - mp4.length, out.length));
        assertEquals(j.length + 2 + len + mp4.length, out.length);
        // and the result reads as a JPEG that already has XMP
        assertEquals(-1, MotionPhotoMath.afterAppSegments(out));
    }

    @Test
    public void refusesWhatItCannotTake() {
        byte[] mp4 = {1, 2, 3};
        assertNull(MotionPhotoMath.build(new byte[] {1, 2, 3, 4, 5}, mp4, 0));
        assertNull(MotionPhotoMath.build(jpeg(), new byte[0], 0));
        byte[] cut = Arrays.copyOf(jpeg(), 8);
        assertNull(MotionPhotoMath.build(cut, mp4, 0));
        byte[] withXmp = MotionPhotoMath.build(jpeg(), mp4, 0);
        assertNull(MotionPhotoMath.build(withXmp, mp4, 0));
    }

    @Test
    public void timing() {
        assertEquals(18, MotionPhotoMath.frames(12, 1500));
        assertEquals(1, MotionPhotoMath.frames(12, 10));
        assertEquals(1_500_000, MotionPhotoMath.photoUs(18, 12));
    }
}
