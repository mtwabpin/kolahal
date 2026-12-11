// LAST_UPDATED: [2026-12-12 Sat 01:31]
// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.script.Json

/**
 * A plugin's page (`page.show`), in the pages' window: a title, an optional [subtitle] line, a
 * column of [cards] at full width, and one row of [buttons] at the bottom.
 * - [refresh]: the args of the run that shows the page again (Refresh in the title row, a drag
 *   down at its top, and one run by itself when an old page comes back); null for a page without.
 * - [staleAfter]: how many seconds the page counts as current; null for an hour. Older, it says its
 *   age under its title.
 * - [previous] and [next]: the pages before and after this one (last month, next round), at the
 *   ends of the row of buttons and on a sideways swipe; null at an end.
 */
data class PluginPage(
    val title: String,
    val subtitle: String? = null,
    val cards: List<PageCard>,
    val buttons: List<WidgetSpec.Button> = emptyList(),
    val refresh: String? = null,
    val staleAfter: Int? = null,
    val previous: PageTurn? = null,
    val next: PageTurn? = null,
) {
    /** What Refresh runs: [refresh], with the label "Refresh" (`event.label`). Null without one. */
    val refreshTap: WidgetTap? get() = refresh?.let { WidgetTap(args = it, label = REFRESH) }

    companion object {
        /** The words of a page's Refresh, and the `event.label` of the run it starts. */
        const val REFRESH = "Refresh"
    }
}

/**
 * A page's [PluginPage.previous] or [PluginPage.next]: the words beside its arrow ([label]: "November")
 * and the [args] of the run that shows that page. Its [tap] has the label as `event.label`.
 */
data class PageTurn(val label: String, val args: String) {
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
 *   own 4-wide size ([sizeOf]). A card may also be of a kind only a page has ([WidgetKind.forPages]):
 *   a `table`, which takes no size, as it is as tall as its rows.
 * - `buttons`: up to [MAX_BUTTONS] `{ label, icon, args, form, danger }`, in one row at the
 *   bottom. Each runs the plugin again with its `args` ([WidgetParser.pageButton]).
 * - `refresh`: `{ args }`, the words that show the page again ([WidgetParser.pageArgs]); they may be
 *   empty. A number is an error: a card's `refresh` is seconds, but a page has no timer.
 * - `staleAfter`: seconds, as a card's: from [WidgetParser.MIN_STALE] to [WidgetParser.MAX_STALE].
 * - `previous` and `next`: `{ label, args }` each, read as a button's ([TURN_FIELDS]). With either,
 *   `buttons` holds [MAX_BUTTONS_WITH_TURNS] at most: the row has previous, the page's own button and
 *   next.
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

    /** How many buttons a page with a previous or a next may have: the row holds those two as well. */
    const val MAX_BUTTONS_WITH_TURNS = 1

    val FIELDS: List<String> = listOf("title", "subtitle", "cards", "buttons", "refresh", "staleAfter", "previous", "next")
    val BUTTON_FIELDS: List<String> = listOf("label", "icon", "args", "form", "danger")
    val TURN_FIELDS: List<String> = listOf("label", "args")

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
        if (unknown.isNotEmpty()) fail("no field ${unknown.joinToString { "'${it.take(40)}'" }}; use ${FIELDS.joinToString()}")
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
        val buttons = list(raw, "buttons", "a list of up to $MAX_BUTTONS { ${BUTTON_FIELDS.joinToString()} }").orEmpty()
        if (buttons.size > MAX_BUTTONS) fail("buttons has ${buttons.size} buttons: give $MAX_BUTTONS at most")
        val refresh = raw["refresh"]?.let { v ->
            if (v is Number) fail("refresh must be { args }, the words that show the page again: a page has no timer")
            val map = v as? Map<*, *> ?: fail("refresh must be { args }, not ${shown(v)}")
            WidgetParser.pageArgs(map, "refresh: ", text)
        }
        val previous = turn(raw, "previous", text)
        val next = turn(raw, "next", text)
        if ((previous != null || next != null) && buttons.size > MAX_BUTTONS_WITH_TURNS) {
            fail("buttons has ${buttons.size} buttons: with previous or next, give $MAX_BUTTONS_WITH_TURNS at most")
        }
        return PluginPage(
            title = title,
            subtitle = subtitle,
            cards = cards.mapIndexed { i, c -> card(c, "card ${i + 1}: ", text, link, picture) },
            buttons = buttons.mapIndexed { i, b ->
                val map = b as? Map<*, *> ?: fail("button ${i + 1}: must be { ${BUTTON_FIELDS.joinToString()} }, not ${shown(b)}")
                WidgetParser.pageButton(map, "button ${i + 1}: ", BUTTON_FIELDS, text)
            },
            refresh = refresh,
            staleAfter = staleAfter(raw["staleAfter"]),
            previous = previous,
            next = next,
        )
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
        val kindName = map["kind"] ?: fail("${at}kind is needed: ${WidgetKind.forPages.joinToString { it.id }}")
        val kind = WidgetKind.named(kindName as? String, page = true)
            ?: fail("${at}no kind ${shown(kindName)}; use ${WidgetKind.forPages.joinToString { it.id }}")
        // A table is as tall as its rows: a size would say nothing.
        if (kind == WidgetKind.TABLE && map["size"] != null) fail("${at}a table takes no size: it is as tall as its rows")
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
        is String -> "'${v.take(40)}'"
        is Map<*, *> -> "a table"
        is List<*> -> "a list"
        null -> "nothing"
        else -> v.toString().take(40)
    }

    private fun fail(message: String): Nothing = throw IllegalArgumentException("page: $message")
}

/**
 * A [PluginPage] as text, for the run to hand it to the main process: `{ title, subtitle, cards,
 * buttons, refresh, staleAfter, previous, next }`, each card `{ size, spec }` with its spec as
 * [WidgetJson] stores it, the buttons as a buttons widget's stored form, and previous and next each
 * `{ label, args }`. [decode] reads it back, and never throws.
 */
object PageJson {
    fun encode(page: PluginPage): String = Json.stringify(
        linkedMapOf<String, Any?>(
            "title" to page.title,
            "subtitle" to page.subtitle,
            "cards" to page.cards.map { linkedMapOf("size" to it.size.id, "spec" to WidgetJson.encode(it.spec)) },
            "buttons" to page.buttons.takeIf { it.isNotEmpty() }?.let { WidgetJson.encode(WidgetSpec.Buttons(WidgetBase(), it)) },
            "refresh" to page.refresh,
            "staleAfter" to page.staleAfter,
            "previous" to page.previous?.let { turnMap(it) },
            "next" to page.next?.let { turnMap(it) },
        ).filterValues { it != null }
    )

    private fun turnMap(turn: PageTurn): Map<String, Any?> = linkedMapOf("label" to turn.label, "args" to turn.args)

    /** A previous or next [turnMap] wrote, or null for anything else. */
    private fun turnOf(v: Any?): PageTurn? {
        val map = v as? Map<*, *> ?: return null
        return PageTurn(map["label"] as? String ?: return null, map["args"] as? String ?: return null)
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
            val staleAfter = map["staleAfter"]?.let { (it as? Number)?.toInt() ?: return null }
            val previous = map["previous"]?.let { turnOf(it) ?: return null }
            val next = map["next"]?.let { turnOf(it) ?: return null }
            PluginPage(
                map["title"] as? String ?: return null, map["subtitle"] as? String, cards, buttons.orEmpty(),
                refresh = refresh, staleAfter = staleAfter, previous = previous, next = next,
            )
        } catch (_: Throwable) {
            null
        }
    }
}
