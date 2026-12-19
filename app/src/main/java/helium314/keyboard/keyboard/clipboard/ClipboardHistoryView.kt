// SPDX-License-Identifier: GPL-3.0-only

package helium314.keyboard.keyboard.clipboard

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.util.AttributeSet
import android.util.TypedValue
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.RecordingCanvas
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.os.Build
import android.view.MotionEvent
import android.view.View
import android.view.ViewTreeObserver
import android.view.animation.PathInterpolator
import android.view.inputmethod.EditorInfo
import helium314.keyboard.latin.common.SquircleKeyDrawable
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import helium314.keyboard.event.HapticEvent
import helium314.keyboard.keyboard.KeyboardActionListener
import helium314.keyboard.keyboard.KeyboardElement
import helium314.keyboard.keyboard.KeyboardLayoutSet
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.KeyboardTypeface
import helium314.keyboard.keyboard.MainKeyboardView
import helium314.keyboard.keyboard.PointerTracker
import helium314.keyboard.keyboard.internal.KeyDrawParams
import helium314.keyboard.keyboard.internal.KeyVisualAttributes
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.ClipboardHistoryManager
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.database.ClipboardDao
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.ResourceUtils
import helium314.keyboard.latin.utils.ToolbarKey
import helium314.keyboard.latin.utils.createToolbarKey
import helium314.keyboard.latin.utils.getEnabledClipboardToolbarKeys
import helium314.keyboard.latin.utils.onClickToolbarKey
import helium314.keyboard.latin.utils.onLongClickToolbarKey
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.setToolbarButtonsActivatedStateOnPrefChange

