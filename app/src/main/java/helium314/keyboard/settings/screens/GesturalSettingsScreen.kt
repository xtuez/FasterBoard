// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.content.Context
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import helium314.keyboard.keyboard.KeyboardActionListener
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.Theme
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.previewDark
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.Setting
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.initPreview
import helium314.keyboard.settings.preferences.ListPreference
import helium314.keyboard.settings.preferences.InlineSliderPreference
import helium314.keyboard.settings.preferences.SliderPreference
import helium314.keyboard.settings.preferences.SwitchPreference

@Composable
fun GesturalSettingsScreen(
    onClickBack: () -> Unit,
) {
    val prefs = LocalContext.current.prefs()
    val b = (LocalContext.current.getActivity() as? SettingsActivity)?.prefChanged?.collectAsState()
    if ((b?.value ?: 0) < 0)
        Log.v("irrelevant", "stupid way to trigger recomposition on preference change")
    val items = listOf(
        Settings.PREF_GESTURAL_SWIPE_UP_PASTE,
        Settings.PREF_GESTURAL_SWIPE_DOWN_COPY,
        Settings.PREF_GESTURAL_SWIPE_LEFT_SELECT,
        Settings.PREF_GESTURAL_SWIPE_RIGHT_SELECT,
        if (prefs.getBoolean(Settings.PREF_GESTURAL_SWIPE_LEFT_SELECT, Defaults.PREF_GESTURAL_SWIPE_LEFT_SELECT)
            || prefs.getBoolean(Settings.PREF_GESTURAL_SWIPE_RIGHT_SELECT, Defaults.PREF_GESTURAL_SWIPE_RIGHT_SELECT))
            Settings.PREF_GESTURAL_SELECT_SENSITIVITY else null,
        Settings.PREF_SPACE_HORIZONTAL_SWIPE,
        if (Settings.readHorizontalSpaceSwipe(prefs) == KeyboardActionListener.SwipeAction.MOVE_CURSOR)
            Settings.PREF_SPACE_SWIPE_SENSITIVITY else null,
        Settings.PREF_SPACE_VERTICAL_SWIPE,
        if (Settings.readVerticalSpaceSwipe(prefs) == KeyboardActionListener.SwipeAction.NONE)
            Settings.PREF_SPACE_SWIPE_UP_EMOJI else null,
        if (Settings.readHorizontalSpaceSwipe(prefs) == KeyboardActionListener.SwipeAction.SWITCH_LANGUAGE
            || Settings.readVerticalSpaceSwipe(prefs) == KeyboardActionListener.SwipeAction.SWITCH_LANGUAGE)
            Settings.PREF_LANGUAGE_SWIPE_DISTANCE else null,
        if (Settings.readVerticalSpaceSwipe(prefs) == KeyboardActionListener.SwipeAction.TOUCHPAD_MODE)
            Settings.PREF_TOUCHPAD_SENSITIVITY else null,
        if (Settings.readVerticalSpaceSwipe(prefs) == KeyboardActionListener.SwipeAction.TOUCHPAD_MODE)
            Settings.PREF_TOUCHPAD_EDGE_SCROLL else null,
        Settings.PREF_DELETE_SWIPE,
        if (prefs.getInt(Settings.PREF_DELETE_SWIPE, Defaults.PREF_DELETE_SWIPE) > 0)
            Settings.PREF_DELETE_SWIPE_SENSITIVITY else null,
    )
    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.screen_gestural_title),
        settings = items
    )
}

