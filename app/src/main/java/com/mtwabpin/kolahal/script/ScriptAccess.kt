// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Context
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Script

/**
 * What a script may do, as the user set it. The user sets this with the script's Access switches in
 * the Scripts screen, or with `script allow|deny <name> <what>`. What a script may do comes from the
 * lines of its header and these switches, never from a search of its code. A search only decides whether
 * a switch is shown ([HEADER], posting notifications). There are four kinds of items:
 * - [ScriptMeta.USES]: the script declares them with `@uses`. Each is off until allowed. Switching
 *   a script on allows the ones not decided yet (the Scripts screen asks first, with everything on),
 *   but for its files, which are allowed only together with a folder you pick ([needsFolder]).
 *   If code from outside declares more, the new ones stay off.
 *   [INTERNET] is one of them. Its requests go only to the hosts its `@connects` lines list
 *   ([ScriptMeta.connects]). `commands` and `termux` bring it along ([ScriptMeta.withInternet]). A script
 *   from before the internet had to be declared may have it without the line ([KeptInternet]).
 * - [HEADER], pinned at the top: a script that sets a status line ([ScriptMeta.setsStatus]) shows it
 *   at the top of home only after you pin it (`script pin`, or its menus). No script pins itself.
 * - [WIDGET], on the widgets page: a script with a `@widget` line has it only while its widget is
 *   placed there. Kolahal sets it from the placed list ([com.mtwabpin.kolahal.widgets.WidgetHost.syncAccess]),
 *   and nothing else does: the list is the truth, and the item is its copy ([following]).
 *   While it is off, `widget.show` stores nothing.
 * - Each `@on` event: on unless switched off.
 * When an item is off, the script gets an empty answer where that is honest (no apps, no
 * notifications, no clipboard, no todos, notes, reminders, events or feed items). Where it isn't
 * honest (the internet, Termux, a screen of its own, its files, the wallpaper, adding an item), the run stops.
 * Posting notifications has its own switch ([com.mtwabpin.kolahal.data.Script.notify]). It is shown
 * for a script that calls `notify` ([ScriptMeta.postsNotifications]).
 */
object ScriptAccess {
    /** What a plugin with a `@share` line says of it. It is no switch: you choose the plugin at each share ([PluginShare]). */
    const val SHARE_HELP = "Gets what you share with it"

    const val INTERNET = "internet"
    const val HEADER = "header"

    /** Shows the pinned header again, while `header.pinned` is off. */
    const val SHOW_PINNED = "config set header.pinned on"

    /** Hint lines under "pinned to the top" while the pinned header is off: why nothing shows, and what shows it. */
    const val PINNED_HIDDEN = "\nThe pinned header is off, so it doesn't show\n'$SHOW_PINNED' turns it on"

    /** Its widget is placed on the widgets page. Off until you place it there. */
    const val WIDGET = "widget"

    /**
     * What a shared script asks for, named before it is installed ([InstallConsent]): what it declares with
     * `@uses`. Empty when it declares nothing. (Pinning is off until you pin, and events only start runs.)
     */
    fun asksFor(code: String): List<String> = ScriptMeta.parse(code).uses.toList()

    /**
     * Everything a script with [code] can be switched for, in display order: the internet, pinning when its code sets
     * a status line, its widget, what else it declares, and its events. [keepsInternet] is [Script.keepsInternet].
     * [modules] ([Script.modules]) count for the status line alone: a header line in a module declares nothing.
     */
    fun items(code: String, keepsInternet: Boolean = false, modules: Map<String, String> = emptyMap()): List<String> {
        val parsed = ScriptMeta.parse(code, modules)
        val declared = declared(code, keepsInternet)
        return listOfNotNull(
            INTERNET.takeIf { it in declared },
            HEADER.takeIf { parsed.setsStatus },
            WIDGET.takeIf { parsed.widget != null },
        ) + (declared - INTERNET) + parsed.events
    }

