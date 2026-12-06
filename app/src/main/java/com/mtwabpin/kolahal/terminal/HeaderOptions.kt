// LAST_UPDATED: [2026-11-30 Mon 19:59]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import androidx.compose.runtime.Immutable
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys

/**
 * Each header module's own options (`header.<module>.<option>`, set on the module's page in Arrange
 * the header), read once from the settings. The defaults are what the header did before it had them.
 * Each part keeps the options it was made with ([HeaderPart.options]), so what draws it later (a
 * monitor part's figure each second, the tty style's grid) draws it the same way.
 */
@Immutable
data class HeaderOptions(
    /** The modules whose tap runs a command, to that command ([Keys.HEADER_TAPS]). One not here opens its own. */
    val taps: Map<String, String> = emptyMap(),
    val memoryShows: String = Keys.HEADER_MEMORY_SHOWS.default,
    val memoryWarn: String = Keys.HEADER_MEMORY_WARN.default,
    val memoryError: String = Keys.HEADER_MEMORY_ERROR.default,
    val memoryLabel: String = Keys.HEADER_MEMORY_LABEL.default,
    val storageShows: String = Keys.HEADER_STORAGE_SHOWS.default,
    val storageWarn: String = Keys.HEADER_STORAGE_WARN.default,
    val storageError: String = Keys.HEADER_STORAGE_ERROR.default,
    val storageLabel: String = Keys.HEADER_STORAGE_LABEL.default,
    val speedShows: String = Keys.HEADER_SPEED_SHOWS.default,
    val speedOffline: String = Keys.HEADER_SPEED_OFFLINE.default,
    val tempUnit: String = Keys.HEADER_TEMPERATURE_UNIT.default,
    val tempWarn: String = Keys.HEADER_TEMPERATURE_WARN.default,
    val timeHours: String = Keys.HEADER_TIME_HOURS.default,
    val timeSeconds: Boolean = Keys.HEADER_TIME_SECONDS.default,
) {
    /** The command a tap on [module] runs, or null when it opens its own. */
    fun tap(module: String): String? = taps[module]?.takeIf { it.isNotBlank() }

    /** Whether the time module shows 24-hour time, where the clock setting says [clock24]. */
    fun clock24(clock24: Boolean): Boolean = when (timeHours) {
        "12" -> false
        "24" -> true
        else -> clock24
    }

    /** Whether the temperature shows in degrees Fahrenheit. */
    val fahrenheit: Boolean get() = tempUnit == "f"

    /** Whether the speed shows the download speed, and the upload speed. */
    val speedDown: Boolean get() = speedShows != "up"
    val speedUp: Boolean get() = speedShows != "down"

    companion object {
        val DEFAULT = HeaderOptions()

        fun of(config: Config): HeaderOptions = HeaderOptions(
            taps = Keys.HEADER_TAPS.mapValues { config[it.value] }.filterValues { it.isNotBlank() },
            memoryShows = config[Keys.HEADER_MEMORY_SHOWS],
            memoryWarn = config[Keys.HEADER_MEMORY_WARN],
            memoryError = config[Keys.HEADER_MEMORY_ERROR],
            memoryLabel = config[Keys.HEADER_MEMORY_LABEL],
            storageShows = config[Keys.HEADER_STORAGE_SHOWS],
            storageWarn = config[Keys.HEADER_STORAGE_WARN],
            storageError = config[Keys.HEADER_STORAGE_ERROR],
            storageLabel = config[Keys.HEADER_STORAGE_LABEL],
            speedShows = config[Keys.HEADER_SPEED_SHOWS],
            speedOffline = config[Keys.HEADER_SPEED_OFFLINE],
            tempUnit = config[Keys.HEADER_TEMPERATURE_UNIT],
            tempWarn = config[Keys.HEADER_TEMPERATURE_WARN],
            timeHours = config[Keys.HEADER_TIME_HOURS],
            timeSeconds = config[Keys.HEADER_TIME_SECONDS],
        )
    }
}
