// REVIEWED: no
package com.mtwabpin.kolahal.ui.scripts

import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.script.ScriptCatalog
import com.mtwabpin.kolahal.script.ScriptCatalog.State
import com.mtwabpin.kolahal.script.ScriptSources
import com.mtwabpin.kolahal.shader.ShaderFit
import com.mtwabpin.kolahal.shader.ShaderSurface
import com.mtwabpin.kolahal.shader.SharedShader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What Get more shows: its rows, its chips and its words ([GetMoreList], [sharedList]), and the row labels. */
class GetMoreListTest {
    private fun plugin(name: String, vararg tags: String) = ScriptCatalog.Entry(
        name, ScriptLang.LUA, "scripts/$name/$name.lua", name, "", "", "1.0", tags.toList(), uses = emptyList(),
        on = emptyList(), command = false, every = null, at = emptyList(), requires = null, sha256 = "0".repeat(64),
    )

    private fun shader(
        name: String, vararg tags: String, animated: Boolean = true, once: Boolean = false,
        suits: Map<ShaderSurface, ShaderFit> = emptyMap(),
    ) = SharedShader(
        name, "shaders/$name/$name.agsl", name, "", "", "1.0", "MIT", tags.toList(), animated, null, "0".repeat(64),
        suits = suits, once = once,
    )

    private val notInstalled = SharedState(State.NOT_INSTALLED)
    private val installed = SharedState(State.INSTALLED)
    private val update = SharedState(State.UPDATE_AVAILABLE)
    private val edited = SharedState(State.MODIFIED)
    private val fromOther = SharedState(State.NAME_TAKEN, takenBy = "gsowner/gsscripts")
    private val taken = SharedState(State.NAME_TAKEN)
    private val newer = SharedState(State.NEEDS_NEWER)

    private val tide = plugin("tide", "sea", "weather")
    private val joke = plugin("joke", "fun")
    private val waves = shader("waves", "sea")
    private val rain = shader("rain", "weather", "sea")
    private val all = listOf(joke, rain, tide, waves)

    private val plugins = SharedFilters(SharedKind.PLUGIN)
    private val shaders = SharedFilters(SharedKind.SHADER)

    /** The list with [states] by name; the others aren't installed. */
    private fun list(
        of: List<ScriptSources.Listed> = all,
        query: String = "",
        ready: Boolean = true,
        states: Map<ScriptSources.Listed, SharedState> = emptyMap(),
    ) = GetMoreList(of, if (ready) of.associate { it.key to (states[it] ?: notInstalled) } else emptyMap(), ready, query)

    private fun GetMoreList.labels(filters: SharedFilters) = chips(filters).map { it.label }
    private fun GetMoreList.names(filters: SharedFilters) = shown(filters).map { it.name }

    /** What a tap on the chip [id] leaves. */
    private fun GetMoreList.tap(filters: SharedFilters, id: String) = chips(filters).single { it.id == id }.tap

    // ---- the kinds ---------------------------------------------------------------------------

    /** Plugins or Shaders, or neither for both; a tap on the one that is on turns it off. */
    @Test
    fun theKindsExcludeEachOther() {
        val list = list()
        assertEquals(listOf("joke", "tide"), list.names(plugins))
        assertEquals(listOf("rain", "waves"), list.names(shaders))
        assertEquals(listOf("joke", "rain", "tide", "waves"), list.names(SharedFilters()))
        assertEquals(shaders, list.tap(plugins, "SHADER"))
        assertEquals(SharedFilters(), list.tap(plugins, "PLUGIN"))
        assertEquals(listOf("PLUGIN"), list.chips(plugins).filter { it.on }.map { it.id })
    }

    /** The kinds stay with nothing to show; every other chip that would show nothing is left out. */
    @Test
    fun onlyTheKindsStayAtNothing() {
        assertEquals(listOf("Plugins · 1", "Shaders · 0"), list(listOf(joke)).labels(plugins))
        assertEquals(listOf("Plugins · 0", "Shaders · 0"), list(query = "zzqx").labels(SharedFilters()))
    }

