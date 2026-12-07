package com.zy.gamespace.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlin.math.abs
import kotlin.math.floor

/**
 * Procedural preview scene (brick wall + grassy floor) rendered at a resolution that depends on the
 * texture level, so users can see roughly what each Light Texture level does.
 */
object TexturePreview {
    private fun hash(x: Int, y: Int, s: Int = 0): Int {
        var h = x * 374761393 + y * 668265263 + s * 982451653
        h = (h xor (h ushr 13)) * 1274126177
        return (h xor (h ushr 16)) and 0x7fffffff
    }

    private fun rnd(x: Int, y: Int, s: Int = 0) = (hash(x, y, s) % 1000) / 1000f

    private fun rgb(r: Float, g: Float, b: Float): Int {
        fun c(v: Float) = (v.coerceIn(0f, 1f) * 255).toInt()
        return (0xFF shl 24) or (c(r) shl 16) or (c(g) shl 8) or c(b)
    }

    /** level 0..4; steps = hard distance steps. */
    fun render(level: Int, steps: Boolean): ImageBitmap {
        val size = when (level) {
            0 -> 320; 1 -> 160; 2 -> 88; 3 -> 48; else -> 26
        }
        val px = IntArray(size * size)
        val horizon = 0.42f
        for (j in 0 until size) {
            val v = (j + 0.5f) / size
            for (i in 0 until size) {
                val u = (i + 0.5f) / size
                px[j * size + i] = if (v < horizon) wall(u, v / horizon) else floor(u, v, horizon, steps, level)
            }
        }
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        bmp.setPixels(px, 0, size, 0, 0, size, size)
        return bmp.asImageBitmap()
    }

    private fun wall(u: Float, v: Float): Int {
        val rows = 9f
        val cols = 7f
        val ry = v * rows
        val row = floor(ry).toInt()
        val rx = u * cols + if (row % 2 == 1) 0.5f else 0f
        val col = floor(rx).toInt()
        val fx = rx - col
        val fy = ry - row
        if (fx < 0.05f || fy < 0.09f) return rgb(0.22f, 0.20f, 0.19f) // mortar
        val n = rnd((u * 300).toInt(), (v * 300).toInt(), 3) * 0.12f
        val mossy = rnd(col, row, 7) > 0.72f
        val base = 0.42f + rnd(col, row) * 0.18f
        return if (mossy) rgb(base * 0.75f + n, base * 1.05f + n, base * 0.55f + n)
        else rgb(base * 1.02f + n, base * 0.9f + n, base * 0.82f + n)
    }

    private fun floor(u: Float, v: Float, horizon: Float, steps: Boolean, level: Int): Int {
        var depth = 0.06f / (v - horizon + 0.012f)
        if (steps) depth = floor(depth * 3f) / 3f + 0.15f
        val wx = (u - 0.5f) * depth * 9f
        val wz = depth * 10f
        // texel size grows with distance (mip levels)
        val mip = if (level == 0) 1f else (1f + depth * level * 0.6f)
        val tx = floor(wx * 14f / mip).toInt()
        val tz = floor(wz * 14f / mip).toInt()
        val streak = abs(kotlin.math.sin(wx * 1.7f + rnd(tx / 6, 0) * 3f)) > 0.55f
        val n = rnd(tx, tz, 11)
        val fog = (1f - depth * 0.18f).coerceIn(0.35f, 1f)
        val c = if (streak) rgb((0.18f + n * 0.12f), (0.42f + n * 0.25f), (0.14f + n * 0.08f))
        else rgb((0.38f + n * 0.15f), (0.26f + n * 0.1f), (0.16f + n * 0.06f))
        val r = ((c shr 16) and 0xFF) * fog
        val g = ((c shr 8) and 0xFF) * fog
        val b = (c and 0xFF) * fog
        return (0xFF shl 24) or (r.toInt() shl 16) or (g.toInt() shl 8) or b.toInt()
    }
}

/** Separable box blur on ARGB pixels (radius in pixels). */
private fun boxBlur(src: IntArray, w: Int, h: Int, r: Int): IntArray {
    if (r <= 0) return src
    fun pass(inp: IntArray, horizontal: Boolean): IntArray {
        val out = IntArray(inp.size)
        val len = if (horizontal) w else h
        val lines = if (horizontal) h else w
        for (l in 0 until lines) {
            for (i in 0 until len) {
                var rs = 0; var gs = 0; var bs = 0; var n = 0
                for (k in -r..r) {
                    val j = (i + k).coerceIn(0, len - 1)
                    val c = if (horizontal) inp[l * w + j] else inp[j * w + l]
                    rs += (c shr 16) and 0xFF; gs += (c shr 8) and 0xFF; bs += c and 0xFF; n++
                }
                val idx = if (horizontal) l * w + i else i * w + l
                out[idx] = (0xFF shl 24) or ((rs / n) shl 16) or ((gs / n) shl 8) or (bs / n)
            }
        }
        return out
    }
    return pass(pass(src, true), false)
}

/**
 * Final preview at a fixed 320 px. The upscaling is done here, not by the GPU, so the result is the
 * same on every phone: Sharp pixels = nearest-neighbour blocks, otherwise a smooth bilinear blur.
 */
private fun preview(level: Int, sharp: Boolean, steps: Boolean): ImageBitmap {
    val small = TexturePreview.render(level, steps).asAndroidBitmap()
    if (level == 0) return small.asImageBitmap()
    val out = 320
    if (sharp) return Bitmap.createScaledBitmap(small, out, out, false).asImageBitmap()
    // soft: blur the low-res texels a little, upscale bilinearly, then smooth the upscale seams
    val w = small.width
    val px = IntArray(w * w).also { small.getPixels(it, 0, w, 0, 0, w, w) }
    val soft = Bitmap.createBitmap(boxBlur(px, w, w, 1), w, w, Bitmap.Config.ARGB_8888)
    val big = Bitmap.createScaledBitmap(soft, out, out, true)
    val bp = IntArray(out * out).also { big.getPixels(it, 0, out, 0, 0, out, out) }
    val r = (out / w / 3).coerceIn(1, 6)
    return Bitmap.createBitmap(boxBlur(bp, out, out, r), out, out, Bitmap.Config.ARGB_8888).asImageBitmap()
}

@Composable
fun TexturePreviewImage(level: Int, sharp: Boolean, steps: Boolean, modifier: Modifier) {
    val bmp = remember(level, sharp, steps) { preview(level, sharp, steps) }
    Image(bmp, null, modifier, contentScale = ContentScale.FillBounds, filterQuality = FilterQuality.Low)
}
