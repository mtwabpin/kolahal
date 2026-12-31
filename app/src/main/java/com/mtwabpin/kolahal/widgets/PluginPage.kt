// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.data.takeWhole
import com.mtwabpin.kolahal.script.Json

/**
 * A plugin's page (`page.show`), in the plugin's own window: a title, an optional [subtitle] line, a
 * column of [cards] at full width, and one row of [buttons] at the bottom.
 * - [refresh]: the args of the run that shows the page again (Refresh in the title row, a drag
 *   down at its top, and one run by itself when an old page comes back); null for a page without.
 * - [back]: the args of the run that shows the page again as Back takes away a page over it, however old it is; null for a page
 *   that then shows as it was.
 * - [staleAfter]: how many seconds the page counts as current; null for an hour. Older, it says its
 *   age under its title.
 * - [previous] and [next]: the pages before and after this one (last month, next round), at the
 *   ends of the row of buttons and on a sideways swipe; null at an end.
 * - [pager]: how the row shows them beside a button of the page's own ([Pager]).
 * - [main]: which of [buttons] is the main one, wide between the others' icons; null for even buttons.
 * - [views]: the page's other ways to show the same thing (Today and Weeks), under its title, one
 *   of them on; empty for a page without.
 */
data class PluginPage(
    val title: String,
    val subtitle: String? = null,
    val cards: List<PageCard>,
    val buttons: List<WidgetSpec.Button> = emptyList(),
    val refresh: String? = null,
    val back: String? = null,
    val staleAfter: Int? = null,
    val previous: PageTurn? = null,
    val next: PageTurn? = null,
    val views: List<PageView> = emptyList(),
    val pager: Pager = Pager.ARROWS,
    val main: Int? = null,
) {
    /**
     * How a page with a button of its own shows [previous] and [next]:
     * - [ARROWS]: an arrow at each end of the button's line.
     * - [NAMES]: their labels in a line over the button.
     */
    enum class Pager(val id: String) { ARROWS("arrows"), NAMES("names") }

    /** What Refresh runs: [refresh], with the label "Refresh" (`event.label`). Null without one. */
    val refreshTap: WidgetTap? get() = refresh?.let { WidgetTap(args = it, label = REFRESH) }

    /** What runs as Back leads to this page: [back], with the label "Back". Null without one. */
    val backTap: WidgetTap? get() = back?.let { WidgetTap(args = it, label = BACK) }

    /** Whether [tap] is the one of [previous], [next] or one of [views]: its run shows another page in this one's place. */
    fun turnsWith(tap: WidgetTap): Boolean = tap == previous?.tap || tap == next?.tap || views.any { it.tap == tap }

    /** Whether [tap] is one that a [WidgetSpec.Counter] of this page sends: its own tap's args with the number after them. */
    fun countsWith(tap: WidgetTap): Boolean = cards.any { card ->
        val own = (card.spec as? WidgetSpec.Counter)?.base?.tap
        val words = own?.args ?: return@any false
        val args = tap.args ?: return@any false
        tap.copy(args = words) == own && args.startsWith(words) && args.removePrefix(words).trim().toBigDecimalOrNull() != null
    }

    companion object {
        /** The words of a page's Refresh, and the `event.label` of the run it starts. */
        const val REFRESH = "Refresh"

        /** The `event.label` of the run of a page's `back`. */
        const val BACK = "Back"
    }
}

/**
 * A page's [PluginPage.previous] or [PluginPage.next]: the words beside its arrow ([label]: "November")
 * and the [args] of the run that shows that page. Its [tap] has the label as `event.label`.
 */
data class PageTurn(val label: String, val args: String) {
    val tap: WidgetTap get() = WidgetTap(args = args, label = label)
}

/**
 * One of a page's [PluginPage.views]: its [label] ("Weeks"), the [args] of the run that shows it, and
 * whether it is the one [on] the page. Its [tap] has the label as `event.label`.
 */
data class PageView(val label: String, val args: String, val on: Boolean) {
    val tap: WidgetTap get() = WidgetTap(args = args, label = label)
}

/** One card of a [PluginPage]: what `widget.show` takes ([spec]), drawn at full width at [size]. */
data class PageCard(val spec: WidgetSpec, val size: WidgetSize)

