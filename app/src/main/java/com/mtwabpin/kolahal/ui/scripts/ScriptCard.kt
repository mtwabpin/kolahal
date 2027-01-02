// REVIEWED: no
package com.mtwabpin.kolahal.ui.scripts

import android.text.format.DateUtils
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.TimeFormats
import com.mtwabpin.kolahal.data.shortTime
import com.mtwabpin.kolahal.script.PluginFolders
import com.mtwabpin.kolahal.script.ScriptAccess
import com.mtwabpin.kolahal.script.ScriptWorker
import com.mtwabpin.kolahal.ui.DownloadBar
import com.mtwabpin.kolahal.ui.LabeledIconButton
import com.mtwabpin.kolahal.ui.editor.EditorLogic
import com.mtwabpin.kolahal.ui.home.scriptColor
import com.mtwabpin.kolahal.ui.largeText
import com.mtwabpin.kolahal.ui.relative
import com.mtwabpin.kolahal.ui.rememberDownload
import com.mtwabpin.kolahal.ui.theme.WordsOn
import com.mtwabpin.kolahal.ui.theme.rememberWordsOn
import com.mtwabpin.kolahal.ui.turned
import com.mtwabpin.kolahal.ui.wordsAtEnd
import com.mtwabpin.kolahal.ui.theme.EDGE_CONTRAST
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.ui.theme.WORDS_CONTRAST
import com.mtwabpin.kolahal.ui.theme.contrastRatio
import com.mtwabpin.kolahal.ui.theme.legibleOn
import java.time.ZoneId

/*
 * Card measures. Everything lines up on three edges:
 * - the gutter: the first 24 dp. The status dot and the icons of the detail lines are centered in it.
 * - the content edge, right after the gutter: the title, the summary and every line's text start here.
 * - the right edge: the switch, the lines and the buttons end here.
 */
private val CARD_SIDE = 12.dp
private val GUTTER = 24.dp
private val LINE_ICON = 14.dp

/**
 * The card for one script. The card uses the theme color when the script is on, and is faded when
 * it is off.
 * - Compact: a dot (on, failed, off), the title, the file name and where it came from (shared, a
 *   source you added, or yours), Run for a command, the details arrow, the switch, and one line
 *   about how it runs and how its last run went. A script with the internet together with private
 *   data has a mark after where it came from ([PRIVATE_ONLINE_MARK]).
 * - A pill beside that line offers what needs doing: "New version · Update", "Edited · Reset" or
 *   "Add key".
 * - Expanded: see [ScriptDetails]. Then a line of its own tells each problem with its button, so
 *   the summary leaves the problem out and the pill is hidden.
 * - [ttyOnly]: it draws a full screen and home is in the gui style, which doesn't offer screens. The
 *   card is faded as an off script's, says "TTY style only", and has no Run; its switch can't be
 *   changed there. The script keeps its switch for the tty style, and its sheet still opens.
 * - With large text ([largeText]) the title and the summary take the card's width and more lines, and Run, the
 *   arrow, the switch and the pills go under them.
 */
