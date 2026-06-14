package com.philip.tasky.ui.theme

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object ThemeManager {
    private const val PREFS_NAME = "tasky_theme_prefs"
    private const val KEY_THEME = "current_theme"

    private lateinit var prefs: SharedPreferences
    
    private val _themeState = MutableStateFlow("dark") // Default to dark theme
    val themeState: StateFlow<String> = _themeState.asStateFlow()

    fun init(context: Context) {
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        _themeState.value = prefs.getString(KEY_THEME, "dark") ?: "dark"
    }

    fun setTheme(theme: String) {
        _themeState.value = theme
        prefs.edit().putString(KEY_THEME, theme).apply()
    }
}
