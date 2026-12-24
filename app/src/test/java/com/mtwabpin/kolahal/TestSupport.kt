// LAST_UPDATED: [2026-12-24 Thu 11:56]
// REVIEWED: no
package com.mtwabpin.kolahal

import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository.Pending
import com.mtwabpin.kolahal.shader.ShaderBox
import com.mtwabpin.kolahal.shader.ShaderCatalog
import org.junit.Assert.assertTrue
import org.junit.rules.ExternalResource
import java.io.File
import java.util.Locale
import java.util.TimeZone
import kotlin.reflect.KMutableProperty0

/**
 * [path] in the app's sources (`src/main/…`), from where the tests run: `app/` under Gradle,
 * the repository's root in some IDEs.
 */
fun sourceFile(path: String): File =
    listOf(File(path), File("app", path)).firstOrNull { it.exists() }
        ?: error("$path isn't here or under app/")

/** The file of shader [name]: a template of the app's, or one of kolahal-scripts, in the copies the tests have (`src/shared`). */
fun shaderFile(name: String): File =
    sourceFile(if (name.startsWith("template-")) "src/main/assets/shaders/$name.agsl" else "src/shared/shaders/$name.agsl")

/** The files of the shaders that came with the app up to 1.15 and of its templates: what the tests of the app's own rules read. */
fun shaderFiles(): List<File> = (ShaderBox.NAMES + ShaderCatalog.TEMPLATES).map(::shaderFile)

/**
 * The attributes of the manifest's `<activity>` element named [name] (".MainActivity"): up to the
 * first `/>` or `</activity>` after its name, which is the end of the element or of its first child.
 */
fun manifestActivity(name: String): String {
    val manifest = sourceFile("src/main/AndroidManifest.xml").readText()
    val start = manifest.indexOf("android:name=\"$name\"")
        .also { assertTrue("no activity $name", it >= 0) }
    val end = listOf("/>", "</activity>").map { manifest.indexOf(it, start) }.filter { it >= 0 }.min()
    return manifest.substring(manifest.lastIndexOf("<activity", start), end)
}

/** Lab's [features] on for each test of the class, and no other ([Lab.now]). Without this rule none is on. */
class LabOn(private vararg val features: Lab.Feature) : ExternalResource() {
    override fun before() {
        Lab.now = features.toSet()
    }

    override fun after() {
        Lab.now = emptySet()
    }
}

/** What [block] gives with only [features] of Lab on. */
fun <T> withLab(vararg features: Lab.Feature, block: () -> T): T {
    val before = Lab.now
    Lab.now = features.toSet()
    try {
        return block()
    } finally {
        Lab.now = before
    }
}

/** A line in the log, what a test doesn't set left plain. */
fun logEntry(
    kind: LogKind,
    text: String = "x",
    source: String? = null,
    ctx: LogContext = LogContext.EMPTY,
    id: Long = 1,
    ts: Long = 0,
) = LogEntry(id, ts, kind, source, text, ctx)

/** A line on its way to the log, as a command's output is before its pipes. */
fun pending(kind: LogKind, text: String = "x", ctx: LogContext = LogContext.EMPTY, ts: Long = 0) =
    Pending(kind, text, null, ctx, ts)

/** Runs [block] with [property] set to [value], and puts back what it was however [block] ends. */
inline fun <V, T> withValue(property: KMutableProperty0<V>, value: V, block: () -> T): T {
    val before = property.get()
    property.set(value)
    try {
        return block()
    } finally {
        property.set(before)
    }
}

/** Runs [block] in [locale], the JVM's own put back after it. */
inline fun <T> withDefaultLocale(locale: Locale, block: () -> T): T {
    val before = Locale.getDefault()
    Locale.setDefault(locale)
    try {
        return block()
    } finally {
        Locale.setDefault(before)
    }
}

/** Runs [block] in the time zone [zone] (`"Asia/Tokyo"`), the JVM's own put back after it. */
inline fun <T> withDefaultZone(zone: String, block: () -> T): T {
    val before = TimeZone.getDefault()
    TimeZone.setDefault(TimeZone.getTimeZone(zone))
    try {
        return block()
    } finally {
        TimeZone.setDefault(before)
    }
}