@Composable
internal fun ScriptCard(
    info: ScriptInfo,
    line: String?,
    /** Declared secrets with no value yet. */
    missingKeys: List<String>,
    /** When the next run it set for itself is, in milliseconds. Null for none. */
    planned: Long?,
    /** The plugins' folders for their files, by id ([readFolders]). Null until they are read. */
    folders: Map<Long, PluginFolder>?,
    expanded: Boolean,
    /** How a copy from Get plugins compares with its source. Null for a script the user wrote. */
    copy: ScriptCopy?,
    /** It is being updated: its Update is off until that is done. */
    updating: Boolean,
    ttyOnly: Boolean,
    onExpand: () -> Unit,
    onClick: () -> Unit,
    onEnabled: (Boolean) -> Unit,
    onRun: () -> Unit,
    onAccess: (String, Boolean) -> Unit,
    onNotify: (Boolean) -> Unit,
    onCompare: () -> Unit,
    /** Update or Reset, from the pill or the details. */
    onRestore: () -> Unit,
    /** Add the value of the named secret. */
    onAddKey: (String) -> Unit,
    onPickFolder: () -> Unit,
) {
    val s = info.script
    val colors = MaterialTheme.colorScheme
    val failed = s.failed()
    // Whether the card looks like a script that is on.
    val live = s.enabled && !ttyOnly
    val card = if (live) colors.primaryContainer else colors.surfaceContainerLow
    val words = rememberWordsOn(card)
    val large = largeText()
    // Each part starts with a capital: "Command · Daily 00:05 · Never run".
    val summary = buildAnnotatedString {
        fun part(text: String, color: Color? = null) {
            if (length > 0) append(" · ")
            val t = text.replaceFirstChar { it.uppercase() }
            if (color == null) append(t) else withStyle(SpanStyle(color = color)) { append(t) }
        }
        // Leave out events that are switched off, because they don't run the script.
        scheduleParts(
            s,
            info.isCommand,
            info.events.filter { info.grants.allows(it) },
            manual = planned == null).forEach { part(it) }
        if (ttyOnly) part(TTY_ONLY)
        // Open, the card has a line for a failure and a missing key: say them only there.
        if (!(failed && expanded)) {
            part(s.lastRun?.let { (if (failed) "Failed " else "Ran ") + relative(it, short = true) }
                ?: "Never run", if (failed) words.error else null)
        }
        if (missingKeys.isNotEmpty() && !expanded) part(
            "Needs " + missingKeys.joinToString(", "),
            words.error
        )
    }
    // What needs doing, one tap away. A key comes first: without it, the script can't work.
    // Open, the lines below have the buttons, so there is no pill.
    val pills = if (expanded) emptyList() else listOfNotNull(
        if (missingKeys.isNotEmpty()) Pill(null, "Add key", R.drawable.ic_key) {
            onAddKey(
                missingKeys.first()
            )
        } else null,
        copy?.takeIf { it.canRestore }?.let { c ->
            if (c.state == CopyState.NEW_VERSION) Pill(
                "New version".takeUnless { updating },
                if (updating) "Updating" else "Update",
                R.drawable.ic_arrow_up,
                enabled = !updating,
                onRestore
            )
            else Pill("Edited", "Reset", R.drawable.ic_refresh, enabled = !updating, onClick = onRestore)
        },
    )
    // Show on or off at a glance: an on script's card uses the theme color, an off script's card fades into the page.
    // The colors change over the theme's effects motion as the switch slides, and the details arrow turns.
    val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Color>()
    // The card's color and the arrow are read in the surface and while drawing, so their frames don't run the card again.
    val container = animateColorAsState(card, effects, label = "card")
    val dot by animateColorAsState(
        if (!live) colors.outlineVariant else legibleOn(card, if (failed) colors.error else colors.primary, EDGE_CONTRAST),
        effects,
        label = "dot",
    )
    val titleColor by animateColorAsState(if (live) words.title else words.grey, effects, label = "title")
    val fileColor by animateColorAsState(if (live) legibleOn(card, scriptColor(s.name), WORDS_CONTRAST) else words.grey, effects, label = "file")
    val controls = @Composable {
        if (info.isCommand && live) TextButton(
            shapes = ButtonDefaults.shapes(),
            onClick = onRun,
            colors = ButtonDefaults.textButtonColors(contentColor = words.accent),
        ) { Text("Run") }
        LabeledIconButton(
            R.drawable.ic_expand_more,
            if (expanded) "Hide details" else "Show details",
            onClick = onExpand,
            iconModifier = Modifier.turned(expanded),
        )
        // Named after the plugin, as a feed's switch is: a screen reader reads it apart from the card's text.
        Switch(
            checked = s.enabled,
            onCheckedChange = onEnabled,
            modifier = Modifier.semantics { contentDescription = info.title ?: s.name },
            enabled = !ttyOnly,
        )
    }
    CardSurface(
        onClick = onClick,
        color = container,
        contentColor = words.title,
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .testTag("script-card"),
    ) {
        Column(Modifier.padding(start = CARD_SIDE, end = CARD_SIDE, top = 8.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(GUTTER), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(dot)
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        info.title ?: s.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = titleColor,
                        maxLines = if (large) 3 else 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    // The file, and where it came from. A long name is
                    // cut, so where it came from and the mark stay in view.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${s.name}.${s.lang.ext}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = fileColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        val from = if (copy == null) "Yours" else copy.addedSource ?: "Shared"
                        Text(
                            " · $from",
                            style = MaterialTheme.typography.labelSmall,
                            color = words.grey,
                            maxLines = 1
                        )
                        // The internet together with private data, so such scripts are found without
                        // opening each one. Its details and its sheet say which items.
                        if (info.privateOnline.isNotEmpty()) Icon(
                            painterResource(R.drawable.ic_privacy_tip),
                            PRIVATE_ONLINE_MARK,
                            Modifier
                                .padding(start = 6.dp)
                                .size(LINE_ICON)
                                .testTag("private-online-mark"),
                            tint = legibleOn(card, Term.palette.warn, EDGE_CONTRAST),
                        )
                    }
                }
                if (!large) controls()
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = GUTTER)
            ) {
                Text(
                    summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = words.grey,
                    maxLines = if (large) 6 else if (expanded) 3 else 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (!large) pills.firstOrNull()?.let { CardPill(it, card) }
            }
            // A second pill gets a line of its own, so the summary keeps its room.
            for (pill in if (large) pills else pills.drop(1)) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.End
                ) { CardPill(pill, card) }
            }
            if (large) Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) { controls() }
            // Its data may still come after it has the new code.
            rememberDownload(copy?.shared?.key)?.let {
                DownloadBar(it, Modifier.padding(start = GUTTER, top = 8.dp, end = 4.dp), words = words.grey, accent = words.accent)
            }
            if (expanded) ScriptDetails(
                info,
                words,
                line,
                missingKeys,
                planned,
                folders,
                copy,
                updating,
                onAccess,
                onNotify,
                onCompare,
                onRestore,
                onAddKey,
                onPickFolder
            )
        }
    }
}

