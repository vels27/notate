@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package com.alexdremov.notate

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.alexdremov.notate.databinding.ActivityMainBinding
import com.alexdremov.notate.model.ToolType
import com.alexdremov.notate.model.ToolbarItem
import com.alexdremov.notate.ui.OnyxCanvasView
import com.alexdremov.notate.ui.SettingsSidebarController
import com.alexdremov.notate.ui.SidebarCoordinator
import com.alexdremov.notate.ui.ToolbarCoordinator
import com.alexdremov.notate.ui.toolbar.MainToolbar
import com.alexdremov.notate.util.Logger
import com.alexdremov.notate.vm.DrawingViewModel
import com.onyx.android.sdk.api.device.epd.EpdController
import com.onyx.android.sdk.api.device.epd.UpdateMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.geometry.Rect as ComposeRect

class CanvasActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private val viewModel: DrawingViewModel by viewModels()
    private var activePenPopup: com.alexdremov.notate.ui.dialog.PenSettingsPopup? = null
    private var isGridOpen = false
    private val isToolbarHorizontal = mutableStateOf(true)
    private var progressDialog: androidx.appcompat.app.AlertDialog? = null

    private lateinit var sidebarCoordinator: SidebarCoordinator
    private lateinit var sidebarController: SettingsSidebarController
    private lateinit var toolbarCoordinator: ToolbarCoordinator

    private var autoSaveJob: Job? = null

    private var currentCanvasPath: String? = null
    private var isFixedPageState: androidx.compose.runtime.MutableState<Boolean>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        com.alexdremov.notate.data.SyncManager.cancelAllSyncs()
        com.alexdremov.notate.data.SyncManager.isCanvasOpen = true

        onBackPressedDispatcher.addCallback(object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val path = currentCanvasPath
                if (path != null) {
                    lifecycleScope.launch {
                        val finalMetadata =
                            try {
                                binding.canvasView.getCanvasData().copy(
                                    toolbarItems = viewModel.toolbarItems.value,
                                )
                            } catch (e: Exception) {
                                Logger.e("CanvasActivity", "Failed to capture final metadata", e)
                                null
                            }

                        ProcessLifecycleOwner.get().lifecycleScope.launch {
                            viewModel.closeSession(path, finalMetadata)
                        }

                        finish()
                    }
                } else {
                    finish()
                }
            }
        })

        isFixedPageState = mutableStateOf(false)

        EpdController.setViewDefaultUpdateMode(window.decorView, UpdateMode.DU)
        EpdController.setDisplayScheme(EpdController.SCHEME_SCRIBBLE)

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        currentCanvasPath = intent.getStringExtra("CANVAS_PATH")

        enableImmersiveMode()

        sidebarCoordinator = SidebarCoordinator(this, binding.settingsSidebarContainer, binding.sidebarScrim)
        sidebarCoordinator.onStateChanged = {
            updateDrawingEnabledState()
            updateExclusionRects()
        }

        toolbarCoordinator = ToolbarCoordinator(this, binding.toolbarContainer, binding.root) { _ ->
            updateExclusionRects()
        }
        toolbarCoordinator.onOrientationChanged = {
            isToolbarHorizontal.value = toolbarCoordinator.getOrientation() == android.widget.LinearLayout.HORIZONTAL
        }
        toolbarCoordinator.onDragStateChanged = { isDragging ->
            viewModel.setToolbarDragging(isDragging)
        }

        binding.canvasView.setActionPopupContainer(binding.selectionActionsContainer)

        var isToolbarInteractionActive = false
        val finishToolbarInteraction = {
            if (isToolbarInteractionActive) {
                isToolbarInteractionActive = false
                if (!viewModel.isEditMode.value) {
                    viewModel.setDrawingEnabled(true)
                }
                com.onyx.android.sdk.api.device.EpdDeviceManager.exitAnimationUpdate(true)
            }
        }

        binding.toolbarContainer.onDown = {
            if (!isToolbarInteractionActive) {
                isToolbarInteractionActive = true
                viewModel.setDrawingEnabled(false)
                com.onyx.android.sdk.api.device.EpdDeviceManager.enterAnimationUpdate(true)
            }
        }

        binding.toolbarContainer.onUp = { finishToolbarInteraction() }

        binding.toolbarContainer.onLongPress = {
            finishToolbarInteraction()
            if (!viewModel.isToolbarCollapsed.value) {
                viewModel.setEditMode(true)
            }
        }

        toolbarCoordinator.setup()

        toolbarCoordinator.onRequestCollapse = {
            val shouldCollapse =
                with(viewModel) {
                    !isToolbarCollapsed.value &&
                        !isToolbarDragging.value &&
                        !isEditMode.value &&
                        !isPenPopupOpen.value
                }
            if (shouldCollapse && !sidebarCoordinator.isOpen) {
                viewModel.setToolbarCollapsed(true)
            }
        }

        binding.toolbarContainer.removeAllViews()
        val composeToolbar = androidx.compose.ui.platform.ComposeView(this).apply {
            layoutParams =
                android.view.ViewGroup.LayoutParams(
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                )
            setViewCompositionStrategy(
                androidx.compose.ui.platform.ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed,
            )
            setContent {
                val horizontal by remember { isToolbarHorizontal }
                MainToolbar(
                    viewModel = viewModel,
                    isHorizontal = horizontal,
                    canvasController = binding.canvasView.getController(),
                    canvasModel = binding.canvasView.getModel(),
                    onToolClick = { item: ToolbarItem, rect: ComposeRect ->
                        val androidRect =
                            android.graphics.Rect(
                                rect.left.toInt(),
                                rect.top.toInt(),
                                rect.right.toInt(),
                                rect.bottom.toInt(),
                            )
                        handleToolClick(item.id, androidRect)
                    },
                    onActionClick = { action ->
                        when (action) {
                            com.alexdremov.notate.model.ActionType.UNDO -> {
                                lifecycleScope.launch { binding.canvasView.undo() }
                            }

                            com.alexdremov.notate.model.ActionType.REDO -> {
                                lifecycleScope.launch { binding.canvasView.redo() }
                            }

                            else -> {}
                        }
                    },
                    onOpenSidebar = {
                        sidebarCoordinator.open()
                        sidebarController.showMainMenu()
                    },
                    onToolbarExpandStart = { toolbarCoordinator.savePosition() },
                    onToolbarExpanded = {
                        toolbarCoordinator.ensureOnScreen()
                        binding.canvasView.refreshScreen()
                    },
                    onToolbarCollapsed = { toolbarCoordinator.restorePosition() },
                )
            }
        }
        binding.toolbarContainer.addView(composeToolbar)

        sidebarController = SettingsSidebarController(
            this,
            binding.settingsSidebarContainer,
            viewModel,
            getCurrentStyle = { binding.canvasView.getBackgroundStyle() },
            isFixedPageMode = {
                binding.canvasView.getModel().canvasType == com.alexdremov.notate.data.CanvasType.FIXED_PAGES
            },
            onStyleUpdate = { newStyle ->
                lifecycleScope.launch { binding.canvasView.setBackgroundStyle(newStyle) }
            },
            onEditToolbar = {
                sidebarCoordinator.close()
                viewModel.setEditMode(true)
            },
        )
        binding.canvasView.onStrokeStarted = {
            activePenPopup?.dismiss()
            activePenPopup = null
            if (sidebarCoordinator.isOpen) {
                sidebarCoordinator.close()
            }
        }

        binding.canvasView.onBrowseFiles = {}

        val progressView = layoutInflater.inflate(R.layout.dialog_progress, null)
        val progressDialogBuilder =
            androidx.appcompat.app.AlertDialog.Builder(this)
                .setView(progressView)
                .setCancelable(false)
        progressDialog = progressDialogBuilder.create()

        val progressBar = progressView.findViewById<android.widget.ProgressBar>(R.id.progressBar)
        val progressMessage = progressView.findViewById<android.widget.TextView>(R.id.tv_progress_message)

        binding.canvasView.getController().setProgressCallback { isVisible, message, progress ->
            runOnUiThread {
                if (isVisible) {
                    if (!progressDialog!!.isShowing) {
                        progressDialog!!.show()
                    }
                    message?.let { progressMessage.text = it }
                    progressBar.progress = progress
                } else {
                    if (progressDialog!!.isShowing) {
                        progressDialog!!.dismiss()
                    }
                }
            }
        }

        binding.canvasView.setCursorView(binding.cursorView)
        binding.minimapView.setup(binding.canvasView)

        lifecycleScope.launch {
            repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
                launch {
                    Logger.userEvents.collect { event ->
                        binding.errorBanner.show(event)
                    }
                }
                launch {
                    viewModel.activeTool.collect { tool ->
                        binding.canvasView.setTool(tool)
                        if (tool.type == ToolType.ERASER) {
                            binding.canvasView.setEraser(tool)
                        }
                    }
                }
                launch {
                    viewModel.currentEraser.collect { eraser ->
                        eraser?.let { binding.canvasView.setEraser(it) }
                    }
                }
                launch {
                    viewModel.isDrawingEnabled.collect { enabled ->
                        binding.canvasView.setDrawingEnabled(enabled)
                    }
                }
                launch {
                    viewModel.isEditMode.collect { isEdit ->
                        binding.toolbarContainer.isDragEnabled = !isEdit
                    }
                }
                launch {
                    viewModel.isFixedPageCenterHorizontal.collect { enabled ->
                        binding.canvasView.setFixedPageCenterHorizontal(enabled)
                    }
                }
                launch {
                    viewModel.saveEvents.collect { event ->
                        when (event) {
                            is DrawingViewModel.SaveEvent.Conflict -> {
                                val fileName = event.conflictPath.substringAfterLast('/')
                                Logger.w("CanvasActivity", "External change detected! Saved as copy: $fileName")
                                val userEvent = Logger.UserEvent(
                                    message = "External modification detected. Saved as copy:\n$fileName",
                                    level = Logger.Level.WARNING,
                                )
                                binding.errorBanner.show(userEvent, duration = 8000L)
                            }
                        }
                    }
                }

                launch {
                    viewModel.currentSession.collect { session ->
                        if (session != null) {
                            withContext(Dispatchers.Main) {
                                val tUiStart = java.lang.System.currentTimeMillis()

                                binding.canvasView
                                    .getModel()
                                    .initializeSession(session.regionManager, session.metadata.nextStrokeOrder)
                                binding.canvasView.loadMetadata(session.metadata)

                                val isFixed = session.metadata.canvasType == com.alexdremov.notate.data.CanvasType.FIXED_PAGES
                                isFixedPageState?.value = isFixed
                                viewModel.setFixedPageMode(isFixed)

                                Logger.d("CanvasActivity", "UI Load:  " + (java.lang.System.currentTimeMillis() - tUiStart) + "ms")
                            }
                        }
                    }
                }
            }
        }

        loadCanvas()
        setupAutoSave()
    }

    private fun handleToolClick(
        toolId: String,
        targetRect: android.graphics.Rect,
    ) {
        val item = viewModel.toolbarItems.value.find { it.id == toolId }
        val isSelectionSafeTool =
            when (item) {
                is ToolbarItem.Pen -> item.penTool.type == ToolType.TEXT
                is ToolbarItem.Select -> true
                else -> false
            }

        if (viewModel.activeToolId.value != toolId && !isSelectionSafeTool) {
            lifecycleScope.launch { binding.canvasView.getController().clearSelection() }
        }
        binding.canvasView.dismissActionPopup()

        if (viewModel.activeToolId.value == toolId) {
            val tool =
                when (item) {
                    is ToolbarItem.Pen -> item.penTool
                    is ToolbarItem.Eraser -> viewModel.activeTool.value
                    is ToolbarItem.Select -> viewModel.activeTool.value
                    else -> null
                } ?: return

            val popup =
                com.alexdremov.notate.ui.dialog.PenSettingsPopup(
                    this,
                    tool,
                    onUpdate = { updatedTool ->
                        viewModel.updateTool(updatedTool)
                        if (updatedTool.type == ToolType.TEXT) {
                            lifecycleScope.launch {
                                binding.canvasView.getController().updateSelectedTextStyle(
                                    fontSize = updatedTool.width,
                                    color = updatedTool.color,
                                )
                            }
                        }
                    },
                    onRemove = { toolToRemove -> viewModel.removePen(toolToRemove.id) },
                    onDismiss = {
                        com.alexdremov.notate.util.EpdFastModeController.exitFastMode()
                        activePenPopup = null
                        viewModel.setPenPopupOpen(false)
                        updateDrawingEnabledState()
                    },
                )

            activePenPopup = popup
            viewModel.setPenPopupOpen(true)
            updateDrawingEnabledState()

            com.alexdremov.notate.util.EpdFastModeController.enterFastMode()
            activePenPopup?.show(binding.root, targetRect)
        } else {
            viewModel.selectTool(toolId)
        }
    }

    private fun loadCanvas() {
        val path = currentCanvasPath ?: return
        lifecycleScope.launch {
            viewModel.loadCanvasSession(path)
        }
    }

    override fun onResume() {
        super.onResume()
        com.alexdremov.notate.data.SyncManager.cancelAllSyncs()
        com.alexdremov.notate.data.SyncManager.isCanvasOpen = true
    }

    override fun onPause() {
        super.onPause()
        com.alexdremov.notate.data.SyncManager.isCanvasOpen = false

        val path = currentCanvasPath
        if (path != null) {
            ProcessLifecycleOwner.get().lifecycleScope.launch(Dispatchers.IO) {
                try {
                    saveCanvasSuspend(commit = true)
                } catch (e: Exception) {
                    Logger.e("CanvasActivity", "Background save/sync failed", e)
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        autoSaveJob?.cancel()
    }

    private fun saveCanvas(commit: Boolean = false) {
        ProcessLifecycleOwner.get().lifecycleScope.launch(Dispatchers.Default) {
            try {
                saveCanvasSuspend(commit)
            } catch (e: Exception) {
                Logger.e("CanvasActivity", "Auto-save failed", e)
            }
        }
    }

    private suspend fun saveCanvasSuspend(commit: Boolean = true) {
        val path = currentCanvasPath ?: return

        try {
            val updatedMetadata =
                withContext(Dispatchers.Main) {
                    try {
                        binding.canvasView.getCanvasData().copy(
                            toolbarItems = viewModel.toolbarItems.value,
                        )
                    } catch (e: Exception) {
                        Logger.e("CanvasActivity", "Failed to get canvas data", e)
                        null
                    }
                }

            if (updatedMetadata == null) {
                Logger.w("CanvasActivity", "Skipping save: failed to capture metadata")
                return
            }

            viewModel.saveCanvasSession(path, updatedMetadata, commit)
        } catch (e: Exception) {
            Logger.e("CanvasActivity", "saveCanvasSuspend exception", e)
        }
    }

    private fun enableImmersiveMode() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, binding.root).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    private fun updateDrawingEnabledState() {
        val shouldDisable = sidebarCoordinator.isOpen || isGridOpen || activePenPopup != null
        viewModel.setDrawingEnabled(!shouldDisable)
    }

    private fun updateExclusionRects() {
        val rects = mutableListOf<android.graphics.Rect>()
        rects.addAll(toolbarCoordinator.getRects())

        if (sidebarCoordinator.isOpen) {
            val sidebarRect = android.graphics.Rect()
            binding.settingsSidebarContainer.getGlobalVisibleRect(sidebarRect)
            rects.add(sidebarRect)
        }

        binding.canvasView.setExclusionRects(rects)
    }

    private fun setupAutoSave() {
        binding.canvasView.onContentChanged = {
            scheduleAutoSave()
        }
    }

    private fun scheduleAutoSave() {
        autoSaveJob?.cancel()
        autoSaveJob = lifecycleScope.launch {
            delay(500)
            if (isActive) {
                saveCanvas(commit = false)
            }
        }
    }
}