@SuppressLint("CustomViewStyleable")
class ClipboardHistoryView @JvmOverloads constructor(
        context: Context,
        attrs: AttributeSet?,
        defStyle: Int = R.attr.clipboardHistoryViewStyle
) : android.widget.FrameLayout(context, attrs, defStyle), View.OnClickListener,
    ClipboardDao.Listener, OnKeyEventListener,
    View.OnLongClickListener, SharedPreferences.OnSharedPreferenceChangeListener {

    private val clipboardLayoutParams = ClipboardLayoutParams(context)
    private val pinIconId: Int
    private val keyBackgroundId: Int

    private lateinit var clipboardRecyclerView: ClipboardHistoryRecyclerView
    private lateinit var placeholderView: TextView
    private val toolbarKeys = mutableListOf<ImageButton>()
    private lateinit var clipboardAdapter: ClipboardAdapter

    lateinit var keyboardActionListener: KeyboardActionListener
    private lateinit var clipboardHistoryManager: ClipboardHistoryManager

    init {
        val clipboardViewAttr = context.obtainStyledAttributes(attrs,
                R.styleable.ClipboardHistoryView, defStyle, R.style.ClipboardHistoryView)
        pinIconId = clipboardViewAttr.getResourceId(R.styleable.ClipboardHistoryView_iconPinnedClip, 0)
        clipboardViewAttr.recycle()
        @SuppressLint("UseKtx") // suggestion does not work
        val keyboardViewAttr = context.obtainStyledAttributes(attrs, R.styleable.KeyboardView, defStyle, R.style.KeyboardView)
        keyBackgroundId = keyboardViewAttr.getResourceId(R.styleable.KeyboardView_keyBackground, 0)
        keyboardViewAttr.recycle()
        fitsSystemWindows = true
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        applyBottomNavigationInset()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        revealAnimator?.cancel()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            if (isCollapsing && revealAnimator != null) {
                revealAnimator?.cancel()
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun applyBottomNavigationInset() {
        if (Settings.getValues().mIsFloatingKeyboard) {
            if (paddingBottom != 0) {
                setPadding(paddingLeft, paddingTop, paddingRight, 0)
            }
            return
        }
        var rootInsets = androidx.core.view.ViewCompat.getRootWindowInsets(this)
        if (rootInsets == null) {
            rootInsets = androidx.core.view.ViewCompat.getRootWindowInsets(rootView)
        }
        if (rootInsets != null) {
            val bottomInset = rootInsets.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom
            if (paddingBottom != bottomInset) {
                setPadding(paddingLeft, paddingTop, paddingRight, bottomInset)
            }
        }
    }


    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val res = context.resources
        // The main keyboard expands to the entire this {@link KeyboardView}.
        val width = ResourceUtils.getKeyboardWidth(context, Settings.getValues()) + paddingLeft + paddingRight
        val height = ResourceUtils.getSecondaryKeyboardHeight(res, Settings.getValues()) + paddingTop + paddingBottom
        super.onMeasure(
            MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)
        )
        setMeasuredDimension(width, height)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun initialize() { // needs to be delayed for access to ClipboardStrip, which is not a child of this view
        if (this::clipboardAdapter.isInitialized) return
        val colors = Settings.getValues().mColors
        clipboardAdapter = ClipboardAdapter(clipboardLayoutParams, this).apply {
            itemBackgroundId = keyBackgroundId
            pinnedIconResId = pinIconId
        }
        placeholderView = findViewById(R.id.clipboard_empty_view)
        clipboardRecyclerView = findViewById<ClipboardHistoryRecyclerView>(R.id.clipboard_list).apply {
            val colCount = resources.getInteger(R.integer.config_clipboard_keyboard_col_count)
            layoutManager = StaggeredGridLayoutManager(colCount, StaggeredGridLayoutManager.VERTICAL)
            @Suppress("deprecation") // "no cache" should be fine according to warning in https://developer.android.com/reference/android/view/ViewGroup#setPersistentDrawingCache(int)
            persistentDrawingCache = PERSISTENT_NO_CACHE
            clipboardLayoutParams.setListProperties(this)
            placeholderView = this@ClipboardHistoryView.placeholderView
            addOnScrollListener(object : androidx.recyclerview.widget.RecyclerView.OnScrollListener() {
                override fun onScrolled(recyclerView: androidx.recyclerview.widget.RecyclerView, dx: Int, dy: Int) {
                    if (Settings.getValues().mWallpaperLiquidGlass) {
                        for (i in 0 until recyclerView.childCount) {
                            recyclerView.getChildAt(i).invalidate()
                        }
                    }
                    this@ClipboardHistoryView.invalidate()
                }
            })
        }
        val clipboardStrip = KeyboardSwitcher.getInstance().clipboardStrip!!
        getEnabledClipboardToolbarKeys(context.prefs()).forEach {
            val key = createToolbarKey(context, it)
            clipboardStrip.addView(key)
            key.setOnClickListener(this@ClipboardHistoryView)
            key.setOnLongClickListener(this@ClipboardHistoryView)
            colors.setColor(key, ColorType.TOOL_BAR_KEY)
            key.setBackgroundColor(android.graphics.Color.TRANSPARENT)
            toolbarKeys.add(key)
        }
    }

    private fun setupClipKey(params: KeyDrawParams) {
        clipboardAdapter.apply {
            itemBackgroundId = keyBackgroundId
            itemTypeFace = params.mTypeface
            itemTextColor = params.mTextColor
            itemTextSize = params.mLabelSize.toFloat()
        }
    }

    private fun setupToolbarKeys() {
        // set layout params
        val toolbarKeyLayoutParams = LinearLayout.LayoutParams(resources.getDimensionPixelSize(R.dimen.config_suggestions_strip_edge_key_width), LinearLayout.LayoutParams.MATCH_PARENT)
        toolbarKeys.forEach { it.layoutParams = toolbarKeyLayoutParams }
    }

    private fun setupBottomRowKeyboard(editorInfo: EditorInfo, listener: KeyboardActionListener) {
        val keyboardView = findViewById<MainKeyboardView>(R.id.bottom_row_keyboard)
        val isFloating = Settings.getValues().mIsFloatingKeyboard
        keyboardView.fitsSystemWindows = !isFloating
        if (isFloating) {
            keyboardView.setPadding(0, 0, 0, 0)
        }
        keyboardView.setKeyboardActionListener(listener)
        PointerTracker.switchTo(keyboardView)
        val kls = KeyboardLayoutSet.Builder.buildEmojiClipBottomRow(context, editorInfo)
        val keyboard = kls.getKeyboard(KeyboardElement.CLIPBOARD_BOTTOM_ROW)
        keyboardView.setKeyboard(keyboard)
    }

    fun setHardwareAcceleratedDrawingEnabled(enabled: Boolean) {
        if (!enabled) return
        setLayerType(LAYER_TYPE_HARDWARE, null)
    }

    fun startClipboardHistory(
            historyManager: ClipboardHistoryManager,
            keyVisualAttr: KeyVisualAttributes?,
            editorInfo: EditorInfo,
            keyboardActionListener: KeyboardActionListener
    ) {
        clipboardHistoryManager = historyManager
        initialize()
        setupToolbarKeys()
        historyManager.prepareClipboardHistory()
        historyManager.setHistoryChangeListener(this)
        clipboardAdapter.clipboardHistoryManager = historyManager

        val params = KeyDrawParams()
        params.updateParams(clipboardLayoutParams.bottomRowKeyboardHeight, keyVisualAttr)
        val settings = Settings.getInstance()
        KeyboardTypeface.customTypeface()?.let { params.mTypeface = it }
        setupClipKey(params)
        setupBottomRowKeyboard(editorInfo, keyboardActionListener)

        placeholderView.apply {
            KeyboardTypeface.applyToTextView(this)
            setTextColor(params.mTextColor)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, params.mLabelSize.toFloat() * 2)
        }
        clipboardRecyclerView.apply {
            adapter = clipboardAdapter
            val keyboardWidth = ResourceUtils.getKeyboardWidth(context, settings.current)
            layoutParams.width = keyboardWidth
            // new ClipboardLayoutParams means ClipboardAdapter has wrong gaps, but that's ok (only relevant when resizing floating keyboard)
            ClipboardLayoutParams(context).setListProperties(this)

            // set side padding
            val keyboardAttr = context.obtainStyledAttributes(
                null, R.styleable.Keyboard, R.attr.keyboardStyle, R.style.Keyboard)
            val leftPadding = (keyboardAttr.getFraction(R.styleable.Keyboard_keyboardLeftPadding,
                keyboardWidth, keyboardWidth, 0f)
                    * settings.current.mSidePaddingScale).toInt()
            val rightPadding =  (keyboardAttr.getFraction(R.styleable.Keyboard_keyboardRightPadding,
                keyboardWidth, keyboardWidth, 0f)
                    * settings.current.mSidePaddingScale).toInt()
            keyboardAttr.recycle()
            setPadding(leftPadding, paddingTop, rightPadding, clipboardLayoutParams.bottomRowKeyboardHeight)
        }

        // absurd workaround so Android sets the correct color from stateList (depending on "activated")
        toolbarKeys.forEach { it.isEnabled = false; it.isEnabled = true }

        applyBottomNavigationInset()
        androidx.core.view.ViewCompat.requestApplyInsets(this)
        requestLayout()
    }

    fun stopClipboardHistory() {
        cancelCollapseAnimation()
        if (!this::clipboardAdapter.isInitialized) return
        clipboardRecyclerView.adapter = null
        clipboardHistoryManager.setHistoryChangeListener(null)
        clipboardAdapter.clipboardHistoryManager = null
    }

    private var backdropRenderNode: RenderNode? = null
    private var listRenderNode: RenderNode? = null
    private val liveGlassLens = helium314.keyboard.latin.common.LiveGlassLensRenderer(resources.displayMetrics.density)
    private val glassFrameOffset = FloatArray(2)
    private var collapseEndAction: Runnable? = null
    var isCollapsing = false
        private set

    fun cancelCollapseAnimation() {
        collapseEndAction = null
        isCollapsing = false
        revealAnimator?.cancel()
    }
    private val revealStartRect = RectF()
    private val currentRevealRect = RectF()
    private var revealStartRadius = 0f
    private val revealFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var outgoingKeyboardBitmap: Bitmap? = null
    private var revealProgress = 1f
    private val revealClipPath = Path()
    private var revealAnimator: ValueAnimator? = null

    private var outgoingKeyboardRenderNode: RenderNode? = null
    private var outgoingBackdropHeight: Int = 0
    private var revealLiquidGlassRenderer: helium314.keyboard.latin.common.LiquidGlassKeyRenderer? = null
    private var revealFrameOffsetX = 0f
    private var revealFrameOffsetY = 0f

    fun startSpacebarRevealAnimation(
        startRect: RectF,
        startCornerRadiusPx: Float,
        spacebarFillColor: Int,
        outgoingKeyboardBitmap: Bitmap?,
        outgoingNode: RenderNode?,
        backdropHeight: Int,
        renderer: helium314.keyboard.latin.common.LiquidGlassKeyRenderer?,
        frameOffsetX: Float,
        frameOffsetY: Float
    ) {
        val animatorsEnabled = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ValueAnimator.areAnimatorsEnabled()
        } else true

        if (!animatorsEnabled ||
            android.provider.Settings.Global.getFloat(
                context.contentResolver,
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
                1.0f
            ) == 0.0f
        ) {
            if (outgoingKeyboardBitmap != null && !outgoingKeyboardBitmap.isRecycled) {
                outgoingKeyboardBitmap.recycle()
            }
            return
        }

        collapseEndAction = null
        isCollapsing = false
        revealAnimator?.cancel()

        if (this.outgoingKeyboardBitmap != null && !this.outgoingKeyboardBitmap!!.isRecycled) {
            this.outgoingKeyboardBitmap!!.recycle()
        }

        revealStartRect.set(startRect)
        revealStartRadius = startCornerRadiusPx
        revealFillPaint.color = spacebarFillColor
        revealFillPaint.style = Paint.Style.FILL
        this.outgoingKeyboardBitmap = outgoingKeyboardBitmap
        this.outgoingKeyboardRenderNode = outgoingNode
        this.outgoingBackdropHeight = backdropHeight
        this.revealLiquidGlassRenderer = renderer
        this.revealFrameOffsetX = frameOffsetX
        this.revealFrameOffsetY = frameOffsetY
        revealProgress = 0f

        val startAnim = Runnable {
            revealAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 520L
                interpolator = PathInterpolator(0.30f, 0.0f, 0.12f, 1.0f)
                addUpdateListener { anim ->
                    revealProgress = anim.animatedValue as Float
                    invalidate()
                }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        revealProgress = 1f
                        if (this@ClipboardHistoryView.outgoingKeyboardBitmap != null && !this@ClipboardHistoryView.outgoingKeyboardBitmap!!.isRecycled) {
                            this@ClipboardHistoryView.outgoingKeyboardBitmap!!.recycle()
                        }
                        this@ClipboardHistoryView.outgoingKeyboardBitmap = null
                        this@ClipboardHistoryView.outgoingKeyboardRenderNode = null
                        this@ClipboardHistoryView.revealLiquidGlassRenderer = null
                        invalidate()
                    }

                    override fun onAnimationCancel(animation: Animator) {
                        revealProgress = 1f
                        if (this@ClipboardHistoryView.outgoingKeyboardBitmap != null && !this@ClipboardHistoryView.outgoingKeyboardBitmap!!.isRecycled) {
                            this@ClipboardHistoryView.outgoingKeyboardBitmap!!.recycle()
                        }
                        this@ClipboardHistoryView.outgoingKeyboardBitmap = null
                        this@ClipboardHistoryView.outgoingKeyboardRenderNode = null
                        this@ClipboardHistoryView.revealLiquidGlassRenderer = null
                        invalidate()
                    }
                })
                start()
            }
        }

        if (width == 0 || height == 0) {
            viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    viewTreeObserver.removeOnPreDrawListener(this)
                    startAnim.run()
                    return true
                }
            })
        } else {
            startAnim.run()
        }
    }

    fun startSpacebarCollapseAnimation(
        targetRect: RectF,
        targetCornerRadiusPx: Float,
        spacebarFillColor: Int,
        incomingKeyboardBitmap: Bitmap?,
        incomingNode: RenderNode?,
        backdropHeight: Int,
        renderer: helium314.keyboard.latin.common.LiquidGlassKeyRenderer?,
        frameOffsetX: Float,
        frameOffsetY: Float,
        onFinished: Runnable
    ) {
        val animatorsEnabled = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ValueAnimator.areAnimatorsEnabled()
        } else true

        if (!animatorsEnabled ||
            android.provider.Settings.Global.getFloat(
                context.contentResolver,
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
                1.0f
            ) == 0.0f
        ) {
            if (incomingKeyboardBitmap != null && !incomingKeyboardBitmap.isRecycled) {
                incomingKeyboardBitmap.recycle()
            }
            onFinished.run()
            return
        }

        collapseEndAction = null
        isCollapsing = false
        revealAnimator?.cancel()
        if (outgoingKeyboardBitmap != null && !outgoingKeyboardBitmap!!.isRecycled) {
            outgoingKeyboardBitmap!!.recycle()
        }

        revealStartRect.set(targetRect)
        revealStartRadius = targetCornerRadiusPx
        revealFillPaint.color = spacebarFillColor
        revealFillPaint.style = Paint.Style.FILL
        outgoingKeyboardBitmap = incomingKeyboardBitmap
        outgoingKeyboardRenderNode = incomingNode
        outgoingBackdropHeight = backdropHeight
        revealLiquidGlassRenderer = renderer
        revealFrameOffsetX = frameOffsetX
        revealFrameOffsetY = frameOffsetY
        collapseEndAction = onFinished
        isCollapsing = true
        revealProgress = 1f

        revealAnimator = ValueAnimator.ofFloat(1f, 0f).apply {
            duration = 480L
            interpolator = PathInterpolator(0.30f, 0.0f, 0.12f, 1.0f)
            addUpdateListener { anim ->
                revealProgress = anim.animatedValue as Float
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) = finishCollapse()
                override fun onAnimationCancel(animation: Animator) = finishCollapse()

                private fun finishCollapse() {
                    revealProgress = 1f
                    isCollapsing = false
                    if (outgoingKeyboardBitmap != null && !outgoingKeyboardBitmap!!.isRecycled) {
                        outgoingKeyboardBitmap!!.recycle()
                    }
                    outgoingKeyboardBitmap = null
                    outgoingKeyboardRenderNode = null
                    revealLiquidGlassRenderer = null
                    val action = collapseEndAction
                    collapseEndAction = null
                    action?.run()
                    invalidate()
                }
            })
            start()
        }
    }

    private fun resolveSharpWallpaperBitmap(): Bitmap? {
        val renderer = revealLiquidGlassRenderer
            ?: KeyboardSwitcher.getInstance().mainKeyboardView?.getLiquidGlassRenderer()
        val bd = renderer?.getBackdrop()
        return if (bd != null && bd.isValid()) bd.sharpBitmap else null
    }

    private fun drawClipboardContentWithGlass(canvas: Canvas) {
        val bottomRow = findViewById<MainKeyboardView>(R.id.bottom_row_keyboard)
        val sharpBmp = if (Settings.getValues().mWallpaperLiquidGlass) resolveSharpWallpaperBitmap() else null
        if (Build.VERSION.SDK_INT >= 33 && canvas.isHardwareAccelerated
            && sharpBmp != null
            && this::clipboardRecyclerView.isInitialized && bottomRow != null && bottomRow.keyboard != null
        ) {
            bottomRow.setSuppressKeyBackgroundDraw(true)
            if (listRenderNode == null) {
                listRenderNode = RenderNode("ClipboardListUnderlay")
            }
            val lNode = listRenderNode!!
            lNode.setPosition(0, 0, width, height)
            val lrc = lNode.beginRecording()
            if (placeholderView.visibility == VISIBLE) {
                drawChild(lrc, placeholderView, drawingTime)
            }
            if (clipboardRecyclerView.visibility == VISIBLE) {
                drawChild(lrc, clipboardRecyclerView, drawingTime)
            }
            lNode.endRecording()

            canvas.drawRenderNode(lNode)

            val hasOffset = helium314.keyboard.latin.common.LiquidGlassKeyRenderer
                .computeOffsetInMainKeyboardFrame(this, glassFrameOffset)
            liveGlassLens.drawBottomRowGlassKeys(
                canvas, this, bottomRow, lNode,
                if (hasOffset) sharpBmp else null,
                glassFrameOffset[0], glassFrameOffset[1]
            )
            drawChild(canvas, bottomRow, drawingTime)
            return
        }
        bottomRow?.setSuppressKeyBackgroundDraw(false)
        super.dispatchDraw(canvas)
    }

    override fun dispatchDraw(canvas: Canvas) {
        if ((revealProgress < 1f || isCollapsing) && width > 0 && height > 0) {
            val t = revealProgress

            // Outgoing keyboard backdrop dissolve + staggered key dodge
            val bmp = outgoingKeyboardBitmap
            val node = outgoingKeyboardRenderNode
            val bHeight = if (node != null) outgoingBackdropHeight else (bmp?.height ?: 0)
            val backdropTop = if (bHeight > 0) (height - bHeight).toFloat() else 0f
            val startOffsetY = if (bHeight > 0) (height - bHeight).toFloat() else 0f

            currentRevealRect.set(
                revealStartRect.left + (0f - revealStartRect.left) * t,
                (revealStartRect.top + startOffsetY) + (0f - (revealStartRect.top + startOffsetY)) * t,
                revealStartRect.right + (width - revealStartRect.right) * t,
                (revealStartRect.bottom + startOffsetY) + (height - (revealStartRect.bottom + startOffsetY)) * t
            )

            val frameCornerPx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                Settings.getValues().mGlassCornerRadius,
                resources.displayMetrics
            )
            val insetPx = if (Settings.getValues().mIsFloatingKeyboard) 0f else TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, 8f, resources.displayMetrics
            )
            val targetRadius = (frameCornerPx - insetPx).coerceAtLeast(0f)
            val r = revealStartRadius + (targetRadius - revealStartRadius) * t
            revealClipPath.reset()
            SquircleKeyDrawable.buildSquirclePath(
                revealClipPath,
                currentRevealRect.left, currentRevealRect.top, currentRevealRect.right, currentRevealRect.bottom,
                r, SquircleKeyDrawable.DEFAULT_SMOOTHING, true
            )

            val localExpandRect = RectF(
                currentRevealRect.left,
                currentRevealRect.top - backdropTop,
                currentRevealRect.right,
                currentRevealRect.bottom - backdropTop
            )
            val mainKv = KeyboardSwitcher.getInstance().mainKeyboardView
            val canDrawLiveDodge = mainKv != null && mainKv.keyboard != null && mainKv.width > 0
            var hasBackdropNodeReady = false

            if (canDrawLiveDodge || node != null || (bmp != null && !bmp.isRecycled)) {
                val bgAlpha = (1f - (t / 0.78f)).coerceAtLeast(0f)
                if (bgAlpha > 0.01f) {
                    val blurPx = TypedValue.applyDimension(
                        TypedValue.COMPLEX_UNIT_DIP,
                        8f * (t / 0.75f).coerceAtMost(1f),
                        resources.displayMetrics
                    )

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && canvas.isHardwareAccelerated) {
                        if (backdropRenderNode == null) {
                            backdropRenderNode = RenderNode("ClipboardBackdropBlur")
                        }
                        val bdNode = backdropRenderNode!!
                        bdNode.setPosition(0, 0, width, height)
                        bdNode.alpha = bgAlpha
                        if (blurPx > 0.5f) {
                            bdNode.setRenderEffect(
                                RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)
                            )
                        } else {
                            bdNode.setRenderEffect(null)
                        }
                        val rc: RecordingCanvas = bdNode.beginRecording()
                        rc.save()
                        rc.translate(0f, backdropTop)
                        if (canDrawLiveDodge) {
                            mainKv!!.drawBackdropKeysDodgingRect(rc, localExpandRect, t)
                        } else if (node != null) {
                            rc.drawRenderNode(node)
                        } else if (bmp != null) {
                            rc.drawBitmap(bmp, 0f, 0f, null)
                        }
                        rc.restore()
                        bdNode.endRecording()
                        canvas.save()
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            canvas.clipOutPath(revealClipPath)
                        }
                        canvas.drawRenderNode(bdNode)
                        canvas.restore()
                        hasBackdropNodeReady = true
                    } else if (canDrawLiveDodge) {
                        val saveLayer = canvas.saveLayerAlpha(0f, 0f, width.toFloat(), height.toFloat(), Math.round(bgAlpha * 255f))
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            canvas.clipOutPath(revealClipPath)
                        }
                        canvas.translate(0f, backdropTop)
                        mainKv!!.drawBackdropKeysDodgingRect(canvas, localExpandRect, t)
                        canvas.restoreToCount(saveLayer)
                    } else if (bmp != null) {
                        canvas.save()
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            canvas.clipOutPath(revealClipPath)
                        }
                        val alphaPaint = Paint().apply { alpha = Math.round(bgAlpha * 255f) }
                        canvas.drawBitmap(bmp, 0f, backdropTop, alphaPaint)
                        canvas.restore()
                    }
                }
            }

            val contentAlpha = ((t - 0.04f) / 0.34f).coerceIn(0f, 1f)
            val contentScale = 0.88f + 0.12f * t

            // Animasi ekspansi spacebar dengan refraksi hidup ala iOS 27 (hanya saat Liquid Glass aktif)
            val sharpBmp = if (Settings.getValues().mWallpaperLiquidGlass) resolveSharpWallpaperBitmap() else null
            val hasOffset = sharpBmp != null && helium314.keyboard.latin.common.LiquidGlassKeyRenderer
                .computeOffsetInMainKeyboardFrame(this, glassFrameOffset)
            if (sharpBmp != null && liveGlassLens.drawRevealGlassSheet(
                    canvas, width, height, currentRevealRect, r, t,
                    if (hasBackdropNodeReady) backdropRenderNode else null,
                    if (hasOffset) sharpBmp else null,
                    glassFrameOffset[0], glassFrameOffset[1]
                ) { rc ->
                    if (contentAlpha > 0.01f) {
                        rc.saveLayerAlpha(0f, 0f, width.toFloat(), height.toFloat(), Math.round(contentAlpha * 255f))
                        rc.scale(contentScale, contentScale, currentRevealRect.centerX(), currentRevealRect.centerY())
                        drawClipboardContentWithGlass(rc)
                        rc.restore()
                    }
                }
            ) {
                return
            }

            // Fallback untuk API < 33 / software canvas
            canvas.save()
            canvas.clipPath(revealClipPath)

            val fillFade = if (t < 0.55f) 1f else (1f - ((t - 0.55f) / 0.37f)).coerceAtLeast(0f)
            val originalAlpha = revealFillPaint.alpha
            revealFillPaint.alpha = Math.round(originalAlpha * fillFade)
            canvas.drawPath(revealClipPath, revealFillPaint)
            revealFillPaint.alpha = originalAlpha

            if (contentAlpha > 0.01f) {
                canvas.saveLayerAlpha(0f, 0f, width.toFloat(), height.toFloat(), Math.round(contentAlpha * 255f))
                canvas.scale(contentScale, contentScale, currentRevealRect.centerX(), currentRevealRect.centerY())
                super.dispatchDraw(canvas)
                canvas.restore()
            }

            canvas.restore()
            return
        }

        drawClipboardContentWithGlass(canvas)
    }

    override fun onClick(view: View) {
        if (view.tag is ToolbarKey) {
            onClickToolbarKey(view) {
                keyboardActionListener.onCodeInput(it, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
            }
        }
    }

    override fun onLongClick(view: View): Boolean {
        if (view.tag is ToolbarKey) {
            onLongClickToolbarKey(view) { code, isRepeat ->
                keyboardActionListener.onCodeInput(code, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, isRepeat)
            }
            return true
        }
        return false
    }

    override fun onKeyDown(clipId: Long) {
        keyboardActionListener.onPressKey(KeyCode.NOT_SPECIFIED, 0, 1, HapticEvent.KEY_PRESS)
    }

    override fun onKeyUp(clipId: Long) {
        val clipContent = clipboardHistoryManager.getHistoryEntryContent(clipId)
        if (clipContent?.filename != null) keyboardActionListener.onContent(clipContent.getContentInfo(context))
        else keyboardActionListener.onPasteText(clipContent?.text)
        keyboardActionListener.onReleaseKey(KeyCode.NOT_SPECIFIED, false)
        if (Settings.getValues().mAlphaAfterClipHistoryEntry)
            keyboardActionListener.onCodeInput(KeyCode.ALPHA, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
    }

    override fun onClipInserted(position: Int) {
        clipboardAdapter.notifyItemInserted(position)
        clipboardRecyclerView.smoothScrollToPosition(position)
    }

    override fun onClipsRemoved(position: Int, count: Int) {
        clipboardAdapter.notifyItemRangeRemoved(position, count)
    }

    override fun onClipMoved(oldPosition: Int, newPosition: Int) {
        clipboardAdapter.notifyItemMoved(oldPosition, newPosition)
        clipboardAdapter.notifyItemChanged(newPosition)
        if (newPosition < oldPosition) clipboardRecyclerView.smoothScrollToPosition(newPosition)
    }

    override fun onSharedPreferenceChanged(prefs: SharedPreferences?, key: String?) {
        setToolbarButtonsActivatedStateOnPrefChange(KeyboardSwitcher.getInstance().clipboardStrip!!, key)

        // The setting can only be changed from a settings screen, but adding it to this listener seems necessary: https://github.com/HeliBorg/HeliBoard/pull/1903#issuecomment-3478424606
        if (::clipboardHistoryManager.isInitialized && key == Settings.PREF_CLIPBOARD_HISTORY_PINNED_FIRST) {
            // Ensure settings are reloaded first
            Settings.getInstance().onSharedPreferenceChanged(prefs, key)
            clipboardHistoryManager.sortHistoryEntries()
            clipboardAdapter.notifyDataSetChanged()
        }
    }
}
