package helium314.keyboard.latin.utils

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Matrix
import helium314.keyboard.latin.settings.SettingsValues
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.TypedValue
import android.view.View
import android.view.ViewOutlineProvider
import helium314.keyboard.latin.R

fun applyBottomGradientBlur(view: View, bottomBarHeightPx: Int, maxBlurDp: Float = 10f) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val updateEffect: (Int) -> Unit = { height ->
            if (height > 0) {
                val maxBlurPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, maxBlurDp, view.resources.displayMetrics)
                val transitionAboveBarPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 18f, view.resources.displayMetrics)
                val blurStartY = (height - bottomBarHeightPx - transitionAboveBarPx).coerceAtLeast(0f)
                val blurEndY = (height - bottomBarHeightPx * 0.25f).coerceAtLeast(blurStartY + 1f)

                val agsl = """
                    uniform shader content;
                    uniform float u_blurStartY;
                    uniform float u_blurEndY;
                    uniform float u_maxBlurPx;

                    half4 main(float2 fragCoord) {
                        float t = smoothstep(u_blurStartY, u_blurEndY, fragCoord.y);
                        if (t <= 0.001) return content.eval(fragCoord);

                        float r = t * u_maxBlurPx;

                        half4 color = content.eval(fragCoord);
                        color += content.eval(fragCoord + float2(0.0, r * 0.5));
                        color += content.eval(fragCoord + float2(r * 0.353, r * 0.353));
                        color += content.eval(fragCoord + float2(r * 0.5, 0.0));
                        color += content.eval(fragCoord + float2(r * 0.353, -r * 0.353));
                        color += content.eval(fragCoord + float2(0.0, -r * 0.5));
                        color += content.eval(fragCoord + float2(-r * 0.353, -r * 0.353));
                        color += content.eval(fragCoord + float2(-r * 0.5, 0.0));
                        color += content.eval(fragCoord + float2(-r * 0.353, r * 0.353));

                        color += content.eval(fragCoord + float2(0.0, r));
                        color += content.eval(fragCoord + float2(r * 0.707, r * 0.707));
                        color += content.eval(fragCoord + float2(r, 0.0));
                        color += content.eval(fragCoord + float2(r * 0.707, -r * 0.707));
                        color += content.eval(fragCoord + float2(0.0, -r));
                        color += content.eval(fragCoord + float2(-r * 0.707, -r * 0.707));
                        color += content.eval(fragCoord + float2(-r, 0.0));
                        color += content.eval(fragCoord + float2(-r * 0.707, r * 0.707));

                        color /= 17.0;

                        half alphaScale = half(1.0 - t * 0.18);
                        return color * alphaScale;
                    }
                """

                val shader = android.graphics.RuntimeShader(agsl)
                shader.setFloatUniform("u_blurStartY", blurStartY)
                shader.setFloatUniform("u_blurEndY", blurEndY)
                shader.setFloatUniform("u_maxBlurPx", maxBlurPx)

                view.setRenderEffect(android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "content"))
            }
        }

        updateEffect(view.height)

        val tagKey = R.id.emoji_pager
        if (view.getTag(tagKey) == null) {
            val listener = View.OnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
                val newHeight = bottom - top
                val oldHeight = oldBottom - oldTop
                if (newHeight != oldHeight) {
                    updateEffect(newHeight)
                }
            }
            view.addOnLayoutChangeListener(listener)
            view.setTag(tagKey, listener)
        }
    }
}

fun attachLiquidGlassOutlineProvider(view: View, cornerRadiusDp: Float = 24f) {
    val cornerRadiusPx = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, cornerRadiusDp, view.resources.displayMetrics
    )
    view.outlineProvider = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            val left = 0
            val top = 0
            val right = view.width
            val bottom = view.height
            outline.setRoundRect(
                left, top, right, (bottom + cornerRadiusPx).toInt(), cornerRadiusPx
            )
        }
    }
    view.clipToOutline = true
    view.invalidateOutline()
}

