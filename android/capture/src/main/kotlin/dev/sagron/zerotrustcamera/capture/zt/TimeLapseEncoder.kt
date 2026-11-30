package dev.sagron.zerotrustcamera.capture.zt

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.view.Surface
import java.io.File

/**
 * Writes still frames into an H.264 MP4, one after another at [TimeLapseMath.FPS] frames a second
 * whatever the time between them. Frames are drawn onto the encoder's input surface; their times
 * in the file are set from their count, not the clock. Use from one thread only.
 */
class TimeLapseEncoder(
    private val out: File,
    val width: Int,
    val height: Int,
    private val fps: Int = TimeLapseMath.FPS,
) {
    private val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
    private val surface: Surface
    private val muxer = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    private val info = MediaCodec.BufferInfo()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val dst = Rect()
    private var track = -1
    private var written = 0L
    private var released = false

    /** Frames in the file so far. */
    var frames = 0L
        private set

    init {
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, (width.toLong() * height * 4).coerceAtMost(16_000_000).toInt())
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        surface = codec.createInputSurface()
        codec.start()
    }

    /** Adds [frame], scaled to cover the video (cropping what sticks out). */
    fun add(frame: Bitmap) {
        val canvas = surface.lockHardwareCanvas()
        try {
            canvas.drawColor(Color.BLACK)
            val scale = maxOf(width / frame.width.toFloat(), height / frame.height.toFloat())
            val w = (frame.width * scale).toInt()
            val h = (frame.height * scale).toInt()
            dst.set((width - w) / 2, (height - h) / 2, (width + w) / 2, (height + h) / 2)
            canvas.drawBitmap(frame, null, dst, paint)
        } finally {
            surface.unlockCanvasAndPost(canvas)
        }
        frames++
        drain(false)
    }

    /** Ends the file. Returns how many frames it holds. */
    fun finish(): Long {
        codec.signalEndOfInputStream()
        drain(true)
        release()
        return written
    }

    /** Drops the file (on an error or a cancel). */
    fun abandon() {
        release()
        out.delete()
    }

    private fun release() {
        if (released) return
        released = true
        try { codec.stop() } catch (_: Exception) {}
        codec.release()
        surface.release()
        try { if (track >= 0) muxer.stop() } catch (_: Exception) {}
        muxer.release()
    }

    private fun drain(end: Boolean) {
        var idle = 0
        while (true) {
            val index = codec.dequeueOutputBuffer(info, 10_000)
            when {
                index == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    // Mid-recording, a frame can come out on a later call; at the end, wait it out.
                    if (!end || ++idle > 200) return
                }
                index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    track = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                }
                index >= 0 -> {
                    val buf = codec.getOutputBuffer(index)!!
                    val config = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                    if (!config && info.size > 0 && track >= 0) {
                        info.presentationTimeUs = written * 1_000_000L / fps
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        muxer.writeSampleData(track, buf, info)
                        written++
                    }
                    codec.releaseOutputBuffer(index, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
            }
        }
    }
}