/**
 * Reads what a plugin gives `page.show`: `{ title, subtitle, cards, buttons }`. Pure, so JVM
 * tests cover it.
 * - `title` is needed: the page's name in its top bar. `subtitle` is a line under it.
 * - `cards`: 1 to [MAX_CARDS], top to bottom. Each is a widget's description with its `kind`
 *   ([WidgetParser.parse]), and a `size`: one of [SIZES], 4 columns wide. Without it, the kind's
 *   own 4-wide size ([sizeOf]). A `table` takes no size here, as it is as tall as its rows, and nor does a
 *   `web` card, as tall as its content, or a `contents` card, as tall as its rows. At most [MAX_WEB] are web cards.
 * - `buttons`: up to [MAX_BUTTONS] `{ label, icon, args, url, page, form, danger, main }`, in one row at
 *   the bottom. Each runs the plugin again with its `args`, or opens its `url`, a link checked as a
 *   card's tap's is ([WidgetParser.pageButton]). With `page = "plugin"` its run's page opens over
 *   this one.
 * - `refresh`: `{ args }`, the words that show the page again ([WidgetParser.pageArgs]); they may be
 *   empty. A number is an error: a card's `refresh` is seconds, but a page has no timer.
 * - `back`: `{ args }`, read as `refresh`'s, but with no Refresh to tap.
 * - `staleAfter`: seconds, as a card's: from [WidgetParser.MIN_STALE] to [WidgetParser.MAX_STALE].
 * - `previous` and `next`: `{ label, args }` each, read as a button's ([TURN_FIELDS]). With either,
 *   `buttons` holds [MAX_BUTTONS_WITH_TURNS] at most: the row has previous, the page's own button and
 *   next.
 * - `pager`: the [PluginPage.Pager] by its id, arrows without one.
 * - `views`: [MIN_VIEWS] to [MAX_VIEWS] `{ label, args, on }` ([VIEW_FIELDS]), each read as a
 *   button's, its label cut to [MAX_VIEW_LABEL]; exactly one has `on = true`, the one that shows.
 * More cards or buttons is an error, not a cut: a part that went missing is one the plugin meant.
 * An error starts with "page: ".
 */
object PageParser {
    const val MAX_CARDS = 8
    const val MAX_BUTTONS = 3
    const val MAX_SUBTITLE = 80

    /** The most a page's stored form may be, in bytes (UTF-8): twice a widget's. */
    const val MAX_BYTES = 64 * 1024

    /** The sizes of a page's cards: every one is as wide as the page. */
    val SIZES: List<WidgetSize> = listOf(WidgetSize.S4X1, WidgetSize.S4X2, WidgetSize.S4X4)

    /** How many of a page's cards may be web cards: each has a page of its own open. */
    const val MAX_WEB = 3

    /** How many buttons a page with a previous or a next may have: the row holds those two as well. */
    const val MAX_BUTTONS_WITH_TURNS = 1

    /** How many views a page may have: two to choose between, four in one row at most. */
    const val MIN_VIEWS = 2
    const val MAX_VIEWS = 4

    /** The longest a view's label may be: four share a row, on two lines at a large font. */
    const val MAX_VIEW_LABEL = 16

    val FIELDS: List<String> = listOf("title", "subtitle", "cards", "buttons", "refresh", "back", "staleAfter", "previous", "next", "pager", "views")
    val BUTTON_FIELDS: List<String> = listOf("label", "icon", "args", "url", "page", "form", "danger", "main")
    val TURN_FIELDS: List<String> = listOf("label", "args")
    val VIEW_FIELDS: List<String> = listOf("label", "args", "on")

    /** The size a card of [kind] takes without one of its own: the kind's own when it is 4 wide, else its first 4-wide one, else 4x2. */
    fun sizeOf(kind: WidgetKind): WidgetSize =
        kind.size.takeIf { it in SIZES } ?: kind.sizes.firstOrNull { it in SIZES } ?: WidgetSize.S4X2

