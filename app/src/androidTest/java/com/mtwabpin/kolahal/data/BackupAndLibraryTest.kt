// REVIEWED: no
package com.mtwabpin.kolahal.data

import android.net.Uri
import androidx.core.content.edit
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.dokar.quickjs.QuickJs
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.InstalledShaders
import com.mtwabpin.kolahal.LogKept
import com.mtwabpin.kolahal.SharedPlugins
import com.mtwabpin.kolahal.apps.AppPrefs
import com.mtwabpin.kolahal.calls.CallEvents
import com.mtwabpin.kolahal.eventually
import com.mtwabpin.kolahal.productivity.reminderAlarmSet
import com.mtwabpin.kolahal.script.Json
import com.mtwabpin.kolahal.script.PlannedRuns
import com.mtwabpin.kolahal.script.PluginFolders
import com.mtwabpin.kolahal.script.PluginParts
import com.mtwabpin.kolahal.script.LibraryTakeover
import com.mtwabpin.kolahal.script.ScriptCatalog
import com.mtwabpin.kolahal.script.ScriptScheduler
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import party.iroiro.luajava.lua54.Lua54

@RunWith(AndroidJUnit4::class)
class BackupAndLibraryTest {
    @get:Rule(order = -2)
    val installedShaders = InstalledShaders(emptyList())

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val config = Config.get(context)
    private val prefs = AppPrefs.get(context)
    private val scripts = ScriptRepository.get(context)

    @get:Rule
    val configReset = ConfigReset()

    // Many tests here import a backup, which replaces the log: lines that stay out of backups would be
    // lost. The whole log comes back after each as it was.
    @get:Rule
    val logKept = LogKept()

    @After
    fun tearDown() {
        prefs.setAlias("bk", null)
        prefs.setAlias("bk2", null)
        listOf("bktest", "bknew").forEach { n -> scripts.byName(n)?.let { scripts.delete(it.id) } }
        // What the round trip adds, also when it fails half way.
        val todos = com.mtwabpin.kolahal.productivity.TodoStore.get(context)
        todos.all().filter { it.text == "bk todo" }.forEach { todos.remove(it.id) }
        val notes = com.mtwabpin.kolahal.productivity.NoteStore.get(context)
        notes.all().filter { it.text == "bk note" }.forEach { notes.remove(it.id) }
        dropFeeds("bk-feed")
        prefs.setPinned("bk/pin#0", false)
        java.io.File(context.cacheDir, "kolahal-full-backup-test.json").delete()
    }

    /**
     * Deletes the test's feeds whose address has [part], removed ones too, with every item: saved
     * items are unsaved first, or removing would keep them.
     */
    private fun dropFeeds(part: String) {
        val feeds = com.mtwabpin.kolahal.feeds.FeedRepository.get(context)
        feeds.all(withRemoved = true).filter { it.url.contains(part) }.forEach { f ->
            feeds.items(f.id, limit = 1000, savedOnly = true).forEach { feeds.setSaved(it.id, false) }
            feeds.remove(f.id)
        }
    }

    /** The path that broke in release builds: a set() must bump the version immediately. */
    @Test
    fun configChangeBumpsVersion() {
        val before = config.version.value
        assertTrue(config.set(Keys.THEME, "amber"))
        assertEquals("amber", config[Keys.THEME])
        assertTrue(config.version.value > before)
        val mid = config.version.value
        config.reset(Keys.THEME)
        assertTrue(config.version.value > mid)
    }

    /** When Config starts, a setting that is gone is dropped, and `widgets.start` from when it was a switch becomes a page. */
    @Test
    fun savedSettingsMoveToTodaysForm() {
        val saved = context.getSharedPreferences("config", android.content.Context.MODE_PRIVATE)
        try {
            saved.edit().putString("lab.plugin-pages", "on").putString(Keys.WIDGETS_START.key, "on").commit()
            val before = config.version.value
            config.migrate()
            assertEquals("widgets", config[Keys.WIDGETS_START])
            assertFalse(saved.contains("lab.plugin-pages"))
            assertTrue("the screens redraw with the moved values", config.version.value > before)
        } finally {
            saved.edit().remove("lab.plugin-pages").remove(Keys.WIDGETS_START.key).commit()
        }
    }

    /**
     * A backup's pages with a gap in their ids (page 2 was removed there) join the pages here by place,
     * where they can get other ids: the page home opens on and the order of the pages follow them.
     */
    @Test
    fun aBackupsStartPageAndOrderFollowItsPages() {
        val t = com.mtwabpin.kolahal.widgets.TestWidgets()
        val file = File(context.cacheDir, "kolahal-backup-page-ids.json")
        try {
            file.writeText(
                """{"kolahal":3,"config":{"widgets.start":"widgets:4","home.pages":"widgets:4,log,widgets,widgets:3"},
                    "widgets":[],"widgetPages":[{"page":"panel"},{"page":"panel:3"},{"page":"panel:4"}]}"""
            )
            Backup(context).import(Uri.fromFile(file))
            val pages = t.host.pages.value
            val second = HomeOrder.idOf(pages[1].location)
            val third = HomeOrder.idOf(pages[2].location)
            assertEquals(third, config[Keys.WIDGETS_START])
            assertEquals("$third,log,widgets,$second", config[Keys.HOME_PAGES])
        } finally {
            file.delete()
            t.close()
            config.reset(Keys.WIDGETS_START)
            config.reset(Keys.HOME_PAGES)
        }
    }

    /** Themes made in the theme builder travel in backups, ahead of settings: the one in use comes back in use. */
    @Test
    fun themesTravelInBackups() {
        val colors =
            com.mtwabpin.kolahal.ui.theme.Palettes.colorsOf(com.mtwabpin.kolahal.ui.theme.Palettes.gruvbox)
        CustomThemes.save(context, "bk-theme", colors)
        config.set(Keys.THEME, "bk-theme")
        val file = File(context.cacheDir, "kolahal-backup-themes.json")
        try {
            Backup(context).export(Uri.fromFile(file))
            CustomThemes.delete(context, "bk-theme")
            config.reset(Keys.THEME)
            Backup(context).import(Uri.fromFile(file))
            assertEquals(colors, CustomThemes.colors("bk-theme"))
            assertEquals("bk-theme", config[Keys.THEME])
        } finally {
            CustomThemes.delete(context, "bk-theme")
            file.delete()
        }
    }

    /**
     * The user's own shaders travel in backups, ahead of settings: the one in use comes back in use, and is
     * listed to look at. Where one came from travels with the installed scripts' records.
     */
    @Test
    fun shadersTravelInBackups() {
        val code = "uniform shader content;\nhalf4 main(float2 p) { return content.eval(p); }"
        val store = com.mtwabpin.kolahal.shader.ShaderStore(context)
        val origin = com.mtwabpin.kolahal.shader.SharedShaders.Origin("a".repeat(64), "b".repeat(64), "bk/shaders")
        val file = File(context.cacheDir, "kolahal-backup-shaders.json")
        try {
            com.mtwabpin.kolahal.shader.Shaders.save(context, "bk-glow", code)
            store.record("bk-glow", origin.text())
            config.set(Keys.SCREEN_SHADER, "bk-glow")
            Backup(context).export(Uri.fromFile(file))
            com.mtwabpin.kolahal.shader.Shaders.remove(context, "bk-glow")
            assertEquals("off", config[Keys.SCREEN_SHADER])
            assertNull(store.recorded("bk-glow"))
            val result = Backup(context).import(Uri.fromFile(file))
            assertTrue("${result.shaders}", result.shaders >= 1)
            assertEquals(code, com.mtwabpin.kolahal.shader.Shaders.source(context, "bk-glow"))
            assertEquals("bk-glow", config[Keys.SCREEN_SHADER])
            assertEquals("bk/shaders", store.installedFrom("bk-glow"))
            assertTrue("${result.review}", "screen.shader = bk-glow" in result.review)
        } finally {
            com.mtwabpin.kolahal.shader.Shaders.remove(context, "bk-glow")
            file.delete()
        }
    }

