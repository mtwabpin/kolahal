// LAST_UPDATED: [2026-12-12 Sat 19:20]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.settings

import com.mtwabpin.kolahal.BuildConfig
import com.mtwabpin.kolahal.sourceFile
import com.mtwabpin.kolahal.data.ConfigKey
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.SettingTitles
import com.mtwabpin.kolahal.terminal.LineSwipes
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.ui.FEATURE_TABS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The Settings pages and the look settings that show home through them. */
class SettingsCatalogTest {
    @Test
    fun theTabsAreSettingsScriptsShadersFeeds() {
        assertEquals(listOf(Screen.SETTINGS, Screen.SCRIPTS, Screen.SHADERS, Screen.FEEDS), FEATURE_TABS)
    }

    @Test
    fun everyEyeIsOnARealPage() {
        val ids = allCategories().map { it.id }
        for (page in PEEK_PAGES.keys) assertTrue("no page called $page", page in ids)
    }

    @Test
    fun everyPeekSettingIsASliderOnAPage() {
        val keys = allCategories().flatMap { it.keys }
        for (name in PEEK_SLIDERS.keys) {
            val key = keys.firstOrNull { it.key == name }
            assertNotNull("$name is on no page", key)
            assertTrue("$name is not a slider", key is ConfigKey.Num)
        }
    }

    /** The header is one line: its settings are a few, each with a title, and the full and one-line headers' are gone. Each module's own (`header.<module>.<option>`) are on its page. */
    @Test
    fun theHeaderHasAFewSettings() {
        val header = Keys.ALL.filter { it.key.startsWith("header.") && Keys.HEADER_PARTS.none { m -> it.key.startsWith("header.$m.") } }
        assertEquals(
            listOf(
                "header.show",
                "header.below-bar",
                "header.padding",
                "header.left",
                "header.right",
                "header.pinned-seconds",
                "header.pinned-dots",
                "header.pinned-bar-above",
                "header.pinned-bar-below"
            ), header.map { it.key })
        assertTrue(header.all { SettingTitles[it.key] != null })
        assertTrue(Keys.REMOVED.keys.filter { it.startsWith("header.compact.") }.size == 12)
    }

    @Test
    fun everySettingIsOnAPageButConfigOnlyOnes() {
        val shown = allCategories().flatMap { it.keys }.map { it.key }
        // By name, so a failure names the setting that is on no page.
        assertEquals((Keys.ALL.toSet() - Keys.CONFIG_ONLY).map { it.key }.toSet(), shown.toSet())
        assertTrue(Keys.LOG_KEEP_LINES in Keys.CONFIG_ONLY)
        assertTrue(Keys.LOG_KEEP_LINES in Keys.ALL)
    }

    /** The screensaver is on Look & feel, with a title; search finds it. */
    @Test
    fun theScreensaverIsOnLookAndFeel() {
        val look = allCategories().first { it.id == "look" }
        val groups = look.groups.toMap()
        assertEquals(listOf(Keys.SCREEN_SAVER, Keys.SCREEN_SAVER_AFTER), groups["Screensaver"])
        for (key in listOf(Keys.SCREEN_SAVER, Keys.SCREEN_SAVER_AFTER)) {
            assertNotNull(key.key, SettingTitles[key.key])
        }
        assertTrue(matches(Keys.SCREEN_SAVER, "screensaver"))
        assertTrue(matches(Keys.SCREEN_SAVER, "pipes"))
    }

    /** The daily limits are on the Header page, where the unlocks show; their 0 reads Off, and search finds them. */
    @Test
    fun theDailyLimitsAreOnTheHeaderPage() {
        val header = allCategories().first { it.id == HEADER_CATEGORY }
        assertEquals(
            listOf(Keys.USAGE_SCREEN_TIME_LIMIT, Keys.USAGE_UNLOCK_LIMIT),
            header.groups.toMap()["Daily limits"]
        )
        for (key in listOf(Keys.USAGE_SCREEN_TIME_LIMIT, Keys.USAGE_UNLOCK_LIMIT)) {
            assertEquals("Off", ChoiceLabels.of(key, 0))
            assertTrue(key.key, matches(key, "limit"))
        }
        assertEquals("180", ChoiceLabels.of(Keys.USAGE_SCREEN_TIME_LIMIT, 180))
        assertTrue(matches(Keys.USAGE_SCREEN_TIME_LIMIT, "screen time"))
        assertTrue(matches(Keys.USAGE_UNLOCK_LIMIT, "unlocks"))
    }

    @Test
    fun thePageNameSettingIsConfigOnlyAndOnByDefault() {
        assertTrue(Keys.WIDGETS_PAGE_NAME in Keys.ALL)
        assertTrue(Keys.WIDGETS_PAGE_NAME in Keys.CONFIG_ONLY)
        assertTrue(Keys.WIDGETS_PAGE_NAME.default)
        assertEquals("Page name in the strip", SettingTitles[Keys.WIDGETS_PAGE_NAME.key])
    }

