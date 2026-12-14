package helium314.keyboard.latin.common

import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.os.Build

class SquircleKeyDrawable(
    private val cornerRadiusPx: Float,
    private val smoothing: Float = DEFAULT_SMOOTHING
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val path = Path()
    private var tintList: ColorStateList? = null
    private var baseAlpha = 255
    private var currentColor = Color.WHITE
    private var isEmptyUnpressed = false

    override fun isStateful(): Boolean = true

    override fun onStateChange(state: IntArray): Boolean {
        val empty = state.contains(android.R.attr.state_empty) && !state.contains(android.R.attr.state_pressed)
        var changed = false
        if (isEmptyUnpressed != empty) {
            isEmptyUnpressed = empty
            changed = true
        }
        val newColor = tintList?.getColorForState(state, tintList?.defaultColor ?: Color.WHITE) ?: Color.WHITE
        if (currentColor != newColor) {
            currentColor = newColor
            changed = true
        }
        return changed
    }

    override fun setTintList(tint: ColorStateList?) {
        tintList = tint
        currentColor = tint?.getColorForState(state, tint.defaultColor) ?: Color.WHITE
        invalidateSelf()
    }

    override fun setTint(tintColor: Int) {
        setTintList(ColorStateList.valueOf(tintColor))
    }

    override fun setAlpha(alpha: Int) {
        baseAlpha = alpha.coerceIn(0, 255)
        invalidateSelf()
    }

    override fun getAlpha(): Int = baseAlpha

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java", ReplaceWith("PixelFormat.TRANSLUCENT", "android.graphics.PixelFormat"))
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    override fun getPadding(padding: Rect): Boolean {
        padding.set(0, 0, 0, 0)
        return false
    }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        buildSquirclePath(path, bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat(), cornerRadiusPx, smoothing)
    }

    override fun draw(canvas: Canvas) {
        if (isEmptyUnpressed) return
        val outAlpha = (Color.alpha(currentColor) * baseAlpha) / 255
        if (outAlpha <= 0) return
        paint.color = Color.argb(outAlpha, Color.red(currentColor), Color.green(currentColor), Color.blue(currentColor))
        canvas.drawPath(path, paint)
    }

    override fun mutate(): Drawable = this

    override fun getConstantState(): ConstantState {
        return SquircleConstantState(cornerRadiusPx, smoothing, baseAlpha, tintList, paint.colorFilter)
    }

    private class SquircleConstantState(
        private val cornerRadiusPx: Float,
        private val smoothing: Float,
        private val baseAlpha: Int,
        private val tintList: ColorStateList?,
        private val colorFilter: ColorFilter?
    ) : ConstantState() {
        override fun newDrawable(): Drawable {
            return SquircleKeyDrawable(cornerRadiusPx, smoothing).apply {
                this.baseAlpha = this@SquircleConstantState.baseAlpha
                this.tintList = this@SquircleConstantState.tintList
                this.paint.colorFilter = this@SquircleConstantState.colorFilter
            }
        }
        override fun getChangingConfigurations(): Int = 0
    }

    companion object {
        const val DEFAULT_CORNER_RADIUS_DP = 10.5f
        const val DEFAULT_SMOOTHING = 0.65f

        @JvmStatic
        fun buildSquirclePath(
            outPath: Path,
            left: Float,
            top: Float,
            right: Float,
            bottom: Float,
            cornerRadiusPx: Float,
            smoothing: Float
        ) {
            buildSquirclePath(outPath, left, top, right, bottom, cornerRadiusPx, smoothing, true)
        }

        @JvmStatic
        fun buildSquirclePath(
            outPath: Path,
            left: Float,
            top: Float,
            right: Float,
            bottom: Float,
            cornerRadiusPx: Float,
            smoothing: Float = DEFAULT_SMOOTHING,
            bottomRounded: Boolean = true
        ) {
            outPath.reset()
            val w = right - left
            val h = bottom - top
            if (w <= 0f || h <= 0f) return
            val maxP = if (bottomRounded) minOf(w, h) * 0.5f else minOf(w * 0.5f, h)
            val r = minOf(cornerRadiusPx, maxP)
            if (r <= 0.01f) {
                outPath.addRect(left, top, right, bottom, Path.Direction.CW)
                return
            }
            val p = minOf((1f + smoothing) * r, maxP)
            val s = maxOf(0f, (p / r) - 1f)

            val beta = (Math.PI * 0.25).toFloat() * s
            val halfBeta = beta * 0.5f
            val tanHalfBeta = kotlin.math.tan(halfBeta)
            val cosHalfBeta = kotlin.math.cos(halfBeta)
            val sinHalfBeta = kotlin.math.sin(halfBeta)
            val sinBeta = kotlin.math.sin(beta)
            val cosBeta = kotlin.math.cos(beta)

            val a = p
            val c1p = r * (1f - tanHalfBeta)
            val l1 = if (s > 0.0001f) 0.75f * r * sinHalfBeta / (cosHalfBeta * cosHalfBeta * cosHalfBeta) else 0f
            val c1 = minOf(a, c1p + l1)

            val bx = r * (1f - sinBeta)
            val by = r * (1f - cosBeta)

            val gamma = (Math.PI * 0.5).toFloat() - 2f * beta
            val k = (4f / 3f) * r * kotlin.math.tan(gamma * 0.25f)
            val h1 = bx - k * cosBeta
            val h2 = by + k * sinBeta

            // Top-Right corner
            outPath.moveTo(right - a, top)
            outPath.cubicTo(right - c1, top, right - c1p, top, right - bx, top + by)
            outPath.cubicTo(right - h1, top + h2, right - h2, top + h1, right - by, top + bx)
            outPath.cubicTo(right, top + c1p, right, top + c1, right, top + a)

            if (bottomRounded) {
                // Bottom-Right corner
                outPath.lineTo(right, bottom - a)
                outPath.cubicTo(right, bottom - c1, right, bottom - c1p, right - by, bottom - bx)
                outPath.cubicTo(right - h2, bottom - h1, right - h1, bottom - h2, right - bx, bottom - by)
                outPath.cubicTo(right - c1p, bottom, right - c1, bottom, right - a, bottom)

                // Bottom-Left corner
                outPath.lineTo(left + a, bottom)
                outPath.cubicTo(left + c1, bottom, left + c1p, bottom, left + bx, bottom - by)
                outPath.cubicTo(left + h1, bottom - h2, left + h2, bottom - h1, left + by, bottom - bx)
                outPath.cubicTo(left, bottom - c1p, left, bottom - c1, left, bottom - a)
            } else {
                outPath.lineTo(right, bottom)
                outPath.lineTo(left, bottom)
            }

            // Top-Left corner
            outPath.lineTo(left, top + a)
            outPath.cubicTo(left, top + c1, left, top + c1p, left + by, top + bx)
            outPath.cubicTo(left + h2, top + h1, left + h1, top + h2, left + bx, top + by)
            outPath.cubicTo(left + c1p, top, left + c1, top, left + a, top)
            outPath.close()
        }
    }
}