    /** What a script with [code] may be allowed: its `@uses` names, and the internet when it [keepsInternet] without the line. */
    private fun declared(code: String, keepsInternet: Boolean): Set<String> =
        ScriptMeta.parse(code).uses.let { if (keepsInternet) it + INTERNET else it }

    /**
     * The items a user switches by hand: the script's sheet and card, `script access` and
     * `script allow|deny`. [WIDGET] isn't one: placing the widget turns it on, and removing it turns
     * it off ([com.mtwabpin.kolahal.widgets.WidgetHost.placeScript]).
     */
    fun switchable(code: String, keepsInternet: Boolean = false, modules: Map<String, String> = emptyMap()): List<String> =
        items(code, keepsInternet, modules) - WIDGET

    /** [switchable] of the script [s]. */
    fun switchable(s: Script): List<String> = switchable(s.code, s.keepsInternet, s.modules)

    fun label(item: String): String = when (item) {
        INTERNET -> "Internet"
        HEADER -> "Pinned at the top"
        WIDGET -> "On the widgets page"
        "notifications" -> "Your notifications"
        "apps" -> "Your app list"
        "clipboard" -> "Clipboard"
        "commands" -> "Run commands"
        "dnd" -> "Do Not Disturb"
        "work" -> "Work profile"
        "todos" -> "Your to-dos"
        "notes" -> "Your notes"
        "reminders" -> "Your reminders"
        "calendar" -> "Your calendar"
        "feeds" -> "Your feeds"
        "usage" -> "Your app usage"
        "tty" -> "Full screen"
        "effects" -> "Effects"
        "termux" -> "Run commands in Termux"
        "backup" -> "Your full backup"
        PlannedRuns.USES -> "Choose when it runs"
        PluginFolders.USES -> "A folder for its files"
        PluginWallpaper.USES -> "Change your wallpaper"
        PluginItems.USES -> "Add todos, notes and reminders"
        else -> "Runs on $item"
    }

    fun help(item: String): String = when (item) {
        INTERNET -> "Web requests, feeds and pictures to the hosts its @connects lists, links in its output, and links it opens; when off, a run that needs a request or opens a link stops"
        HEADER -> "Its status line at the top of home, in turns with what's playing and other pinned plugins; when off, it shows in its card and in status"
        WIDGET -> "Its widget on the widgets page, on while the widget is placed there; when off, what it shows is not stored"
        "notifications" -> "Reads your recent notifications; when off, it sees none"
        "apps" -> "Lists your installed apps; when off, it sees none"
        "clipboard" -> "Reads and sets the clipboard; when off, it can't"
        "commands" -> "Runs terminal commands and other plugins when you start it, from the prompt or with a tap on its widget, page or buttons; when off, it can't"
        "dnd" -> "Reads and turns Do Not Disturb on and off; when off, it can't"
        "work" -> "Reads, pauses and resumes the work profile; when off, it can't"
        "todos" -> "Reads your to-do list, and marks to-dos done or open; when off, it sees none and changes none"
        "notes" -> "Reads your notes; when off, it sees none"
        "reminders" -> "Reads your reminders; when off, it sees none"
        "calendar" -> "Reads the events of the next days from the phone's calendar; when off, it sees none"
        "feeds" -> "Reads the unread items of the feeds you follow; when off, it sees none"
        "usage" -> "Reads your screen time per app, your data use and the apps you don't open; when off, it sees none"
        "tty" -> "Draws on the whole of home when you start it, and reads your taps and keys there until it closes; when off, it can't"
        "effects" -> "Plays a one-off shader, such as hearts, over home for some seconds; when off, it plays none"
        "termux" -> "Runs shell commands in Termux and reads their output, which can hold your Termux files; when off, it can't"
        "backup" -> "Reads a full backup, everything Export everything saves; when off, a run that asks for it stops"
        PlannedRuns.USES -> "Sets its own next runs, such as 10 minutes before a match; when off, those waiting are cancelled and it can't set any"
        PluginFolders.USES -> "Saves, reads and deletes files in one folder you pick; when off, a run that needs it stops"
        PluginWallpaper.USES -> "Sets a picture as the wallpaper of the home screen, the lock screen or both, which Android can't undo; when off, a run that asks for it stops"
        PluginItems.USES -> "Adds todos, notes and reminders, and can't read, change or delete those you have; when off, a run that adds one stops"
        "vpn" -> "Runs when a VPN goes on or off (@on vpn)"
        else -> EventTable.row(item)?.let { row ->
            "Runs when ${row.happens}" + row.uses?.let { ", with ${label(it)} allowed" }.orEmpty() + " (@on $item)"
        } ?: "Runs when this happens (@on $item)"
    }

