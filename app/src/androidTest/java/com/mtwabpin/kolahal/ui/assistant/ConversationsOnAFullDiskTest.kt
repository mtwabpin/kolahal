// REVIEWED: no
package com.mtwabpin.kolahal.ui.assistant

import android.database.sqlite.SQLiteFullException
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.assistant.Anthropic
import com.mtwabpin.kolahal.assistant.Conversation
import com.mtwabpin.kolahal.assistant.ConversationStore
import com.mtwabpin.kolahal.assistant.Entry
import com.mtwabpin.kolahal.assistant.Kind
import com.mtwabpin.kolahal.assistant.Shelf
import com.mtwabpin.kolahal.data.Saving
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.waitForNode
import com.mtwabpin.kolahal.waitForText
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Deleting conversations while the phone's storage is full: a delete writes too, so it fails, and the app says so. */
@RunWith(AndroidJUnit4::class)
class ConversationsOnAFullDiskTest {
    @get:Rule
    val compose = createComposeRule()

    /** Values in memory. Once [full], every write throws, as SQLite's does. */
    private class Disk : Shelf {
        val rows = HashMap<String, String>()

        @Volatile
        var full = false

        override fun get(key: String): String? = synchronized(rows) { rows[key] }
        override fun set(key: String, value: String?) {
            if (full) throw SQLiteFullException("database or disk is full")
            synchronized(rows) { if (value == null) rows.remove(key) else rows.put(key, value) }
        }

        override fun keys(): Set<String> = synchronized(rows) { rows.keys.toSet() }
    }

    private val disk = Disk()
    private val store = ConversationStore(disk).also {
        it.save(Conversation("1", 1, 1, Anthropic.id, Anthropic.default, listOf(Entry(Kind.QUESTION, "Train or car?"), Entry(Kind.PLAIN, "Train"))))
        disk.full = true
    }

    @Test
    fun theSheetSaysWhyAndKeepsTheConversation() {
        val deleted = mutableListOf<String>()
        compose.setContent {
            KolahalTheme {
                GuiTheme { HistorySheet(store, null, onDismiss = {}, onDeleted = { deleted += it }, onRestored = { _, _ -> }, onOpen = {}) }
            }
        }
        compose.waitForNode(hasTestTag("delete 1"))
        compose.onNodeWithTag("delete 1").performClick()
        compose.waitForText("Couldn't delete the conversation\n${Saving.FULL}")
        compose.onNodeWithTag("conversation 1").assertExists()
        assertEquals(emptyList<String>(), deleted)
        assertEquals(1, store.list().size)
    }

    @Test
    fun deleteAllSaysWhy() {
        val said = mutableListOf<String>()
        compose.setContent {
            KolahalTheme { GuiTheme { DeleteAll(store) { said += it } } }
        }
        compose.waitForText("1 kept on this phone")
        compose.onNodeWithText("Delete all conversations").performClick()
        compose.waitForText("Delete all conversations?")
        compose.onNodeWithText("Delete").performClick()
        compose.waitFor("nothing said") { said.isNotEmpty() }
        assertEquals(listOf("Couldn't delete the conversations\n${Saving.FULL}"), said)
        assertEquals(1, store.list().size)
    }
}
