package com.folddesk.os.storage

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.folddesk.os.ui.theme.ThemeMode
import com.folddesk.os.windowmanager.InputUiMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "folddesk_prefs")

data class DesktopPreferences(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val wallpaperPreset: String = "deep_slate",
    val customWallpaperUri: String? = null,
    val immersiveMode: Boolean = false,
    val activeWorkspaceId: String = "general_productivity",
    val safTreeUri: String? = null,
    val showDesktopIcons: Boolean = true,
    val autoHideShortcutsWhenTiled: Boolean = true,
    val compactShortcutGrid: Boolean = false,
    val shortcutIconSizeDp: Int = 28,
    val inputUiMode: InputUiMode = InputUiMode.AUTO,
    val uiScale: Float = 1.0f,
    val autoHideTaskbar: Boolean = false,
    val pinnedTaskbarAppsCsv: String = "FILE_MANAGER,TEXT_EDITOR,WEB_BROWSER,NOTES,CALCULATOR",
    val favoriteAppsCsv: String = "FILE_MANAGER,TEXT_EDITOR,DOCUMENT_VIEWER,NOTES",
    /** "CATEGORY=handler;..." where handler is builtin, ask, or pkg:<package>. */
    val defaultHandlersRaw: String = "",
    /** Open Android apps in Samsung pop-up (freeform) view when launched from FoldDesk. */
    val androidAppsAsPopup: Boolean = true,
    /** Reopen the windows that were open last time when FoldDesk starts (off: start on a clean desktop). */
    val reopenWindowsAtStart: Boolean = false,
    /** Taskbar pins as AppRef keys (tools and Android apps). Null = not set yet, use the legacy tool list. */
    val taskbarPinsCsv: String? = null,
    /** Free icon positions: "workspaceId|appKey|col|row" entries separated by newlines. */
    val desktopIconPositionsRaw: String = "",
    /** Visual style: "folddesk" (design prototype) or "windows11". */
    val shellStyle: String = "folddesk",
    /** Built-in desktops the user deleted (built-ins are re-seeded on start, so they are hidden instead). */
    val hiddenDesktopsCsv: String = "",
    /** User's desktop order (workspace ids). Desktops not listed keep their default order after these. */
    val desktopOrderCsv: String = "",
    /** City for the taskbar weather (Windows 11 styles). Empty = not set. */
    val weatherCity: String = ""
)