    /**
     * The help of [INTERNET] on the page of the script with [code]: [help] with its hosts in place of
     * the words about `@connects`, and `*` read as "any website you give it" ([ServiceNotice.hostsText]).
     * A script without a `@connects` line reaches any address, which reads as such, with no nudge.
     * A script with `@uses termux` adds its Termux commands, which reach any website.
     */
    fun internetHelp(code: String): String {
        val parsed = ScriptMeta.parse(code)
        val hosts = ServiceNotice.hostsText(parsed.connects)
        if (HostApi.TERMUX !in parsed.uses) return help(INTERNET).replace("the hosts its @connects lists", hosts)
        val requests = if (hosts.isEmpty()) "" else "web requests, feeds and pictures to $hosts, "
        return ("${requests}links in its output, links it opens, and Termux commands, which reach any website; " +
            "when off, a run that needs a request, opens a link or runs a Termux command stops")
            .replaceFirstChar { it.uppercase() }
    }

    /**
     * The hosts on the card of the script with [code], under its Internet pill: "Internet: api.github.com",
     * or "Internet: any website you give it" for a script without `@connects`. A script with `@connects`
     * and `@uses termux` adds [THROUGH_TERMUX]: "Internet: api.github.com, any website through Termux".
     */
    fun internetHosts(code: String): String {
        val parsed = ScriptMeta.parse(code)
        val hosts = listOf(ServiceNotice.hostsText(parsed.connects)).filter { it.isNotEmpty() } +
            listOfNotNull(THROUGH_TERMUX.takeIf { HostApi.TERMUX in parsed.uses && !parsed.connects.any })
        return "Internet: " + hosts.joinToString(", ").ifEmpty { "no hosts" }
    }

    /** What a script with `@uses termux` reaches through Termux, under its Internet pill. */
    const val THROUGH_TERMUX = "any website through Termux"

    /**
     * Logs that [name] was switched off because an update changed its service lines, with a tap
     * that shows About this service and turns it on (`script on`).
     */
    fun askToReadService(context: Context, name: String) {
        LogRepository.get(context).add(
            LogKind.INFO,
            "$name: turned off\nAn update changed its @connects, @service, @terms or @content\nTap to read About this service and turn it on",
            name,
            LogContext.of(LogContext.RUN to "plugin on $name", LogContext.COPY to "plugin on $name"),
        )
    }

    /**
     * Logs that [name] stays off when a timer is set, because its About this service is unread, with
     * a tap that shows it and turns it on (`script on`). The timer starts once it is on.
     */
    fun askToReadServiceFirst(context: Context, name: String) {
        LogRepository.get(context).add(
            LogKind.INFO,
            "$name: still off\nThe timer starts once it is on\nTap to read About this service and turn it on",
            name,
            LogContext.of(LogContext.RUN to "plugin on $name", LogContext.COPY to "plugin on $name"),
        )
    }

    /**
     * Logs that [name] was switched off because an update removed its `@connects` line, so that it
     * may reach any website, with a tap that turns it on (`script on`). Turning it on is the consent:
     * without the line there is no About this service to show.
     */
    fun askToTurnOnWithoutConnects(context: Context, name: String) {
        LogRepository.get(context).add(
            LogKind.INFO,
            "$name: turned off\nAn update removed its @connects line\nIt no longer lists the sites it reaches, so it may reach any website\nTap to turn it on",
            name,
            LogContext.of(LogContext.RUN to "plugin on $name", LogContext.COPY to "plugin on $name"),
        )
    }