class SquircleFrameDrawable @JvmOverloads constructor(
    private var fillColor: Int,
    private var highlightColor: Int,
    private var highlightSizePx: Float,
    private var highlightBlurPx: Float,
    private var highlightBlendMode: String?,
    private var cornerRadiusPx: Float,
    private var bottomRounded: Boolean = false,
    private var smoothing: Float = SquircleKeyDrawable.DEFAULT_SMOOTHING,
    private var fakeDepthEnabled: Boolean = false,
    private var fakeDepthOpacity: Int = 0,
    private var fakeDepthBlurPx: Float = 0f,
    private var fakeDepthGapPx: Float = 0f
) : Drawable() {
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = fillColor
    }
    private val fakeDepthPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val fakeDepthMaskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = android.graphics.BlendMode.DST_IN
        } else {
            @Suppress("DEPRECATION")
            xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN)
        }
    }
    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = android.graphics.BlendMode.DST_IN
        } else {
            @Suppress("DEPRECATION")
            xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN)
        }
    }

    private val fillPath = Path()
    private val fakeDepthPath = Path()
    private val highlightPath = Path()
    private val innerHolePath = Path()

    init {
        applyHighlightSettings()
    }

    private fun applyHighlightSettings() {
        val depthAlpha = (fakeDepthOpacity.coerceIn(0, 100) * 255f / 100f).toInt()
        fakeDepthPaint.color = Color.argb(depthAlpha, 255, 255, 255)
        fakeDepthPaint.maskFilter = if (fakeDepthBlurPx > 0.5f) {
            android.graphics.BlurMaskFilter(fakeDepthBlurPx, android.graphics.BlurMaskFilter.Blur.NORMAL)
        } else {
            null
        }

        highlightPaint.color = highlightColor
        if (highlightBlurPx > 0.5f) {
            highlightPaint.maskFilter = android.graphics.BlurMaskFilter(highlightBlurPx, android.graphics.BlurMaskFilter.Blur.NORMAL)
        } else {
            highlightPaint.maskFilter = null
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val mode = when (highlightBlendMode) {
                "add" -> android.graphics.BlendMode.PLUS
                "screen" -> android.graphics.BlendMode.SCREEN
                "overlay" -> android.graphics.BlendMode.OVERLAY
                "soft_light" -> android.graphics.BlendMode.SOFT_LIGHT
                else -> null
            }
            highlightPaint.blendMode = mode
        } else {
            val mode = when (highlightBlendMode) {
                "add" -> android.graphics.PorterDuff.Mode.ADD
                "screen" -> android.graphics.PorterDuff.Mode.SCREEN
                "overlay" -> android.graphics.PorterDuff.Mode.OVERLAY
                else -> null
            }
            @Suppress("DEPRECATION")
            highlightPaint.xfermode = if (mode != null) android.graphics.PorterDuffXfermode(mode) else null
        }
    }

    fun update(fillColor: Int, highlightColor: Int, highlightSizePx: Float, highlightBlurPx: Float, highlightBlendMode: String?, cornerRadiusPx: Float, bottomRounded: Boolean) {
        this.fillColor = fillColor
        this.highlightColor = highlightColor
        this.highlightSizePx = highlightSizePx
        this.highlightBlurPx = highlightBlurPx
        this.highlightBlendMode = highlightBlendMode
        this.cornerRadiusPx = cornerRadiusPx
        this.bottomRounded = bottomRounded
        fillPaint.color = fillColor
        applyHighlightSettings()
        rebuildPaths(bounds)
        invalidateSelf()
    }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        rebuildPaths(bounds)
    }

    private fun rebuildPaths(b: Rect) {
        if (b.isEmpty) return
        SquircleKeyDrawable.buildSquirclePath(
            fillPath, b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(),
            cornerRadiusPx, smoothing, bottomRounded
        )

        if (fakeDepthEnabled) {
            val gap = fakeDepthGapPx.coerceAtLeast(0f)
            val l = b.left.toFloat() + gap
            val t = b.top.toFloat() + gap
            val r = b.right.toFloat() - gap
            val bt = if (bottomRounded) b.bottom.toFloat() - gap else b.bottom.toFloat() + fakeDepthBlurPx * 2f
            if (r > l && bt > t) {
                SquircleKeyDrawable.buildSquirclePath(
                    fakeDepthPath, l, t, r, bt,
                    maxOf(0f, cornerRadiusPx - gap), smoothing, bottomRounded
                )
                fakeDepthMaskPaint.shader = android.graphics.LinearGradient(
                    0f, b.top.toFloat(),
                    0f, b.bottom.toFloat(),
                    intArrayOf(
                        Color.WHITE,
                        Color.argb(120, 255, 255, 255),
                        Color.argb(30, 255, 255, 255),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0f, 0.35f, 0.72f, 1f),
                    android.graphics.Shader.TileMode.CLAMP
                )
            } else {
                fakeDepthPath.reset()
            }
        } else {
            fakeDepthPath.reset()
        }

        val pad = highlightBlurPx * 3f + highlightSizePx + 48f
        highlightPath.reset()
        highlightPath.fillType = Path.FillType.EVEN_ODD
        highlightPath.addRect(
            b.left.toFloat() - pad,
            b.top.toFloat() - pad,
            b.right.toFloat() + pad,
            b.bottom.toFloat() + pad,
            Path.Direction.CW
        )

        SquircleKeyDrawable.buildSquirclePath(
            innerHolePath,
            b.left.toFloat(),
            b.top.toFloat() + highlightSizePx,
            b.right.toFloat(),
            b.bottom.toFloat() + highlightSizePx,
            cornerRadiusPx, smoothing, bottomRounded
        )
        highlightPath.addPath(innerHolePath)

        val gradientHeight = maxOf(cornerRadiusPx * 1.15f, highlightSizePx + highlightBlurPx * 2.5f)
        maskPaint.shader = android.graphics.LinearGradient(
            0f, b.top.toFloat(),
            0f, b.top.toFloat() + gradientHeight,
            intArrayOf(Color.WHITE, Color.TRANSPARENT),
            null,
            android.graphics.Shader.TileMode.CLAMP
        )
    }

    override fun draw(canvas: Canvas) {
        if (Color.alpha(fillColor) > 0) {
            canvas.drawPath(fillPath, fillPaint)
        }
        if (fakeDepthEnabled && fakeDepthOpacity > 0 && !fakeDepthPath.isEmpty) {
            val layerBounds = bounds
            val saveCount = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                canvas.saveLayer(layerBounds.left.toFloat(), layerBounds.top.toFloat(), layerBounds.right.toFloat(), layerBounds.bottom.toFloat(), null)
            } else {
                @Suppress("DEPRECATION")
                canvas.saveLayer(layerBounds.left.toFloat(), layerBounds.top.toFloat(), layerBounds.right.toFloat(), layerBounds.bottom.toFloat(), null, Canvas.ALL_SAVE_FLAG)
            }
            canvas.clipPath(fillPath)
            canvas.drawPath(fakeDepthPath, fakeDepthPaint)
            canvas.drawRect(layerBounds, fakeDepthMaskPaint)
            canvas.restoreToCount(saveCount)
        }
        if (Color.alpha(highlightColor) > 0 && (highlightSizePx > 0f || highlightBlurPx > 0f)) {
            val layerBounds = bounds
            val saveCount = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                canvas.saveLayer(layerBounds.left.toFloat(), layerBounds.top.toFloat(), layerBounds.right.toFloat(), layerBounds.bottom.toFloat(), null)
            } else {
                @Suppress("DEPRECATION")
                canvas.saveLayer(layerBounds.left.toFloat(), layerBounds.top.toFloat(), layerBounds.right.toFloat(), layerBounds.bottom.toFloat(), null, Canvas.ALL_SAVE_FLAG)
            }

            canvas.clipPath(fillPath)
            canvas.drawPath(highlightPath, highlightPaint)
            canvas.drawRect(layerBounds, maskPaint)
            canvas.restoreToCount(saveCount)
        }
    }

    override fun getOutline(outline: Outline) {
        if (bounds.isEmpty || cornerRadiusPx <= 0.5f) {
            outline.setRect(bounds)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            outline.setPath(fillPath)
        } else {
            @Suppress("DEPRECATION")
            outline.setConvexPath(fillPath)
        }
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

