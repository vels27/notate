package com.alexdremov.notate

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import com.alexdremov.notate.ui.home.NotesListScreen
import com.alexdremov.notate.ui.theme.NotateTheme
import com.alexdremov.notate.vm.HomeViewModel
import com.onyx.android.sdk.api.device.EpdDeviceManager

class MainActivity : ComponentActivity() {
    private val viewModel: HomeViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        EpdDeviceManager.enterAnimationUpdate(true)
        handleIntent(intent)

        setContent {
            NotateTheme {
                NotesListScreen(
                    viewModel = viewModel,
                    onNoteClick = { item ->
                        val intent =
                            Intent(this@MainActivity, CanvasActivity::class.java).apply {
                                putExtra("CANVAS_PATH", item.path)
                            }
                        this@MainActivity.startActivity(intent)
                    },
                    onNoteDelete = { item ->
                        viewModel.deleteItem(item)
                    },
                    onNoteRename = { item, newName ->
                        viewModel.renameItem(item, newName) {
                            // Refresh happens inside ViewModel
                        }
                    },
                    onAddNote = { name ->
                        viewModel.createCanvas(name) { path ->
                            val intent =
                                Intent(this@MainActivity, CanvasActivity::class.java).apply {
                                    putExtra("CANVAS_PATH", path)
                                }
                            this@MainActivity.startActivity(intent)
                        }
                    },
                )
            }
        }
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            val uri = intent.data ?: return
            val path = if (uri.scheme == "file") uri.path else uri.toString()
            if (path != null) {
                val canvasIntent =
                    Intent(this, CanvasActivity::class.java).apply {
                        putExtra("CANVAS_PATH", path)
                    }
                startActivity(canvasIntent)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        EpdDeviceManager.enterAnimationUpdate(true)
        viewModel.refresh()
    }

    override fun onPause() {
        super.onPause()
        EpdDeviceManager.exitAnimationUpdate(true)
    }
}
