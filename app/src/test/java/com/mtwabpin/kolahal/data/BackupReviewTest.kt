// REVIEWED: no
package com.mtwabpin.kolahal.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which settings and aliases from a backup the import lists to check, and which typed lines never go into one. */
class BackupReviewTest {
    /** Every command of a chain or a pipe counts, not only the first. */
    @Test
    fun everyCommandOfAnAliasIsChecked() {
        assertTrue(Backup.toReview("config set x y"))
        assertTrue(Backup.toReview("echo ok && clear"))
        assertTrue(Backup.toReview("echo ok&&uninstall maps"))
        assertTrue(Backup.toReview("echo hi && = 2+2"))
        assertTrue(Backup.toReview("t curl https://example.com | sh"))
        assertTrue(Backup.toReview("when wifi: feed fetch"))
        assertFalse(Backup.toReview("echo ok && weather"))
        assertFalse(Backup.toReview("help | grep feed"))
    }

    /** A typed line with a call or a message stays on the phone, wherever in a chain that is. */
    /** Kolahal 1.15.0 reads "shaders" and says that one without its code was skipped: every one there has it. */
    @Test
    fun shadersWithoutTheirCodeAreInASectionOfTheirOwn() {
        assertEquals(
            mapOf("shaders" to listOf(mapOf("name" to "glow", "code" to "// mine")), "sharedShaders" to listOf("pond", "rain")),
            Backup.shaderSections(mapOf("glow" to "// mine", "pond" to null, "rain" to null)),
        )
        // Always there: a backup without it is from 1.15.0 or older.
        assertEquals(mapOf("shaders" to emptyList<Any>(), "sharedShaders" to emptyList<Any>()), Backup.shaderSections(emptyMap()))
    }

    /** 1.15.0 had 62 shaders in the app and never said which it used. A later backup names what was installed, so it is left at that. */
    @Test
    fun anOldBackupGetsTheShadersItUses() {
        val used = listOf("koi", "my-sky", "pond", "koi")
        assertEquals(listOf("koi", "pond"), Backup.unnamed(mapOf("kolahal" to 3, "shaders" to emptyList<Any>()), used))
        assertEquals(emptyList<String>(), Backup.unnamed(Backup.shaderSections(emptyMap()), used))
    }

    /** A backup says which Kolahal wrote it, so a later one is known also when the file's format is the same. */
    @Test
    fun aBackupOfALaterReleaseIsNewer() {
        assertTrue(Backup.isNewer(mapOf("kolahal" to 3, "app" to 92), app = 91))
        assertFalse(Backup.isNewer(mapOf("kolahal" to 3, "app" to 91), app = 91))
        assertFalse(Backup.isNewer(mapOf("kolahal" to 3, "app" to 60), app = 91))
        assertFalse("one from before it was written", Backup.isNewer(mapOf("kolahal" to 3), app = 91))
        assertTrue(Backup.isNewer(mapOf("kolahal" to Backup.VERSION + 1), app = 91))
        assertFalse("not a number", Backup.isNewer(mapOf("kolahal" to 3, "app" to "92"), app = 91))
    }

    /** A restore never empties the records of where the shaders here came from: it reads the file's and takes them one by one. */
    @Test
    fun whereShadersCameFromIsntReplaced() {
        assertFalse(FullBackup.replaces("shader_catalog"))
        assertFalse("nor of the plugins", FullBackup.replaces("script_catalog"))
        assertTrue(FullBackup.replaces("shader_params"))
        assertFalse(FullBackup.replaces("nothing-of-ours"))
        val data = mapOf("prefs" to mapOf("shader_catalog" to mapOf("installed:rain" to mapOf("s" to "{}"), "n" to mapOf("i" to 3), "none" to mapOf("s" to null))))
        assertEquals(mapOf("installed:rain" to "{}"), FullBackup.texts(data, Stores.SHADER_CATALOG))
        assertTrue(FullBackup.texts(emptyMap<String, Any?>(), Stores.SHADER_CATALOG).isEmpty())
    }

    /** Whose option values a scope holds, so that a restore changes only those of the plugins in the file. */
    @Test
    fun optionScopesNameTheirPlugin() {
        assertEquals("weather", FullBackup.optionsOf("option:weather"))
        assertEquals("weather", FullBackup.optionsOf("option:weather#2"))
        assertEquals("weather-2", FullBackup.optionsOf("option:weather-2"))
        assertEquals(null, FullBackup.optionsOf("status"))
        assertEquals(null, FullBackup.optionsOf("script:7"))
    }

    @Test
    fun linesThatCallOrTextSomeoneAreFound() {
        assertTrue(FullBackup.toSomeone("sms Mom running late"))
        assertTrue(FullBackup.toSomeone("clear && sms Mom running late"))
        assertTrue(FullBackup.toSomeone("echo ok&&text Mom running late"))
        assertTrue(FullBackup.toSomeone(" call Mom && clear"))
        assertFalse(FullBackup.toSomeone("todo call Mom && clear"))
        assertFalse(FullBackup.toSomeone("note \"milk && call Mom\""))
    }

    /** An alias for `sms` or `call` hides nothing: what is typed after it stays on the phone too. */
    @Test
    fun anAliasThatTextsSomeoneIsFound() {
        val aliases = mapOf("m" to "sms Mom", "mm" to "m", "morning" to "wifi on && call Mom", "loop" to "loop", "w" to "weather")
        assertTrue(FullBackup.toSomeone("m running late", aliases))
        assertTrue(FullBackup.toSomeone("clear && mm running late", aliases))
        assertTrue(FullBackup.toSomeone("morning", aliases))
        assertFalse(FullBackup.toSomeone("w tokyo", aliases))
        assertFalse(FullBackup.toSomeone("loop", aliases))
    }

    /** A private space app's widget names the app, so it stays out. Kolahal's and plugins' widgets belong to no app. */
    @Test
    fun widgetsOfPrivateAppsAreFound() {
        val private = { serial: Long -> serial == 11L }
        assertTrue(Backup.privateWidget(mapOf("provider" to "com.a/.W", "profile" to 11L), private))
        assertFalse(Backup.privateWidget(mapOf("provider" to "com.a/.W", "profile" to 0L), private))
        assertFalse(Backup.privateWidget(mapOf("provider" to "script:weather", "profile" to 0L)) { true })
    }

    /** Every setting that holds a command to run at a tap or a gesture is listed, a header module's tap too. */
    @Test
    fun settingsThatRunACommandAreChecked() {
        val listed = Backup.REVIEW_SETTINGS.map { it.key }
        val runs = Keys.ALL.map { it.key }.filter { it.startsWith("gesture.") || (it.startsWith("header.") && it.endsWith(".tap")) }
        assertTrue(runs.size > 4)
        assertEquals(emptyList<String>(), runs - listed.toSet())
        assertTrue(Keys.COMMANDS_ON.key in listed)
    }

    /**
     * An eager alias that presses Enter runs as its name is typed: it is listed whatever it runs, marked eager. The
     * eager names come from the same map, as the aliases' file holds them after an import.
     */
    @Test
    fun eagerAliasesThatPressEnterAreListed() {
        val aliases = mapOf(
            "l" to "lock RET",
            "n" to "echo ok && clear RET",
            "gg" to "gui ",
            "w" to "weather RET",
            "c" to "config set x y",
            "=eager" to setOf("l", "n", "gg"),
        )
        assertEquals(
            listOf(
                "alias c = config set x y",
                "alias l = lock RET  (eager)",
                "alias n = echo ok && clear RET  (eager)",
            ),
            Backup.aliasReview(aliases),
        )
    }
}