    /**
     * [raw] as a page. [text] masks secrets; [link] checks a link and [picture] a picture's, as for
     * `widget.show`. Throws IllegalArgumentException for one that isn't a page.
     */
    fun parse(
        raw: Map<*, *>,
        text: (String) -> String,
        link: (String) -> String,
        picture: (String) -> String = { it },
    ): PluginPage {
        val unknown = raw.keys.map { it.toString() }.filter { it !in FIELDS }
        if (unknown.isNotEmpty()) fail("no field ${unknown.joinToString { "'${it.takeWhole(40)}'" }}; use ${FIELDS.joinToString()}")
        val title = (raw["title"] as? String ?: (raw["title"] as? Number)?.let { Json.stringify(it) })
            ?.let { clean(it, text, WidgetParser.MAX_TITLE) }?.takeIf { it.isNotEmpty() }
            ?: fail("title is needed: the page's name")
        val subtitle = raw["subtitle"]?.let { v ->
            (v as? String ?: (v as? Number)?.let { Json.stringify(it) } ?: fail("subtitle must be text, not ${shown(v)}"))
                .let { clean(it, text, MAX_SUBTITLE) }.takeIf { it.isNotEmpty() }
        }
        val cards = list(raw, "cards", "a list of 1 to $MAX_CARDS cards, each a widget's description with its kind")
            ?: fail("cards is needed: 1 to $MAX_CARDS cards, each a widget's description with its kind")
        if (cards.isEmpty()) fail("cards is empty: give 1 to $MAX_CARDS cards")
        if (cards.size > MAX_CARDS) fail("cards has ${cards.size} cards: give $MAX_CARDS at most")
        val web = cards.count { WidgetKind.named((it as? Map<*, *>)?.get("kind") as? String) == WidgetKind.WEB }
        if (web > MAX_WEB) fail("cards has $web web cards: give $MAX_WEB at most")
        val buttons = list(raw, "buttons", "a list of up to $MAX_BUTTONS { ${BUTTON_FIELDS.joinToString()} }").orEmpty()
        if (buttons.size > MAX_BUTTONS) fail("buttons has ${buttons.size} buttons: give $MAX_BUTTONS at most")
        val refresh = raw["refresh"]?.let { v ->
            if (v is Number) fail("refresh must be { args }, the words that show the page again: a page has no timer")
            val map = v as? Map<*, *> ?: fail("refresh must be { args }, not ${shown(v)}")
            WidgetParser.pageArgs(map, "refresh: ", text)
        }
        val back = raw["back"]?.let { v ->
            val map = v as? Map<*, *> ?: fail("back must be { args }, not ${shown(v)}")
            WidgetParser.pageArgs(map, "back: ", text)
        }
        val previous = turn(raw, "previous", text)
        val next = turn(raw, "next", text)
        if ((previous != null || next != null) && buttons.size > MAX_BUTTONS_WITH_TURNS) {
            fail("buttons has ${buttons.size} buttons: with previous or next, give $MAX_BUTTONS_WITH_TURNS at most")
        }
        val shownCards = cards.mapIndexed { i, c -> card(c, "card ${i + 1}: ", text, link, picture) }
        val row = buttons.mapIndexed { i, b ->
            val map = b as? Map<*, *> ?: fail("button ${i + 1}: must be { ${BUTTON_FIELDS.joinToString()} }, not ${shown(b)}")
            WidgetParser.pageButton(map, "button ${i + 1}: ", BUTTON_FIELDS, text, link)
        }
        return PluginPage(
            title = title,
            subtitle = subtitle,
            cards = shownCards,
            buttons = row,
            main = main(buttons, row),
            refresh = refresh,
            back = back,
            staleAfter = staleAfter(raw["staleAfter"]),
            previous = previous,
            next = next,
            views = views(raw, text),
            pager = pager(raw["pager"]),
        )
    }

    /**
     * The place of the button with `main = true` in the row, null without one: one at most. The others show
     * only their icons beside it, so each needs one; a link has Kolahal's mark for a link out.
     */
    private fun main(raw: List<*>, buttons: List<WidgetSpec.Button>): Int? {
        val on = raw.mapIndexed { i, b ->
            when (val v = (b as? Map<*, *>)?.get("main")) {
                null -> false
                is Boolean -> v
                else -> fail("button ${i + 1}: main must be true or false, not ${shown(v)}")
            }
        }
        if (on.count { it } > 1) fail("buttons has ${on.count { it }} with main = true: give one at most")
        val main = on.indexOf(true).takeIf { it >= 0 } ?: return null
        buttons.forEachIndexed { i, b ->
            if (i != main && b.icon == null && b.tap.url == null) fail("button ${i + 1}: icon is needed: beside a main button only its icon shows")
        }
        return main
    }

    /** `pager` ([v]): one of a few words, as a card's `size` is. */
    private fun pager(v: Any?): PluginPage.Pager {
        if (v == null) return PluginPage.Pager.ARROWS
        return PluginPage.Pager.entries.firstOrNull { it.id == (v as? String)?.trim()?.lowercase() }
            ?: fail("pager must be ${PluginPage.Pager.entries.joinToString(" or ") { it.id }}, not ${shown(v)}")
    }

