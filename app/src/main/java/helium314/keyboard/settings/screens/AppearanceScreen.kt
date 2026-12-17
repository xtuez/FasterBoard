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
        Settings.PREF_GLASS_DARK_CONTRAST_APPS,
        Settings.PREF_GLASS_FILL_OPACITY,
        Settings.PREF_GLASS_CORNER_RADIUS,
        SettingsWithoutKey.HIGHLIGHT_SETTINGS,
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
            Settings.PREF_THEME_DAY_NIGHT else null,
        Settings.PREF_THEME_COLORS,
        if (dayNightMode) Settings.PREF_THEME_COLORS_NIGHT else null,
        Settings.PREF_NAVBAR_COLOR,
        SettingsWithoutKey.BACKGROUND_IMAGE,
        SettingsWithoutKey.BACKGROUND_IMAGE_LANDSCAPE,
        if (hasCustomWallpaper) Settings.PREF_WALLPAPER_LIQUID_GLASS else null,
        R.string.settings_category_miscellaneous,
        Settings.PREF_ENABLE_SPLIT_KEYBOARD,
        if (prefs.getBoolean(Settings.PREF_ENABLE_SPLIT_KEYBOARD_LANDSCAPE, Defaults.PREF_ENABLE_SPLIT_KEYBOARD)
            || prefs.getBoolean(Settings.PREF_ENABLE_SPLIT_KEYBOARD, Defaults.PREF_ENABLE_SPLIT_KEYBOARD)
            || prefs.getBoolean(Settings.PREF_ENABLE_SPLIT_KEYBOARD_FOLDED, Defaults.PREF_ENABLE_SPLIT_KEYBOARD)
            || prefs.getBoolean(Settings.PREF_ENABLE_SPLIT_KEYBOARD_FOLDED_LANDSCAPE, Defaults.PREF_ENABLE_SPLIT_KEYBOARD)
            )
            Settings.PREF_SPLIT_SPACER_SCALE_PREFIX else null,
        if (prefs.getBoolean(Settings.PREF_THEME_KEY_BORDERS, Defaults.PREF_THEME_KEY_BORDERS))
            Settings.PREF_KEY_GAP_SCALE_PREFIX else null,
        Settings.PREF_KEYBOARD_HEIGHT_SCALE_PREFIX,
        Settings.PREF_BOTTOM_ROW_SCALE_PREFIX,
        Settings.PREF_BOTTOM_PADDING_SCALE_PREFIX,
        Settings.PREF_SIDE_PADDING_SCALE_PREFIX,
        Settings.PREF_FULLSCREEN_CAMERA_CUTOUT,
        Settings.PREF_PASTE_ANIMATION,
        Settings.PREF_SWITCH_KEYBOARD_ANIMATION,
        Settings.PREF_SPACE_BAR_TEXT,
        SettingsWithoutKey.CUSTOM_FONT,
        Settings.PREF_FONT_SCALE,
        if (prefs.getBoolean(Settings.PREF_SHOW_HINTS, Defaults.PREF_SHOW_HINTS)) Settings.PREF_HINT_FONT_SCALE else null,
        SettingsWithoutKey.CUSTOM_EMOJI_FONT,
        Settings.PREF_EMOJI_FONT_SCALE,
        if (prefs.getFloat(Settings.PREF_EMOJI_FONT_SCALE, Defaults.PREF_EMOJI_FONT_SCALE) != 1f)
            Settings.PREF_EMOJI_KEY_FIT else null,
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
    Setting(context, Settings.PREF_GLASS_DARK_CONTRAST_APPS, R.string.glass_dark_contrast_apps) { setting ->
        val ctx = LocalContext.current
        val prefs = ctx.prefs()
        val b = (ctx.getActivity() as? SettingsActivity)?.prefChanged?.collectAsState()
        if ((b?.value ?: 0) < 0)
            Log.v("irrelevant", "recompose trigger")
        val savedRaw = prefs.getString(setting.key, Defaults.PREF_GLASS_DARK_CONTRAST_APPS).orEmpty()
        val savedSet = remember(savedRaw) {
            savedRaw.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        }
        var showDialog by rememberSaveable { mutableStateOf(false) }

        Preference(
            name = setting.title,
            description = "${savedSet.size} apps selected",
            onClick = { showDialog = true }
        )

        if (showDialog) {
            data class AppEntry(val packageName: String, val label: String, val icon: androidx.compose.ui.graphics.ImageBitmap?)
            var searchQuery by remember { mutableStateOf("") }
            var selectedApps by remember(savedSet) { mutableStateOf(savedSet) }

            val installedApps = remember {
                val pm = ctx.packageManager
                val intent = android.content.Intent(android.content.Intent.ACTION_MAIN, null).apply {
                    addCategory(android.content.Intent.CATEGORY_LAUNCHER)
                }
                pm.queryIntentActivities(intent, 0)
                    .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
                    .distinctBy { it.first }
                    .map { (pkg, label) ->
                        val bmp = runCatching {
                            pm.getApplicationIcon(pkg).toBitmap(72, 72).asImageBitmap()
                        }.getOrNull()
                        AppEntry(pkg, label, bmp)
                    }
                    .sortedWith(compareByDescending<AppEntry> { it.packageName in savedSet }.thenBy { it.label.lowercase() })
            }

            val filteredApps = remember(searchQuery, installedApps) {
                val q = searchQuery.trim().lowercase()
                if (q.isEmpty()) installedApps
                else installedApps.filter { it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q) }
            }

            ThreeButtonAlertDialog(
                onDismissRequest = { showDialog = false },
                onConfirmed = {
                    prefs.edit { putString(setting.key, selectedApps.joinToString(",")) }
                    showDialog = false
                },
                title = { Text(setting.title) },
                content = {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        androidx.compose.material3.OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Search apps...") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                        )
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(360.dp)
                        ) {
                            items(filteredApps, key = { it.packageName }) { app ->
                                val isChecked = app.packageName in selectedApps
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            selectedApps = if (isChecked) selectedApps - app.packageName else selectedApps + app.packageName
                                        }
                                        .padding(vertical = 6.dp, horizontal = 4.dp)
                                ) {
                                    if (app.icon != null) {
                                        Image(
                                            bitmap = app.icon,
                                            contentDescription = null,
                                            modifier = Modifier.size(32.dp)
                                        )
                                    } else {
                                        Box(modifier = Modifier.size(32.dp))
                                    }
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(horizontal = 10.dp)
                                    ) {
                                        Text(app.label, maxLines = 1)
                                        Text(
                                            app.packageName,
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                    androidx.compose.material3.Checkbox(
                                        checked = isChecked,
                                        onCheckedChange = { checked ->
                                            selectedApps = if (checked) selectedApps + app.packageName else selectedApps - app.packageName
                                        }
                                    )
                                }
                            }
                        }
                    }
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
    Setting(context, Settings.PREF_ENABLE_SPLIT_KEYBOARD, R.string.enable_split_keyboard) {
        var show by remember { mutableStateOf(false) }
        val prefAndName = listOfNotNull(
            Settings.PREF_ENABLE_SPLIT_KEYBOARD to stringResource(R.string.button_default),
            Settings.PREF_ENABLE_SPLIT_KEYBOARD_LANDSCAPE to stringResource(R.string.landscape),
            if (!FoldableUtils.isFoldable) null else
                Settings.PREF_ENABLE_SPLIT_KEYBOARD_FOLDED to stringResource(R.string.folded),
            if (!FoldableUtils.isFoldable) null else
                Settings.PREF_ENABLE_SPLIT_KEYBOARD_FOLDED_LANDSCAPE to stringResource(R.string.folded) + " / " + stringResource(R.string.landscape)
        )
        Preference(
            name = stringResource(R.string.enable_split_keyboard),
            onClick = { show = true },
            description = prefAndName.filter { LocalContext.current.prefs().getBoolean(it.first, Defaults.PREF_ENABLE_SPLIT_KEYBOARD) }
                .joinToString(", ") { it.second }.takeIf { it.isNotEmpty() }
        )
        if (show) {
            ThreeButtonAlertDialog(
                onDismissRequest = { show = false },
                onConfirmed = {},
                confirmButtonText = null,
                cancelButtonText = stringResource(R.string.dialog_close),
                content = {
                    Column {
                        prefAndName.forEach {
                            SwitchPreference(name = it.second, key = it.first, default = Defaults.PREF_ENABLE_SPLIT_KEYBOARD)
                        }
                    }
                }
            )
        }
    },
    Setting(context, Settings.PREF_SPLIT_SPACER_SCALE_PREFIX, R.string.split_spacer_scale) { setting ->
        KeyboardScalePreference(
            name = setting.title,
            baseKey = setting.key,
            dimensions = listOf(stringResource(R.string.landscape), stringResource(R.string.folded)),
            defaults = Defaults.PREF_SPLIT_SPACER_SCALE,
            range = 0.5f..2f,
            description = { "${(100 * it).toInt()}%" }
        ) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, Settings.PREF_KEY_GAP_SCALE_PREFIX, R.string.prefs_key_gap_scale) { setting ->
        KeyboardScalePreference(
            name = setting.title,
            baseKey = setting.key,
            dimensions = listOf(stringResource(R.string.landscape), stringResource(R.string.folded)),
            defaults = Defaults.PREF_KEY_GAP_SCALE,
            range = 0.5f..2.5f,
            description = { "${(100 * it).toInt()}%" }
        ) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, Settings.PREF_KEYBOARD_HEIGHT_SCALE_PREFIX, R.string.prefs_keyboard_height_scale) { setting ->
        KeyboardScalePreference(
            name = setting.title,
            baseKey = setting.key,
            dimensions = listOf(stringResource(R.string.landscape), stringResource(R.string.folded)),
            defaults = Defaults.PREF_KEYBOARD_HEIGHT_SCALE,
            range = 0.3f..1.5f,
            description = { "${(100 * it).toInt()}%" }
        ) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, Settings.PREF_BOTTOM_ROW_SCALE_PREFIX, R.string.prefs_bottom_row_scale) { setting ->
        KeyboardScalePreference(
            name = setting.title,
            baseKey = setting.key,
            dimensions = listOf(stringResource(R.string.landscape), stringResource(R.string.folded)),
            defaults = Defaults.PREF_BOTTOM_ROW_SCALE,
            range = 0.5f..2f,
            description = { "${(100 * it).toInt()}%" }
        ) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, Settings.PREF_BOTTOM_PADDING_SCALE_PREFIX, R.string.prefs_bottom_padding_scale) { setting ->
        KeyboardScalePreference(
            name = setting.title,
            baseKey = setting.key,
            dimensions = listOf(stringResource(R.string.landscape), stringResource(R.string.folded)),
            defaults = Defaults.PREF_BOTTOM_PADDING_SCALE,
            range = -1f..5f,
            description = { "${(100 * it).toInt()}%" }
        ) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, Settings.PREF_SIDE_PADDING_SCALE_PREFIX, R.string.prefs_side_padding_scale) { setting ->
        KeyboardScalePreference(
            name = setting.title,
            baseKey = setting.key,
            dimensions = listOf(stringResource(R.string.landscape), stringResource(R.string.split), stringResource(R.string.folded)),
            defaults = Defaults.PREF_SIDE_PADDING_SCALE,
            range = 0f..3f,
            description = { "${(100 * it).toInt()}%" }
        ) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, Settings.PREF_SPACE_BAR_TEXT, R.string.prefs_space_bar_text) {
        TextInputPreference(it, Defaults.PREF_SPACE_BAR_TEXT)
    },
    Setting(context, SettingsWithoutKey.CUSTOM_FONT, R.string.custom_font) {
        CustomFontPreference(it, Settings.getCustomFontFile(LocalContext.current), R.string.custom_font)
    },
    Setting(context, Settings.PREF_FONT_SCALE, R.string.prefs_font_scale) { setting ->
        SliderPreference(
            name = setting.title,
            key = setting.key,
            default = Defaults.PREF_FONT_SCALE,
            range = 0.5f..1.5f,
            description = { "${(100 * it).toInt()}%" }
        ) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, Settings.PREF_HINT_FONT_SCALE, R.string.prefs_hint_font_scale) { setting ->
        SliderPreference(
            name = setting.title,
            key = setting.key,
            default = Defaults.PREF_HINT_FONT_SCALE,
            range = 0.5f..1.5f,
            description = { "${(100 * it).toInt()}%" }
        ) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, SettingsWithoutKey.CUSTOM_EMOJI_FONT, R.string.custom_emoji_font) {
        CustomFontPreference(it, Settings.getCustomEmojiFontFile(LocalContext.current), R.string.custom_emoji_font)
    },
    Setting(context, Settings.PREF_EMOJI_FONT_SCALE, R.string.prefs_emoji_font_scale) { setting ->
        SliderPreference(
            name = setting.title,
            key = setting.key,
            default = Defaults.PREF_EMOJI_FONT_SCALE,
            range = 0.5f..1.5f,
            description = { "${(100 * it).toInt()}%" }
        ) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, Settings.PREF_EMOJI_KEY_FIT, R.string.prefs_emoji_key_fit) {
        SwitchPreference(it, Defaults.PREF_EMOJI_KEY_FIT) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, Settings.PREF_FULLSCREEN_CAMERA_CUTOUT, R.string.prefs_fullscreen_camera_cutout, R.string.prefs_fullscreen_camera_cutout_summary) {
        SwitchPreference(it, Defaults.PREF_FULLSCREEN_CAMERA_CUTOUT)
    },
    Setting(context, Settings.PREF_PASTE_ANIMATION, R.string.prefs_paste_animation, R.string.prefs_paste_animation_summary) {
        SwitchPreference(it, Defaults.PREF_PASTE_ANIMATION)
    },
    Setting(context, Settings.PREF_SWITCH_KEYBOARD_ANIMATION, R.string.prefs_switch_keyboard_animation) {
        val items = listOf(
            stringResource(R.string.switch_keyboard_anim_none) to Settings.SWITCH_KEYBOARD_ANIM_NONE,
            stringResource(R.string.switch_keyboard_anim_morphing) to Settings.SWITCH_KEYBOARD_ANIM_MORPHING,
            stringResource(R.string.switch_keyboard_anim_staggered_zoom) to Settings.SWITCH_KEYBOARD_ANIM_STAGGERED_ZOOM,
            stringResource(R.string.switch_keyboard_anim_faster_signature) to Settings.SWITCH_KEYBOARD_ANIM_FASTER_SIGNATURE,
        )
        ListPreference(it, items, Defaults.PREF_SWITCH_KEYBOARD_ANIMATION)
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
internal fun LiveKeyboardPreview(prefVersion: Int) {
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
    val frameW = kbWidth + padSidePx * 2
    val frameH = kbHeight + padTopPx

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
            val scale = minOf(
                (boxWPx - sideMarginPx * 2f) / frameW.coerceAtLeast(1),
                (boxHPx - topMarginPx) / frameH.coerceAtLeast(1)
            ).coerceAtMost(1f)

            val scaledW = frameW * scale
            val scaledH = frameH * scale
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

            // 1. Wallpaper luar tetap tajam
            Image(
                painter = painterResource(id = R.drawable.preview_wallpaper),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )

            val isNightPreview = ResourceUtils.isNight(ctx.resources) &&
                prefs.getBoolean(Settings.PREF_THEME_DAY_NIGHT, Defaults.PREF_THEME_DAY_NIGHT)
            val wallpaperLiquidGlass = prefs.getBoolean(Settings.PREF_WALLPAPER_LIQUID_GLASS, Defaults.PREF_WALLPAPER_LIQUID_GLASS)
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

            // 2. Background keyboard (gambar kustom jika terpasang, atau preview_wallpaper) ter-clip di dalam squircle
            if (customBgBitmap != null) {
                Image(
                    bitmap = customBgBitmap.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(keyboardClipShape)
                        .then(if (wallpaperLiquidGlass) Modifier else blurModifier)
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurPercent > 0) {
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

            // 3. Clone MainKeyboardView + SquircleFrameDrawable asli (reaktif penuh setiap opsi berubah)
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    object : FrameLayout(context) {
                        override fun dispatchTouchEvent(ev: MotionEvent?): Boolean = false
                    }.apply {
                        clipChildren = false
                        clipToPadding = false
                    }
                },
                update = { host ->
                    // Wajib dibaca di dalam update agar Compose selalu memicu re-render saat pref berubah
                    @Suppress("UNUSED_VARIABLE")
                    val triggerVersion = prefVersion

                    val currentTheme = KeyboardTheme.getKeyboardTheme(ctx)
                    val ctxTheme = ContextThemeWrapper(ctx, currentTheme.mStyleId)
                    val curSv = Settings.getValues()
                    Settings.getInstance().loadSettings(ctxTheme, curSv.mLocale, curSv.mInputAttributes)
                    val sv = Settings.getValues()
                    val dm = ctxTheme.resources.displayMetrics

                    // Bersihkan cache layout & ikon agar perubahan warna, style, dan border langsung diterapkan
                    KeyboardLayoutSet.onKeyboardThemeChanged()
                    KeyboardIconsSet.instance.loadIcons(ctxTheme)

                    val highlightSizePx = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_DIP, sv.mGlassHighlightSize.toFloat(), dm)
                    val highlightBlurPx = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_DIP, sv.mGlassHighlightBlur.toFloat(), dm)
                    val cornerRadiusPx = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_DIP, sv.mGlassCornerRadius, dm)
                    val fillAlpha = if (customBgBitmap != null && wallpaperLiquidGlass) 0 else (sv.mGlassFillOpacity * 255f / 100f).toInt()
                    val highlightAlpha = (sv.mGlassHighlightOpacity * 255f / 100f).toInt()
                    val fillColor = android.graphics.Color.argb(
                        fillAlpha,
                        android.graphics.Color.red(sv.mGlassFillColor),
                        android.graphics.Color.green(sv.mGlassFillColor),
                        android.graphics.Color.blue(sv.mGlassFillColor)
                    )
                    val highlightColor = android.graphics.Color.argb(
                        highlightAlpha,
                        android.graphics.Color.red(sv.mGlassHighlightColor),
                        android.graphics.Color.green(sv.mGlassHighlightColor),
                        android.graphics.Color.blue(sv.mGlassHighlightColor)
                    )

                    host.removeAllViews()
                    val frame = FrameLayout(ctxTheme).apply {
                        setPadding(padSidePx, padTopPx, padSidePx, 0)
                        val fakeDepthBlurPx = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_DIP, sv.mGlassFakeDepthBlur.toFloat(), dm)
                        val fakeDepthGapPx = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_DIP, sv.mGlassFakeDepthGap.toFloat(), dm)
                        background = SquircleFrameDrawable(
                            fillColor, highlightColor, highlightSizePx, highlightBlurPx,
                            sv.mGlassHighlightBlendMode, cornerRadiusPx, isFloating,
                            SquircleKeyDrawable.DEFAULT_SMOOTHING,
                            sv.mGlassFakeDepth, sv.mGlassFakeDepthOpacity, fakeDepthBlurPx, fakeDepthGapPx,
                            sv.mGlassHighlightGradientY, sv.mGlassHighlightGradientScale
                        )
                        outlineProvider = object : ViewOutlineProvider() {
                            private val p = android.graphics.Path()
                            override fun getOutline(view: View, outline: Outline) {
                                SquircleKeyDrawable.buildSquirclePath(
                                    p, 0f, 0f, view.width.toFloat(), view.height.toFloat(),
                                    cornerRadiusPx, SquircleKeyDrawable.DEFAULT_SMOOTHING, isFloating
                                )
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                    outline.setPath(p)
                                } else {
                                    @Suppress("DEPRECATION")
                                    outline.setConvexPath(p)
                                }
                            }
                        }
                        clipToOutline = cornerRadiusPx > 0f
                        pivotX = 0f
                        pivotY = 0f
                        scaleX = scale
                        scaleY = scale
                        translationX = frameLeft
                        translationY = frameTop
                    }

                    val kv = MainKeyboardView(ctxTheme, null).apply {
                        setHardwareAcceleratedDrawingEnabled(true)
                    }
                    if (customBgBitmap != null && wallpaperLiquidGlass) {
                        val backdrop = helium314.keyboard.latin.common.WallpaperGlassBackdrop(customBgBitmap, frameW, frameH)
                        kv.setWallpaperGlassBackdrop(backdrop, frame, padSidePx.toFloat(), padTopPx.toFloat())
                    }
                    runCatching {
                        val subtype = SubtypeSettings.getEnabledSubtypes(true).firstOrNull()
                            ?: SubtypeUtilsAdditional.createDefaultSubtype(sv.mLocale)
                        val richSubtype = RichInputMethodSubtype.get(subtype)
                        val layoutSet = KeyboardLayoutSet.Builder(ctxTheme, EditorInfo(), sv)
                            .setKeyboardGeometry(kbWidth, kbHeight)
                            .setSubtype(richSubtype)
                            .build()
                        val keyboard = layoutSet.getKeyboard(KeyboardElement.ALPHABET)
                        kv.setKeyboard(keyboard)
                        val langFormat = LanguageOnSpacebarUtils.getLanguageOnSpacebarFormatType(keyboard.mId.subtype)
                        val multiIme = runCatching {
                            RichInputMethodManager.getInstance().hasMultipleEnabledIMEsOrSubtypes(true)
                        }.getOrDefault(false)
                        kv.startDisplayLanguageOnSpacebar(false, langFormat, multiIme)
                        kv.invalidateAllKeys()
                    }

                    frame.addView(kv, FrameLayout.LayoutParams(kbWidth, kbHeight))
                    host.addView(frame, FrameLayout.LayoutParams(frameW, frameH))
                    host.requestLayout()
                    host.invalidate()
                }
            )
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
