// REVIEWED: no
package com.mtwabpin.kolahal.ui.rules

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.rules.Rule
import com.mtwabpin.kolahal.rules.RuleStore
import com.mtwabpin.kolahal.terminal.RuleDraft
import com.mtwabpin.kolahal.terminal.RuleWords
import com.mtwabpin.kolahal.terminal.RulesViewModel
import com.mtwabpin.kolahal.ui.CommandScreen
import com.mtwabpin.kolahal.ui.EmptyPage
import com.mtwabpin.kolahal.ui.EmptyPicture
import com.mtwabpin.kolahal.ui.IconLabel
import com.mtwabpin.kolahal.ui.LIST_TOP
import com.mtwabpin.kolahal.ui.animatedItem
import com.mtwabpin.kolahal.ui.copyText
import com.mtwabpin.kolahal.ui.home.rememberNow
import com.mtwabpin.kolahal.ui.pageSides
import com.mtwabpin.kolahal.ui.rememberNoticeSnackbar
import com.mtwabpin.kolahal.ui.reminders.ActionsSheet
import com.mtwabpin.kolahal.ui.reminders.BigAction
import com.mtwabpin.kolahal.ui.reminders.BigActionRow
import com.mtwabpin.kolahal.ui.reminders.SHEET_BUTTON
import com.mtwabpin.kolahal.ui.theme.navigationBarScrim
import com.mtwabpin.kolahal.ui.theme.rowWords
import com.mtwabpin.kolahal.ui.theme.segColors
import com.mtwabpin.kolahal.ui.theme.segShapes
import com.mtwabpin.kolahal.ui.widgets.rememberClock24
import java.time.ZoneId

/**
 * Rules (`gui when`, also `gui rules`), in its window of its own ([RulesActivity]): every rule of `when`, in the order
 * they were added, and one button to add another. Back closes the window ([onClose]).
 * - A row ([RuleRow]) has what the rule waits for, the command, when it last ran, and its switch. A tap opens it in the
 *   sheet ([RuleSheet]); a long press offers the rest ([RuleActionsSheet]).
 * - The list follows changes made anywhere: `when` at the prompt, Next time… on a line, a rule that ran ([RuleStore.rules]).
 * - The open sheet is in the view model ([RulesViewModel.sheet]), so what is typed in it survives a stopped process.
 */
