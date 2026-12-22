// LAST_UPDATED: [2026-12-22 Tue 21:48]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.productivity.Todo
import com.mtwabpin.kolahal.productivity.TodoDue
import com.mtwabpin.kolahal.ui.home.rememberToday
import com.mtwabpin.kolahal.widgets.TodoCardTag
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap

/** The Todos card's Next look of [t], as a card draws it in place of its list ([WidgetCard]'s `body`). */
internal fun nextTodosBody(t: OwnDesigns.NextTodos): OwnBody = { box, onTap ->
    // Its rows have the Todos card's dots, wherever it is drawn ([DoneMark.DOT]).
    CompositionLocalProvider(LocalDoneMark provides DoneMark.DOT) { NextTodosBody(t, box, onTap) }
}

/**
 * The Todos card in the Next look ([com.mtwabpin.kolahal.widgets.WidgetLook.NEXT]): it does the job,
 * the next todo first, large, with a check to tap. A tap on the check marks it done and the one
 * after it comes up; a tap on its words opens its page in the Todo window ([OwnDesigns.openTap]); the check's shape changes and settles ([rememberSettle]). Undo opens the one
 * ticked last again, until the page is turned away.
 * - 2×2: a ring of the ticked ones with "3/7", "Todos" and "4 left" beside it, then "Next" and the
 *   todo in two lines with its check, then Undo and "+3 more".
 * - 4×2 and taller: the 4×1 row on top, its line without the count, then the todos after the two it
 *   names as rows with dots, as many as fit, then "+3 more". No todo is there twice.
 * - Two cells wide and tall ([NextLong]): the 2×2's ring and next todo, then the other todos as rows.
 * - One cell wide and tall ([NextNarrow]): the ring, the next todo and its check, one under the other.
 * - 4×1: the check, the todo with "then Renew the passport · +2" under it, and the ring.
 * - 2×1: the check, and the todo in two lines with "+3 more" under it. No ring: no room.
 * - 1×1: the ring with "3/7" alone.
 * "+3 more", the line under a 4×1's todo and a 1×1's ring open the whole list ([opensList]).
 */
@Composable
private fun NextTodosBody(t: OwnDesigns.NextTodos, box: WidgetSizes.Box, onTap: ((WidgetTap) -> Unit)?) {
    val role = cardRoleColor()
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .padding(ownRoom(box))
    ) {
        // Copied first: a Row or Column inside can't read them.
        val width = maxWidth
        val height = maxHeight
        when {
            box == WidgetSizes.Box.LARGE && NarrowCard.isNarrow(width, height) -> NextNarrow(t, role, width, height, onTap)
            box == WidgetSizes.Box.LARGE && listForm(width, height, page = false) == ListForm.TALL -> NextLong(t, role, width, onTap)
            box == WidgetSizes.Box.LARGE && width < 300.dp -> NextSquare(t, role, onTap)
            box == WidgetSizes.Box.LARGE -> NextTall(t, role, onTap)
            box == WidgetSizes.Box.WIDE -> NextRow(t, role, min(height, 56.dp), ring = true, onTap)
            width >= 150.dp -> NextRow(t, role, min(height, 48.dp), ring = false, onTap)
            else -> Box(
                Modifier
                    .fillMaxSize()
                    .opensList(),
                contentAlignment = Alignment.Center
            ) { RingCount(t, role, min(width, height)) }
        }
    }
}

