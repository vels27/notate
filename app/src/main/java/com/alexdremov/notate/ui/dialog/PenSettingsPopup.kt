package com.alexdremov.notate.ui.dialog

import android.content.Context
import android.graphics.Rect
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.PopupWindow
import androidx.core.content.ContextCompat
import com.alexdremov.notate.R
import com.alexdremov.notate.config.CanvasConfig
import com.alexdremov.notate.databinding.DialogPenSettingsBinding
import com.alexdremov.notate.model.PenTool
import com.alexdremov.notate.model.StrokeType
import com.alexdremov.notate.ui.dpToPx
import com.alexdremov.notate.ui.mmToPx
import com.alexdremov.notate.ui.pxToMm
import com.onyx.android.sdk.api.device.EpdDeviceManager
import com.onyx.android.sdk.api.device.epd.EpdController
import com.onyx.android.sdk.api.device.epd.UpdateMode
import kotlin.math.roundToInt

class PenSettingsPopup(
    private val context: Context,
    private val tool: PenTool,
    private val onUpdate: (PenTool) -> Unit,
    private val onRemove: (PenTool) -> Unit,
    private val onDismiss: () -> Unit,
) {
    private val binding = DialogPenSettingsBinding.inflate(LayoutInflater.from(context), null, false)
    private val popupWindow =
        PopupWindow(
            binding.root,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            true,
        )

    private var currentTool = tool.copy()

    init {
        popupWindow.setBackgroundDrawable(ContextCompat.getDrawable(context, android.R.color.transparent))
        popupWindow.elevation = 16f

        binding.root.addOnAttachStateChangeListener(
            object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {}
                override fun onViewDetachedFromWindow(v: View) { onDismiss() }
            },
        )

        setupMainUI()
    }

    private fun refreshHighQuality(view: View) {
        com.alexdremov.notate.util.EpdFastModeController.exitFastMode()
        view.post { EpdController.invalidate(view, UpdateMode.GC) }
    }

    private fun setupMainUI() {
        binding.btnRemove.setOnClickListener { onRemove(currentTool); dismiss() }

        if (currentTool.type == com.alexdremov.notate.model.ToolType.TEXT) {
            setupTextUI(); return
        }
        if (currentTool.type == com.alexdremov.notate.model.ToolType.ERASER) {
            setupEraserUI()
        } else if (currentTool.type == com.alexdremov.notate.model.ToolType.SELECT) {
            setupSelectUI()
        } else {
            setupPenUI()
        }

        val initialMm = context.pxToMm(currentTool.width)
        val roundedMm = (initialMm * 10).roundToInt() / 10f
        val maxMm = if (currentTool.type == com.alexdremov.notate.model.ToolType.ERASER) 50f else currentTool.strokeType.maxWidthMm
        binding.sliderWidth.valueTo = maxMm
        binding.sliderWidth.value = roundedMm.coerceIn(CanvasConfig.TOOLS_MIN_STROKE_MM, maxMm)
        binding.tvWidthValue.text = java.lang.String.format("%.1f mm", binding.sliderWidth.value)
        binding.sliderWidth.addOnChangeListener { _, value, _ ->
            val px = context.mmToPx(value)
            binding.tvWidthValue.text = java.lang.String.format("%.1f mm", value)
            updateTool { it.copy(width = px) }
        }
        binding.sliderWidth.addOnSliderTouchListener(
            object : com.google.android.material.slider.Slider.OnSliderTouchListener {
                override fun onStartTrackingTouch(slider: com.google.android.material.slider.Slider) {
                    com.alexdremov.notate.util.EpdFastModeController.enterFastMode()
                }
                override fun onStopTrackingTouch(slider: com.google.android.material.slider.Slider) {
                    com.alexdremov.notate.util.EpdFastModeController.exitFastMode()
                }
            },
        )
    }

    private fun setupTextUI() {
        binding.tvTitle.text = context.getString(R.string.text_settings)
        binding.gridStyles.visibility = View.GONE
        binding.rgEraserTypes.visibility = View.GONE
        binding.divider1.visibility = View.GONE
        binding.btnRemove.visibility = View.VISIBLE
        binding.layoutWidthLabels.visibility = View.VISIBLE
        binding.tvWidthLabel.text = context.getString(R.string.font_size)
        binding.sliderWidth.visibility = View.VISIBLE
        val currentSize = currentTool.width
        binding.sliderWidth.valueFrom = 10f
        binding.sliderWidth.valueTo = 100f
        binding.sliderWidth.stepSize = 1f
        binding.sliderWidth.value = currentSize.coerceIn(10f, 100f)
        binding.tvWidthValue.text = binding.sliderWidth.value.toInt().toString() + context.getString(R.string.px_unit)
        binding.sliderWidth.addOnChangeListener { _, value, _ ->
            binding.tvWidthValue.text = value.toInt().toString() + context.getString(R.string.px_unit)
            updateTool { it.copy(width = value) }
        }
    }

    private fun setupSelectUI() {
        binding.tvTitle.text = context.getString(R.string.select_tool_title)
        binding.gridStyles.visibility = View.GONE
        binding.rgEraserTypes.visibility = View.VISIBLE
        binding.divider2.visibility = View.GONE
        binding.btnRemove.visibility = View.GONE
        binding.layoutWidthLabels.visibility = View.GONE
        binding.sliderWidth.visibility = View.GONE
        binding.divider1.visibility = View.GONE
        binding.rbEraserStandard.text = context.getString(R.string.rectangle_selection)
        binding.rbEraserStroke.text = context.getString(R.string.lasso_selection)
        binding.rbEraserLasso.visibility = View.GONE
        when (currentTool.selectionType) {
            com.alexdremov.notate.model.SelectionType.RECTANGLE -> binding.rbEraserStandard.isChecked = true
            com.alexdremov.notate.model.SelectionType.LASSO -> binding.rbEraserStroke.isChecked = true
        }
        binding.rgEraserTypes.setOnCheckedChangeListener { _, checkedId ->
            val type = when (checkedId) {
                R.id.rbEraserStandard -> com.alexdremov.notate.model.SelectionType.RECTANGLE
                R.id.rbEraserStroke -> com.alexdremov.notate.model.SelectionType.LASSO
                else -> com.alexdremov.notate.model.SelectionType.RECTANGLE
            }
            updateTool { it.copy(selectionType = type) }
        }
    }

    private fun setupEraserUI() {
        binding.tvTitle.text = context.getString(R.string.eraser_settings)
        binding.gridStyles.visibility = View.GONE
        binding.rgEraserTypes.visibility = View.VISIBLE
        binding.divider2.visibility = View.GONE
        binding.btnRemove.visibility = View.GONE
        when (currentTool.eraserType) {
            com.alexdremov.notate.model.EraserType.STANDARD -> binding.rbEraserStandard.isChecked = true
            com.alexdremov.notate.model.EraserType.STROKE -> binding.rbEraserStroke.isChecked = true
            com.alexdremov.notate.model.EraserType.LASSO -> binding.rbEraserLasso.isChecked = true
        }
        updateWidthSliderVisibility(currentTool.eraserType)
        binding.rgEraserTypes.setOnCheckedChangeListener { _, checkedId ->
            val type = when (checkedId) {
                R.id.rbEraserStandard -> com.alexdremov.notate.model.EraserType.STANDARD
                R.id.rbEraserStroke -> com.alexdremov.notate.model.EraserType.STROKE
                R.id.rbEraserLasso -> com.alexdremov.notate.model.EraserType.LASSO
                else -> com.alexdremov.notate.model.EraserType.STANDARD
            }
            updateWidthSliderVisibility(type)
            updateTool { it.copy(eraserType = type) }
        }
    }

    private fun updateWidthSliderVisibility(eraserType: com.alexdremov.notate.model.EraserType) {
        val isLasso = eraserType == com.alexdremov.notate.model.EraserType.LASSO
        val visibility = if (isLasso) View.GONE else View.VISIBLE
        binding.layoutWidthLabels.visibility = visibility
        binding.sliderWidth.visibility = visibility
        binding.divider1.visibility = visibility
    }

    private fun setupPenUI() {
        binding.tvTitle.text = context.getString(R.string.pen_style)
        binding.gridStyles.visibility = View.VISIBLE
        binding.rgEraserTypes.visibility = View.GONE
        binding.divider1.visibility = View.VISIBLE
        binding.layoutWidthLabels.visibility = View.VISIBLE
        binding.sliderWidth.visibility = View.VISIBLE
        binding.divider2.visibility = View.VISIBLE
        binding.btnRemove.visibility = View.VISIBLE
        val styleViews = mapOf(
            StrokeType.FOUNTAIN to binding.styleFountain,
            StrokeType.BALLPOINT to binding.styleBallpoint,
            StrokeType.FINELINER to binding.styleFineliner,
            StrokeType.HIGHLIGHTER to binding.styleHighlighter,
            StrokeType.BRUSH to binding.styleBrush,
            StrokeType.CHARCOAL to binding.styleCharcoal,
            StrokeType.DASH to binding.styleDash,
        )
        fun updateSliderRange(type: StrokeType) {
            val maxMm = type.maxWidthMm
            if (binding.sliderWidth.value > maxMm) binding.sliderWidth.value = maxMm
            binding.sliderWidth.valueTo = maxMm
        }
        fun updateStyleSelection(selectedType: StrokeType) {
            styleViews.forEach { (type, view) ->
                view.isSelected = (type == selectedType)
                if (type == selectedType) {
                    view.setColorFilter(android.graphics.Color.BLACK)
                } else { view.clearColorFilter() }
            }
            updateSliderRange(selectedType)
        }
        styleViews.forEach { (type, view) ->
            view.setOnClickListener {
                updateTool { it.copy(strokeType = type) }
                updateStyleSelection(type)
            }
        }
        updateStyleSelection(currentTool.strokeType)
    }

    private fun updateTool(modifier: (PenTool) -> PenTool) {
        currentTool = modifier(currentTool)
        onUpdate(currentTool)
    }

    fun show(parent: View, targetRect: Rect) {
        val displayMetrics = context.resources.displayMetrics
        val screenWidth = displayMetrics.widthPixels
        val screenHeight = displayMetrics.heightPixels
        val anchorX = targetRect.left
        val anchorY = targetRect.top
        val anchorHeight = targetRect.height()
        binding.root.measure(
            View.MeasureSpec.makeMeasureSpec(screenWidth, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(screenHeight, View.MeasureSpec.AT_MOST),
        )
        val popupWidth = binding.root.measuredWidth
        val popupHeight = binding.root.measuredHeight
        var xPos = anchorX
        val padding = context.dpToPx(16)
        if (xPos + popupWidth > screenWidth - padding) xPos = (screenWidth - padding) - popupWidth
        if (xPos < padding) xPos = padding
        val yPos: Int = if (anchorY > screenHeight / 2) anchorY - popupHeight - context.dpToPx(10) else anchorY + anchorHeight + context.dpToPx(10)
        popupWindow.showAtLocation(parent, android.view.Gravity.NO_GRAVITY, xPos, yPos)
        refreshHighQuality(binding.root)
    }

    fun show(anchor: View) {
        val displayMetrics = context.resources.displayMetrics
        val screenWidth = displayMetrics.widthPixels
        val screenHeight = displayMetrics.heightPixels
        val anchorLocation = IntArray(2)
        anchor.getLocationOnScreen(anchorLocation)
        val anchorX = anchorLocation[0]
        val anchorY = anchorLocation[1]
        binding.root.measure(
            View.MeasureSpec.makeMeasureSpec(screenWidth, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(screenHeight, View.MeasureSpec.AT_MOST),
        )
        val popupWidth = binding.root.measuredWidth
        val popupHeight = binding.root.measuredHeight
        var xOffset = 0
        val padding = context.dpToPx(16)
        if (anchorX + popupWidth > screenWidth - padding) xOffset = (screenWidth - padding) - (anchorX + popupWidth)
        if (anchorX + xOffset < padding) xOffset = padding - anchorX
        if (anchorY > screenHeight / 2) {
            val yOffset = -(popupHeight + anchor.height + context.dpToPx(10))
            popupWindow.showAsDropDown(anchor, xOffset, yOffset)
        } else {
            popupWindow.showAsDropDown(anchor, xOffset, context.dpToPx(10))
        }
        refreshHighQuality(binding.root)
    }

    fun dismiss() { popupWindow.dismiss() }
}
