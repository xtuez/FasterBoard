package helium314.keyboard.latin.utils

import android.util.Log
import android.view.View
import dalvik.system.PathClassLoader

object RootGlassBackdropHelper {
    private const val TAG = "HyperOsGlass"

    @Volatile
    private var cachedGlassParams: FloatArray? = null

    @JvmStatic
    fun applyHyperOsGlass(view: View?, enabled: Boolean, blurRadiusPx: Int, enhanceFlag: Int = 1) {
        if (view == null) return
        try {
            val viewClass = View::class.java
            if (!enabled) {
                invokeIfExists(viewClass, view, "setMiGlass", arrayOf(FloatArray::class.java), arrayOf(FloatArray(0)))
                invokeIfExists(viewClass, view, "setMiGlassBlurRadius", arrayOf(Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!), arrayOf(0, 0))
                invokeIfExists(viewClass, view, "setMiBackgroundBlurMode", arrayOf(Int::class.javaPrimitiveType!!), arrayOf(0))
                invokeIfExists(viewClass, view, "setMiBackgroundBlurRadius", arrayOf(Int::class.javaPrimitiveType!!), arrayOf(0))
                return
            }

            val params = loadMiuixGlassParams(view)
            val bigBlur = blurRadiusPx.coerceIn(20, 200)
            val smallBlur = (bigBlur * 0.35f).toInt().coerceAtLeast(8)

            invokeIfExists(viewClass, view, "setMiBackgroundBlurMode", arrayOf(Int::class.javaPrimitiveType!!), arrayOf(1))
            invokeIfExists(viewClass, view, "setMiGlassBlurRadius", arrayOf(Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!), arrayOf(smallBlur, bigBlur))

            val applyGlass: () -> Unit = {
                if (view.width > 0 && view.height > 0) {
                    invokeIfExists(
                        viewClass,
                        view,
                        "setMiGlassSdfMaxSize",
                        arrayOf(Float::class.javaPrimitiveType!!, Float::class.javaPrimitiveType!!),
                        arrayOf(view.width.toFloat(), view.height.toFloat())
                    )
                }
                if (params != null && params.isNotEmpty()) {
                    val ok = invokeIfExists(viewClass, view, "setMiGlass", arrayOf(FloatArray::class.java), arrayOf(params))
                    Log.i(TAG, "setMiGlass invoked=$ok, paramsLen=${params.size}, blur=($smallBlur,$bigBlur)")
                } else {
                    Log.e(TAG, "toShaderParams() returned null/empty")
                }
            }

            if (view.width > 0 && view.height > 0) {
                applyGlass()
            } else {
                view.post { applyGlass() }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to apply HyperOS realtime glass: ${t.message}")
        }
    }

    private fun loadMiuixGlassParams(view: View): FloatArray? {
        cachedGlassParams?.let { return it }
        return try {
            val loader = PathClassLoader("/system_ext/framework/miuix.jar", view.javaClass.classLoader)
            val tokenClass = loader.loadClass("miuix.theme.token.GlassToken")
            val tokenObj = tokenClass.getField("Glass_Common_Medium_Regular_Dark").get(null)
                ?: return null

            val toShaderParams = tokenClass.getMethod("toShaderParams")
            toShaderParams.isAccessible = true
            val res = toShaderParams.invoke(tokenObj) as? FloatArray
            if (res != null && res.isNotEmpty()) {
                cachedGlassParams = res
                Log.i(TAG, "toShaderParams loaded len=${res.size}")
            }
            res
        } catch (t: Throwable) {
            Log.e(TAG, "loadMiuixGlassParams error: ${t.cause?.message ?: t.message}")
            null
        }
    }

    private fun invokeIfExists(
        clazz: Class<*>,
        target: Any,
        methodName: String,
        paramTypes: Array<Class<*>>,
        args: Array<Any>
    ): Boolean {
        return try {
            val m = clazz.getMethod(methodName, *paramTypes)
            m.isAccessible = true
            m.invoke(target, *args)
            true
        } catch (_: NoSuchMethodException) {
            try {
                val m = clazz.getDeclaredMethod(methodName, *paramTypes)
                m.isAccessible = true
                m.invoke(target, *args)
                true
            } catch (t: Throwable) {
                Log.e(TAG, "invoke $methodName failed: ${t.cause?.message ?: t.message}")
                false
            }
        } catch (t: Throwable) {
            Log.e(TAG, "invoke $methodName failed: ${t.cause?.message ?: t.message}")
            false
        }
    }
}
