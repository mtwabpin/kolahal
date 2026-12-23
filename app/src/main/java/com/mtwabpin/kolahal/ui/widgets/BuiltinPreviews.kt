// LAST_UPDATED: [2026-12-24 Thu 11:33]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import android.content.Context
import android.media.session.PlaybackState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.control.NowPlaying
import com.mtwabpin.kolahal.notifications.NotificationActions
import com.mtwabpin.kolahal.productivity.Agenda
import com.mtwabpin.kolahal.productivity.AgendaEvent
import com.mtwabpin.kolahal.productivity.Note
import com.mtwabpin.kolahal.productivity.Reminder
import com.mtwabpin.kolahal.productivity.Todo
import com.mtwabpin.kolahal.status.Status
import com.mtwabpin.kolahal.terminal.AgendaRead
import com.mtwabpin.kolahal.terminal.OwnFeed
import com.mtwabpin.kolahal.terminal.WidgetFeed
import com.mtwabpin.kolahal.widgets.PlacedWidget
import com.mtwabpin.kolahal.widgets.Shortcut
import com.mtwabpin.kolahal.widgets.WidgetLayout
import com.mtwabpin.kolahal.widgets.WidgetParts
import com.mtwabpin.kolahal.widgets.WidgetSize
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSource
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * What the built-in widgets show in Add widget: a sample, the same for everyone. Nothing here is
 * read from the phone: no calendar, todos, notes, reminders, shortcuts, media session or battery,
 * and no permission is asked for. Pure.
 */
internal object BuiltinSamples {
    /** The Battery and network card's sample: 80%, not charging, on Wi-Fi. */
    val battery = Status(batteryPct = 80, charging = false, network = "wifi")

    val todos = listOf(
        Todo(1, "Buy milk", done = false),
        Todo(2, "Call the plumber", done = false),
        Todo(3, "Pay the electricity bill", done = false),
    )

    val shortcuts = listOf(
        Shortcut("Torch", "torch", "torch"),
        Shortcut("Wi-Fi", "wifi", "wifi"),
        Shortcut("Timer", "timer 5m", "timer"),
    )

    /**
     * The built-in widgets' sample data at [now], in milliseconds, in the zone [zone]. The events
     * and reminders start in the hours after [now], so the cards show them as coming.
     * - Now playing plays a track with its bar held still (speed 0), so nothing moves in the list.
     */
    fun feed(now: Long, zone: ZoneId = ZoneId.systemDefault()): OwnFeed {
        val hour = Instant.ofEpochMilli(now).atZone(zone).truncatedTo(ChronoUnit.HOURS)
        fun at(hours: Long) = hour.plusHours(hours).toInstant().toEpochMilli()
        val events = listOf(
            AgendaEvent(1, "Team meeting", at(1), at(2), allDay = false, calendar = 1),
            AgendaEvent(2, "Dentist", at(3), at(4), allDay = false, calendar = 2),
        )
        val song = NowPlaying(
            pkg = "com.example.music",
            app = "Music",
            title = "Morning Light",
            artist = "The Sample Band",
            state = PlaybackState.STATE_PLAYING,
            position = 72_000,
            positionAt = now,
            speed = 0f,
            duration = 215_000,
            idleSince = now,
        )
        return OwnFeed(
            todos = MutableStateFlow(todos),
            notes = MutableStateFlow(
                listOf(
                    Note(1, "Shopping: eggs, bread, coffee", now - 3_600_000),
                    Note(2, "The Wi-Fi password is on the router", now - 86_400_000),
                )
            ),
            reminders = MutableStateFlow(
                listOf(
                    Reminder(1, at(2), "Water the plants"),
                    Reminder(2, at(20), "Take the bins out"),
                )
            ),
            shortcuts = MutableStateFlow(shortcuts),
            playing = MutableStateFlow(song),
            agenda = MutableStateFlow(AgendaRead(allowed = true, events = events, at = now)),
            mediaAllowed = MutableStateFlow(true),
        )
    }

    /**
     * The size, in dp, of the built-in card at [size] on a page [pageDp] wide: as wide and as tall
     * as it is when placed ([WidgetLayout.widthDp], [WidgetSizes.heightDp]).
     */
    fun cardDp(size: WidgetSize, pageDp: Int): Pair<Int, Int> =
        WidgetLayout.widthDp(pageDp, size.span) to
            WidgetSizes.heightDp(size, pageDp)
                .coerceIn(WidgetLayout.minDp(sourced = true), WidgetLayout.MAX_DP)

    /** How much a card [cardW] by [cardH] is made smaller to fit [roomW] by [roomH]: never larger than it is. */
    fun scale(cardW: Float, cardH: Float, roomW: Float, roomH: Float): Float =
        minOf(1f, roomW / cardW, roomH / cardH).coerceAtLeast(0f)
}

