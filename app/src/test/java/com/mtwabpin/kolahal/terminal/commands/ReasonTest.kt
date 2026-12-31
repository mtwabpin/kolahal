// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import org.junit.Assert.assertEquals
import org.junit.Test

/** What a failed command, or a failed act on a file, says went wrong ([reason], [failedLine]). */
class ReasonTest {
    @Test
    fun itIsTheErrorsMessage() {
        assertEquals("no such file", java.io.IOException("no such file").reason())
    }

    /** An error with no message still says something: what kind of error it was. */
    @Test
    fun withNoMessageItIsTheErrorsName() {
        assertEquals("IllegalStateException", IllegalStateException().reason())
        assertEquals("SecurityException", SecurityException(null as String?).reason())
    }

    /** The line starts with a capital, whatever the act is called where it runs. The reason stays as it is: it may start with a name. */
    @Test
    fun aFailedActStartsWithACapital() {
        assertEquals("Font import failed: can't open the file", failedLine("font import", java.io.IOException("can't open the file")))
        assertEquals("Copy failed: my-tint can't be read", failedLine("copy", IllegalStateException("my-tint can't be read")))
        assertEquals("Saving the photo failed: IllegalStateException", failedLine("Saving the photo", IllegalStateException()))
    }
}
