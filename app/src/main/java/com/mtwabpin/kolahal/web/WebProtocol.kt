// REVIEWED: no
package com.mtwabpin.kolahal.web

import android.os.Bundle
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import android.os.SharedMemory

/**
 * The messages between home's window and [WebCardService], each with its fields in a Bundle. A web card is one
 * [Messenger] of home's: what it sends comes with it as `replyTo`, and the service answers to it.
 */
internal object WebProtocol {
    // From home.

    /** Show the page: its [PLUGIN], [FILE] or [HTML], [DATA], [CSS] and [DARK], in a surface of [WIDTH] by [HEIGHT] pixels ([TOKEN], [DISPLAY]), its texts at [FONT_SCALE]. A page that is open already comes back as it was, and gets the data and the CSS that changed meanwhile. */
    const val OPEN = 1
    const val SIZE = 2

    /** A touch, as [EVENT]. */
    const val TOUCH = 3

    /** New [DATA] for the open page. */
    const val GIVE = 4

    /** The theme's [CSS] changed. */
    const val THEME = 5

    /** The surface is gone: the page rests. */
    const val HIDE = 6
    const val CLOSE = 7

    /** The card was scrolled off the screen: the page rests, and its surface keeps the picture. [WAKE] as it comes back. */
    const val REST = 8
    const val WAKE = 9

    /** A web card may come soon: load WebView meanwhile. It is no card's, so nothing answers it. */
    const val WARM = 10

    /** What the page asked for as [NUMBER] ([ASK]): the value, or with [OK] false why not, as JSON in [MEMORY]. */
    const val ANSWER = 20

    /** The query that the page asked for as [NUMBER] may run: on the database of the plugin [ID], [UNTIL] that time ([android.os.SystemClock.uptimeMillis]) at the latest. */
    const val QUERY = 21

    // From the service.

    /** The [SURFACE] to show. */
    const val SHOWN = 11

    /** The card's height ([HEIGHT], in dp). */
    const val TALL = 12

    /** Which way a drag that began is the page's ([SIDEWAYS], [UP_DOWN]), and from where to where what takes it is ([TOP], [BOTTOM]). */
    const val HOLD = 13

    /** The page asks for a run with [ARGS], after a touch in it. */
    const val RUN = 14

    /** A link was tapped ([URL]). */
    const val LINK = 15

    /** The page's first error ([TEXT]), for the log. */
    const val ERROR = 16

    /** The page was stopped: its renderer crashed or hung, or it sent too much, or its file isn't there. With [AGAIN] another page brought that about, and this one may load again at once. */
    const val STOPPED = 17

    /** This phone can't show web cards: never, or not now, as while its WebView is being updated ([LASTS]). */
    const val ABSENT = 18

    /** The page asks for something ([WebAsk]): its message as it came, in [MEMORY], a [NUMBER] for the [ANSWER], and whether it was [TOUCHED] since it loaded. */
    const val ASK = 19

    /** Nothing of the query [NUMBER] goes on any more ([QUERY]). Also from a page that is closed. */
    const val ENDED = 22

    /** Nothing that the page speaks goes on: it says so, or it loads anew. */
    const val HUSH = 23

    const val PLUGIN = "plugin"
    const val FILE = "file"
    const val HTML = "html"
    const val DATA = "data"
    const val CSS = "css"
    const val DARK = "dark"
    const val WIDTH = "width"
    const val HEIGHT = "height"
    const val TOKEN = "token"
    const val DISPLAY = "display"
    const val FONT_SCALE = "fontscale"
    const val EVENT = "event"
    const val SURFACE = "surface"
    const val SIDEWAYS = "sideways"
    const val UP_DOWN = "updown"
    const val TOP = "top"
    const val BOTTOM = "bottom"
    const val ARGS = "args"
    const val URL = "url"
    const val TEXT = "text"
    const val LASTS = "lasts"
    const val AGAIN = "again"
    const val NUMBER = "number"
    const val OK = "ok"
    const val MEMORY = "memory"
    const val TOUCHED = "touched"
    const val ID = "id"
    const val UNTIL = "until"

    /** Sends [what] to [to], with what [fill] puts in. False when the other side is gone. */
    fun send(to: Messenger, what: Int, from: Messenger? = null, fill: Bundle.() -> Unit = {}): Boolean = try {
        to.send(Message.obtain(null, what).apply { replyTo = from; data = Bundle().apply(fill) })
        true
    } catch (_: RemoteException) {
        false
    }

    /** [text] for a message. It goes as shared memory, as a message itself holds much less than a value of a store does. Close it once it is sent. */
    fun pack(text: String): SharedMemory {
        val bytes = text.toByteArray()
        // Never empty, which can't be made.
        val memory = SharedMemory.create("web", maxOf(bytes.size, 1))
        val room = memory.mapReadWrite()
        room.put(bytes)
        SharedMemory.unmap(room)
        return memory
    }

    /** The text in [memory], which this closes. */
    fun unpack(memory: SharedMemory): String = memory.use {
        val room = it.mapReadOnly()
        try {
            ByteArray(it.size).also(room::get).decodeToString()
        } finally {
            SharedMemory.unmap(room)
        }
    }
}