/** A card's surface in [color], read here: as the color changes, the surface takes it and the card's content isn't run again. */
@Composable
private fun CardSurface(onClick: () -> Unit, color: State<Color>, contentColor: Color, modifier: Modifier, content: @Composable () -> Unit) {
    Surface(onClick = onClick, shape = MaterialTheme.shapes.large, color = color.value, contentColor = contentColor, modifier = modifier, content = content)
}

/** What a card says of a script with a screen of its own while home is in the gui style. */
internal const val TTY_ONLY = "TTY style only"

/** What a screen reader says of the mark on a card whose script has the internet together with private data. */
internal const val PRIVATE_ONLINE_MARK = "Can read private data and use the internet"

/** A pill on a card: what it says ([label], muted, may be null) and what a tap does ([action], with [icon]), unless it isn't [enabled]. */
private class Pill(val label: String?, val action: String, val icon: Int, val enabled: Boolean = true, val onClick: () -> Unit)

/**
 * The colors of a pill on a card: its [ground], its [words] and icon, and its [edge].
 * The theme's muted and accent colors are made for the page, and are lost on the tinted card of a plugin that is on.
 */
internal data class PillColors(val ground: Color, val words: Color, val edge: Color)

/**
 * The colors of an access pill on a card of the color [card], so that both states read on both cards in every theme
 * ([legibleOn]): the words on their ground, and the pill on the card by its ground or its edge.
 * - [on]: filled with the accent, which moves away from its words where they are too near: the words stay light on dark or
 *   dark on light, as on the theme's other filled buttons. It has an edge only where the ground is too near the card's color.
 * - Off: outlined and muted.
 */
internal fun accessPillColors(colors: ColorScheme, card: Color, on: Boolean): PillColors = if (on) {
    val ground = legibleOn(colors.onPrimary, colors.primary, WORDS_CONTRAST)
    PillColors(
        ground = ground,
        words = colors.onPrimary,
        edge = if (contrastRatio(ground, card) >= EDGE_CONTRAST) Color.Transparent else legibleOn(card, ground, EDGE_CONTRAST),
    )
} else PillColors(
    ground = Color.Transparent,
    words = legibleOn(card, colors.outline, WORDS_CONTRAST),
    edge = legibleOn(card, colors.outline, EDGE_CONTRAST),
)