    /** Shaders is a tab, with no row on the main page; the search finds it by what it does and by its settings. */
    @Test
    fun shadersIsATabTheSearchFinds() {
        val row = SCREEN_ROWS.single { it.screen == Screen.SHADERS }
        assertEquals("Shaders", row.title)
        assertTrue(Screen.SHADERS in FEATURE_TABS)
        assertNull(row.after)
        for (q in listOf(
            "shaders", "shader", "CRT", "effect", "paper effect", "screen.shader", "screen.shader-over-apps", "over other apps",
            "screen.shader-touch", "react to touch", "shader touch",
        )) {
            assertTrue(q, row.matches(q))
        }
        assertFalse(row.matches("weather"))
        // The screen sets them, so no page has them.
        assertTrue(Keys.SCREEN_SHADER in Keys.CONFIG_ONLY)
        assertTrue(Keys.SHADER_TOUCH in Keys.CONFIG_ONLY)
        assertEquals("React to touch", SettingTitles[Keys.SHADER_TOUCH.key])
    }

    /**
     * The Assistant is in both builds since 0.5.40, the Play build too, behind the switch that could take it out again:
     * every build type sets ASSISTANT on, so its settings page and keys are there, and the Play build's check
     * (tools/check-play-build.sh) no longer fails on its services' addresses.
     */
    @Test
    fun thePlayBuildHasTheAssistant() {
        // The app's own folder: the repository's root has a build file of the same name.
        val app = sourceFile("src/main").absoluteFile.parentFile.parentFile
        val gradle = File(app, "build.gradle.kts").readText()
        fun switch(on: Boolean) = """buildConfigField("boolean", "ASSISTANT", "$on")"""
        assertTrue(switch(true) in gradle.substringAfter("defaultConfig {").substringBefore("signingConfigs {"))
        val play = gradle.substringAfter("""create("play") {""").substringBefore("\n        }\n")
        assertTrue("the Play build has the Assistant", switch(true) in play)
        assertFalse("no build type leaves it out", switch(false) in gradle)
        assertTrue(BuildConfig.ASSISTANT)
        assertTrue(allCategories().any { it.id == ASSISTANT_CATEGORY })
        assertTrue(Keys.ASSISTANT_PAGE in Keys.ALL)

        val check = File(app.parentFile, "tools/check-play-build.sh").readText()
        for (host in listOf("api.anthropic.com", "generativelanguage.googleapis.com", "api.openai.com", "a2ui")) {
            assertFalse("the Play build's check fails on $host", host in check)
        }
    }

    /** Both builds have a page for the Assistant with all its settings, each with a title; search finds them by service. */
    @Test
    fun theAssistantHasItsPage() {
        val page = allCategories().single { it.id == ASSISTANT_CATEGORY }
        val keys = Keys.ALL.filter { it.key.startsWith("assistant.") }
        assertEquals(keys.toSet(), page.keys.toSet())
        assertTrue(keys.size >= 6)
        for (key in keys) assertNotNull(key.key, SettingTitles[key.key])
        assertTrue(matches(Keys.ASSISTANT_SERVICE, "gemini"))
        assertTrue(matches(Keys.ASSISTANT_SERVICE, "chatgpt"))
        assertEquals("Claude", ChoiceLabels.of(Keys.ASSISTANT_SERVICE, "anthropic"))
    }

    /** Settings search finds each word in any order, in a setting's title, name, help or choices. */
    @Test
    fun searchFindsWordsInAnyOrder() {
        assertTrue(matches(Keys.FONT_SIZE, "text size"))
        assertTrue(matches(Keys.FONT_SIZE, "size text"))
        assertTrue(matches(Keys.FONT_SIZE, "  SIZE   font  "))
        assertFalse(matches(Keys.FONT_SIZE, "size weather"))
        // A choice's label: a theme's name finds the theme setting.
        assertTrue(matches(Keys.THEME, "solarized"))
    }

    /**
     * The swipes are on the Log page, under Swipes. A pick keeps the other side as it shows: with the log first
     * the defaults traded, and picking one side mustn't flip the other back.
     */
    @Test
    fun pickingASwipeKeepsTheOtherSideAsItShows() {
        val log = allCategories().first { it.id == "log" }
        assertEquals(listOf(Keys.LOG_SWIPE_LEFT, Keys.LOG_SWIPE_RIGHT), log.groups.toMap()["Swipes"])
        val traded = LineSwipes.of("delete", "copy", pagesRight = true, rtl = false)
        assertEquals(
            listOf(Keys.LOG_SWIPE_LEFT to "star", Keys.LOG_SWIPE_RIGHT to "delete"),
            choiceWrites(Keys.LOG_SWIPE_LEFT, "star", traded),
        )
        assertEquals(
            listOf(Keys.LOG_SWIPE_LEFT to "copy", Keys.LOG_SWIPE_RIGHT to "none"),
            choiceWrites(Keys.LOG_SWIPE_RIGHT, "none", traded),
        )
        assertEquals(
            listOf(Keys.LOG_SWIPE_LEFT to "star", Keys.LOG_SWIPE_RIGHT to "copy"),
            choiceWrites(Keys.LOG_SWIPE_LEFT, "star", LineSwipes.DEFAULT),
        )
        assertEquals(listOf(Keys.LOG_TABLES to "plain"), choiceWrites(Keys.LOG_TABLES, "plain", traded))
    }
}
