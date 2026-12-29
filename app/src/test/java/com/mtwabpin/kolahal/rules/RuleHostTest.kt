// REVIEWED: no
package com.mtwabpin.kolahal.rules

import com.mtwabpin.kolahal.sourceFile
import com.mtwabpin.kolahal.terminal.RuleRunner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The file that says which class runs the rules names one there is, and the release build keeps both names. */
class RuleHostTest {
    @Test
    fun theFileNamesTheRunner() {
        val file = sourceFile("src/main/resources/META-INF/services/${RuleHost::class.java.name}")
        assertEquals(RuleRunner::class.java.name, file.readText().trim())
        assertTrue(RuleHost.here is RuleRunner)
    }

    @Test
    fun theReleaseBuildKeepsThem() {
        val rules = sourceFile("proguard-rules.pro").readText()
        for (name in listOf(RuleHost::class.java.name, RuleRunner::class.java.name)) assertTrue(name, Regex("-keep \\w+ ${Regex.escape(name)}\\b").containsMatchIn(rules))
    }
}