@Composable
internal fun RulesScreen(vm: RulesViewModel, onClose: () -> Unit) {
    val context = LocalContext.current
    val actions = vm.actions
    val rules by remember(context) { RuleStore.get(context).rules }.collectAsStateWithLifecycle()
    val clock24 = rememberClock24()
    val (minute, zoneChanges) = rememberNow()
    val zone = remember(zoneChanges) { ZoneId.systemDefault() }
    var holding by rememberSaveable { mutableStateOf<Long?>(null) }

    CommandScreen(
        title = { Text("Rules") },
        subtitle = if (rules.isEmpty()) null else {
            { Text(if (rules.size == 1) "1 rule" else "${rules.size} rules") }
        },
        onBack = onClose,
        snackbar = rememberNoticeSnackbar(vm.notices.current),
        field = {
            FilledTonalButton(
                shapes = ButtonDefaults.shapes(),
                onClick = { vm.open(RuleDraft()) },
                modifier = Modifier
                    .weight(1f)
                    .height(SHEET_BUTTON)
                    .testTag("rule-add"),
            ) { IconLabel(R.drawable.ic_add, "Add rule") }
        },
    ) { padding ->
        LazyColumn(
            contentPadding = pageSides().padding(
                top = padding.calculateTopPadding() + LIST_TOP,
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            modifier = Modifier
                .fillMaxSize()
                .navigationBarScrim()
                .testTag("rule-list"),
        ) {
            if (rules.isEmpty()) animatedItem(key = "empty") {
                EmptyPage(EmptyPicture.RULES, "No rules yet", "A rule runs a command when something happens")
            }
            itemsIndexed(rules, key = { _, r -> r.id }) { i, r ->
                RuleRow(
                    r,
                    RuleWords.title(r, clock24),
                    RuleWords.ran(r.ranAt, minute.time, zone, clock24),
                    i,
                    rules.size,
                    Modifier.animateItem(),
                    onEdit = { vm.open(RuleDraft.of(r)) },
                    onHold = { holding = r.id },
                    onTurn = { actions.turn(r, it) },
                )
            }
        }
    }

    rules.firstOrNull { it.id == holding }?.let { r ->
        RuleActionsSheet(
            r,
            RuleWords.title(r, clock24),
            onDismiss = { holding = null },
            onEdit = { vm.open(RuleDraft.of(r)) },
            onRun = { actions.runNow(r) },
            onTurn = { actions.turn(r, !r.enabled) },
            onCopy = { copyText(context, "Rule", RuleWords.typed(r)) },
            onDelete = { actions.delete(r) },
        )
    }
    OpenSheet(vm)
}

/** The sheet, while one is open. Apart from the page, which isn't drawn again for each letter typed in it. */
@Composable
private fun OpenSheet(vm: RulesViewModel) {
    val draft = vm.sheet.value ?: return
    RuleSheet(draft, onChange = vm::change, onDismiss = vm::close, onSave = vm.actions::save)
}

/**
 * One rule: what it waits for ([title]), under it the command in the log's font, then when it last ran ([ran]), and its
 * switch. The words of one that is off are muted. A tap edits it ([onEdit]); a long press opens its actions ([onHold]).
 */
@Composable
private fun RuleRow(
    rule: Rule,
    title: String,
    ran: String,
    index: Int,
    count: Int,
    modifier: Modifier,
    onEdit: () -> Unit,
    onHold: () -> Unit,
    onTurn: (Boolean) -> Unit,
) {
    SegmentedListItem(
        onClick = onEdit,
        onLongClick = onHold,
        onLongClickLabel = "Edit, run, turn off, copy or delete",
        shapes = segShapes(index, count),
        colors = segColors(),
        supportingContent = {
            Column {
                Text(rule.run, style = mono(MaterialTheme.typography.bodyMedium), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(ran)
            }
        },
        trailingContent = {
            Switch(
                checked = rule.enabled,
                onCheckedChange = onTurn,
                modifier = Modifier
                    .semantics { contentDescription = title }
                    .testTag("rule-switch-${rule.id}"),
            )
        },
        modifier = modifier
            .fillMaxWidth()
            .testTag("rule-${rule.id}"),
    ) {
        Text(title, color = if (rule.enabled) MaterialTheme.colorScheme.onSurface else rowWords().grey, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * A rule's actions, on a long press: what it waits for ([title]) and its command over the buttons, as a reminder's
 * ([ActionsSheet]). A button slides the sheet down, then acts.
 */
@Composable
internal fun RuleActionsSheet(
    rule: Rule,
    title: String,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onRun: () -> Unit,
    onTurn: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
) {
    ActionsSheet(title, rule.run, onDismiss, style = mono(MaterialTheme.typography.bodyMedium)) { closer ->
        BigActionRow(
            BigAction(R.drawable.ic_edit, "Edit", "rule-action-edit") { closer.close(onEdit) },
            BigAction(R.drawable.ic_play, "Run now", "rule-action-run") { closer.close(onRun) },
        )
        BigActionRow(
            BigAction(R.drawable.ic_power, if (rule.enabled) "Turn off" else "Turn on", "rule-action-turn") { closer.close(onTurn) },
            BigAction(R.drawable.ic_content_copy, "Copy as text", "rule-action-copy") { closer.close(onCopy) },
        )
        BigActionRow(BigAction(R.drawable.ic_delete, "Delete", "rule-action-delete", danger = true) { closer.close(onDelete) })
    }
}