    /** `views`: [MIN_VIEWS] to [MAX_VIEWS] `{ label, args, on }`, exactly one of them on. None when left out. */
    private fun views(raw: Map<*, *>, text: (String) -> String): List<PageView> {
        val shape = "{ ${VIEW_FIELDS.joinToString()} }"
        val given = list(raw, "views", "a list of $MIN_VIEWS to $MAX_VIEWS $shape") ?: return emptyList()
        if (given.size !in MIN_VIEWS..MAX_VIEWS) fail("views has ${given.size} views: give $MIN_VIEWS to $MAX_VIEWS")
        val views = given.mapIndexed { i, v ->
            val at = "view ${i + 1}: "
            val map = v as? Map<*, *> ?: fail("${at}must be $shape, not ${shown(v)}")
            val button = WidgetParser.pageButton(map, at, VIEW_FIELDS, text)
            val on = map["on"]?.let { it as? Boolean ?: fail("${at}on must be true or false, not ${shown(it)}") } ?: false
            PageView(StyledText.take(button.label, MAX_VIEW_LABEL), button.tap.args.orEmpty(), on)
        }
        val on = views.count { it.on }
        if (on != 1) fail("views: exactly one needs on = true, the view that shows; $on have it")
        return views
    }

    /** `previous` or `next` ([key]): `{ label, args }`, each needed, read as a button's are. */
    private fun turn(raw: Map<*, *>, key: String, text: (String) -> String): PageTurn? {
        val v = raw[key] ?: return null
        val map = v as? Map<*, *> ?: fail("$key must be { ${TURN_FIELDS.joinToString()} }, not ${shown(v)}")
        val button = WidgetParser.pageButton(map, "$key: ", TURN_FIELDS, text)
        return PageTurn(button.label, button.tap.args.orEmpty())
    }

    /** `staleAfter` ([v]), as a card's: a number of seconds, kept between the least and the most; none for 0 or less. */
    private fun staleAfter(v: Any?): Int? {
        if (v == null) return null
        val s = (v as? Number)?.toDouble()?.takeIf { it.isFinite() } ?: fail("staleAfter must be a number of seconds, not ${shown(v)}")
        return if (s <= 0) null else s.coerceIn(WidgetParser.MIN_STALE.toDouble(), WidgetParser.MAX_STALE.toDouble()).toInt()
    }

    /**
     * One card: a widget's description with its `kind`, and its `size`; or a table, with no size.
     * A list keeps [WidgetParser.MAX_PAGE_ITEMS] rows here, and a text [WidgetParser.MAX_PAGE_TEXT]
     * characters.
     */
    private fun card(
        raw: Any?,
        at: String,
        text: (String) -> String,
        link: (String) -> String,
        picture: (String) -> String,
    ): PageCard {
        val map = raw as? Map<*, *> ?: fail("${at}must be a widget's description, such as { kind = \"stat\", value = 5 }, not ${shown(raw)}")
        val kindName = map["kind"] ?: fail("${at}kind is needed: ${WidgetKind.forScripts.joinToString { it.id }}")
        val kind = WidgetKind.named(kindName as? String)
            ?: fail("${at}no kind ${shown(kindName)}; use ${WidgetKind.forScripts.joinToString { it.id }}")
        // A table and a contents card are as tall as their rows, and a web card as its content: a size would say nothing.
        if (kind == WidgetKind.TABLE && map["size"] != null) fail("${at}a table takes no size: it is as tall as its rows")
        if (kind == WidgetKind.WEB && map["size"] != null) fail("${at}a web card takes no size: it is as tall as its content")
        if (kind == WidgetKind.CONTENTS && map["size"] != null) fail("${at}a contents card takes no size: it is as tall as its rows")
        val size = map["size"]?.let { s ->
            SIZES.firstOrNull { it.id == (s as? String)?.trim()?.lowercase() }
                ?: fail("${at}size must be ${SIZES.dropLast(1).joinToString { it.id }} or ${SIZES.last().id}, not ${shown(s)}")
        } ?: sizeOf(kind)
        val spec = try {
            WidgetParser.parse(map - "size", kind, text, link, picture, page = true)
        } catch (e: IllegalArgumentException) {
            fail(at + e.message.orEmpty().removePrefix("widget: "))
        }
        return PageCard(spec, size)
    }

    private fun list(raw: Map<*, *>, key: String, what: String): List<*>? {
        val v = raw[key] ?: return null
        return Json.listOrNull(v) ?: fail("$key must be $what, not ${shown(v)}")
    }

    /** [s] with its styles and line breaks gone, its secrets masked ([text]), and cut at [max]. */
    private fun clean(s: String, text: (String) -> String, max: Int): String =
        StyledText.take(text(StyledText.plain(s)).replace(Regex("\\s+"), " ").trim(), max)

