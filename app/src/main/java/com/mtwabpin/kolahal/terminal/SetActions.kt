// LAST_UPDATED: [2026-12-24 Thu 14:18]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.content.Context
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.script.AllOrNothing
import com.mtwabpin.kolahal.script.InstallConsent
import com.mtwabpin.kolahal.script.ScriptAccess
import com.mtwabpin.kolahal.script.ScriptCatalog
import com.mtwabpin.kolahal.script.ScriptSources
import com.mtwabpin.kolahal.script.SetPlan
import com.mtwabpin.kolahal.script.StarterSet
import com.mtwabpin.kolahal.shader.ShaderCatalog
import com.mtwabpin.kolahal.shader.ShaderSafety
import com.mtwabpin.kolahal.shader.ShaderStore
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.shader.SharedShader
import com.mtwabpin.kolahal.terminal.commands.reason
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Installs the starter sets of Get more ([StarterSet]). Each part is installed as its own Install does it
 * ([ScriptCatalog.install], [ShaderStore.install]), with the same checks; here they go in together, and Undo takes them back
 * together. The view model holds one as `setActions`.
 */
class SetActions(
    private val context: Context,
    private val scripts: ScriptActions,
    private val shaders: ShaderActions,
    private val host: ScriptActions.Host,
) {
    private val plugins = ScriptRepository.get(context)
    private val store by lazy { ShaderStore(context, scripts.scriptCatalog) }

    /** The files of one part: its code, and the text of each file a plugin brings, by name. */
    private class Files(val code: String, val brings: Map<String, String> = emptyMap())

    /** What was installed, as Undo needs it. */
    private sealed interface Put {
        class Plugin(val script: Script, val entry: ScriptCatalog.Entry) : Put
        class Shader(val name: String, val code: String) : Put
    }

    /** Downloads one part, once ([ScriptActions.sharedCode]), and checks it against the list. */
    private suspend fun fetch(e: ScriptSources.Listed): Files = when (e) {
        is ScriptCatalog.Entry -> Files(scripts.sharedScriptCode(e), scripts.sharedScriptFiles(e))
        is SharedShader -> Files(shaders.sharedCode(e))
        else -> error("${e.name} is no plugin and no shader")
    }

    /**
     * Downloads everything [plan] installs, and gives the code of each plugin, by its name: its sheet says from it what each
     * may do. Installing takes what is here now, so nobody waits, or loses the connection, after agreeing.
     */
    suspend fun download(plan: SetPlan): Map<String, String> {
        plan.shader?.let { fetch(it) }
        return plan.plugins.associate { it.name to fetch(it).code }
    }

    /**
     * Installs [set] as its sheet said ([agreed]): only what was named there, each plugin on and with what it asks for
     * allowed. The set's shader is turned on where [agreed] says so and none is in use by now.
     * - When a download or an install fails, nothing of the set stays, and the message says so.
     * - A plugin's files stay off, as it needs a folder for them: its card in the Plugins tab asks for one.
     * - The message offers Undo ([undo]).
     */
    fun install(set: StarterSet, agreed: SetPlan) {
        val keys = agreed.items.mapTo(HashSet()) { it.key }
        if (scripts.getting.value.any { it in keys }) return
        scripts.installing(keys) {
            val done = try {
                AllOrNothing.run(agreed.items, ::fetch, ::put) { takeBack(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // A lost connection has words of its own ([ScriptActions.installing]).
                if (e is IOException && ScriptCatalog.unreachable(e)) throw e
                throw IllegalStateException("${e.reason()}\nNothing of ${set.title} was installed", e)
            }
            val safety = ShaderSafety.get(context)
            val lastOn = safety.last
            val turnOn = agreed.use && shaders.inUse() == ShaderCatalog.OFF
            val why = if (turnOn) Shaders.use(context, set.shader.name) else null
            scripts.refreshScriptCaches()
            val commands = done.filterIsInstance<Put.Plugin>().filter { it.entry.command }.map { it.script.name }
            host.notice(
                listOfNotNull(
                    "Installed ${set.title}",
                    if (commands.isEmpty()) null else "Its ${if (commands.size == 1) "command" else "commands"}: ${named(commands)}",
                    why?.let { "The shader ${set.shader.name} isn't on: $it" },
                ).joinToString("\n"),
                undo = { undo(set, done, turnedOn = turnOn && why == null, lastOn) },
            )
        }
    }

    /** Installs one part. Throws, with nothing of it left, when that can't be. */
    private fun put(e: ScriptSources.Listed, files: Files): Put = when (e) {
        is ScriptCatalog.Entry -> Put.Plugin(putPlugin(e, files), e)
        is SharedShader -> {
            // Nobody agreed to a new version of one that came meanwhile.
            check(!Shaders.exists(e.name)) { "you have a shader named ${e.name} already" }
            store.install(e, files.code)
            Put.Shader(e.name, files.code)
        }

        else -> error("${e.name} is no plugin and no shader")
    }

    private fun putPlugin(e: ScriptCatalog.Entry, files: Files): Script {
        check(plugins.byName(e.name) == null) { "you have a plugin named ${e.name} already" }
        val consent = InstallConsent.of(e, files.code)
        val allow = consent?.uses.orEmpty().associateWith { !ScriptAccess.needsFolder(it) }
        try {
            return scripts.scriptCatalog.install(e, files.code, allow, serviceSeen = consent?.notice?.fingerprint, files = files.brings)
        } catch (failed: Exception) {
            // It may have failed after the plugin was made, as when its timers couldn't be set.
            plugins.byName(e.name)?.takeIf { it.code == files.code }?.let { plugins.delete(it.id) }
            throw failed
        }
    }

    /** Takes one part away again, as long as nobody changed it, its modules too. False when it stays. */
    private fun takeBack(put: Put): Boolean = when (put) {
        is Put.Plugin -> {
            val now = plugins.byId(put.script.id)
            val same = now != null && now.name == put.script.name && now.code == put.script.code && now.modules == put.script.modules
            if (same) plugins.delete(put.script.id)
            // Deleted by hand meanwhile, there is nothing that stays.
            same || now == null
        }

        is Put.Shader -> when (Shaders.source(context, put.name)) {
            null -> true
            // Photos picked for it earlier stay: it came from a list.
            put.code -> Shaders.remove(context, put.name)
            else -> false
        }
    }

    /**
     * Undo of [install]: takes back what [done] says was installed, and turns the set's shader off when it was [turnedOn] by it
     * and still is on. [lastOn]: the shader `shader on` turned on before. What was changed since stays, and the message names it.
     */
    private fun undo(set: StarterSet, done: List<Put>, turnedOn: Boolean, lastOn: String?) = host.io {
        if (turnedOn && shaders.inUse() == set.shader.name) {
            Config.get(context).set(Keys.SCREEN_SHADER, ShaderCatalog.OFF)
            ShaderSafety.get(context).last = lastOn
        }
        val kept = done.asReversed().filterNot(::takeBack).map { if (it is Put.Plugin) it.script.name else set.shader.name }
        scripts.refreshScriptCaches()
        val stays = when (kept.size) {
            0 -> ""
            1 -> "\nYou changed ${kept.single()}, so it stays"
            else -> "\nYou changed ${named(kept)}, so they stay"
        }
        host.notice("Removed ${set.title}$stays")
    }

    /**
     * Whether the tour and the empty tabs lead to the sets: nothing is installed yet, and kolahal-scripts' list has some. A
     * list that was never read counts as one that has, as nothing is downloaded for this.
     */
    suspend fun leadsToSets(): Boolean = withContext(Dispatchers.IO) {
        Lab.has(Lab.Feature.STARTER_SETS) && plugins.all().isEmpty() && Shaders.names.isEmpty() &&
            scripts.scriptCatalog.kept().first { it.source.builtIn }.let { it.readAt == null || it.sets.isNotEmpty() }
    }

    companion object {
        /** "a", "a and b", "a, b and c". */
        internal fun named(words: List<String>): String =
            if (words.size < 2) words.joinToString() else words.dropLast(1).joinToString() + " and " + words.last()
    }
}