fun createGesturalSettings(context: Context) = listOf(
    Setting(context, Settings.PREF_GESTURAL_SWIPE_UP_PASTE, R.string.gestural_swipe_up_paste, R.string.gestural_swipe_up_paste_summary) {
        SwitchPreference(it, Defaults.PREF_GESTURAL_SWIPE_UP_PASTE)
    },
    Setting(context, Settings.PREF_GESTURAL_SWIPE_DOWN_COPY, R.string.gestural_swipe_down_copy, R.string.gestural_swipe_down_copy_summary) {
        SwitchPreference(it, Defaults.PREF_GESTURAL_SWIPE_DOWN_COPY)
    },
    Setting(context, Settings.PREF_GESTURAL_SWIPE_LEFT_SELECT, R.string.gestural_swipe_left_select, R.string.gestural_swipe_left_select_summary) {
        SwitchPreference(it, Defaults.PREF_GESTURAL_SWIPE_LEFT_SELECT)
    },
    Setting(context, Settings.PREF_GESTURAL_SWIPE_RIGHT_SELECT, R.string.gestural_swipe_right_select, R.string.gestural_swipe_right_select_summary) {
        SwitchPreference(it, Defaults.PREF_GESTURAL_SWIPE_RIGHT_SELECT)
    },
    Setting(context, Settings.PREF_GESTURAL_SELECT_SENSITIVITY, R.string.gestural_select_sensitivity) {
        val relativeLabel = stringResource(R.string.sensitivity_relative)
        InlineSliderPreference(
            name = it.title,
            key = it.key,
            default = Defaults.PREF_GESTURAL_SELECT_SENSITIVITY,
            range = 0f..100f,
            description = { v -> if (v == 0) relativeLabel else "$v%" }
        )
    },
    Setting(context, Settings.PREF_SPACE_HORIZONTAL_SWIPE, R.string.show_horizontal_space_swipe) {
        val items = listOf(
            stringResource(R.string.space_swipe_move_cursor_entry) to KeyboardActionListener.SwipeAction.MOVE_CURSOR.name,
            stringResource(R.string.switch_language) to KeyboardActionListener.SwipeAction.SWITCH_LANGUAGE.name,
            stringResource(R.string.space_swipe_toggle_numpad_entry) to KeyboardActionListener.SwipeAction.TOGGLE_NUMPAD.name,
            stringResource(R.string.space_swipe_toggle_dpad_entry) to KeyboardActionListener.SwipeAction.TOGGLE_DPAD.name,
            stringResource(R.string.action_none) to KeyboardActionListener.SwipeAction.NONE.name,
        )
        ListPreference(it, items, Defaults.PREF_SPACE_HORIZONTAL_SWIPE)
    },
    Setting(context, Settings.PREF_SPACE_SWIPE_SENSITIVITY, R.string.space_swipe_sensitivity) {
        val relativeLabel = stringResource(R.string.sensitivity_relative)
        InlineSliderPreference(
            name = it.title,
            key = it.key,
            default = Defaults.PREF_SPACE_SWIPE_SENSITIVITY,
            range = 0f..100f,
            description = { v -> if (v == 0) relativeLabel else "$v%" }
        )
    },
    Setting(context, Settings.PREF_SPACE_VERTICAL_SWIPE, R.string.show_vertical_space_swipe) {
        val items = listOf(
            stringResource(R.string.space_swipe_move_cursor_entry) to KeyboardActionListener.SwipeAction.MOVE_CURSOR.name,
            stringResource(R.string.switch_language) to KeyboardActionListener.SwipeAction.SWITCH_LANGUAGE.name,
            stringResource(R.string.space_swipe_toggle_numpad_entry) to KeyboardActionListener.SwipeAction.TOGGLE_NUMPAD.name,
            stringResource(R.string.space_swipe_toggle_dpad_entry) to KeyboardActionListener.SwipeAction.TOGGLE_DPAD.name,
            stringResource(R.string.space_swipe_hide_keyboard_entry) to KeyboardActionListener.SwipeAction.HIDE_KEYBOARD.name,
            stringResource(R.string.space_swipe_touchpad_mode_entry) to KeyboardActionListener.SwipeAction.TOUCHPAD_MODE.name,
            stringResource(R.string.action_none) to KeyboardActionListener.SwipeAction.NONE.name,
        )
        ListPreference(it, items, Defaults.PREF_SPACE_VERTICAL_SWIPE)
    },
    Setting(context, Settings.PREF_SPACE_SWIPE_UP_EMOJI, R.string.space_swipe_up_emoji) {
        SwitchPreference(it, Defaults.PREF_SPACE_SWIPE_UP_EMOJI)
    },
    Setting(context, Settings.PREF_LANGUAGE_SWIPE_DISTANCE, R.string.prefs_language_swipe_distance) { setting ->
        SliderPreference(
            name = setting.title,
            key = setting.key,
            default = Defaults.PREF_LANGUAGE_SWIPE_DISTANCE,
            range = 2f..18f,
            description = { it.toString() }
        )
    },
    Setting(context, Settings.PREF_TOUCHPAD_SENSITIVITY, R.string.touchpad_sensitivity) {
        SliderPreference(
            name = it.title,
            key = it.key,
            default = Defaults.PREF_TOUCHPAD_SENSITIVITY,
            range = 0f..100f,
            description = { value -> value.toString() }
        )
    },
    Setting(context, Settings.PREF_TOUCHPAD_EDGE_SCROLL, R.string.touchpad_edge_scroll, R.string.touchpad_edge_scroll_description) {
        SwitchPreference(it, Defaults.PREF_TOUCHPAD_EDGE_SCROLL)
    },
    Setting(context, Settings.PREF_DELETE_SWIPE, R.string.delete_swipe) {
        val items = listOf(
            stringResource(R.string.auto_correction_threshold_mode_off) to 0,
            stringResource(R.string.delete_swipe_letters) to 1,
            stringResource(R.string.delete_swipe_words) to 2
        )
        ListPreference(it, items, Defaults.PREF_DELETE_SWIPE, description = stringResource(R.string.delete_swipe_summary))
    },
    Setting(context, Settings.PREF_DELETE_SWIPE_SENSITIVITY, R.string.delete_swipe_sensitivity) {
        val relativeLabel = stringResource(R.string.sensitivity_relative)
        InlineSliderPreference(
            name = it.title,
            key = it.key,
            default = Defaults.PREF_DELETE_SWIPE_SENSITIVITY,
            range = 0f..100f,
            description = { v -> if (v == 0) relativeLabel else "$v%" }
        )
    },
)

@Preview
@Composable
private fun Preview() {
    initPreview(LocalContext.current)
    Theme(previewDark) {
        Surface {
            GesturalSettingsScreen { }
        }
    }
}