    /**
     * The help of the notification event for a script whose `@on notification` names apps
     * ([ScriptMeta.notificationApps]): [apps] are their names, or their packages when not installed.
     */
    fun notificationHelp(apps: List<String>): String =
        if (apps.isEmpty()) "Runs for no app: its @on notification line names no package"
        else "Runs on notifications from ${apps.joinToString(", ")} (@on notification)"

    /**
     * The first line of the notification event on a script's sheet when its `@on notification` names
     * apps. A line for each app follows it, with its icon when installed.
     */
    const val NOTIFICATIONS_FROM_APPS = "Runs on notifications from these apps (@on notification)"

    /**
     * A script's access. It combines what its header declares and what the user decided. [HEADER] is off
     * until pinned, and [WIDGET] is off until its widget is placed: [widget] says that it has a `@widget` line.
     */
    class Grants(
        val declared: Set<String>,
        private val values: Map<String, Boolean>,
        private val widget: Boolean = false,
    ) {
        fun allows(item: String): Boolean = when (item) {
            in ScriptMeta.USES -> item in declared && values[item] == true
            // Their own cases: the last one would make them "on unless switched off".
            HEADER -> values[item] == true
            WIDGET -> widget && values[item] == true
            else -> values[item] != false
        }

        /**
         * Whether [event] runs the script: its switch is on, and so is the `@uses` item it needs, if it tells about your
         * data ([ScriptMeta.EVENT_USES]).
         */
        fun runsOn(event: String): Boolean = allows(event) && ScriptMeta.EVENT_USES[event]?.let(::allows) != false

        /** The same declared items with the switches [now], for a run that goes on while you change them. */
        fun with(now: Map<String, Boolean>) = Grants(declared, now, widget)

        /** Items that are declared but not yet allowed or switched off. Switching the script on asks for these. */
        val undecided: List<String> get() = declared.filter { it !in values }
    }

    fun grants(code: String, values: Map<String, Boolean>, keepsInternet: Boolean = false) =
        Grants(declared(code, keepsInternet), values, ScriptMeta.parse(code).widget != null)

    /** A private item: the words the warning names it by, after "your" ([what]), and why it counts ([why]). */
    class Reads(val what: String, val why: String)

    /**
     * What a script can read about you. With [INTERNET] on as well, it can send that off the phone, so
     * the script's page, its card, the dialogs that grant access and `script access` warn of the pair
     * ([privateWithInternet], [warning]). They warn and block nothing.
     * - [INTERNET] is the access itself: a script with `@connects *` reaches every address.
     * - Each access is here or in [NOT_PRIVATE], with why (ScriptPrivacyTest fails on one in neither).
     */
    val PRIVATE: Map<String, Reads> = linkedMapOf(
        "notifications" to Reads("notifications", "The text of the notifications you get from every app: messages, mail, sign-in codes"),
        "clipboard" to Reads("clipboard", "What you copied last, which may be a password, an address or a message"),
        "apps" to Reads("app list", "The apps you installed, which can tell your bank, your health and your habits"),
        "work" to Reads("work profile status", "Whether you have a work profile, and when you pause it"),
        "todos" to Reads("to-dos", "Your own list, in your words"),
        "notes" to Reads("notes", "Your own notes, in your words"),
        "reminders" to Reads("reminders", "What you set to be reminded of, and when"),
        "calendar" to Reads("calendar", "Your events: where you will be, when and with whom"),
        "feeds" to Reads("feeds", "The sites you follow, and what you haven't read"),
        "usage" to Reads("app usage", "Your screen time per app, your data use and the apps you don't open"),
        "termux" to Reads("Termux files", "A command in Termux reads its files, and the shared storage when Termux has it, and the plugin gets the output"),
        // What Backup.text holds (data/Backup.kt, data/FullBackup.kt). Notification and call lines, secrets and
        // 2FA codes never go into a backup, so a plugin can't get them this way either.
        "backup" to Reads(
            "full backup",
            "Everything Export everything saves: your notes, to-dos, reminders, the log (without its notification and call lines), " +
                "the feeds you follow, your settings, which apps you open and when, and what every other plugin saved, which a plugin can't read otherwise. " +
                "Plugin secrets and 2FA codes stay out",
        ),
        // "files" alone would read as all of them: it is one folder, but one you pick, with whatever is in it.
        PluginFolders.USES to Reads("files in its folder", "The folder you pick may hold files of your own, and it can read each one"),
    )