/**
 * A [Pill]: an extra small outlined button, with its label and action split by a thin line, readable on
 * the [card]'s color ([legibleOn]). The whole pill is one button. Its 48 dp touch area sets the height of the line it sits in.
 */
@Composable
private fun CardPill(pill: Pill, card: Color) {
    val colors = MaterialTheme.colorScheme
    val size = ButtonDefaults.ExtraSmallContainerHeight
    val text = ButtonDefaults.textStyleFor(size)
    OutlinedButton(
        onClick = pill.onClick,
        enabled = pill.enabled,
        shapes = ButtonDefaults.shapesFor(size),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = legibleOn(card, colors.primary, WORDS_CONTRAST)),
        border = BorderStroke(1.dp, legibleOn(card, colors.outline, EDGE_CONTRAST)),
        contentPadding = ButtonDefaults.contentPaddingFor(size, hasStartIcon = true),
        modifier = Modifier
            .padding(start = 8.dp)
            .heightIn(min = size)
            .testTag("script-pill"),
    ) {
        pill.label?.let {
            // Two lines with large text, rather than taking the action's room.
            Text(it, style = text, color = legibleOn(card, colors.onSurfaceVariant, WORDS_CONTRAST), maxLines = 2, modifier = Modifier.weight(1f, fill = false))
            Box(
                Modifier
                    .padding(horizontal = 8.dp)
                    .width(1.dp)
                    .height(16.dp)
                    .background(legibleOn(card, colors.outline, EDGE_CONTRAST))
            )
        }
        Icon(painterResource(pill.icon), null, Modifier.size(ButtonDefaults.iconSizeFor(size)))
        Spacer(Modifier.width(ButtonDefaults.iconSpacingFor(size)))
        Text(pill.action, style = text, maxLines = 1)
    }
}

/**
 * The details of an open card, from top to bottom:
 * - the status line and the description;
 * - a line for each problem, with its button: the last run failed, a key is not set, the folder of
 *   its files can't be opened, the copy was edited, or its source has a newer version;
 * - lines with an icon in the gutter: when it runs (clock, with the event pills), its usage
 *   (terminal, commands only) and what it may use (shield, as pills). A tap on a pill switches it.
 * - the line about the internet together with private data, when it has both ([ScriptAccess.warning]).
 * Secrets that are set don't show: the sheet has them.
 */
