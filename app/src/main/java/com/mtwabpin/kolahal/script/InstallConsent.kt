// LAST_UPDATED: [2026-12-23 Wed 21:31]
// REVIEWED: no
package com.mtwabpin.kolahal.script

/**
 * What a person agrees to before the shared plugin [entry] is installed, on one sheet: Install on its row in Get plugins and
 * `plugin get <name>` ask it, once, and agreeing installs it switched on with all of it allowed. Whoever wants to choose
 * item by item installs from the plugin's page.
 * - It comes from the file ([code]), as what installing grants does, not from the list.
 * - A plugin of kolahal-scripts that has nothing to agree to has none ([of]): it installs at once.
 */
class InstallConsent private constructor(val entry: ScriptCatalog.Entry, val code: String) {
    /** What it may use, by its `@uses` line ([ScriptAccess] names). */
    val uses: List<String> = ScriptAccess.asksFor(code)

    /** About this service, for a plugin with `@connects`: its text is part of the sheet, whole. */
    val notice: ServiceNotice? = ServiceNotice.of(entry.name, code)

    /** The source it is from, when a person added that: Kolahal doesn't check its plugins, so it is always named. */
    val source: String? = entry.source.takeIf { it != ScriptCatalog.SOURCE }

    /** The button's words: there is something to allow, or not. */
    val confirm: String = if (uses.isEmpty() && notice == null) "Install" else "Allow and install"

    /** Agreeing allows each item. */
    val allow: Map<String, Boolean> get() = uses.associateWith { true }

    companion object {
        /** What to ask before installing [entry], whose file is [code]. Null when nothing needs a person's word. */
        fun of(entry: ScriptCatalog.Entry, code: String): InstallConsent? =
            InstallConsent(entry, code).takeIf { it.uses.isNotEmpty() || it.notice != null || it.source != null }
    }
}
