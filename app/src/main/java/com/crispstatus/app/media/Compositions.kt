package com.crispstatus.app.media

import android.net.Uri
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import com.crispstatus.app.domain.FrameMode
import com.crispstatus.app.domain.FramePlanner
import com.crispstatus.app.domain.FrameSize
import com.crispstatus.app.domain.StatusSpec

/** Builds the Media3 Composition for one clip of a video. Shared by normal optimizing and the Quality lab. */
@OptIn(UnstableApi::class)
internal object Compositions {

    fun clip(
        uri: Uri,
        info: MediaInfo,
        startMs: Long,
        endMs: Long,
        frame: FrameSize,
        frameMode: FrameMode,
        maxFps: Int,
        denoise: Boolean,
        audioProcessors: List<AudioProcessor> = emptyList(),
    ): Composition {
        val mediaItem = MediaItem.Builder()
            .setUri(uri)
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(startMs)
                    .setEndPositionMs(endMs)
                    .build(),
            )
            .build()
        // Keep shape: the frame already has the source's shape (give or take a pixel of even
        // rounding), so stretching never adds bars. The fixed frames letterbox with black bars.
        val layout = if (frameMode == FrameMode.KEEP_SHAPE) Presentation.LAYOUT_STRETCH_TO_FIT else Presentation.LAYOUT_SCALE_TO_FIT
        val videoEffects = buildList<Effect> {
            if (FramePlanner.needsFrameDrop(info.fps, maxFps)) add(FrameDropEffect.createDefaultFrameDropEffect(maxFps.toFloat()))
            add(Presentation.createForWidthAndHeight(frame.width, frame.height, layout))
            // After scaling: the filter works at the output size, where it is cheapest.
            if (denoise) add(LightDenoise())
        }
        val edited = EditedMediaItem.Builder(mediaItem)
            .setEffects(Effects(if (info.hasAudio) audioProcessors else emptyList(), videoEffects))
            .build()
        val sequence = if (info.hasAudio) {
            EditedMediaItemSequence.withAudioAndVideoFrom(listOf(edited))
        } else {
            EditedMediaItemSequence.withVideoFrom(listOf(edited))
        }
        return Composition.Builder(sequence).apply {
            // HDR phone videos look washed out on Status unless tone-mapped to SDR. Media3 only
            // tone-maps HDR input, so this is harmless for SDR. The OpenGL tone-mapper needs API 29.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
            }
        }.build()
    }

    /**
     * AAC-LC 44.1 kHz stereo for the lab (CLAUDE.md Phase 8): mono or stereo becomes stereo, then
     * the sample rate is converted. Sources with more channels keep them (rare on phones).
     */
    fun labAudio(sourceChannels: Int?): List<AudioProcessor> = buildList {
        if (sourceChannels == null || sourceChannels <= 2) {
            // Both matrices: some decoders turn a mono track into stereo.
            add(
                ChannelMixingAudioProcessor().apply {
                    putChannelMixingMatrix(ChannelMixingMatrix.createForConstantGain(1, 2))
                    putChannelMixingMatrix(ChannelMixingMatrix.createForConstantGain(2, 2))
                },
            )
        }
        add(SonicAudioProcessor().apply { setOutputSampleRateHz(StatusSpec.LAB_AUDIO_SAMPLE_RATE_HZ) })
    }
}
