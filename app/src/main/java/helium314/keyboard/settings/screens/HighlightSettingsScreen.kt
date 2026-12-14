// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.edit
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.Setting
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.dialogs.ColorPickerDialog
import helium314.keyboard.settings.preferences.ListPreference
import helium314.keyboard.settings.preferences.Preference
import helium314.keyboard.settings.preferences.SliderPreference

@Composable
fun HighlightSettingsScreen(
    onClickBack: () -> Unit,
) {
    val b = (LocalContext.current.getActivity() as? SettingsActivity)?.prefChanged?.collectAsState()
    if ((b?.value ?: 0) < 0)
        Log.v("irrelevant", "stupid way to trigger recomposition on preference change")

    val items = listOf(
        Settings.PREF_GLASS_HIGHLIGHT_COLOR,
        Settings.PREF_GLASS_HIGHLIGHT_OPACITY,
        Settings.PREF_GLASS_HIGHLIGHT_BLEND_MODE,
        Settings.PREF_GLASS_HIGHLIGHT_SIZE,
        Settings.PREF_GLASS_HIGHLIGHT_BLUR,
    )
    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.glass_highlight_settings),
        settings = items,
        stickyHeader = { LiveKeyboardPreview(prefVersion = b?.value ?: 0) }
    )
}

fun createHighlightSettings(context: Context) = listOf(
    Setting(context, Settings.PREF_GLASS_HIGHLIGHT_COLOR, R.string.glass_highlight_color) { setting ->
        val prefs = LocalContext.current.prefs()
        var showDialog by remember { mutableStateOf(false) }
        Preference(
            name = setting.title,
            onClick = { showDialog = true }
        )
        if (showDialog) {
            ColorPickerDialog(
                onDismissRequest = { showDialog = false },
                initialColor = prefs.getInt(setting.key, Defaults.PREF_GLASS_HIGHLIGHT_COLOR),
                title = setting.title,
                showDefault = true,
                onDefault = {
                    prefs.edit { putInt(setting.key, Defaults.PREF_GLASS_HIGHLIGHT_COLOR) }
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
    Setting(context, Settings.PREF_GLASS_HIGHLIGHT_OPACITY, R.string.glass_highlight_opacity) { setting ->
        SliderPreference(
            name = setting.title,
            key = setting.key,
            default = Defaults.PREF_GLASS_HIGHLIGHT_OPACITY,
            range = 0f..100f,
            stepSize = 5,
            description = { "${it.toInt()}%" }
        ) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, Settings.PREF_GLASS_HIGHLIGHT_BLEND_MODE, R.string.glass_highlight_blend_mode) { setting ->
        val items = listOf(
            stringResource(R.string.glass_blend_normal) to "normal",
            stringResource(R.string.glass_blend_add) to "add",
            stringResource(R.string.glass_blend_screen) to "screen",
            stringResource(R.string.glass_blend_overlay) to "overlay",
            stringResource(R.string.glass_blend_soft_light) to "soft_light",
        )
        ListPreference(
            setting = setting,
            items = items,
            default = Defaults.PREF_GLASS_HIGHLIGHT_BLEND_MODE
        ) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, Settings.PREF_GLASS_HIGHLIGHT_SIZE, R.string.glass_highlight_size) { setting ->
        SliderPreference(
            name = setting.title,
            key = setting.key,
            default = Defaults.PREF_GLASS_HIGHLIGHT_SIZE,
            range = 0f..24f,
            stepSize = 1,
            description = { "${it}dp" }
        ) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, Settings.PREF_GLASS_HIGHLIGHT_BLUR, R.string.glass_highlight_blur) { setting ->
        SliderPreference(
            name = setting.title,
            key = setting.key,
            default = Defaults.PREF_GLASS_HIGHLIGHT_BLUR,
            range = 0f..24f,
            stepSize = 1,
            description = { "${it}dp" }
        ) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    }
)
