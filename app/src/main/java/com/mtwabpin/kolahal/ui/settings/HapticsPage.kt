// LAST_UPDATED: [2026-12-10 Thu 00:38]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.ui.ConnectedChoices
import com.mtwabpin.kolahal.ui.GroupHeader
import com.mtwabpin.kolahal.ui.IconLabel
import com.mtwabpin.kolahal.ui.theme.segColors
import com.mtwabpin.kolahal.ui.theme.segShapes

// Settings → Lab → Haptics test ([com.mtwabpin.kolahal.data.Lab.Feature.HAPTICS]). What it shows is in [HapticsLab].

/** The page id (in [com.mtwabpin.kolahal.terminal.TerminalViewModel.settingsCategory]) of the haptics test. */
internal const val HAPTICS_PAGE = "lab-haptics"

/** The haptics test's taps and marks, by row name. Kept while Settings is open, nowhere else. */
@Stable
internal class HapticsTestState {
    /** What `performHapticFeedback` returned at each row's last tap. */
    val returned = mutableStateMapOf<String, Boolean>()

    /** What the user marked on each row. */
    val marks = mutableStateMapOf<String, HapticsLab.Mark>()

    /** The report Copy report puts on the clipboard, with what the phone says it [support]s. */
    fun report(support: List<HapticsLab.Section>): String = HapticsLab.report(
        "${Build.MANUFACTURER} ${Build.MODEL}",
        Build.VERSION.RELEASE,
        Build.VERSION.SDK_INT,
        VERSION_TEXT,
        support,
        returned.toMap(),
        marks.toMap(),
    )
}

/**
 * What this phone says it supports. None of these needs a permission: the vibrator's answers come from the
 * vibrator service as they are, and the touch feedback setting is one that any app may read.
 */
@Suppress("DEPRECATION")
internal fun readHapticSupport(context: Context): List<HapticsLab.Section> {
    val sdk = Build.VERSION.SDK_INT
    val vibrator: Vibrator? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        else context.getSystemService(Vibrator::class.java)
    }.getOrNull()
    val touch = runCatching {
        Settings.System.getInt(context.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED)
    }.getOrNull()
    return listOf(
        HapticsLab.vibrator(vibrator?.hasVibrator() == true, vibrator?.hasAmplitudeControl() == true, touch),
        HapticsLab.effects(sdk) { ids ->
            if (vibrator != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                runCatching { vibrator.areEffectsSupported(*ids) }.getOrDefault(IntArray(0))
            } else IntArray(0)
        },
        HapticsLab.primitives(sdk) { ids ->
            if (vibrator != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                runCatching { vibrator.arePrimitivesSupported(*ids) }.getOrDefault(BooleanArray(0))
            } else BooleanArray(0)
        },
    )
}

/**
 * The haptics test page: what the phone says it [support]s, then a row for each kind of touch feedback, those
 * Kolahal uses first. A tap on a row plays it as Kolahal does (`View.performHapticFeedback`) and shows what the
 * call returned; under it, Felt, Faint and Nothing mark what the user felt ([state]).
 */
internal fun LazyListScope.hapticsPage(state: HapticsTestState, support: List<HapticsLab.Section>) {
    item(key = "haptics:about") {
        Text(
            "Tap a row to play that kind of vibration, then mark what you felt. Copy report puts the answers on the clipboard.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        )
    }
    for (section in support) {
        item(key = "h:haptics:${section.title}") { GroupHeader(section.title) }
        item(key = "haptics:${section.title}") { AnswerGroup(section) }
    }
    kinds("Used by Kolahal", HapticsLab.USED, state)
    kinds("Other kinds", HapticsLab.OTHERS, state)
}

private fun LazyListScope.kinds(title: String, kinds: List<HapticsLab.Kind>, state: HapticsTestState) {
    item(key = "h:haptics:$title") { GroupHeader(title) }
    kinds.forEachIndexed { i, kind ->
        item(key = "haptics:${kind.name}") { KindRow(kind, i, kinds.size, state) }
    }
}

/** A section of what the phone says, a row per answer. */
@Composable
private fun AnswerGroup(section: HapticsLab.Section) {
    Column(verticalArrangement = Arrangement.spacedBy(androidx.compose.material3.ListItemDefaults.SegmentedGap)) {
        section.answers.forEachIndexed { i, a ->
            SegmentedListItem(
                shapes = segShapes(i, section.answers.size),
                colors = segColors(),
                trailingContent = { Text(a.value) },
            ) { Text(a.name) }
        }
    }
}

@Composable
private fun KindRow(kind: HapticsLab.Kind, index: Int, count: Int, state: HapticsTestState) {
    val view = LocalView.current
    SegmentedListItem(
        onClick = { state.returned[kind.name] = view.performHapticFeedback(kind.constant) },
        shapes = segShapes(index, count),
        colors = segColors(),
        supportingContent = {
            Column {
                kind.use?.let { Text(it) }
                Text(HapticsLab.since(kind, Build.VERSION.SDK_INT))
                HapticsLab.result(state.returned[kind.name])?.let {
                    Text(it, color = MaterialTheme.colorScheme.primary)
                }
                Spacer(Modifier.height(8.dp))
                ConnectedChoices(
                    choices = HapticsLab.Mark.entries.map { it.name },
                    selected = state.marks[kind.name]?.name ?: "",
                    tagPrefix = "haptics ${kind.name} ",
                    label = { HapticsLab.Mark.valueOf(it).label },
                ) { state.marks[kind.name] = HapticsLab.Mark.valueOf(it) }
            }
        },
    ) { Text(kind.name) }
}

/** The haptics test's foot: Copy report, in thumb reach. [say] confirms the copy where Android doesn't. */
@Composable
internal fun HapticsCopyBar(report: () -> String, say: (String) -> Unit) {
    val context = LocalContext.current
    Box(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(16.dp),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Button(
            shapes = ButtonDefaults.shapes(),
            onClick = {
                context.getSystemService(ClipboardManager::class.java)
                    ?.setPrimaryClip(ClipData.newPlainText("Haptics test", report()))
                // Android 13 and later show their own "copied" confirmation.
                if (Build.VERSION.SDK_INT < 33) say("Copied")
            },
        ) { IconLabel(R.drawable.ic_content_copy, "Copy report") }
    }
}
