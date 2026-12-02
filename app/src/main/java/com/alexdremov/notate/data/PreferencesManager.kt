@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package com.alexdremov.notate.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import com.alexdremov.notate.model.PenTool
import com.alexdremov.notate.model.Tag
import com.alexdremov.notate.model.ToolbarItem
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.protobuf.ProtoBuf
import kotlinx.serialization.protobuf.ProtoNumber

@Serializable
enum class SortOption(
    val displayName: String,
) {
    NAME_ASC("По имени (А-Я)"),
    NAME_DESC("По имени (Я-А)"),
    DATE_NEWEST("По дате (новые)"),
    DATE_OLDEST("По дате (старые)"),
}

@Serializable
data class ProjectConfig(
    @ProtoNumber(1)
    val id: String,
    @ProtoNumber(2)
    val name: String,
    @ProtoNumber(3)
    val uri: String,
)

@Serializable
data class FavoriteColors(
    @ProtoNumber(1)
    val colors: List<Int>,
)

object PreferencesManager {
    private const val PREFS_NAME = "notate_prefs"

    const val DEFAULT_PROJECT_ID = "default"
    const val DEFAULT_PROJECT_NAME = "Заметки"

    private const val KEY_PROJECTS = "projects_list"
    private const val KEY_TOOLBAR_ITEMS = "toolbar_items_config"
    private const val KEY_COLORS = "favorite_colors"
    private const val KEY_TAGS = "defined_tags"
    private const val KEY_SORT_OPTION = "browser_sort_option"

    private val protoBuf = ProtoBuf

    private fun getPrefs(context: Context): SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getSortOption(context: Context): SortOption {
        val name = getPrefs(context).getString(KEY_SORT_OPTION, SortOption.DATE_NEWEST.name)
        return try {
            SortOption.valueOf(name ?: SortOption.DATE_NEWEST.name)
        } catch (e: Exception) {
            SortOption.DATE_NEWEST
        }
    }

    fun saveSortOption(
        context: Context,
        option: SortOption,
    ) {
        getPrefs(context).edit().putString(KEY_SORT_OPTION, option.name).apply()
    }

    fun getProjects(context: Context): List<ProjectConfig> {
        val default = defaultProject()
        val stored = getStoredProjects(context)
        if (stored != listOf(default)) {
            saveProjects(context, listOf(default))
        }
        return listOf(default)
    }

    private fun defaultProject(): ProjectConfig =
        ProjectConfig(
            id = DEFAULT_PROJECT_ID,
            name = DEFAULT_PROJECT_NAME,
            uri = "",
        )

    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    private fun getStoredProjects(context: Context): List<ProjectConfig>? {
        val data = getPrefs(context).getString(KEY_PROJECTS, null) ?: return null
        return try {
            val bytes = Base64.decode(data, Base64.DEFAULT)
            protoBuf.decodeFromByteArray(ListSerializer(ProjectConfig.serializer()), bytes)
        } catch (e: Exception) {
            try {
                val projects = Json.decodeFromString<List<ProjectConfig>>(data)
                saveProjects(context, projects)
                projects
            } catch (jsonError: Exception) {
                emptyList()
            }
        }
    }

    fun addProject(
        context: Context,
        config: ProjectConfig,
    ) {
        val current = getProjects(context).toMutableList()
        current.add(config)
        saveProjects(context, current)
    }

    fun removeProject(
        context: Context,
        id: String,
    ) {
        val current = getProjects(context).toMutableList()
        current.removeAll { it.id == id }
        saveProjects(context, current)
    }

    fun updateProject(
        context: Context,
        config: ProjectConfig,
    ) {
        val current = getProjects(context).toMutableList()
        val index = current.indexOfFirst { it.id == config.id }
        if (index != -1) {
            current[index] = config
            saveProjects(context, current)
        }
    }

    fun saveProjects(
        context: Context,
        list: List<ProjectConfig>,
    ) {
        val bytes = protoBuf.encodeToByteArray(ListSerializer(ProjectConfig.serializer()), list)
        val string = Base64.encodeToString(bytes, Base64.DEFAULT)
        getPrefs(context).edit().putString(KEY_PROJECTS, string).apply()
    }

