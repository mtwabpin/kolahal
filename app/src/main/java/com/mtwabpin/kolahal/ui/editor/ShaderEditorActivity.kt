// REVIEWED: no
package com.mtwabpin.kolahal.ui.editor

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.mtwabpin.kolahal.shader.ShaderCatalog
import com.mtwabpin.kolahal.terminal.ShaderEditorViewModel
import com.mtwabpin.kolahal.ui.WindowActivity
import com.mtwabpin.kolahal.ui.theme.Term
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * The shader editor ([ShaderEditor]): one shader, in a window of its own with a card in Recents named
 * after its file ("rain.agsl"), as the script editor has for each script ([ScriptEditorActivity]).
 * - Its address is the shader's name ([address]): opening the same shader again brings its window
 *   back as it was; another shader opens another window.
 * - Back, Esc and Close save unsaved changes, then close the window and its card. Going to the
 *   background saves them too, so after Android closed the window, it opens the shader from storage.
 * - Home has no part in it: saving is [ShaderEditorViewModel]'s. The shader over home and the live
 *   wallpaper draw the saved file at once, so the window beside home in split screen shows the change.
 */
class ShaderEditorActivity : WindowActivity() {
    private val vm: ShaderEditorViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val name = nameOf(intent) ?: return close()
        vm.open(name)
        nameWindow("$name.${ShaderCatalog.EXT}")
        lifecycleScope.launch {
            vm.missing.first { it }
            Toast.makeText(this@ShaderEditorActivity, "That shader was removed", Toast.LENGTH_SHORT).show()
            close()
        }
        setWindowContent { ShaderEditorWindow(vm, onClose = ::close) }
    }

    override fun onStart() {
        super.onStart()
        vm.onShown()
    }

    companion object {
        /** Shader [name]'s window's address: one window for each. */
        fun address(name: String): Uri = Uri.Builder().scheme("kolahal").authority("shader").appendPath(name).build()

        private fun nameOf(intent: Intent?): String? =
            intent?.data?.takeIf { it.scheme == "kolahal" && it.host == "shader" }?.lastPathSegment?.takeIf { it.isNotBlank() }

        /** Opens shader [name] in its window, or brings that window to the front as it was. */
        fun open(context: Context, name: String) {
            context.startActivity(
                Intent(Intent.ACTION_EDIT, address(name), context, ShaderEditorActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT or if (context is android.app.Activity) 0 else Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
}

/** The editor in its window, once the shader is read; solid, as it was over home. */
@Composable
private fun ShaderEditorWindow(vm: ShaderEditorViewModel, onClose: () -> Unit) {
    val opened by vm.opened.collectAsStateWithLifecycle()
    val stored by vm.stored.collectAsStateWithLifecycle()
    Box(
        Modifier
            .fillMaxSize()
            .background(Term.bg),
    ) {
        val shader = opened ?: return@Box
        ShaderEditor(
            name = shader.name,
            code = shader.code,
            onSave = vm::save,
            onClose = { saved, check ->
                vm.closed(saved, check)
                onClose()
            },
            stored = stored,
            unsaved = shader.unsaved,
            onDiscarded = vm::discarded,
        )
    }
}
