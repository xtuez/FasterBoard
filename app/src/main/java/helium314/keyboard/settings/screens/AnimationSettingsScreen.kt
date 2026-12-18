package helium314.keyboard.settings.screens

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.Setting
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.preferences.SwitchPreference
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.latin.utils.BackButton

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnimationSettingsScreen(onClickBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = context.prefs()
    val b = (context.getActivity() as? SettingsActivity)?.prefChanged?.collectAsState()
    val prefVersion = b?.value ?: 0
    var previewAnimEvent by remember { mutableStateOf<PreviewAnimationEvent?>(null) }

    val triggerAnim = { type: PreviewAnimType ->
        previewAnimEvent = PreviewAnimationEvent(type)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.animation_settings)) },
                navigationIcon = {
                    BackButton(onClick = onClickBack)
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
        ) {
            LiveKeyboardPreview(prefVersion = prefVersion, animationEvent = previewAnimEvent)

            // 1. Paste animation
            Setting(context, Settings.PREF_PASTE_ANIMATION, R.string.prefs_paste_animation, R.string.prefs_paste_animation_summary) {
                SwitchPreference(it, Defaults.PREF_PASTE_ANIMATION) {
                    if (prefs.getBoolean(Settings.PREF_PASTE_ANIMATION, Defaults.PREF_PASTE_ANIMATION)) {
                        triggerAnim(PreviewAnimType.PASTE_PARTICLES)
                    }
                }
            }.Preference()

            // 2. Keyboard animation in
            CategoryHeader(stringResource(R.string.prefs_keyboard_animation_in))
            val currentAnimIn = prefs.getString(Settings.PREF_KEYBOARD_ANIMATION_IN, Defaults.PREF_KEYBOARD_ANIMATION_IN)
            AnimRadioOption(
                title = stringResource(R.string.keyboard_anim_in_none),
                selected = currentAnimIn == Settings.KEYBOARD_ANIM_IN_NONE,
                onClick = {
                    prefs.edit { putString(Settings.PREF_KEYBOARD_ANIMATION_IN, Settings.KEYBOARD_ANIM_IN_NONE) }
                    triggerAnim(PreviewAnimType.ENTRANCE_NONE)
                }
            )
            AnimRadioOption(
                title = stringResource(R.string.keyboard_anim_in_staggered),
                selected = currentAnimIn == Settings.KEYBOARD_ANIM_IN_STAGGERED,
                onClick = {
                    prefs.edit { putString(Settings.PREF_KEYBOARD_ANIMATION_IN, Settings.KEYBOARD_ANIM_IN_STAGGERED) }
                    triggerAnim(PreviewAnimType.ENTRANCE_STAGGERED)
                }
            )
            AnimRadioOption(
                title = stringResource(R.string.keyboard_anim_in_flyme_alive),
                selected = currentAnimIn == Settings.KEYBOARD_ANIM_IN_FLYME_ALIVE,
                onClick = {
                    prefs.edit { putString(Settings.PREF_KEYBOARD_ANIMATION_IN, Settings.KEYBOARD_ANIM_IN_FLYME_ALIVE) }
                    triggerAnim(PreviewAnimType.ENTRANCE_FLYME_ALIVE)
                }
            )

            // 3. Switch keyboard animation
            CategoryHeader(stringResource(R.string.prefs_switch_keyboard_animation))
            val currentSwitchAnim = prefs.getString(Settings.PREF_SWITCH_KEYBOARD_ANIMATION, Defaults.PREF_SWITCH_KEYBOARD_ANIMATION)
            AnimRadioOption(
                title = stringResource(R.string.switch_keyboard_anim_none),
                selected = currentSwitchAnim == Settings.SWITCH_KEYBOARD_ANIM_NONE,
                onClick = {
                    prefs.edit { putString(Settings.PREF_SWITCH_KEYBOARD_ANIMATION, Settings.SWITCH_KEYBOARD_ANIM_NONE) }
                    triggerAnim(PreviewAnimType.SWITCH_NONE)
                }
            )
            AnimRadioOption(
                title = stringResource(R.string.switch_keyboard_anim_morphing),
                selected = currentSwitchAnim == Settings.SWITCH_KEYBOARD_ANIM_MORPHING,
                onClick = {
                    prefs.edit { putString(Settings.PREF_SWITCH_KEYBOARD_ANIMATION, Settings.SWITCH_KEYBOARD_ANIM_MORPHING) }
                    triggerAnim(PreviewAnimType.SWITCH_MORPHING)
                }
            )
            AnimRadioOption(
                title = stringResource(R.string.switch_keyboard_anim_staggered_zoom),
                selected = currentSwitchAnim == Settings.SWITCH_KEYBOARD_ANIM_STAGGERED_ZOOM,
                onClick = {
                    prefs.edit { putString(Settings.PREF_SWITCH_KEYBOARD_ANIMATION, Settings.SWITCH_KEYBOARD_ANIM_STAGGERED_ZOOM) }
                    triggerAnim(PreviewAnimType.SWITCH_STAGGERED_ZOOM)
                }
            )
            AnimRadioOption(
                title = stringResource(R.string.switch_keyboard_anim_faster_signature),
                selected = currentSwitchAnim == Settings.SWITCH_KEYBOARD_ANIM_FASTER_SIGNATURE,
                onClick = {
                    prefs.edit { putString(Settings.PREF_SWITCH_KEYBOARD_ANIMATION, Settings.SWITCH_KEYBOARD_ANIM_FASTER_SIGNATURE) }
                    triggerAnim(PreviewAnimType.SWITCH_FASTER_SIGNATURE)
                }
            )
            Spacer(modifier = Modifier.padding(bottom = 16.dp))
        }
    }
}

@Composable
fun CategoryHeader(title: String) {
    Text(
        text = title,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(start = 16.dp, top = 24.dp, bottom = 8.dp)
    )
}

@Composable
fun AnimRadioOption(title: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(start = 16.dp)
        )
    }
}

fun createAnimationSettings(context: Context): List<Setting> = listOf(
    Setting(context, Settings.PREF_PASTE_ANIMATION, R.string.prefs_paste_animation, R.string.prefs_paste_animation_summary) {
        SwitchPreference(it, Defaults.PREF_PASTE_ANIMATION)
    },
    Setting(context, Settings.PREF_KEYBOARD_ANIMATION_IN, R.string.prefs_keyboard_animation_in) {
        // Dummy preference implementation for search results
    },
    Setting(context, Settings.PREF_SWITCH_KEYBOARD_ANIMATION, R.string.prefs_switch_keyboard_animation) {
    }
)