    /** The accesses that read nothing about you, with why. Each access is here or in [PRIVATE]. */
    val NOT_PRIVATE: Map<String, String> = linkedMapOf(
        INTERNET to "The way out, not data: the warning is about it together with a private item",
        HEADER to "Shows its own status line at the top of home; reads nothing",
        WIDGET to "Shows its own widget on the widgets page; reads nothing",
        "notify" to "Posts notifications to you; reads none",
        "commands" to "Runs commands as typed; launcher.run answers only true or false, so no output comes back",
        "dnd" to "A setting of the phone (off, priority, alarms or none), not data about you",
        "tty" to "Draws a screen of its own; the taps and keys it reads are the ones you give it there",
        "effects" to "Plays a shader over home; reads nothing",
        PlannedRuns.USES to "Sets when it runs next; the event carries only what it set itself",
        PluginWallpaper.USES to "Sets a picture as the wallpaper; it can't read the one you have",
        PluginItems.USES to "Adds todos, notes and reminders; it gets the new one's id and reads none",
        "unlock" to "Starts a run when you unlock the phone; the event carries nothing",
        "charger" to "Starts a run on charging; the event carries the battery level",
        "unplug" to "Starts a run when unplugged; the event carries the battery level",
        "wifi" to "Starts a run on Wi-Fi; the event carries no network name",
        "offline" to "Starts a run when the phone goes offline; the event carries nothing",
        "vpn" to "Starts a run when a VPN goes on or off; the event carries which, and no name",
        "notification" to "Starts a run on a notification, and only with notifications allowed: that item is the private one",
        "boot" to "Starts a run after a restart; the event carries the uptime",
        "headset" to "Starts a run when a headset connects; the event carries its kind and name",
        "battery" to "Starts a run when the battery gets low or is fine again; the event carries its level",
        "screen-off" to "Starts a run when the screen goes off; the event carries nothing",
        EventTable.DND to "Starts a run when Do Not Disturb goes on or off; the event carries which",
        EventTable.RINGER to "Starts a run when the ringer changes; the event carries its mode",
        "power-saver" to "Starts a run when power saving goes on or off; the event carries which",
        "airplane" to "Starts a run when airplane mode goes on or off; the event carries which",
        "theme" to "Starts a run when the phone's dark theme goes on or off; the event carries which",
        "alarm" to "Starts a run when the next alarm changes; the event carries its time, and no name",
        EventTable.TODO to "Starts a run when a todo is done, and only with todos allowed: that item is the private one",
        EventTable.REMINDER to "Starts a run when a reminder is due, and only with reminders allowed: that item is the private one",
    )

    /**
     * The private items ([PRIVATE]) that [grants] allow, when they allow [INTERNET] too: what the
     * script can read and send off the phone. Empty without the internet, or without a private item.
     * What counts is what is switched on now, not what the code declares.
     */
    fun privateWithInternet(grants: Grants): List<String> =
        if (grants.allows(INTERNET)) PRIVATE.keys.filter(grants::allows) else emptyList()

    /**
     * The same for [items] as if each one were allowed: what a dialog or a line is about to allow,
     * with what the script has on already.
     */
    fun privateWithInternet(items: Collection<String>): List<String> =
        if (INTERNET in items) PRIVATE.keys.filter { it in items } else emptyList()