    fun getTags(context: Context): List<Tag> {
        val data = getPrefs(context).getString(KEY_TAGS, null) ?: return emptyList()
        return try {
            val bytes = Base64.decode(data, Base64.DEFAULT)
            protoBuf.decodeFromByteArray(ListSerializer(Tag.serializer()), bytes).sortedBy { it.order }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun saveTags(
        context: Context,
        tags: List<Tag>,
    ) {
        val bytes = protoBuf.encodeToByteArray(ListSerializer(Tag.serializer()), tags)
        val string = Base64.encodeToString(bytes, Base64.DEFAULT)
        getPrefs(context).edit().putString(KEY_TAGS, string).apply()
    }

    fun saveToolbarItems(
        context: Context,
        items: List<com.alexdremov.notate.model.ToolbarItem>,
    ) {
        val bytes = protoBuf.encodeToByteArray(ListSerializer(ToolbarItem.serializer()), items)
        val string = Base64.encodeToString(bytes, Base64.DEFAULT)
        getPrefs(context).edit().putString(KEY_TOOLBAR_ITEMS, string).apply()
    }

    fun getToolbarItems(context: Context): List<com.alexdremov.notate.model.ToolbarItem> {
        val data = getPrefs(context).getString(KEY_TOOLBAR_ITEMS, null)
        if (data != null) {
            return try {
                val bytes = Base64.decode(data, Base64.DEFAULT)
                protoBuf.decodeFromByteArray(ListSerializer(ToolbarItem.serializer()), bytes)
            } catch (e: Exception) {
                try {
                    val items = Json.decodeFromString<List<com.alexdremov.notate.model.ToolbarItem>>(data)
                    saveToolbarItems(context, items)
                    items
                } catch (jsonError: Exception) {
                    defaultToolbarItems()
                }
            }
        }
        return defaultToolbarItems()
    }

    private fun defaultToolbarItems(): List<com.alexdremov.notate.model.ToolbarItem> {
        val items = mutableListOf<com.alexdremov.notate.model.ToolbarItem>()
        val defaultPens = PenTool.defaultPens()

        defaultPens.forEach { tool ->
            when (tool.type) {
                com.alexdremov.notate.model.ToolType.PEN -> {
                    items.add(
                        com.alexdremov.notate.model.ToolbarItem.Pen(tool),
                    )
                }
                com.alexdremov.notate.model.ToolType.ERASER -> {
                    items.add(
                        com.alexdremov.notate.model.ToolbarItem.Eraser(tool),
                    )
                }
                com.alexdremov.notate.model.ToolType.SELECT -> {
                    items.add(
                        com.alexdremov.notate.model.ToolbarItem.Select(tool),
                    )
                }
                com.alexdremov.notate.model.ToolType.TEXT -> {
                    items.add(
                        com.alexdremov.notate.model.ToolbarItem.Pen(tool),
                    )
                }
            }
        }

        items.add(
            com.alexdremov.notate.model.ToolbarItem.Action(com.alexdremov.notate.model.ActionType.UNDO),
        )
        items.add(
            com.alexdremov.notate.model.ToolbarItem.Action(com.alexdremov.notate.model.ActionType.REDO),
        )
        items.add(
            com.alexdremov.notate.model.ToolbarItem.Widget(com.alexdremov.notate.model.WidgetType.PAGE_NAVIGATION),
        )
        return items
    }

    fun saveFavoriteColors(
        context: Context,
        colors: List<Int>,
    ) {
        val wrapper = FavoriteColors(colors)
        val bytes = protoBuf.encodeToByteArray(FavoriteColors.serializer(), wrapper)
        val string = Base64.encodeToString(bytes, Base64.DEFAULT)
        getPrefs(context).edit().putString(KEY_COLORS, string).apply()
    }

    fun getFavoriteColors(context: Context): List<Int> {
        val data = getPrefs(context).getString(KEY_COLORS, null) ?: return defaultColors()
        return try {
            val bytes = Base64.decode(data, Base64.DEFAULT)
            protoBuf.decodeFromByteArray(FavoriteColors.serializer(), bytes).colors
        } catch (e: Exception) {
            try {
                val colors = Json.decodeFromString<List<Int>>(data)
                saveFavoriteColors(context, colors)
                colors
            } catch (jsonError: Exception) {
                defaultColors()
            }
        }
    }

    private fun defaultColors(): List<Int> =
        listOf(
            android.graphics.Color.BLACK,
            android.graphics.Color.parseColor("#424242"),
            android.graphics.Color.parseColor("#1A237E"),
            android.graphics.Color.parseColor("#B71C1C"),
            android.graphics.Color.parseColor("#1B5E20"),
            android.graphics.Color.parseColor("#2196F3"),
            android.graphics.Color.parseColor("#4CAF50"),
            android.graphics.Color.parseColor("#BBDEFB"),
            android.graphics.Color.parseColor("#FFCDD2"),
            android.graphics.Color.parseColor("#FFF9C4"),
        )


    fun isScribbleToEraseEnabled(context: Context): Boolean = getPrefs(context).getBoolean("scribble_to_erase", true)

    fun setScribbleToEraseEnabled(
        context: Context,
        enabled: Boolean,
    ) {
        getPrefs(context).edit().putBoolean("scribble_to_erase", enabled).apply()
    }

    fun isShapePerfectionEnabled(context: Context): Boolean = getPrefs(context).getBoolean("shape_perfection_enabled", true)

    fun setShapePerfectionEnabled(
        context: Context,
        enabled: Boolean,
    ) {
        getPrefs(context).edit().putBoolean("shape_perfection_enabled", enabled).apply()
    }

    fun getShapePerfectionDelay(context: Context): Long {
        return getPrefs(context).getLong("shape_perfection_delay", 600L)
    }

    fun setShapePerfectionDelay(
        context: Context,
        delayMs: Long,
    ) {
        getPrefs(context).edit().putLong("shape_perfection_delay", delayMs).apply()
    }

    fun isAngleSnappingEnabled(context: Context): Boolean = getPrefs(context).getBoolean("angle_snapping_enabled", true)

    fun setAngleSnappingEnabled(
        context: Context,
        enabled: Boolean,
    ) {
        getPrefs(context).edit().putBoolean("angle_snapping_enabled", enabled).apply()
    }

    fun isAxisLockingEnabled(context: Context): Boolean = getPrefs(context).getBoolean("axis_locking_enabled", true)

    fun setAxisLockingEnabled(
        context: Context,
        enabled: Boolean,
    ) {
        getPrefs(context).edit().putBoolean("axis_locking_enabled", enabled).apply()
    }

    fun isCollapsibleToolbarEnabled(context: Context): Boolean = getPrefs(context).getBoolean("collapsible_toolbar_enabled", false)

    fun setCollapsibleToolbarEnabled(
        context: Context,
        enabled: Boolean,
    ) {
        getPrefs(context).edit().putBoolean("collapsible_toolbar_enabled", enabled).apply()
    }

    fun getToolbarCollapseTimeout(context: Context): Long {
        return getPrefs(context).getLong("toolbar_collapse_timeout", 3000L)
    }

    fun setToolbarCollapseTimeout(
        context: Context,
        timeoutMs: Long,
    ) {
        getPrefs(context).edit().putLong("toolbar_collapse_timeout", timeoutMs).apply()
    }

    fun isFixedPageCenterHorizontalEnabled(context: Context): Boolean = getPrefs(context).getBoolean("fixed_page_center_horizontal", true)

    fun setFixedPageCenterHorizontalEnabled(
        context: Context,
        enabled: Boolean,
    ) {
        getPrefs(context).edit().putBoolean("fixed_page_center_horizontal", enabled).apply()
    }



    // --- Debug Preferences Accessors ---

    fun isDebugSimpleRendererEnabled(context: Context): Boolean = getPrefs(context).getBoolean("debug_use_simple_renderer", false)

    fun setDebugSimpleRendererEnabled(
        context: Context,
        enabled: Boolean,
    ) {
        getPrefs(context).edit().putBoolean("debug_use_simple_renderer", enabled).apply()
    }

    fun isDebugRamUsageEnabled(context: Context): Boolean = getPrefs(context).getBoolean("debug_show_ram_usage", false)

    fun setDebugRamUsageEnabled(
        context: Context,
        enabled: Boolean,
    ) {
        getPrefs(context).edit().putBoolean("debug_show_ram_usage", enabled).apply()
    }

    fun isDebugShowTilesEnabled(context: Context): Boolean = getPrefs(context).getBoolean("debug_show_tiles", false)

    fun setDebugShowTilesEnabled(
        context: Context,
        enabled: Boolean,
    ) {
        getPrefs(context).edit().putBoolean("debug_show_tiles", enabled).apply()
    }

    fun isDebugShowRegionsEnabled(context: Context): Boolean = getPrefs(context).getBoolean("debug_show_regions", false)

    fun setDebugShowRegionsEnabled(
        context: Context,
        enabled: Boolean,
    ) {
        getPrefs(context).edit().putBoolean("debug_show_regions", enabled).apply()
    }

    fun isDebugBoundingBoxEnabled(context: Context): Boolean = getPrefs(context).getBoolean("debug_show_bounding_box", false)

    fun setDebugBoundingBoxEnabled(
        context: Context,
        enabled: Boolean,
    ) {
        getPrefs(context).edit().putBoolean("debug_show_bounding_box", enabled).apply()
    }

    fun isDebugProfilingEnabled(context: Context): Boolean = getPrefs(context).getBoolean("debug_enable_profiling", false)

    fun setDebugProfilingEnabled(
        context: Context,
        enabled: Boolean,
    ) {
        getPrefs(context).edit().putBoolean("debug_enable_profiling", enabled).apply()
    }



    fun getMinLogLevel(context: Context): Int = getPrefs(context).getInt("min_log_level_to_show", 4)

    fun setMinLogLevel(
        context: Context,
        level: Int,
    ) {
        getPrefs(context).edit().putInt("min_log_level_to_show", level).apply()
    }

    fun saveFloatingWindowRect(
        context: Context,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
    ) {
        val str = "$x,$y,$w,$h"
        getPrefs(context).edit().putString("float_window_rect", str).apply()
    }

    fun getFloatingWindowRect(context: Context): IntArray? {
        val str = getPrefs(context).getString("float_window_rect", null) ?: return null
        return try {
            val parts = str.split(",")
            if (parts.size == 4) {
                intArrayOf(parts[0].toInt(), parts[1].toInt(), parts[2].toInt(), parts[3].toInt())
            } else {
                null
            }
        } catch (e: Exception) {
            null
        }
    }

}