fun applyLiquidGlassBackground(
    view: View,
    cornerRadiusDp: Float = 24f,
    blurRadius: Int,
    fillColor: Int,
    fillOpacity: Float,
    highlightSizeDp: Int = 3,
    highlightOpacity: Float = 0.35f,
    highlightBlendMode: String = "normal",
    highlightColor: Int = 0xFFFFFFFF.toInt(),
    highlightBlurDp: Int = 6
) {
    val liquidGlassDrawable = LiquidGlassDrawable(
        view.context, cornerRadiusDp, fillColor, fillOpacity,
        highlightSizeDp, highlightOpacity, highlightBlendMode, highlightColor, highlightBlurDp
    )
    view.background = liquidGlassDrawable
}

fun createPopupGlassDrawable(
    context: Context,
    settings: helium314.keyboard.latin.settings.SettingsValues,
    cornerRadiusDp: Float = 10f
): Drawable {
    val cornerRadiusPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, cornerRadiusDp, context.resources.displayMetrics)
    val strokeWidthPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 1f, context.resources.displayMetrics).toInt()

    val drawable = GradientDrawable()
    drawable.shape = GradientDrawable.RECTANGLE
    drawable.cornerRadius = cornerRadiusPx

    val fillColor = settings.mGlassFillColor
    val fillOpacity = settings.mGlassFillOpacity / 100f
    val highlightColor = settings.mGlassHighlightColor
    val highlightOpacity = settings.mGlassHighlightOpacity / 100f

    val baseAlpha = (fillOpacity * 255).toInt()
    val r = Color.red(fillColor)
    val g = Color.green(fillColor)
    val b = Color.blue(fillColor)

    drawable.setColor(Color.argb(baseAlpha, r, g, b))

    val strokeAlpha = (highlightOpacity * 255).toInt()
    val strokeColor = Color.argb(
        strokeAlpha,
        Color.red(highlightColor),
        Color.green(highlightColor),
        Color.blue(highlightColor)
    )
    drawable.setStroke(if (strokeWidthPx > 0) strokeWidthPx else 1, strokeColor)

    return drawable
}

class RoundedTopBlurDrawable(context: Context, cornerRadiusDp: Float = 24f) : GradientDrawable() {
    private val cornerRadiusPx: Float = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, cornerRadiusDp, context.resources.displayMetrics
    )

    @Volatile var floatingBounds: Rect? = null
    var allCornersRounded: Boolean = false
        set(value) {
            field = value
            if (value) {
                cornerRadii = floatArrayOf(cornerRadiusPx, cornerRadiusPx, cornerRadiusPx, cornerRadiusPx, cornerRadiusPx, cornerRadiusPx, cornerRadiusPx, cornerRadiusPx)
            } else {
                cornerRadii = floatArrayOf(cornerRadiusPx, cornerRadiusPx, cornerRadiusPx, cornerRadiusPx, 0f, 0f, 0f, 0f)
            }
            invalidateSelf()
        }

    fun setFloatingMask(rect: Rect?, isFloating: Boolean = false) {
        floatingBounds = rect?.let { Rect(it) }
        allCornersRounded = isFloating
        invalidateSelf()
    }

    init {
        shape = RECTANGLE
        setColor(Color.TRANSPARENT)
        cornerRadii = floatArrayOf(cornerRadiusPx, cornerRadiusPx, cornerRadiusPx, cornerRadiusPx, 0f, 0f, 0f, 0f)
    }

    override fun getOutline(outline: Outline) {
        val fb = floatingBounds
        if (fb != null) {
            outline.setRoundRect(fb.left, fb.top, fb.right, fb.bottom, cornerRadiusPx)
            outline.alpha = 1f
        } else {
            val b = bounds
            val right = if (b.width() > 0) b.right else 1000
            val bottom = if (b.height() > 0) b.bottom else 1000
            if (allCornersRounded) {
                outline.setRoundRect(b.left, b.top, right, if (b.height() > 0) b.bottom else bottom, cornerRadiusPx)
            } else {
                outline.setRoundRect(b.left, b.top, right, bottom, cornerRadiusPx)
            }
            outline.alpha = 1f
        }
    }

    @Deprecated("Deprecated in Java", ReplaceWith("PixelFormat.TRANSLUCENT", "android.graphics.PixelFormat"))
    override fun getOpacity(): Int {
        return PixelFormat.TRANSLUCENT
    }
}

