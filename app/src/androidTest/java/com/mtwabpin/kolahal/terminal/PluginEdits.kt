// LAST_UPDATED: [2026-12-24 Thu 21:03]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

/** Saves the main file alone, as the editor of a plugin with one file does. */
fun ScriptEdits.save(id: Long, request: SaveRequest): CodeSave = saveFiles(id, FilesToSave(request)).result

/**
 * What an editor of a plugin with one file calls, without a plugin that is stored: [save] and [run] say what each comes to,
 * and nothing is written. Its files can't be changed.
 */
class OneFileEdits(
    private val save: () -> CodeSave = { CodeSave.Done() },
    private val run: (args: List<String>, event: Map<String, Any?>?) -> CodeSave = { _, _ -> CodeSave.Done() },
) : PluginFilesEdits {
    override suspend fun save(files: FilesToSave) = FilesSave(save(), main = files.main?.text)
    override suspend fun run(files: FilesToSave, args: List<String>, event: Map<String, Any?>?) = FilesSave(run(args, event), main = files.main?.text)
    override suspend fun add(module: String) = ModuleEdit.Gone
    override suspend fun rename(module: String, to: String) = ModuleEdit.Gone
    override suspend fun delete(module: String) = ModuleEdit.Gone
    override suspend fun undo(change: ModuleUndo) = ModuleEdit.Gone
}
