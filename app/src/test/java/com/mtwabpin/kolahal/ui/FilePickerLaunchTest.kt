// LAST_UPDATED: [2026-12-22 Tue 13:47]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import com.mtwabpin.kolahal.sourceFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A phone may have no file picker: Android's Files app can be disabled. Opening one there throws, which would
 * close Kolahal, so every picker of a file, a folder or a photo opens through [launchPicker]. 2FA's window
 * catches it itself, as it says so in its own page.
 */
class FilePickerLaunchTest {
    /** A launcher of a picker's contract, by its name in the file. */
    private val picker = Regex(
        """val (\w+)\s*=\s*(?:\w+\.)?(?:registerForActivityResult|rememberLauncherForActivityResult)\(\s*""" +
                """(?:ActivityResultContracts\.)?(?:OpenDocument|OpenMultipleDocuments|CreateDocument|OpenDocumentTree|""" +
                """PickVisualMedia|PickMultipleVisualMedia|GetContent|GetMultipleContents|CreateTextFile|OpenFileIn)\b"""
    )

    @Test
    fun everyPickerOpensThroughLaunchPicker() {
        var opened = 0
        val bare = sourceFile("src/main/java").walkTopDown().filter { it.extension == "kt" }.toList().flatMap { file ->
            val text = file.readText()
            val names = picker.findAll(text).map { it.groupValues[1] }.toSet()
            if (names.isEmpty()) return@flatMap emptyList<String>()
            val launch = Regex("""\b(${names.joinToString("|")})\.launch\(""")
            text.lines().mapIndexedNotNull { i, line ->
                if (!launch.containsMatchIn(line)) return@mapIndexedNotNull null
                opened++
                "${file.name}:${i + 1}: ${line.trim()}".takeIf { "launchPicker(" !in line && "runCatching {" !in line }
            }
        }
        assertEquals("Open it in launchPicker (ui/FilePickers.kt)", emptyList<String>(), bare)
        assertTrue("only $opened pickers were found", opened >= 20)
    }
}
