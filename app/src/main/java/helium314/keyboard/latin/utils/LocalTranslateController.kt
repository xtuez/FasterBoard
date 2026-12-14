package helium314.keyboard.latin.utils

import android.annotation.SuppressLint
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.edit
import androidx.core.graphics.ColorUtils
import com.google.mlkit.common.MlKitException
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.sdkinternal.MlKitContext
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import helium314.keyboard.event.HapticEvent
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.AudioAndHapticFeedbackManager
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.common.SquircleKeyDrawable
import helium314.keyboard.latin.inputlogic.InputLogic
import helium314.keyboard.latin.settings.Settings
import java.util.Locale
import kotlin.math.abs

class LocalTranslateController(
    private val latinIME: LatinIME,
    private val inputLogic: InputLogic
) {
    companion object {
        const val KEY_CODE_TRANSLATE = -10501
        private const val PREF_SRC_LANG = "local_translate_src"
        private const val PREF_TGT_LANG = "local_translate_tgt"

        private val SUPPORTED_LANGUAGES = listOf(
            TranslateLanguage.INDONESIAN to "Indonesia",
            TranslateLanguage.ENGLISH to "English",
            TranslateLanguage.JAPANESE to "日本語",
            TranslateLanguage.KOREAN to "한국어",
            TranslateLanguage.CHINESE to "中文",
            TranslateLanguage.MALAY to "Melayu",
            TranslateLanguage.ARABIC to "العربية",
            TranslateLanguage.SPANISH to "Español",
            TranslateLanguage.FRENCH to "Français",
            TranslateLanguage.GERMAN to "Deutsch",
            TranslateLanguage.RUSSIAN to "Русский",
            TranslateLanguage.THAI to "ไทย",
            TranslateLanguage.VIETNAMESE to "Tiếng Việt"
        )
    }

    private val handler = Handler(Looper.getMainLooper())
    private val buffer = StringBuilder()
    private var cursorPos: Int = 0
    private var cursorBlinkOn: Boolean = true
    private var transientStatus: String? = null
    private var lastCommittedTranslation = ""
    private var translateGeneration = 0

    var isActive = false
        private set
    private var isModelReady = false
    private var pickingForSource: Boolean? = null

    private var sourceLang: String = TranslateLanguage.INDONESIAN
    private var targetLang: String = TranslateLanguage.ENGLISH
    private var translator: Translator? = null

    private var container: View? = null
    private var dragHandle: View? = null
    private var mainRow: View? = null
    private var sourceBtn: TextView? = null
    private var targetBtn: TextView? = null
    private var inputScroll: HorizontalScrollView? = null
    private var previewText: TextView? = null
    private var pickerScroll: HorizontalScrollView? = null
    private var pickerList: LinearLayout? = null

    private val translateRunnable = Runnable { performTranslation() }
    private val clearStatusRunnable = Runnable {
        transientStatus = null
        updatePreviewUi()
    }
    private val cursorBlinkRunnable = object : Runnable {
        override fun run() {
            if (!isActive) return
            cursorBlinkOn = !cursorBlinkOn
            updatePreviewUi(scrollToCursor = false)
            handler.postDelayed(this, 530L)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun bind(rootView: View?) {
        val prefs = latinIME.prefs()
        sourceLang = prefs.getString(PREF_SRC_LANG, TranslateLanguage.INDONESIAN) ?: TranslateLanguage.INDONESIAN
        targetLang = prefs.getString(PREF_TGT_LANG, TranslateLanguage.ENGLISH) ?: TranslateLanguage.ENGLISH

        if (rootView == null) return
        container = rootView.findViewById(R.id.translate_bar_container)
        dragHandle = rootView.findViewById(R.id.translate_drag_handle)
        mainRow = rootView.findViewById(R.id.translate_main_row)
        sourceBtn = rootView.findViewById(R.id.translate_source_lang)
        targetBtn = rootView.findViewById(R.id.translate_target_lang)
        inputScroll = rootView.findViewById(R.id.translate_input_scroll)
        previewText = rootView.findViewById(R.id.translate_input_preview)
        pickerScroll = rootView.findViewById(R.id.translate_lang_picker_scroll)
        pickerList = rootView.findViewById(R.id.translate_lang_picker_list)

        applyThemeColors()

        sourceBtn?.setOnClickListener { showLanguagePicker(forSource = true) }
        targetBtn?.setOnClickListener { showLanguagePicker(forSource = false) }
        sourceBtn?.setOnLongClickListener {
            swapLanguages()
            true
        }
        targetBtn?.setOnLongClickListener {
            swapLanguages()
            true
        }

        setupRowGestures()

        updateLanguageLabels()
        updatePreviewUi()
        container?.visibility = if (isActive) View.VISIBLE else View.GONE
        KeyboardSwitcher.getInstance().setTranslateBarActive(isActive)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupRowGestures() {
        val bar = container ?: return
        val scroll = inputScroll
        val tv = previewText
        val touchSlop = ViewConfiguration.get(latinIME).scaledTouchSlop
        val dismissThresholdPx = 30f * latinIME.resources.displayMetrics.density
        var downX = 0f
        var downY = 0f
        var isSwipingToClose = false

        val unifiedTouch = View.OnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    isSwipingToClose = false
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    val dist = kotlin.math.hypot(dx, dy)

                    if (!isSwipingToClose && dist > touchSlop) {
                        val isTextBox = (v === scroll || v === tv)
                        val canScrollText = isTextBox && scroll != null &&
                            (scroll.canScrollHorizontally(1) || scroll.canScrollHorizontally(-1))
                        val isHorizontalTextScroll = canScrollText && abs(dx) > abs(dy) * 1.35f

                        if (!isHorizontalTextScroll) {
                            isSwipingToClose = true
                            v.isPressed = false
                            v.cancelLongPress()
                        }
                    }

                    if (isSwipingToClose) {
                        bar.translationX = dx * 0.55f
                        bar.translationY = dy * 0.55f
                        bar.alpha = (1f - dist / (dismissThresholdPx * 2.1f)).coerceIn(0.25f, 1f)
                        if (dist >= dismissThresholdPx) {
                            isSwipingToClose = false
                            bar.translationX = 0f
                            bar.translationY = 0f
                            bar.alpha = 1f
                            AudioAndHapticFeedbackManager.getInstance()
                                .performHapticFeedback(bar, HapticEvent.KEY_PRESS)
                            setActive(false)
                        }
                        true
                    } else {
                        false
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (isSwipingToClose) {
                        isSwipingToClose = false
                        v.isPressed = false
                        v.cancelLongPress()
                        val dist = kotlin.math.hypot(event.rawX - downX, event.rawY - downY)
                        if (dist >= dismissThresholdPx * 0.65f) {
                            bar.translationX = 0f
                            bar.translationY = 0f
                            bar.alpha = 1f
                            AudioAndHapticFeedbackManager.getInstance()
                                .performHapticFeedback(bar, HapticEvent.KEY_PRESS)
                            setActive(false)
                        } else {
                            bar.animate().translationX(0f).translationY(0f).alpha(1f).setDuration(140L).start()
                        }
                        true
                    } else {
                        if (v === scroll || v === tv) {
                            if (!isModelReady && buffer.isEmpty()) {
                                prepareTranslator()
                            } else if (buffer.isNotEmpty() && scroll != null && tv != null && tv.layout != null) {
                                val xInText = (event.x + scroll.scrollX - tv.paddingLeft).coerceAtLeast(0f)
                                val rawOffset = tv.layout.getOffsetForHorizontal(0, xInText)
                                val adjusted = if (rawOffset > cursorPos) rawOffset - 1 else rawOffset
                                cursorPos = adjusted.coerceIn(0, buffer.length)
                                resetCursorBlink()
                                updatePreviewUi(scrollToCursor = false)
                                KeyboardSwitcher.getInstance().updateShiftState(
                                    latinIME.currentAutoCapsState, latinIME.currentRecapitalizeState
                                )
                            }
                        }
                        false
                    }
                }
                MotionEvent.ACTION_CANCEL -> {
                    if (isSwipingToClose) {
                        isSwipingToClose = false
                        bar.animate().translationX(0f).translationY(0f).alpha(1f).setDuration(140L).start()
                        true
                    } else {
                        false
                    }
                }
                else -> false
            }
        }

        // Pasang ke seluruh baris translate agar hitbox swipe seluas 1 row penuh
        listOfNotNull(bar, dragHandle, mainRow, sourceBtn, targetBtn, scroll, tv).forEach {
            it.setOnTouchListener(unifiedTouch)
        }

        // Saat picker bahasa terbuka, swipe vertikal (atas/bawah) juga menutup translate
        pickerScroll?.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    isSwipingToClose = false
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (!isSwipingToClose && abs(dy) > touchSlop && abs(dy) > abs(dx) * 1.3f) {
                        isSwipingToClose = true
                    }
                    if (isSwipingToClose) {
                        bar.translationY = dy * 0.55f
                        bar.alpha = (1f - abs(dy) / (dismissThresholdPx * 2.1f)).coerceIn(0.25f, 1f)
                        if (abs(dy) >= dismissThresholdPx) {
                            isSwipingToClose = false
                            bar.translationX = 0f
                            bar.translationY = 0f
                            bar.alpha = 1f
                            AudioAndHapticFeedbackManager.getInstance()
                                .performHapticFeedback(bar, HapticEvent.KEY_PRESS)
                            setActive(false)
                        }
                        true
                    } else {
                        false
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (isSwipingToClose) {
                        isSwipingToClose = false
                        bar.animate().translationX(0f).translationY(0f).alpha(1f).setDuration(140L).start()
                        true
                    } else {
                        false
                    }
                }
                else -> false
            }
        }
    }

    fun toggle() {
        setActive(!isActive)
    }

    fun setActive(active: Boolean) {
        if (isActive == active) return
        isActive = active
        pickingForSource = null
        mainRow?.visibility = View.VISIBLE
        pickerScroll?.visibility = View.GONE

        container?.apply {
            animate().cancel()
            translationX = 0f
            translationY = 0f
            alpha = 1f
        }

        if (active) {
            inputLogic.finishInput()
            buffer.setLength(0)
            cursorPos = 0
            lastCommittedTranslation = ""
            transientStatus = null

            val selected = inputLogic.mConnection.getSelectedText(0)?.toString()
            if (!selected.isNullOrBlank()) {
                inputLogic.mConnection.commitText("", 1)
                buffer.append(selected)
                cursorPos = buffer.length
            }

            applyThemeColors()
            updateLanguageLabels()
            updatePreviewUi()
            container?.visibility = View.VISIBLE
            KeyboardSwitcher.getInstance().setTranslateBarActive(true)
            resetCursorBlink()
            prepareTranslator()
            if (buffer.isNotEmpty()) {
                scheduleTranslation(immediate = true)
            }
        } else {
            handler.removeCallbacks(translateRunnable)
            handler.removeCallbacks(clearStatusRunnable)
            handler.removeCallbacks(cursorBlinkRunnable)
            buffer.setLength(0)
            cursorPos = 0
            lastCommittedTranslation = ""
            transientStatus = null
            container?.visibility = View.GONE
            KeyboardSwitcher.getInstance().setTranslateBarActive(false)
        }
        KeyboardSwitcher.getInstance().updateShiftState(
            latinIME.currentAutoCapsState, latinIME.currentRecapitalizeState
        )
        container?.rootView?.requestLayout()
    }

    fun getAutoCapsState(editorInfo: android.view.inputmethod.EditorInfo?): Int {
        if (editorInfo == null) return Constants.TextUtils.CAP_MODE_OFF
        val reqModes = editorInfo.inputType and (
            android.text.TextUtils.CAP_MODE_CHARACTERS or
            android.text.TextUtils.CAP_MODE_WORDS or
            android.text.TextUtils.CAP_MODE_SENTENCES
        )
        if (reqModes == 0) return Constants.TextUtils.CAP_MODE_OFF
        val safePos = cursorPos.coerceIn(0, buffer.length)
        return android.text.TextUtils.getCapsMode(buffer, safePos, reqModes)
    }

    fun destroy() {
        handler.removeCallbacks(translateRunnable)
        handler.removeCallbacks(clearStatusRunnable)
        handler.removeCallbacks(cursorBlinkRunnable)
        translator?.close()
        translator = null
    }

    fun handleEvent(
        isFunctional: Boolean,
        keyCode: Int,
        codePoint: Int,
        textToCommit: CharSequence?
    ): Boolean {
        if (!isActive) return false

        if (isFunctional) {
            return when (keyCode) {
                KeyCode.DELETE -> {
                    deleteBeforeCursor()
                    true
                }
                KeyCode.DELETE_WORD -> {
                    deleteWordBeforeCursor()
                    true
                }
                KeyCode.ARROW_LEFT -> {
                    moveCursorBy(-1)
                    true
                }
                KeyCode.ARROW_RIGHT -> {
                    moveCursorBy(1)
                    true
                }
                KeyCode.WORD_LEFT -> {
                    moveCursorWord(forward = false)
                    true
                }
                KeyCode.WORD_RIGHT -> {
                    moveCursorWord(forward = true)
                    true
                }
                KeyCode.MOVE_START_OF_LINE, KeyCode.MOVE_START_OF_PAGE -> {
                    cursorPos = 0
                    resetCursorBlink()
                    updatePreviewUi()
                    true
                }
                KeyCode.MOVE_END_OF_LINE, KeyCode.MOVE_END_OF_PAGE -> {
                    cursorPos = buffer.length
                    resetCursorBlink()
                    updatePreviewUi()
                    true
                }
                KeyCode.CLIPBOARD_PASTE -> {
                    val clip = latinIME.clipboardHistoryManager.getPrimaryClipIfText()
                    if (!clip.isNullOrEmpty()) {
                        insertTextAtCursor(clip)
                        true
                    } else {
                        false
                    }
                }
                KeyCode.SHIFT_ENTER -> {
                    finalizeCurrentSentence()
                    false
                }
                else -> false
            }
        }

        if (codePoint == Constants.CODE_ENTER) {
            finalizeCurrentSentence()
            return false
        }

        if (codePoint >= 32) {
            insertTextAtCursor(String(Character.toChars(codePoint)))
            return true
        }
        if (!textToCommit.isNullOrEmpty()) {
            insertTextAtCursor(textToCommit.toString())
            return true
        }
        return false
    }

    fun handleTextInput(rawText: String?): Boolean {
        if (!isActive || rawText.isNullOrEmpty()) return false
        insertTextAtCursor(rawText)
        return true
    }

    fun handlePasteText(rawText: String?): Boolean {
        if (!isActive || rawText.isNullOrEmpty()) return false
        insertTextAtCursor(rawText)
        return true
    }

    private fun insertTextAtCursor(text: String) {
        if (pickingForSource != null) {
            hideLanguagePicker()
        }
        handler.removeCallbacks(clearStatusRunnable)
        transientStatus = null
        val safePos = cursorPos.coerceIn(0, buffer.length)
        buffer.insert(safePos, text)
        cursorPos = safePos + text.length
        resetCursorBlink()
        updatePreviewUi()
        scheduleTranslation(immediate = false)
    }

    private fun deleteBeforeCursor() {
        handler.removeCallbacks(clearStatusRunnable)
        transientStatus = null
        if (buffer.isEmpty()) {
            if (lastCommittedTranslation.isNotEmpty()) {
                replaceTranslationInEditor("")
            }
            return
        }
        if (cursorPos <= 0) return
        val delStart = if (cursorPos >= 2
            && Character.isLowSurrogate(buffer[cursorPos - 1])
            && Character.isHighSurrogate(buffer[cursorPos - 2])
        ) {
            cursorPos - 2
        } else {
            cursorPos - 1
        }
        buffer.delete(delStart, cursorPos)
        cursorPos = delStart
        resetCursorBlink()
        updatePreviewUi()
        if (buffer.isEmpty()) {
            handler.removeCallbacks(translateRunnable)
            translateGeneration++
            replaceTranslationInEditor("")
        } else {
            scheduleTranslation(immediate = false)
        }
    }

    private fun deleteWordBeforeCursor() {
        handler.removeCallbacks(clearStatusRunnable)
        transientStatus = null
        if (buffer.isEmpty() || cursorPos <= 0) return
        var start = cursorPos
        while (start > 0 && Character.isWhitespace(buffer[start - 1])) start--
        while (start > 0 && !Character.isWhitespace(buffer[start - 1])) start--
        buffer.delete(start, cursorPos)
        cursorPos = start
        resetCursorBlink()
        updatePreviewUi()
        if (buffer.isEmpty()) {
            handler.removeCallbacks(translateRunnable)
            translateGeneration++
            replaceTranslationInEditor("")
        } else {
            scheduleTranslation(immediate = false)
        }
    }

    private fun moveCursorBy(delta: Int) {
        if (buffer.isEmpty()) return
        var next = (cursorPos + delta).coerceIn(0, buffer.length)
        if (delta < 0 && next > 0 && Character.isLowSurrogate(buffer[next])) {
            next--
        } else if (delta > 0 && next < buffer.length && Character.isLowSurrogate(buffer[next])) {
            next++
        }
        cursorPos = next.coerceIn(0, buffer.length)
        resetCursorBlink()
        updatePreviewUi()
    }

    private fun moveCursorWord(forward: Boolean) {
        if (buffer.isEmpty()) return
        var pos = cursorPos
        if (forward) {
            while (pos < buffer.length && Character.isWhitespace(buffer[pos])) pos++
            while (pos < buffer.length && !Character.isWhitespace(buffer[pos])) pos++
        } else {
            while (pos > 0 && Character.isWhitespace(buffer[pos - 1])) pos--
            while (pos > 0 && !Character.isWhitespace(buffer[pos - 1])) pos--
        }
        cursorPos = pos
        resetCursorBlink()
        updatePreviewUi()
    }

    private fun resetCursorBlink() {
        handler.removeCallbacks(cursorBlinkRunnable)
        cursorBlinkOn = true
        if (isActive) {
            handler.postDelayed(cursorBlinkRunnable, 530L)
        }
    }

    private fun finalizeCurrentSentence() {
        handler.removeCallbacks(translateRunnable)
        translateGeneration++
        buffer.setLength(0)
        cursorPos = 0
        lastCommittedTranslation = ""
        updatePreviewUi()
    }

    private fun scheduleTranslation(immediate: Boolean) {
        handler.removeCallbacks(translateRunnable)
        handler.postDelayed(translateRunnable, if (immediate) 20L else 180L)
    }

    private fun setTransientStatus(message: String?, autoClearMs: Long = 0L) {
        handler.removeCallbacks(clearStatusRunnable)
        transientStatus = message
        updatePreviewUi()
        if (message != null && autoClearMs > 0L) {
            handler.postDelayed(clearStatusRunnable, autoClearMs)
        }
    }

    private fun prepareTranslator() {
        translator?.close()
        isModelReady = false
        setTransientStatus(latinIME.getString(R.string.translate_downloading))

        val client = try {
            MlKitContext.initializeIfNeeded(latinIME.applicationContext)
            val options = TranslatorOptions.Builder()
                .setSourceLanguage(sourceLang)
                .setTargetLanguage(targetLang)
                .build()
            Translation.getClient(options)
        } catch (t: Throwable) {
            Log.e("LocalTranslate", "Init translator failed", t)
            setTransientStatus(latinIME.getString(R.string.translate_download_failed))
            return
        }
        translator = client

        val conditions = DownloadConditions.Builder().build()
        client.downloadModelIfNeeded(conditions)
            .addOnSuccessListener {
                if (translator !== client) return@addOnSuccessListener
                isModelReady = true
                setTransientStatus(latinIME.getString(R.string.translate_ready_offline), autoClearMs = 1200L)
                if (buffer.isNotEmpty()) {
                    performTranslation()
                }
            }
            .addOnFailureListener { e ->
                if (translator !== client) return@addOnFailureListener
                isModelReady = false
                Log.e("LocalTranslate", "Download model failed", e)
                val code = (e as? MlKitException)?.errorCode
                setTransientStatus(
                    if (code != null) "${latinIME.getString(R.string.translate_download_failed)} ($code)"
                    else latinIME.getString(R.string.translate_download_failed)
                )
            }
    }

    private fun performTranslation() {
        val text = buffer.toString()
        if (text.isBlank()) {
            replaceTranslationInEditor("")
            return
        }
        val client = translator ?: return
        if (!isModelReady) return

        val gen = ++translateGeneration
        client.translate(text)
            .addOnSuccessListener { result ->
                if (!isActive || gen != translateGeneration) return@addOnSuccessListener
                replaceTranslationInEditor(result)
            }
            .addOnFailureListener {
                if (gen == translateGeneration) {
                    setTransientStatus(latinIME.getString(R.string.translate_download_failed))
                }
            }
    }

    private fun replaceTranslationInEditor(newTranslation: String) {
        val ic = inputLogic.mConnection
        ic.beginBatchEdit()
        if (lastCommittedTranslation.isNotEmpty()) {
            val before = ic.getTextBeforeCursor(lastCommittedTranslation.length, 0)?.toString()
            if (before == lastCommittedTranslation) {
                ic.deleteTextBeforeCursor(lastCommittedTranslation.length)
            }
        }
        if (newTranslation.isNotEmpty()) {
            ic.commitText(newTranslation, 1)
        }
        ic.endBatchEdit()
        lastCommittedTranslation = newTranslation
    }

    private fun swapLanguages() {
        val oldSrc = sourceLang
        sourceLang = targetLang
        targetLang = oldSrc
        saveLanguagePrefs()
        updateLanguageLabels()
        hideLanguagePicker()
        prepareTranslator()
    }

    private fun showLanguagePicker(forSource: Boolean) {
        pickingForSource = forSource
        val list = pickerList ?: return
        list.removeAllViews()

        val colors = Settings.getValues().mColors
        val keyTextColor = colors.get(ColorType.KEY_TEXT)
        val density = latinIME.resources.displayMetrics.density
        val activeCode = if (forSource) sourceLang else targetLang
        val isLightText = ColorUtils.calculateLuminance(keyTextColor) > 0.45

        for ((code, label) in SUPPORTED_LANGUAGES) {
            val isSelected = code == activeCode
            val chip = TextView(latinIME).apply {
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTextColor(
                    if (isSelected) (if (isLightText) Color.rgb(30, 30, 30) else Color.WHITE)
                    else keyTextColor
                )
                gravity = Gravity.CENTER
                val padH = (14f * density).toInt()
                setPadding(padH, 0, padH, 0)
                background = if (isSelected) {
                    GradientDrawable().apply {
                        cornerRadius = 19f * density
                        setColor(ColorUtils.setAlphaComponent(keyTextColor, 225))
                    }
                } else {
                    createKeyLikeDrawable(cornerRadiusPx = 19f * density)
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    (36f * density).toInt()
                ).apply {
                    marginEnd = (6f * density).toInt()
                }
                setOnClickListener {
                    if (forSource) {
                        if (code == targetLang) targetLang = sourceLang
                        sourceLang = code
                    } else {
                        if (code == sourceLang) sourceLang = targetLang
                        targetLang = code
                    }
                    saveLanguagePrefs()
                    updateLanguageLabels()
                    hideLanguagePicker()
                    prepareTranslator()
                }
            }
            list.addView(chip)
        }

        mainRow?.visibility = View.GONE
        pickerScroll?.visibility = View.VISIBLE
    }

    private fun hideLanguagePicker() {
        pickingForSource = null
        pickerScroll?.visibility = View.GONE
        mainRow?.visibility = View.VISIBLE
    }

    private fun saveLanguagePrefs() {
        latinIME.prefs().edit {
            putString(PREF_SRC_LANG, sourceLang)
            putString(PREF_TGT_LANG, targetLang)
        }
    }

    private fun updateLanguageLabels() {
        sourceBtn?.text = sourceLang.uppercase(Locale.US)
        targetBtn?.text = targetLang.uppercase(Locale.US)
    }

    private fun updatePreviewUi(scrollToCursor: Boolean = true) {
        val tv = previewText ?: return
        val colors = Settings.getValues()?.mColors
        val keyTextColor = colors?.get(ColorType.KEY_TEXT) ?: Color.WHITE

        if (buffer.isEmpty()) {
            val status = transientStatus
            if (!status.isNullOrEmpty()) {
                tv.setTextColor(ColorUtils.setAlphaComponent(keyTextColor, 155))
                tv.text = status
            } else {
                tv.setTextColor(keyTextColor)
                tv.text = ""
            }
            return
        }

        tv.setTextColor(keyTextColor)
        val safePos = cursorPos.coerceIn(0, buffer.length)
        val ssb = SpannableStringBuilder(buffer)
        ssb.insert(safePos, "|")
        val cursorColor = if (cursorBlinkOn) keyTextColor else Color.TRANSPARENT
        ssb.setSpan(ForegroundColorSpan(cursorColor), safePos, safePos + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        tv.text = ssb

        if (scrollToCursor) {
            val scroll = inputScroll ?: return
            tv.post {
                val layout = tv.layout ?: return@post
                val cursorX = layout.getPrimaryHorizontal(safePos).toInt()
                val visibleWidth = scroll.width - tv.paddingLeft - tv.paddingRight
                if (visibleWidth > 0) {
                    val targetScroll = (cursorX - visibleWidth + (20f * latinIME.resources.displayMetrics.density).toInt()).coerceAtLeast(0)
                    scroll.smoothScrollTo(targetScroll, 0)
                }
            }
        }
    }

    private fun createKeyLikeDrawable(cornerRadiusPx: Float? = null): GradientDrawable {
        val colors = Settings.getValues().mColors
        val density = latinIME.resources.displayMetrics.density
        val radius = cornerRadiusPx ?: if (colors.themeStyle == KeyboardTheme.STYLE_SQUIRCLE) {
            TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                SquircleKeyDrawable.DEFAULT_CORNER_RADIUS_DP,
                latinIME.resources.displayMetrics
            )
        } else {
            10f * density
        }
        val keyBg = colors.get(ColorType.KEY_BACKGROUND)
        val alpha = (255 * colors.keyBorderOpacity).toInt().coerceIn(28, 255)
        val fillColor = ColorUtils.setAlphaComponent(keyBg, alpha)
        val strokeColor = ColorUtils.setAlphaComponent(colors.get(ColorType.KEY_TEXT), 38)
        return GradientDrawable().apply {
            cornerRadius = radius
            setColor(fillColor)
            setStroke((1f * density).toInt().coerceAtLeast(1), strokeColor)
        }
    }

    private fun applyThemeColors() {
        val sv = Settings.getValues() ?: return
        val colors = sv.mColors
        val keyTextColor = colors.get(ColorType.KEY_TEXT)
        val density = latinIME.resources.displayMetrics.density

        dragHandle?.background = GradientDrawable().apply {
            cornerRadius = 2f * density
            setColor(ColorUtils.setAlphaComponent(keyTextColor, 95))
        }

        sourceBtn?.apply {
            setTextColor(keyTextColor)
            background = createKeyLikeDrawable()
        }
        targetBtn?.apply {
            setTextColor(keyTextColor)
            background = createKeyLikeDrawable()
        }
        inputScroll?.background = createKeyLikeDrawable()
        previewText?.setTextColor(keyTextColor)
    }
}
