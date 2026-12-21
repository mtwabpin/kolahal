// LAST_UPDATED: [2026-12-21 Mon 20:22]
// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import com.mtwabpin.kolahal.script.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The fields of each kind are declared once ([WidgetFields]). The stored form ([WidgetJson]) writes
 * each with the value its entry takes from the spec ([WidgetField.stored]), and reads it back with
 * the parser's own line. Here it is held to that declaration: descriptions that between them give
 * every declared field of a kind, at every level, are stored with each field and read back as the
 * parser made them. A field whose entry takes no value, or that the parser doesn't read, fails here,
 * not on a phone as a card that lost it.
 */
class WidgetFieldsTest {
    private fun parse(kind: WidgetKind, raw: Map<String, Any?>) = WidgetParser.parse(raw, kind, { it }, { it })

    private val base = mapOf(
        "title" to "Tokyo",
        "icon" to "☀",
        "color" to "warn",
        "shape" to "sun",
        "tap" to mapOf("args" to "now", "label" to "Refresh", "page" to "log"),
        "staleAfter" to 7200,
        "refresh" to 600,
        "note" to "Done today",
        "footer" to "City sensors",
    )

    /** A form with a field of every kind, each with every setting its kind takes. */
    private val form = mapOf(
        "title" to "Add a thing",
        "button" to "Add",
        "fields" to listOf(
            mapOf(
                "name" to "what", "kind" to "text", "label" to "What", "value" to "milk", "optional" to true,
                "hint" to "A thing to buy", "max" to 40, "notIn" to listOf("bread", "eggs"),
            ),
            mapOf(
                "name" to "count", "kind" to "number", "label" to "How many", "value" to 2.5, "min" to 0.5,
                "max" to 3650, "decimals" to 1, "unit" to "kg", "optional" to false,
            ),
            mapOf("name" to "due", "kind" to "date", "value" to "today", "min" to "today", "max" to "2030-01-31"),
            mapOf("name" to "at", "kind" to "time", "value" to "09:30", "optional" to true, "default" to "08:00"),
            mapOf(
                "name" to "shop", "kind" to "choice", "value" to "market",
                "choices" to listOf("market", mapOf("value" to "online", "label" to "On the web", "icon" to "🛒")),
            ),
            mapOf("name" to "urgent", "kind" to "switch", "label" to "Urgent", "value" to true),
        ),
    )

