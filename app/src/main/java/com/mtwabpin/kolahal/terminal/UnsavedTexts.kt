// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.content.Context
import com.mtwabpin.kolahal.data.EditorTexts
import com.mtwabpin.kolahal.data.Saving
import org.json.JSONObject
import java.io.File

/**
 * The texts of a plugin's editor that its last save didn't write, in [file]: one that is too large, or all of them when
 * one changed elsewhere or the save failed. So they are there when the plugin is opened in the editor again, also after its
 * window was swiped away. Each has the stored copy it was made from, as a save compares them ([SaveRequest.base]).
 *
 * They go once they are saved or discarded, or with the plugin ([EditorTexts]), never by age.
 *
 * A shader's editor keeps its one text the same way, as the main file ([ShaderEdits]).
 */
internal class UnsavedTexts(private val file: File) {
    /** Makes [files] the ones that are kept. With none, nothing is. Throws when they can't be written; the ones before stay then. */
    fun keep(files: FilesToSave) {
        if (files.main == null && files.others.isEmpty()) {
            file.delete()
            return
        }
        val others = JSONObject()
        for ((name, request) in files.others) others.put(name, json(request))
        Saving.file(file, JSONObject().put(MAIN, files.main?.let(::json)).put(OTHERS, others).toString())
    }

    /** What is kept, or null for nothing. */
    fun read(): FilesToSave? = runCatching {
        if (!file.isFile) return null
        val all = JSONObject(file.readText())
        val others = all.getJSONObject(OTHERS)
        FilesToSave(all.optJSONObject(MAIN)?.let(::request), others.keys().asSequence().associateWith { request(others.getJSONObject(it)) })
    }.getOrNull()

    private fun json(request: SaveRequest) = JSONObject().put(TEXT, request.text).put(BASE, request.base)
    private fun request(json: JSONObject) = SaveRequest(json.getString(TEXT), json.getString(BASE))

    companion object {
        private const val MAIN = "main"

        /** The modules and web files. The word is from when there were only modules. */
        private const val OTHERS = "modules"
        private const val TEXT = "text"
        private const val BASE = "base"

        /** Those of the plugin [id]. Its files are the phone's own: the text belongs to an editor here, so no backup has them. */
        fun of(context: Context, id: Long) = UnsavedTexts(EditorTexts.unsaved(context, id))

        /** That of the shader [name]. */
        fun ofShader(context: Context, name: String) = UnsavedTexts(EditorTexts.unsavedShader(context, name))
    }
}