/** A permission a built-in widget's card needs before it can show anything of its own. */
internal enum class BuiltinNeed {
    /** READ_CALENDAR: the Agenda card. */
    CALENDAR,

    /** Notification access: the Now playing card reads the media sessions through it. */
    NOTIFICATION_ACCESS,
}

/**
 * Which built-in widgets Add widget previews. A widget whose card needs a permission Kolahal
 * doesn't have shows no preview: its card would only say "Allow …", and the row stays plain.
 * - Agenda needs the calendar; Now playing needs notification access.
 * - Battery, Shortcuts, Todos, Notes and Reminders need none: their cards show without one. A
 *   reminder without exact alarms or notifications still shows on its card.
 * - Only [granted] reads the phone, and it only checks: it never asks for a permission.
 */
internal object BuiltinNeeds {
    /** The permission the built-in widget [id] needs, or null for none. Pure. */
    fun of(id: String): BuiltinNeed? = when (id) {
        WidgetSource.AGENDA -> BuiltinNeed.CALENDAR
        WidgetSource.MEDIA -> BuiltinNeed.NOTIFICATION_ACCESS
        else -> null
    }

    /** Whether the built-in widget [id] shows a preview when Kolahal has the permissions [granted]. Pure. */
    fun previewed(id: String, granted: Set<BuiltinNeed>): Boolean = of(id)?.let { it in granted } ?: true

    /** The permissions of [BuiltinNeed] that Kolahal has now. */
    fun granted(context: Context): Set<BuiltinNeed> = buildSet {
        if (Agenda.hasPermission(context)) add(BuiltinNeed.CALENDAR)
        if (runCatching { NotificationActions.isEnabled(context) }.getOrDefault(false)) {
            add(BuiltinNeed.NOTIFICATION_ACCESS)
        }
    }
}

/** The tag of the preview of the built-in widget [id] in Add widget, for tests. */
internal fun builtinPreviewTag(id: String) = "picker preview ${WidgetSource.builtin(id)}"

/** The room around the card in the preview box. */
internal const val PREVIEW_PAD_DP = 8

/**
 * The built-in widget [id] as it is placed at [size], with sample data ([BuiltinSamples]), made
 * smaller to fit the preview box. It is the real card, drawn as the Widgets screen draws it, and it
 * reads nothing. It takes no touch: an empty layer over it catches each one and keeps nothing, so a
 * tap anywhere on it goes to the row around it. Drawn with no actions, a button, a switch or a
 * slider is off, but an off control still takes the press: without the layer, a tap on one of
 * them would add nothing. A screen reader skips it: the row says what it is.
 */
@Composable
internal fun BuiltinPreview(id: String, size: WidgetSize, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val feed = remember {
        WidgetFeed(MutableStateFlow(emptyMap()), own = BuiltinSamples.feed(System.currentTimeMillis()))
    }
    val pageDp = context.resources.configuration.screenWidthDp - 2 * WidgetLayout.GAP_DP
    val (cardW, cardH) = remember(size, pageDp) { BuiltinSamples.cardDp(size, pageDp) }
    val placed = remember(id, size, cardH) {
        PlacedWidget(
            id = null,
            provider = WidgetSource.builtin(id),
            profileSerial = 0L,
            heightDp = cardH,
            order = 0,
            span = size.span,
            shown = WidgetParts.byDefault(WidgetSource.builtin(id)),
        )
    }
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(120.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .testTag(builtinPreviewTag(id))
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        val scale = BuiltinSamples.scale(
            cardW.toFloat(),
            cardH.toFloat(),
            maxWidth.value - 2 * PREVIEW_PAD_DP,
            maxHeight.value - 2 * PREVIEW_PAD_DP,
        )
        Box(Modifier.size((cardW * scale).dp, (cardH * scale).dp)) {
            Box(
                Modifier
                    // The scale is about the left edge, so the card starts there in either direction.
                    .wrapContentSize(AbsoluteAlignment.TopLeft, unbounded = true)
                    .requiredSize(cardW.dp, cardH.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(0f, 0f)
                    }
            ) {
                // Still, as on the Widgets screen: a shape settles at once.
                CompositionLocalProvider(LocalArranging provides true) {
                    SourceWidget(
                        placed,
                        cardH.dp,
                        actions = null,
                        feed = feed,
                        battery = BuiltinSamples.battery,
                    )
                }
            }
        }
        // Over the card, so its buttons, switches and sliders never get the press.
        Box(Modifier.matchParentSize().pointerInput(Unit) {})
    }
}