    /** For each kind, descriptions that between them give each of its fields. */
    private val samples: Map<WidgetKind, List<Map<String, Any?>>> = mapOf(
        WidgetKind.STAT to listOf(
            base + mapOf(
                "kind" to "stat", "value" to "27°", "label" to "Sunny", "unit" to "C", "delta" to "+2", "trend" to "up",
                "more" to listOf(mapOf("value" to "62%", "label" to "humidity")),
                "progress" to 1.4, "moving" to true, "points" to listOf(1, 2, 3), "scene" to "pond",
                "target" to "8,000", "badge" to "live",
            ),
            mapOf("tap" to mapOf("url" to "https://example.com/a"), "value" to 1),
        ),
        WidgetKind.TEXT to listOf(base + mapOf("text" to "Carry an umbrella.", "caption" to "Today")),
        WidgetKind.LIST to listOf(
            base + mapOf(
                "items" to listOf(
                    mapOf(
                        "title" to "Story", "detail" to "by pg", "trailing" to "412", "icon" to "Y", "color" to "good",
                        "tap" to mapOf("url" to "https://example.com/1"), "done" to true, "image" to "https://example.com/story.png",
                    ),
                    mapOf("title" to "BTC", "range" to mapOf("low" to 94_100.5, "high" to 97_900, "value" to 97_420)),
                ),
                "empty" to "Nothing new",
                "lead" to mapOf("value" to "42", "unit" to "min", "label" to "Next"),
                "avatars" to true,
                "emptyDetail" to "Next: Sat 14:00",
            ),
            // A tap with a form, the card's button and the menus.
            mapOf(
                "tap" to mapOf("args" to "clear", "label" to "Clear", "form" to mapOf("fields" to listOf(mapOf("name" to "app", "kind" to "app"))), "danger" to true),
                "button" to mapOf("icon" to "add", "tap" to mapOf("args" to "add", "label" to "Add a thing", "form" to form)),
                "menu" to listOf(
                    mapOf("label" to "Clear done", "args" to "clear done", "danger" to true),
                    mapOf("label" to "Docs", "url" to "https://example.com/docs"),
                    mapOf("label" to "Rename", "args" to "rename", "form" to mapOf("fields" to listOf(mapOf("name" to "to", "kind" to "text")))),
                ),
                "items" to listOf(
                    mapOf(
                        "title" to "Buy milk",
                        "menu" to listOf(mapOf("label" to "Remove", "args" to "remove 1", "danger" to true)),
                        "app" to "com.example.shop",
                    ),
                ),
            ),
        ),
        WidgetKind.PROGRESS to listOf(
            base + mapOf(
                "value" to 72, "max" to 100, "text" to "72%", "label" to "Goal", "style" to "rings", "moving" to true,
                "items" to listOf(
                    mapOf(
                        "label" to "Water", "value" to 4, "max" to 8, "text" to "4 of 8", "color" to "info",
                        "unit" to "glasses", "moving" to true,
                    ),
                ),
            ),
            mapOf(
                "value" to 40, "max" to 80, "min" to 10, "unit" to "°C", "style" to "gauge",
                "zones" to listOf(mapOf("from" to 10, "color" to "good"), mapOf("from" to 60, "color" to "bad")),
            ),
            mapOf(
                "stages" to listOf("Ordered", "Shipped", "Delivered"), "stage" to 2, "value" to 0.5,
                "details" to listOf("Mon 09:12", "Tue 18:40"), "badge" to "2",
            ),
        ),
        WidgetKind.CHART to listOf(
            base + mapOf(
                "points" to listOf(41, 58, 37), "style" to "bars", "min" to 0, "max" to 80, "value" to "46",
                "label" to "unlocks today", "labels" to listOf("2 days ago", "today"), "summary" to "Unlocks",
                "marks" to listOf(mapOf("at" to 2, "label" to "Release")), "goal" to mapOf("value" to 50, "label" to "Budget"),
                "texts" to listOf("41 times", "58 times", "37 times"),
            ),
            // Series come in place of points.
            mapOf(
                "series" to listOf(
                    mapOf("points" to listOf(6, 7, 5), "label" to "This week", "color" to "info", "texts" to listOf("6k", "7k", "5k")),
                    mapOf("points" to listOf(5, 8), "label" to "Last week"),
                ),
                "empty" to "No steps yet",
            ),
            // Zones color dots and bars; last is the day of the last dot.
            mapOf(
                "points" to listOf(0, 3, 5), "style" to "dots", "last" to "2026-11-30",
                "zones" to listOf(mapOf("from" to 1, "color" to "bad"), mapOf("from" to 5, "color" to "good")),
            ),
        ),
        WidgetKind.COUNTDOWN to listOf(
            base + mapOf(
                "to" to 1_797_000_000L, "from" to 1_790_000_000L, "label" to "Goa trip", "style" to "days",
                "reached" to "Today!",
            ),
        ),
        WidgetKind.BUTTONS to listOf(
            base + mapOf(
                "items" to listOf(
                    mapOf("label" to "On", "icon" to "☀", "color" to "good", "tap" to mapOf("args" to "on"), "value" to "21°"),
                ),
            ),
        ),
        WidgetKind.TOGGLES to listOf(
            base + mapOf(
                "items" to listOf(mapOf("label" to "Mute", "icon" to "🌙", "on" to false, "tap" to mapOf("args" to "mute"), "value" to "40%")),
            ),
        ),
        WidgetKind.CLOCK to listOf(
            base + mapOf("zones" to listOf(mapOf("zone" to "Europe/Lisbon", "label" to "Lisbon")), "seconds" to true),
        ),
        WidgetKind.AGENDA to listOf(
            base + mapOf(
                "events" to listOf(
                    mapOf(
                        "title" to "Final", "starts" to 1_800_000_000L, "ends" to 1_800_007_200L, "allDay" to true,
                        "where" to "Tokyo", "color" to "good", "tap" to mapOf("args" to "open"), "id" to 7,
                        "menu" to listOf(mapOf("label" to "Skip", "args" to "skip 7", "form" to form)),
                    ),
                ),
                "days" to 7,
                "empty" to "Nothing planned",
            ),
        ),
        WidgetKind.IMAGE to listOf(
            base + mapOf(
                "image" to "https://example.com/a.png", "alt" to "A picture", "caption" to "Monday", "fit" to "fit",
            ),
        ),
        WidgetKind.VERSUS to listOf(
            base + mapOf(
                "sides" to listOf(
                    mapOf(
                        "name" to "Nilsen", "mark" to "N", "color" to "accent", "value" to 72, "text" to "1:12",
                        "detail" to "3rd · 41 pts", "score" to "1", "clock" to 252, "lines" to listOf("Moss 23'"),
                    ),
                    mapOf("name" to "Carter"),
                ),
                "score" to "1–0", "turn" to 1, "moving" to true, "caption" to "17. b3", "badge" to "LIVE",
            ),
        ),
        WidgetKind.SKY to listOf(
            base + mapOf(
                "rises" to 1_800_000_000L, "sets" to 1_800_040_000L, "phase" to 0.78, "waxing" to true,
                "phases" to listOf(mapOf("phase" to 1, "waxing" to true, "at" to 1_800_300_000L)),
            ),
        ),
    )

