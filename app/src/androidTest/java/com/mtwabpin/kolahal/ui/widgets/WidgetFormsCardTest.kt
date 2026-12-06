// LAST_UPDATED: [2026-12-05 Sat 22:34]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.TestViewModels
import com.mtwabpin.kolahal.sheetAction
import com.mtwabpin.kolahal.terminal.CardMenu
import com.mtwabpin.kolahal.ui.ActionMenu
import com.mtwabpin.kolahal.ui.ActionSheet
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.waitForNode
import com.mtwabpin.kolahal.widgets.FormField
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetButton
import com.mtwabpin.kolahal.widgets.WidgetForm
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A card's button and a row's long-press menu: the button's tap opens its form over home
 * ([com.mtwabpin.kolahal.terminal.TerminalViewModel.form]), and a row's long-press shows its menu in
 * the long-press sheet with Arrange widgets last, as the widgets page shows it.
 */
@RunWith(AndroidJUnit4::class)
class WidgetFormsCardTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val vms = TestViewModels()

    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application

    private val addForm = WidgetForm(title = "Add a thing", button = "Add", fields = listOf(FormField.Text("what")))
    private val rename = WidgetTap(args = "rename 1", label = "Rename", form = WidgetForm(fields = listOf(FormField.Text("name"))))
    private val remove = WidgetTap(args = "remove 1", label = "Remove", form = WidgetForm(), danger = true)

    private val spec = WidgetSpec.Rows(
        WidgetBase(title = "Days since", button = WidgetButton("add", WidgetTap(args = "add", label = "Add", form = addForm))),
        listOf(
            WidgetSpec.Row("Watered the plants", detail = "3 days ago", menu = listOf(remove, rename)),
            WidgetSpec.Row("Haircut", detail = "12 days ago"),
        ),
    )

    /** The card as the widgets page draws it, 4 by 2: taps go to [onTap], menus to [menus]. */
    @Composable
    private fun card(onTap: (WidgetTap) -> Unit, menus: CardMenus?, arrange: () -> Unit) {
        Box(Modifier.width(320.dp)) {
            WidgetCard(
                title = "Days since",
                height = 200.dp,
                spec = spec,
                note = null,
                description = "Days since",
                onLongClick = arrange,
                onTap = onTap,
                menus = menus,
            )
        }
    }

    /** The card's button (Add) opens its form, through the view model's widget actions. */
    @Test
    fun theCardsButtonOpensItsForm() {
        val vm = vms.terminal(app)
        compose.setContent {
            KolahalTheme { card(onTap = { vm.widgetActions.tap("days-since", it) }, menus = null, arrange = {}) }
        }
        compose.waitForNode(hasContentDescription("Add"))
        compose.onNodeWithTag(CARD_BUTTON_TAG).performClick()
        compose.waitFor("the form doesn't open") { vm.form.value != null }
        val request = vm.form.value
        assertNotNull(request)
        assertEquals("days-since", request!!.script)
        assertEquals("add", request.args)
        assertEquals(addForm, request.form)
        assertEquals("days-since", request.widget)
    }

    /**
     * A long-press on a row with a menu shows the row's name, its entries (Rename… for a form with
     * fields, Remove red) and Arrange widgets last. On a row without one, the card's menu opens: the
     * card's button's action first, Arrange widgets last.
     */
    @Test
    fun aRowsMenuEndsWithArrangeWidgets() {
        var shown by mutableStateOf<ActionMenu?>(null)
        val ran = mutableListOf<WidgetTap>()
        var arranged = 0
        val menus = CardMenus(
            open = { m: CardMenu ->
                shown = ActionMenu(m.title, WidgetMenus.actions(m, { ran += it }, { arranged++ }), null, detail = m.detail)
            },
            arrange = { arranged++ },
            run = { ran += it },
        )
        compose.setContent {
            KolahalTheme {
                card(onTap = { ran += it }, menus = menus, arrange = { arranged++ })
                shown?.let { ActionSheet(it, onDismiss = { shown = null }) }
            }
        }
        compose.waitForNode(hasText("Haircut"))
        // An entry is a chip, found by its description; Arrange widgets is a line of words, found by them.
        fun item(label: String) =
            if (label == WidgetMenus.ARRANGE) compose.onNode(hasText(label) and hasClickAction())
            else compose.sheetAction(label)
        fun top(label: String): Float {
            compose.waitFor("nothing shown is $label") { runCatching { item(label).fetchSemanticsNode() }.isSuccess }
            return item(label).fetchSemanticsNode().boundsInRoot.top
        }
        // A row without a menu: the card's long-press. The card has a button, so its menu opens with the
        // button's action first, for sizes and looks without a name line, and Arrange widgets last.
        compose.onNode(hasText("Haircut"), useUnmergedTree = true).performTouchInput { longClick() }
        val cardTops = listOf("Add…", WidgetMenus.ARRANGE).map(::top)
        assertTrue("Arrange widgets isn't under Add…: $cardTops", cardTops[1] > cardTops[0])
        item(WidgetMenus.ARRANGE).performClick()
        compose.runOnIdle { assertEquals(1, arranged) }
        compose.runOnIdle { shown = null }

        compose.onNode(hasText("Watered the plants"), useUnmergedTree = true).performTouchInput { longClick() }
        val tops = listOf("Rename…", "Remove", WidgetMenus.ARRANGE).map(::top)
        // Arrange widgets is under the entries.
        assertTrue("Arrange widgets isn't last: $tops", tops[2] > tops[0] && tops[2] > tops[1])

        compose.sheetAction("Rename…").performClick()
        compose.runOnIdle { assertEquals(listOf(rename), ran.toList()) }
    }

    /**
     * The button keeps the name line 40 dp tall where the card takes taps, as on Arrange widgets: a
     * 4x2 card 190 dp tall shows two of three rows, then "+1 more". With Material's 48 dp minimum the
     * line grew, and the widgets page showed one row and "+2 more" over an empty card.
     */
    @Test
    fun theButtonLeavesTheListItsRows() {
        val three = WidgetSpec.Rows(
            spec.base,
            spec.items + WidgetSpec.Row("Called mum", detail = "5 days ago", menu = listOf(rename)),
        )
        compose.setContent {
            KolahalTheme {
                Box(Modifier.width(320.dp)) {
                    WidgetCard(
                        title = "Days since",
                        height = 190.dp,
                        spec = three,
                        note = null,
                        description = "Days since",
                        onLongClick = {},
                        onTap = {},
                    )
                }
            }
        }
        compose.waitForNode(hasContentDescription("Add"))
        compose.onNode(hasText("Haircut"), useUnmergedTree = true).assertExists()
        compose.onNode(hasText("+1 more"), useUnmergedTree = true).assertExists()
    }
}
