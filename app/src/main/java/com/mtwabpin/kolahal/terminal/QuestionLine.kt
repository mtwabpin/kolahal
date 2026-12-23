// LAST_UPDATED: [2026-12-23 Wed 23:24]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Questions that wait in line, so that two asked at nearly the same time both get their answer ([InstallAsks],
 * [ServiceAsks]). [first] is the one to show, and the next one comes once it is answered. [about] says what a question is
 * about: a new one about the same takes the place of the one there. Safe from any thread.
 */
internal class QuestionLine<T : Any>(private val about: (T) -> Any) {
    private val _first = MutableStateFlow<T?>(null)
    val first: StateFlow<T?> = _first.asStateFlow()

    private val waiting = ArrayList<T>()

    /** Puts [question] in the line. Returns the one whose place it took, if any. */
    @Synchronized
    fun ask(question: T): T? {
        val shown = _first.value
        if (shown == null || about(shown) == about(question)) {
            _first.value = question
            return shown
        }
        val at = waiting.indexOfFirst { about(it) == about(question) }
        if (at >= 0) return waiting.set(at, question)
        waiting += question
        return null
    }

    /** [question] was answered, and the next one shows. False when it isn't the one that shows: nobody answers what they don't see. */
    @Synchronized
    fun answered(question: T): Boolean {
        if (_first.value !== question) return false
        _first.value = waiting.removeFirstOrNull()
        return true
    }

    /** Drops them all. */
    @Synchronized
    fun clear() {
        waiting.clear()
        _first.value = null
    }
}