    /** "can read your notifications and use the internet": what the [items] of [privateWithInternet] let a script do. */
    fun canRead(items: List<String>): String {
        val names = items.map { PRIVATE[it]?.what ?: it }
        val list =
            if (names.size == 1) names[0] else names.dropLast(1).joinToString(", ") + " and " + names.last()
        return "can read your $list" + (if (names.size > 1) ", and" else " and") + " use the internet"
    }

    /** What to do about the pair, after what the script can do. */
    const val TRUST = "Only allow both for a plugin you trust"

    /** The pair's name: the filter that finds such scripts, and their tag in `script ls`. */
    const val PAIR_NAME = "Internet and private data"

    /**
     * The line on a script's page, on its open card and in the dialogs that grant access. Null when
     * [items] ([privateWithInternet]) is empty: "This script can read your notifications and use the
     * internet. Only allow both for a script you trust."
     */
    fun warning(items: List<String>): String? =
        if (items.isEmpty()) null else "This plugin ${canRead(items)}. $TRUST."

    /** The same as hint lines, under a log line about the script. Empty when [items] is empty. */
    fun warningHint(items: List<String>): String =
        if (items.isEmpty()) "" else "\nIt ${canRead(items)}\n$TRUST"

    /**
     * Whether [items] still need the access dialog. About this service comes before it and lists the websites that the
     * script reaches, so I understand there ([seen] isn't null) answers for the internet too. The dialog shows when the
     * script asks for anything else, or [has] something private on already: then the two together are worth the question.
     */
    fun asksAfterNotice(items: Collection<String>, seen: String?, has: Collection<String> = emptyList()): Boolean =
        items.any { it != INTERNET } || items.isNotEmpty() && (seen == null || has.any { it in PRIVATE })

    /** Whether [item] is never allowed by itself, only together with a folder that you pick ([PluginFolders]). */
    fun needsFolder(item: String): Boolean = item == PluginFolders.USES

    /**
     * [values], plus everything [code] declares that nobody has decided yet, set to allowed, and the internet when it
     * [keepsInternet] without the line. What needs a folder first ([needsFolder]) stays undecided.
     */
    fun allowUndecided(code: String, values: Map<String, Boolean>, keepsInternet: Boolean = false): Map<String, Boolean> =
        values + declared(code, keepsInternet).filter { it !in values && !needsFolder(it) }.associateWith { true }

    /**
     * What new code does to a script's access: its [access] then, whether it still [keepsInternet] without the
     * line ([KeptInternet]), and what the new code [asks] for that the old one didn't, in the order it is shown.
     */
    class Changed(val access: Map<String, Boolean>, val keepsInternet: Boolean, val asks: List<String> = emptyList())

    /**
     * [code] is saved over the code of [s]: yours from the editor ([byUser]), or an update from elsewhere. The rules are
     * [com.mtwabpin.kolahal.data.ScriptRepository.saveCode]'s.
     */
    internal fun saved(s: Script, code: String, byUser: Boolean): Changed {
        val keepsInternet = s.keepsInternet && code == s.code && KeptInternet.mayKeep(code)
        val declared = items(code, keepsInternet).toSet()
        val kept = s.access.filter { (item, on) -> !on || item in declared || item == HEADER || item == WIDGET }
        val newUses = ScriptMeta.uses(code) - ScriptMeta.uses(s.code) - kept.keys
        val newEvents = ScriptMeta.events(code) - ScriptMeta.events(s.code).toSet() - kept.keys
        val access = when {
            !byUser -> kept + newEvents.associateWith { false }
            s.enabled -> kept + newUses.filterNot(::needsFolder).associateWith { true }
            else -> kept
        }
        return Changed(access, keepsInternet, newUses.toList() + newEvents)
    }

    /**
     * [code] from a file, a folder or a backup takes the place of the code of [s]. What was allowed is undecided again,
     * and what you switched off stays off. The rules are [com.mtwabpin.kolahal.data.ScriptRepository.replaceCode]'s.
     */
    internal fun replaced(s: Script, code: String, keepsInternet: Boolean): Changed = Changed(
        s.access.filter { (item, on) -> !on || item == WIDGET },
        (keepsInternet || (s.keepsInternet && code == s.code)) && KeptInternet.mayKeep(code),
    )

