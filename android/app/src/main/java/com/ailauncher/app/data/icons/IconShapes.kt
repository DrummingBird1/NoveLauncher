package com.ailauncher.app.data.icons

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toBitmap
import com.ailauncher.app.domain.models.IconShape
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * v20: the chosen icon shape, cut into the icon itself. Clipping what the system hands out did next to
 * nothing: an adaptive icon arrives already cut to the system's own shape.
 */

/** The outline of [shape] in a square of side [size]. */
fun iconPath(
    shape: IconShape,
    size: Float,
): Path =
    when (shape) {
        IconShape.CIRCLE -> {
            Path().apply { addCircle(size / 2, size / 2, size / 2, Path.Direction.CW) }
        }

        IconShape.SQUARE -> {
            rounded(size, 0f)
        }

        IconShape.ROUNDED_SQUARE -> {
            rounded(size, 0.24f)
        }

        IconShape.SQUIRCLE -> {
            squircle(size)
        }

        IconShape.TEARDROP -> {
            rounded(size, 0.5f, bottomRight = 0.08f)
        }

        IconShape.HEXAGON -> {
            polygon(size, 0f to 0.5f, 0.25f to 0.04f, 0.75f to 0.04f, 1f to 0.5f, 0.75f to 0.96f, 0.25f to 0.96f)
        }

        IconShape.DIAMOND -> {
            polygon(size, 0.5f to 0f, 1f to 0.5f, 0.5f to 1f, 0f to 0.5f)
        }

        IconShape.SHIELD -> {
            shield(size)
        }

        IconShape.LEAF -> {
            rounded(size, 0.08f, topLeft = 0.5f, bottomRight = 0.5f)
        }

        IconShape.BLOB -> {
            blob(size)
        }

        IconShape.CLOVER -> {
            clover(size)
        }

        IconShape.OCTAGON -> {
            polygon(size, 0.29f to 0f, 0.71f to 0f, 1f to 0.29f, 1f to 0.71f, 0.71f to 1f, 0.29f to 1f, 0f to 0.71f, 0f to 0.29f)
        }
    }

/**
 * [icon] as a bitmap of side [px] in [shape]. An adaptive icon is drawn from its two layers, so the
 * system's mask plays no part; each layer is a quarter larger on every side than what is seen of it.
 */
fun shapedIcon(
    icon: Drawable,
    shape: IconShape,
    px: Int,
): Bitmap {
    val full =
        if (icon is AdaptiveIconDrawable) {
            createBitmap(px, px).also { bitmap ->
                val canvas = Canvas(bitmap)
                val extra = px / 4
                listOfNotNull(icon.background, icon.foreground).forEach {
                    it.setBounds(-extra, -extra, px + extra, px + extra)
                    it.draw(canvas)
                }
            }
        } else {
            icon.toBitmap(px, px, Bitmap.Config.ARGB_8888)
        }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.shader = BitmapShader(full, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    return createBitmap(px, px).also { Canvas(it).drawPath(iconPath(shape, px.toFloat()), paint) }
}

/** Each corner's radius as a part of the side. */
private fun rounded(
    size: Float,
    radius: Float,
    topLeft: Float = radius,
    bottomRight: Float = radius,
): Path {
    val radii = floatArrayOf(topLeft, topLeft, radius, radius, bottomRight, bottomRight, radius, radius)
    return Path().apply { addRoundRect(RectF(0f, 0f, size, size), FloatArray(radii.size) { radii[it] * size }, Path.Direction.CW) }
}

private fun polygon(
    size: Float,
    vararg points: Pair<Float, Float>,
): Path =
    Path().apply {
        points.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(x * size, y * size) else lineTo(x * size, y * size) }
        close()
    }

private fun squircle(size: Float): Path {
    val half = size / 2
    return Path().apply {
        for (step in 0 until 120) {
            val angle = step * Math.PI.toFloat() / 60
            val c = cos(angle)
            val s = sin(angle)
            val x = half + half * sign(c) * sqrt(abs(c))
            val y = half + half * sign(s) * sqrt(abs(s))
            if (step == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
}

private fun shield(size: Float): Path =
    Path().apply {
        moveTo(0.5f * size, 0f)
        cubicTo(0.66f * size, 0.08f * size, 0.82f * size, 0.11f * size, size, 0.12f * size)
        cubicTo(size, 0.62f * size, 0.84f * size, 0.86f * size, 0.5f * size, size)
        cubicTo(0.16f * size, 0.86f * size, 0f, 0.62f * size, 0f, 0.12f * size)
        cubicTo(0.18f * size, 0.11f * size, 0.34f * size, 0.08f * size, 0.5f * size, 0f)
        close()
    }

private fun blob(size: Float): Path =
    Path().apply {
        moveTo(0.54f * size, 0.01f * size)
        cubicTo(0.84f * size, 0f, size, 0.2f * size, 0.98f * size, 0.47f * size)
        cubicTo(0.96f * size, 0.8f * size, 0.76f * size, size, 0.46f * size, 0.98f * size)
        cubicTo(0.16f * size, 0.96f * size, 0f, 0.8f * size, 0.02f * size, 0.53f * size)
        cubicTo(0.04f * size, 0.22f * size, 0.24f * size, 0.02f * size, 0.54f * size, 0.01f * size)
        close()
    }

/** Four round leaves over a square in the middle. */
private fun clover(size: Float): Path =
    Path().apply {
        val radius = 0.29f * size
        for (x in listOf(0.29f, 0.71f)) {
            for (y in listOf(0.29f, 0.71f)) addCircle(x * size, y * size, radius, Path.Direction.CW)
        }
        addRect(0.29f * size, 0.29f * size, 0.71f * size, 0.71f * size, Path.Direction.CW)
    }