@Volatile var suppressWindowBlurForTransition: Boolean = false

fun updateWindowBlurMaskForFloating(view: View) {
    val roundedTopBlurDrawable = view.rootView.background as? RoundedTopBlurDrawable
    val settingsValues = helium314.keyboard.latin.settings.Settings.getValues()
    val isFloating = settingsValues?.mIsFloatingKeyboard == true
    val hasCustomWallpaper = helium314.keyboard.latin.settings.Settings.hasActiveUserBackgroundImage(view.context)
    val blurRadius = if (suppressWindowBlurForTransition || hasCustomWallpaper) 0 else (settingsValues?.mGlassBlurRadius ?: 0)
    if (isFloating) {
        val mainKeyboardFrame = view.rootView.findViewById<View>(R.id.main_keyboard_frame) ?: return
        val loc = IntArray(2)
        mainKeyboardFrame.getLocationInWindow(loc)
        val rect = Rect(loc[0], loc[1], loc[0] + mainKeyboardFrame.width, loc[1] + mainKeyboardFrame.height)
        if (roundedTopBlurDrawable != null) {
            roundedTopBlurDrawable.setFloatingMask(rect, true)
            view.rootView.invalidateOutline()
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            var w = (view.context as? android.inputmethodservice.InputMethodService)?.window?.window
            if (w == null && view.context is android.content.ContextWrapper) {
                w = ((view.context as android.content.ContextWrapper).baseContext as? android.inputmethodservice.InputMethodService)?.window?.window
            }
            if (w != null) {
                w.setBackgroundBlurRadius(blurRadius)
            }
        }
    } else {
        if (roundedTopBlurDrawable != null) {
            roundedTopBlurDrawable.setFloatingMask(null, false)
            view.rootView.invalidateOutline()
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            var w = (view.context as? android.inputmethodservice.InputMethodService)?.window?.window
            if (w == null && view.context is android.content.ContextWrapper) {
                w = ((view.context as android.content.ContextWrapper).baseContext as? android.inputmethodservice.InputMethodService)?.window?.window
            }
            if (w != null) {
                w.setBackgroundBlurRadius(blurRadius)
            }
        }
    }
}

