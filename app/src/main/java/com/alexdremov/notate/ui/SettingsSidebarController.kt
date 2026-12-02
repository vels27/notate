package com.alexdremov.notate.ui

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.*
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.alexdremov.notate.R
import com.alexdremov.notate.model.BackgroundStyle
import com.alexdremov.notate.ui.pxToMm
import com.alexdremov.notate.ui.settings.InputSettingsPanel
import com.alexdremov.notate.ui.settings.InputSettingsState
import com.alexdremov.notate.ui.settings.InterfaceSettingsPanel
import com.alexdremov.notate.ui.settings.InterfaceSettingsState
import com.alexdremov.notate.ui.theme.NotateTheme
import com.alexdremov.notate.vm.DrawingViewModel
import kotlin.math.roundToInt

class SettingsSidebarController(
    private val context: Context,
    private val container: ViewGroup,
    private val viewModel: DrawingViewModel,
    private val getCurrentStyle: () -> BackgroundStyle,
    private val isFixedPageMode: () -> Boolean,
    private val onStyleUpdate: (BackgroundStyle) -> Unit,
    private val onEditToolbar: () -> Unit,
) {
    private val wrapperView: View = LayoutInflater.from(context).inflate(R.layout.sidebar_layout_wrapper, container, false)
    private val contentFrame: FrameLayout = wrapperView.findViewById(R.id.sidebar_content)
    private val tvTitle: TextView = wrapperView.findViewById(R.id.tv_sidebar_title)
    private val btnBack: ImageButton = wrapperView.findViewById(R.id.btn_sidebar_back)

    init {
        container.addView(wrapperView)
        showMainMenu()

        btnBack.setOnClickListener {
            showMainMenu()
        }
    }

    fun showMainMenu() {
        contentFrame.removeAllViews()
        val mainMenuView = LayoutInflater.from(context).inflate(R.layout.sidebar_main_menu, contentFrame, false)
        contentFrame.addView(mainMenuView)

        tvTitle.text = context.getString(R.string.settings_sidebar_title)
        btnBack.visibility = View.GONE

        mainMenuView.findViewById<View>(R.id.menu_item_background).setOnClickListener {
            showBackgroundSettings()
        }

        mainMenuView.findViewById<View>(R.id.menu_item_writing).setOnClickListener {
            showWritingMenu()
        }

        val docMenuItem = mainMenuView.findViewById<View>(R.id.menu_item_document)
        val docDivider = mainMenuView.findViewById<View>(R.id.divider_document)
        if (isFixedPageMode()) {
            docMenuItem.visibility = View.VISIBLE
            docDivider?.visibility = View.VISIBLE
            docMenuItem.setOnClickListener {
                showDocumentMenu()
            }
        } else {
            docMenuItem.visibility = View.GONE
            docDivider?.visibility = View.GONE
        }

        mainMenuView.findViewById<View>(R.id.menu_item_edit_toolbar).setOnClickListener {
            onEditToolbar()
        }
    }

    private fun showDocumentMenu() {
        contentFrame.removeAllViews()

        tvTitle.text = context.getString(R.string.settings_document)
        btnBack.visibility = View.VISIBLE

        val composeView =
            ComposeView(context).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setContent {
                    NotateTheme {
                        Surface(color = MaterialTheme.colorScheme.surface) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                            ) {
                                val isFixedPage by viewModel.isFixedPageMode.collectAsState()
                                val isCentered by viewModel.isFixedPageCenterHorizontal.collectAsState()

                                androidx.compose.material3.Text(
                                    text = stringResource(R.string.document_scroll),
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.padding(bottom = 8.dp),
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        androidx.compose.material3.Text(
                                            text = stringResource(R.string.document_center_horizontal),
                                            style = MaterialTheme.typography.bodyLarge,
                                        )
                                        androidx.compose.material3.Text(
                                            text = stringResource(R.string.document_center_horizontal_desc),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    androidx.compose.material3.Switch(
                                        checked = isCentered,
                                        onCheckedChange = { viewModel.setFixedPageCenterHorizontal(it) },
                                        enabled = isFixedPage,
                                    )
                                }
                            }
                        }
                    }
                }
            }

        contentFrame.addView(composeView)
    }

    private fun showWritingMenu() {
        contentFrame.removeAllViews()

        tvTitle.text = context.getString(R.string.settings_writing)
        btnBack.visibility = View.VISIBLE

        val composeView =
            ComposeView(context).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setContent {
                    NotateTheme {
                        Surface(color = MaterialTheme.colorScheme.surface) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                            ) {
                                val collapsible by viewModel.isCollapsibleToolbar.collectAsState()
                                val timeout by viewModel.toolbarCollapseTimeout.collectAsState()

                                val scribbleEnabled =
                                    com.alexdremov.notate.data.PreferencesManager
                                        .isScribbleToEraseEnabled(context)
                                val shapeEnabled =
                                    com.alexdremov.notate.data.PreferencesManager
                                        .isShapePerfectionEnabled(context)
                                val angleSnapping =
                                    com.alexdremov.notate.data.PreferencesManager
                                        .isAngleSnappingEnabled(context)
                                val axisLocking =
                                    com.alexdremov.notate.data.PreferencesManager
                                        .isAxisLockingEnabled(context)
                                val shapeDelay =
                                    com.alexdremov.notate.data.PreferencesManager
                                        .getShapePerfectionDelay(context)
                                        .toFloat()

                                val (localScribble, setScribble) =
                                    androidx.compose.runtime.remember {
                                        androidx.compose.runtime.mutableStateOf(
                                            scribbleEnabled,
                                        )
                                    }
                                val (localShape, setShape) =
                                    androidx.compose.runtime.remember {
                                        androidx.compose.runtime.mutableStateOf(
                                            shapeEnabled,
                                        )
                                    }
                                val (localAngle, setAngle) =
                                    androidx.compose.runtime.remember {
                                        androidx.compose.runtime.mutableStateOf(
                                            angleSnapping,
                                        )
                                    }
                                val (localAxis, setAxis) =
                                    androidx.compose.runtime.remember {
                                        androidx.compose.runtime.mutableStateOf(
                                            axisLocking,
                                        )
                                    }
                                val (localShapeDelay, setShapeDelay) =
                                    androidx.compose.runtime.remember {
                                        androidx.compose.runtime
                                            .mutableFloatStateOf(
                                                shapeDelay,
                                            )
                                    }

                                InputSettingsPanel(
                                    state = InputSettingsState(localScribble, localShape, localAngle, localAxis, localShapeDelay),
                                    onScribbleChange = {
                                        setScribble(it)
                                        com.alexdremov.notate.data.PreferencesManager
                                            .setScribbleToEraseEnabled(context, it)
                                    },
                                    onShapeChange = {
                                        setShape(it)
                                        com.alexdremov.notate.data.PreferencesManager
                                            .setShapePerfectionEnabled(context, it)
                                    },
                                    onAngleChange = {
                                        setAngle(it)
                                        com.alexdremov.notate.data.PreferencesManager
                                            .setAngleSnappingEnabled(context, it)
                                    },
                                    onAxisChange = {
                                        setAxis(it)
                                        com.alexdremov.notate.data.PreferencesManager
                                            .setAxisLockingEnabled(context, it)
                                    },
                                    onShapeDelayChange = { setShapeDelay(it) },
                                    onShapeDelayFinished = {
                                        com.alexdremov.notate.data.PreferencesManager.setShapePerfectionDelay(
                                            context,
                                            localShapeDelay.toLong(),
                                        )
                                    },
                                )

                                HorizontalDivider(
                                    modifier = Modifier.padding(vertical = 16.dp),
                                )

                                val (localTimeout, setLocalTimeout) =
                                    androidx.compose.runtime.remember(timeout) {
                                        androidx.compose.runtime.mutableFloatStateOf(timeout.toFloat())
                                    }

                                InterfaceSettingsPanel(
                                    state = InterfaceSettingsState(collapsible, localTimeout),
                                    onCollapsibleChange = { viewModel.setCollapsibleToolbar(it) },
                                    onTimeoutChange = { setLocalTimeout(it) },
                                    onTimeoutFinished = { viewModel.setToolbarCollapseTimeout(localTimeout.toLong()) },
                                )
                            }
                        }
                    }
                }
            }

        contentFrame.addView(composeView)
    }

    private fun showBackgroundSettings() {
        contentFrame.removeAllViews()
        val bgView = LayoutInflater.from(context).inflate(R.layout.dialog_background_settings, contentFrame, false)
        contentFrame.addView(bgView)

        tvTitle.text = context.getString(R.string.settings_background)
        btnBack.visibility = View.VISIBLE

        bindBackgroundSettings(bgView)
    }

    private fun bindBackgroundSettings(view: View) {
        com.alexdremov.notate.ui.settings.BackgroundSettingsBinder(
            context,
            view,
            getCurrentStyle,
            isFixedPageMode(),
            onStyleUpdate,
        )
    }
}
