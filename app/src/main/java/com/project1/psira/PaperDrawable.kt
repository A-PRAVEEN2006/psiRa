package com.project1.psira

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable

/**
 * Custom Zolio-style paper drawable supporting blank, lined, dotted, and grid textures
 * across all six color themes, with optional rounded corners and border for cards.
 */
class PaperDrawable(
    private val paperStyle: String,
    private val theme: String,
    private val density: Float,
    private val cornerRadiusDp: Float = 0f,
    private val showBorder: Boolean = false
) : Drawable() {

    private val palette = NoteStyleHelper.getThemePalette(theme)

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = palette.bgColor
    }

    private val patternPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL_AND_STROKE
        color = palette.patternColor
        strokeWidth = 1f * density
    }

    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = palette.borderColor
        strokeWidth = 1f * density
    }

    private val clipPath = Path()
    private val rectF = RectF()

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return

        val radius = cornerRadiusDp * density
        rectF.set(b)

        val saveCount = canvas.save()
        if (radius > 0f) {
            clipPath.reset()
            clipPath.addRoundRect(rectF, radius, radius, Path.Direction.CW)
            canvas.clipPath(clipPath)
        }

        // 1. Paper base color
        canvas.drawRect(rectF, bgPaint)

        // 2. Paper texture
        when (paperStyle) {
            Note.PAPER_LINED -> drawLined(canvas, b.width().toFloat(), b.height().toFloat())
            Note.PAPER_DOTTED -> drawDotted(canvas, b.width().toFloat(), b.height().toFloat())
            Note.PAPER_GRID -> drawGrid(canvas, b.width().toFloat(), b.height().toFloat())
        }

        canvas.restoreToCount(saveCount)

        // 3. Optional subtle card border
        if (showBorder) {
            val inset = borderPaint.strokeWidth / 2f
            rectF.set(
                b.left + inset,
                b.top + inset,
                b.right - inset,
                b.bottom - inset
            )
            if (radius > 0f) {
                canvas.drawRoundRect(rectF, radius, radius, borderPaint)
            } else {
                canvas.drawRect(rectF, borderPaint)
            }
        }
    }

    private fun drawLined(canvas: Canvas, width: Float, height: Float) {
        val spacing = 26f * density
        val startY = 24f * density
        patternPaint.style = Paint.Style.STROKE
        patternPaint.strokeWidth = 1f * density
        var y = startY
        while (y < height) {
            canvas.drawLine(0f, y, width, y, patternPaint)
            y += spacing
        }
    }

    private fun drawDotted(canvas: Canvas, width: Float, height: Float) {
        val spacing = 18f * density
        val dotRadius = 1.15f * density
        patternPaint.style = Paint.Style.FILL
        var y = 16f * density
        while (y < height) {
            var x = 16f * density
            while (x < width) {
                canvas.drawCircle(x, y, dotRadius, patternPaint)
                x += spacing
            }
            y += spacing
        }
    }

    private fun drawGrid(canvas: Canvas, width: Float, height: Float) {
        val spacing = 20f * density
        patternPaint.style = Paint.Style.STROKE
        patternPaint.strokeWidth = 0.85f * density
        var x = spacing
        while (x < width) {
            canvas.drawLine(x, 0f, x, height, patternPaint)
            x += spacing
        }
        var y = spacing
        while (y < height) {
            canvas.drawLine(0f, y, width, y, patternPaint)
            y += spacing
        }
    }

    override fun setAlpha(alpha: Int) {
        bgPaint.alpha = alpha
        patternPaint.alpha = alpha
        borderPaint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        bgPaint.colorFilter = colorFilter
        patternPaint.colorFilter = colorFilter
        borderPaint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.OPAQUE
}