@Composable
private fun ScriptDetails(
    info: ScriptInfo,
    /** The colors of words on the card. */
    words: WordsOn,
    line: String?,
    missingKeys: List<String>,
    planned: Long?,
    folders: Map<Long, PluginFolder>?,
    copy: ScriptCopy?,
    updating: Boolean,
    onAccess: (String, Boolean) -> Unit,
    onNotify: (Boolean) -> Unit,
    onCompare: () -> Unit,
    onRestore: () -> Unit,
    onAddKey: (String) -> Unit,
    onPickFolder: () -> Unit,
) {
    val s = info.script
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val grants = info.grants
    val card = words.ground
    val warn = legibleOn(card, Term.palette.warn, EDGE_CONTRAST)
    Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        line?.let {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = colors.surfaceContainerHighest,
                modifier = Modifier.padding(start = GUTTER)
            ) {
                Text(
                    it,
                    style = type.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
        info.desc?.let {
            Text(
                it,
                style = type.bodyMedium,
                modifier = Modifier.padding(start = GUTTER)
            )
        }

        // Problems first: they say what is wrong and offer the fix.
        // The last run's failure, said once: "Failed 10:42 · HTTP 401: invalid key".
        if (s.failed()) {
            val result = EditorLogic.runResult(
                s.lastStatus,
                ScriptWorker.TIMEOUT_MS / 1000,
                tapHint = false
            ).text.removePrefix("Error: ")
            val text = buildAnnotatedString {
                append("Failed ${s.lastRun?.let { runTime(it) }.orEmpty()}".trimEnd())
                append(" · ")
                withStyle(SpanStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp)) {
                    append(
                        result
                    )
                }
            }
            ProblemLine(R.drawable.ic_error, words.error, text, words, textColor = words.error)
        }
        for (key in missingKeys) {
            ProblemLine(
                R.drawable.ic_key,
                words.error,
                AnnotatedString("$key is not set"),
                words,
                textColor = words.error
            ) {
                TextAction("Add key", words) { onAddKey(key) }
            }
        }
        // The folder of its files was deleted, or Kolahal may not open it any more.
        val folder = folders?.get(s.id)
        if (folder != null && folder.name == null && grants.allows(PluginFolders.USES)) {
            ProblemLine(R.drawable.ic_folder, words.error, AnnotatedString(FOLDER_LOST), words, textColor = words.error) {
                TextAction(PICK_FOLDER, words, onClick = onPickFolder)
            }
        }
        if (copy != null && copy.differs) {
            if (copy.state == CopyState.NEW_VERSION) {
                ProblemLine(
                    R.drawable.ic_arrow_up, warn,
                    AnnotatedString("Newer shared version"),
                    words,
                    hint = "Updating replaces your edits".takeIf { copy.edited },
                ) {
                    if (copy.edited) TextAction("Compare", words, onClick = onCompare)
                    TextAction(if (updating) "Updating" else "Update", words, enabled = !updating, onClick = onRestore)
                }
            } else {
                ProblemLine(R.drawable.ic_edit, warn, AnnotatedString("Edited by you"), words) {
                    TextAction("Compare", words, onClick = onCompare)
                    if (copy.canRestore) TextAction("Reset to shared version", words, enabled = !updating, onClick = onRestore)
                }
            }
        }

        // When it runs. An event script has its event pills here, and the run info under them.
        val (events, access) = info.accessItems.partition { it in info.events }
        val timed = scheduleParts(
            s,
            isCommand = false,
            events = emptyList(),
            manual = events.isEmpty() && !info.isCommand && planned == null
        )
        val next = nextRun(s, planned)?.let { (at, exact) ->
            val config = Config.get(LocalContext.current)
            val now = System.currentTimeMillis()
            // A day or more ahead, the clock alone would read as today's.
            val time = if (at - now < DateUtils.DAY_IN_MILLIS) config.shortTime(at)
            else TimeFormats.whenLabel(at, now, ZoneId.systemDefault(), config[Keys.CLOCK_24H])
            if (exact) "Next $time" else "Next about $time"
        }
        // A failed run is said in its own line above.
        val last = if (s.failed()) null else s.lastRun?.let { "Ran " + relative(it, short = true) }
            ?: "Never run"
        val runs = (timed + listOfNotNull(next, last)).joinToString(" · ")
        if (events.isNotEmpty()) {
            IconLine(R.drawable.ic_schedule, PILL_HEIGHT, words.grey) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Pills {
                        for (item in events) {
                            val allowed = grants.allows(item)
                            AccessPill(
                                item.replaceFirstChar { it.uppercase() },
                                allowed,
                                card,
                                PILL_ICONS[item]
                            ) { onAccess(item, !allowed) }
                        }
                    }
                    if (runs.isNotEmpty()) Text(
                        runs,
                        style = type.bodySmall,
                        color = words.grey
                    )
                }
            }
        } else if (runs.isNotEmpty()) {
            IconLine(R.drawable.ic_schedule, type.bodyMedium.lineHeightDp(), words.grey) {
                Text(runs, style = type.bodyMedium)
            }
        }

        // How to call a command. It breaks only after "|", so each choice stays whole.
        info.usage?.let { usage ->
            val mono = type.bodySmall.copy(fontFamily = FontFamily.Monospace, lineHeight = 18.sp)
            IconLine(R.drawable.ic_terminal, mono.lineHeightDp(), words.grey) {
                FlowRow {
                    val parts = usage.split("|")
                    parts.forEachIndexed { i, part ->
                        Text(
                            if (i < parts.lastIndex) "$part|" else part,
                            style = mono
                        )
                    }
                }
            }
        }

        // Everything the script may do, as in its sheet: what it declares with @uses, with the internet first,
        // and pinning and notifications when its code has them.
        if (access.isNotEmpty() || info.notifies) IconLine(R.drawable.ic_shield, PILL_HEIGHT, words.grey) {
            Pills {
                // Notifications come after internet and pinning, as in the sheet.
                val (base, declared) = access.partition { it == ScriptAccess.INTERNET || it == ScriptAccess.HEADER }
                for (item in base + listOfNotNull("notify".takeIf { info.notifies }) + declared) {
                    if (item == "notify") {
                        AccessPill(
                            "Notifies",
                            s.notify,
                            card,
                            R.drawable.ic_notifications
                        ) { onNotify(!s.notify) }
                        continue
                    }
                    val name = (USES_SHORT[item]
                        ?: if (item == ScriptAccess.HEADER) "pinned" else ScriptAccess.label(item)
                            .lowercase()).replaceFirstChar { it.uppercase() }
                    val allowed = accessOn(item, grants, s.id, folders)
                    AccessPill(
                        if (item in grants.undecided) "$name · not allowed yet" else name,
                        allowed,
                        card,
                        PILL_ICONS[item]
                    ) { onAccess(item, !allowed) }
                }
            }
        }
        // The hosts its requests go to, under the pill that switches the internet off.
        if (ScriptAccess.INTERNET in access) {
            val hosts = ScriptAccess.internetHosts(s.code)
            Text(hosts, style = type.bodySmall, color = words.grey)
        }
        // The internet together with private data, under the pills that switch either side off.
        ScriptAccess.warning(info.privateOnline)?.let { text ->
            Box(Modifier.testTag(PRIVATE_ONLINE_TAG)) {
                ProblemLine(R.drawable.ic_privacy_tip, warn, AnnotatedString(text), words)
            }
        }
    }
}

