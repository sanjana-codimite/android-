package com.crispstatus.app.media

import android.content.Context
import android.opengl.GLES20
import androidx.annotation.OptIn
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram

/**
 * Light denoise (CLAUDE.md Phase 8): a 3×3 edge-preserving (bilateral) filter on the GPU. Pixels
 * that look like their neighbours are smoothed a little (sensor grain), while edges and real detail,
 * which differ a lot, are left alone. Grain costs the encoder bits that WhatsApp's re-encode then
 * turns into blocks. Fast: nine texture reads per pixel at the output size.
 */
@OptIn(UnstableApi::class)
class LightDenoise : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = LightDenoiseShaderProgram(useHdr)
}

@OptIn(UnstableApi::class)
private class LightDenoiseShaderProgram(useHdr: Boolean) :
    BaseGlShaderProgram(/* useHighPrecisionColorComponents= */ useHdr, /* texturePoolCapacity= */ 1) {

    private val program: GlProgram = try {
        GlProgram(VERTEX_SHADER, FRAGMENT_SHADER)
    } catch (e: GlUtil.GlException) {
        throw VideoFrameProcessingException(e)
    }
    private var texelSize = floatArrayOf(0f, 0f)

    init {
        program.setBufferAttribute(
            "aFramePosition",
            GlUtil.getNormalizedCoordinateBounds(),
            GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE,
        )
    }

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        texelSize = floatArrayOf(1f / inputWidth, 1f / inputHeight)
        return Size(inputWidth, inputHeight)
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        try {
            program.use()
            program.setSamplerTexIdUniform("uTexSampler", inputTexId, /* texUnitIndex= */ 0)
            program.setFloatsUniform("uTexelSize", texelSize)
            program.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, /* first= */ 0, /* count= */ 4)
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e, presentationTimeUs)
        }
    }

    override fun release() {
        super.release()
        try {
            program.delete()
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }
    }

    private companion object {
        const val VERTEX_SHADER = """#version 100
attribute vec4 aFramePosition;
varying vec2 vTexSamplingCoord;
void main() {
  gl_Position = aFramePosition;
  vTexSamplingCoord = vec2(aFramePosition.x * 0.5 + 0.5, aFramePosition.y * 0.5 + 0.5);
}
"""

        // RANGE: how different (0..1 per colour channel) a neighbour may be and still count as noise.
        const val FRAGMENT_SHADER = """#version 100
precision mediump float;
uniform sampler2D uTexSampler;
uniform vec2 uTexelSize;
varying vec2 vTexSamplingCoord;
const float RANGE = 0.08;
void main() {
  vec4 center = texture2D(uTexSampler, vTexSamplingCoord);
  vec3 sum = vec3(0.0);
  float weightSum = 0.0;
  for (int x = -1; x <= 1; x++) {
    for (int y = -1; y <= 1; y++) {
      vec3 color = texture2D(uTexSampler, vTexSamplingCoord + vec2(float(x), float(y)) * uTexelSize).rgb;
      vec3 difference = color - center.rgb;
      float spatial = (x == 0 && y == 0) ? 1.0 : ((x == 0 || y == 0) ? 0.6 : 0.35);
      float weight = spatial * exp(-dot(difference, difference) / (2.0 * RANGE * RANGE));
      sum += color * weight;
      weightSum += weight;
    }
  }
  gl_FragColor = vec4(sum / weightSum, center.a);
}
"""
    }
}