/** The top of a 2×2 and of a tall card as wide: the ring, and beside it the card's title over "4 left". */
@Composable
private fun NextHead(t: OwnDesigns.NextTodos, role: Color) {
    val type = MaterialTheme.typography
    Row(verticalAlignment = Alignment.CenterVertically) {
        RingCount(t, role, 48.dp)
        Column(
            Modifier
                .padding(start = 12.dp)
                .weight(1f)
        ) {
            Text(
                TodoCardTag.title(t.tag),
                style = type.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                OwnDesigns.leftWords(t),
                style = type.bodyMedium,
                color = lookColors().muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** The 2×2: the ring and the count at the top, the next todo under them with its check at the end. */
@Composable
private fun NextSquare(t: OwnDesigns.NextTodos, role: Color, onTap: ((WidgetTap) -> Unit)?) {
    val type = MaterialTheme.typography
    val muted = lookColors().muted
    val next = t.next
    Column(Modifier.fillMaxSize()) {
        NextHead(t, role)
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalAlignment = Alignment.Bottom
        ) {
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.Bottom
            ) {
                if (next != null) {
                    Text("Next", style = type.labelMedium, color = muted, maxLines = 1)
                    NextChange(next, Modifier.weight(1f, fill = false).then(nextPress(next, onTap))) { shown ->
                        Text(
                            cardText(shown?.text.orEmpty()),
                            style = type.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    Text(
                        "Nothing open",
                        style = type.titleMedium,
                        color = muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
                NextFoot(t.undo, more = t.left - 1, role, onTap, Modifier.padding(top = 4.dp))
            }
            if (next != null) CheckShape(
                next,
                t.done,
                role,
                52.dp,
                onTap,
                Modifier.padding(start = 8.dp)
            )
        }
    }
}

/**
 * A 4×2 or taller card: the 4×1's row at the top ([NextRow]), whose line names the todo after the next
 * one without a count, then the todos after those two as rows with dots ([OwnDesigns.NextTodos.follow]),
 * as many as fit in the room under the top row as it is drawn, then "+3 more" for the ones left out.
 * No todo is on the card twice, and Undo is on the top row's line.
 */
@Composable
private fun NextTall(t: OwnDesigns.NextTodos, role: Color, onTap: ((WidgetTap) -> Unit)?) {
    Column(Modifier.fillMaxSize()) {
        NextRow(t, role, 56.dp, ring = true, onTap, lines = 2, rest = false)
        Spacer(Modifier.height(8.dp))
        // The room that is left under the top row, whether its todo takes one line or two.
        FollowRows(t.follow, role, onTap, Modifier.weight(1f)) { shown -> OwnDesigns.followMore(t, shown) }
    }
}

/**
 * The todos under the next one in a tall card: [rows] as rows with dots, as many as fit in the room,
 * then "+3 more" for the ones left out, which [moreOf] counts for the rows shown. In a [tall] card two
 * cells wide a row high enough has two lines: its title's, or its title and its due day under it.
 */
@Composable
private fun FollowRows(
    rows: List<Todo>,
    role: Color,
    onTap: ((WidgetTap) -> Unit)?,
    modifier: Modifier,
    tall: Boolean = false,
    moreOf: (shown: Int) -> Int,
) {
    val lineDp = linesDp(MaterialTheme.typography.bodyMedium)
    val twoDp = linesDp(MaterialTheme.typography.bodyMedium, MaterialTheme.typography.bodyMedium) + 2
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val room = maxHeight.value.toInt()
        val shown = OwnDesigns.followShown(rows.size, room, lineDp)
        val more = moreOf(shown)
        val rowDp = OwnDesigns.followHeightDp(shown, room, lineDp, more > 0)
        Column(verticalArrangement = Arrangement.spacedBy(ROW_GAP_DP.dp)) {
            rows.take(shown).forEachIndexed { i, todo ->
                key(todo.id) {
                    MovingRow() { FollowRow(todo, rowDp.dp, segmentShape(i, shown), role, onTap, twoLines = tall && rowDp >= twoDp) }
                }
            }
            NextFoot(null, more, role, onTap, Modifier.moving().height(OwnDesigns.FOOT_DP.dp))
        }
    }
}

/**
 * A tall card two cells wide: the 2×2's ring and count at the top, the next todo under them with its
 * check at the end, then every other todo as a row with a dot ([FollowRows]), as many as fit.
 */
@Composable
private fun NextLong(t: OwnDesigns.NextTodos, role: Color, width: Dp, onTap: ((WidgetTap) -> Unit)?) {
    val next = t.next
    Column(Modifier.fillMaxSize()) {
        NextHead(t, role)
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                NextWords(next, 3, MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), width - 60.dp, onTap)
                NextFoot(t.undo, more = 0, role, onTap, Modifier.padding(top = 4.dp))
            }
            if (next != null) CheckShape(next, t.done, role, 52.dp, onTap, Modifier.padding(start = 8.dp))
        }
        Spacer(Modifier.height(12.dp))
        val rows = remember(t) { OwnDesigns.afterNext(t) }
        FollowRows(rows, role, onTap, Modifier.weight(1f), tall = true) { shown -> OwnDesigns.afterNextMore(t, shown) }
    }
}

/**
 * A tall card one cell wide ([NarrowCard]), one thing under the other: the ring where there is height
 * for it, how many are left, the next todo on up to four lines, its check, then Undo and "+3 more".
 */
@Composable
private fun NextNarrow(t: OwnDesigns.NextTodos, role: Color, width: Dp, height: Dp, onTap: ((WidgetTap) -> Unit)?) {
    val type = MaterialTheme.typography
    val next = t.next
    Column(Modifier.fillMaxSize()) {
        if (height >= NARROW_RING_FROM) {
            RingCount(t, role, min(width, 56.dp))
            Text(
                OwnDesigns.leftWords(t),
                style = type.bodyMedium,
                color = lookColors().muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
            )
        }
        Column(Modifier.weight(1f, fill = false)) {
            NextWords(next, 4, type.titleMediumEmphasized, width, onTap)
        }
        if (next != null) CheckShape(next, t.done, role, 52.dp, onTap, Modifier.padding(top = 8.dp))
        Row { FadingUndo(nextUndo(t.undo, onTap), role, modifier = Modifier.padding(top = 4.dp)) }
        NextFoot(null, more = t.left - 1, role, onTap, Modifier.padding(top = 4.dp))
    }
}

/** From this height a narrow card has its ring over the next todo ([NextNarrow]). */
private val NARROW_RING_FROM = 240.dp

/** "Next" over the [next] todo's words in [style], on up to [lines] of [width]; "Nothing open" with none. */
@Composable
private fun ColumnScope.NextWords(next: Todo?, lines: Int, style: TextStyle, width: Dp, onTap: ((WidgetTap) -> Unit)?) {
    val type = MaterialTheme.typography
    val muted = lookColors().muted
    if (next == null) {
        Text("Nothing open", style = type.titleMedium, color = muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        return
    }
    Text("Next", style = type.labelMedium, color = muted, maxLines = 1)
    NextChange(next, Modifier.weight(1f, fill = false).then(nextPress(next, onTap))) { shown ->
        Text(
            cardText(shown?.text.orEmpty()),
            style = fitWords(shown?.text.orEmpty(), style, width.value),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = lines,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * One row: the next todo's check ([side] across), the todo with a line under it, and with [ring]
 * the ring at the end. The line under it is "then Renew the passport · +2" beside a ring, else
 * "+3 more"; Undo comes first on it while there is one. With nothing open, "Nothing open" stands
 * where the todo is. The todo has [lines] at most. Without [rest], the line has no count: a tall
 * card's, whose rows go on from there.
 */
@Composable
private fun NextRow(
    t: OwnDesigns.NextTodos,
    role: Color,
    side: Dp,
    ring: Boolean,
    onTap: ((WidgetTap) -> Unit)?,
    lines: Int = if (ring) 1 else 2,
    rest: Boolean = true,
) {
    val type = MaterialTheme.typography
    val muted = lookColors().muted
    val next = t.next
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (next != null) CheckShape(next, t.done, role, side, onTap, Modifier.padding(end = 12.dp))
        Column(Modifier.weight(1f)) {
            NextChange(next, nextPress(next, onTap)) { shown ->
                Text(
                    if (shown != null) cardText(shown.text) else cardText("Nothing open"),
                    style = if (shown != null) type.titleMediumEmphasized else type.titleMedium,
                    color = if (shown != null) MaterialTheme.colorScheme.onSurface else muted,
                    maxLines = lines,
                    overflow = TextOverflow.Ellipsis
                )
            }
            val then = if (ring) OwnDesigns.thenWords(t, rest) else null
            // Without a ring the foot holds Undo and "+3 more" together.
            if (!ring) {
                NextFoot(t.undo, more = t.left - 1, role, onTap)
            } else if (then != null || t.undo != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FadingUndo(nextUndo(t.undo, onTap), role, modifier = Modifier.padding(end = 12.dp))
                    if (then != null) Text(
                        cardText(then),
                        style = type.bodyMedium,
                        color = muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .opensList()
                    )
                }
            }
        }
        if (ring) Box(Modifier.padding(start = 12.dp)) { RingCount(t, role, min(side, 48.dp)) }
    }
}

/** The ring of the ticked todos, [side] across, with "3/7" in it. It is no item for a screen reader: the card says the count. */
@Composable
private fun RingCount(t: OwnDesigns.NextTodos, role: Color, side: Dp) {
    Box(Modifier.size(side), contentAlignment = Alignment.Center) {
        Ring(t.fraction, false, role, side)
        BigText(
            t.count,
            if (side >= 72.dp) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelLarge,
            Modifier.padding(horizontal = side / 6)
        )
    }
}

/**
 * The next todo's check: a Material shape in the role's container with a check in the role's color,
 * moved just far enough to read on it ([valueInk]).
 * A tap marks [todo] done, as a tap on a row's dot does in the other looks: for a screen reader it
 * is a button named by the todo, whose click marks it done. The shape is the next in turn after
 * each tick ([rankPolygon] by [done]), and settles into it. Smaller than 48 dp (a low 2×1), its touches still reach 48 dp
 * (Compose's minimum), as [opensList]'s do.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CheckShape(
    todo: Todo,
    done: Int,
    role: Color,
    side: Dp,
    onTap: ((WidgetTap) -> Unit)?,
    modifier: Modifier = Modifier
) {
    val polygon = rankPolygon(done)
    val settle = rememberSettle(polygon)
    val row = remember(todo.id, todo.text) {
        WidgetSpec.Row(todo.text, tap = OwnDesigns.doneTap(todo), done = false)
    }
    Box(
        modifier
            .size(side)
            .settledShape(settle, roleContainer(role), clip = false)
            .clip(polygon.toShape())
            .then(rowPress(row, onTap))
            .semantics { contentDescription = todo.text }
            .testTag("todo-check"),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painterResource(R.drawable.wi_check),
            contentDescription = null,
            tint = valueInk(role, roleContainer(role)),
            modifier = Modifier.size(side * 0.46f)
        )
    }
}

/**
 * The press of the next todo's words ([rowPress]): a tap opens its page in the Todo window. Its check
 * ticks it ([CheckShape]). Nothing while nothing is open.
 */
@Composable
private fun nextPress(todo: Todo?, onTap: ((WidgetTap) -> Unit)?): Modifier {
    val row = remember(todo?.id, todo?.text) { todo?.let { WidgetSpec.Row(it.text, tap = OwnDesigns.openTap(it)) } }
        ?: return Modifier
    return rowPress(row, onTap).testTag(NEXT_WORDS_TAG)
}

/** The test tag of the next todo's words ([nextPress]). */
internal const val NEXT_WORDS_TAG = "todo-next-words"

/**
 * A todo after the next one, in a row as the Plain card has them: its dot ([RowDone]) and its due day
 * at the end where there is room ([TodoDue.words]). A tap on the dot, the row's start, marks it done
 * ([WidgetSpec.Row.markTap]); a tap on its words opens its page. A ticked one is struck through until
 * it leaves ([struck]); a tap on its dot opens it again. With [twoLines] the due day is under the title,
 * and a title without one takes both.
 */
@Composable
private fun FollowRow(
    todo: Todo,
    height: Dp,
    shape: Shape,
    role: Color,
    onTap: ((WidgetTap) -> Unit)?,
    twoLines: Boolean = false
) {
    val clock24 = rememberClock24()
    val today = rememberToday()
    val due = remember(todo, clock24, today) { if (todo.done) null else TodoDue.words(todo, today, clock24) }
    val row = remember(todo.id, todo.text, todo.done) {
        WidgetSpec.Row(
            todo.text,
            tap = OwnDesigns.openTap(todo),
            done = todo.done,
            markTap = OwnDesigns.markTap(todo),
        )
    }
    val struck = isStruck(todo.done)
    val muted = lookColors().muted
    Row(
        Modifier
            .fillMaxWidth()
            .height(height)
            .struck(todo.done)
            .clip(shape)
            .background(segmentColor())
            .then(rowPress(row, onTap))
            .padding(start = 12.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RowDone(todo.done, null, role, Modifier.padding(end = DoneDots.GAP_DP.dp))
        val title: @Composable (Modifier) -> Unit = { modifier ->
            Text(
                cardText(todo.text),
                style = MaterialTheme.typography.bodyMedium.struck(struck),
                color = if (struck) muted else MaterialTheme.colorScheme.onSurface,
                maxLines = if (twoLines && due == null) 2 else 1,
                overflow = TextOverflow.Ellipsis,
                modifier = modifier,
            )
        }
        if (twoLines && due != null) Column(Modifier.weight(1f)) {
            title(Modifier)
            Text(due, style = MaterialTheme.typography.labelMedium, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        } else title(Modifier.weight(1f))
        if (due != null && !twoLines) Text(
            due,
            style = MaterialTheme.typography.labelLarge,
            color = muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .trailingShare(titleWidth(rowText(todo.text), MaterialTheme.typography.bodyMedium))
                .padding(start = 8.dp),
        )
    }
}

/** The line under the todos: Undo while there is one ([undo]), then "+3 more" for [more] open todos not shown. Nothing without either. */
@Composable
private fun NextFoot(
    undo: Todo?,
    more: Int,
    role: Color,
    onTap: ((WidgetTap) -> Unit)?,
    modifier: Modifier = Modifier
) {
    if (undo == null && more <= 0) return
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        FadingUndo(nextUndo(undo, onTap), role, modifier = Modifier.padding(end = 12.dp))
        if (more > 0) Text(
            "+$more more",
            style = MaterialTheme.typography.labelMedium,
            color = lookColors().muted,
            maxLines = 1,
            modifier = Modifier.opensList()
        )
    }
}

/**
 * The next todo's words, drawn by [content] for [next]: when the next todo changes (a tick, Undo), the
 * words go up and out as the new ones come up in their place, as rolling digits do, in the theme's
 * motion; at once with Android's animations off. A new text for the same todo shows at once.
 */
@Composable
private fun NextChange(next: Todo?, modifier: Modifier = Modifier, content: @Composable (Todo?) -> Unit) {
    val motion = MaterialTheme.motionScheme
    AnimatedContent(
        next,
        modifier,
        transitionSpec = {
            (slideInVertically(motion.defaultSpatialSpec()) { it / 2 } + fadeIn(motion.defaultEffectsSpec()))
                .togetherWith(slideOutVertically(motion.defaultSpatialSpec()) { -it / 2 } + fadeOut(motion.fastEffectsSpec()))
        },
        contentKey = { it?.id },
        label = "next todo",
    ) { content(it) }
}

/**
 * Undo for [todo], the one ticked last ([OwnDesigns.NextTodos.undo]), as the card's other looks have
 * it ([ListUndo]): a tap opens it again. Null while there is none.
 */
@Composable
private fun nextUndo(todo: Todo?, onTap: ((WidgetTap) -> Unit)?): ListUndo? =
    remember(todo, onTap) { todo?.let { ListUndo(it.text, OwnDesigns.undoTap(it), onTap) } }