    /**
     * A backup from when each shader had its own fade toward the newest lines: `screen.shader-fade` becomes what the shader over home
     * had, whatever it was on this phone, unless the backup names the setting. The shader's own value stays, for a page or a card. Done
     * once: a later start leaves the setting alone.
     */
    @Test
    fun anOlderBackupKeepsHomesFade() {
        val stored = com.mtwabpin.kolahal.data.Stores.SHADER_PARAMS.open(context)
        val file = File(context.cacheDir, "kolahal-backup-fade.json")
        fun restore(settings: String, params: String) {
            file.writeText(
                """{"kolahal":3,"config":{$settings},"shaders":[{"name":"bk-fade","code":""" +
                    """"// @param fade 0.0..1.0 = 1.0 Fade toward the newest lines\nuniform shader content;\nuniform float fade;"}],""" +
                    """"data":{"prefs":{"shader_params":{$params}}}}"""
            )
            Backup(context).import(Uri.fromFile(file))
        }
        try {
            config.set(Keys.SHADER_FADE, "0")
            restore(""""screen.shader":"bk-fade"""", """"bk-fade:fade":{"s":"0.3"},"bk-fade:glow":{"s":"0.4"}""")
            assertEquals("bk-fade", config[Keys.SCREEN_SHADER])
            assertEquals(30, config[Keys.SHADER_FADE])
            assertEquals("0.3", stored.getString("bk-fade:fade", null))
            assertEquals("0.4", stored.getString("bk-fade:glow", null))
            config.reset(Keys.SHADER_FADE)
            com.mtwabpin.kolahal.shader.ShaderParams.moveFade(context)
            assertEquals(100, config[Keys.SHADER_FADE])
            // The slider was never moved there: the shader's default, whatever an update set here.
            config.set(Keys.SHADER_FADE, "0")
            restore(""""screen.shader":"bk-fade"""", "")
            assertEquals(100, config[Keys.SHADER_FADE])
            // The backup's own setting stays.
            restore(""""screen.shader":"bk-fade","screen.shader-fade":"60"""", """"bk-fade:fade":{"s":"0.3"}""")
            assertEquals(60, config[Keys.SHADER_FADE])
        } finally {
            com.mtwabpin.kolahal.shader.Shaders.remove(context, "bk-fade")
            com.mtwabpin.kolahal.shader.ShaderParams.reset(context, "bk-fade")
            file.delete()
        }
    }

    /** An update from 1.15 with home's shader off: `screen.shader-fade` becomes what the shader that `shader on` turns on again had. */
    @Test
    fun anUpdateWithHomesShaderOffKeepsItsFade() {
        val stored = com.mtwabpin.kolahal.data.Stores.SHADER_PARAMS.open(context)
        val safety = com.mtwabpin.kolahal.shader.ShaderSafety.get(context)
        val last = safety.last
        try {
            com.mtwabpin.kolahal.shader.Shaders.save(
                context, "bk-fade",
                "// @param fade 0.0..1.0 = 1.0 Fade toward the newest lines\nuniform shader content;\nuniform float fade;",
            )
            config.reset(Keys.SCREEN_SHADER)
            config.reset(Keys.SHADER_FADE)
            safety.last = "bk-fade"
            // As 1.15 left it: a value of the shader's own, and no sign that it was taken over.
            stored.edit(commit = true) {
                remove("fade-moved")
                putString("bk-fade:fade", "0.3")
            }
            com.mtwabpin.kolahal.shader.ShaderParams.load(context)
            com.mtwabpin.kolahal.shader.ShaderParams.moveFade(context)
            assertEquals(30, config[Keys.SHADER_FADE])
            assertEquals("0.3", stored.getString("bk-fade:fade", null))
        } finally {
            safety.last = last
            com.mtwabpin.kolahal.shader.Shaders.remove(context, "bk-fade")
            com.mtwabpin.kolahal.shader.ShaderParams.reset(context, "bk-fade")
        }
    }

    /** A backup with the switch of plugins with several files, from when they were in Lab, comes in with nothing skipped. */
    @Test
    fun aRemovedSettingInABackupIsNotSaidToBeSkipped() {
        val file = File(context.cacheDir, "kolahal-backup-removed-setting.json")
        try {
            file.writeText("""{"kolahal":3,"config":{"lab.plugin-files":"on"}}""")
            assertEquals(emptyList<String>(), Backup(context).import(Uri.fromFile(file)).skipped)
        } finally {
            file.delete()
        }
    }

    /** A shader of a backup that can't be one is skipped and named, and the rest comes in. */
    @Test
    fun aBadShaderInABackupIsSkipped() {
        val file = File(context.cacheDir, "kolahal-backup-bad-shaders.json")
        try {
            file.writeText(
                """{"kolahal":3,"shaders":[{"name":"../bk","code":"x"},{"name":"off","code":"x"},{"name":"bk-none"},""" +
                        """{"name":"bk-fine","code":"uniform shader content;"}]}"""
            )
            val result = Backup(context).import(Uri.fromFile(file))
            assertEquals(1, result.shaders)
            assertEquals(listOf("shader ../bk", "shader off", "shader bk-none"), result.skipped)
            assertEquals("uniform shader content;", com.mtwabpin.kolahal.shader.Shaders.source(context, "bk-fine"))
        } finally {
            com.mtwabpin.kolahal.shader.Shaders.remove(context, "bk-fine")
            file.delete()
        }
    }

    /**
     * A backup's photo larger than Kolahal keeps one (only an edited file has one) comes back made smaller, with its
     * long side at [com.mtwabpin.kolahal.shader.ShaderImages.MAX_SIDE]: home and the live wallpaper decode it whole.
     */
    @Test
    fun aBackupsLargePhotoComesBackSmaller() {
        val images = com.mtwabpin.kolahal.shader.ShaderImages
        val big = android.graphics.Bitmap.createBitmap(4096, 3072, android.graphics.Bitmap.Config.ARGB_8888)
            .apply { eraseColor(android.graphics.Color.RED) }
        val bytes = java.io.ByteArrayOutputStream()
            .also { big.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        big.recycle()
        try {
            assertTrue(images.restore(context, "bk-photo", "photo", bytes))
            val kept = images.read(context, "bk-photo", "photo")!!
            assertEquals(2048, kept.width)
            assertEquals(1536, kept.height)
            assertEquals(android.graphics.Color.RED, kept.getPixel(1024, 768))
        } finally {
            images.removeAll(context, "bk-photo")
        }
    }

    /**
     * The sources added to Get plugins travel in a backup, by address. An import adds those that
     * aren't here, after the ones here, and lists them to look at.
     */
    @Test
    fun scriptSourcesTravelInBackups() {
        val catalog = com.mtwabpin.kolahal.script.ScriptCatalog(context)
        fun source(text: String) =
            (com.mtwabpin.kolahal.script.ScriptSources.parse(text) as com.mtwabpin.kolahal.script.ScriptSources.Parsed.Ok).source

        val owner = source("bkowner/scripts")
        val site = source("https://bk.example/k/index.json")
        val here = source("bkhere/scripts")
        val file = File(context.cacheDir, "kolahal-backup-sources.json")
        try {
            catalog.add(owner)
            catalog.add(site)
            file.writeText(Backup(context).text())
            assertEquals(
                listOf(owner.index, site.index),
                (com.mtwabpin.kolahal.script.Json.parse(file.readText()) as Map<*, *>)["scriptSources"]
            )
            catalog.remove(owner.name)
            catalog.remove(site.name)
            catalog.add(here)
            val result = Backup(context).import(Uri.fromFile(file))
            assertEquals(listOf(here.index, owner.index, site.index), catalog.added())
            assertTrue(
                result.review.toString(),
                result.review.containsAll(
                    listOf(
                        "plugin source bkowner/scripts",
                        "plugin source bk.example/k"
                    )
                )
            )
            // Imported again, nothing is new.
            assertTrue(Backup(context).import(Uri.fromFile(file)).review.none { it.startsWith("plugin source") })
            assertEquals(listOf(here.index, owner.index, site.index), catalog.added())
        } finally {
            listOf(owner, site, here).forEach { catalog.remove(it.name) }
            file.delete()
        }
    }

    /**
     * A restored line may not run a command on a tap, open an app's shortcut or screen, or dial a
     * number, nor open a contact URI from anywhere but the contacts app.
     */
    @Test
    fun restoredLinesKeepOnlySafeContext() {
        val ctx = LogContext.of(
            LogContext.COMMAND to "brightness 0",
            LogContext.RUN to "clear all",
            LogContext.SHORTCUT to "x",
            LogContext.URL to "https://example.com/",
            LogContext.PHONE to "+15550100",
            LogContext.CONTACT to "upi://pay?pa=x",
            LogContext.PKG to "com.example",
            LogContext.COPY to "text",
            LogContext.ACTIVITY to "com.example.Reset",
        )
        assertEquals(
            setOf(LogContext.URL, LogContext.PKG, LogContext.COPY),
            FullBackup.safeCtx(ctx).values.keys
        )
        val contact = "content://com.android.contacts/contacts/lookup/abc"
        assertEquals(
            contact,
            FullBackup.safeCtx(LogContext.of(LogContext.CONTACT to contact)).values[LogContext.CONTACT]
        )
    }

    @Test
    fun backupRoundTrip() {
        config.set(Keys.THEME, "gruvbox")
        config.set(Keys.LOG_SPACING, "20")
        prefs.setAlias("bk", "echo backup")
        val existing = scripts.create("bktest", ScriptLang.LUA, "return 1")
        scripts.setInterval(existing.id, 30)

        val file = File(context.cacheDir, "kolahal-backup-test.json")
        val uri = Uri.fromFile(file)
        assertEquals(scripts.all().size, Backup(context).export(uri).plugins)
        val json = Backup(context).text()

        // Change everything, then add a new script only present in the file.
        config.reset(Keys.THEME)
        config.reset(Keys.LOG_SPACING)
        prefs.setAlias("bk", null)
        val withNew = json.replace(
            "\"scripts\":[",
            "\"scripts\":[{\"name\":\"bknew\",\"lang\":\"lua\",\"code\":\"return 2\",\"every\":5,\"enabled\":true},",
        ).replace("\"aliases\":{", "\"aliases\":{\"help\":\"clear all\",")
        file.writeText(withNew)

        val r = Backup(context).import(uri)
        assertEquals("gruvbox", config[Keys.THEME])
        assertEquals(20, config[Keys.LOG_SPACING])
        assertEquals("echo backup", prefs.alias("bk"))
        assertNull("built-in names must not become aliases", prefs.alias("help"))
        assertTrue(r.skipped.any { it.contains("help") })

        val imported = scripts.byName("bknew")
        assertNotNull(imported)
        assertFalse("new scripts from a backup arrive disabled", imported!!.enabled)
        assertEquals("interval below the minimum is clamped", 15, imported.intervalMin)
        assertEquals(30, scripts.byName("bktest")!!.intervalMin)
        file.delete()
    }

    /**
     * A plugin's widget and page switches ([PluginParts]) go into a backup as `widget` and `page`,
     * not under its access, and come back, also for a plugin the restore makes anew. An update of its
     * code keeps them.
     */
    @Test
    fun widgetAndPageSwitchesTravelInBackups() {
        val code = "-- @widget stat\n-- @page\nwidget.show{ value = 1 }\npage.show{ title = 'Bk' }"
        val s = scripts.create("bktest", ScriptLang.LUA, code)
        scripts.setPart(s.id, PluginParts.WIDGET, false)
        scripts.setPart(s.id, PluginParts.PAGE, false)
        // An update of its code, yours or from elsewhere, leaves them off.
        scripts.saveCode(s.id, "$code\n-- 2", byUser = true)
        scripts.replaceCode(s.id, "$code\n-- 3")
        scripts.byName("bktest")!!.let { assertFalse(it.widgetOn); assertFalse(it.pageOn) }

        val file = File(context.cacheDir, "kolahal-backup-parts.json")
        try {
            file.writeText(Backup(context).text())
            val entry = (Json.parse(file.readText()) as Map<*, *>)["scripts"].let { it as List<*> }
                .map { it as Map<*, *> }.first { it["name"] == "bktest" }
            assertEquals(false, entry["widget"])
            assertEquals(false, entry["page"])
            assertTrue(entry.toString(), (entry["access"] as Map<*, *>).keys.none { it in PluginParts.KEYS })

            // On a phone that has it with both on, and on one that doesn't have it.
            scripts.setPart(s.id, PluginParts.WIDGET, true)
            scripts.setPart(s.id, PluginParts.PAGE, true)
            Backup(context).import(Uri.fromFile(file))
            scripts.byName("bktest")!!.let { assertFalse(it.widgetOn); assertFalse(it.pageOn) }
            scripts.delete(scripts.byName("bktest")!!.id)
            Backup(context).import(Uri.fromFile(file))
            scripts.byName("bktest")!!.let { assertFalse(it.widgetOn); assertFalse(it.pageOn) }
        } finally {
            file.delete()
        }
    }

    /** Which aliases are eager is kept beside them: set again without the flag, or removed, one isn't. */
    @Test
    fun eagerAliasesAreStoredAndCleared() {
        prefs.setAlias("bk", "gui ", eager = true)
        assertTrue(prefs.isEager("bk"))
        assertTrue("bk" in prefs.eagerAliases())
        assertNull("the flags aren't an alias", prefs.aliases()[AppPrefs.EAGER])
        prefs.setAlias("bk", "gui ")
        assertFalse(prefs.isEager("bk"))
        assertEquals("gui ", prefs.alias("bk"))
        prefs.setAlias("bk", "gui ", eager = true)
        prefs.setAlias("bk", null)
        assertFalse(prefs.isEager("bk"))
        assertNull(prefs.alias("bk"))
        // No alias takes the flags' key.
        prefs.setAlias(AppPrefs.EAGER, "echo x")
        assertNull(prefs.alias(AppPrefs.EAGER))
    }

    /** A backup lists the eager aliases under "eagerAliases"; an older file without the list brings normal ones. */
    @Test
    fun eagerAliasesTravelInBackups() {
        prefs.setAlias("bk", "gui ", eager = true)
        prefs.setAlias("bk2", "echo two")
        val file = File(context.cacheDir, "kolahal-backup-eager-test.json")
        val uri = Uri.fromFile(file)
        try {
            file.writeText(Backup(context).text())
            val root = org.json.JSONObject(file.readText())
            val eager = root.getJSONArray("eagerAliases").let { a -> (0 until a.length()).map(a::getString) }
            assertTrue(eager.toString(), "bk" in eager)
            assertFalse(eager.toString(), "bk2" in eager)
            assertEquals("gui ", root.getJSONObject("aliases").getString("bk"))

            prefs.setAlias("bk", null)
            prefs.setAlias("bk2", null)
            Backup(context).import(uri)
            assertEquals("gui ", prefs.alias("bk"))
            assertTrue(prefs.isEager("bk"))
            assertEquals("echo two", prefs.alias("bk2"))
            assertFalse(prefs.isEager("bk2"))

            prefs.setAlias("bk", null)
            file.writeText("""{"kolahal":3,"aliases":{"bk":"gui "}}""")
            Backup(context).import(uri)
            assertEquals("gui ", prefs.alias("bk"))
            assertFalse(prefs.isEager("bk"))
        } finally {
            file.delete()
        }
    }

    /** A restored feed item keeps only a web link: `feed open` opens it as given. */
    @Test
    fun restoredFeedItemsKeepOnlyWebLinks() {
        val feeds = com.mtwabpin.kolahal.feeds.FeedRepository.get(context)
        val feed = feeds.add("https://example.com/bk-feed-links.xml")
        try {
            feeds.insertItems(
                feed.id, listOf(
                    com.mtwabpin.kolahal.feeds.FeedRepository.NewItem(
                        "bk-web",
                        "Web",
                        "https://example.com/a",
                        null,
                        null
                    ),
                    com.mtwabpin.kolahal.feeds.FeedRepository.NewItem(
                        "bk-tel",
                        "Tel",
                        "https://example.com/b",
                        null,
                        null
                    ),
                )
            )
            @Suppress("UNCHECKED_CAST") val data = FullBackup.export(context).toMutableMap()
            @Suppress("UNCHECKED_CAST") val tables =
                (data["tables"] as Map<String, Any?>).toMutableMap()
            @Suppress("UNCHECKED_CAST") val rows = tables["items"] as List<Map<String, Any?>>
            tables["items"] =
                rows.map { if (it["guid"] == "bk-tel") it + ("link" to "tel:+15550100") else it }
            data["tables"] = tables
            FullBackup.importRaw(context, data)
            val links = feeds.items(feed.id).associate { it.guid to it.link }
            assertEquals(mapOf("bk-web" to "https://example.com/a", "bk-tel" to null), links)
        } finally {
            dropFeeds("bk-feed-links")
        }
    }

    /**
     * A feed item's picture, author, duration, comment count, time and saved flag, and a feed's icon, survive a
     * full backup. A picture or an icon comes back only when it is https: it loads by itself when it shows.
     */
    @Test
    fun feedPicturesAndIconsComeBackOverHttpsOnly() {
        val feeds = com.mtwabpin.kolahal.feeds.FeedRepository.get(context)
        val kept = feeds.add("https://example.com/bk-feed-pictures.xml")
        val plain = feeds.add("https://example.com/bk-feed-plain-icon.xml")
        try {
            feeds.recordFetch(kept.id, "ok", icon = "https://example.com/favicon.ico")
            feeds.recordFetch(plain.id, "ok", icon = "https://example.com/plain.ico")
            feeds.insertItems(
                kept.id, listOf(
                    com.mtwabpin.kolahal.feeds.FeedRepository.NewItem(
                        "bk-pic", "Pictured", "https://example.com/a", "Wed, 02 Dec 2026 15:56:39 GMT", null,
                        image = "https://p.example/a.jpg", author = "Jane Doe", durationS = 1478,
                        comments = 12, published = 1796226999000L,
                    ),
                    com.mtwabpin.kolahal.feeds.FeedRepository.NewItem(
                        "bk-plain", "Plain", "https://example.com/b", null, null,
                        image = "https://p.example/b.jpg",
                    ),
                )
            )
            feeds.setSaved(feeds.items(kept.id).single { it.guid == "bk-pic" }.id, true)
            @Suppress("UNCHECKED_CAST") val data = FullBackup.export(context).toMutableMap()
            @Suppress("UNCHECKED_CAST") val tables =
                (data["tables"] as Map<String, Any?>).toMutableMap()
            // An edited file: a picture and an icon over plain http, and one that is no web address.
            @Suppress("UNCHECKED_CAST") val items = tables["items"] as List<Map<String, Any?>>
            tables["items"] = items.map { if (it["guid"] == "bk-plain") it + ("image" to "http://p.example/b.jpg") else it }
            @Suppress("UNCHECKED_CAST") val feedRows = tables["feeds"] as List<Map<String, Any?>>
            tables["feeds"] = feedRows.map { if (it["url"] == plain.url) it + ("icon" to "javascript:alert(1)") else it }
            data["tables"] = tables
            FullBackup.importRaw(context, data)

            val byGuid = feeds.items(kept.id).associateBy { it.guid }
            with(byGuid.getValue("bk-pic")) {
                assertEquals("https://p.example/a.jpg", image)
                assertEquals("Jane Doe", author)
                assertEquals(1478L, durationS)
                assertEquals(12, comments)
                assertEquals(1796226999000L, published)
                assertTrue("saved", saved)
            }
            assertNull(byGuid.getValue("bk-plain").image)
            assertTrue("not saved", !byGuid.getValue("bk-plain").saved)
            assertEquals("https://example.com/favicon.ico", feeds.byId(kept.id)!!.icon)
            assertNull(feeds.byId(plain.id)!!.icon)
        } finally {
            dropFeeds("bk-feed-p")
        }
    }

    /**
     * The feeds' order ([com.mtwabpin.kolahal.feeds.FeedRepository.move]) comes back from a full
     * backup. A backup from before feeds had an order (no `position`) gives them in the order the
     * file lists them.
     */
    @Test
    fun feedOrderComesBack() {
        val feeds = com.mtwabpin.kolahal.feeds.FeedRepository.get(context)
        val a = feeds.add("https://example.com/bk-feed-order-a.xml")
        val b = feeds.add("https://example.com/bk-feed-order-b.xml")
        val c = feeds.add("https://example.com/bk-feed-order-c.xml")
        try {
            listOf(a, b, c).forEach { feeds.setEnabled(it.id, false) }
            feeds.move(c.id, 0)
            feeds.move(a.id, 1)
            feeds.move(b.id, 2)
            fun mine() = feeds.all().filter { "bk-feed-order" in it.url }.map { it.url }
            assertEquals(listOf(c.url, a.url, b.url), mine())
            val data = FullBackup.export(context)
            // Moved since: the restore puts the backup's order back.
            feeds.move(b.id, 0)
            FullBackup.importRaw(context, data)
            assertEquals(listOf(c.url, a.url, b.url), mine())

            // As a version before the order wrote it: no position. The file lists Bravo, Charlie, Alpha,
            // after the phone's other feeds, in their order.
            val listed = listOf(b.url, c.url, a.url)
            @Suppress("UNCHECKED_CAST") val tables =
                (data["tables"] as Map<String, Any?>).toMutableMap()
            @Suppress("UNCHECKED_CAST") val rows = tables["feeds"] as List<Map<String, Any?>>
            val others = rows.filter { it["url"] !in listed }
                .sortedBy { (it["position"] as? Number)?.toLong() ?: Long.MAX_VALUE }
            tables["feeds"] = (others + listed.map { u -> rows.single { it["url"] == u } }).map { it - "position" }
            FullBackup.importRaw(context, data.toMutableMap().apply { put("tables", tables) })
            assertEquals(listed, mine())
            assertEquals(a.url, feeds.all().last().url)
        } finally {
            dropFeeds("bk-feed-order")
        }
    }

    /**
     * A feed's tags come back with it. A backup from before feeds had tags still loads, its feeds without
     * any, and tags an edited file writes another way are put right, so a filter finds them.
     */
    @Test
    fun feedTagsComeBack() {
        val feeds = com.mtwabpin.kolahal.feeds.FeedRepository.get(context)
        val a = feeds.add("https://example.com/bk-feed-tags-a.xml")
        try {
            feeds.setEnabled(a.id, false)
            feeds.changeTags(a.id, add = listOf("bktech", "bknews"))
            val data = FullBackup.export(context)
            fun tags() = feeds.byUrl(a.url)!!.tags
            feeds.changeTags(a.id, add = listOf("bkother"), remove = listOf("bktech", "bknews"))
            FullBackup.importRaw(context, data)
            assertEquals(listOf("bktech", "bknews"), tags())

            /** The backup with each feed's row put through [change]. */
            fun changed(change: (Map<String, Any?>) -> Map<String, Any?>): Map<String, Any?> {
                @Suppress("UNCHECKED_CAST") val tables = (data["tables"] as Map<String, Any?>).toMutableMap()
                @Suppress("UNCHECKED_CAST") val rows = tables["feeds"] as List<Map<String, Any?>>
                tables["feeds"] = rows.map { if (it["url"] == a.url) change(it) else it }
                return data.toMutableMap().apply { put("tables", tables) }
            }
            FullBackup.importRaw(context, changed { it + ("tags" to " BKTech, #bknews 42 ") })
            assertEquals(listOf("bktech", "bknews"), tags())
            assertEquals(0, feeds.items(tag = "bktech").size)

            feeds.remove(a.id)
            FullBackup.importRaw(context, changed { it - "tags" })
            assertEquals(emptyList<String>(), tags())
        } finally {
            dropFeeds("bk-feed-tags")
        }
    }

    /**
     * A feed removed with a saved item comes back from a backup as it was: removed, its saved item
     * listed under Saved, no subscription. A backup from before feeds could be removed this way
     * (no `removed` column) gives subscriptions.
     */
    @Test
    fun aRemovedFeedsSavedItemsComeBack() {
        val feeds = com.mtwabpin.kolahal.feeds.FeedRepository.get(context)
        val gone = feeds.add("https://example.com/bk-feed-removed.xml")
        val older = feeds.add("https://example.com/bk-feed-older.xml")
        try {
            feeds.setEnabled(gone.id, false)
            feeds.setEnabled(older.id, false)
            feeds.insertItems(
                gone.id, listOf(
                    com.mtwabpin.kolahal.feeds.FeedRepository.NewItem("bk-keep", "Kept", null, null, null),
                    com.mtwabpin.kolahal.feeds.FeedRepository.NewItem("bk-drop", "Dropped", null, null, null),
                )
            )
            feeds.setSaved(feeds.items(gone.id).single { it.guid == "bk-keep" }.id, true)
            assertEquals(1, feeds.remove(gone.id))

            @Suppress("UNCHECKED_CAST") val data = FullBackup.export(context).toMutableMap()
            @Suppress("UNCHECKED_CAST") val tables =
                (data["tables"] as Map<String, Any?>).toMutableMap()
            // The other feed as the version before wrote it: without the column.
            @Suppress("UNCHECKED_CAST") val feedRows = tables["feeds"] as List<Map<String, Any?>>
            tables["feeds"] = feedRows.map { if (it["url"] == older.url) it - "removed" else it }
            data["tables"] = tables
            dropFeeds("bk-feed-removed")
            assertTrue(feeds.all(withRemoved = true).none { it.url == gone.url })
            FullBackup.importRaw(context, data)

            assertTrue("no subscription", feeds.all().none { it.url == gone.url })
            assertNull(feeds.byUrl(gone.url))
            val back = feeds.all(withRemoved = true).single { it.url == gone.url }
            assertTrue(back.removed)
            assertEquals(1, back.saved)
            assertEquals(listOf("bk-keep"), feeds.items(savedOnly = true, limit = 1000).filter { it.feedId == back.id }.map { it.guid })
            assertTrue("a subscription", feeds.all().any { it.url == older.url })
        } finally {
            dropFeeds("bk-feed-removed")
            dropFeeds("bk-feed-older")
        }
    }

    /** "Backup everything": todos, notes, feeds, script stores and pins survive export → wipe → import. */
    @Test
    fun fullBackupRoundTrip() {
        val todos = com.mtwabpin.kolahal.productivity.TodoStore.get(context)
        val notes = com.mtwabpin.kolahal.productivity.NoteStore.get(context)
        val feeds = com.mtwabpin.kolahal.feeds.FeedRepository.get(context)
        val todoId = todos.add("bk todo")
        notes.add("bk note")
        val feed = feeds.add("https://example.com/bk-feed.xml")
        val script = scripts.create("bktest", ScriptLang.LUA, "return 1")
        KvStore(context, ScriptRepository.scopeOf(script.id)).set("seen", "42")
        prefs.setPinned("bk/pin#0", true)

        val file = File(context.cacheDir, "kolahal-full-backup-test.json")
        val uri = Uri.fromFile(file)
        Backup(context).export(uri)

        // Wipe: the script comes back with a new id, so its store must follow it by name.
        todos.remove(todoId)
        notes.all().filter { it.text == "bk note" }.forEach { notes.remove(it.id) }
        feeds.remove(feed.id)
        scripts.delete(script.id)
        prefs.setPinned("bk/pin#0", false)

        val r = Backup(context).import(uri)
        assertTrue(r.full)
        assertTrue(todos.all().any { it.text == "bk todo" })
        assertTrue(notes.all().any { it.text == "bk note" })
        assertTrue(feeds.all().any { it.url == "https://example.com/bk-feed.xml" })
        assertTrue(AppPrefs.get(context).isPinned("bk/pin#0"))
        val restored = scripts.byName("bktest")!!
        assertEquals("42", KvStore(context, ScriptRepository.scopeOf(restored.id)).get("seen"))

        todos.all().filter { it.text == "bk todo" }.forEach { todos.remove(it.id) }
        notes.all().filter { it.text == "bk note" }.forEach { notes.remove(it.id) }
        dropFeeds("bk-feed")
        prefs.setPinned("bk/pin#0", false)
        file.delete()
    }

    /** Your own script whose name an app also has comes back from a backup (switched off, as all do). */
    @Test
    fun aScriptNamedLikeAnAppComesBack() {
        val apps = com.mtwabpin.kolahal.apps.AppRepository.get(context)
        apps.refresh()
        eventually(5_000) { apps.apps.value.isNotEmpty() }
        val name = apps.apps.value.map { it.label.lowercase().replace(Regex("[^a-z0-9]"), "") }
            .first {
                it.length in 3..40 && it !in com.mtwabpin.kolahal.commands.CommandCatalog.RESERVED_NAMES && scripts.byName(
                    it
                ) == null
            }
        assertNotNull(com.mtwabpin.kolahal.script.ScriptNames.appNamed(context, name))
        val file = File(context.cacheDir, "kolahal-backup-app-name.json")
        try {
            scripts.create(name, ScriptLang.LUA, "return 1")
            Backup(context).export(Uri.fromFile(file))
            scripts.byName(name)?.let { scripts.delete(it.id) }
            val r = Backup(context).import(Uri.fromFile(file))
            assertTrue(r.skipped.toString(), r.skipped.none { name in it })
            assertFalse(scripts.byName(name)!!.enabled)
        } finally {
            scripts.byName(name)?.let { scripts.delete(it.id) }
            file.delete()
        }
    }

    /** Updating from 0.4.1 deletes the old `── name · 22:40 ──` lines, and only those. */
    @Test
    fun oldRunHeadersGoOnUpdate() {
        val db = android.database.sqlite.SQLiteDatabase.create(null)
        try {
            db.execSQL("CREATE TABLE logs (id INTEGER PRIMARY KEY AUTOINCREMENT, ts INTEGER NOT NULL, kind TEXT NOT NULL, source TEXT, text TEXT NOT NULL, ctx TEXT)")
            fun add(kind: LogKind, text: String, ctx: LogContext) = db.execSQL(
                "INSERT INTO logs (ts, kind, text, ctx) VALUES (0, ?, ?, ?)",
                arrayOf<Any?>(kind.key, text, ctx.toJson()),
            )
            add(
                LogKind.INFO,
                "── hn · 1:00 PM ──",
                LogContext.of(LogContext.SCRIPT to "hn", LogContext.RUN_HEADER to "1")
            )
            add(LogKind.INFO, "── Feeds · 1:00 PM ──", LogContext.of(LogContext.RUN_HEADER to "1"))
            // A line that only mentions the word, in its text or a value, stays.
            add(LogKind.INFO, "runheader", LogContext.of(LogContext.COPY to "\"runheader\""))
            add(LogKind.SCRIPT, "a story", LogContext.of(LogContext.SCRIPT to "hn"))
            assertEquals(2, Db.dropRunHeaders(db))
            val left = db.rawQuery("SELECT text FROM logs ORDER BY id", null)
                .use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
            assertEquals(listOf("runheader", "a story"), left)
        } finally {
            db.close()
        }
    }

    /** Updating from 0.5.0 (version 8) adds when each script last changed: none yet for the scripts already there. */
    @Test
    fun scriptsGetAChangeTimeOnUpdate() {
        val db = android.database.sqlite.SQLiteDatabase.create(null)
        try {
            // The scripts table of version 8, as onCreate made it, with one script.
            db.execSQL(
                "CREATE TABLE scripts (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL UNIQUE, lang TEXT NOT NULL, code TEXT NOT NULL, " +
                        "interval_min INTEGER NOT NULL DEFAULT 0, enabled INTEGER NOT NULL DEFAULT 1, notify INTEGER NOT NULL DEFAULT 0, " +
                        "last_run INTEGER, last_status TEXT, at_times TEXT, access TEXT)",
            )
            db.execSQL("CREATE TABLE logs (id INTEGER PRIMARY KEY AUTOINCREMENT, ts INTEGER NOT NULL, kind TEXT NOT NULL, source TEXT, text TEXT NOT NULL, ctx TEXT, starred INTEGER NOT NULL DEFAULT 0)")
            db.execSQL("INSERT INTO scripts (name, lang, code) VALUES ('old', 'lua', 'return 1')")
            // Both processes may open the database after an update: the step runs once.
            Db.get(context).upgrade(db, 8)
            Db.get(context).upgrade(db, 8)
            val columns = db.rawQuery("PRAGMA table_info(scripts)", null).use { c ->
                buildList {
                    while (c.moveToNext()) add(
                        c.getString(
                            c.getColumnIndexOrThrow("name")
                        )
                    )
                }
            }
            assertTrue(columns.toString(), "changed_at" in columns)
            db.rawQuery("SELECT changed_at FROM scripts WHERE name = 'old'", null)
                .use { c -> assertTrue(c.moveToFirst() && c.isNull(0)) }
        } finally {
            db.close()
        }
    }

    /**
     * Updating from 1.15.0 (version 16) keeps the internet of the plugins that had it without a `@uses` line, and only
     * theirs. One that was switched off stays off, and one that is off itself is asked when it is turned on.
     */
    @Test
    fun pluginsKeepTheInternetOnUpdate() {
        val db = android.database.sqlite.SQLiteDatabase.create(null)
        try {
            db.execSQL("CREATE TABLE scripts (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL UNIQUE, code TEXT NOT NULL, enabled INTEGER NOT NULL DEFAULT 1, access TEXT)")
            fun add(name: String, code: String, enabled: Boolean = true, access: String? = null) = db.execSQL(
                "INSERT INTO scripts (name, code, enabled, access) VALUES (?, ?, ?, ?)", arrayOf<Any?>(name, code, if (enabled) 1 else 0, access),
            )
            add("on", "http.get('https://example.com')", access = "{\"clipboard\":true}")
            add("denied", "http.get('https://example.com')", access = "{\"internet\":false}")
            add("off", "http.get('https://example.com')", enabled = false)
            add("offline", "-- no http here\nlog('x')")
            add("declared", "-- @uses internet\nhttp.get('https://example.com')")
            add("termux", "-- @uses termux\ntermux.run('ls')", access = "{\"termux\":true}")
            // An update that was interrupted runs the step again.
            Db.get(context).upgrade(db, 16)
            Db.get(context).upgrade(db, 16)
            val rows = db.rawQuery("SELECT name, keeps_internet, access FROM scripts ORDER BY id", null).use { c ->
                buildList { while (c.moveToNext()) add(Triple(c.getString(0), c.getInt(1), com.mtwabpin.kolahal.script.ScriptAccess.parse(c.getString(2)))) }
            }
            assertEquals(
                listOf(
                    Triple("on", 1, mapOf("clipboard" to true, "internet" to true)),
                    Triple("denied", 1, mapOf("internet" to false)),
                    Triple("off", 1, emptyMap<String, Boolean>()),
                    Triple("offline", 0, emptyMap<String, Boolean>()),
                    Triple("declared", 0, mapOf("internet" to true)),
                    Triple("termux", 0, mapOf("termux" to true, "internet" to true)),
                ),
                rows,
            )
            // A plugin whose code changed since isn't looked at again.
            db.execSQL("UPDATE scripts SET keeps_internet = 0, access = NULL WHERE name = 'on'")
            Db.get(context).upgrade(db, 16)
            db.rawQuery("SELECT keeps_internet, access FROM scripts WHERE name = 'on'", null).use { c ->
                assertTrue(c.moveToFirst() && c.getInt(0) == 0 && c.isNull(1))
            }
        } finally {
            db.close()
        }
    }

    /** A script's change time is set when it is made, and moves when its code or name changes; Undo of an update puts it back. */
    @Test
    fun aScriptsChangeTimeFollowsItsCodeAndName() {
        val start = System.currentTimeMillis()
        val s = scripts.create("bktest", ScriptLang.LUA, "return 1")
        assertTrue("${s.changedAt} >= $start", (s.changedAt ?: 0) >= start)
        fun older() = scripts.putBack(scripts.byId(s.id)!!.copy(changedAt = 1L))
            .let { assertEquals(1L, scripts.byId(s.id)!!.changedAt) }
        older()
        scripts.saveCode(s.id, "return 2", byUser = true)
        assertTrue((scripts.byId(s.id)!!.changedAt ?: 0) >= start)
        older()
        scripts.replaceCode(s.id, "return 3")
        assertTrue((scripts.byId(s.id)!!.changedAt ?: 0) >= start)
        older()
        scripts.rename(s.id, "bknew")
        assertTrue((scripts.byId(s.id)!!.changedAt ?: 0) >= start)
        // A run is no change.
        older()
        scripts.recordRun(s.id, "ok")
        assertEquals(1L, scripts.byId(s.id)!!.changedAt)
        // putBack also clears it, for a script that had none.
        scripts.putBack(scripts.byId(s.id)!!.copy(changedAt = null))
        assertNull(scripts.byId(s.id)!!.changedAt)
    }

    /** A backup from 0.4.1 or before brings its log back without the old `── name · 22:40 ──` lines. */
    @Test
    fun oldRunHeadersStayBehindOnRestore() {
        val logs = LogRepository.get(context)
        val header = logs.add(
            LogKind.INFO,
            "── bk · 1:00 PM ──",
            "bk",
            LogContext.of(LogContext.RUN_HEADER to "1")
        )
        val line = logs.add(LogKind.SCRIPT, "bk line", "bk")
        val file = File(context.cacheDir, "kolahal-backup-headers.json")
        try {
            Backup(context).export(Uri.fromFile(file))
            Backup(context).import(Uri.fromFile(file))
            val back = logs.recent(limit = 50).filter { it.source == "bk" }.map { it.text }
            assertEquals(listOf("bk line"), back)
        } finally {
            logs.delete(header)
            logs.delete(line)
            logs.recent(limit = 50).filter { it.source == "bk" }.forEach { logs.delete(it.id) }
            file.delete()
        }
    }

    /** Exports and imports as on a phone whose log is new: its ids go on from the newest line restored. */
    private fun restoreOnANewPhone() {
        val file = File(context.cacheDir, "kolahal-backup-new-phone.json")
        try {
            Backup(context).export(Uri.fromFile(file))
            Db.get(context).writableDatabase.delete("sqlite_sequence", "name = 'logs'", null)
            Backup(context).import(Uri.fromFile(file))
        } finally {
            file.delete()
        }
    }

    /** A line that stays out of backups, as notification lines do. */
    private fun LogRepository.addPrivate() =
        add(
            LogKind.SCRIPT,
            "bk notification",
            "bk",
            LogContext.of(com.mtwabpin.kolahal.notifications.KolahalNotificationListener.CTX_KEY to "1")
        )

    /** Hidden up to a line that stays behind: what was hidden stays hidden, and the next line shows. */
    @Test
    fun aHidePastTheRestoredLinesKeepsNewLinesInView() {
        val logs = LogRepository.get(context)
        val old = logs.add(LogKind.OUTPUT, "bk old")
        logs.hideScreen(logs.addPrivate())
        restoreOnANewPhone()
        assertTrue(logs.isHidden(old))
        val new = logs.add(LogKind.OUTPUT, "bk new")
        assertFalse(logs.isHidden(new))
        assertTrue(logs.recent(limit = 50).any { it.id == new })
    }

    /** A hide within the restored lines comes back as it was: the lines up to it hidden, the rest in view. */
    @Test
    fun aHideWithinTheRestoredLinesStaysWhereItWas() {
        val logs = LogRepository.get(context)
        val hidden = logs.add(LogKind.OUTPUT, "bk hidden")
        val shown = logs.add(LogKind.OUTPUT, "bk shown")
        logs.hideScreen(hidden)
        restoreOnANewPhone()
        assertTrue(logs.isHidden(hidden))
        assertFalse(logs.isHidden(shown))
        assertEquals(
            listOf(shown),
            logs.recent(limit = 50).map { it.id }.filter { it == hidden || it == shown })
    }

    /** A cleared screen leaves only its commands: they stay out of view and in ↑ history, and the next line shows. */
    @Test
    fun aClearPastTheRestoredLinesKeepsNewLinesInView() {
        val logs = LogRepository.get(context)
        val command = logs.add(LogKind.COMMAND, "bk command")
        logs.add(LogKind.OUTPUT, "bk output")
        logs.purgeCleared(logs.clearScreen().upTo)
        restoreOnANewPhone()
        assertTrue(logs.recent(limit = 50).none { it.id == command })
        assertTrue("bk command" in logs.commandHistory())
        val new = logs.add(LogKind.OUTPUT, "bk new")
        assertTrue(logs.recent(limit = 50).any { it.id == new })
    }

    /** ↑ history emptied at a line that stays behind: it stays empty of the old commands, and new ones are recalled. */
    @Test
    fun historyEmptiedPastTheRestoredLinesRecallsNewCommands() {
        val logs = LogRepository.get(context)
        logs.add(LogKind.COMMAND, "bk old command")
        logs.addPrivate()
        logs.clearHistory()
        restoreOnANewPhone()
        assertFalse("bk old command" in logs.commandHistory())
        logs.add(LogKind.COMMAND, "bk new command")
        assertTrue("bk new command" in logs.commandHistory())
    }

    /** Seen up to a line that stays behind: the seen mark, which `log.fresh` hides up to, comes down with it. */
    @Test
    fun whatWasSeenStaysWithinTheRestoredLines() {
        val logs = LogRepository.get(context)
        logs.add(LogKind.OUTPUT, "bk old")
        val notification = logs.addPrivate()
        logs.seenUpTo = notification
        restoreOnANewPhone()
        assertTrue(logs.seenUpTo < notification)
    }

    /** Other people's messages and numbers, and a private space's apps, stay on the phone. */
    @Test
    fun privateLinesStayOutOfBackups() {
        val logs = LogRepository.get(context)
        val before = logs.maxId()
        val file = File(context.cacheDir, "kolahal-backup-private.json")
        val kept = listOf(
            "Launched bkline-plain",
            "Launched bkline-work [W]",
            "bkline-word [Sunday] plans",
            "bkline-brackets [S]a"
        )
        kept.forEach { logs.add(LogKind.INFO, it) }
        logs.add(LogKind.INFO, "Launched bkline-launched [S]")
        logs.add(LogKind.INFO, "Updated bkline-updated [S] ↑\ncom.example\n1.0", "apps")
        logs.add(LogKind.INFO, "Uninstalled bkline-gone [S] −", "apps")
        logs.add(LogKind.OUTPUT, "Call from bkline-call", CallEvents.SOURCE)
        logs.add(LogKind.COMMAND, "call bkline-typed")
        logs.add(LogKind.COMMAND, "text bkline-sms running late")
        logs.add(LogKind.COMMAND, "clear && sms bkline-chained running late")
        logs.add(LogKind.COMMAND, "todo bkline-command")
        logs.add(
            LogKind.OUTPUT,
            "bkline-grid, Maps",
            ctx = LogContext.of(LogContext.APPS to "[]", LogContext.COPY to "bkline-grid [S]\nMaps")
        )
        logs.add(
            LogKind.INFO,
            "Dialing bkline-number",
            ctx = LogContext.of(LogContext.PHONE to "5550100")
        )
        try {
            file.writeText(Backup(context).text())
            val text = file.readText()
            for (line in kept) assertTrue(line, text.contains(line))
            assertTrue(text.contains("bkline-command"))
            for (word in listOf(
                "launched",
                "updated",
                "gone",
                "call",
                "number",
                "typed",
                "sms",
                "chained",
                "grid"
            )) assertFalse(word, text.contains("bkline-$word"))
        } finally {
            logs.recent(50).filter { it.id > before }.forEach { logs.delete(it.id) }
            file.delete()
        }
    }

    /** Its apps' pins, labels, hidden flags and launches too, known by the serial in their keys. */
    @Test
    fun aPrivateSpacesAppsStayOutOfTheirSettings() {
        val theirs = "com.bank/.Main#11"
        val mine = "com.maps/.Main#0"
        val entries = mapOf(
            "hidden:$theirs" to mapOf("b" to true), "hidden:$mine" to mapOf("b" to true),
            "label:$theirs" to mapOf("s" to "x"), "launch:$theirs" to mapOf("s" to "1:2"),
            "pinned" to mapOf("s" to "$theirs\n$mine"),
        )
        val kept = FullBackup.withoutPrivateApps(entries) { it == 11L }
        assertEquals(setOf("hidden:$mine", "pinned"), kept.keys)
        assertEquals(mapOf("s" to mine), kept["pinned"])
        assertEquals(entries, FullBackup.withoutPrivateApps(entries) { false })
    }

    /**
     * A plugin's call can be what starts home: the backup waits until home has read its themes and shaders, and there
     * is none if that takes too long. ([PluginBackup.fromHome], in BackupUploadTest, finds the app's own start done.)
     */
    @Test
    fun aPluginsBackupWaitsForHomesStart() {
        val ready = java.util.concurrent.CountDownLatch(1)
        val early = PluginBackup.writeForRun(context, ready, waitMs = 50)
        assertEquals("Kolahal is still starting", early.getString("error"))
        assertNull(early.getString("file"))
        ready.countDown()
        val name = PluginBackup.writeForRun(context, ready, waitMs = 50).getString("file")
        assertNotNull(name)
        assertTrue(File(File(context.cacheDir, "plugin-backup"), name!!).delete())
    }

    /**
     * A plugin's secrets stay on the phone: no backup has one, neither its value nor the sealed text it is stored as.
     * A file that names one anyway doesn't replace this phone's, nor add another.
     */
    @Test
    fun secretsStayOutOfBackups() {
        val store = com.mtwabpin.kolahal.script.SecretStore(context)
        val scope = Stores.SECRET_PREFIX + "bktest"
        val kv = KvStore(context, scope)
        val file = File(context.cacheDir, "kolahal-backup-secrets.json")
        store.set("bktest", "key", "bk-secret-value", listOf("example.com"))
        try {
            val sealed = kv.get("key")!!
            val text = Backup(context).text()
            assertFalse(text.contains(scope))
            assertFalse(text.contains("bk-secret-value"))
            // As the file would write it: base64 may hold a slash.
            assertFalse(text.contains(Json.stringify(sealed).trim('"')))

            @Suppress("UNCHECKED_CAST") val root = (Json.parse(text) as Map<String, Any?>).toMutableMap()
            @Suppress("UNCHECKED_CAST") val data = (root["data"] as Map<String, Any?>).toMutableMap()
            @Suppress("UNCHECKED_CAST") val tables = (data["tables"] as Map<String, Any?>).toMutableMap()
            tables["kv"] = (tables["kv"] as List<*>) + listOf(
                mapOf("scope" to scope, "k" to "key", "v" to "planted"),
                mapOf("scope" to scope, "k" to "other", "v" to "planted"),
            )
            data["tables"] = tables
            root["data"] = data
            file.writeText(Json.stringify(root))
            Backup(context).import(Uri.fromFile(file))
            assertEquals("bk-secret-value", store.get("bktest", "key")?.value)
            assertNull(kv.get("other"))
        } finally {
            kv.set("key", null)
            kv.set("other", null)
            file.delete()
        }
    }

    /** What `http.cached` keeps is only a cache, and one from before 0.4.9 can hold a key. */
    @Test
    fun cachedResponsesStayOutOfBackups() {
        val repo = ScriptRepository.get(context)
        val script = repo.create("bkcache", ScriptLang.LUA, "log('x')")
        // The store of lines typed at the prompt goes into a backup as it is, but not this.
        val prompt = KvStore(context, Stores.PROMPT)
        try {
            prompt.set("http.cache:https://example.com/", "bk-typed-response")
            prompt.set("bk-typed", "kept")
            KvStore(context, ScriptRepository.scopeOf(script.id)).apply {
                set("http.cache:https://example.com/", "a response")
                set("mine", "kept")
            }
            val stores = FullBackup.export(context)["scriptStores"] as Map<*, *>
            assertEquals(mapOf("mine" to "kept"), stores["bkcache"])
            val kv = ((FullBackup.export(context)["tables"] as Map<*, *>)["kv"] as List<*>).filterIsInstance<Map<*, *>>()
            assertEquals(listOf("kept"), kv.filter { it["scope"] == Stores.PROMPT && "bk-typed" in it.toString() }.map { it["v"] })
        } finally {
            prompt.set("http.cache:https://example.com/", null)
            prompt.set("bk-typed", null)
            repo.delete(script.id)
        }
    }

    /** A private space's line that names no [S]: its profile's serial says so. */
    @Test
    fun aPrivateProfilesSerialCountsToo() {
        val ctx = LogContext.of(LogContext.USER to "11").toJson()
        val row = mapOf("text" to "Opened something", "source" to null, "ctx" to ctx)
        assertTrue(FullBackup.private(row) { it == 11L })
        assertFalse(FullBackup.private(row) { it == 12L })
    }

    /**
     * A profile that Android doesn't list may be the private space, which it lists only for the home app: its
     * lines and its apps' settings stay on the phone too, in both parts of the file. Your own stay in.
     */
    @Test
    fun aProfileThatIsntListedStaysOutOfBackups() {
        org.junit.Assume.assumeTrue(com.mtwabpin.kolahal.apps.ProfileMemory.hasPrivateSpaces)
        val logs = LogRepository.get(context)
        val before = logs.maxId()
        val gone = "com.example.bkgone/.Main#987654"
        val mine = "com.example.bkmine/.Main#0"
        logs.add(LogKind.INFO, "Launched bkline-gone", ctx = LogContext.of(LogContext.USER to "987654"))
        logs.add(LogKind.INFO, "Launched bkline-mine", ctx = LogContext.of(LogContext.USER to "0"))
        try {
            for (key in listOf(gone, mine)) {
                prefs.setHidden(key, true)
                prefs.setLabel(key, "bk label")
                prefs.setPinned(key, true)
            }
            val text = Backup(context).text()
            assertFalse(text.contains("bkline-gone"))
            assertFalse(text.contains("bkgone"))
            assertTrue(text.contains("bkline-mine"))
            assertTrue(text.contains("bkmine"))
        } finally {
            for (key in listOf(gone, mine)) {
                prefs.setHidden(key, false)
                prefs.setLabel(key, null)
                prefs.setPinned(key, false)
            }
            logs.recent(50).filter { it.id > before }.forEach { logs.delete(it.id) }
        }
    }

    /**
     * A backup leaves out what is kept of a private space's apps, and a restore of it on the same phone leaves that alone: they
     * stay hidden, keep their names, their launches and their place among the pins. Also what an older version kept with the
     * other apps' and that wasn't moved yet.
     */
    @Test
    fun aRestoreLeavesAPrivateSpacesAppsAlone() {
        org.junit.Assume.assumeTrue(com.mtwabpin.kolahal.apps.ProfileMemory.hasPrivateSpaces)
        val theirs = "com.example.bkgone/.Main#987654"
        val first = "com.example.bkfirst/.Main#0"
        val last = "com.example.bklast/.Main#0"
        val usage = Stores.APP_USAGE.open(context)
        val apps = Stores.APPS.open(context)
        val file = File(context.cacheDir, "kolahal-backup-private-apps.json")
        try {
            for (key in listOf(first, theirs, last)) prefs.setPinned(key, true)
            prefs.setHidden(theirs, true)
            prefs.setLabel(theirs, "bk label")
            prefs.recordLaunch(theirs)
            val pins = prefs.pinned()
            val launch = usage.getString("launch:$theirs", null)
            assertNotNull(launch)
            Backup(context).export(Uri.fromFile(file))
            for (older in listOf(false, true)) {
                if (older) {
                    Stores.PRIVATE_APPS.open(context).edit().clear().commit()
                    apps.edit().putBoolean("hidden:$theirs", true).putString("label:$theirs", "bk label")
                        .putString(AppPrefs.PINNED, AppPrefs.formatPinned(pins)).commit()
                }
                Backup(context).import(Uri.fromFile(file))
                assertTrue(prefs.isHidden(theirs))
                assertEquals("bk label", prefs.label(theirs))
                assertEquals(launch, usage.getString("launch:$theirs", null))
                assertEquals(pins, prefs.pinned())
            }
        } finally {
            for (key in listOf(first, theirs, last)) {
                prefs.setHidden(key, false)
                prefs.setLabel(key, null)
                prefs.setPinned(key, false)
            }
            usage.edit().remove("launch:$theirs").commit()
            file.delete()
        }
    }

    /** A repeat this version can't read must not come back to crash the app when it's due. */
    @Test
    fun aReminderRepeatItCantReadComesBackWithoutIt() {
        val store = com.mtwabpin.kolahal.productivity.ReminderStore.get(context)
        val good = store.add(System.currentTimeMillis() + 3_600_000, "bkrem-good", "day")
        val bad = store.add(System.currentTimeMillis() + 3_600_000, "bkrem-bad", "day")
        try {
            @Suppress("UNCHECKED_CAST") val data = FullBackup.export(context).toMutableMap()
            @Suppress("UNCHECKED_CAST") val tables =
                (data["tables"] as Map<String, Any?>).toMutableMap()
            @Suppress("UNCHECKED_CAST") val rows = tables["reminders"] as List<Map<String, Any?>>
            tables["reminders"] =
                rows.map { if (it["text"] == "bkrem-bad") it + ("repeat_rule" to "biweekly") else it }
            data["tables"] = tables
            FullBackup.importRaw(context, data)
            val back = store.all()
            assertEquals("day", back.single { it.text == "bkrem-good" }.repeat)
            assertNull(back.single { it.text == "bkrem-bad" }.repeat)
        } finally {
            store.all().filter { it.text.startsWith("bkrem-") }.forEach { store.remove(it.id) }
        }
    }

    /** A restore sets the alarms of the backup's reminders: one deleted here since then has its alarm again. */
    @Test
    fun aRestoreSetsTheRemindersAlarms() {
        val store = com.mtwabpin.kolahal.productivity.ReminderStore.get(context)
        val file = File(context.cacheDir, "kolahal-backup-alarms.json")
        val at = System.currentTimeMillis() + 3 * 3_600_000L
        val r = store.add(at, "bkalarm")
        try {
            Backup(context).export(Uri.fromFile(file))
            store.remove(r.id)
            Backup(context).import(Uri.fromFile(file))
            val back = store.all().single { it.text == "bkalarm" }
            assertEquals(at, back.at)
            assertTrue("its alarm isn't set", reminderAlarmSet(context, back.id))
        } finally {
            store.all().filter { it.text == "bkalarm" }.forEach {
                com.mtwabpin.kolahal.productivity.ReminderScheduler.cancel(context, it.id)
                store.remove(it.id)
            }
            file.delete()
        }
    }

    /**
     * What a reminder opens travels with a backup. A backup from before it (1.15) has no such column and loads as it
     * is, and one that was edited opens no more than a web page or an app.
     */
    @Test
    fun whatAReminderOpensComesBack() {
        val store = com.mtwabpin.kolahal.productivity.ReminderStore.get(context)
        val link = LogContext.of(LogContext.URL to "https://example.com/bkopens")
        val at = System.currentTimeMillis() + 3_600_000
        for (name in listOf("link", "old", "edited")) store.add(at, "bkopens-$name", opens = link)
        try {
            @Suppress("UNCHECKED_CAST") val data = FullBackup.export(context).toMutableMap()
            @Suppress("UNCHECKED_CAST") val tables = (data["tables"] as Map<String, Any?>).toMutableMap()
            @Suppress("UNCHECKED_CAST") val rows = tables["reminders"] as List<Map<String, Any?>>
            tables["reminders"] = rows.map {
                when (it["text"]) {
                    "bkopens-old" -> it - "opens"
                    "bkopens-edited" -> it + ("opens" to """{"url":"tel:5550100","run":"clear all"}""")
                    else -> it
                }
            }
            data["tables"] = tables
            FullBackup.importRaw(context, data)
            val back = store.all().filter { it.text.startsWith("bkopens-") }.associate { it.text.removePrefix("bkopens-") to it.opens }
            assertEquals(mapOf("link" to link, "old" to null, "edited" to null), back)
        } finally {
            store.all().filter { it.text.startsWith("bkopens-") }.forEach { store.remove(it.id) }
        }
    }

    /** The reminders that went off travel with a backup, handled or not, and come back as they were. */
    @Test
    fun theRemindersThatWentOffComeBack() {
        val store = com.mtwabpin.kolahal.productivity.ReminderStore.get(context)
        val open = store.moveToPast(store.add(1, "bkpast-open"), at = 1_000L)
        val handled = store.moveToPast(store.add(1, "bkpast-handled"), at = 2_000L)
        store.markHandled(handled.reminder)
        try {
            val data = FullBackup.export(context)
            store.removePast(open.id)
            store.removePast(handled.id)
            FullBackup.importRaw(context, data)
            val back = store.past().filter { it.text.startsWith("bkpast-") }
            assertEquals(listOf(handled.copy(handled = true), open), back)
        } finally {
            store.past().filter { it.text.startsWith("bkpast-") }.forEach { store.removePast(it.id) }
        }
    }

    /** A backup made before the history (1.10) has none: its restore keeps the history this phone has. */
    @Test
    fun aBackupWithoutTheHistoryKeepsThisPhones() {
        val store = com.mtwabpin.kolahal.productivity.ReminderStore.get(context)
        try {
            @Suppress("UNCHECKED_CAST") val data = FullBackup.export(context).toMutableMap()
            @Suppress("UNCHECKED_CAST") val tables =
                (data["tables"] as Map<String, Any?>).toMutableMap()
            tables.remove(com.mtwabpin.kolahal.productivity.ReminderStore.PAST)
            data["tables"] = tables
            val here = store.moveToPast(store.add(1, "bkpast-here"), at = 3_000L)
            FullBackup.importRaw(context, data)
            assertEquals(here, store.pastById(here.id))
        } finally {
            store.past().filter { it.text.startsWith("bkpast-") }.forEach { store.removePast(it.id) }
        }
    }

    /** A row over the 2 MB a query reads through would hide every plugin and the log, and end all backups: it never gets in. */
    @Test
    fun aPluginTooLargeToReadBackIsRefused() {
        // Each of these letters takes three bytes: under a million letters, over the limit.
        val code = "-- " + "न".repeat(800_000)
        assertTrue(runCatching { scripts.create("bktest", ScriptLang.LUA, code) }.isFailure)
        assertEquals(
            com.mtwabpin.kolahal.script.ScriptImport.Outcome.Skipped(com.mtwabpin.kolahal.script.ScriptImport.Why.CodeTooLarge),
            com.mtwabpin.kolahal.script.ScriptImport(context).add("bktest", ScriptLang.LUA, code),
        )
        assertNull(scripts.byName("bktest"))
        val s = scripts.create("bktest", ScriptLang.LUA, "log('a')", enabled = false)
        assertTrue(runCatching { scripts.saveCode(s.id, code) }.isFailure)
        assertTrue(runCatching { scripts.replaceCode(s.id, code) }.isFailure)
        assertEquals("log('a')", scripts.byId(s.id)?.code)
        // One from before the limit: the plugins can't be read, and the clean-up at an update's first start mends it.
        Db.get(context).writableDatabase.execSQL("UPDATE scripts SET code = ? WHERE id = ?", arrayOf<Any>(code, s.id))
        assertTrue(runCatching { scripts.all() }.isFailure)
        KvStore.repairOversized(context)
        assertTrue(scripts.all().none { it.name == "bktest" })
    }

    /** SQLite would read this mark as the other byte order, and store a value three times as large as was counted. */
    @Test
    fun aStoredValueThatStartsWithAByteOrderMarkComesBack() {
        val store = KvStore(context, Stores.SCRIPT_PREFIX + "bk-mark")
        try {
            // Three bytes a letter: a million of them would be over the limit of one value, and is refused.
            assertThrows(IllegalArgumentException::class.java) { store.set("k", "\uFFFE" + "a".repeat(1_000_000)) }
            val rest = "a".repeat(300_000)
            store.set("k", "\uFFFE" + rest)
            assertEquals("\uFFFD" + rest, store.get("k"))
            assertNotNull(com.mtwabpin.kolahal.data.FullBackup.export(context)["tables"])
        } finally {
            store.takeAll()
        }
    }

    /** The database counts up from the highest number it had: after the largest there is, no line could be added. */
    @Test
    fun aRowNumberedNearTheLargestIsLeftOut() {
        val rows = listOf(
            mapOf("id" to Long.MAX_VALUE, "ts" to 1L, "kind" to LogKind.INFO.key, "text" to "bk last"),
            mapOf("id" to 7L, "ts" to 1L, "kind" to LogKind.INFO.key, "text" to "bk seven"),
        )
        val skipped = ArrayList<String>()
        FullBackup.importRaw(context, mapOf("tables" to mapOf("logs" to rows)), skipped)
        assertEquals(1, skipped.count { it.startsWith("1 of the file's") })
        val logs = LogRepository.get(context)
        logs.add(LogKind.INFO, "bk next")
        assertTrue(logs.recent(limit = 5).any { it.text == "bk next" })
    }

    /**
     * A row too big to read back (over the 2 MB a query reads through) is left out of a restore, so
     * an edited file can't break the screens that read its table. The rows beside it come back.
     */
    @Test
    fun aRowTooBigToReadIsLeftOut() {
        val db = Db.get(context).writableDatabase
        fun notes() =
            db.rawQuery("SELECT text FROM notes WHERE text LIKE 'bknote-%'", null).use { c ->
                buildList { while (c.moveToNext()) add(c.getString(0).take(20)) }
            }
        try {
            @Suppress("UNCHECKED_CAST") val data = FullBackup.export(context).toMutableMap()
            @Suppress("UNCHECKED_CAST") val tables =
                (data["tables"] as Map<String, Any?>).toMutableMap()
            val now = System.currentTimeMillis()
            tables["notes"] = listOf(
                mapOf("text" to "bknote-small", "created" to now),
                mapOf("text" to "bknote-big" + "x".repeat(3 * 1024 * 1024), "created" to now),
            )
            data["tables"] = tables
            val skipped = ArrayList<String>()
            FullBackup.importRaw(context, data, skipped)
            assertEquals(listOf("bknote-small"), notes())
            assertTrue("the result says so: $skipped", "1 of the file's notes" in skipped)
        } finally {
            db.delete("notes", "text LIKE 'bknote-%'", null)
        }
    }

    /** A value with bad base64 (only an edited file has one) is left out of its row: the row and the rest of the restore come in. */
    @Test
    fun badBase64IsLeftOut() {
        val db = Db.get(context).writableDatabase
        fun notes() =
            db.rawQuery("SELECT text, pinned FROM notes WHERE text LIKE 'bknote-%'", null).use { c ->
                buildList { while (c.moveToNext()) add(c.getString(0) to c.getLong(1)) }
            }
        try {
            @Suppress("UNCHECKED_CAST") val data = FullBackup.export(context).toMutableMap()
            @Suppress("UNCHECKED_CAST") val tables =
                (data["tables"] as Map<String, Any?>).toMutableMap()
            tables["notes"] = (tables["notes"] as List<*>) + listOf(
                // One character is no base64 at all: Android's decoder skips letters outside its alphabet, so "!!" would be an empty value.
                mapOf("text" to "bknote-b64", "created" to System.currentTimeMillis(), "pinned" to mapOf("base64" to "A")),
            )
            data["tables"] = tables
            // The preferences come in after the tables.
            @Suppress("UNCHECKED_CAST") val files = (data["prefs"] as Map<String, Any?>).toMutableMap()
            @Suppress("UNCHECKED_CAST") val saved = (files["launcher"] as? Map<String, Any?>).orEmpty()
            files["launcher"] = saved + ("bk-after" to mapOf("b" to true))
            data["prefs"] = files
            FullBackup.importRaw(context, data)
            assertEquals(listOf("bknote-b64" to 0L), notes())
            assertTrue(Stores.LAUNCHER.open(context).getBoolean("bk-after", false))
        } finally {
            db.delete("notes", "text LIKE 'bknote-%'", null)
            Stores.LAUNCHER.open(context).edit().remove("bk-after").commit()
        }
    }

    /**
     * A row its table refuses (only an edited file has one: an item whose feed was taken out, a note without its text)
     * is left out, and the import says so. Everything else comes back.
     */
    @Test
    fun rowsThatDontFitAreLeftOut() {
        val db = Db.get(context).writableDatabase
        fun notes() = db.rawQuery("SELECT text FROM notes WHERE text LIKE 'bknote-%'", null).use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0)) }
        }
        val feeds = com.mtwabpin.kolahal.feeds.FeedRepository.get(context)
        val feed = feeds.add("https://example.com/bk-feed-orphan.xml")
        val now = System.currentTimeMillis()
        try {
            @Suppress("UNCHECKED_CAST") val data = FullBackup.export(context).toMutableMap()
            @Suppress("UNCHECKED_CAST") val tables = (data["tables"] as Map<String, Any?>).toMutableMap()
            fun item(guid: String, of: Long) =
                mapOf("feed_id" to of, "guid" to guid, "title" to guid, "fetched_at" to now)
            tables["items"] = listOf(item("bk-orphan", 987_654_321L), item("bk-kept", feed.id)) + (tables["items"] as List<*>)
            tables["notes"] = listOf(
                mapOf("created" to now),
                mapOf("unknown" to "column"),
                mapOf("text" to "bknote-kept", "created" to now),
            ) + (tables["notes"] as List<*>)
            data["tables"] = tables
            val skipped = ArrayList<String>()
            FullBackup.importRaw(context, data, skipped)
            assertEquals(listOf("2 of the file's notes", "1 of the file's feed items"), skipped)
            assertEquals(listOf("bknote-kept"), notes())
            assertEquals(listOf("bk-kept"), feeds.items(feed.id).map { it.guid })
        } finally {
            db.delete("notes", "text LIKE 'bknote-%'", null)
            dropFeeds("bk-feed-orphan")
        }
    }

    /** An import that ends with Kolahal's process can say nothing. The next start does, once. */
    @Test
    fun anImportThatWasKilledIsSaidAtTheNextStart() {
        val logs = LogRepository.get(context)
        fun said() = logs.recent(20).count { it.text.startsWith("Kolahal stopped in the middle of an import") }
        val before = said()
        ImportMark.sayStopped(context)
        assertEquals("nothing was stopped", before, said())
        // What a killed import leaves.
        ImportMark.file(context).writeText("")
        ImportMark.sayStopped(context)
        ImportMark.sayStopped(context)
        assertEquals(before + 1, said())
        assertFalse(ImportMark.file(context).exists())
    }

    /** A restore that can't go on (a full disk) says that it stopped partway, so home starts again; a file of settings alone doesn't. */
    @Test
    fun aRestoreThatFailsSaysItStoppedPartway() {
        val db = Db.get(context).writableDatabase
        val file = File(context.cacheDir, "kolahal-backup-partway.json")
        com.mtwabpin.kolahal.productivity.NoteStore.get(context).add("bk note")
        try {
            Backup(context).export(Uri.fromFile(file))
            // Any note written now fails, with an error that isn't about the row.
            db.execSQL("CREATE TEMP TRIGGER bk_fail BEFORE INSERT ON notes BEGIN SELECT abs(-9223372036854775807 - 1); END")
            val failure = runCatching { Backup(context).import(Uri.fromFile(file)) }.exceptionOrNull()
            assertTrue("$failure", failure is Backup.StoppedPartway)
            assertFalse("it was said, so the next start says nothing", ImportMark.file(context).exists())
        } finally {
            db.execSQL("DROP TRIGGER IF EXISTS bk_fail")
            file.delete()
        }
    }

    /**
     * Settings are text. A number or a switch among them (only an edited file has one) is left out
     * of a restore: read as text, it would break home at every start. One that is there anyway
     * reads as not set, and the next start drops it.
     */
    @Test
    fun aSettingThatIsntTextIsLeftOut() {
        val saved = context.getSharedPreferences("config", android.content.Context.MODE_PRIVATE)
        @Suppress("UNCHECKED_CAST") val data = FullBackup.export(context).toMutableMap()
        @Suppress("UNCHECKED_CAST") val files = (data["prefs"] as Map<String, Any?>).toMutableMap()
        @Suppress("UNCHECKED_CAST") val settings = (files["config"] as? Map<String, Any?>).orEmpty()
        files["config"] = settings + mapOf(
            Keys.FONT_SIZE.key to mapOf("i" to 18),
            Keys.THEME.key to mapOf("s" to "amber")
        )
        data["prefs"] = files
        FullBackup.importRaw(context, data)
        assertFalse(saved.contains(Keys.FONT_SIZE.key))
        assertEquals("amber", config[Keys.THEME])

        saved.edit().putInt(Keys.FONT_SIZE.key, 18).commit()
        assertEquals(Keys.FONT_SIZE.default, config[Keys.FONT_SIZE])
        config.migrate()
        assertFalse(saved.contains(Keys.FONT_SIZE.key))
        assertEquals("amber", config[Keys.THEME])
    }

    /**
     * A value of another kind than this phone holds under its name, in the files that come back as they are (only an
     * edited file has one), is left out of a restore: read as the kind Kolahal keeps, it would break home at every
     * start. A value of the same kind comes back.
     */
    @Test
    fun aValueOfAnotherKindIsLeftOut() {
        val launcher = Stores.LAUNCHER.open(context)
        val was = launcher.all["intro_shown"]
        launcher.edit().putBoolean("intro_shown", true).putBoolean("bk-switch", false).commit()
        try {
            @Suppress("UNCHECKED_CAST") val data = FullBackup.export(context).toMutableMap()
            @Suppress("UNCHECKED_CAST") val files = (data["prefs"] as Map<String, Any?>).toMutableMap()
            @Suppress("UNCHECKED_CAST") val saved = (files["launcher"] as? Map<String, Any?>).orEmpty()
            files["launcher"] = saved + mapOf(
                "intro_shown" to mapOf("s" to "true"),
                "bk-switch" to mapOf("b" to true),
            )
            data["prefs"] = files
            FullBackup.importRaw(context, data)
            assertFalse(launcher.contains("intro_shown"))
            assertFalse(launcher.getBoolean("intro_shown", false))
            assertTrue(launcher.getBoolean("bk-switch", false))
        } finally {
            launcher.edit().apply {
                if (was is Boolean) putBoolean("intro_shown", was) else remove("intro_shown")
                remove("bk-switch")
            }.commit()
        }
    }

    /**
     * On a new phone, which has no such key yet, a value of another kind comes in. It reads as not set: the app list
     * and home read every app's flag and name at each load.
     */
    @Test
    fun anAppsValueOfAnotherKindReadsAsNotSet() {
        val apps = Stores.APPS.open(context)
        val key = "com.example.bkkind/.Main#0"
        val pinned = apps.getString(AppPrefs.PINNED, null)
        try {
            apps.edit().putString("hidden:$key", "true").putBoolean("label:$key", true).putBoolean(AppPrefs.PINNED, true).commit()
            assertFalse(prefs.isHidden(key))
            assertFalse(key in prefs.hiddenKeys())
            assertNull(prefs.label(key))
            assertEquals(emptyList<String>(), prefs.pinned())
            // Set again, it is of the right kind.
            prefs.setHidden(key, true)
            assertTrue(prefs.isHidden(key))
            assertTrue(key in prefs.hiddenKeys())
        } finally {
            apps.edit().remove("hidden:$key").remove("label:$key").putString(AppPrefs.PINNED, pinned).commit()
        }
    }

    /** The boot `@on boot` last fired for is this phone's: restored, an older one would read as a new boot. */
    @Test
    fun theLastBootStaysOutOfBackups() {
        val triggers =
            context.getSharedPreferences("triggers", android.content.Context.MODE_PRIVATE)
        val was = triggers.getString("boot", null)
        triggers.edit().putString("boot", "count:7").commit()
        try {
            assertFalse("triggers" in (FullBackup.export(context)["prefs"] as Map<*, *>))
            // A backup from before this version has it: it stays out of the restore.
            @Suppress("UNCHECKED_CAST") val data = FullBackup.export(context).toMutableMap()
            data["prefs"] =
                (data["prefs"] as Map<String, Any?>) + ("triggers" to mapOf("boot" to mapOf("s" to "count:6")))
            FullBackup.importRaw(context, data)
            assertEquals("count:7", triggers.getString("boot", null))
        } finally {
            triggers.edit().putString("boot", was).commit()
        }
    }

    @Test
    fun thisPhonesRecordsStayOutOfBackups() {
        val packages = KvStore(context, "packages")
        packages.set("bk-device", "this phone")
        val file = File(context.cacheDir, "kolahal-backup-device.json")
        try {
            file.writeText(Backup(context).text())
            assertFalse(file.readText().contains("bk-device"))
            Backup(context).import(Uri.fromFile(file))
            assertEquals("this phone", packages.get("bk-device"))
        } finally {
            packages.set("bk-device", null)
            file.delete()
        }
    }

    /** What an export leaves out stays out of a restore, whatever the file holds: the notification copy, a store by id. */
    @Test
    fun aBackupCantBringInTheNotificationCopyOrAStoreById() {
        val script = scripts.create("bktest", ScriptLang.LUA, "log('x')")
        val scope = Stores.NOTIFICATIONS_MIRROR
        val key = com.mtwabpin.kolahal.notifications.KolahalNotificationListener.MIRROR_KEY
        val mirror = KvStore(context, scope)
        val was = mirror.get(key)
        val store = KvStore(context, ScriptRepository.scopeOf(script.id))
        store.set("mine", "kept")
        try {
            @Suppress("UNCHECKED_CAST") val data = FullBackup.export(context).toMutableMap()
            @Suppress("UNCHECKED_CAST") val tables =
                (data["tables"] as Map<String, Any?>).toMutableMap()
            @Suppress("UNCHECKED_CAST") val kv = tables["kv"] as List<Map<String, Any?>>
            tables["kv"] = kv + listOf(
                mapOf("scope" to scope, "k" to key, "v" to "[{\"title\":\"planted\"}]"),
                mapOf(
                    "scope" to ScriptRepository.scopeOf(script.id),
                    "k" to "mine",
                    "v" to "planted"
                ),
            )
            data["tables"] = tables
            FullBackup.importRaw(context, data)
            assertEquals(was, mirror.get(key))
            assertEquals("kept", store.get("mine"))
        } finally {
            mirror.set(key, was)
        }
    }

    /**
     * A plugin that was added after the backup was made stays through a restore of it, and so does what belongs to it: its
     * options, for its further widgets too, and the record that it came from Get plugins, without which it gets no updates.
     * One in the file has the file's options, and none set since.
     */
    @Test
    fun aPluginThatIsntInTheFileKeepsItsOptionsAndRecord() {
        val options = com.mtwabpin.kolahal.script.ScriptOptions(context)
        val catalog = ScriptCatalog(context)
        val file = File(context.cacheDir, "kolahal-backup-options.json")
        fun set(name: String, widget: String = "") =
            KvStore(context, com.mtwabpin.kolahal.script.ScriptOptions.scope(name, widget)).all()
        try {
            scripts.create("bktest", ScriptLang.LUA, "log('in the file')")
            options.set("bktest", "city", "Pune")
            catalog.record("bktest", "of the file")
            file.writeText(Backup(context).text())

            options.set("bktest", "city", "Delhi")
            options.set("bktest", "city", "Agra", widget = "2")
            catalog.record("bktest", "since")
            scripts.create("bknew", ScriptLang.LUA, "log('added since')")
            options.set("bknew", "city", "Goa")
            options.set("bknew", "city", "Leh", widget = "2")
            catalog.record("bknew", "its own")

            Backup(context).import(Uri.fromFile(file))
            assertEquals(mapOf("city" to "Pune"), set("bktest"))
            assertEquals(emptyMap<String, String>(), set("bktest", "2"))
            assertEquals("of the file", catalog.recorded("bktest"))
            assertNotNull(scripts.byName("bknew"))
            assertEquals(mapOf("city" to "Goa"), set("bknew"))
            assertEquals(mapOf("city" to "Leh"), set("bknew", "2"))
            assertEquals("its own", catalog.recorded("bknew"))
        } finally {
            file.delete()
            listOf("bktest", "bknew").forEach(catalog::forget)
        }
    }

    /** Nor does it lose the runs it set and its folder. One in the file does: what it stored is the file's, and it asks for its folder again. */
    @Test
    fun aPluginThatIsntInTheFileKeepsItsRunsAndFolder() {
        val code = "-- @uses schedule\nlog('x')"
        val file = File(context.cacheDir, "kolahal-backup-runs.json")
        val at = System.currentTimeMillis() + 86_400_000
        fun fill(id: Long, folder: String) {
            Db.get(context).writableDatabase.insertOrThrow(PlannedRuns.TABLE, null, android.content.ContentValues().apply {
                put("script", id)
                put("id", "later")
                put("at", at)
            })
            PluginFolders.remember(context, id, Uri.parse("content://bk/tree/$folder"))
        }
        try {
            val inFile = scripts.create("bktest", ScriptLang.LUA, code)
            file.writeText(Backup(context).text())
            val since = scripts.create("bknew", ScriptLang.LUA, code)
            fill(inFile.id, "one")
            fill(since.id, "two")
            Backup(context).import(Uri.fromFile(file))
            assertEquals(emptyList<String>(), PlannedRuns.of(context, inFile.id).map { it.id })
            assertNull(PluginFolders.of(context, inFile.id))
            assertEquals(listOf("later"), PlannedRuns.of(context, since.id).map { it.id })
            assertEquals("content://bk/tree/two", PluginFolders.of(context, since.id)?.toString())
        } finally {
            file.delete()
        }
    }

    /** The options of a skipped plugin stay out of the plugin here that only has its name, which keeps its own, and its record. */
    @Test
    fun aSkippedPluginsOptionsStayOutOfAnotherOfItsName() {
        val options = com.mtwabpin.kolahal.script.ScriptOptions(context)
        val catalog = ScriptCatalog(context)
        val scope = com.mtwabpin.kolahal.script.ScriptOptions.scope("bktest")
        val file = File(context.cacheDir, "kolahal-backup-skipped-options.json")
        try {
            scripts.create("bktest", ScriptLang.LUA, "log('mine')")
            options.set("bktest", "city", "Pune")
            catalog.record("bktest", "mine")
            file.writeText(
                Json.stringify(
                    mapOf(
                        "kolahal" to 3,
                        // The other language: skipped.
                        "scripts" to listOf(mapOf("name" to "bktest", "lang" to "js", "code" to "log('theirs')")),
                        "data" to mapOf(
                            "tables" to mapOf("kv" to listOf(mapOf("scope" to scope, "k" to "city", "v" to "Delhi"))),
                            "prefs" to mapOf("script_catalog" to mapOf("installed:bktest" to mapOf("s" to "theirs"))),
                        ),
                    )
                )
            )
            Backup(context).import(Uri.fromFile(file))
            assertEquals(mapOf("city" to "Pune"), KvStore(context, scope).all())
            assertEquals("mine", catalog.recorded("bktest"))
        } finally {
            file.delete()
            catalog.forget("bktest")
        }
    }

    /** A plugin of the file that was skipped (another language, a newer Kolahal) leaves nothing in the one here that has its name. */
    @Test
    fun aSkippedPluginsDataStaysOutOfAnotherOfItsName() {
        val script = scripts.create("bktest", ScriptLang.LUA, "log('x')")
        val store = KvStore(context, ScriptRepository.scopeOf(script.id))
        store.set("mine", "kept")
        val data = mapOf("scriptStores" to mapOf("bktest" to mapOf("mine" to "theirs", "more" to "theirs")))
        FullBackup.importScriptStores(context, data, taken = emptySet())
        assertEquals(mapOf("mine" to "kept"), store.all())
        FullBackup.importScriptStores(context, data, taken = setOf("bktest"))
        assertEquals(mapOf("mine" to "theirs", "more" to "theirs"), store.all())
    }

    /** A plugin's store in the file replaces the one here: what was stored since goes. What a store can't hold is said to be left out. */
    @Test
    fun aStoreInTheFileReplacesTheOneHere() {
        val script = scripts.create("bktest", ScriptLang.LUA, "log('x')")
        val store = KvStore(context, ScriptRepository.scopeOf(script.id))
        store.set("days", "12")
        store.set("since", "the backup")
        val skipped = ArrayList<String>()
        fun restore(vararg entries: Pair<String, String>) =
            FullBackup.importScriptStores(context, mapOf("scriptStores" to mapOf("bktest" to mapOf(*entries))), setOf("bktest"), skipped)
        restore("days" to "9")
        assertEquals(mapOf("days" to "9"), store.all())
        assertEquals(emptyList<String>(), skipped)
        restore("days" to "9", "large" to "x".repeat(KvStore.MAX_VALUE + 1))
        assertEquals(mapOf("days" to "9"), store.all())
        assertEquals(listOf("1 of the values plugin bktest stored"), skipped)
        // None in the file: it keeps its own, as it does its database.
        FullBackup.importScriptStores(context, mapOf("scriptStores" to emptyMap<String, Any>()), setOf("bktest"), skipped)
        assertEquals(mapOf("days" to "9"), store.all())
    }

    /**
     * The takeover on the phone's own stores: each plugin's record says kolahal-scripts, with the text it was installed as, and
     * nothing else about the plugin changes. [LibraryTakeoverTest][com.mtwabpin.kolahal.script.LibraryTakeoverTest] has every case.
     */
    @Test
    fun libraryCopiesAreTakenOver() {
        val shared = SharedPlugins()
        val library = Stores.SCRIPT_LIBRARY.open(context)
        val catalog = ScriptCatalog(context)
        val names = listOf("countdown", "charge-reminder", "ip", "hn")
        org.junit.Assume.assumeTrue("a plugin by a test's name exists already", names.none { scripts.byName(it) != null })
        val countdown = shared.code(shared.named("countdown"))
        val charge = shared.code(shared.named("charge-reminder"))
        // ip.lua as the library first had it.
        val first = InstrumentationRegistry.getInstrumentation().context.assets.open("library-past/ip.lua")
            .use { it.readBytes().toString(Charsets.UTF_8) }
        try {
            // Nobody edited it, it is off, and has a timer of the person's.
            val plain = scripts.create("countdown", ScriptLang.LUA, countdown, enabled = false)
            scripts.setInterval(plain.id, 45)
            val edited = scripts.create("charge-reminder", ScriptLang.LUA, charge)
            scripts.saveCode(edited.id, charge + "\n-- mine", byUser = true)
            // An old one, with no record of what was installed.
            scripts.create("ip", ScriptLang.LUA, first)
            // One's own, which only has the name of a library plugin.
            scripts.create("hn", ScriptLang.LUA, "log('my own')")
            library.edit().putString("installed:countdown", countdown).putString("installed:charge-reminder", charge).commit()
            val before = names.map { scripts.byName(it) }

            // The second run, as after a backup is restored, changes nothing more.
            repeat(2) {
                LibraryTakeover.run(context)
                assertEquals(countdown, catalog.origin("countdown")?.code)
                assertEquals(charge, catalog.origin("charge-reminder")?.code)
                assertEquals(first, catalog.origin("ip")?.code)
                for (name in names - "hn") {
                    assertEquals(name, ScriptCatalog.SOURCE, catalog.origin(name)?.source)
                    assertEquals(name, sha256Hex(catalog.origin(name)!!.code!!.toByteArray()), catalog.origin(name)?.sha256)
                }
                assertNull(catalog.origin("hn"))
                assertEquals(before, names.map { scripts.byName(it) })
                assertTrue(library.all.isEmpty())
            }
        } finally {
            names.forEach { n ->
                scripts.byName(n)?.let { ScriptScheduler.cancel(context, it.id); scripts.delete(it.id) }
                catalog.forget(n)
            }
            library.edit().clear().commit()
        }
    }

    @Test
    fun sharedLuaPluginsCompile() {
        val lib = SharedPlugins()
        val lua = lib.entries.filter { it.lang == ScriptLang.LUA }
        assertTrue(lua.isNotEmpty())
        for (e in lua) {
            val state = Lua54()
            try {
                state.load(lib.code(e)) // throws LuaException on a syntax error
            } catch (t: Throwable) {
                throw AssertionError("${e.file}: ${t.message}", t)
            } finally {
                state.close()
            }
        }
    }

    @Test
    fun sharedJsPluginsCompile() = runBlocking {
        val lib = SharedPlugins()
        val js = lib.entries.filter { it.lang == ScriptLang.JS }
        assertTrue(js.isNotEmpty())
        val engine = QuickJs.create(Dispatchers.Default)
        try {
            for (e in js) {
                // Same wrapping as JsEngine, so top-level await and `return` are valid.
                runCatching {
                    engine.compile(
                        "__kolahal_done(await (async () => {\n${lib.code(e)}\n})());",
                        "${e.name}.js"
                    )
                }
                    .onFailure { throw AssertionError("${e.file}: ${it.message}", it) }
            }
        } finally {
            engine.close()
        }
    }
}
