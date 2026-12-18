package com.crispstatus.app.media

import android.content.Context
import android.media.MediaCodecInfo
import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.MediaFormat
import android.media.metrics.LogSessionId
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.ColorInfo
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.MediaFormatUtil
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.AudioEncoderSettings
import androidx.media3.transformer.Codec
import androidx.media3.transformer.DefaultCodec
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EncoderUtil
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.VideoEncoderSettings
import com.crispstatus.app.diag.AppLog
import com.crispstatus.app.domain.H264Level
import com.crispstatus.app.domain.StatusSpec
import kotlin.math.roundToInt

/**
 * H.264 encoder setup that WhatsApp clients play everywhere (CLAUDE.md 13.3): Main profile, or
 * Baseline when the phone's encoder can't do Main, never B-frames, at the lowest H.264 level that
 * fits the output.
 *
 * Media3 1.11's DefaultEncoderFactory ignores a requested H.264 profile and always picks High
 * (see its setRequestedVideoEncoderSettings docs), so the video encoder is configured here. When no
 * encoder takes Main or Baseline at this size, Media3's own choice is used (High profile, still
 * without B-frames), so encoding never fails because of this class. Audio is AAC-LC.
 */
@OptIn(UnstableApi::class)
class StatusEncoderFactory(
    private val context: Context,
    private val videoBps: Int,
    audioBps: Int?,
) : Codec.EncoderFactory {

    private val media3Default: DefaultEncoderFactory = DefaultEncoderFactory.Builder(context)
        .setRequestedVideoEncoderSettings(
            VideoEncoderSettings.Builder().setBitrate(videoBps).setMaxBFrames(0).build(),
        )
        .setEnableFallback(true)
        .apply {
            if (audioBps != null) {
                // AAC-LC: the AAC profile every player handles and the one WhatsApp sends itself.
                setRequestedAudioEncoderSettings(
                    AudioEncoderSettings.Builder().setBitrate(audioBps).setProfile(CodecProfileLevel.AACObjectLC).build(),
                )
            }
        }
        .build()

    override fun createForAudioEncoding(format: Format, logSessionId: LogSessionId?): Codec =
        media3Default.createForAudioEncoding(format, logSessionId)

    override fun createForVideoEncoding(format: Format, logSessionId: LogSessionId?): Codec {
        // HDR output never happens here (HDR input is tone-mapped to SDR first); leave it to Media3.
        if (format.sampleMimeType != MimeTypes.VIDEO_H264 || ColorInfo.isTransferHdr(format.colorInfo)) {
            return media3Default.createForVideoEncoding(format, logSessionId)
        }
        val fps = if (format.frameRate > 0) format.frameRate else StatusSpec.TARGET_FPS
        val level = H264Level.lowestFor(format.width, format.height, fps, videoBps)
        if (level != null) {
            for (profile in PROFILES) {
                val encoder = pickEncoder(profile, level.codecValue(), format.width, format.height) ?: continue
                try {
                    val codec = DefaultCodec(
                        context,
                        format.buildUpon().setAverageBitrate(videoBps).setFrameRate(fps).build(),
                        mediaFormat(format, fps, profile, level.codecValue(), encoder),
                        encoder.name,
                        /* isDecoder= */ false,
                        /* outputSurface= */ null,
                    )
                    AppLog.i("Encoder ${encoder.name}: H.264 ${profileName(profile)}, level ${level.label}, no B-frames")
                    return codec
                } catch (e: ExportException) {
                    AppLog.w("Encoder ${encoder.name} refused H.264 ${profileName(profile)}", e)
                }
            }
        }
        AppLog.w(
            "No encoder takes H.264 Main or Baseline at ${format.width}x${format.height}; " +
                "using Media3's default (High profile, no B-frames)",
        )
        return media3Default.createForVideoEncoding(format, logSessionId)
    }

    /** The first encoder (hardware first) that supports [profile] at [codecLevel], this size and bitrate. */
    private fun pickEncoder(profile: Int, codecLevel: Int, width: Int, height: Int): MediaCodecInfo? =
        EncoderUtil.getSupportedEncoders(MimeTypes.VIDEO_H264)
            .sortedByDescending { EncoderUtil.isHardwareAccelerated(it, MimeTypes.VIDEO_H264) }
            .firstOrNull { encoder ->
                EncoderUtil.findHighestSupportedEncodingLevel(encoder, MimeTypes.VIDEO_H264, profile) >= codecLevel &&
                    EncoderUtil.isSizeSupported(encoder, MimeTypes.VIDEO_H264, width, height) &&
                    EncoderUtil.getSupportedBitrateRange(encoder, MimeTypes.VIDEO_H264).contains(videoBps)
            }

    /** The settings Media3 would use, with our profile and level and B-frames turned off. */
    private fun mediaFormat(format: Format, fps: Float, profile: Int, codecLevel: Int, encoder: MediaCodecInfo): MediaFormat =
        MediaFormatUtil.createMediaFormatFromFormat(
            format.buildUpon().setAverageBitrate(videoBps).setFrameRate(fps).build(),
        ).apply {
            setInteger(MediaFormat.KEY_PROFILE, profile)
            setInteger(MediaFormat.KEY_LEVEL, codecLevel)
            // Some older encoders fail with a non-integer frame rate.
            setInteger(MediaFormat.KEY_FRAME_RATE, fps.roundToInt())
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setFloat(MediaFormat.KEY_I_FRAME_INTERVAL, VideoEncoderSettings.DEFAULT_I_FRAME_INTERVAL_SECONDS)
            if (EncoderUtil.isBitrateModeSupported(encoder, MimeTypes.VIDEO_H264, VBR)) {
                setInteger(MediaFormat.KEY_BITRATE_MODE, VBR)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
            } else {
                // Before Android 10 there is no B-frame key; no frame reordering means no B-frames
                // (the same trick Media3 uses).
                setInteger(MediaFormat.KEY_LATENCY, 1)
            }
            // Encode as fast as the phone can, like Media3 does (1000 avoids an overflow on some chips).
            setInteger(MediaFormat.KEY_PRIORITY, PRIORITY_BEST_EFFORT)
            setInteger(MediaFormat.KEY_OPERATING_RATE, if (Build.VERSION.SDK_INT == Build.VERSION_CODES.O) 30 else 1000)
        }

    private fun H264Level.codecValue(): Int = when (this) {
        H264Level.L3_1 -> CodecProfileLevel.AVCLevel31
        H264Level.L3_2 -> CodecProfileLevel.AVCLevel32
        H264Level.L4 -> CodecProfileLevel.AVCLevel4
        H264Level.L4_1 -> CodecProfileLevel.AVCLevel41
        H264Level.L4_2 -> CodecProfileLevel.AVCLevel42
        H264Level.L5 -> CodecProfileLevel.AVCLevel5
        H264Level.L5_1 -> CodecProfileLevel.AVCLevel51
        H264Level.L5_2 -> CodecProfileLevel.AVCLevel52
    }

    private fun profileName(profile: Int) = if (profile == CodecProfileLevel.AVCProfileMain) "Main" else "Baseline"

    private companion object {
        val PROFILES = listOf(CodecProfileLevel.AVCProfileMain, CodecProfileLevel.AVCProfileBaseline)
        const val VBR = MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR
        const val PRIORITY_BEST_EFFORT = 1
    }
}