class LiquidGlassDrawable(
    context: Context,
    cornerRadiusDp: Float = 24f,
    private val fillColor: Int = 0xFF1E1E1E.toInt(),
    private val fillOpacity: Float = 0.35f,
    private val highlightSizeDp: Int = 3,
    private val highlightOpacity: Float = 0.35f,
    private val highlightBlendMode: String = "normal",
    private val highlightColor: Int = 0xFFFFFFFF.toInt(),
    private val highlightBlurDp: Int = 6
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cornerRadiusPx: Float = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, cornerRadiusDp, context.resources.displayMetrics
    )

    private val fallbackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb((fillOpacity * 255).toInt(), Color.red(fillColor), Color.green(fillColor), Color.blue(fillColor))
        style = Paint.Style.FILL
    }
    private val fallbackStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, highlightSizeDp.toFloat(), context.resources.displayMetrics)
        if (highlightBlurDp > 0) {
            maskFilter = android.graphics.BlurMaskFilter(
                TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, highlightBlurDp.toFloat(), context.resources.displayMetrics),
                android.graphics.BlurMaskFilter.Blur.NORMAL
            )
        }
    }

    private var runtimeShader: RuntimeShader? = null
    private val blendModeInt = when (highlightBlendMode) {
        "add" -> 1
        "screen" -> 2
        "overlay" -> 3
        "soft_light" -> 4
        else -> 0
    }
    private val displayMetrics = context.resources.displayMetrics

    init {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val agsl = """
                uniform float2 resolution;
                uniform float radius;
                uniform half3 u_fillColor;
                uniform half u_fillAlpha;
                uniform float u_dp;
                uniform float u_hlSize;
                uniform float u_hlBlur;
                uniform float u_hlOpacity;
                uniform half3 u_hlColor;
                uniform int u_blendMode;

                float sdRoundedTopBox(float2 p, float2 size, float r) {
                    float2 center = size * 0.5;
                    float2 q = p - center;
                    float currentRadius = (q.y < 0.0) ? r : 0.0;
                    float2 d = abs(q) - (center - currentRadius);
                    return min(max(d.x, d.y), 0.0) + length(max(d, 0.0)) - currentRadius;
                }

                float2 getNormal(float2 p, float2 size, float r) {
                    float2 eps = float2(0.5, 0.0);
                    float nx = sdRoundedTopBox(p + eps.xy, size, r) - sdRoundedTopBox(p - eps.xy, size, r);
                    float ny = sdRoundedTopBox(p + eps.yx, size, r) - sdRoundedTopBox(p - eps.yx, size, r);
                    float2 g = float2(nx, ny);
                    float len = length(g);
                    return len > 0.0001 ? (g / len) : float2(0.0, -1.0);
                }

                half3 applyBlend(half3 base, half3 blend, int mode) {
                    if (mode == 0) return blend;
                    if (mode == 1) return clamp(base + blend, 0.0, 1.0);
                    if (mode == 2) return 1.0 - (1.0 - base) * (1.0 - blend);
                    if (mode == 3) {
                        return half3(
                            base.r < 0.5 ? (2.0 * base.r * blend.r) : (1.0 - 2.0 * (1.0 - base.r) * (1.0 - blend.r)),
                            base.g < 0.5 ? (2.0 * base.g * blend.g) : (1.0 - 2.0 * (1.0 - base.g) * (1.0 - blend.g)),
                            base.b < 0.5 ? (2.0 * base.b * blend.b) : (1.0 - 2.0 * (1.0 - base.b) * (1.0 - blend.b))
                        );
                    }
                    if (mode == 4) {
                        return half3(
                            blend.r < 0.5 ? (base.r - (1.0 - 2.0 * blend.r) * base.r * (1.0 - base.r)) : (base.r + (2.0 * blend.r - 1.0) * (sqrt(max(half(0.0), base.r)) - base.r)),
                            blend.g < 0.5 ? (base.g - (1.0 - 2.0 * blend.g) * base.g * (1.0 - base.g)) : (base.g + (2.0 * blend.g - 1.0) * (sqrt(max(half(0.0), base.g)) - base.g)),
                            blend.b < 0.5 ? (base.b - (1.0 - 2.0 * blend.b) * base.b * (1.0 - base.b)) : (base.b + (2.0 * blend.b - 1.0) * (sqrt(max(half(0.0), base.b)) - base.b))
                        );
                    }
                    return blend;
                }

                half4 main(float2 fragCoord) {
                    float d = sdRoundedTopBox(fragCoord, resolution, radius);
                    float distFromEdge = max(0.0, -d);
                    float bottomFade = smoothstep(0.0, 14.0 * u_dp, resolution.y - fragCoord.y);

                    float2 uv = fragCoord / max(resolution, float2(1.0));

                    float topSheen = pow(clamp(1.0 - uv.y, 0.0, 1.0), 2.2) * 0.09 + pow(clamp(1.0 - uv.x, 0.0, 1.0), 2.5) * clamp(1.0 - uv.y, 0.0, 1.0) * 0.04;

                    float hairlineRim = smoothstep(1.35 * u_dp, 0.0, distFromEdge);
                    float2 normal = getNormal(fragCoord, resolution, radius);

                    float sideWrap = clamp(1.0 - uv.y * 0.85, 0.15, 1.0);
                    float rimDir = max(0.0, -normal.y) * 1.0 + abs(normal.x) * sideWrap * 0.72;
                    float hairlineStrength = hairlineRim * rimDir * u_hlOpacity * 0.85 * bottomFade;

                    float outerEdge = (u_hlSize + max(1.0, u_hlBlur)) * u_dp;
                    float innerEdge = max(0.0, (u_hlSize - u_hlBlur * 0.35)) * u_dp;
                    float innerBevel = smoothstep(outerEdge, innerEdge, distFromEdge);

                    float bevelDir = max(0.0, -normal.y) * 0.9 + abs(normal.x) * clamp(1.0 - uv.y * 1.15, 0.0, 1.0) * 0.45;
                    float innerBevelStrength = innerBevel * bevelDir * u_hlOpacity * 0.42 * bottomFade;

                    float grain = (fract(sin(dot(fragCoord, float2(12.9898, 78.233))) * 43758.5453) - 0.5) * 0.016;

                    float hlStrength = clamp(hairlineStrength + innerBevelStrength + topSheen * u_hlOpacity, 0.0, 1.0);

                    half3 blendedHl = applyBlend(u_fillColor, u_hlColor, u_blendMode);
                    half3 outRgb = clamp(mix(u_fillColor, blendedHl, half(hlStrength)) + half(grain), 0.0, 1.0);

                    half outAlpha = clamp(u_fillAlpha + half(hairlineStrength * 0.75 + innerBevelStrength * 0.35 + topSheen * 0.15), 0.0, 1.0);

                    return half4(outRgb * outAlpha, outAlpha);
                }
            """
            runtimeShader = RuntimeShader(agsl)
            runtimeShader?.setFloatUniform("u_fillColor", Color.red(fillColor) / 255f, Color.green(fillColor) / 255f, Color.blue(fillColor) / 255f)
            runtimeShader?.setFloatUniform("u_fillAlpha", fillOpacity)
            runtimeShader?.setFloatUniform("u_dp", TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 1f, displayMetrics))
            runtimeShader?.setFloatUniform("u_hlSize", highlightSizeDp.toFloat())
            runtimeShader?.setFloatUniform("u_hlBlur", highlightBlurDp.toFloat())
            runtimeShader?.setFloatUniform("u_hlOpacity", highlightOpacity)
            runtimeShader?.setFloatUniform("u_hlColor", Color.red(highlightColor) / 255f, Color.green(highlightColor) / 255f, Color.blue(highlightColor) / 255f)
            runtimeShader?.setIntUniform("u_blendMode", blendModeInt)
            paint.shader = runtimeShader
        }
    }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runtimeShader?.setFloatUniform("resolution", bounds.width().toFloat(), bounds.height().toFloat())
            runtimeShader?.setFloatUniform("radius", cornerRadiusPx)
        } else {
            fallbackStrokePaint.shader = LinearGradient(
                0f, 0f, 0f, cornerRadiusPx * 3f,
                intArrayOf(Color.argb((highlightOpacity * 255).toInt(), Color.red(highlightColor), Color.green(highlightColor), Color.blue(highlightColor)), Color.TRANSPARENT),
                null,
                Shader.TileMode.CLAMP
            )
        }
    }

    override fun draw(canvas: Canvas) {
        val bounds = bounds
        if (bounds.width() <= 0 || bounds.height() <= 0) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && canvas.isHardwareAccelerated) {
            val rect = RectF(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat() + cornerRadiusPx)
            canvas.drawRoundRect(rect, cornerRadiusPx, cornerRadiusPx, paint)
        } else {
            if (fallbackStrokePaint.shader == null) {
                val gradHeight = if (bounds.height() > 0) bounds.height().toFloat() else cornerRadiusPx * 3f
                fallbackStrokePaint.shader = LinearGradient(
                    0f, 0f, 0f, gradHeight,
                    intArrayOf(Color.argb((highlightOpacity * 255).toInt(), Color.red(highlightColor), Color.green(highlightColor), Color.blue(highlightColor)), Color.TRANSPARENT),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
            val rect = RectF(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat())
            val path = android.graphics.Path().apply {
                addRoundRect(rect, floatArrayOf(cornerRadiusPx, cornerRadiusPx, cornerRadiusPx, cornerRadiusPx, 0f, 0f, 0f, 0f), android.graphics.Path.Direction.CW)
            }
            canvas.drawPath(path, fallbackPaint)

            val strokeRect = RectF(
                bounds.left.toFloat() + fallbackStrokePaint.strokeWidth / 2f,
                bounds.top.toFloat() + fallbackStrokePaint.strokeWidth / 2f,
                bounds.right.toFloat() - fallbackStrokePaint.strokeWidth / 2f,
                bounds.bottom.toFloat() + cornerRadiusPx - fallbackStrokePaint.strokeWidth / 2f
            )
            val strokePath = android.graphics.Path().apply {
                addRoundRect(strokeRect, floatArrayOf(cornerRadiusPx, cornerRadiusPx, cornerRadiusPx, cornerRadiusPx, 0f, 0f, 0f, 0f), android.graphics.Path.Direction.CW)
            }
            canvas.drawPath(strokePath, fallbackStrokePaint)
        }
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        fallbackPaint.alpha = alpha
        fallbackStrokePaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        fallbackPaint.colorFilter = colorFilter
        fallbackStrokePaint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java", ReplaceWith("PixelFormat.TRANSLUCENT", "android.graphics.PixelFormat"))
    override fun getOpacity(): Int {
        return PixelFormat.TRANSLUCENT
    }
}

fun createBlurredPopupBackdrop(
    sourceView: View,
    popupXInWindow: Int,
    popupYInWindow: Int,
    popupWidth: Int,
    popupHeight: Int,
    settings: SettingsValues,
    cornerRadiusDp: Float = 11f
): Drawable {
    val cornerRadiusPx = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, cornerRadiusDp, sourceView.resources.displayMetrics
    )

    // Layer 0: Dark translucent glass base
    val baseLayer = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = cornerRadiusPx
        val fillColor = settings.mGlassFillColor
        val alpha = ((settings.mGlassFillOpacity / 100f).coerceIn(0.45f, 0.70f) * 255).toInt()
        setColor(Color.argb(alpha, Color.red(fillColor), Color.green(fillColor), Color.blue(fillColor)))
    }

    // Layer 1: Transparent-background blurred keys snapshot
    val blurredKeysLayer = BlurredKeysLayerDrawable(
        sourceView, popupXInWindow, popupYInWindow, popupWidth, popupHeight, settings, cornerRadiusDp
    )

    // Layer 2: Crisp glass rim stroke
    val rimLayer = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = cornerRadiusPx
        setColor(Color.TRANSPARENT)
        val strokeWidth = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 1f, sourceView.resources.displayMetrics).toInt()
        setStroke(strokeWidth, 0x40FFFFFF)
    }

    return android.graphics.drawable.LayerDrawable(arrayOf(baseLayer, blurredKeysLayer, rimLayer))
}

