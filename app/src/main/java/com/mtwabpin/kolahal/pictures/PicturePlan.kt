// LAST_UPDATED: [2026-12-26 Sat 10:50]
// REVIEWED: no
package com.mtwabpin.kolahal.pictures

import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.script.Json
import com.mtwabpin.kolahal.script.PluginPictures
import com.mtwabpin.kolahal.widgets.PageJson
import com.mtwabpin.kolahal.widgets.PluginPage
import com.mtwabpin.kolahal.widgets.WidgetJson
import com.mtwabpin.kolahal.widgets.WidgetSize
import com.mtwabpin.kolahal.widgets.WidgetSpec

/**
 * What to draw for the pictures of the plugin [plugin], titled [title], with its `@icon`: each [Shot] is one picture. Home puts it together from
 * what the plugin shows, and the `:pictures` process draws it with every setting at its default. It goes from one to the other as text ([encode]), as
 * a process can't see the other's objects. A shot is null once read back when it can't be read.
 */
internal class PicturePlan(val plugin: String, val title: String, val icon: String?, val shots: List<Shot?>) {
    /** One picture, drawn from what the plugin gave. */
    sealed interface Shot {
        val kind: PluginPictures.Kind

        /** The first screen of its page, opened with [args]. */
        class Page(val args: String, val page: PluginPage) : Shot {
            override val kind get() = PluginPictures.Kind.PAGE
        }

        /** Its widget at [size], with the title its card has. [setAt]: when its content was stored. */
        class Widget(val title: String, val size: WidgetSize, val setAt: Long, val spec: WidgetSpec) : Shot {
            override val kind get() = PluginPictures.Kind.WIDGET
        }

        /** A typed line and what it printed, as the log has them. */
        class Command(val lines: List<LogEntry>) : Shot {
            override val kind get() = PluginPictures.Kind.COMMAND
        }
    }

    fun encode(): String = Json.stringify(
        linkedMapOf(
            "plugin" to plugin,
            "title" to title,
            "icon" to icon,
            "shots" to shots.filterNotNull().map { shot ->
                when (shot) {
                    is Shot.Page -> mapOf("page" to PageJson.encode(shot.page), "args" to shot.args)
                    is Shot.Widget -> mapOf(
                        "widget" to WidgetJson.encode(shot.spec), "title" to shot.title, "size" to shot.size.id, "setAt" to shot.setAt.toString(),
                    )

                    is Shot.Command -> mapOf("lines" to shot.lines.map(::lineMap))
                }
            },
        )
    )

    companion object {
        /** The size of a phone's screen that the pictures are drawn for, in dp, and its density: 824 x 1830 pixels. */
        const val WIDTH_DP = 412
        const val HEIGHT_DP = 915
        const val DENSITY = 2

        /** The most of a command's lines that is pictured, in dp. */
        const val LINES_DP = 600

        /** The most lines of a command's output that are handed over: more than [LINES_DP] can show. */
        const val MOST_LINES = 60

        /** The name of each of [kinds], numbered from 1 for each kind, without gaps. */
        fun names(kinds: List<PluginPictures.Kind>): List<PluginPictures.Name> {
            val count = HashMap<PluginPictures.Kind, Int>()
            return kinds.map { kind -> PluginPictures.Name(kind, count.merge(kind, 1, Int::plus)!!) }
        }

        /** Reads [encode]'s text, or null when it isn't one. */
        fun decode(text: String): PicturePlan? = runCatching {
            val map = Json.decode(text) as Map<*, *>
            PicturePlan(map["plugin"] as String, map["title"] as String, map["icon"] as? String, (map["shots"] as List<*>).map { shot(it as Map<*, *>) })
        }.getOrNull()

        private fun shot(map: Map<*, *>): Shot? = when {
            "page" in map -> PageJson.decode(map["page"] as? String)?.let { Shot.Page(map["args"] as? String ?: "", it) }
            "widget" in map -> WidgetJson.decode(map["widget"] as? String)?.let {
                Shot.Widget(map["title"] as String, WidgetSize.named(map["size"] as? String)!!, (map["setAt"] as String).toLong(), it)
            }

            else -> Shot.Command((map["lines"] as List<*>).map { line(it as Map<*, *>) })
        }

        private fun lineMap(e: LogEntry): Map<String, Any?> = mapOf(
            "id" to e.id.toString(), "ts" to e.ts.toString(), "kind" to e.kind.key, "source" to e.source, "text" to e.text, "ctx" to e.ctx.toJson(),
        )

        private fun line(map: Map<*, *>) = LogEntry(
            id = (map["id"] as String).toLong(), ts = (map["ts"] as String).toLong(), kind = LogKind.of(map["kind"] as String),
            source = map["source"] as? String, text = map["text"] as String, ctx = LogContext.fromJson(map["ctx"] as? String),
        )
    }
}
