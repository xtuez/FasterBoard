// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.content.Context
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import android.graphics.Outline
import android.view.ContextThemeWrapper
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.AndroidView
import helium314.keyboard.keyboard.KeyboardElement
import helium314.keyboard.keyboard.KeyboardLayoutSet
import helium314.keyboard.keyboard.MainKeyboardView
import helium314.keyboard.latin.RichInputMethodManager
import helium314.keyboard.latin.RichInputMethodSubtype
import helium314.keyboard.latin.common.SquircleFrameDrawable
import helium314.keyboard.latin.utils.LanguageOnSpacebarUtils
import helium314.keyboard.latin.utils.ResourceUtils
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.SubtypeUtilsAdditional
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.SquircleKeyDrawable
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.keyboard.internal.KeyboardIconsSet
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.latin.utils.getStringResourceOrName
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.preferences.ListPreference
import helium314.keyboard.settings.SettingsWithoutKey
import helium314.keyboard.settings.Setting
import helium314.keyboard.settings.preferences.Preference
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.preferences.SliderPreference
import helium314.keyboard.settings.preferences.SwitchPreference
import helium314.keyboard.latin.utils.Theme
import helium314.keyboard.settings.dialogs.ColorThemePickerDialog
import helium314.keyboard.settings.dialogs.CustomizeIconsDialog
import helium314.keyboard.settings.initPreview
import helium314.keyboard.settings.preferences.BackgroundImagePref
import helium314.keyboard.settings.preferences.CustomFontPreference
import helium314.keyboard.settings.preferences.KeyboardScalePreference
import helium314.keyboard.settings.preferences.TextInputPreference
import helium314.keyboard.latin.utils.previewDark
import androidx.core.content.edit
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.FoldableUtils
import helium314.keyboard.settings.dialogs.ThreeButtonAlertDialog
import androidx.compose.runtime.key
import androidx.compose.foundation.layout.Box
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.text.font.FontWeight

enum class PreviewAnimType {
    ENTRANCE_NONE, ENTRANCE_STAGGERED, ENTRANCE_FLYME_ALIVE, SWITCH_NONE, SWITCH_MORPHING, SWITCH_STAGGERED_ZOOM, SWITCH_FASTER_SIGNATURE, PASTE_PARTICLES
}
data class PreviewAnimationEvent(val type: PreviewAnimType, val nonce: Long = System.nanoTime())