/** When a run was: "10:42" today, else how long ago ("3 days ago"). */
@Composable
private fun runTime(at: Long): String =
    if (DateUtils.isToday(at)) Config.get(LocalContext.current).shortTime(at) else relative(
        at,
        short = true
    )

/**
 * The line height of a text style, in dp, as a text draws it at the phone's font size: it keeps its share of the letters'
 * size. Android makes large sizes grow less than small ones, so the height by itself, larger than the letters, came out
 * shorter than the line.
 */
@Composable
internal fun TextStyle.lineHeightDp(): Dp = with(LocalDensity.current) {
    if (fontSize.isSp && lineHeight.isSp) fontSize.toDp() * (lineHeight.value / fontSize.value) else lineHeight.toDp()
}

/** How tall a pill looks at the usual text size. Its touch area is taller (48 dp) and spills over the space around it. */
private val PILL_HEIGHT = 32.dp

/**
 * A line of the details with an [icon] in the gutter. The icon is centered on the first
 * [anchor] dp of the line: the first line of text, or the first row of pills.
 */
@Composable
private fun IconLine(
    icon: Int,
    anchor: Dp,
    tint: Color,
    content: @Composable () -> Unit
) {
    Row {
        Box(
            Modifier
                .width(GUTTER)
                .height(anchor), contentAlignment = Alignment.Center
        ) {
            Icon(painterResource(icon), null, Modifier.size(LINE_ICON), tint = tint)
        }
        Box(Modifier.weight(1f)) { content() }
    }
}

/**
 * A problem, or a copy that differs from its source: an [icon] in [iconColor], the [text] (with a
 * smaller [hint] under it), and extra small text buttons at the right end ([TextAction]), or under it with large text.
 */
@Composable
private fun ProblemLine(
    icon: Int,
    iconColor: Color,
    text: AnnotatedString,
    on: WordsOn,
    textColor: Color = Color.Unspecified,
    hint: String? = null,
    buttons: @Composable () -> Unit = {},
) {
    val type = MaterialTheme.typography
    val large = largeText()
    // The last button's words end where the card's switches do.
    val end = Modifier.wordsAtEnd(ButtonDefaults.ExtraSmallContainerHeight)
    IconLine(icon, type.bodyMedium.lineHeightDp(), tint = iconColor) {
        val words = @Composable { modifier: Modifier ->
            Column(modifier) {
                Text(text, style = type.bodyMedium, color = textColor)
                hint?.let {
                    Text(
                        it,
                        style = type.bodySmall,
                        color = on.grey
                    )
                }
            }
        }
        if (large) Column {
            words(Modifier)
            FlowRow(Modifier.fillMaxWidth().then(end), horizontalArrangement = Arrangement.End) { buttons() }
        } else Row {
            words(Modifier.weight(1f))
            // Each button has its own padding: that is the room between them.
            Row(Modifier.padding(start = 4.dp).then(end)) { buttons() }
        }
    }
}

