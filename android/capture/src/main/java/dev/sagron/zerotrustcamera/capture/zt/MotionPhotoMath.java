package dev.sagron.zerotrustcamera.capture.zt;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * A motion photo: the JPEG with a short MP4 after it, and XMP saying where the video is, in the
 * open Motion Photo format (version 1, plus the older MicroVideo tags) that Google Photos,
 * Fossify Gallery, Immich and others read. Galleries that don't know it show the photo as usual.
 * Free of Android so the JVM tests can pin it.
 */
public final class MotionPhotoMath {
    private MotionPhotoMath() {}

    static final String XMP_HEADER = "http://ns.adobe.com/xap/1.0/\0";

    /**
     * [jpeg] with the motion photo XMP added after its APPn segments and [mp4] after it.
     * [photoUs] is when, in the video, the photo was taken. Null when the JPEG can't take it
     * (not a JPEG, or it already has XMP, as an Ultra HDR photo does): save the photo alone.
     */
    public static byte[] build(byte[] jpeg, byte[] mp4, long photoUs) {
        int at = afterAppSegments(jpeg);
        if (at < 0 || mp4.length == 0) return null;
        byte[] xmp = (XMP_HEADER + xmp(mp4.length, photoUs)).getBytes(StandardCharsets.UTF_8);
        int segLen = xmp.length + 2;
        if (segLen > 0xFFFF) return null;
        ByteArrayOutputStream out = new ByteArrayOutputStream(jpeg.length + xmp.length + 4 + mp4.length);
        out.write(jpeg, 0, at);
        out.write(0xFF);
        out.write(0xE1);
        out.write(segLen >> 8);
        out.write(segLen & 0xFF);
        out.write(xmp, 0, xmp.length);
        out.write(jpeg, at, jpeg.length - at);
        out.write(mp4, 0, mp4.length);
        return out.toByteArray();
    }

    static String xmp(int videoLength, long photoUs) {
        return "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\">"
            + "<rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\">"
            + "<rdf:Description rdf:about=\"\""
            + " xmlns:GCamera=\"http://ns.google.com/photos/1.0/camera/\""
            + " xmlns:Container=\"http://ns.google.com/photos/1.0/container/\""
            + " xmlns:Item=\"http://ns.google.com/photos/1.0/container/item/\""
            + " GCamera:MotionPhoto=\"1\" GCamera:MotionPhotoVersion=\"1\""
            + " GCamera:MotionPhotoPresentationTimestampUs=\"" + photoUs + "\""
            + " GCamera:MicroVideo=\"1\" GCamera:MicroVideoVersion=\"1\""
            + " GCamera:MicroVideoOffset=\"" + videoLength + "\""
            + " GCamera:MicroVideoPresentationTimestampUs=\"" + photoUs + "\">"
            + "<Container:Directory><rdf:Seq>"
            + "<rdf:li rdf:parseType=\"Resource\"><Container:Item Item:Mime=\"image/jpeg\" Item:Semantic=\"Primary\" Item:Length=\"0\" Item:Padding=\"0\"/></rdf:li>"
            + "<rdf:li rdf:parseType=\"Resource\"><Container:Item Item:Mime=\"video/mp4\" Item:Semantic=\"MotionPhoto\" Item:Length=\"" + videoLength + "\" Item:Padding=\"0\"/></rdf:li>"
            + "</rdf:Seq></Container:Directory>"
            + "</rdf:Description></rdf:RDF></x:xmpmeta>";
    }

    /**
     * Where the first non-APPn segment starts, so the XMP goes after EXIF (APP1) as the format
     * asks. -1 when it isn't a JPEG, is cut short, or already holds XMP.
     */
    static int afterAppSegments(byte[] jpeg) {
        if (jpeg.length < 4 || (jpeg[0] & 0xFF) != 0xFF || (jpeg[1] & 0xFF) != 0xD8) return -1;
        int i = 2;
        while (i + 4 <= jpeg.length) {
            if ((jpeg[i] & 0xFF) != 0xFF) return -1;
            int marker = jpeg[i + 1] & 0xFF;
            if (marker < 0xE0 || marker > 0xEF) return i;
            int len = ((jpeg[i + 2] & 0xFF) << 8) | (jpeg[i + 3] & 0xFF);
            if (len < 2 || i + 2 + len > jpeg.length) return -1;
            if (marker == 0xE1 && startsWith(jpeg, i + 4, XMP_HEADER)) return -1;
            i += 2 + len;
        }
        return -1;
    }

    private static boolean startsWith(byte[] b, int off, String s) {
        byte[] p = s.getBytes(StandardCharsets.US_ASCII);
        if (off + p.length > b.length) return false;
        for (int k = 0; k < p.length; k++) if (b[off + k] != p[k]) return false;
        return true;
    }

    /** How many frames are kept before the shutter and taken after it, at [fps]. */
    public static int frames(int fps, long ms) {
        return (int) Math.max(1, Math.round(fps * ms / 1000.0));
    }

    /** When the photo shows in a video with [before] frames before it, at [fps]. */
    public static long photoUs(int before, int fps) {
        return before * 1_000_000L / fps;
    }
}