    /**
     * [values] with the [WIDGET] item as the placed list says: on while the script's widget is on the
     * widgets page ([placed]), off when it is not. Null when it says so already: then nothing is written.
     * - A script whose widget was never placed gets no item. A missing item is off.
     * - Only this sets the item ([com.mtwabpin.kolahal.data.ScriptRepository.setWidgetPlaced]). It
     *   changes the access as stored at that moment, so a switch set beside it is kept.
     */
    fun following(values: Map<String, Boolean>, placed: Boolean): Map<String, Boolean>? =
        if ((values[WIDGET] == true) == placed) null else values + (WIDGET to placed)

    /**
     * [values] with the [WIDGET] item as it is in [now], the access stored at this moment. For a
     * write that puts back an older copy of the access (undo after an update): the widget may have
     * been placed or removed since the copy was taken, and the placed list decides the item.
     */
    fun keepingWidget(
        values: Map<String, Boolean>,
        now: Map<String, Boolean>
    ): Map<String, Boolean> =
        values - WIDGET + listOfNotNull(now[WIDGET]?.let { WIDGET to it })

    fun parse(raw: String?): Map<String, Boolean> =
        (raw?.let { runCatching { Json.parse(it) as? Map<*, *> }.getOrNull() }).orEmpty()
            .mapNotNull { (k, v) -> (v as? Boolean)?.let { k.toString() to it } }.toMap()

    fun encode(values: Map<String, Boolean>): String? =
        values.takeIf { it.isNotEmpty() }?.let(Json::stringify)

    /**
     * For a switched-on script, logs a line for each `@secret` that has no usable value. The line asks
     * the user to set it. A value that was set for other sites than the ones the line names now must
     * be set again.
     */
    fun askForSecrets(context: Context, s: Script) {
        if (!s.enabled) return
        val store = SecretStore(context)
        for (d in ScriptMeta.secrets(s.code)) {
            if (store.isSet(s.name, d)) continue
            val text =
                if (store.hostsChanged(s.name, d)) "${s.name}: set ${d.name} again\nIt now goes to ${d.hosts.joinToString()}\nTap to set it again"
                else "${s.name} needs ${d.name}" + (if (d.desc.isBlank()) "" else "\n${d.desc}") + "\nTap to set it"
            LogRepository.get(context).add(
                LogKind.INFO,
                text,
                s.name,
                LogContext.of(LogContext.RUN to "plugin secret ${s.name} ${d.name}")
            )
        }
    }

    /**
     * For a script switched on without the user's approval of what it declares (for example a timer
     * set in its sheet, or an import). Undecided items stay off, and a line asks the user to allow them.
     */
    fun askForNew(context: Context, s: Script) {
        askForSecrets(context, s)
        if (s.enabled) askToAllow(context, s.name, s.grants.undecided)
    }

    /**
     * Logs "[name] requests [items]" and "Tap to allow" under it. One tap allows them all. [what] is the
     * verb in the line. When allowing them gives the script the internet together with private data
     * ([privateWithInternet]), the line says so before the tap ([warningHint]).
     */
    fun askToAllow(context: Context, name: String, items: List<String>, what: String = "requests") {
        if (items.isEmpty()) return
        val grants = com.mtwabpin.kolahal.data.ScriptRepository.get(context).byName(name)?.grants
        val pair = grants?.let { g ->
            privateWithInternet(items + (PRIVATE.keys + INTERNET).filter(g::allows))
        }.orEmpty().takeIf { p -> items.any { it == INTERNET || it in p } }.orEmpty()
        LogRepository.get(context).add(
            LogKind.INFO, "$name $what ${items.joinToString(", ")}\nTap to allow" + warningHint(pair), name,
            LogContext.of(LogContext.RUN to "plugin allow $name ${items.joinToString(" ")}"),
        )
    }
}