    /** The keys [raw] gives at each level, by the path to it: "" for the description, "items" for its rows, "items.range". */
    private fun keys(raw: Map<*, *>, fields: List<WidgetField>, path: String = "", out: MutableMap<String, MutableSet<String>> = HashMap()): Map<String, Set<String>> {
        out.getOrPut(path) { HashSet() } += raw.keys.map { it.toString() }
        for (f in fields) if (f.inner.isNotEmpty()) {
            val v = raw[f.name] ?: continue
            val inner = if (f.many) (v as List<*>).map { it as Map<*, *> } else listOf(v as Map<*, *>)
            val at = if (path.isEmpty()) f.name else "$path.${f.name}"
            for (m in inner) keys(m, f.inner, at, out)
        }
        return out
    }

    /** The declared fields at each level, by the same paths as [keys]. */
    private fun declared(fields: List<WidgetField>, path: String = "", out: MutableMap<String, Set<String>> = HashMap()): Map<String, Set<String>> {
        out[path] = fields.map { it.name }.toSet()
        for (f in fields) if (f.inner.isNotEmpty()) declared(f.inner, if (path.isEmpty()) f.name else "$path.${f.name}", out)
        return out
    }

    /** The samples give every field of every kind at every level, and nothing else. */
    @Test
    fun theSamplesGiveEveryDeclaredField() {
        assertEquals(WidgetKind.forScripts.toSet(), samples.keys)
        // The common fields and a tap's: between all the samples.
        val common = HashMap<String, MutableSet<String>>()
        for ((kind, list) in samples) {
            val own = WidgetFields.ownOf(kind)
            val commonNames = WidgetFields.namesOf(WidgetFields.commonOf(kind)).toSet()
            val given = HashMap<String, MutableSet<String>>()
            for (raw in list) keys(raw, WidgetFields.commonOf(kind) + own).forEach { (path, k) ->
                when (path) {
                    "" -> {
                        given.getOrPut(path) { HashSet() } += k - commonNames
                        common.getOrPut(path) { HashSet() } += k intersect commonNames
                    }
                    "tap" -> common.getOrPut(path) { HashSet() } += k
                    else -> given.getOrPut(path) { HashSet() } += k
                }
            }
            assertEquals(kind.id, declared(own), given)
        }
        assertEquals(declared(WidgetFields.COMMON), common)
    }

    /** Each sample is stored with every field it gives, at every level, and read back as the parser made it. */
    @Test
    fun theStoredFormKeepsEveryField() {
        for ((kind, list) in samples) for (raw in list) {
            val spec = parse(kind, raw)
            val text = WidgetJson.encode(spec)
            assertEquals("${kind.id}: read back", spec, WidgetJson.decode(text))
            val stored = Json.parse(text) as Map<*, *>
            val fields = WidgetFields.commonOf(kind) + WidgetFields.ownOf(kind)
            val kept = keys(stored, fields)
            for ((path, names) in keys(raw, fields)) {
                // An event's id is taken and not kept.
                val missing = names - kept[path].orEmpty() - "id"
                assertTrue("${kind.id}: $path: not stored: $missing", missing.isEmpty())
            }
        }
    }

    /** Every field's entry takes its stored value from the spec, but `kind` (the stored form writes it) and an event's `id`. */
    @Test
    fun everyFieldButKindAndAnEventsIdIsStored() {
        val all = WidgetFields.COMMON + WidgetFields.TAP + WidgetKind.forScripts.flatMap {
            WidgetFields.ownOf(it) + WidgetFields.innerOf(WidgetFields.ownOf(it))
        }
        val unstored = all.filter { it.stored == null }
        assertEquals(listOf("kind", "id"), unstored.map { it.name })
        assertTrue(WidgetFields.EVENT.last() === unstored.last())
    }
}