fun recycleBlurredPopupBackdrop(drawable: Drawable?) {
    if (drawable is android.graphics.drawable.LayerDrawable) {
        for (i in 0 until drawable.numberOfLayers) {
            val layer = drawable.getDrawable(i)
            if (layer is BlurredKeysLayerDrawable) {
                layer.recycle()
            }
        }
    }
}

class BlurredKeysLayerDrawable(
    private val sourceView: View,
    private val popupXInWindow: Int,
    private val popupYInWindow: Int,
    private val popupWidth: Int,
    private val popupHeight: Int,
    private val settings: SettingsValues,
    cornerRadiusDp: Float
) : Drawable() {

    private val cornerRadiusPx = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, cornerRadiusDp, sourceView.resources.displayMetrics
    )

    private var bitmap: Bitmap? = null
    private val shaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isFilterBitmap = true
        alpha = 140
    }

    init {
        captureAndBlur()
    }

    private fun captureAndBlur() {
        val scale = 0.5f
        val scaledWidth = (popupWidth * scale).toInt().coerceAtLeast(4)
        val scaledHeight = (popupHeight * scale).toInt().coerceAtLeast(4)

        val location = IntArray(2)
        sourceView.getLocationInWindow(location)
        val relX = popupXInWindow - location[0]
        val relY = popupYInWindow - location[1]

        bitmap = Bitmap.createBitmap(scaledWidth, scaledHeight, Bitmap.Config.ARGB_8888)
        bitmap?.let { bmp ->
            val canvas = Canvas(bmp)
            canvas.drawColor(Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR)

            val bg = sourceView.background
            sourceView.background = null
            canvas.scale(scale, scale)
            canvas.translate(-relX.toFloat(), -relY.toFloat())
            sourceView.draw(canvas)
            sourceView.background = bg

            val radius = (settings.mGlassBlurRadius * 0.16f).toInt().coerceIn(3, 6)
            fastBoxBlur(bmp, radius)
            fastBoxBlur(bmp, radius) // 2-pass

            val shader = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            val matrix = Matrix()
            matrix.postScale(popupWidth.toFloat() / bmp.width.toFloat(), popupHeight.toFloat() / bmp.height.toFloat())
            shader.setLocalMatrix(matrix)
            shaderPaint.shader = shader
        }
    }

    private fun fastBoxBlur(bmp: Bitmap, radius: Int) {
        val w = bmp.width
        val h = bmp.height
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)

        val aPixels = IntArray(w * h)
        val rPixels = IntArray(w * h)
        val gPixels = IntArray(w * h)
        val bPixels = IntArray(w * h)

        for (i in 0 until w * h) {
            val c = pixels[i]
            aPixels[i] = Color.alpha(c)
            rPixels[i] = Color.red(c)
            gPixels[i] = Color.green(c)
            bPixels[i] = Color.blue(c)
        }

        val outA = IntArray(w * h)
        val outR = IntArray(w * h)
        val outG = IntArray(w * h)
        val outB = IntArray(w * h)

        // Horizontal blur
        for (y in 0 until h) {
            var sumA = 0
            var sumR = 0
            var sumG = 0
            var sumB = 0
            val limit = Math.min(w, radius + 1)
            for (i in 0 until limit) {
                sumA += aPixels[y * w + i]
                sumR += rPixels[y * w + i]
                sumG += gPixels[y * w + i]
                sumB += bPixels[y * w + i]
            }
            var count = limit
            for (x in 0 until w) {
                outA[y * w + x] = sumA / count
                outR[y * w + x] = sumR / count
                outG[y * w + x] = sumG / count
                outB[y * w + x] = sumB / count

                if (x - radius >= 0) {
                    sumA -= aPixels[y * w + x - radius]
                    sumR -= rPixels[y * w + x - radius]
                    sumG -= gPixels[y * w + x - radius]
                    sumB -= bPixels[y * w + x - radius]
                    count--
                }
                if (x + radius + 1 < w) {
                    sumA += aPixels[y * w + x + radius + 1]
                    sumR += rPixels[y * w + x + radius + 1]
                    sumG += gPixels[y * w + x + radius + 1]
                    sumB += bPixels[y * w + x + radius + 1]
                    count++
                }
            }
        }

        // Vertical blur
        for (x in 0 until w) {
            var sumA = 0
            var sumR = 0
            var sumG = 0
            var sumB = 0
            val limit = Math.min(h, radius + 1)
            for (i in 0 until limit) {
                sumA += outA[i * w + x]
                sumR += outR[i * w + x]
                sumG += outG[i * w + x]
                sumB += outB[i * w + x]
            }
            var count = limit
            for (y in 0 until h) {
                pixels[y * w + x] = Color.argb(sumA / count, sumR / count, sumG / count, sumB / count)

                if (y - radius >= 0) {
                    sumA -= outA[(y - radius) * w + x]
                    sumR -= outR[(y - radius) * w + x]
                    sumG -= outG[(y - radius) * w + x]
                    sumB -= outB[(y - radius) * w + x]
                    count--
                }
                if (y + radius + 1 < h) {
                    sumA += outA[(y + radius + 1) * w + x]
                    sumR += outR[(y + radius + 1) * w + x]
                    sumG += outG[(y + radius + 1) * w + x]
                    sumB += outB[(y + radius + 1) * w + x]
                    count++
                }
            }
        }

        bmp.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    override fun draw(canvas: Canvas) {
        val rect = RectF(bounds)
        if (shaderPaint.shader != null) {
            canvas.drawRoundRect(rect, cornerRadiusPx, cornerRadiusPx, shaderPaint)
        }
    }

    override fun setAlpha(alpha: Int) {
        // we keep the shader alpha fixed at 140, but if something overrides it:
        // shaderPaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        shaderPaint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java", ReplaceWith("PixelFormat.TRANSLUCENT", "android.graphics.PixelFormat"))
    override fun getOpacity(): Int {
        return PixelFormat.TRANSLUCENT
    }

    fun recycle() {
        shaderPaint.shader = null
        bitmap?.recycle()
        bitmap = null
    }
}


