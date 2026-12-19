package helium314.keyboard.latin.common

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.view.View
import helium314.keyboard.latin.settings.Settings
import kotlin.math.roundToInt

/**
 * Pre-renders and caches wallpaper bitmaps scaled to the keyboard frame:
 * - sharpBitmap: crisp center-cropped wallpaper (frameW x frameH)
 * - bgBitmap: pre-rendered background blur controlled by Background blur intensity (0..100)
 * - frostedBitmap: pre-rendered frosted blur for Liquid Glass keys controlled by Frosted (0..100)
 */
class WallpaperGlassBackdrop(
    sourceBitmap: Bitmap,
    val frameW: Int,
    val frameH: Int,
    val bgBlurPercent: Int = 0,
    val keyFrostPercent: Int = 0
) {
    val sharpBitmap: Bitmap
    val bgBitmap: Bitmap
    val frostedBitmap: Bitmap
    val bgShader: BitmapShader
    val frostedShader: BitmapShader
    val sharpShader: BitmapShader get() = bgShader

    init {
        val bw = sourceBitmap.width.toFloat()
        val bh = sourceBitmap.height.toFloat()
        val scale = maxOf(frameW / bw, frameH / bh)
        val dx = (frameW - bw * scale) * 0.5f
        val dy = (frameH - bh * scale) * 0.5f

        sharpBitmap = Bitmap.createBitmap(frameW, frameH, Bitmap.Config.ARGB_8888)
        val sharpCanvas = Canvas(sharpBitmap)
        val matrix = Matrix().apply {
            postScale(scale, scale)
            postTranslate(dx, dy)
        }
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        sharpCanvas.drawBitmap(sourceBitmap, matrix, paint)

        val safeBgBlur = bgBlurPercent.coerceIn(0, 100)
        val safeKeyFrost = keyFrostPercent.coerceIn(0, 100)

        bgBitmap = if (safeBgBlur <= 0) {
            sharpBitmap
        } else {
            createPreRenderedBlur(sharpBitmap, frameW, frameH, safeBgBlur, maxRadiusRatio = 0.085f)
        }

        frostedBitmap = if (safeKeyFrost <= 0) {
            bgBitmap
        } else {
            createPreRenderedBlur(bgBitmap, frameW, frameH, safeKeyFrost, maxRadiusRatio = 0.095f)
        }

        bgShader = BitmapShader(bgBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            if (bgBitmap.width != frameW || bgBitmap.height != frameH) {
                val m = Matrix()
                m.postScale(frameW.toFloat() / bgBitmap.width, frameH.toFloat() / bgBitmap.height)
                setLocalMatrix(m)
            }
        }

        frostedShader = BitmapShader(frostedBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            if (frostedBitmap.width != frameW || frostedBitmap.height != frameH) {
                val m = Matrix()
                m.postScale(frameW.toFloat() / frostedBitmap.width, frameH.toFloat() / frostedBitmap.height)
                setLocalMatrix(m)
            }
        }
    }

    private fun createPreRenderedBlur(
        src: Bitmap,
        refW: Int,
        refH: Int,
        percent: Int,
        maxRadiusRatio: Float
    ): Bitmap {
        val baseDim = minOf(refW, refH).coerceAtLeast(100)
        val targetFullRadius = (percent / 100f) * (baseDim * maxRadiusRatio)
        val downscale = when {
            targetFullRadius < 4f -> 2
            targetFullRadius < 12f -> 3
            else -> 4
        }
        val targetW = maxOf(16, refW / downscale)
        val targetH = maxOf(16, refH / downscale)
        val scaled = if (src.width == targetW && src.height == targetH) {
            src.copy(Bitmap.Config.ARGB_8888, true)
        } else {
            Bitmap.createScaledBitmap(src, targetW, targetH, true)
        }
        val passRadius = (targetFullRadius / downscale).roundToInt().coerceIn(1, 28)
        fastBoxBlurInPlace(scaled, passRadius)
        fastBoxBlurInPlace(scaled, passRadius)
        fastBoxBlurInPlace(scaled, passRadius)
        return scaled
    }

    private fun fastBoxBlurInPlace(bmp: Bitmap, radius: Int) {
        val w = bmp.width
        val h = bmp.height
        if (w <= 1 || h <= 1 || radius <= 0) return

        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
        val temp = IntArray(w * h)
        val div = radius * 2 + 1

        // Horizontal sliding-window pass
        for (y in 0 until h) {
            val rowOff = y * w
            var sumA = 0
            var sumR = 0
            var sumG = 0
            var sumB = 0
            for (i in -radius..radius) {
                val p = pixels[rowOff + i.coerceIn(0, w - 1)]
                sumA += (p ushr 24) and 0xFF
                sumR += (p ushr 16) and 0xFF
                sumG += (p ushr 8) and 0xFF
                sumB += p and 0xFF
            }
            for (x in 0 until w) {
                temp[rowOff + x] = ((sumA / div) shl 24) or ((sumR / div) shl 16) or ((sumG / div) shl 8) or (sumB / div)
                val pOut = pixels[rowOff + (x - radius).coerceIn(0, w - 1)]
                val pIn = pixels[rowOff + (x + radius + 1).coerceIn(0, w - 1)]
                sumA += ((pIn ushr 24) and 0xFF) - ((pOut ushr 24) and 0xFF)
                sumR += ((pIn ushr 16) and 0xFF) - ((pOut ushr 16) and 0xFF)
                sumG += ((pIn ushr 8) and 0xFF) - ((pOut ushr 8) and 0xFF)
                sumB += (pIn and 0xFF) - (pOut and 0xFF)
            }
        }

        // Vertical sliding-window pass
        for (x in 0 until w) {
            var sumA = 0
            var sumR = 0
            var sumG = 0
            var sumB = 0
            for (i in -radius..radius) {
                val p = temp[i.coerceIn(0, h - 1) * w + x]
                sumA += (p ushr 24) and 0xFF
                sumR += (p ushr 16) and 0xFF
                sumG += (p ushr 8) and 0xFF
                sumB += p and 0xFF
            }
            for (y in 0 until h) {
                pixels[y * w + x] = ((sumA / div) shl 24) or ((sumR / div) shl 16) or ((sumG / div) shl 8) or (sumB / div)
                val pOut = temp[(y - radius).coerceIn(0, h - 1) * w + x]
                val pIn = temp[(y + radius + 1).coerceIn(0, h - 1) * w + x]
                sumA += ((pIn ushr 24) and 0xFF) - ((pOut ushr 24) and 0xFF)
                sumR += ((pIn ushr 16) and 0xFF) - ((pOut ushr 16) and 0xFF)
                sumG += ((pIn ushr 8) and 0xFF) - ((pOut ushr 8) and 0xFF)
                sumB += (pIn and 0xFF) - (pOut and 0xFF)
            }
        }

        bmp.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    fun isValid() = !sharpBitmap.isRecycled && !bgBitmap.isRecycled && !frostedBitmap.isRecycled

    fun recycle() {
        if (frostedBitmap !== bgBitmap && frostedBitmap !== sharpBitmap && !frostedBitmap.isRecycled) {
            frostedBitmap.recycle()
        }
        if (bgBitmap !== sharpBitmap && !bgBitmap.isRecycled) {
            bgBitmap.recycle()
        }
        if (!sharpBitmap.isRecycled) {
            sharpBitmap.recycle()
        }
    }
}

class LiquidGlassKeyRenderer(private val density: Float) {
    private var backdrop: WallpaperGlassBackdrop? = null

    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        maskFilter = android.graphics.BlurMaskFilter(3.0f * density, android.graphics.BlurMaskFilter.Blur.NORMAL)
    }

    private val keyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fallbackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fallbackStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.argb(40, 255, 255, 255)
        strokeWidth = 1f * density
    }

    private var runtimeShader: Any? = null

    init {
        if (Build.VERSION.SDK_INT >= 33) {
            val agsl = """
                uniform shader u_sharpBg;
                uniform shader u_frostedBg;
                uniform float2 u_keyOrigin;
                uniform float2 u_keySize;
                uniform float u_keyScale;
                uniform float u_density;
                uniform float u_cornerRadius;
                uniform float u_bevelWidth;
                uniform float u_refractionStrength;
                uniform float u_dispersion;
                uniform float u_frostAmount;
                uniform float u_pressed;
                uniform float4 u_tintColor;
                uniform float u_alpha;

                float sdSquircle(float2 p, float2 b, float r) {
                    float2 q = abs(p) - (b - float2(r));
                    float outside = 0.0;
                    if (q.x > 0.0 || q.y > 0.0) {
                        float2 m = max(q, 0.0) + float2(0.0001);
                        outside = pow(pow(m.x, 2.6) + pow(m.y, 2.6), 1.0 / 2.6);
                    }
                    return outside + min(max(q.x, q.y), 0.0) - r;
                }

                float2 calcNormal(float2 p, float2 b, float r) {
                    float eps = 1.0;
                    float dx = sdSquircle(p + float2(eps, 0.0), b, r) - sdSquircle(p - float2(eps, 0.0), b, r);
                    float dy = sdSquircle(p + float2(0.0, eps), b, r) - sdSquircle(p - float2(0.0, eps), b, r);
                    float2 g = float2(dx, dy);
                    float len = length(g);
                    return (len > 0.0001) ? (g / len) : float2(0.0, -1.0);
                }

                half4 main(float2 fragCoord) {
                    float2 halfSize = u_keySize * 0.5;
                    float2 scaledFrag = (fragCoord - halfSize) * u_keyScale + halfSize;
                    float2 p = scaledFrag - halfSize;
                    float r = min(u_cornerRadius, min(halfSize.x, halfSize.y));

                    float d = sdSquircle(p, halfSize, r);
                    float distIn = max(0.0, -d);
                    float edgeT = clamp(1.0 - distIn / max(u_bevelWidth, 1.0), 0.0, 1.0);

                    // Convex glass lens profile: flat-ish center with steep optical bend at the curved rim
                    float lensSlope = edgeT * edgeT * (0.42 + 0.58 * edgeT);
                    float2 n = calcNormal(p, halfSize, r);

                    // Subtle center dome magnification + strong rim refraction
                    float2 centerBend = (p / max(halfSize, float2(1.0))) * (u_refractionStrength * 0.04);
                    float2 refractOffset = -n * (lensSlope * u_refractionStrength) - centerBend;
                    float2 dispOffset = -n * (lensSlope * u_dispersion);

                    float2 bgCoord = u_keyOrigin + scaledFrag;
                    float2 uvG = bgCoord + refractOffset;
                    float2 uvR = uvG + dispOffset;
                    float2 uvB = uvG - dispOffset;

                    half3 sharpCol = half3(
                        u_sharpBg.eval(uvR).r,
                        u_sharpBg.eval(uvG).g,
                        u_sharpBg.eval(uvB).b
                    );
                    half3 frostCol = half3(
                        u_frostedBg.eval(uvR).r,
                        u_frostedBg.eval(uvG).g,
                        u_frostedBg.eval(uvB).b
                    );

                    // Frosted blur di dalam tombol (0 = pure liquid glass, >0 = pre-rendered frosted wallpaper)
                    // Tepi bevel sedikit lebih bening untuk refraksi optik, masking tombol tetap 100% tajam
                    float localFrost = clamp(u_frostAmount * (1.0 - 0.25 * lensSlope), 0.0, 1.0);
                    half3 col = mix(sharpCol, frostCol, half(localFrost));

                    // Depth: subtle top-to-bottom body luminance & bottom inner thickness shadow
                    float2 lightDir = normalize(float2(-0.40, -0.92));
                    float ndl = dot(n, lightDir);

                    float bodyGrad = clamp(-p.y / max(halfSize.y, 1.0), -1.0, 1.0);
                    col += half3(bodyGrad * 0.018);

                    float innerDepthShadow = smoothstep(0.50, 1.0, edgeT) * max(0.0, -ndl) * 0.04;
                    col *= half(1.0 - innerDepthShadow);

                    // Subtle adaptive glass tint for text legibility
                    col = mix(col, half3(u_tintColor.rgb), half(u_tintColor.a));

                    // Crisp, thin Top-Left & Bottom-Right corner highlights
                    float2 tlDir = normalize(float2(-0.72, -0.69));
                    float2 brDir = normalize(float2(0.72, 0.69));
                    float tlCorner = pow(max(0.0, dot(n, tlDir)), 3.6);
                    float brCorner = pow(max(0.0, dot(n, brDir)), 4.0);

                    float thinRim = smoothstep(2.0 * u_density, 0.0, distIn);
                    float innerSheen = smoothstep(5.0 * u_density, 0.0, distIn);

                    float highlight = thinRim * (0.09 + tlCorner * 0.68 + brCorner * 0.52)
                                    + innerSheen * (tlCorner * 0.13 + brCorner * 0.09);
                    col += half3(highlight);
                    col += half3(u_pressed * 0.12);

                    half outA = half(clamp(u_alpha, 0.0, 1.0));
                    return half4(clamp(col, 0.0, 1.0) * outA, outA);
                }
            """.trimIndent()
            runtimeShader = android.graphics.RuntimeShader(agsl)
        }
    }

    fun setBackdrop(newBackdrop: WallpaperGlassBackdrop?) {
        if (backdrop === newBackdrop) return
        backdrop = newBackdrop
        fallbackPaint.shader = newBackdrop?.frostedShader

        if (Build.VERSION.SDK_INT >= 33 && newBackdrop != null) {
            (runtimeShader as? android.graphics.RuntimeShader)?.apply {
                setInputShader("u_sharpBg", newBackdrop.bgShader)
                setInputShader("u_frostedBg", newBackdrop.frostedShader)
                setFloatUniform("u_alpha", 1.0f)
            }
        }
    }

    fun isReady(): Boolean = backdrop?.isValid() == true

    fun getBackdrop(): WallpaperGlassBackdrop? = backdrop

    private fun resolveFrostMixAmount(bd: WallpaperGlassBackdrop): Float {
        return if (bd.keyFrostPercent <= 0) 0f else (bd.keyFrostPercent / 15f).coerceIn(0.35f, 1.0f)
    }

    companion object {
        @JvmStatic
        fun computeOffsetInMainKeyboardFrame(view: View, outXY: FloatArray): Boolean {
            var x = 0f
            var y = 0f
            var cur: View? = view
            while (cur != null && cur.id != helium314.keyboard.latin.R.id.main_keyboard_frame) {
                x += cur.x
                y += cur.y
                val parent = cur.parent as? View
                if (parent != null) {
                    x -= parent.scrollX
                    y -= parent.scrollY
                }
                cur = parent
            }
            if (cur == null) return false
            outXY[0] = x
            outXY[1] = y
            return true
        }
    }

    private val tempPath = Path()

    fun drawLiquidGlassRect(
        canvas: Canvas,
        rect: RectF,
        originInFrameX: Float,
        originInFrameY: Float,
        cornerRadiusPx: Float,
        isSquircle: Boolean,
        isPressed: Boolean,
        isFunctional: Boolean,
        scale: Float = 1f,
        alpha: Float = 1f
    ): Boolean {
        val bd = backdrop
        if (bd == null || !bd.isValid() || rect.width() <= 1f || rect.height() <= 1f || alpha < 0.01f) return false

        val w = rect.width()
        val h = rect.height()

        // 1. Draw Depth Drop Shadow
        if (alpha >= 0.05f) {
            val shadowAlpha = if (isPressed) 13 else 26
            shadowPaint.alpha = (shadowAlpha * alpha).toInt()

            tempPath.reset()
            if (isSquircle) {
                SquircleKeyDrawable.buildSquirclePath(tempPath, rect.left, rect.top + 1.2f * density, rect.right, rect.bottom + 1.2f * density, cornerRadiusPx, SquircleKeyDrawable.DEFAULT_SMOOTHING)
            } else {
                tempPath.addRoundRect(rect.left, rect.top + 1.2f * density, rect.right, rect.bottom + 1.2f * density, cornerRadiusPx, cornerRadiusPx, Path.Direction.CW)
            }
            canvas.drawPath(tempPath, shadowPaint)
        }

        // 2. Draw Key Body
        tempPath.reset()
        if (isSquircle) {
            SquircleKeyDrawable.buildSquirclePath(tempPath, 0f, 0f, w, h, cornerRadiusPx, SquircleKeyDrawable.DEFAULT_SMOOTHING)
        } else {
            tempPath.addRoundRect(0f, 0f, w, h, cornerRadiusPx, cornerRadiusPx, Path.Direction.CW)
        }

        if (Build.VERSION.SDK_INT >= 33 && runtimeShader != null && canvas.isHardwareAccelerated) {
            val rs = runtimeShader as android.graphics.RuntimeShader
            rs.setFloatUniform("u_keyOrigin", originInFrameX, originInFrameY)
            rs.setFloatUniform("u_keySize", w, h)
            rs.setFloatUniform("u_keyScale", scale)
            rs.setFloatUniform("u_density", density)
            rs.setFloatUniform("u_cornerRadius", cornerRadiusPx)
            rs.setFloatUniform("u_bevelWidth", 7.5f * density)
            rs.setFloatUniform("u_refractionStrength", 7.5f * density)
            rs.setFloatUniform("u_dispersion", 1.0f * density)
            rs.setFloatUniform("u_frostAmount", resolveFrostMixAmount(bd))
            rs.setFloatUniform("u_pressed", if (isPressed) 1f else 0f)
            rs.setFloatUniform("u_alpha", alpha)

            val tintColor = Settings.getValues().mColors.get(ColorType.KEY_BACKGROUND)
            val tr = Color.red(tintColor) / 255f
            val tg = Color.green(tintColor) / 255f
            val tb = Color.blue(tintColor) / 255f
            val ta = if (isFunctional) 0.17f else 0.12f
            rs.setFloatUniform("u_tintColor", tr, tg, tb, ta)

            keyPaint.shader = rs

            canvas.save()
            canvas.translate(rect.left, rect.top)
            canvas.drawPath(tempPath, keyPaint)
            canvas.restore()
            return true
        }

        // Software / API < 33 fallback
        canvas.save()
        canvas.translate(rect.left - originInFrameX, rect.top - originInFrameY)
        tempPath.offset(originInFrameX, originInFrameY)
        fallbackPaint.color = Color.WHITE
        fallbackPaint.alpha = (255 * alpha).toInt().coerceIn(0, 255)
        fallbackPaint.shader = bd.frostedShader
        canvas.drawPath(tempPath, fallbackPaint)

        val tintColor = Settings.getValues().mColors.get(ColorType.KEY_BACKGROUND)
        val ta = (if (isFunctional) 0.17f else 0.12f) * alpha
        fallbackPaint.shader = null
        fallbackPaint.color = Color.argb((ta * 255).toInt(), Color.red(tintColor), Color.green(tintColor), Color.blue(tintColor))
        canvas.drawPath(tempPath, fallbackPaint)
        canvas.drawPath(tempPath, fallbackStrokePaint)
        tempPath.offset(-originInFrameX, -originInFrameY)
        canvas.restore()
        return true
    }

    @JvmOverloads
    fun drawLiquidGlassKey(
        canvas: Canvas,
        keyRect: RectF,
        keyOriginInFrameX: Float,
        keyOriginInFrameY: Float,
        keyAnimScale: Float,
        cornerRadiusPx: Float,
        isSquircle: Boolean,
        isPressed: Boolean,
        isFunctionalOrAction: Boolean,
        tintColor: Int,
        tlRadiusPx: Float = cornerRadiusPx,
        trRadiusPx: Float = cornerRadiusPx
    ) {
        val bd = backdrop
        if (bd == null || !bd.isValid()) return

        val w = keyRect.width()
        val h = keyRect.height()

        // 1. Draw Depth Drop Shadow
        val shadowAlpha = if (isPressed) 13 else 26
        shadowPaint.alpha = shadowAlpha

        tempPath.reset()
        if (isSquircle) {
            SquircleKeyDrawable.buildSquirclePath(tempPath, keyRect.left, keyRect.top + 1.2f * density, keyRect.right, keyRect.bottom + 1.2f * density, tlRadiusPx, trRadiusPx, cornerRadiusPx, cornerRadiusPx, SquircleKeyDrawable.DEFAULT_SMOOTHING)
        } else {
            tempPath.addRoundRect(keyRect.left, keyRect.top + 1.2f * density, keyRect.right, keyRect.bottom + 1.2f * density, cornerRadiusPx, cornerRadiusPx, Path.Direction.CW)
        }
        canvas.drawPath(tempPath, shadowPaint)

        // 2. Draw Key Body
        tempPath.reset()
        if (isSquircle) {
            SquircleKeyDrawable.buildSquirclePath(tempPath, keyRect.left, keyRect.top, keyRect.right, keyRect.bottom, tlRadiusPx, trRadiusPx, cornerRadiusPx, cornerRadiusPx, SquircleKeyDrawable.DEFAULT_SMOOTHING)
        } else {
            tempPath.addRoundRect(keyRect.left, keyRect.top, keyRect.right, keyRect.bottom, cornerRadiusPx, cornerRadiusPx, Path.Direction.CW)
        }

        if (Build.VERSION.SDK_INT >= 33 && runtimeShader != null && canvas.isHardwareAccelerated) {
            val rs = runtimeShader as android.graphics.RuntimeShader
            rs.setFloatUniform("u_keyOrigin", keyOriginInFrameX, keyOriginInFrameY)
            rs.setFloatUniform("u_keySize", w, h)
            rs.setFloatUniform("u_keyScale", keyAnimScale)
            rs.setFloatUniform("u_density", density)
            rs.setFloatUniform("u_cornerRadius", cornerRadiusPx)
            rs.setFloatUniform("u_bevelWidth", 7.5f * density)
            rs.setFloatUniform("u_refractionStrength", 7.5f * density)
            rs.setFloatUniform("u_dispersion", 1.0f * density)
            rs.setFloatUniform("u_frostAmount", resolveFrostMixAmount(bd))
            rs.setFloatUniform("u_pressed", if (isPressed) 1f else 0f)
            rs.setFloatUniform("u_alpha", 1.0f)

            val tr = Color.red(tintColor) / 255f
            val tg = Color.green(tintColor) / 255f
            val tb = Color.blue(tintColor) / 255f
            val ta = if (isFunctionalOrAction) 0.17f else 0.12f
            rs.setFloatUniform("u_tintColor", tr, tg, tb, ta)

            keyPaint.shader = rs

            canvas.save()
            canvas.translate(keyRect.left, keyRect.top)
            tempPath.offset(-keyRect.left, -keyRect.top)
            canvas.drawPath(tempPath, keyPaint)
            tempPath.offset(keyRect.left, keyRect.top)
            canvas.restore()
        } else {
            canvas.save()
            canvas.translate(keyRect.left - keyOriginInFrameX, keyRect.top - keyOriginInFrameY)
            tempPath.offset(keyOriginInFrameX - keyRect.left, keyOriginInFrameY - keyRect.top)

            fallbackPaint.color = Color.WHITE
            fallbackPaint.shader = bd.frostedShader
            canvas.drawPath(tempPath, fallbackPaint)

            val ta = if (isFunctionalOrAction) 0.17f else 0.12f
            fallbackPaint.color = Color.argb((ta * 255).toInt(), Color.red(tintColor), Color.green(tintColor), Color.blue(tintColor))
            fallbackPaint.shader = null
            canvas.drawPath(tempPath, fallbackPaint)

            if (isPressed) {
                fallbackPaint.color = Color.argb(30, 255, 255, 255)
                canvas.drawPath(tempPath, fallbackPaint)
            }
            canvas.drawPath(tempPath, fallbackStrokePaint)
            tempPath.offset(keyRect.left - keyOriginInFrameX, keyRect.top - keyOriginInFrameY)
            canvas.restore()
        }
    }
}

