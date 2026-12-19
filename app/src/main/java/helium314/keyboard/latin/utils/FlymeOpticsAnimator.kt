package helium314.keyboard.latin.utils

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Path
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.provider.Settings as AndroidSettings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import androidx.core.view.doOnPreDraw
import helium314.keyboard.latin.common.SquircleKeyDrawable
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

object FlymeOpticsAnimator {
    private const val SHADER_SRC = """
        uniform shader contents;
        uniform float2 resolution;
        uniform float progress;
        uniform float2 stretchDir;
        uniform float stretchAmount;
        uniform float minRadiusPx;
        uniform float opaqueAtZero;

        half4 main(float2 fragCoord) {
            float maxDim = max(resolution.x, resolution.y);
            if (maxDim <= 0.0) {
                return half4(0.0);
            }

            float p = clamp(progress, 0.0, 1.0);

            float startCenterY = (opaqueAtZero > 0.5) ? 0.50 : 0.47;
            float centerY = mix(startCenterY, 0.50, p);
            float2 c = float2(resolution.x * 0.5, resolution.y * centerY);
            float2 delta = fragCoord - c;
            float2 pNorm = delta / maxDim;

            // Hitung radius dasar lebih dulu agar taper ekor meteor proporsional terhadap ukuran bola
            float aa = 1.5 / maxDim;
            float2 halfSpan = float2(resolution.x * 0.5, max(c.y, resolution.y - c.y));
            float maxCornerR = length(halfSpan / maxDim) + aa * 2.0 + 0.005;
            float minR = (minRadiusPx > 0.0) ? (minRadiusPx / maxDim) : 0.11;
            float radius = mix(minR, maxCornerR, p);

            // Bentuk meteor mengikuti arah gerak (stretchDir), hanya aktif saat orb meluncur:
            // depan tumpul kompak, badan makin pipih sesuai jarak, ekor meruncing ke belakang
            float2 pStretched = pNorm;
            if (stretchAmount > 0.001) {
                float along = dot(pNorm, stretchDir);
                float2 perpVec = pNorm - stretchDir * along;

                float sFront = max(1.0 - stretchAmount * 0.16, 0.72);
                float sBack = 1.0 + stretchAmount * 1.25;
                float mappedAlong = (along >= 0.0) ? (along / sFront) : (along / sBack);

                float baseSlim = max(1.0 - stretchAmount * 0.42, 0.45);
                float tailFrac = clamp(-mappedAlong / max(radius, 0.001), 0.0, 1.0);
                float tailTaper = max(1.0 - stretchAmount * 0.48 * (tailFrac * tailFrac), 0.30);
                float perpScale = max(baseSlim * tailTaper, 0.20);

                pStretched = stretchDir * mappedAlong + perpVec / perpScale;
            }
            float r = length(pStretched);

            float edge = 1.0 - smoothstep(radius - aa, radius + aa, r);
            if (edge <= 0.001) {
                return half4(0.0);
            }

            float inv = max(1.0 - p, 0.0);
            float warpStrength = pow(inv, 1.15);

            // Reverse optics compensation (atan(rs) / rs)
            float rn = clamp(r / max(radius, 0.001), 0.0, 1.0);
            float rs = rn * (4.8 * warpStrength);
            float optics = (rs > 0.0001) ? (atan(rs) / rs) : 1.0;

            float scaleInv = mix(1.0, 0.68, warpStrength);
            float warp = optics * scaleInv;

            float2 sampleDelta = (stretchAmount > 0.001)
                ? mix(delta, pStretched * maxDim, 0.55)
                : delta;

            float chroma = warpStrength * (rn * rn) * 0.085;
            float2 coordR = c + sampleDelta * warp;
            float2 coordG = c + sampleDelta * max(0.0, warp - chroma * 0.5);
            float2 coordB = c + sampleDelta * max(0.0, warp - chroma);

            half4 cR = contents.eval(coordR);
            half4 cG = contents.eval(coordG);
            half4 cB = contents.eval(coordB);
            half4 color = half4(cR.r, cG.g, cB.b, cG.a);

            float alpha = (opaqueAtZero > 0.5) ? 1.0 : smoothstep(0.0, 0.08, p);
            color *= (edge * alpha);
            return color;
        }
    """