    /** Another kind keeps the other filters, but for a tag that none of it has. */
    @Test
    fun anotherKindDropsTheTagsItDoesNotHave() {
        val list = list()
        assertEquals(
            SharedFilters(SharedKind.SHADER, SharedFilter.INSTALLED, listOf("tag:sea")),
            list.tap(SharedFilters(SharedKind.PLUGIN, SharedFilter.INSTALLED, listOf("tag:sea", "tag:fun")), "SHADER"),
        )
        assertEquals(plugins, list.tap(shaders.copy(tags = listOf("animated")), "PLUGIN"))
    }

    // ---- where each stands -------------------------------------------------------------------

    /** Each count is what the list has with that chip on beside the others, the search too. */
    @Test
    fun theCountsFollowTheOtherFilters() {
        val states = mapOf(joke to installed, rain to update)
        val list = list(states = states)
        assertEquals(
            listOf("Plugins · 2", "Shaders · 2", "Installed · 2", "Updates · 1", "Not installed · 2"),
            list.labels(SharedFilters()).take(5)
        )
        assertEquals(listOf("Plugins · 2", "Shaders · 2", "Installed · 1", "Not installed · 1"), list.labels(plugins).take(4))
        assertEquals(
            listOf("Plugins · 0", "Shaders · 1", "Installed · 1", "Updates · 1", "Not installed · 1"),
            list.labels(shaders.copy(standing = SharedFilter.UPDATES)).take(5)
        )
        assertEquals(listOf("Plugins · 1", "Shaders · 0", "Installed · 1"), list(query = "joke", states = states).labels(plugins))
    }

    /** Not installed isn't offered while nothing is installed: it is the whole list. One that is on stays, to be turned off. */
    @Test
    fun aChipThatIsOnStays() {
        assertFalse(list().chips(SharedFilters()).any { it.id == "NOT_INSTALLED" })
        val on = plugins.copy(standing = SharedFilter.UPDATES)
        assertEquals("Updates · 0", list(states = mapOf(rain to update)).labels(on).single { it.startsWith("Updates") })
        assertEquals(plugins, list(states = mapOf(rain to update)).tap(on, "UPDATES"))
    }

    /** Before the states are read, a chip that is on has no count, and the rows it had stay. */
    @Test
    fun untilTheStatesAreReadTheRowsStay() {
        val on = SharedFilters(standing = SharedFilter.INSTALLED)
        val list = list(ready = false)
        assertEquals(listOf("Plugins", "Shaders", "Installed"), list.labels(on).take(3))
        assertEquals(on, list.settled(on))
        assertEquals(listOf(rain), list.shown(on, also = listOf(rain.key)))
    }

    /** Installed keeps every one with a copy, its name installed from another source too; a name taken otherwise isn't one. */
    @Test
    fun installedKeepsEveryCopy() {
        listOf(installed, update, edited, fromOther).forEach { assertTrue("$it", SharedFilter.INSTALLED.keeps(it)) }
        listOf(taken, notInstalled, newer, null).forEach { assertFalse("$it", SharedFilter.INSTALLED.keeps(it)) }
    }

    @Test
    fun updatesKeepsOnlyThoseWithOne() {
        assertTrue(SharedFilter.UPDATES.keeps(update))
        listOf(installed, edited, fromOther, taken, notInstalled, newer, null)
            .forEach { assertFalse("$it", SharedFilter.UPDATES.keeps(it)) }
    }

    /** Not installed keeps what Installed doesn't, once its state is read. */
    @Test
    fun notInstalledKeepsTheRest() {
        listOf(notInstalled, taken, newer).forEach { assertTrue("$it", SharedFilter.NOT_INSTALLED.keeps(it)) }
        listOf(installed, update, edited, fromOther, null).forEach { assertFalse("$it", SharedFilter.NOT_INSTALLED.keeps(it)) }
    }