@Composable
fun AppearanceScreen(
    onClickBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val prefs = ctx.prefs()
    val b = (LocalContext.current.getActivity() as? SettingsActivity)?.prefChanged?.collectAsState()
    if ((b?.value ?: 0) < 0)
        Log.v("irrelevant", "stupid way to trigger recomposition on preference change")
    val dayNightMode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && prefs.getBoolean(Settings.PREF_THEME_DAY_NIGHT, Defaults.PREF_THEME_DAY_NIGHT)
    val hasCustomWallpaper = Settings.getCustomBackgroundFile(ctx, false, false).isFile
        || Settings.getCustomBackgroundFile(ctx, false, true).isFile
        || Settings.getCustomBackgroundFile(ctx, true, false).isFile
        || Settings.getCustomBackgroundFile(ctx, true, true).isFile
    val liquidGlassEnabled = hasCustomWallpaper
        && prefs.getBoolean(Settings.PREF_WALLPAPER_LIQUID_GLASS, Defaults.PREF_WALLPAPER_LIQUID_GLASS)
    val items = listOf(
        R.string.settings_screen_theme,
        Settings.PREF_THEME_STYLE,
        Settings.PREF_ICON_STYLE,
        Settings.PREF_ACCENT_SHIFTED_ICON,
        Settings.PREF_CUSTOM_ICON_NAMES,
        Settings.PREF_THEME_KEY_BORDERS,
        if (prefs.getBoolean(Settings.PREF_THEME_KEY_BORDERS, Defaults.PREF_THEME_KEY_BORDERS))
            Settings.PREF_KEY_BORDER_OPACITY else null,
        Settings.PREF_GLASS_BLUR_RADIUS,
        Settings.PREF_GLASS_FILL_COLOR,
        Settings.PREF_GLASS_FILL_OPACITY,
        Settings.PREF_GLASS_CORNER_RADIUS,
        SettingsWithoutKey.HIGHLIGHT_SETTINGS,
        SettingsWithoutKey.SIZE_POSITION_SETTINGS,
        SettingsWithoutKey.ANIMATION_SETTINGS,
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
            Settings.PREF_THEME_DAY_NIGHT else null,
        Settings.PREF_THEME_COLORS,
        if (dayNightMode) Settings.PREF_THEME_COLORS_NIGHT else null,
        Settings.PREF_NAVBAR_COLOR,
        SettingsWithoutKey.BACKGROUND_IMAGE,
        SettingsWithoutKey.BACKGROUND_IMAGE_LANDSCAPE,
        if (hasCustomWallpaper) Settings.PREF_WALLPAPER_LIQUID_GLASS else null,
        if (liquidGlassEnabled) Settings.PREF_WALLPAPER_LIQUID_GLASS_FROSTED else null,
        R.string.settings_category_miscellaneous,
        Settings.PREF_SPACE_BAR_TEXT,
        SettingsWithoutKey.CUSTOM_FONT,
        SettingsWithoutKey.CUSTOM_EMOJI_FONT,
        if (prefs.getInt(Settings.PREF_EMOJI_MAX_SDK, 0) >= 24)
            Settings.PREF_EMOJI_SKIN_TONE else null,
    )
    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.settings_screen_appearance),
        settings = items,
        stickyHeader = { LiveKeyboardPreview(prefVersion = b?.value ?: 0) }
    )
}

