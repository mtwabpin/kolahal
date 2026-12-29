// REVIEWED: no
package com.mtwabpin.kolahal.ui.settings

import com.mtwabpin.kolahal.BuildConfig
import com.mtwabpin.kolahal.data.ConfigKey
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Lab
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
                "header.pinned",
                "header.pinned-seconds",
                "header.pinned-dots",
                "header.pinned-bar-above",
                "header.pinned-bar-below"
            ), header.map { it.key })
        assertTrue(header.all { SettingTitles[it.key] != null })
    }

    /** The pinned header's switch is with the header's, and shows with the header off too, as the line does. */
    @Test
    fun thePinnedHeaderHasASwitch() {
        assertTrue(Keys.HEADER_PINNED.default)
        val header = allCategories().first { it.id == HEADER_CATEGORY }
        assertEquals(listOf(Keys.HEADER_SHOW, Keys.HEADER_BELOW_BAR, Keys.HEADER_PINNED), header.groups.toMap()[null])
        assertTrue(matches(Keys.HEADER_PINNED, "playing"))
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

    /** Saving a line that matches nothing: off by default, and only `config` has it. */
    @Test
    fun savingATypedLineIsConfigOnlyAndOffByDefault() {
        assertTrue(Keys.SUGGESTIONS_SAVE_LINE in Keys.ALL)
        assertTrue(Keys.SUGGESTIONS_SAVE_LINE in Keys.CONFIG_ONLY)
        assertFalse(Keys.SUGGESTIONS_SAVE_LINE.default)
        assertTrue(Lab.shows(Keys.SUGGESTIONS_SAVE_LINE, on = false) { false })
        assertEquals("Save a typed line", SettingTitles[Keys.SUGGESTIONS_SAVE_LINE.key])
    }

    /** The chips for new lines: off by default, and only `config` has them. */
    @Test
    fun newLinesByAppIsConfigOnlyAndOffByDefault() {
        assertTrue(Keys.LOG_SOURCE_CHIPS in Keys.ALL)
        assertTrue(Keys.LOG_SOURCE_CHIPS in Keys.CONFIG_ONLY)
        assertFalse(Keys.LOG_SOURCE_CHIPS.default)
        assertEquals("New lines by app", SettingTitles[Keys.LOG_SOURCE_CHIPS.key])
    }

    /** The voice and speed of `tts` have no page of Settings: `tts voice`, `tts speed` and `config` set them. */
    @Test
    fun textToSpeechIsConfigOnly() {
        for (key in listOf(Keys.TTS_VOICE, Keys.TTS_SPEED)) assertTrue(key.key, key in Keys.ALL && key in Keys.CONFIG_ONLY)
        assertFalse(shownCategories(labOn = true).any { it.id == "tts" })
    }

    /** The ghost text in the prompt: on by default, and only `config` has it. */
    @Test
    fun theGhostTextIsConfigOnlyAndOnByDefault() {
        assertTrue(Keys.PROMPT_GHOST in Keys.ALL)
        assertTrue(Keys.PROMPT_GHOST in Keys.CONFIG_ONLY)
        assertTrue(Keys.PROMPT_GHOST.default)
        assertEquals("Ghost text", SettingTitles[Keys.PROMPT_GHOST.key])
    }

    /** Reminders and todos in the agenda: on by default, and set on the Agenda screen's menu, so no page of Settings has it. */
    @Test
    fun theAgendasTodosAreConfigOnlyAndOnByDefault() {
        assertTrue(Keys.AGENDA_PLANS in Keys.ALL)
        assertTrue(Keys.AGENDA_PLANS in Keys.CONFIG_ONLY)
        assertTrue(Keys.AGENDA_PLANS.default)
        assertEquals("Reminders and todos in the agenda", SettingTitles[Keys.AGENDA_PLANS.key])
        assertTrue(Lab.shows(Keys.AGENDA_PLANS, on = false) { false })
    }

    /**
     * The Apps page is config-only: `config` and the Config page (`gui config`) turn it on and choose its look. No page
     * of Settings has it, so its search, which looks only at the pages' settings, doesn't find it.
     */
    @Test
    fun theAppsPageIsConfigOnly() {
        for (key in listOf(Keys.APPS_PAGE, Keys.APPS_LAYOUT)) {
            assertTrue(key.key, key in Keys.ALL)
            assertTrue(key.key, key in Keys.CONFIG_ONLY)
            assertTrue(key.key, allCategories().none { key in it.keys })
            assertNotNull(key.key, SettingTitles[key.key])
        }
        assertFalse(Keys.APPS_PAGE.default)
        assertEquals("apps.page", Keys.APPS_PAGE.key)
        assertEquals("apps.layout", Keys.APPS_LAYOUT.key)
        assertEquals(listOf("list", "grid-letters", "grid"), Keys.APPS_LAYOUT.choices)
        assertEquals("Grid by letter", ChoiceLabels.of(Keys.APPS_LAYOUT, "grid-letters"))
        assertEquals("Edge, letters, icons", allCategories().first { it.id == "selector" }.subtitle)
        assertTrue(SCREEN_ROWS.none { "Apps page" in it.title })
    }

    /** The Shaders tab has no [ScreenRow] on the main page; the search finds it by what it does. */
    @Test
    fun shadersIsATabTheSearchFinds() {
        val row = SCREEN_ROWS.single { it.screen == Screen.SHADERS }
        assertEquals("Shaders", row.title)
        assertTrue(Screen.SHADERS in FEATURE_TABS)
        assertNull(row.after)
        for (q in listOf(
            "shaders", "shader", "CRT", "effect", "paper effect", "screen.shader",
        )) {
            assertTrue(q, row.matches(q))
        }
        assertFalse(row.matches("weather"))
        // The tab sets the shader, so no page has it.
        assertTrue(Keys.SCREEN_SHADER in Keys.CONFIG_ONLY)
        // The settings have their own page, so the tab isn't found by them too.
        for (q in listOf("react to touch", "battery optimization mode", "over other apps", "screen.shader-fade")) assertFalse(q, row.matches(q))
    }

    /** What is for every shader is on a page of its own, in this order, and the search finds each by its key, its title and other words. */
    @Test
    fun theShaderSettingsHaveAPage() {
        val page = shownCategories(labOn = false).single { it.id == SHADERS_CATEGORY }
        assertEquals("Shaders", page.title)
        val overApps = listOf(Keys.SHADER_OVER_APPS).filter { BuildConfig.SHADER_OVER_APPS }
        assertEquals(listOf(Keys.SHADER_FADE, Keys.SHADER_TOUCH, Keys.SHADER_FPS, Keys.SHADER_STILL) + overApps, page.keys)
        assertEquals("Fade toward the newest lines", SettingTitles[Keys.SHADER_FADE.key])
        assertEquals("React to touch", SettingTitles[Keys.SHADER_TOUCH.key])
        assertEquals("Maximum frame rate", SettingTitles[Keys.SHADER_FPS.key])
        assertEquals("Battery optimization mode", SettingTitles[Keys.SHADER_STILL.key])
        // Three values, so each is one tap on its row.
        assertEquals(listOf("30 fps", "60 fps", "120 fps"), Keys.SHADER_FPS.choices.map { ChoiceLabels.of(Keys.SHADER_FPS, it) })
        assertEquals("60", Keys.SHADER_FPS.default)
        // While its slider is dragged, home shows through, as the log.
        assertEquals(false, PEEK_SLIDERS[Keys.SHADER_FADE.key])
        for ((key, words) in mapOf(
            Keys.SHADER_FADE to listOf("screen.shader-fade", "fade", "shader fade"),
            Keys.SHADER_TOUCH to listOf("screen.shader-touch", "react to touch", "shader touch"),
            Keys.SHADER_FPS to listOf("screen.shader-fps", "maximum frame rate", "fps", "smoother"),
            Keys.SHADER_STILL to listOf("screen.shader-still", "battery optimization mode", "still shaders", "shader battery"),
            Keys.SHADER_OVER_APPS to listOf("screen.shader-over-apps", "over other apps", "one-off"),
        )) for (q in words) assertTrue("$q: ${key.key}", matches(key, q))
    }

    /** Automatic plugin updates: on by default, on the Plugins page of the main list, and search finds them. */
    @Test
    fun pluginUpdatesAreOnThePluginsPage() {
        assertTrue(Keys.PLUGINS_AUTO_UPDATE.default)
        assertTrue(Keys.PLUGINS_AUTO_UPDATE in Keys.ALL)
        assertEquals("plugins.auto-update", Keys.PLUGINS_AUTO_UPDATE.key)
        assertEquals(listOf(Keys.PLUGINS_AUTO_UPDATE), allCategories().single { it.id == PLUGINS_CATEGORY }.keys)
        assertTrue(shownCategories(labOn = false).any { it.id == PLUGINS_CATEGORY })
        assertEquals("Update plugins and shaders automatically", SettingTitles[Keys.PLUGINS_AUTO_UPDATE.key])
        assertTrue(matches(Keys.PLUGINS_AUTO_UPDATE, "update plugins"))
        assertTrue(matches(Keys.PLUGINS_AUTO_UPDATE, "automatic"))
    }

    /** What is for every feed is on the Feeds page of the main list, after Plugins, and search finds each setting. */
    @Test
    fun theFeedSettingsHaveAPage() {
        val pages = shownCategories(labOn = false)
        val page = pages.single { it.id == FEEDS_CATEGORY }
        assertEquals("Feeds", page.title)
        assertEquals(pages.indexOfFirst { it.id == PLUGINS_CATEGORY } + 1, pages.indexOf(page))
        assertEquals(Keys.ALL.filter { it.key.startsWith("feeds.") }.toSet(), page.keys.toSet())
        for (key in page.keys) {
            assertNotNull(key.key, SettingTitles[key.key])
            assertTrue(key.key, matches(key, key.key))
        }
    }

    /** The full build has a page for the Assistant with all its settings, each with a title; search finds them by service. */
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

    /** Plugins, Feeds and Shaders are at the end of the main list, with only Lab after them while it is on. */
    @Test
    fun pluginsFeedsAndShadersAreLast() {
        assertEquals(listOf(PLUGINS_CATEGORY, FEEDS_CATEGORY, SHADERS_CATEGORY), shownCategories(labOn = false).takeLast(3).map { it.id })
        assertEquals(listOf(PLUGINS_CATEGORY, FEEDS_CATEGORY, SHADERS_CATEGORY, LAB_CATEGORY), shownCategories(labOn = true).takeLast(4).map { it.id })
    }
}
