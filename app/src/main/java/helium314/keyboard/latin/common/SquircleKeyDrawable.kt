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
    private var topLeftRadiusOverride = -1f
    private var topRightRadiusOverride = -1f

    fun setTopCornerRadiusOverrides(tlPx: Float, trPx: Float) {
        if (topLeftRadiusOverride != tlPx || topRightRadiusOverride != trPx) {
            topLeftRadiusOverride = tlPx
            topRightRadiusOverride = trPx
            if (!bounds.isEmpty) {
                rebuildPath(bounds)
            }
        }
    }

    private fun rebuildPath(b: Rect) {
        if (topLeftRadiusOverride >= 0f || topRightRadiusOverride >= 0f) {
            val tl = if (topLeftRadiusOverride >= 0f) topLeftRadiusOverride else cornerRadiusPx
            val tr = if (topRightRadiusOverride >= 0f) topRightRadiusOverride else cornerRadiusPx
            buildSquirclePath(
                path, b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(),
                tl, tr, cornerRadiusPx, cornerRadiusPx, smoothing
            )
        } else {
            buildSquirclePath(
                path, b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(),
                cornerRadiusPx, smoothing
            )
        }
    }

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
        rebuildPath(bounds)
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

        @JvmStatic
        fun buildSquirclePath(
            outPath: Path,
            left: Float,
            top: Float,
            right: Float,
            bottom: Float,
            tlRadiusPx: Float,
            trRadiusPx: Float,
            brRadiusPx: Float,
            blRadiusPx: Float,
            smoothing: Float = DEFAULT_SMOOTHING
        ) {
            outPath.reset()
            val w = right - left
            val h = bottom - top
            if (w <= 0f || h <= 0f) return
            val normalMaxP = minOf(w, h) * 0.5f
            val largeMaxP = minOf(w * 0.56f, h * 0.54f)

            fun params(rawR: Float, allowLarge: Boolean): FloatArray? {
                val maxP = if (allowLarge) largeMaxP else normalMaxP
                val r = minOf(maxOf(0f, rawR), maxP)
                if (r <= 0.01f) return null
                val effSmoothing = if (allowLarge) minOf(smoothing, 0.28f) else smoothing
                val p = minOf((1f + effSmoothing) * r, maxP)
                val s = maxOf(0f, (p / r) - 1f)
                val beta = (Math.PI * 0.25).toFloat() * s
                val halfBeta = beta * 0.5f
                val tanHalfBeta = kotlin.math.tan(halfBeta)
                val cosHalfBeta = kotlin.math.cos(halfBeta)
                val sinHalfBeta = kotlin.math.sin(halfBeta)
                val sinBeta = kotlin.math.sin(beta)
                val cosBeta = kotlin.math.cos(beta)
                val c1p = r * (1f - tanHalfBeta)
                val l1 = if (s > 0.0001f) 0.75f * r * sinHalfBeta / (cosHalfBeta * cosHalfBeta * cosHalfBeta) else 0f
                val c1 = minOf(p, c1p + l1)
                val bx = r * (1f - sinBeta)
                val by = r * (1f - cosBeta)
                val gamma = (Math.PI * 0.5).toFloat() - 2f * beta
                val k = (4f / 3f) * r * kotlin.math.tan(gamma * 0.25f)
                val h1 = bx - k * cosBeta
                val h2 = by + k * sinBeta
                return floatArrayOf(p, c1, c1p, bx, by, h1, h2)
            }

            val tr = params(trRadiusPx, trRadiusPx > brRadiusPx)
            val br = params(brRadiusPx, false)
            val bl = params(blRadiusPx, false)
            val tl = params(tlRadiusPx, tlRadiusPx > blRadiusPx)

            // Top-Right
            if (tr != null) {
                outPath.moveTo(right - tr[0], top)
                outPath.cubicTo(right - tr[1], top, right - tr[2], top, right - tr[3], top + tr[4])
                outPath.cubicTo(right - tr[5], top + tr[6], right - tr[6], top + tr[5], right - tr[4], top + tr[3])
                outPath.cubicTo(right, top + tr[2], right, top + tr[1], right, top + tr[0])
            } else {
                outPath.moveTo(right, top)
            }

            // Bottom-Right
            if (br != null) {
                outPath.lineTo(right, bottom - br[0])
                outPath.cubicTo(right, bottom - br[1], right, bottom - br[2], right - br[4], bottom - br[3])
                outPath.cubicTo(right - br[6], bottom - br[5], right - br[5], bottom - br[6], right - br[3], bottom - br[4])
                outPath.cubicTo(right - br[2], bottom, right - br[1], bottom, right - br[0], bottom)
            } else {
                outPath.lineTo(right, bottom)
            }

            // Bottom-Left
            if (bl != null) {
                outPath.lineTo(left + bl[0], bottom)
                outPath.cubicTo(left + bl[1], bottom, left + bl[2], bottom, left + bl[3], bottom - bl[4])
                outPath.cubicTo(left + bl[5], bottom - bl[6], left + bl[6], bottom - bl[5], left + bl[4], bottom - bl[3])
                outPath.cubicTo(left, bottom - bl[2], left, bottom - bl[1], left, bottom - bl[0])
            } else {
                outPath.lineTo(left, bottom)
            }

            // Top-Left
            if (tl != null) {
                outPath.lineTo(left, top + tl[0])
                outPath.cubicTo(left, top + tl[1], left, top + tl[2], left + tl[4], top + tl[3])
                outPath.cubicTo(left + tl[6], top + tl[5], left + tl[5], top + tl[6], left + tl[3], top + tl[4])
                outPath.cubicTo(left + tl[2], top, left + tl[1], top, left + tl[0], top)
            } else {
                outPath.lineTo(left, top)
            }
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
    private var fakeDepthGapPx: Float = 0f,
    private var highlightGradientY: Int = 50,
    private var highlightGradientScale: Int = 100
) : Drawable() {
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = fillColor
    }
    private val fakeDepthPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
    }
    private val fakeDepthBandPaints = Array(3) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.WHITE
        }
    }
    private val fakeDepthBandMasks = Array(3) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                blendMode = android.graphics.BlendMode.DST_IN
            } else {
                @Suppress("DEPRECATION")
                xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN)
            }
        }
    }
    private val additiveLayerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = android.graphics.BlendMode.PLUS
        } else {
            @Suppress("DEPRECATION")
            xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.ADD)
        }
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
        if (fakeDepthBlurPx > 0.5f) {
            val radii = floatArrayOf(
                maxOf(0.5f, fakeDepthBlurPx * 0.15f),
                maxOf(1f, fakeDepthBlurPx * 0.85f),
                maxOf(1f, fakeDepthBlurPx * 1.85f)
            )
            for (i in 0..2) {
                fakeDepthBandPaints[i].maskFilter = android.graphics.BlurMaskFilter(radii[i], android.graphics.BlurMaskFilter.Blur.NORMAL)
            }
        } else {
            for (i in 0..2) {
                fakeDepthBandPaints[i].maskFilter = null
            }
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
                val centerY = b.top.toFloat() + b.height() * (highlightGradientY.coerceIn(5, 100) / 100f)
                val span = maxOf(1f, b.height() * (highlightGradientScale.coerceIn(10, 200) / 100f))
                val depthStartY = centerY - span * 0.5f
                val depthEndY = centerY + span * 0.5f

                // Mask untuk transisi 3 tingkat progressive blur (atas tajam -> bawah makin ngeblur)
                val blurStartY = minOf(b.top.toFloat(), depthStartY)
                val blurEndY = maxOf(blurStartY + 1f, depthEndY)
                fakeDepthBandMasks[0].shader = android.graphics.LinearGradient(
                    0f, blurStartY, 0f, blurEndY,
                    intArrayOf(Color.WHITE, Color.TRANSPARENT),
                    floatArrayOf(0f, 0.5f),
                    android.graphics.Shader.TileMode.CLAMP
                )
                fakeDepthBandMasks[1].shader = android.graphics.LinearGradient(
                    0f, blurStartY, 0f, blurEndY,
                    intArrayOf(Color.TRANSPARENT, Color.WHITE, Color.TRANSPARENT),
                    floatArrayOf(0f, 0.5f, 1f),
                    android.graphics.Shader.TileMode.CLAMP
                )
                fakeDepthBandMasks[2].shader = android.graphics.LinearGradient(
                    0f, blurStartY, 0f, blurEndY,
                    intArrayOf(Color.TRANSPARENT, Color.WHITE),
                    floatArrayOf(0.5f, 1f),
                    android.graphics.Shader.TileMode.CLAMP
                )

                val depthAlpha = (fakeDepthOpacity.coerceIn(0, 100) * 255f / 100f).toInt()
                if (highlightGradientY >= 100) {
                    fakeDepthMaskPaint.shader = null
                    fakeDepthMaskPaint.color = Color.argb(depthAlpha, 255, 255, 255)
                } else {
                    fakeDepthMaskPaint.color = Color.WHITE
                    fakeDepthMaskPaint.shader = android.graphics.LinearGradient(
                        0f, depthStartY,
                        0f, depthEndY,
                        intArrayOf(
                            Color.argb(depthAlpha, 255, 255, 255),
                            Color.argb((depthAlpha * 0.47f).toInt(), 255, 255, 255),
                            Color.argb((depthAlpha * 0.12f).toInt(), 255, 255, 255),
                            Color.TRANSPARENT
                        ),
                        floatArrayOf(0f, 0.35f, 0.72f, 1f),
                        android.graphics.Shader.TileMode.CLAMP
                    )
                }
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
            if (fakeDepthBlurPx > 0.5f) {
                for (i in 0..2) {
                    val bandPaint = if (i == 0) null else additiveLayerPaint
                    val bandSave = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                        canvas.saveLayer(layerBounds.left.toFloat(), layerBounds.top.toFloat(), layerBounds.right.toFloat(), layerBounds.bottom.toFloat(), bandPaint)
                    } else {
                        @Suppress("DEPRECATION")
                        canvas.saveLayer(layerBounds.left.toFloat(), layerBounds.top.toFloat(), layerBounds.right.toFloat(), layerBounds.bottom.toFloat(), bandPaint, Canvas.ALL_SAVE_FLAG)
                    }
                    canvas.drawPath(fakeDepthPath, fakeDepthBandPaints[i])
                    canvas.drawRect(layerBounds, fakeDepthBandMasks[i])
                    canvas.restoreToCount(bandSave)
                }
                canvas.drawRect(layerBounds, fakeDepthMaskPaint)
            } else {
                canvas.drawPath(fakeDepthPath, fakeDepthPaint)
                if (highlightGradientY < 100) {
                    canvas.drawRect(layerBounds, fakeDepthMaskPaint)
                }
            }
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