class LiveGlassLensRenderer(private val density: Float) {
    fun interface ContentDrawer {
        fun draw(canvas: Canvas)
    }

    private val keyNodes = ArrayList<Any>()
    private val keyShaders = ArrayList<Any>()
    private var revealNode: Any? = null
    private var revealShader: Any? = null

    private val tempRect = RectF()
    private val tempPath = Path()
    private val tempTransform = FloatArray(3)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        maskFilter = android.graphics.BlurMaskFilter(3.0f * density, android.graphics.BlurMaskFilter.Blur.NORMAL)
    }

    private fun createLiveShader(): Any {
        return if (Build.VERSION.SDK_INT >= 33) {
            android.graphics.RuntimeShader(LIVE_LENS_AGSL)
        } else {
            Any()
        }
    }

    fun drawBottomRowGlassKeys(
        canvas: Canvas,
        hostView: View,
        bottomRow: helium314.keyboard.keyboard.MainKeyboardView,
        underlayNode: Any,
        sharpBitmap: Bitmap?,
        frameOffsetX: Float,
        frameOffsetY: Float
    ): Boolean {
        val sv = Settings.getValues()
        if (Build.VERSION.SDK_INT < 33 || !canvas.isHardwareAccelerated || !sv.mWallpaperLiquidGlass) return false
        val keyboard = bottomRow.keyboard ?: return false
        val keys = keyboard.sortedKeys
        val isSquircle = helium314.keyboard.keyboard.KeyboardTheme.STYLE_SQUIRCLE == sv.mColors.themeStyle
        val isRounded = helium314.keyboard.keyboard.KeyboardTheme.STYLE_ROUNDED == sv.mColors.themeStyle
        val defaultRadiusPx = SquircleKeyDrawable.DEFAULT_CORNER_RADIUS_DP * density
        val tintColor = sv.mColors.get(ColorType.KEY_BACKGROUND)
        val tr = Color.red(tintColor) / 255f
        val tg = Color.green(tintColor) / 255f
        val tb = Color.blue(tintColor) / 255f
        val bd = helium314.keyboard.keyboard.KeyboardSwitcher.getInstance().mainKeyboardView?.getLiquidGlassRenderer()?.getBackdrop()
        val hasWallpaper = (bd != null && bd.isValid()) || (sharpBitmap != null && !sharpBitmap.isRecycled)
        val frostPct = sv.mWallpaperLiquidGlassFrosted.coerceIn(0, 100) / 100f
        val pad = kotlin.math.ceil(16f * density)
        val brX = bottomRow.x
        val brY = bottomRow.y

        var slot = 0
        for (key in keys) {
            if (key.isSpacer) continue
            bottomRow.getKeyVisualRect(key, tempRect)
            if (tempRect.width() <= 1f || tempRect.height() <= 1f) continue
            tempRect.offset(brX, brY)

            bottomRow.getKeySpringTransform(key, tempTransform)
            val s = tempTransform[0]
            val ox = tempTransform[1]
            val oy = tempTransform[2]
            if (ox != 0f || oy != 0f || kotlin.math.abs(s - 1f) > 0.001f) {
                val cx = tempRect.centerX() + ox
                val cy = tempRect.centerY() + oy
                val hw = tempRect.width() * 0.5f * s
                val hh = tempRect.height() * 0.5f * s
                tempRect.set(cx - hw, cy - hh, cx + hw, cy + hh)
            }

            val radius = if (isRounded) minOf(tempRect.width(), tempRect.height()) * 0.5f else defaultRadiusPx
            val isPressed = key.isPressed
            val isFunc = key.hasFunctionalBackground() || key.hasActionKeyBackground()

            shadowPaint.alpha = if (isPressed) 14 else 26
            tempPath.reset()
            if (isSquircle || isRounded) {
                SquircleKeyDrawable.buildSquirclePath(
                    tempPath, tempRect.left, tempRect.top + 1.2f * density,
                    tempRect.right, tempRect.bottom + 1.2f * density,
                    radius, SquircleKeyDrawable.DEFAULT_SMOOTHING
                )
            } else {
                tempPath.addRoundRect(
                    tempRect.left, tempRect.top + 1.2f * density,
                    tempRect.right, tempRect.bottom + 1.2f * density,
                    radius, radius, Path.Direction.CW
                )
            }
            canvas.drawPath(tempPath, shadowPaint)

            while (keyNodes.size <= slot) {
                keyNodes.add(android.graphics.RenderNode("LiveBottomGlassKey_${keyNodes.size}"))
                keyShaders.add(createLiveShader())
            }
            val node = keyNodes[slot] as android.graphics.RenderNode
            val rs = keyShaders[slot] as android.graphics.RuntimeShader
            slot++

            val nodeL = kotlin.math.floor((tempRect.left - pad).toDouble()).toInt()
            val nodeT = kotlin.math.floor((tempRect.top - pad).toDouble()).toInt()
            val nodeR = kotlin.math.ceil((tempRect.right + pad).toDouble()).toInt()
            val nodeB = kotlin.math.ceil((tempRect.bottom + pad).toDouble()).toInt()
            val nodeW = (nodeR - nodeL).coerceAtLeast(1)
            val nodeH = (nodeB - nodeT).coerceAtLeast(1)

            node.setPosition(0, 0, nodeW, nodeH)
            val rc = node.beginRecording()
            rc.translate(-nodeL.toFloat(), -nodeT.toFloat())
            if (bd != null && bd.isValid()) {
                val dst = Rect(
                    (-frameOffsetX).roundToInt(),
                    (-frameOffsetY).roundToInt(),
                    (-frameOffsetX + bd.frameW).roundToInt(),
                    (-frameOffsetY + bd.frameH).roundToInt()
                )
                rc.drawBitmap(bd.bgBitmap, null, dst, Paint(Paint.FILTER_BITMAP_FLAG))
            } else if (sharpBitmap != null && !sharpBitmap.isRecycled) {
                rc.drawBitmap(sharpBitmap, -frameOffsetX, -frameOffsetY, null)
            }
            rc.drawRenderNode(underlayNode as android.graphics.RenderNode)
            node.endRecording()

            rs.setFloatUniform("u_rect", tempRect.left - nodeL, tempRect.top - nodeT, tempRect.right - nodeL, tempRect.bottom - nodeT)
            rs.setFloatUniform("u_bounds", nodeW.toFloat(), nodeH.toFloat())
            rs.setFloatUniform("u_density", density)
            rs.setFloatUniform("u_cornerRadius", radius)
            rs.setFloatUniform("u_bevelWidth", 8.5f * density)
            rs.setFloatUniform("u_refractionStrength", 9.5f * density)
            rs.setFloatUniform("u_dispersion", 1.3f * density)
            rs.setFloatUniform("u_frostAmount", if (frostPct > 0f) (0.30f + 0.70f * frostPct) else 0f)
            rs.setFloatUniform("u_frostRadius", (frostPct * 7.5f) * density)
            rs.setFloatUniform("u_pressed", if (isPressed) 1f else 0f)
            rs.setFloatUniform("u_highlightStrength", 1.0f)
            rs.setFloatUniform("u_sweepGlow", 0.0f)
            val ta = if (hasWallpaper) (if (isFunc) 0.16f else 0.11f) else (if (isFunc) 0.24f else 0.18f)
            rs.setFloatUniform("u_tintColor", tr, tg, tb, ta)

            node.setRenderEffect(android.graphics.RenderEffect.createRuntimeShaderEffect(rs, "content"))

            canvas.save()
            canvas.translate(nodeL.toFloat(), nodeT.toFloat())
            canvas.drawRenderNode(node)
            canvas.restore()
        }
        return true
    }

    fun drawRevealGlassSheet(
        canvas: Canvas,
        width: Int,
        height: Int,
        revealRect: RectF,
        cornerRadiusPx: Float,
        progress: Float,
        backdropNode: Any?,
        sharpBitmap: Bitmap?,
        frameOffsetX: Float,
        frameOffsetY: Float,
        drawer: ContentDrawer
    ): Boolean {
        if (Build.VERSION.SDK_INT < 33 || !canvas.isHardwareAccelerated || !Settings.getValues().mWallpaperLiquidGlass || width <= 0 || height <= 0) return false
        if (revealRect.width() <= 1f || revealRect.height() <= 1f) return false

        if (revealNode == null) {
            revealNode = android.graphics.RenderNode("SpacebarRevealGlass")
            revealShader = createLiveShader()
        }
        val node = revealNode as android.graphics.RenderNode
        val rs = revealShader as android.graphics.RuntimeShader

        val t = progress.coerceIn(0f, 1f)
        val fadeToOpen = 1f - t * t
        val slideWave = kotlin.math.sin(t * Math.PI).toFloat()

        if (fadeToOpen > 0.02f) {
            shadowPaint.alpha = (28f * fadeToOpen).toInt()
            tempPath.reset()
            SquircleKeyDrawable.buildSquirclePath(
                tempPath, revealRect.left, revealRect.top + 1.5f * density,
                revealRect.right, revealRect.bottom + 1.5f * density,
                cornerRadiusPx, SquircleKeyDrawable.DEFAULT_SMOOTHING, true
            )
            canvas.drawPath(tempPath, shadowPaint)
        }

        val sv = Settings.getValues()
        val bd = helium314.keyboard.keyboard.KeyboardSwitcher.getInstance().mainKeyboardView?.getLiquidGlassRenderer()?.getBackdrop()
        val hasWallpaper = (bd != null && bd.isValid()) || (sharpBitmap != null && !sharpBitmap.isRecycled)
        val tintColor = sv.mColors.get(ColorType.KEY_BACKGROUND)
        val tr = Color.red(tintColor) / 255f
        val tg = Color.green(tintColor) / 255f
        val tb = Color.blue(tintColor) / 255f

        node.setPosition(0, 0, width, height)
        val rc = node.beginRecording()
        if (bd != null && bd.isValid()) {
            val dst = Rect(
                (-frameOffsetX).roundToInt(),
                (-frameOffsetY).roundToInt(),
                (-frameOffsetX + bd.frameW).roundToInt(),
                (-frameOffsetY + bd.frameH).roundToInt()
            )
            rc.drawBitmap(bd.bgBitmap, null, dst, Paint(Paint.FILTER_BITMAP_FLAG))
        } else if (sharpBitmap != null && !sharpBitmap.isRecycled) {
            rc.drawBitmap(sharpBitmap, -frameOffsetX, -frameOffsetY, null)
        }
        if (backdropNode != null) {
            rc.drawRenderNode(backdropNode as android.graphics.RenderNode)
        }
        drawer.draw(rc)
        node.endRecording()

        val frostPct = sv.mWallpaperLiquidGlassFrosted.coerceIn(0, 100) / 100f
        val bevelW = (7.5f * fadeToOpen + 19.0f * slideWave) * density
        val refractStr = (7.5f * fadeToOpen + 21.0f * slideWave) * density
        val dispStr = (1.0f * fadeToOpen + 2.6f * slideWave) * density
        val frostAmt = (frostPct * (1f - t) * (1f - t) + 0.16f * slideWave).coerceIn(0f, 0.85f)
        val frostRad = (frostPct * 5.0f + 1.8f * slideWave) * density
        val tintA = (if (hasWallpaper) 0.12f else 0.18f) * fadeToOpen

        rs.setFloatUniform("u_rect", revealRect.left, revealRect.top, revealRect.right, revealRect.bottom)
        rs.setFloatUniform("u_bounds", width.toFloat(), height.toFloat())
        rs.setFloatUniform("u_density", density)
        rs.setFloatUniform("u_cornerRadius", cornerRadiusPx)
        rs.setFloatUniform("u_bevelWidth", bevelW)
        rs.setFloatUniform("u_refractionStrength", refractStr)
        rs.setFloatUniform("u_dispersion", dispStr)
        rs.setFloatUniform("u_frostAmount", frostAmt)
        rs.setFloatUniform("u_frostRadius", frostRad)
        rs.setFloatUniform("u_pressed", 0f)
        rs.setFloatUniform("u_highlightStrength", fadeToOpen)
        rs.setFloatUniform("u_sweepGlow", slideWave * 1.15f)
        rs.setFloatUniform("u_tintColor", tr, tg, tb, tintA)

        node.setRenderEffect(android.graphics.RenderEffect.createRuntimeShaderEffect(rs, "content"))
        canvas.drawRenderNode(node)
        return true
    }

    companion object {
        private val LIVE_LENS_AGSL = """
            uniform shader content;
            uniform float4 u_rect;
            uniform float2 u_bounds;
            uniform float u_density;
            uniform float u_cornerRadius;
            uniform float u_bevelWidth;
            uniform float u_refractionStrength;
            uniform float u_dispersion;
            uniform float u_frostAmount;
            uniform float u_frostRadius;
            uniform float u_pressed;
            uniform float u_highlightStrength;
            uniform float u_sweepGlow;
            uniform float4 u_tintColor;

            float sdSquircle(float2 p, float2 b, float r) {
                float2 q = abs(p) - (b - float2(r));
                float outside = 0.0;
                if (q.x > 0.0 || q.y > 0.0) {
                    float2 m = max(q, 0.0) + float2(0.0001);
                    outside = pow(pow(m.x, 2.6) + pow(m.y, 2.6), 1.0 / 2.6);
                }
                return outside + min(max(q.x, q.y), 0.0) - r;
            }

            float2 calcNormal(float2 p, float2 b, float r) {
                float eps = 1.0;
                float dx = sdSquircle(p + float2(eps, 0.0), b, r) - sdSquircle(p - float2(eps, 0.0), b, r);
                float dy = sdSquircle(p + float2(0.0, eps), b, r) - sdSquircle(p - float2(0.0, eps), b, r);
                float2 g = float2(dx, dy);
                float len = length(g);
                return (len > 0.0001) ? (g / len) : float2(0.0, -1.0);
            }

            half4 sampleClamped(float2 uv) {
                return content.eval(clamp(uv, float2(0.5), u_bounds - float2(0.5)));
            }

            half4 main(float2 fragCoord) {
                float2 halfSize = (u_rect.zw - u_rect.xy) * 0.5;
                float2 center = (u_rect.xy + u_rect.zw) * 0.5;
                float2 p = fragCoord - center;
                float r = min(u_cornerRadius, min(halfSize.x, halfSize.y));

                float d = sdSquircle(p, halfSize, r);
                float aa = 1.0 - smoothstep(-0.75, 0.75, d);
                if (aa <= 0.001) return half4(0.0);

                float distIn = max(0.0, -d);
                float edgeT = (u_bevelWidth > 0.5) ? clamp(1.0 - distIn / u_bevelWidth, 0.0, 1.0) : 0.0;
                float lensSlope = edgeT * edgeT * (0.42 + 0.58 * edgeT);
                float2 n = calcNormal(p, halfSize, r);

                float2 centerBend = (p / max(halfSize, float2(1.0))) * (u_refractionStrength * 0.04);
                float2 refractOffset = -n * (lensSlope * u_refractionStrength) - centerBend;
                float2 dispOffset = -n * (lensSlope * u_dispersion);

                float2 uvG = fragCoord + refractOffset;
                half4 sG = sampleClamped(uvG);
                half4 sharpCol;
                if (u_dispersion > 0.05 && lensSlope > 0.01) {
                    half4 sR = sampleClamped(uvG + dispOffset);
                    half4 sB = sampleClamped(uvG - dispOffset);
                    sharpCol = half4(sR.r, sG.g, sB.b, max(sG.a, max(sR.a, sB.a)));
                } else {
                    sharpCol = sG;
                }

                float localFrost = clamp(u_frostAmount * (1.0 - 0.30 * lensSlope), 0.0, 1.0);
                half4 col = sharpCol;
                if (localFrost > 0.01 && u_frostRadius > 0.5) {
                    float fr = u_frostRadius;
                    float frIn = fr * 0.55;
                    half4 acc = sharpCol * 2.0;
                    acc += sampleClamped(uvG + float2( fr,  0.0));
                    acc += sampleClamped(uvG + float2(-fr,  0.0));
                    acc += sampleClamped(uvG + float2( 0.0,  fr));
                    acc += sampleClamped(uvG + float2( 0.0, -fr));
                    acc += sampleClamped(uvG + float2( frIn,  frIn)) * 1.5;
                    acc += sampleClamped(uvG + float2(-frIn,  frIn)) * 1.5;
                    acc += sampleClamped(uvG + float2( frIn, -frIn)) * 1.5;
                    acc += sampleClamped(uvG + float2(-frIn, -frIn)) * 1.5;
                    half4 frostCol = acc / 12.0;
                    col = mix(sharpCol, frostCol, half(localFrost));
                }

                float bodyGrad = clamp(-p.y / max(halfSize.y, 1.0), -1.0, 1.0);
                col.rgb += half3(bodyGrad * 0.016 * u_highlightStrength) * col.a;

                float tintA = u_tintColor.a;
                half3 outRgb = half3(u_tintColor.rgb) * half(tintA) + col.rgb * half(1.0 - tintA);
                half outA = half(tintA) + col.a * half(1.0 - tintA);

                if (u_highlightStrength > 0.01) {
                    float2 tlDir = normalize(float2(-0.72, -0.69));
                    float2 brDir = normalize(float2(0.72, 0.69));
                    float tlCorner = pow(max(0.0, dot(n, tlDir)), 3.6);
                    float brCorner = pow(max(0.0, dot(n, brDir)), 4.0);

                    float thinRim = smoothstep(2.0 * u_density, 0.0, distIn);
                    float innerSheen = smoothstep(5.5 * u_density, 0.0, distIn);
                    float topSweep = pow(max(0.0, -n.y), 1.8) * smoothstep(8.0 * u_density, 0.0, distIn) * u_sweepGlow;

                    float hl = (thinRim * (0.09 + tlCorner * 0.68 + brCorner * 0.52)
                             + innerSheen * (tlCorner * 0.13 + brCorner * 0.09)
                             + topSweep * 0.48) * u_highlightStrength;
                    outRgb = clamp(outRgb + half3(hl), 0.0, 1.0);
                    outA = max(outA, half(clamp(hl, 0.0, 1.0)));
                }

                if (u_pressed > 0.01) {
                    outRgb = clamp(outRgb + half3(u_pressed * 0.12), 0.0, 1.0);
                    outA = max(outA, half(u_pressed * 0.18));
                }

                outRgb = min(outRgb, half3(outA));
                return half4(outRgb * half(aa), outA * half(aa));
            }
        """.trimIndent()

        @JvmStatic
        fun createClipboardCardDrawable(view: View): android.graphics.drawable.Drawable {
            val dm = view.resources.displayMetrics
            val cornerRadiusPx = android.util.TypedValue.applyDimension(
                android.util.TypedValue.COMPLEX_UNIT_DIP, 12f, dm
            )
            val themeColors = Settings.getValues().mColors
            val bgColor = themeColors.get(ColorType.KEY_BACKGROUND)
            val alpha = (255 * themeColors.keyBorderOpacity).toInt().coerceIn(90, 255)
            val fallbackBg = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                cornerRadius = cornerRadiusPx
                setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(bgColor, alpha))
            }

            return object : android.graphics.drawable.Drawable() {
                private val rectF = RectF()
                private val offset = FloatArray(2)
                private var isPressedState = false

                override fun isStateful(): Boolean = true

                override fun onStateChange(state: IntArray): Boolean {
                    val pressed = state.contains(android.R.attr.state_pressed)
                    if (pressed != isPressedState) {
                        isPressedState = pressed
                        invalidateSelf()
                        return true
                    }
                    return false
                }

                override fun draw(canvas: Canvas) {
                    val b = bounds
                    if (b.width() <= 0 || b.height() <= 0) return
                    val sv = Settings.getValues()
                    val renderer = helium314.keyboard.keyboard.KeyboardSwitcher.getInstance().mainKeyboardView?.getLiquidGlassRenderer()
                    if (sv.mWallpaperLiquidGlass && renderer != null && renderer.isReady()
                        && LiquidGlassKeyRenderer.computeOffsetInMainKeyboardFrame(view, offset)
                    ) {
                        rectF.set(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat())
                        val isSquircle = helium314.keyboard.keyboard.KeyboardTheme.STYLE_SQUIRCLE == sv.mColors.themeStyle
                        if (renderer.drawLiquidGlassRect(
                                canvas, rectF, offset[0] + b.left, offset[1] + b.top,
                                cornerRadiusPx, isSquircle, isPressedState, false, 1f, 1f
                            )
                        ) {
                            return
                        }
                    }
                    fallbackBg.bounds = b
                    fallbackBg.draw(canvas)
                }

                override fun setAlpha(alpha: Int) { fallbackBg.alpha = alpha }
                override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) { fallbackBg.colorFilter = colorFilter }
                @Suppress("DEPRECATION")
                override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
            }
        }
    }
}