    class MorphSnapshot(
        val renderNode: RenderNode?,
        val bitmap: Bitmap?,
        val screenLeft: Int,
        val screenTop: Int,
        val width: Int,
        val height: Int
    ) {
        fun release() {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                renderNode?.discardDisplayList()
            }
            bitmap?.recycle()
        }
    }

    private class SnapshotView(
        context: Context,
        private val snapshot: MorphSnapshot
    ) : View(context) {
        override fun onDraw(canvas: Canvas) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                && snapshot.renderNode != null
                && canvas.isHardwareAccelerated
            ) {
                canvas.drawRenderNode(snapshot.renderNode)
            } else {
                val bmp = snapshot.bitmap
                if (bmp != null && !bmp.isRecycled) {
                    canvas.drawBitmap(bmp, 0f, 0f, null)
                }
            }
        }
    }

    private var currentAnimator: ValueAnimator? = null
    private var activeOverlayRoot: FrameLayout? = null
    private var activeOldSnapshot: MorphSnapshot? = null
    private var activeNewSnapshot: MorphSnapshot? = null
    private var pendingPreDrawListener: android.view.ViewTreeObserver.OnPreDrawListener? = null

    fun captureSnapshot(view: View, cornerRadiusDp: Float, isFloating: Boolean): MorphSnapshot? {
        val w = view.width
        val h = view.height
        if (w <= 0 || h <= 0) return null

        val loc = IntArray(2)
        view.getLocationOnScreen(loc)

        val cornerRadiusPx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, cornerRadiusDp, view.resources.displayMetrics
        )
        val clipPath = if (cornerRadiusPx > 0f) {
            Path().apply {
                SquircleKeyDrawable.buildSquirclePath(
                    this, 0f, 0f, w.toFloat(), h.toFloat(),
                    cornerRadiusPx, SquircleKeyDrawable.DEFAULT_SMOOTHING, isFloating
                )
            }
        } else null

        // Selalu salin ke Bitmap sendiri agar piksel keyboard lama benar-benar beku
        // dan tidak ikut berubah saat MainKeyboardView menggambar ulang buffer untuk layout baru
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        if (clipPath != null) c.clipPath(clipPath)
        view.draw(c)
        return MorphSnapshot(null, bmp, loc[0], loc[1], w, h)
    }

    class WindowMorphSession internal constructor(
        val window: Window,
        val overlayRoot: FrameLayout,
        val oldSnapshot: MorphSnapshot,
        val oldLayer: View
    )

    /**
     * Pasang snapshot keyboard lama di Frame 0 langsung di decorView (tanpa jeda/kedip)
     * sambil memperluas window IME sementara ke fullscreen.
     */
    fun prepareWindowMorphOverlay(
        window: Window,
        oldSnapshot: MorphSnapshot
    ): WindowMorphSession? {
        cancelMorphOverlay()

        val decorView = window.decorView as? ViewGroup
        val durationScale = AndroidSettings.Global.getFloat(
            window.context.contentResolver,
            AndroidSettings.Global.ANIMATOR_DURATION_SCALE,
            1f
        )
        if (decorView == null || durationScale == 0f) {
            oldSnapshot.release()
            return null
        }

        activeOldSnapshot = oldSnapshot

        val animLp = WindowManager.LayoutParams().apply {
            copyFrom(window.attributes)
            width = WindowManager.LayoutParams.MATCH_PARENT
            height = WindowManager.LayoutParams.MATCH_PARENT
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
        }
        window.attributes = animLp

        val ctx = decorView.context
        val initLoc = IntArray(2)
        decorView.getLocationOnScreen(initLoc)

        val overlayRoot = FrameLayout(ctx).apply {
            clipChildren = false
            clipToPadding = false
            setBackgroundColor(Color.TRANSPARENT)
        }
        val oldLayer = SnapshotView(ctx, oldSnapshot).apply {
            visibility = View.VISIBLE
            alpha = 1f
            translationX = (oldSnapshot.screenLeft - initLoc[0]).toFloat()
            translationY = (oldSnapshot.screenTop - initLoc[1]).toFloat()
        }
        overlayRoot.addView(oldLayer, FrameLayout.LayoutParams(oldSnapshot.width, oldSnapshot.height))
        decorView.addView(
            overlayRoot,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        activeOverlayRoot = overlayRoot

        // Kunci posisi oldLayer di setiap pre-draw selama window masih menyelesaikan relayout ke fullscreen
        val loc = IntArray(2)
        val listener = android.view.ViewTreeObserver.OnPreDrawListener {
            if (activeOverlayRoot === overlayRoot) {
                overlayRoot.getLocationOnScreen(loc)
                oldLayer.translationX = (oldSnapshot.screenLeft - loc[0]).toFloat()
                oldLayer.translationY = (oldSnapshot.screenTop - loc[1]).toFloat()
            }
            true
        }
        pendingPreDrawListener = listener
        overlayRoot.viewTreeObserver.addOnPreDrawListener(listener)

        return WindowMorphSession(window, overlayRoot, oldSnapshot, oldLayer)
    }

    /**
     * Mulai 1 animasi kontinu penuh di overlay yang sudah terpasang.
     */
    fun startWindowMorphAnimation(
        session: WindowMorphSession,
        newSnapshot: MorphSnapshot,
        targetOverlayLeft: Float,
        targetOverlayTop: Float,
        durationMs: Long = 620L,
        onRestoreWindow: () -> Unit,
        onComplete: () -> Unit
    ) {
        if (activeOverlayRoot !== session.overlayRoot) {
            newSnapshot.release()
            onRestoreWindow()
            onComplete()
            return
        }

        val durationScale = AndroidSettings.Global.getFloat(
            session.window.context.contentResolver,
            AndroidSettings.Global.ANIMATOR_DURATION_SCALE,
            1f
        )
        if (durationScale == 0f) {
            newSnapshot.release()
            onRestoreWindow()
            cancelMorphOverlay()
            onComplete()
            return
        }

        activeNewSnapshot?.release()
        activeNewSnapshot = newSnapshot

        val overlayRoot = session.overlayRoot
        val oldSnapshot = session.oldSnapshot
        val oldLayer = session.oldLayer
        val newLayer = SnapshotView(overlayRoot.context, newSnapshot).apply {
            visibility = View.INVISIBLE
            alpha = 0f
        }
        overlayRoot.addView(newLayer, FrameLayout.LayoutParams(newSnapshot.width, newSnapshot.height))

        pendingPreDrawListener?.let {
            if (overlayRoot.viewTreeObserver.isAlive) {
                overlayRoot.viewTreeObserver.removeOnPreDrawListener(it)
            }
        }
        pendingPreDrawListener = null

        val overlayLoc = IntArray(2)
        overlayRoot.getLocationOnScreen(overlayLoc)

        val oldW = oldSnapshot.width.toFloat()
        val oldH = oldSnapshot.height.toFloat()
        val newW = newSnapshot.width.toFloat()
        val newH = newSnapshot.height.toFloat()

        val initOldCx = (oldSnapshot.screenLeft - overlayLoc[0]) + oldW * 0.5f
        val initOldCy = (oldSnapshot.screenTop - overlayLoc[1]) + oldH * 0.5f
        val newCx = targetOverlayLeft + newW * 0.5f
        val newCy = targetOverlayTop + newH * 0.5f

        val initDx = newCx - initOldCx
        val initDy = newCy - initOldCy
        val dist = hypot(initDx.toDouble(), initDy.toDouble()).toFloat()
        val dirX = if (dist > 1f) initDx / dist else 0f
        val dirY = if (dist > 1f) initDy / dist else 0f

        val refDim = minOf(maxOf(oldW, oldH), maxOf(newW, newH))
        val orbRadiusPx = refDim * 0.125f
        // Skala proporsional terhadap jarak: makin jauh posisi tujuan, bola makin kecil & pipih saat meluncur
        val travelFactor = (dist / (refDim * 1.15f)).coerceIn(0f, 1f)
        val maxStretch = travelFactor * 0.82f
        val maxBlurPx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, 14f, overlayRoot.resources.displayMetrics
        )

        val shrinkInterp = PathInterpolator(0.32f, 0.0f, 0.25f, 1.0f)
        val moveInterp = PathInterpolator(0.36f, 0.0f, 0.16f, 1.0f)
        val expandInterp = PathInterpolator(0.22f, 0.12f, 0.18f, 1.0f)

        val oldShader = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) RuntimeShader(SHADER_SRC) else null
        val newShader = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) RuntimeShader(SHADER_SRC) else null

        val applyFrame: (Float) -> Unit = { t ->
            overlayRoot.getLocationOnScreen(overlayLoc)
            val oldCx = (oldSnapshot.screenLeft - overlayLoc[0]) + oldW * 0.5f
            val oldCy = (oldSnapshot.screenTop - overlayLoc[1]) + oldH * 0.5f
            val dx = newCx - oldCx
            val dy = newCy - oldCy

            // 1. Shrink keyboard lama jadi bola bulat: t=0.00..0.22
            val shrinkRaw = (t / 0.22f).coerceIn(0f, 1f)
            val oldProgress = 1f - shrinkInterp.getInterpolation(shrinkRaw)

            // 2. Geser bola berbentuk meteor ke tujuan: t=0.20..0.46 (selesai tepat sebelum expand)
            val moveRaw = ((t - 0.20f) / 0.26f).coerceIn(0f, 1f)
            val moveT = moveInterp.getInterpolation(moveRaw)
            val curCx = oldCx + dx * moveT
            val curCy = oldCy + dy * moveT

            val glideBell = if (moveRaw in 0.0001f..0.9999f) sin(PI * moveRaw).toFloat() else 0f
            val stretchAmount = maxStretch * glideBell
            val curOrbRadiusPx = orbRadiusPx * (1f - travelFactor * 0.30f * glideBell)

            // Swap isi di tengah luncuran saat bola paling kecil & blur
            val swapT = ((t - 0.27f) / 0.12f).coerceIn(0f, 1f)

            // 3. Expand dari bola bulat sempurna ke keyboard tujuan: t=0.46..1.00 (stretch sudah 0)
            val expandRaw = ((t - 0.46f) / 0.54f).coerceIn(0f, 1f)
            val newProgress = expandInterp.getInterpolation(expandRaw)

            if (swapT < 1f) {
                if (oldLayer.visibility != View.VISIBLE) oldLayer.visibility = View.VISIBLE
                oldLayer.alpha = 1f
                oldLayer.translationX = curCx - oldW * 0.5f
                oldLayer.translationY = curCy - oldH * 0.5f
                if (oldShader != null) {
                    applyEffect(
                        oldLayer, oldShader, oldW, oldH, oldProgress, maxBlurPx,
                        dirX, dirY, stretchAmount, curOrbRadiusPx, true
                    )
                } else {
                    val s = 0.25f + 0.75f * oldProgress
                    oldLayer.scaleX = s
                    oldLayer.scaleY = s
                }
            } else if (oldLayer.visibility != View.GONE) {
                oldLayer.visibility = View.GONE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    oldLayer.setRenderEffect(null)
                }
            }

            if (swapT > 0f) {
                if (newLayer.visibility != View.VISIBLE) newLayer.visibility = View.VISIBLE
                newLayer.alpha = swapT
                newLayer.translationX = curCx - newW * 0.5f
                newLayer.translationY = curCy - newH * 0.5f
                if (newShader != null) {
                    applyEffect(
                        newLayer, newShader, newW, newH, newProgress, maxBlurPx,
                        dirX, dirY, stretchAmount, curOrbRadiusPx, true
                    )
                } else {
                    val s = 0.25f + 0.75f * newProgress
                    newLayer.scaleX = s
                    newLayer.scaleY = s
                }
            } else if (newLayer.visibility != View.INVISIBLE) {
                newLayer.visibility = View.INVISIBLE
            }
        }

        // Terapkan frame 0 secara sinkron agar tidak ada jeda 1 frame sebelum tick pertama ValueAnimator
        applyFrame(0f)

        currentAnimator?.cancel()
        currentAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            this.duration = (durationMs * durationScale).toLong()
            this.interpolator = LinearInterpolator()

            addUpdateListener { anim ->
                applyFrame(anim.animatedValue as Float)
            }

            var canceled = false
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationCancel(animation: Animator) {
                    canceled = true
                }
                override fun onAnimationEnd(animation: Animator) {
                    if (currentAnimator == animation) {
                        currentAnimator = null
                    }
                    if (!canceled) {
                        onRestoreWindow()
                        cancelMorphOverlay()
                        onComplete()
                    }
                }
            })
            start()
        }
    }

    fun cancelMorphOverlay() {
        currentAnimator?.cancel()
        currentAnimator = null
        activeOverlayRoot?.let { overlay ->
            pendingPreDrawListener?.let { listener ->
                if (overlay.viewTreeObserver.isAlive) {
                    overlay.viewTreeObserver.removeOnPreDrawListener(listener)
                }
            }
            (overlay.parent as? ViewGroup)?.removeView(overlay)
        }
        pendingPreDrawListener = null
        activeOverlayRoot = null
        activeOldSnapshot?.release()
        activeOldSnapshot = null
        activeNewSnapshot?.release()
        activeNewSnapshot = null
    }

    fun playIn(view: View, durationMs: Long = 760L, startProgress: Float = 0f, onEnd: (() -> Unit)? = null) {
        currentAnimator?.cancel()
        currentAnimator = null

        val durationScale = AndroidSettings.Global.getFloat(
            view.context.contentResolver,
            AndroidSettings.Global.ANIMATOR_DURATION_SCALE,
            1f
        )
        if (durationScale == 0f) {
            resetView(view)
            onEnd?.invoke()
            return
        }

        if (view.width <= 0 || view.height <= 0) {
            view.alpha = 0f
            view.doOnPreDraw {
                startPlayIn(it, durationScale, durationMs, startProgress, onEnd)
            }
        } else {
            startPlayIn(view, durationScale, durationMs, startProgress, onEnd)
        }
    }

    private fun startPlayIn(
        view: View,
        durationScale: Float,
        durationMs: Long,
        startProgress: Float,
        onEnd: (() -> Unit)?
    ) {
        currentAnimator?.cancel()
        currentAnimator = null

        val w = view.width.toFloat()
        val h = view.height.toFloat()
        if (w <= 0f || h <= 0f) {
            resetView(view)
            onEnd?.invoke()
            return
        }

        val maxBlurPx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, 14f, view.resources.displayMetrics
        )
        val duration = (durationMs * durationScale).toLong()
        currentAnimator = ValueAnimator.ofFloat(startProgress, 1f).apply {
            this.duration = duration
            this.interpolator = PathInterpolator(0.22f, 0.12f, 0.18f, 1.0f)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val shader = RuntimeShader(SHADER_SRC)
                applyEffect(view, shader, w, h, startProgress, maxBlurPx)
                view.alpha = 1f

                addUpdateListener { anim ->
                    val cw = view.width.toFloat()
                    val ch = view.height.toFloat()
                    if (cw <= 0f || ch <= 0f) return@addUpdateListener
                    val progress = anim.animatedValue as Float
                    applyEffect(view, shader, cw, ch, progress, maxBlurPx)
                }
                var canceled = false
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationCancel(animation: Animator) {
                        canceled = true
                    }
                    override fun onAnimationEnd(animation: Animator) {
                        if (!canceled) {
                            view.setRenderEffect(null)
                            view.alpha = 1f
                        }
                        if (currentAnimator == animation) {
                            currentAnimator = null
                        }
                        if (!canceled) {
                            onEnd?.invoke()
                        }
                    }
                })
            } else {
                view.scaleX = 0.65f + 0.35f * startProgress
                view.scaleY = 0.65f + 0.35f * startProgress
                view.alpha = startProgress
                addUpdateListener { anim ->
                    val progress = anim.animatedValue as Float
                    val scale = 0.65f + 0.35f * progress
                    view.scaleX = scale
                    view.scaleY = scale
                    view.alpha = progress
                }
                var canceled = false
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationCancel(animation: Animator) {
                        canceled = true
                    }
                    override fun onAnimationEnd(animation: Animator) {
                        if (!canceled) {
                            resetView(view)
                        }
                        if (currentAnimator == animation) {
                            currentAnimator = null
                        }
                        if (!canceled) {
                            onEnd?.invoke()
                        }
                    }
                })
            }
            start()
        }
    }

    fun playOut(
        view: View,
        durationMs: Long = 560L,
        endProgress: Float = 0f,
        hideOnEnd: Boolean = true,
        onEnd: () -> Unit
    ) {
        cancel(view)

        val durationScale = AndroidSettings.Global.getFloat(
            view.context.contentResolver,
            AndroidSettings.Global.ANIMATOR_DURATION_SCALE,
            1f
        )
        if (durationScale == 0f || view.width <= 0 || view.height <= 0) {
            if (hideOnEnd) {
                prepareHidden(view)
            } else {
                resetView(view)
            }
            onEnd()
            return
        }

        val maxBlurPx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, 14f, view.resources.displayMetrics
        )
        val duration = (durationMs * durationScale).toLong()
        currentAnimator = ValueAnimator.ofFloat(1f, endProgress).apply {
            this.duration = duration
            this.interpolator = PathInterpolator(0.35f, 0.0f, 0.18f, 1.0f)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val shader = RuntimeShader(SHADER_SRC)
                applyEffect(view, shader, view.width.toFloat(), view.height.toFloat(), 1f, maxBlurPx)
                addUpdateListener { anim ->
                    val cw = view.width.toFloat()
                    val ch = view.height.toFloat()
                    if (cw <= 0f || ch <= 0f) return@addUpdateListener
                    val progress = anim.animatedValue as Float
                    applyEffect(view, shader, cw, ch, progress, maxBlurPx)
                }
                var canceled = false
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationCancel(animation: Animator) {
                        canceled = true
                    }
                    override fun onAnimationEnd(animation: Animator) {
                        if (!canceled && hideOnEnd) {
                            view.alpha = 0f
                            view.setRenderEffect(null)
                        } else if (canceled) {
                            view.setRenderEffect(null)
                        }
                        if (currentAnimator == animation) {
                            currentAnimator = null
                        }
                        if (!canceled) {
                            onEnd()
                        }
                    }
                })
            } else {
                addUpdateListener { anim ->
                    val progress = anim.animatedValue as Float
                    val scale = 0.65f + 0.35f * progress
                    view.scaleX = scale
                    view.scaleY = scale
                    view.alpha = progress
                }
                var canceled = false
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationCancel(animation: Animator) {
                        canceled = true
                    }
                    override fun onAnimationEnd(animation: Animator) {
                        if (hideOnEnd || canceled) {
                            resetView(view)
                        }
                        if (currentAnimator == animation) {
                            currentAnimator = null
                        }
                        if (!canceled) {
                            onEnd()
                        }
                    }
                })
            }
            start()
        }
    }

    private fun applyEffect(
        view: View,
        shader: RuntimeShader,
        w: Float,
        h: Float,
        progress: Float,
        maxBlurPx: Float,
        stretchDirX: Float = 0f,
        stretchDirY: Float = 0f,
        stretchAmount: Float = 0f,
        minRadiusPx: Float = 0f,
        opaqueAtZero: Boolean = false
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        shader.setFloatUniform("resolution", w, h)
        shader.setFloatUniform("progress", progress)
        shader.setFloatUniform("stretchDir", stretchDirX, stretchDirY)
        shader.setFloatUniform("stretchAmount", stretchAmount)
        shader.setFloatUniform("minRadiusPx", minRadiusPx)
        shader.setFloatUniform("opaqueAtZero", if (opaqueAtZero) 1f else 0f)
        val shaderEffect = RenderEffect.createRuntimeShaderEffect(shader, "contents")
        val blurPx = maxBlurPx * (1f - progress).coerceIn(0f, 1f).pow(1.6f)
        val finalEffect = if (blurPx > 0.5f) {
            val blurEffect = RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)
            RenderEffect.createChainEffect(shaderEffect, blurEffect)
        } else {
            shaderEffect
        }
        view.setRenderEffect(finalEffect)
    }

    fun prepareHidden(view: View) {
        currentAnimator?.cancel()
        currentAnimator = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            view.setRenderEffect(null)
        }
        view.scaleX = 1f
        view.scaleY = 1f
        view.alpha = 0f
    }

    fun cancel(view: View) {
        currentAnimator?.cancel()
        currentAnimator = null
        resetView(view)
    }

    private fun resetView(view: View) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            view.setRenderEffect(null)
        }
        view.scaleX = 1f
        view.scaleY = 1f
        view.alpha = 1f
    }
}
