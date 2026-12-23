// LAST_UPDATED: [2026-12-23 Wed 21:31]
// REVIEWED: no
package com.mtwabpin.kolahal.script

/**
 * About this service: what a script's notice says about the outside service it talks to, from its
 * `@connects`, `@service`, `@terms` and `@content` lines ([ScriptMeta.Service]). The GUI's page and
 * the TTY style's box show the same lines, in this order.
 * - It shows once per script before its access step, or on the same sheet as it ([InstallConsent]): when it is
 *   installed from Get plugins, and when it is turned on for the first time. Again when the four lines change ([due]).
 * - A script without `@connects` has none: there is nothing to say ([of]).
 */
class ServiceNotice private constructor(
    /** The script's name. */
    val script: String,
    val service: ScriptMeta.Service,
) {
    /** What a line is about, for its icon on the GUI's page. */
    enum class Kind { AI, PEOPLE, NOT_MADE_BY, SHOWS, SENT }

    data class Line(val kind: Kind, val text: String)

    /** Whether its `@connects` lists no host, so it reaches none: a mistake that the editor's check names. */
    private val reachesNone: Boolean get() = service.connects.hosts.isEmpty()

    /** The hosts as a person reads them: `api.github.com, *.example.com`, [ANY] for `*`, or [NONE]. */
    val hosts: String = if (reachesNone) NONE else hostsText(service.connects)

    /**
     * The service's name in the lines: its `@service`, else its first host (without `*.`), else
     * [WEBSITES] for a script that reaches any address, or [NONE] for one that reaches none.
     */
    val name: String = service.name
        ?: service.connects.hosts.firstOrNull { it != ScriptMeta.ANY_HOST }?.removePrefix("*.")
        ?: if (reachesNone) NONE else WEBSITES

    /** Whether [name] is one service's, not [WEBSITES]. */
    private val named: Boolean get() = name != WEBSITES

    /** The line under the title: "urban uses Urban Dictionary (api.urbandictionary.com)", or "weather uses wttr.in". */
    val subtitle: String =
        if (service.name != null) "$script uses ${service.name} ($hosts)" else "$script uses $hosts"

    /**
     * The lines, in order: what the answers are (none for data), then the three that every service
     * has. A script that reaches no host has one line in their place, which says so.
     */
    val lines: List<Line> = listOfNotNull(
        when (service.content) {
            ScriptMeta.Content.AI -> Line(Kind.AI, "Answers are written by an AI and can be wrong.")
            ScriptMeta.Content.PEOPLE -> Line(Kind.PEOPLE, "Entries are written by people on the web and may be offensive.")
            ScriptMeta.Content.DATA -> null
        },
    ) + if (reachesNone) listOf(Line(Kind.SENT, LISTS_NONE)) else listOf(
        Line(Kind.NOT_MADE_BY, "Kolahal isn't made by or connected to $name."),
        Line(Kind.SHOWS, "What it shows comes from $name. It may be wrong or out of date: check anything important elsewhere."),
        Line(Kind.SENT, "What you type into this plugin is sent to $name, under ${if (named) "its" else "their"} terms and privacy policy."),
    )

    /** Its `@terms` address, or null. */
    val terms: String? = service.terms

    /**
     * The terms box's label: "Urban Dictionary terms", or "Terms" when there is no service to name (no `@service`,
     * and no host).
     */
    val termsLabel: String get() = if (service.name == null && reachesNone) "Terms" else "$name terms"

    /** The terms address as the box shows it, without `https://` and `www.`: `urbandictionary.com/tos.php`. */
    val termsShown: String? get() = terms?.removePrefix("https://")?.removePrefix("www.")?.trimEnd('/')

    /** What the script's access remembers once this is read ([ScriptMeta.Service.fingerprint]). */
    val fingerprint: String = service.fingerprint!!

    companion object {
        const val TITLE = "About this service"
        const val CANCEL = "Cancel"
        const val AGREE = "I understand"

        /** How `*` reads, here and under Internet on the script's page. */
        const val ANY = "any website you give it"

        /** What the lines call the service of a script with `@connects *` and no `@service`. */
        const val WEBSITES = "the websites you give it"

        /** How the hosts of a `@connects` line with no host read: it reaches none. */
        const val NONE = "no website"

        /** The line in place of the service's three, for a script whose `@connects` lists no host. */
        const val LISTS_NONE = "Its @connects line lists no website, so it can't reach any."

        /** [connects]' hosts as a person reads them: [ANY] when it has `*`. */
        fun hostsText(connects: ScriptMeta.Connects): String =
            if (connects.any) ANY else connects.hosts.joinToString(", ")

        /** The notice for the script [script] with [code], or null when it has no `@connects` line. */
        fun of(script: String, code: String): ServiceNotice? {
            val service = ScriptMeta.parse(code).service
            return if (service.connects.declared) ServiceNotice(script, service) else null
        }

        /**
         * Whether [code]'s notice must show before its access: it has `@connects`, and [seen], what
         * the script's access remembers ([com.mtwabpin.kolahal.data.Script.serviceSeen]), isn't the
         * fingerprint of its four lines now. Null [seen]: never read.
         */
        fun due(code: String, seen: String?): Boolean {
            val fingerprint = ScriptMeta.parse(code).service.fingerprint ?: return false
            return fingerprint != seen
        }
    }
}
