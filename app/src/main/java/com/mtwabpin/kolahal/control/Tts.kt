// REVIEWED: no
package com.mtwabpin.kolahal.control

import com.mtwabpin.kolahal.commands.CommandParsing
import java.util.Locale

/** The parts of the `tts` command that need no Android: what its words ask for, the pieces of a long text, the voice. */
object Tts {
    /** What a `tts` line asks for. */
    sealed interface Ask {
        data class Say(val text: String) : Ask
        data object Stop : Ask
        data object Voices : Ask

        /** `voice default`, [name] null: back to the phone's own. */
        data class Voice(val name: String?) : Ask

        /** The speed as typed. Null: only say what it is. */
        data class Speed(val value: Double?) : Ask

        /** Android's own text to speech settings. */
        data object Settings : Ask
    }

    /**
     * Reads [rest], what follows `tts`. Null when there is nothing. Its own words count only when the line is
     * nothing more, so `tts stop the car` is spoken. A text in quotes is always spoken: `tts "stop"`.
     */
    fun parse(rest: String): Ask? {
        val text = rest.trim()
        if (text.isEmpty()) return null
        if (text[0] == '"' || text[0] == '\'') {
            return text.removeSurrounding("\"").removeSurrounding("'").trim().ifEmpty { null }?.let(Ask::Say)
        }
        val words = CommandParsing.tokenize(text)
        val value = words.getOrNull(1)
        return when (words[0].lowercase()) {
            "stop" if value == null -> Ask.Stop
            "voices" if value == null -> Ask.Voices
            "voice" if value == null -> Ask.Voices
            "voice" if words.size == 2 -> Ask.Voice(value.takeUnless { it.equals("default", ignoreCase = true) })
            "speed" if value == null -> Ask.Speed(null)
            // `tts speed limit` has no number: it is spoken.
            "speed" if words.size == 2 -> value?.toDoubleOrNull()?.let(Ask::Speed) ?: Ask.Say(text)
            "settings" if value == null -> Ask.Settings
            else -> Ask.Say(text)
        }
    }

    /** Whether [ask] changes a setting or leaves the launcher. A script can't send such a line. */
    fun isSensitive(ask: Ask?): Boolean =
        ask is Ask.Voice || (ask is Ask.Speed && ask.value != null) || ask == Ask.Settings

    /** Where a sentence ends: its mark, with the quotes and brackets that close after it, or a line break. */
    private val SENTENCE_END = Regex("""[.!?…]+["'”’)\]]*(?=\s)|[。！？]|\n""")

    /**
     * [text] in pieces of at most [max] characters, as an engine takes no more at once. Each piece ends at
     * the last sentence end that fits, or else at the last space, or else where it is full.
     */
    fun split(text: String, max: Int): List<String> = buildList {
        var rest = text.trim()
        while (rest.length > max) {
            val sentence = SENTENCE_END.findAll(rest.take(max + 1)).map { it.range.last + 1 }.lastOrNull { it <= max }
            val cut = sentence
                ?: rest.lastIndexOf(' ', max).takeIf { it > 0 }
                // Never between the two halves of one character, such as an emoji.
                ?: if (max > 1 && rest[max - 1].isHighSurrogate()) max - 1 else max
            add(rest.take(cut).trim())
            rest = rest.drop(cut).trim()
        }
        if (rest.isNotEmpty()) add(rest)
    }

    /** A voice of the engine. [offline]: it is on the phone and speaks without a network. [quality]: higher is better. */
    data class Voice(val name: String, val locale: Locale, val offline: Boolean, val quality: Int = 0)

    /**
     * The voice to speak with, always one that works offline, so the text stays on the phone. Null when none fits.
     * - [wanted] (`tts.voice`): the voice of that name, or the best one for that language (`de`, `en-GB`).
     * - With none wanted: [default], the one Android's settings chose, or the best one for the phone's language.
     */
    fun choose(voices: List<Voice>, wanted: String, default: String?, phone: Locale): Voice? {
        val offline = voices.filter { it.offline }
        return if (wanted.isEmpty()) offline.firstOrNull { it.name == default } ?: best(offline, phone)
        else offline.firstOrNull { it.name.equals(wanted, ignoreCase = true) } ?: best(offline, Locale.forLanguageTag(wanted))
    }

    /**
     * The voice for a text in [language] (`en`, `en-GB`), also one that works offline. Null when none speaks it.
     * - The one of [choose], where that is the user's [wanted] and speaks the language, whatever its country.
     * - The phone's own, where it speaks the language, of the country too when [language] names one.
     * - Else the best one for it.
     */
    fun chooseFor(language: String, voices: List<Voice>, wanted: String, default: String?, phone: Locale): Voice? {
        val locale = Locale.forLanguageTag(language)
        val own = choose(voices, wanted, default, phone)?.takeIf { iso(it.locale) == iso(locale) }
        if (own != null && (wanted.isNotEmpty() || locale.country.isEmpty() || country(own.locale) == country(locale))) return own
        return best(voices.filter { it.offline }, locale)
    }

    /** The best of [voices] for [locale]'s language: one of its country first, then by quality. */
    private fun best(voices: List<Voice>, locale: Locale): Voice? {
        if (locale.language.isEmpty()) return null
        return voices.filter { iso(it.locale) == iso(locale) }
            .maxWithOrNull(compareBy<Voice>({ country(it.locale) == country(locale) }, { it.quality }))
    }

    // Some engines name a language with three letters (`eng`), so both sides are compared that way.
    private fun iso(locale: Locale) = runCatching { locale.isO3Language }.getOrDefault(locale.language)
    private fun country(locale: Locale) = runCatching { locale.isO3Country }.getOrDefault(locale.country)
}