    private fun shown(v: Any?): String = when (v) {
        is String -> "'${v.takeWhole(40)}'"
        is Map<*, *> -> "a table"
        is List<*> -> "a list"
        null -> "nothing"
        else -> v.toString().take(40)
    }

    private fun fail(message: String): Nothing = throw IllegalArgumentException("page: $message")
}

/**
 * A [PluginPage] as text, for the run to hand it to the main process: `{ title, subtitle, cards,
 * buttons, refresh, back, staleAfter, previous, next, views, pager, main }`, each card `{ size, spec }` with its spec as
 * [WidgetJson] stores it, the buttons as a buttons widget's stored form, previous and next each
 * `{ label, args }`, and each view `{ label, args, on }`. [decode] reads it back, and never throws.
 */
object PageJson {
    fun encode(page: PluginPage): String = Json.stringify(
        linkedMapOf<String, Any?>(
            "title" to page.title,
            "subtitle" to page.subtitle,
            "cards" to page.cards.map { linkedMapOf("size" to it.size.id, "spec" to WidgetJson.encode(it.spec)) },
            "buttons" to page.buttons.takeIf { it.isNotEmpty() }?.let { WidgetJson.encode(WidgetSpec.Buttons(WidgetBase(), it)) },
            "refresh" to page.refresh,
            "back" to page.back,
            "staleAfter" to page.staleAfter,
            "previous" to page.previous?.let { turnMap(it) },
            "next" to page.next?.let { turnMap(it) },
            "views" to page.views.takeIf { it.isNotEmpty() }?.map { linkedMapOf<String, Any?>("label" to it.label, "args" to it.args, "on" to it.on) },
            "pager" to page.pager.id.takeIf { page.pager != PluginPage.Pager.ARROWS },
            "main" to page.main,
        ).filterValues { it != null }
    )

    private fun turnMap(turn: PageTurn): Map<String, Any?> = linkedMapOf("label" to turn.label, "args" to turn.args)

    /** A previous or next [turnMap] wrote, or null for anything else. */
    private fun turnOf(v: Any?): PageTurn? {
        val map = v as? Map<*, *> ?: return null
        return PageTurn(map["label"] as? String ?: return null, map["args"] as? String ?: return null)
    }

    /** A view [encode] wrote, or null for anything else. */
    private fun viewOf(v: Any?): PageView? {
        val map = v as? Map<*, *> ?: return null
        return PageView(
            map["label"] as? String ?: return null,
            map["args"] as? String ?: return null,
            map["on"] as? Boolean ?: return null,
        )
    }

    /** The page stored as [text], or null for anything that isn't one. */
    fun decode(text: String?): PluginPage? {
        if (text.isNullOrEmpty() || text.toByteArray().size > PageParser.MAX_BYTES) return null
        return try {
            val map = Json.decode(text) as? Map<*, *> ?: return null
            val cards = (map["cards"] as? List<*>)?.map { c ->
                val card = c as? Map<*, *> ?: return null
                val size = PageParser.SIZES.firstOrNull { it.id == card["size"] } ?: return null
                PageCard(WidgetJson.decode(card["spec"] as? String, page = true) ?: return null, size)
            } ?: return null
            val buttons = (map["buttons"] as? String)?.let { (WidgetJson.decode(it) as? WidgetSpec.Buttons)?.items ?: return null }
            val refresh = map["refresh"]?.let { it as? String ?: return null }
            val back = map["back"]?.let { it as? String ?: return null }
            val staleAfter = map["staleAfter"]?.let { (it as? Number)?.toInt() ?: return null }
            val previous = map["previous"]?.let { turnOf(it) ?: return null }
            val next = map["next"]?.let { turnOf(it) ?: return null }
            val views = map["views"]?.let { v -> (v as? List<*>)?.map { viewOf(it) ?: return null } ?: return null }
            val main = map["main"]?.let { v -> (v as? Number)?.toInt()?.takeIf { it in buttons.orEmpty().indices } ?: return null }
            val pager = map["pager"]?.let { v -> PluginPage.Pager.entries.firstOrNull { it.id == v } ?: return null }
            PluginPage(
                map["title"] as? String ?: return null, map["subtitle"] as? String, cards, buttons.orEmpty(),
                refresh = refresh, back = back, staleAfter = staleAfter, previous = previous, next = next, views = views.orEmpty(),
                pager = pager ?: PluginPage.Pager.ARROWS, main = main,
            )
        } catch (_: Throwable) {
            null
        }
    }
}