    /** After the last update is installed, Updates turns off. With one left of the other kind it stays. */
    @Test
    fun aFilterThatNothingMeetsTurnsOff() {
        val on = plugins.copy(standing = SharedFilter.UPDATES)
        assertEquals(plugins, list(states = mapOf(tide to installed)).settled(on))
        assertEquals(on, list(states = mapOf(rain to update)).settled(on))
        assertEquals("a search changes nothing", on, list(query = "zzqx", states = mapOf(rain to update)).settled(on))
    }

    // ---- what they are -----------------------------------------------------------------------

    /** What every one of the kind is, or none, has no chip; a tag needs two, and the commonest come first. */
    @Test
    fun onlyTagsThatNarrowTheListShow() {
        val good = mapOf(ShaderSurface.LIGHT to ShaderFit.GOOD)
        val some = listOf(
            shader("earth", "space", "planet", suits = mapOf(ShaderSurface.LIGHT to ShaderFit.POOR)),
            shader("jupiter", "Space", "planet", "clouds", suits = good),
            shader("watch", "gears"),
            shader("wheel", "gears", "space"),
        )
        fun tags(of: List<ScriptSources.Listed>, vararg on: String) = list(of).labels(shaders.copy(tags = on.toList())).drop(2)
        assertEquals(listOf("Light theme · 1", "Space · 3", "Gears · 2", "Planet · 2"), tags(some))
        assertEquals(
            listOf("Still · 1", "Animated · 1", "One-off · 1"),
            tags(listOf(shader("still", animated = false), shader("pop", once = true)))
        )
        assertEquals(emptyList<String>(), tags(some.take(1)))
        // All that are on must match, and one that is on stays.
        assertEquals(listOf("Space · 1", "Gears · 2"), tags(some, "tag:gears"))
        assertEquals(listOf("Gears · 0", "Planet · 0"), tags(some, "tag:gears", "tag:planet"))
        assertEquals(listOf("wheel"), list(some).names(shaders.copy(tags = listOf("tag:gears", "tag:space"))))
    }

    /** Plugins have tags as shaders do; what only a shader can be isn't offered for them. */
    @Test
    fun theTagsAreThoseOfTheKind() {
        val more = all + plugin("moon", "sea")
        assertEquals(listOf("Plugins · 3", "Shaders · 2", "Sea · 2"), list(more).labels(plugins))
        assertEquals(
            listOf("Plugins · 3", "Shaders · 2", "Animated · 2", "Sea · 4", "Weather · 2"),
            list(more).labels(SharedFilters())
        )
    }

    @Test
    fun onlyTheCommonestTagsShow() {
        val many = (0..12).flatMap { t -> listOf(shader("a$t", "t%02d".format(t)), shader("b$t", "t%02d".format(t))) }
        assertEquals((0..7).map { "T%02d · 2".format(it) }, list(many).labels(shaders).drop(2))
        assertEquals("T12 · 2", list(many).labels(shaders.copy(tags = listOf("tag:t12"))).last())
    }

    // ---- the search --------------------------------------------------------------------------

    /** The search looks through what the filters show, and says how many more of the other kind it finds. */
    @Test
    fun theSearchPointsToTheOtherKind() {
        assertEquals(listOf("tide"), list(query = "sea").names(plugins))
        assertEquals("2 shaders match" to shaders, list(query = "sea").elsewhere(plugins))
        assertEquals("1 plugin matches" to plugins, list(query = "sea").elsewhere(shaders))
        // As many as show after a tap on it: the other filters stay on.
        val on = plugins.copy(standing = SharedFilter.INSTALLED)
        assertEquals("1 shader matches" to on.copy(kind = SharedKind.SHADER), list(query = "sea", states = mapOf(rain to installed)).elsewhere(on))
    }

    @Test
    fun withNothingMoreItSaysNothing() {
        assertNull("no search", list().elsewhere(plugins))
        assertNull("both kinds show", list(query = "sea").elsewhere(SharedFilters()))
        assertNull("no shader is found", list(query = "joke").elsewhere(plugins))
    }

