package com.hwface.editor.data

import android.content.Context
import com.hwface.editor.ui.theme.ThemeMode

/** Small app settings kept between sessions: theme mode and Snap to grid. */
class SettingsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var themeMode: ThemeMode
        get() = try {
            ThemeMode.valueOf(prefs.getString("theme", null) ?: ThemeMode.Dark.name)
        } catch (e: Exception) {
            ThemeMode.Dark
        }
        set(value) {
            prefs.edit().putString("theme", value.name).apply()
        }

    var snapGrid: Boolean
        get() = prefs.getBoolean("snapGrid", true)
        set(value) {
            prefs.edit().putBoolean("snapGrid", value).apply()
        }
}
