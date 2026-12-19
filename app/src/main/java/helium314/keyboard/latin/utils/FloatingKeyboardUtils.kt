package helium314.keyboard.latin.utils

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.ImageView
import android.widget.PopupWindow
import androidx.core.content.edit
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isGone
import androidx.core.view.isVisible
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.latin.R
import helium314.keyboard.latin.define.DebugFlags
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.settings.setFloatingSize
import kotlin.math.hypot

object FloatingKeyboardUtils {
    private val TAG = this::class.java.simpleName
    private val windowFrame = Rect()
    private var extraHeight = 0f
    private var resizePopup: PopupWindow? = null

    private fun resolveImeWindow(view: View): Window? {
        var w = (view.context as? android.inputmethodservice.InputMethodService)?.window?.window
        if (w == null && view.context is android.content.ContextWrapper) {
            w = ((view.context as android.content.ContextWrapper).baseContext as? android.inputmethodservice.InputMethodService)?.window?.window
        }
        return w
    }

    private fun updateWindowFrame(view: View) {
        view.getWindowVisibleDisplayFrame(windowFrame)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            val navBarBottom = ViewCompat.getRootWindowInsets(view)
                ?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
            windowFrame.bottom -= navBarBottom
        }
        if (windowFrame.width() <= 0 || windowFrame.height() <= 0) {
            val dm = view.resources.displayMetrics
            windowFrame.set(0, 0, dm.widthPixels, dm.heightPixels)
        }
        extraHeight = getSuggestionStripHeight(view.resources) + getFloatingHandleHeight(view.resources)
    }

    @JvmStatic
    fun getFloatingResizeOutsetPx(resources: Resources) = 10.dpToPx(resources)

    @JvmStatic
    fun computeFloatingPosition(view: View): Pair<Int, Int> {
        updateWindowFrame(view)
        val availW = windowFrame.right - windowFrame.left
        val availH = windowFrame.bottom - windowFrame.top
        val kbH = view.height.takeIf { it > 0 } ?: (extraHeight.toInt() + actualFloatingHeight)
        return readPosition(
            view.context,
            availW - Settings.getValues().mFloatingWidth,
            availH - kbH
        )
    }

    @JvmStatic
    @JvmOverloads
    fun setFloating(view: View?, updateWindow: Boolean = true) {
        val lp = view?.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        val (x, y) = computeFloatingPosition(view)
        if (DebugFlags.DEBUG_ENABLED)
            Log.d(TAG, "place floating view at $x, $y, width ${Settings.getValues().mFloatingWidth}, height $actualFloatingHeight")

        lp.width = if (updateWindow) ViewGroup.LayoutParams.MATCH_PARENT else Settings.getValues().mFloatingWidth
        lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
        lp.leftMargin = 0
        lp.topMargin = 0
        view.layoutParams = lp

        if (updateWindow) {
            resolveImeWindow(view)?.let { w ->
                val wlp = w.attributes
                wlp.width = Settings.getValues().mFloatingWidth
                wlp.x = x
                wlp.y = y
                w.attributes = wlp
            }
            view.post {
                updateWindowBlurMaskForFloating(view)
                updateResizePopup(view)
            }
        }

        val dragContainer = view.findViewById<View>(R.id.float_handle_container)
        if (dragContainer?.isVisible != true) {
            dragContainer?.isVisible = true
            dragContainer?.setDragListener(view)
        }
    }

    @JvmStatic
    fun disableFloating(view: View?) {
        dismissResizePopup()
        val lp = view?.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        if (DebugFlags.DEBUG_ENABLED)
            Log.d(TAG, "disable floating view")
        lp.width = ViewGroup.LayoutParams.MATCH_PARENT
        lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
        lp.leftMargin = 0
        lp.topMargin = 0
        lp.rightMargin = 0
        lp.bottomMargin = 0
        view.layoutParams = lp
        view.findViewById<View>(R.id.float_handle_container)?.isGone = true
        view.post { updateWindowBlurMaskForFloating(view) }
    }

    @JvmStatic
    fun dismissResizePopup() {
        resizePopup?.let { runCatching { it.dismiss() } }
        resizePopup = null
    }

    @JvmStatic
    fun updateResizePopup(view: View?) {
        if (view == null || !Settings.getValues().mIsFloatingKeyboard || suppressWindowBlurForTransition) {
            dismissResizePopup()
            return
        }
        if (!view.isAttachedToWindow || view.windowToken == null || !view.isShown) {
            dismissResizePopup()
            return
        }
        val mainFrame = view.findViewById<View>(R.id.main_keyboard_frame) ?: return
        if (mainFrame.width <= 0 || mainFrame.height <= 0) return

        val outsetPx = getFloatingResizeOutsetPx(view.resources)
        val sizePx = 56.dpToPx(view.resources)
        val loc = IntArray(2)
        mainFrame.getLocationOnScreen(loc)
        val popupX = loc[0] + mainFrame.width + outsetPx - sizePx
        val popupY = loc[1] + mainFrame.height + outsetPx - sizePx

        val popup = resizePopup
        if (popup != null && popup.isShowing) {
            (popup.contentView as? ImageView)?.setImageDrawable(createResizeArcDrawable(view.resources, outsetPx))
            runCatching { popup.update(popupX, popupY, sizePx, sizePx) }
            return
        }

        dismissResizePopup()
        val handleView = ImageView(view.context).apply {
            setImageDrawable(createResizeArcDrawable(view.resources, outsetPx))
            setResizeListener(view, outsetPx)
        }
        val newPopup = PopupWindow(handleView, sizePx, sizePx, false).apply {
            isTouchable = true
            isFocusable = false
            isClippingEnabled = false
            animationStyle = 0
            elevation = 0f
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                setIsLaidOutInScreen(true)
            }
        }
        val shown = runCatching {
            newPopup.showAtLocation(view, Gravity.NO_GRAVITY, popupX, popupY)
            true
        }.getOrDefault(false)
        if (shown) {
            resizePopup = newPopup
        }
    }

    private fun createResizeArcDrawable(resources: Resources, outsetPx: Int): Drawable {
        val dm = resources.displayMetrics
        val kbRadiusF = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            Settings.getValues().mGlassCornerRadius.toFloat(),
            dm
        )
        val strokePx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 3.6f, dm)
        val gapPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 4.2f, dm)
        val outsetF = outsetPx.toFloat()

        return object : Drawable() {
            private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = strokePx
                strokeCap = Paint.Cap.ROUND
                color = 0xD9C8C8C8.toInt()
            }
            private val oval = RectF()

            override fun draw(canvas: Canvas) {
                val b = bounds
                val arcR = kbRadiusF + gapPx + strokePx * 0.5f
                val cx = b.right - outsetF - kbRadiusF
                val cy = b.bottom - outsetF - kbRadiusF
                oval.set(cx - arcR, cy - arcR, cx + arcR, cy + arcR)
                canvas.drawArc(oval, 10f, 70f, false, p)
            }

            override fun setAlpha(alpha: Int) { p.alpha = alpha }
            override fun setColorFilter(cf: ColorFilter?) { p.colorFilter = cf }
            @Deprecated("Deprecated in Java", ReplaceWith("PixelFormat.TRANSLUCENT", "android.graphics.PixelFormat"))
            override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
        }
    }

    @JvmStatic
    fun getFloatingHandleHeight(resources: Resources) = 16.dpToPx(resources).toFloat()

    @JvmStatic
    @JvmOverloads
    fun readPosition(context: Context, maxX: Int, maxY: Int, saveClamped: Boolean = true): Pair<Int, Int> {
        val safeMaxX = maxX.coerceAtLeast(0)
        val safeMaxY = maxY.coerceAtLeast(0)
        val width = context.resources.displayMetrics.widthPixels
        val x = context.prefs().getInt(Settings.PREF_FLOATING_POS_X_PREFIX + width, width / 2)
        val y = context.prefs().getInt(Settings.PREF_FLOATING_POS_Y_PREFIX + width, context.resources.displayMetrics.heightPixels / 2)
        val clampedX = x.coerceIn(0, safeMaxX)
        val clampedY = y.coerceIn(0, safeMaxY)
        if (saveClamped && (clampedX != x || clampedY != y) && safeMaxX > 0 && safeMaxY > 0) {
            savePosition(context, clampedX, clampedY)
        }
        return clampedX to clampedY
    }

    private fun savePosition(context: Context, x: Int, y: Int) {
        val width = context.resources.displayMetrics.widthPixels
        context.prefs().edit {
            putInt(Settings.PREF_FLOATING_POS_X_PREFIX + width, x)
            putInt(Settings.PREF_FLOATING_POS_Y_PREFIX + width, y)
        }
    }

    private fun getSuggestionStripHeight(resources: Resources): Int {
        val sv = Settings.getValues()
        if (sv.mToolbarMode == ToolbarMode.HIDDEN) return 0
        if (!sv.mIsFloatingKeyboard) return resources.getDimension(R.dimen.config_suggestions_strip_height).toInt()
        val screenW = resources.displayMetrics.widthPixels.coerceAtLeast(1)
        val scale = (sv.mFloatingWidth.toFloat() / (screenW * 0.85f)).coerceIn(0.45f, 1.0f)
        return (44.dpToPx(resources) * scale).toInt().coerceAtLeast(24.dpToPx(resources))
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun View.setDragListener(view: View) {
        var startRawX = 0f
        var startRawY = 0f
        var startWinX = 0f
        var startWinY = 0f
        setOnTouchListener { _, event ->
            val w = resolveImeWindow(view) ?: return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    updateWindowFrame(view)
                    val curLp = w.attributes
                    startRawX = event.rawX
                    startRawY = event.rawY
                    startWinX = curLp.x.toFloat()
                    startWinY = curLp.y.toFloat()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val sv = Settings.getValues()
                    val availableWidth = (windowFrame.right - windowFrame.left).coerceAtLeast(1)
                    val availableHeight = (windowFrame.bottom - windowFrame.top).coerceAtLeast(1)
                    val kbHeight = view.height.takeIf { it > 0 }?.toFloat()
                        ?: (extraHeight + actualFloatingHeight)
                    val maxX = (availableWidth - sv.mFloatingWidth).coerceAtLeast(0).toFloat()
                    val maxY = (availableHeight - kbHeight).coerceAtLeast(0f)
                    val newX = (startWinX + (event.rawX - startRawX)).coerceIn(0f, maxX).toInt()
                    val newY = (startWinY + (event.rawY - startRawY)).coerceIn(0f, maxY).toInt()

                    val curLp = w.attributes
                    curLp.x = newX
                    curLp.y = newY
                    w.attributes = curLp

                    savePosition(context, newX, newY)
                    updateWindowBlurMaskForFloating(view)
                    updateResizePopup(view)
                    true
                }
                else -> false
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun View.setResizeListener(inputView: View, outsetPx: Int) {
        var startRawX = 0f
        var startRawY = 0f
        var startWidth = 0
        var startHeight = 0
        var winX = 0
        var winY = 0
        setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    val outsetF = outsetPx.toFloat()
                    val kbRadiusPx = TypedValue.applyDimension(
                        TypedValue.COMPLEX_UNIT_DIP,
                        Settings.getValues().mGlassCornerRadius.toFloat(),
                        v.resources.displayMetrics
                    )
                    val inKbBounds = event.x < v.width - outsetF && event.y < v.height - outsetF
                    if (inKbBounds) {
                        val cx = v.width - outsetF - kbRadiusPx
                        val cy = v.height - outsetF - kbRadiusPx
                        if (event.x < cx || event.y < cy) return@setOnTouchListener false
                        val dist = hypot((event.x - cx).toDouble(), (event.y - cy).toDouble()).toFloat()
                        if (dist < kbRadiusPx - 2.dpToPx(v.resources)) return@setOnTouchListener false
                    }
                    updateWindowFrame(inputView)
                    val curLp = resolveImeWindow(inputView)?.attributes
                    winX = (curLp?.x ?: 0).coerceAtLeast(0)
                    winY = (curLp?.y ?: 0).coerceAtLeast(0)
                    startRawX = event.rawX
                    startRawY = event.rawY
                    startWidth = Settings.getValues().mFloatingWidth
                    startHeight = actualFloatingHeight
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val availableWidth = (windowFrame.right - windowFrame.left).coerceAtLeast(1)
                    val availableHeight = (windowFrame.bottom - windowFrame.top).coerceAtLeast(1)
                    val maxWidth = (availableWidth * 0.9f).toInt().coerceAtMost((availableWidth - winX).coerceAtLeast(200))
                    val maxHeight = (availableHeight * 0.9f).toInt().coerceAtMost((availableHeight - extraHeight.toInt() - winY).coerceAtLeast(150))
                    val minWidth = (minOf(resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels) * 0.2)
                        .toInt().coerceAtLeast(200)
                    val minHeight = (minWidth * 0.75).toInt()

                    val newWidth = (startWidth + (event.rawX - startRawX)).toInt().coerceIn(minWidth, maxWidth)
                    val newHeight = (startHeight + (event.rawY - startRawY)).toInt().coerceIn(minHeight, maxHeight)
                    if (newWidth != Settings.getValues().mFloatingWidth || newHeight != actualFloatingHeight) {
                        setFloatingSize(context, newWidth, newHeight)
                        KeyboardSwitcher.getInstance().reloadKeyboard()
                    }
                    true
                }
                else -> false
            }
        }
    }

    // mFloatingHeight does not consider whether everything or only the toolbar is shown
    private val actualFloatingHeight get() = if (Settings.getInstance().readShowToolbarOnly()) 0 else Settings.getValues().mFloatingHeight
}