/**
 * An extra small text button, in the theme color as it reads on the card ([on]). It takes the height of the line of text beside
 * it, so a problem's line is no taller than its text: its 32 dp and its 48 dp touch area spill over
 * the space around it. With large text it is under the text, and as tall as its words need.
 */
@Composable
private fun TextAction(label: String, on: WordsOn, enabled: Boolean = true, onClick: () -> Unit) {
    val size = ButtonDefaults.ExtraSmallContainerHeight
    val line = MaterialTheme.typography.bodyMedium.lineHeightDp()
    val large = largeText()
    val besideText = if (large) Modifier else Modifier.layout { measurable, constraints ->
        val p = measurable.measure(constraints.copy(minHeight = 0))
        val h = minOf(p.height, line.roundToPx())
        layout(p.width, h) { p.place(0, (h - p.height) / 2) }
    }
    TextButton(
        onClick = onClick,
        enabled = enabled,
        shapes = ButtonDefaults.shapesFor(size),
        colors = ButtonDefaults.textButtonColors(contentColor = on.accent),
        contentPadding = ButtonDefaults.contentPaddingFor(size),
        modifier = besideText.heightIn(min = size),
    ) {
        Text(label, style = ButtonDefaults.textStyleFor(size), maxLines = if (large) 2 else 1)
    }
}

/** A row of pills: they wrap to more rows when there are many. */
@Composable
private fun Pills(content: @Composable FlowRowScope.() -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        content = content
    )
}

/**
 * A button that brings the shared version of a [copy].
 * - Edited, nothing newer: Reset to shared version.
 * - A newer version: Update to its version.
 * The icon uses the error color when the copy is edited, because the edits are lost. Then it asks first.
 * While it is [updating] it says so, and is off.
 */
@Composable
internal fun CopyButton(copy: ScriptCopy, updating: Boolean = false, onClick: () -> Unit) {
    val label = when {
        updating -> "Updating"
        copy.state == CopyState.EDITED -> "Reset to shared version"
        else -> copy.shared?.version?.takeIf { it.isNotBlank() }?.let { "Update to $it" }
            ?: "Update"
    }
    OutlinedAction(
        label,
        R.drawable.ic_refresh,
        iconTint = if (copy.edited) MaterialTheme.colorScheme.error else null,
        enabled = !updating,
        onClick = onClick
    )
}

/** The Compare button. It shows a copy next to the shared version. */
@Composable
internal fun CompareButton(onClick: () -> Unit) =
    OutlinedAction("Compare", R.drawable.ic_visibility, onClick = onClick)

/**
 * The button for Compare and Reset, of the usual button height. It is outlined, in the theme's text and outline
 * colors, so it looks right both on an on script's tinted card and on the page, in every theme.
 * [iconTint] applies only to the icon.
 */
@Composable
private fun OutlinedAction(label: String, icon: Int, iconTint: Color? = null, enabled: Boolean = true, onClick: () -> Unit) {
    val height = ButtonDefaults.MinHeight
    val colors = MaterialTheme.colorScheme
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shapes = ButtonDefaults.shapesFor(height),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
        border = BorderStroke(1.dp, colors.outline),
        contentPadding = ButtonDefaults.contentPaddingFor(height),
        modifier = Modifier.heightIn(min = height),
    ) {
        Icon(
            painterResource(icon),
            null,
            Modifier.size(ButtonDefaults.iconSizeFor(height)),
            tint = if (enabled) iconTint ?: colors.onSurface else LocalContentColor.current
        )
        Spacer(Modifier.width(ButtonDefaults.iconSpacingFor(height)))
        Text(label, style = ButtonDefaults.textStyleFor(height))
    }
}