fun createAppearanceSettings(context: Context) = listOf(
    Setting(context, Settings.PREF_THEME_STYLE, R.string.theme_style) { setting ->
        val ctx = LocalContext.current
        val prefs = ctx.prefs()
        val items = KeyboardTheme.STYLES.map {
            it.getStringResourceOrName("style_name_", ctx) to it
        }
        ListPreference(
            setting,
            items,
            Defaults.PREF_THEME_STYLE
        ) {
            if (it != KeyboardTheme.STYLE_HOLO) {
                if (prefs.getString(Settings.PREF_THEME_COLORS, Defaults.PREF_THEME_COLORS) == KeyboardTheme.THEME_HOLO_WHITE)
                    prefs.edit { remove(Settings.PREF_THEME_COLORS) }
                if (prefs.getString(Settings.PREF_THEME_COLORS_NIGHT, Defaults.PREF_THEME_COLORS_NIGHT) == KeyboardTheme.THEME_HOLO_WHITE)
                    prefs.edit { remove(Settings.PREF_THEME_COLORS_NIGHT) }
            }
            KeyboardIconsSet.needsReload = true // only relevant for Settings.PREF_CUSTOM_ICON_NAMES
            KeyboardSwitcher.getInstance().setThemeNeedsReload()
        }
    },
    Setting(context, Settings.PREF_ICON_STYLE, R.string.icon_style) { setting ->
        val ctx = LocalContext.current
        val b = (ctx.getActivity() as? SettingsActivity)?.prefChanged?.collectAsState()
        if ((b?.value ?: 0) < 0)
            Log.v("irrelevant", "stupid way to trigger recomposition on preference change")
        val items = KeyboardTheme.STYLES.map { it.getStringResourceOrName("style_name_", ctx) to it }
        ListPreference(
            setting,
            items,
            Defaults.PREF_ICON_STYLE(ctx.prefs()),
            { ctx.prefs().edit { remove(Settings.PREF_ICON_STYLE) } }
        ) {
            KeyboardIconsSet.needsReload = true // only relevant for Settings.PREF_CUSTOM_ICON_NAMES
            KeyboardSwitcher.getInstance().setThemeNeedsReload()
        }
    },
    Setting(context, Settings.PREF_ACCENT_SHIFTED_ICON, R.string.accent_shifted_icon) {
        SwitchPreference(it, Defaults.PREF_ACCENT_SHIFTED_ICON) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, Settings.PREF_CUSTOM_ICON_NAMES, R.string.customize_icons) { setting ->
        var showDialog by rememberSaveable { mutableStateOf(false) }
        Preference(
            name = setting.title,
            onClick = { showDialog = true }
        )
        if (showDialog) {
            KeyboardIconsSet.instance.loadIcons(LocalContext.current)
            CustomizeIconsDialog(setting.key) { showDialog = false }
        }
    },
    Setting(context, Settings.PREF_THEME_COLORS, R.string.theme_colors) { setting ->
        val ctx = LocalContext.current
        val prefs = ctx.prefs()
        val b = (ctx.getActivity() as? SettingsActivity)?.prefChanged?.collectAsState()
        if ((b?.value ?: 0) < 0)
            Log.v("irrelevant", "stupid way to trigger recomposition on preference change")
        var showDialog by rememberSaveable { mutableStateOf(false) }
        Preference(
            name = setting.title,
            description = prefs.getString(setting.key, Defaults.PREF_THEME_COLORS)!!.getStringResourceOrName("theme_name_", ctx),
            onClick = { showDialog = true }
        )
        if (showDialog)
            ColorThemePickerDialog(
                onDismissRequest = { showDialog = false },
                setting = setting,
                isNight = false,
                default = Defaults.PREF_THEME_COLORS
            )
    },
    Setting(context, Settings.PREF_THEME_COLORS_NIGHT, R.string.theme_colors_night) { setting ->
        val ctx = LocalContext.current
        val b = (ctx.getActivity() as? SettingsActivity)?.prefChanged?.collectAsState()
        val prefs = ctx.prefs()
        if ((b?.value ?: 0) < 0)
            Log.v("irrelevant", "stupid way to trigger recomposition on preference change")
        var showDialog by rememberSaveable { mutableStateOf(false) }
        Preference(
            name = setting.title,
            description = prefs.getString(setting.key, Defaults.PREF_THEME_COLORS_NIGHT)!!.getStringResourceOrName("theme_name_", ctx),
            onClick = { showDialog = true }
        )
        if (showDialog)
            ColorThemePickerDialog(
                onDismissRequest = { showDialog = false },
                setting = setting,
                isNight = true,
                default = Defaults.PREF_THEME_COLORS_NIGHT
            )
    },
    Setting(context, Settings.PREF_THEME_KEY_BORDERS, R.string.key_borders) {
        SwitchPreference(it, Defaults.PREF_THEME_KEY_BORDERS) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, Settings.PREF_KEY_BORDER_OPACITY, R.string.key_border_opacity) { setting ->
        SliderPreference(
            name = setting.title,
            key = setting.key,
            default = Defaults.PREF_KEY_BORDER_OPACITY,
            range = 0f..100f,
            stepSize = 5,
            description = { "$it%" }
        ) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, Settings.PREF_GLASS_BLUR_RADIUS, R.string.glass_blur_radius) { setting ->
        SliderPreference(
            name = setting.title,
            key = setting.key,
            default = Defaults.PREF_GLASS_BLUR_RADIUS,
            range = 0f..100f,
            stepSize = 5,
            description = { "${it.toInt()}%" }
        ) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, Settings.PREF_GLASS_FILL_COLOR, R.string.glass_fill_color) { setting ->
        val ctx = LocalContext.current
        val b = (ctx.getActivity() as? SettingsActivity)?.prefChanged?.collectAsState()
        val prefs = ctx.prefs()
        if ((b?.value ?: 0) < 0)
            Log.v("irrelevant", "stupid way to trigger recomposition on preference change")
        var showDialog by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
        Preference(
            name = setting.title,
            description = String.format("#%08X", prefs.getInt(setting.key, Defaults.PREF_GLASS_FILL_COLOR)),
            onClick = { showDialog = true }
        )
        if (showDialog) {
            helium314.keyboard.settings.dialogs.ColorPickerDialog(
                onDismissRequest = { showDialog = false },
                initialColor = prefs.getInt(setting.key, Defaults.PREF_GLASS_FILL_COLOR),
                title = setting.title,
                showDefault = true,
                onDefault = {
                    prefs.edit { putInt(setting.key, Defaults.PREF_GLASS_FILL_COLOR) }
                    showDialog = false
                    KeyboardSwitcher.getInstance().setThemeNeedsReload()
                },
                onConfirmed = {
                    prefs.edit { putInt(setting.key, it) }
                    showDialog = false
                    KeyboardSwitcher.getInstance().setThemeNeedsReload()
                }
            )
        }
    },
    Setting(context, Settings.PREF_GLASS_FILL_OPACITY, R.string.glass_fill_opacity) { setting ->
        SliderPreference(
            name = setting.title,
            key = setting.key,
            default = Defaults.PREF_GLASS_FILL_OPACITY,
            range = 0f..100f,
            stepSize = 5,
            description = { "${it.toInt()}%" }
        ) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, Settings.PREF_GLASS_CORNER_RADIUS, R.string.glass_corner_radius) { setting ->
        SliderPreference(
            name = setting.title,
            key = setting.key,
            default = Defaults.PREF_GLASS_CORNER_RADIUS,
            range = 0f..40f,
            stepSize = 1,
            description = { "${it}dp" }
        ) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, SettingsWithoutKey.HIGHLIGHT_SETTINGS, R.string.glass_highlight_settings) { setting ->
        Preference(
            name = setting.title,
            onClick = { helium314.keyboard.settings.SettingsDestination.navigateTo(helium314.keyboard.settings.SettingsDestination.HighlightSettings) }
        )
    },
    Setting(context, SettingsWithoutKey.SIZE_POSITION_SETTINGS, R.string.size_position_settings) { setting ->
        Preference(
            name = setting.title,
            onClick = { helium314.keyboard.settings.SettingsDestination.navigateTo(helium314.keyboard.settings.SettingsDestination.SizePositionSettings) }
        )
    },
    Setting(context, SettingsWithoutKey.ANIMATION_SETTINGS, R.string.animation_settings) { setting ->
        Preference(
            name = setting.title,
            onClick = { helium314.keyboard.settings.SettingsDestination.navigateTo(helium314.keyboard.settings.SettingsDestination.AnimationSettings) }
        )
    },
    Setting(context, Settings.PREF_THEME_DAY_NIGHT, R.string.day_night_mode, R.string.day_night_mode_summary) {
        SwitchPreference(it, Defaults.PREF_THEME_DAY_NIGHT) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, Settings.PREF_NAVBAR_COLOR, R.string.theme_navbar, R.string.day_night_mode_summary) {
        SwitchPreference(it, Defaults.PREF_NAVBAR_COLOR)
    },
    Setting(context, SettingsWithoutKey.BACKGROUND_IMAGE, R.string.customize_background_image) {
        BackgroundImagePref(it, false)
    },
    Setting(context, SettingsWithoutKey.BACKGROUND_IMAGE_LANDSCAPE,
        R.string.customize_background_image_landscape, R.string.summary_customize_background_image_landscape)
    {
        BackgroundImagePref(it, true)
    },
    Setting(context, Settings.PREF_WALLPAPER_LIQUID_GLASS, R.string.prefs_wallpaper_liquid_glass, R.string.prefs_wallpaper_liquid_glass_summary) {
        SwitchPreference(it, Defaults.PREF_WALLPAPER_LIQUID_GLASS) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, Settings.PREF_WALLPAPER_LIQUID_GLASS_FROSTED, R.string.prefs_wallpaper_liquid_glass_frosted) { setting ->
        SliderPreference(
            name = setting.title,
            key = setting.key,
            default = Defaults.PREF_WALLPAPER_LIQUID_GLASS_FROSTED,
            range = 0f..100f,
            stepSize = 5,
            description = { "${it.toInt()}%" }
        ) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, Settings.PREF_SPACE_BAR_TEXT, R.string.prefs_space_bar_text) {
        TextInputPreference(it, Defaults.PREF_SPACE_BAR_TEXT)
    },
    Setting(context, SettingsWithoutKey.CUSTOM_FONT, R.string.custom_font) {
        CustomFontPreference(it, Settings.getCustomFontFile(LocalContext.current), R.string.custom_font)
    },
    Setting(context, SettingsWithoutKey.CUSTOM_EMOJI_FONT, R.string.custom_emoji_font) {
        CustomFontPreference(it, Settings.getCustomEmojiFontFile(LocalContext.current), R.string.custom_emoji_font)
    },
    Setting(context, Settings.PREF_EMOJI_SKIN_TONE, R.string.prefs_emoji_skin_tone) { setting ->
        val items = listOf(
            stringResource(R.string.prefs_emoji_skin_tone_neutral) to "",
            "\uD83C\uDFFB" to "\uD83C\uDFFB",
            "\uD83C\uDFFC" to "\uD83C\uDFFC",
            "\uD83C\uDFFD" to "\uD83C\uDFFD",
            "\uD83C\uDFFE" to "\uD83C\uDFFE",
            "\uD83C\uDFFF" to "\uD83C\uDFFF"
        )
        ListPreference(setting, items, Defaults.PREF_EMOJI_SKIN_TONE) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
)

@Composable
internal fun LiveKeyboardPreview(prefVersion: Int, animationEvent: PreviewAnimationEvent? = null) {
    val ctx = LocalContext.current
    val density = LocalDensity.current
    val prefs = ctx.prefs()

    // Sinkronkan Settings terbaru setiap slider/opsi berubah
    val theme = remember(prefVersion) { KeyboardTheme.getKeyboardTheme(ctx) }
    val themedContext = remember(theme) { ContextThemeWrapper(ctx, theme.mStyleId) }
    val settingsValues = remember(prefVersion, theme) {
        val cur = Settings.getValues()
        Settings.getInstance().loadSettings(themedContext, cur.mLocale, cur.mInputAttributes)
        Settings.getValues()
    }

    val blurPercent = prefs.getInt(Settings.PREF_GLASS_BLUR_RADIUS, Defaults.PREF_GLASS_BLUR_RADIUS)
    val cornerRadiusDp = prefs.getInt(Settings.PREF_GLASS_CORNER_RADIUS, Defaults.PREF_GLASS_CORNER_RADIUS).toFloat()
    val isFloating = settingsValues.mIsFloatingKeyboard

    val kbWidth = remember(prefVersion) { ResourceUtils.getKeyboardWidth(themedContext, settingsValues) }
    val kbHeight = remember(prefVersion) { ResourceUtils.getKeyboardHeight(themedContext.resources, settingsValues) }
    val padSidePx = remember(isFloating, density) { with(density) { if (isFloating) 0 else 8.dp.roundToPx() } }
    val padTopPx = remember(isFloating, density) { with(density) { if (isFloating) 0 else 10.dp.roundToPx() } }

    val hasToolbar = settingsValues.mToolbarMode != helium314.keyboard.latin.utils.ToolbarMode.HIDDEN
    val toolbarHeightPx = remember(hasToolbar, themedContext) {
        if (hasToolbar) themedContext.resources.getDimensionPixelSize(R.dimen.config_suggestions_strip_height) else 0
    }
    val frameW = kbWidth + padSidePx * 2
    val frameH = kbHeight + toolbarHeightPx + padTopPx

    val appearanceSignature = remember(prefVersion, isFloating, kbWidth, kbHeight, theme) {
        prefs.all.filterKeys {
            it != Settings.PREF_PASTE_ANIMATION &&
            it != Settings.PREF_KEYBOARD_ANIMATION_IN &&
            it != Settings.PREF_SWITCH_KEYBOARD_ANIMATION
        }.hashCode()
    }

    var inputViewBinding by remember { mutableStateOf<helium314.keyboard.latin.databinding.InputViewBinding?>(null) }
    var measuredFrameH by remember(appearanceSignature) { mutableStateOf(frameH) }

    LaunchedEffect(animationEvent?.nonce) {
        val evt = animationEvent ?: return@LaunchedEffect
        val binding = inputViewBinding ?: return@LaunchedEffect
        val kv = binding.mainKeyboardFrame.keyboardView
        val suggestionStripView = binding.mainKeyboardFrame.stripContainer.suggestionStripView
        val mainKeyboardFrame = binding.mainKeyboardFrame.root
        val inputView = binding.root

        val keyboards = kv.tag as? Pair<*, *> ?: return@LaunchedEffect
        val keyboardAlpha = keyboards.first as? helium314.keyboard.keyboard.Keyboard ?: return@LaunchedEffect
        val keyboardSym = keyboards.second as? helium314.keyboard.keyboard.Keyboard ?: return@LaunchedEffect

        when (evt.type) {
            PreviewAnimType.ENTRANCE_NONE -> {
                helium314.keyboard.latin.utils.FlymeOpticsAnimator.cancel(mainKeyboardFrame)
                kv.alpha = 1f
                kv.scaleX = 1f
                kv.scaleY = 1f
                kv.translationY = 0f
                suggestionStripView.alpha = 1f
            }
            PreviewAnimType.ENTRANCE_STAGGERED -> {
                helium314.keyboard.latin.utils.FlymeOpticsAnimator.cancel(mainKeyboardFrame)
                kv.startEntranceRowStaggerAnimation()
                if (suggestionStripView.visibility == View.VISIBLE) {
                    suggestionStripView.startEntranceAnimation()
                }
            }
            PreviewAnimType.ENTRANCE_FLYME_ALIVE -> {
                helium314.keyboard.latin.utils.FlymeOpticsAnimator.playIn(mainKeyboardFrame)
            }
            PreviewAnimType.SWITCH_NONE -> {
                val nextKbd = if (kv.keyboard == keyboardAlpha) keyboardSym else keyboardAlpha
                kv.setKeyboard(nextKbd)
            }
            PreviewAnimType.SWITCH_MORPHING -> {
                val oldKbd = kv.keyboard
                val nextKbd = if (oldKbd == keyboardAlpha) keyboardSym else keyboardAlpha
                kv.setKeyboard(nextKbd)
                kv.startLiquidMorphTransition(oldKbd)
            }
            PreviewAnimType.SWITCH_STAGGERED_ZOOM -> {
                val oldKbd = kv.keyboard
                val nextKbd = if (oldKbd == keyboardAlpha) keyboardSym else keyboardAlpha
                kv.setKeyboard(nextKbd)
                kv.startStaggeredZoomTransition(oldKbd)
            }
            PreviewAnimType.SWITCH_FASTER_SIGNATURE -> {
                val oldKbd = kv.keyboard
                val nextKbd = if (oldKbd == keyboardAlpha) keyboardSym else keyboardAlpha
                kv.setKeyboard(nextKbd)
                kv.startFasterSignatureTransition()
            }
            PreviewAnimType.PASTE_PARTICLES -> {
                inputView.startPasteParticleAnimation("FasterBoard")
            }
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp)
                .height(192.dp)
                .clip(RoundedCornerShape(22.dp))
        ) {
            val boxWPx = with(density) { maxWidth.toPx() }
            val boxHPx = with(density) { maxHeight.toPx() }
            val topMarginPx = with(density) { 12.dp.toPx() }
            val sideMarginPx = with(density) { 6.dp.toPx() }
            val activeH = measuredFrameH.coerceAtLeast(1)
            val scale = minOf(
                (boxWPx - sideMarginPx * 2f) / frameW.coerceAtLeast(1),
                (boxHPx - topMarginPx) / activeH
            ).coerceAtMost(1f)

            val scaledW = frameW * scale
            val scaledH = activeH * scale
            val frameLeft = (boxWPx - scaledW) * 0.5f
            val frameTop = boxHPx - scaledH

            val keyboardClipShape = remember(frameLeft, frameTop, scaledW, scaledH, cornerRadiusDp, scale, isFloating, density) {
                GenericShape { _, _ ->
                    val rPx = with(density) { cornerRadiusDp.dp.toPx() } * scale
                    val androidPath = android.graphics.Path()
                    SquircleKeyDrawable.buildSquirclePath(
                        androidPath, frameLeft, frameTop, frameLeft + scaledW, frameTop + scaledH,
                        rPx, SquircleKeyDrawable.DEFAULT_SMOOTHING, isFloating
                    )
                    addPath(androidPath.asComposePath())
                }
            }

            val isNightPreview = ResourceUtils.isNight(ctx.resources) &&
                prefs.getBoolean(Settings.PREF_THEME_DAY_NIGHT, Defaults.PREF_THEME_DAY_NIGHT)
            val customBgBitmap = remember(prefVersion, isNightPreview) {
                (Settings.readUserBackgroundImage(ctx, isNightPreview) as? android.graphics.drawable.BitmapDrawable)
                    ?.bitmap
                    ?.takeIf { !it.isRecycled }
            }

            val blurModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurPercent > 0) {
                Modifier.blur((blurPercent * 0.22f).dp)
            } else {
                Modifier
            }

            Image(
                painter = painterResource(id = R.drawable.preview_wallpaper),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )

            if (customBgBitmap == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurPercent > 0) {
                Image(
                    painter = painterResource(id = R.drawable.preview_wallpaper),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(keyboardClipShape)
                        .then(blurModifier)
                )
            }

            key(appearanceSignature) {
                androidx.compose.ui.viewinterop.AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { context ->
                        val host = object : FrameLayout(context) {
                            override fun dispatchTouchEvent(ev: MotionEvent?): Boolean = false
                        }.apply {
                            clipChildren = false
                            clipToPadding = false
                            setBackgroundColor(android.graphics.Color.TRANSPARENT)
                        }

                        val currentTheme = KeyboardTheme.getKeyboardTheme(ctx)
                        val ctxTheme = ContextThemeWrapper(ctx, currentTheme.mStyleId)
                        val curSv = Settings.getValues()
                        Settings.getInstance().loadSettings(ctxTheme, curSv.mLocale, curSv.mInputAttributes)
                        val sv = Settings.getValues()

                        KeyboardLayoutSet.onKeyboardThemeChanged()
                        KeyboardIconsSet.instance.loadIcons(ctxTheme)

                        val binding = helium314.keyboard.latin.databinding.InputViewBinding.inflate(android.view.LayoutInflater.from(ctxTheme))

                        binding.mainKeyboardFrame.keyboardViewWrapper.keyboardActionListener = helium314.keyboard.keyboard.KeyboardActionListener.EMPTY_LISTENER
                        binding.mainKeyboardFrame.keyboardView.setHardwareAcceleratedDrawingEnabled(true)

                        if (sv.mToolbarMode != helium314.keyboard.latin.utils.ToolbarMode.HIDDEN) {
                            binding.mainKeyboardFrame.stripContainer.suggestionStripView.visibility = View.VISIBLE
                        } else {
                            binding.mainKeyboardFrame.stripContainer.suggestionStripView.visibility = View.GONE
                        }
                        binding.mainKeyboardFrame.stripContainer.emojiTabStrip.visibility = View.GONE
                        binding.mainKeyboardFrame.stripContainer.clipboardStripScrollView.visibility = View.GONE

                        binding.root.clipChildren = false
                        binding.root.clipToPadding = false
                        binding.root.setPreviewMode(true)
                        binding.root.updateLiquidGlassAppearance()
                        binding.root.setBackgroundColor(android.graphics.Color.TRANSPARENT)

                        runCatching {
                            val subtype = SubtypeSettings.getEnabledSubtypes(true).firstOrNull()
                                ?: SubtypeUtilsAdditional.createDefaultSubtype(sv.mLocale)
                            val richSubtype = RichInputMethodSubtype.get(subtype)
                            val layoutSet = KeyboardLayoutSet.Builder(ctxTheme, EditorInfo(), sv)
                                .setKeyboardGeometry(kbWidth, kbHeight)
                                .setSubtype(richSubtype)
                                .build()

                            val keyboardAlpha = layoutSet.getKeyboard(KeyboardElement.ALPHABET)
                            val keyboardSym = layoutSet.getKeyboard(KeyboardElement.SYMBOLS)
                            binding.mainKeyboardFrame.keyboardView.tag = keyboardAlpha to keyboardSym

                            binding.mainKeyboardFrame.keyboardView.setKeyboard(keyboardAlpha)
                            val langFormat = LanguageOnSpacebarUtils.getLanguageOnSpacebarFormatType(keyboardAlpha.mId.subtype)
                            val multiIme = runCatching {
                                RichInputMethodManager.getInstance().hasMultipleEnabledIMEsOrSubtypes(true)
                            }.getOrDefault(false)
                            binding.mainKeyboardFrame.keyboardView.startDisplayLanguageOnSpacebar(false, langFormat, multiIme)
                            binding.mainKeyboardFrame.keyboardView.invalidateAllKeys()
                        }

                        binding.root.measure(
                            View.MeasureSpec.makeMeasureSpec(frameW, View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
                        )
                        val realH = binding.root.measuredHeight.coerceAtLeast(frameH)
                        if (measuredFrameH != realH) {
                            measuredFrameH = realH
                        }
                        val realScale = minOf(
                            (boxWPx - sideMarginPx * 2f) / frameW.coerceAtLeast(1),
                            (boxHPx - topMarginPx) / realH.coerceAtLeast(1)
                        ).coerceAtMost(1f)
                        val realScaledW = frameW * realScale
                        val realScaledH = realH * realScale
                        val realLeft = (boxWPx - realScaledW) * 0.5f
                        val realTop = boxHPx - realScaledH

                        binding.root.pivotX = 0f
                        binding.root.pivotY = 0f
                        binding.root.scaleX = realScale
                        binding.root.scaleY = realScale
                        binding.root.translationX = realLeft
                        binding.root.translationY = realTop

                        host.addView(binding.root, FrameLayout.LayoutParams(frameW, realH))
                        host.tag = binding
                        inputViewBinding = binding
                        host
                    },
                    onRelease = { host ->
                        val binding = host.tag as? helium314.keyboard.latin.databinding.InputViewBinding
                        if (binding != null) {
                            helium314.keyboard.latin.utils.FlymeOpticsAnimator.cancel(binding.mainKeyboardFrame.root)
                            binding.root.cancelPasteParticleAnimation()
                            binding.mainKeyboardFrame.stripContainer.suggestionStripView.cancelEntranceAnimation()
                        }
                        inputViewBinding = null
                    }
                )
            }
        }
        HorizontalDivider(
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
        )
    }
}

@Preview
@Composable
private fun Preview() {
    initPreview(LocalContext.current)
    Theme(previewDark) {
        Surface {
            AppearanceScreen(onClickBack = {})
        }
    }
}
