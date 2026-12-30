package com.lin.xmly.ui

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.IntSize
import kotlin.math.max

// The same gradient is used for rendering and estimating contrast after blur.
internal fun playerGradient(base: Color) = Brush.verticalGradient(
    0f to base.copy(alpha = 0.18f),
    0.45f to base.copy(alpha = 0.38f),
    1f to base.copy(alpha = 0.94f),
)

internal class PlayerBackdrop(bitmap: Bitmap?, val size: IntSize, base: Color) {
    // Sample the visible crop once per cover / window / theme, never per playback tick.
    private val bands = FloatArray(24)
    init {
        val width = size.width.coerceAtLeast(1).toFloat()
        val height = size.height.coerceAtLeast(1).toFloat()
        val image = bitmap?.takeUnless { it.isRecycled || it.config == Bitmap.Config.HARDWARE }
        val scale = if (image == null) 1f else max(width / image.width, height / image.height)
        val stripe = Array(bands.size) { i ->
            val y = (i + 0.5f) / bands.size
            var r = 0f
            var g = 0f
            var b = 0f
            repeat(12) { j ->
                val x = (j + 0.5f) / 12
                val pixel = if (image != null) {
                    val px = (image.width / 2f + (x - 0.5f) * width / scale).toInt().coerceIn(0, image.width - 1)
                    val py = (image.height / 2f + (y - 0.5f) * height / scale).toInt().coerceIn(0, image.height - 1)
                    Color(image.getPixel(px, py))
                } else {
                    // CoverImage's orange placeholder.
                    val t = (x * width * width + y * height * height) / (width * width + height * height)
                    if (t < 0.5f) mix(Color(0xFFFFB59A), Color(0xFFF26430), t * 2)
                    else mix(Color(0xFFF26430), Color(0xFFB83A1B), t * 2 - 1)
                }
                r += pixel.red; g += pixel.green; b += pixel.blue
            }
            Color(r / 12, g / 12, b / 12)
        }
        for (i in bands.indices) {
            val y = (i + 0.5f) / bands.size
            val alpha = if (y < 0.45f) 0.18f + 0.20f * y / 0.45f
                else 0.38f + 0.56f * (y - 0.45f) / 0.55f
            var blurred = stripe[i]
            for (delta in 1..2) {
                val pair = mix(stripe[(i-delta).coerceAtLeast(0)], stripe[(i+delta).coerceAtMost(bands.lastIndex)], 0.5f)
                blurred = mix(blurred, pair, if (delta == 1) 0.55f else 0.2f)
            }
            bands[i] = mix(blurred, base, alpha).luminance()
        }
    }

    fun ink(y: Float): Color {
        val light = bands[(y * bands.size).toInt().coerceIn(bands.indices)]
        return if (light > 0.179f) Color.Black else Color.White
    }

    private fun mix(a: Color, b: Color, amount: Float) = Color(
        a.red + (b.red - a.red) * amount,
        a.green + (b.green - a.green) * amount,
        a.blue + (b.blue - a.blue) * amount,
    )
}