/**
 * One thing a script may do. Its color shows on or off: filled with the theme color when on, outlined
 * and muted when off, and readable on the [card]'s color in both ([accessPillColors]). A tap switches it. It takes the space of its visible 32 dp; its 48 dp touch area spills
 * over the space around it, so rows of pills sit close.
 */
@Composable
private fun AccessPill(label: String, on: Boolean, card: Color, icon: Int?, onToggle: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val colors = remember(scheme, card, on) { accessPillColors(scheme, card, on) }
    val large = largeText()
    val close = if (large) Modifier else Modifier.layout { measurable, constraints ->
        val p = measurable.measure(constraints.copy(minHeight = 0))
        val h = minOf(p.height, PILL_HEIGHT.roundToPx())
        layout(p.width, h) { p.place(0, (h - p.height) / 2) }
    }
    FilterChip(
        selected = on,
        onClick = onToggle,
        shapes = FilterChipDefaults.shapes(),
        // One line: a long label is cut, so a pill never grows to two lines and breaks the row. Large text needs the second.
        label = { Text(label, maxLines = if (large) 2 else 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = icon?.let {
            {
                Icon(
                    painterResource(it),
                    null,
                    Modifier.size(FilterChipDefaults.IconSize)
                )
            }
        },
        colors = FilterChipDefaults.filterChipColors(
            labelColor = colors.words,
            iconColor = colors.words,
            selectedContainerColor = colors.ground,
            selectedLabelColor = colors.words,
            selectedLeadingIconColor = colors.words,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = on,
            borderColor = colors.edge,
            selectedBorderColor = colors.edge,
            selectedBorderWidth = 1.dp,
        ),
        modifier = close.semantics { stateDescription = if (on) "on" else "off" },
    )
}

/** An icon for every access and event pill, so the pills look alike. ScriptUsesTest checks that each `@uses` item has one, EventTableTest each event. */
internal val PILL_ICONS = mapOf(
    ScriptAccess.INTERNET to R.drawable.ic_public,
    "clipboard" to R.drawable.ic_clipboard,
    "dnd" to R.drawable.ic_do_not_disturb,
    "headset" to R.drawable.ic_headset,
    ScriptAccess.HEADER to R.drawable.ic_home,
    "notifications" to R.drawable.ic_notifications,
    "apps" to R.drawable.ic_apps,
    "commands" to R.drawable.ic_stat_terminal,
    "work" to R.drawable.ic_work,
    "unlock" to R.drawable.ic_lock_open,
    "charger" to R.drawable.ic_battery,
    "unplug" to R.drawable.ic_battery,
    "wifi" to R.drawable.ic_wifi,
    "offline" to R.drawable.ic_cloud_off,
    "vpn" to R.drawable.ic_key,
    "notification" to R.drawable.ic_notifications,
    "boot" to R.drawable.ic_restart,
    "battery" to R.drawable.ic_battery,
    "screen-off" to R.drawable.ic_power,
    "do-not-disturb" to R.drawable.ic_do_not_disturb,
    "ringer" to R.drawable.ic_volume,
    "power-saver" to R.drawable.ic_battery,
    "airplane" to R.drawable.ic_cloud_off,
    "theme" to R.drawable.ic_palette,
    "alarm" to R.drawable.ic_alarm,
    "todo" to R.drawable.ic_check,
    "reminder" to R.drawable.ic_alarm,
    "todos" to R.drawable.ic_check,
    "notes" to R.drawable.ic_edit,
    "reminders" to R.drawable.ic_alarm,
    "calendar" to R.drawable.ic_calendar,
    "feeds" to R.drawable.ic_rss,
    "usage" to R.drawable.ic_schedule,
    "tty" to R.drawable.ic_terminal,
    "effects" to R.drawable.ic_palette,
    "termux" to R.drawable.ic_code,
    "backup" to R.drawable.ic_download,
    "schedule" to R.drawable.ic_timer,
    "files" to R.drawable.ic_folder,
    "wallpaper" to R.drawable.ic_wallpaper,
    "add" to R.drawable.ic_add,
)