    // ---- the list ----------------------------------------------------------------------------

    /** Kolahal's own sources as one, then one added source after the other; in each, plugins and shaders by name. */
    @Test
    fun theTwoKindsAreOneListByName() {
        val own = ScriptCatalog.Listing(ScriptSources.DEFAULT, listOf(joke, tide), null, null, shaders = listOf(rain, waves))
        val learn = ScriptCatalog.Listing(ScriptSources.LEARN, listOf(plugin("learn")), null, null)
        val source = (ScriptSources.parse("alice/shaders") as ScriptSources.Parsed.Ok).source
        val added = ScriptCatalog.Listing(source, emptyList(), null, null, shaders = listOf(shader("aurora")))
        assertEquals(listOf("joke", "learn", "rain", "tide", "waves", "aurora"), sharedList(listOf(own, learn, added)).map { it.name })
    }

    /** A plugin and a shader of one source can have the same name. */
    @Test
    fun theKeysDiffer() = assertFalse(plugin("rain").key == rain.key)

    // ---- words -------------------------------------------------------------------------------

    /** One with nothing to tap says why in a word or two; the others have a button. */
    @Test
    fun aRowWithoutAButtonSaysWhy() {
        listOf(null, notInstalled, installed, update).forEach { assertNull("$it", shortStateLabel(it, null)) }
        assertEquals("Edited", shortStateLabel(edited, null))
        assertEquals("Name taken", shortStateLabel(fromOther, null))
        assertEquals("Name taken", shortStateLabel(taken, null))
        assertEquals("Needs 99.0", shortStateLabel(newer, "99.0"))
    }

    /** The full sentence, for the screen reader. */
    @Test
    fun theFullLabelStays() {
        assertEquals("Update to 1.3", stateLabel(update, "1.3", null))
        assertEquals("Installed, edited", stateLabel(edited, "1.0", null))
        assertEquals("Installed from gsowner/gsscripts", stateLabel(fromOther, "1.0", null))
        assertEquals("Name taken", stateLabel(taken, "1.0", null))
        assertEquals("Needs Kolahal 99.0", stateLabel(newer, "1.0", "99.0"))
    }

    /** With no row left it says which filter, with the search. */
    @Test
    fun withNoRowItSaysWhy() {
        fun says(query: String, filters: SharedFilters) = list(query = query).nothing(filters)
        fun SharedFilters.at(standing: SharedFilter) = copy(standing = standing)
        assertEquals("No plugins shared yet", says("", plugins))
        assertEquals("No plugins or shaders shared yet", says("", SharedFilters()))
        assertEquals("No plugin matches “zzqx”", says(" zzqx ", plugins))
        assertEquals("No plugin or shader matches “zzqx”", says("zzqx", SharedFilters()))
        assertEquals("No installed shader matches “sea”", says("sea", shaders.at(SharedFilter.INSTALLED)))
        assertEquals("No plugin with an update matches “sea”", says("sea", plugins.at(SharedFilter.UPDATES)))
        assertEquals("No installed plugins", says("", plugins.at(SharedFilter.INSTALLED)))
        assertEquals("No shader updates", says("", shaders.at(SharedFilter.UPDATES)))
        assertEquals("No updates", says("", SharedFilters().at(SharedFilter.UPDATES)))
        assertEquals("All plugins are installed", says("", plugins.at(SharedFilter.NOT_INSTALLED)))
        assertEquals("Everything is installed", says("", SharedFilters().at(SharedFilter.NOT_INSTALLED)))
        assertEquals("No plugin to install matches “sea”", says("sea", plugins.at(SharedFilter.NOT_INSTALLED)))
        assertEquals("No shader matches the filters", says(" ", shaders.copy(tags = listOf("dark"))))
        assertEquals("No shader matches “sea” and the filters", says("sea", shaders.copy(tags = listOf("dark"))))
    }
}
