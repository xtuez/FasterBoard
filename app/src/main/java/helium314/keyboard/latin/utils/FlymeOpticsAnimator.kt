package helium314.keyboard.latin.utils

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.provider.Settings as AndroidSettings
import android.util.TypedValue
import android.view.View
import android.view.animation.PathInterpolator
import androidx.core.view.doOnPreDraw
import kotlin.math.pow

object FlymeOpticsAnimator {
    private const val SHADER_SRC = """
        uniform shader contents;
        uniform float2 resolution;
        uniform float progress;

        half4 main(float2 fragCoord) {
            float maxDim = max(resolution.x, resolution.y);
            if (maxDim <= 0.0) {
                return half4(0.0);
            }

            float p = clamp(progress, 0.0, 1.0);

            float centerY = mix(0.47, 0.50, p);
            float2 c = float2(resolution.x * 0.5, resolution.y * centerY);
            float2 delta = fragCoord - c;
            float r = length(delta / maxDim);

            // Hitung jarak sudut terjauh secara presisi agar bulatan selesai pas di p = 1.0 (sinkron dengan scale & warp)
            float2 halfSpan = float2(resolution.x * 0.5, max(c.y, resolution.y - c.y));
            float maxCornerR = length(halfSpan / maxDim) + 0.035;
            float radius = mix(0.11, maxCornerR, p);

            float edge = 1.0 - smoothstep(radius - 0.03, radius, r);
            if (edge <= 0.001) {
                return half4(0.0);
            }

            float inv = max(1.0 - p, 0.0);
            float warpStrength = pow(inv, 1.15);

            // Exact AE Optics Compensation (Reverse Lens Distortion = ON):
            // atan(rs) / rs -> tengah cekung/masuk, tepi ketarik keluar secara radial (tunnel)
            // Nilainya selalu <= 1.0 sehingga mustahil keluar batas frame (bebas stretchy edges)
            float rn = clamp(r / max(radius, 0.001), 0.0, 1.0);
            float rs = rn * (4.8 * warpStrength);
            float optics = (rs > 0.0001) ? (atan(rs) / rs) : 1.0;

            // Combo scale dari gede (1/0.68 = ~1.47x) di dalam bulatan menuju normal (1.0x)
            float scaleInv = mix(1.0, 0.68, warpStrength);
            float warp = optics * scaleInv;

            // RGB split mengarah ke dalam mengikuti kelengkungan cekung tanpa keluar batas
            float chroma = warpStrength * (rn * rn) * 0.085;
            float2 coordR = c + delta * warp;
            float2 coordG = c + delta * max(0.0, warp - chroma * 0.5);
            float2 coordB = c + delta * max(0.0, warp - chroma);

            half4 cR = contents.eval(coordR);
            half4 cG = contents.eval(coordG);
            half4 cB = contents.eval(coordB);
            half4 color = half4(cR.r, cG.g, cB.b, cG.a);

            float rim = smoothstep(radius - 0.04, radius - 0.004, r) * warpStrength * 0.55;
            float glassShade = 1.0 - (rn * rn * 0.18 * warpStrength);
            color.rgb = color.rgb * half(glassShade) + half3(rim) * color.a;

            float alpha = smoothstep(0.0, 0.08, p);
            color *= (edge * alpha);
            return color;
        }
    """

    private var currentAnimator: ValueAnimator? = null

    fun playIn(view: View) {
        currentAnimator?.cancel()
        currentAnimator = null

        val durationScale = AndroidSettings.Global.getFloat(
            view.context.contentResolver,
            AndroidSettings.Global.ANIMATOR_DURATION_SCALE,
            1f
        )
        if (durationScale == 0f) {
            resetView(view)
            return
        }

        if (view.width <= 0 || view.height <= 0) {
            view.alpha = 0f
            view.doOnPreDraw {
                startPlayIn(it, durationScale)
            }
        } else {
            startPlayIn(view, durationScale)
        }
    }

    private fun startPlayIn(view: View, durationScale: Float) {
        currentAnimator?.cancel()
        currentAnimator = null

        val w = view.width.toFloat()
        val h = view.height.toFloat()
        if (w <= 0f || h <= 0f) {
            resetView(view)
            return
        }

        val maxBlurPx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, 14f, view.resources.displayMetrics
        )
        val duration = (760 * durationScale).toLong()
        currentAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            this.duration = duration
            this.interpolator = PathInterpolator(0.22f, 0.12f, 0.18f, 1.0f)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val shader = RuntimeShader(SHADER_SRC)
                applyEffect(view, shader, w, h, 0f, maxBlurPx)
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
                    }
                })
            } else {
                view.scaleX = 0.65f
                view.scaleY = 0.65f
                view.alpha = 0f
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
                    }
                })
            }
            start()
        }
    }

    fun playOut(view: View, onEnd: () -> Unit) {
        cancel(view)

        val durationScale = AndroidSettings.Global.getFloat(
            view.context.contentResolver,
            AndroidSettings.Global.ANIMATOR_DURATION_SCALE,
            1f
        )
        if (durationScale == 0f || view.width <= 0 || view.height <= 0) {
            resetView(view)
            onEnd()
            return
        }

        val maxBlurPx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, 14f, view.resources.displayMetrics
        )
        val duration = (560 * durationScale).toLong()
        currentAnimator = ValueAnimator.ofFloat(1f, 0f).apply {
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
                        if (!canceled) {
                            view.alpha = 0f
                        }
                        view.setRenderEffect(null)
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
                        resetView(view)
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
        maxBlurPx: Float
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        shader.setFloatUniform("resolution", w, h)
        shader.setFloatUniform("progress", progress)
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