class PreferencesStore(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val WALLPAPER_PRESET = stringPreferencesKey("wallpaper_preset")
        val CUSTOM_WALLPAPER_URI = stringPreferencesKey("custom_wallpaper_uri")
        val IMMERSIVE_MODE = booleanPreferencesKey("immersive_mode")
        val ACTIVE_WORKSPACE_ID = stringPreferencesKey("active_workspace_id")
        val SAF_TREE_URI = stringPreferencesKey("saf_tree_uri")
        val SHOW_DESKTOP_ICONS = booleanPreferencesKey("show_desktop_icons")
        val AUTO_HIDE_SHORTCUTS = booleanPreferencesKey("auto_hide_shortcuts")
        val COMPACT_SHORTCUTS = booleanPreferencesKey("compact_shortcuts")
        val SHORTCUT_ICON_SIZE = intPreferencesKey("shortcut_icon_size")
        val INPUT_UI_MODE = stringPreferencesKey("input_ui_mode")
        val UI_SCALE = floatPreferencesKey("ui_scale")
        val AUTO_HIDE_TASKBAR = booleanPreferencesKey("auto_hide_taskbar")
        val PINNED_TASKBAR_APPS = stringPreferencesKey("pinned_taskbar_apps")
        val FAVORITE_APPS = stringPreferencesKey("favorite_apps")
        val DEFAULT_HANDLERS = stringPreferencesKey("default_handlers")
        val ANDROID_APPS_AS_POPUP = booleanPreferencesKey("android_apps_as_popup")
        val REOPEN_WINDOWS_AT_START = booleanPreferencesKey("reopen_windows_at_start")
        val TASKBAR_PINS = stringPreferencesKey("taskbar_pins")
        val DESKTOP_ICON_POSITIONS = stringPreferencesKey("desktop_icon_positions")
        val SHELL_STYLE = stringPreferencesKey("shell_style")
        val HIDDEN_DESKTOPS = stringPreferencesKey("hidden_desktops")
        val DESKTOP_ORDER = stringPreferencesKey("desktop_order")
        val WEATHER_CITY = stringPreferencesKey("weather_city")
    }

    val preferencesFlow: Flow<DesktopPreferences> = context.dataStore.data.map { prefs ->
        DesktopPreferences(
            themeMode = runCatching {
                ThemeMode.valueOf(prefs[Keys.THEME_MODE] ?: ThemeMode.DARK.name)
            }.getOrDefault(ThemeMode.DARK),
            wallpaperPreset = prefs[Keys.WALLPAPER_PRESET] ?: "deep_slate",
            customWallpaperUri = prefs[Keys.CUSTOM_WALLPAPER_URI],
            immersiveMode = prefs[Keys.IMMERSIVE_MODE] ?: false,
            activeWorkspaceId = prefs[Keys.ACTIVE_WORKSPACE_ID] ?: "general_productivity",
            safTreeUri = prefs[Keys.SAF_TREE_URI],
            showDesktopIcons = prefs[Keys.SHOW_DESKTOP_ICONS] ?: true,
            autoHideShortcutsWhenTiled = prefs[Keys.AUTO_HIDE_SHORTCUTS] ?: true,
            compactShortcutGrid = prefs[Keys.COMPACT_SHORTCUTS] ?: false,
            shortcutIconSizeDp = (prefs[Keys.SHORTCUT_ICON_SIZE] ?: 28).coerceIn(20, 40),
            inputUiMode = runCatching {
                InputUiMode.valueOf(prefs[Keys.INPUT_UI_MODE] ?: InputUiMode.AUTO.name)
            }.getOrDefault(InputUiMode.AUTO),
            uiScale = (prefs[Keys.UI_SCALE] ?: 1.0f).coerceIn(0.85f, 1.35f),
            autoHideTaskbar = prefs[Keys.AUTO_HIDE_TASKBAR] ?: false,
            pinnedTaskbarAppsCsv = prefs[Keys.PINNED_TASKBAR_APPS]
                ?: "FILE_MANAGER,TEXT_EDITOR,WEB_BROWSER,NOTES,CALCULATOR",
            favoriteAppsCsv = prefs[Keys.FAVORITE_APPS]
                ?: "FILE_MANAGER,TEXT_EDITOR,DOCUMENT_VIEWER,NOTES",
            defaultHandlersRaw = prefs[Keys.DEFAULT_HANDLERS] ?: "",
            androidAppsAsPopup = prefs[Keys.ANDROID_APPS_AS_POPUP] ?: true,
            reopenWindowsAtStart = prefs[Keys.REOPEN_WINDOWS_AT_START] ?: false,
            taskbarPinsCsv = prefs[Keys.TASKBAR_PINS],
            desktopIconPositionsRaw = prefs[Keys.DESKTOP_ICON_POSITIONS] ?: "",
            shellStyle = prefs[Keys.SHELL_STYLE] ?: "folddesk",
            hiddenDesktopsCsv = prefs[Keys.HIDDEN_DESKTOPS] ?: "",
            desktopOrderCsv = prefs[Keys.DESKTOP_ORDER] ?: "",
            weatherCity = prefs[Keys.WEATHER_CITY] ?: ""
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setWallpaperPreset(preset: String) {
        context.dataStore.edit {
            it[Keys.WALLPAPER_PRESET] = preset
            it.remove(Keys.CUSTOM_WALLPAPER_URI)
        }
    }

    suspend fun setCustomWallpaperUri(uri: String?) {
        context.dataStore.edit {
            if (uri == null) it.remove(Keys.CUSTOM_WALLPAPER_URI)
            else it[Keys.CUSTOM_WALLPAPER_URI] = uri
        }
    }

    suspend fun setImmersiveMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.IMMERSIVE_MODE] = enabled }
    }

    suspend fun setActiveWorkspaceId(id: String) {
        context.dataStore.edit { it[Keys.ACTIVE_WORKSPACE_ID] = id }
    }

    suspend fun setSafTreeUri(uri: String?) {
        context.dataStore.edit {
            if (uri == null) it.remove(Keys.SAF_TREE_URI)
            else it[Keys.SAF_TREE_URI] = uri
        }
    }

    suspend fun setShowDesktopIcons(show: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_DESKTOP_ICONS] = show }
    }

    suspend fun setAutoHideShortcuts(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_HIDE_SHORTCUTS] = enabled }
    }

    suspend fun setCompactShortcuts(compact: Boolean) {
        context.dataStore.edit { it[Keys.COMPACT_SHORTCUTS] = compact }
    }

    suspend fun setShortcutIconSize(sizeDp: Int) {
        context.dataStore.edit { it[Keys.SHORTCUT_ICON_SIZE] = sizeDp.coerceIn(20, 40) }
    }

    suspend fun setInputUiMode(mode: InputUiMode) {
        context.dataStore.edit { it[Keys.INPUT_UI_MODE] = mode.name }
    }

    suspend fun setUiScale(scale: Float) {
        context.dataStore.edit { it[Keys.UI_SCALE] = scale.coerceIn(0.85f, 1.35f) }
    }

    suspend fun setAutoHideTaskbar(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_HIDE_TASKBAR] = enabled }
    }

    suspend fun setPinnedTaskbarAppsCsv(csv: String) {
        context.dataStore.edit { it[Keys.PINNED_TASKBAR_APPS] = csv }
    }

    suspend fun setFavoriteAppsCsv(csv: String) {
        context.dataStore.edit { it[Keys.FAVORITE_APPS] = csv }
    }

    suspend fun setDefaultHandlersRaw(raw: String) {
        context.dataStore.edit { it[Keys.DEFAULT_HANDLERS] = raw }
    }

    suspend fun setReopenWindowsAtStart(enabled: Boolean) {
        context.dataStore.edit { it[Keys.REOPEN_WINDOWS_AT_START] = enabled }
    }

    suspend fun setAndroidAppsAsPopup(enabled: Boolean) {
        context.dataStore.edit { it[Keys.ANDROID_APPS_AS_POPUP] = enabled }
    }

    suspend fun setTaskbarPinsCsv(csv: String) {
        context.dataStore.edit { it[Keys.TASKBAR_PINS] = csv }
    }

    suspend fun setDesktopIconPositionsRaw(raw: String) {
        context.dataStore.edit { it[Keys.DESKTOP_ICON_POSITIONS] = raw }
    }

    suspend fun setShellStyle(style: String) {
        context.dataStore.edit { it[Keys.SHELL_STYLE] = style }
    }

    suspend fun setHiddenDesktopsCsv(csv: String) {
        context.dataStore.edit { it[Keys.HIDDEN_DESKTOPS] = csv }
    }

    suspend fun setWeatherCity(city: String) {
        context.dataStore.edit { it[Keys.WEATHER_CITY] = city.trim() }
    }

    suspend fun setDesktopOrderCsv(csv: String) {
        context.dataStore.edit { it[Keys.DESKTOP_ORDER] = csv }
    }
}
