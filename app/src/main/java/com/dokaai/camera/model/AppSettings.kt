package com.dokaai.camera.model

import android.content.Context

data class AppSettings(
    val apiKey: String = "",
    val baseUrl: String = "https://api.deepseek.com/v1",
    val modelName: String = "deepseek-flash",
    val aiGuideEnabled: Boolean = true,
    val autoShootEnabled: Boolean = true,
    val autoShootMinScore: Float = 8.0f,
    val analyzeIntervalMs: Long = 2200L,
    val voiceEnabled: Boolean = true,
    val beautyStrength: Float = 0.55f,
    val whiteningStrength: Float = 0.30f,
    val selectedFilm: FilmPreset = FilmPreset.AUTO,
    val saveOriginal: Boolean = true,
    val showGrid: Boolean = true
)

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("doka_ai_settings", Context.MODE_PRIVATE)

    fun load(): AppSettings {
        return AppSettings(
            apiKey = prefs.getString("api_key", "") ?: "",
            baseUrl = prefs.getString("base_url", "https://api.deepseek.com/v1")
                ?: "https://api.deepseek.com/v1",
            modelName = prefs.getString("model_name", "deepseek-flash") ?: "deepseek-flash",
            aiGuideEnabled = prefs.getBoolean("ai_guide_enabled", true),
            autoShootEnabled = prefs.getBoolean("auto_shoot_enabled", true),
            autoShootMinScore = prefs.getFloat("auto_shoot_min_score", 8.0f),
            analyzeIntervalMs = prefs.getLong("analyze_interval_ms", 2200L),
            voiceEnabled = prefs.getBoolean("voice_enabled", true),
            beautyStrength = prefs.getFloat("beauty_strength", 0.55f),
            whiteningStrength = prefs.getFloat("whitening_strength", 0.30f),
            selectedFilm = FilmPreset.entries.firstOrNull {
                it.id == prefs.getString("selected_film", FilmPreset.AUTO.id)
            } ?: FilmPreset.AUTO,
            saveOriginal = prefs.getBoolean("save_original", true),
            showGrid = prefs.getBoolean("show_grid", true)
        )
    }

    fun save(settings: AppSettings) {
        prefs.edit()
            .putString("api_key", settings.apiKey.trim())
            .putString("base_url", settings.baseUrl.trim().trimEnd('/'))
            .putString("model_name", settings.modelName.trim().ifBlank { "deepseek-flash" })
            .putBoolean("ai_guide_enabled", settings.aiGuideEnabled)
            .putBoolean("auto_shoot_enabled", settings.autoShootEnabled)
            .putFloat("auto_shoot_min_score", settings.autoShootMinScore)
            .putLong("analyze_interval_ms", settings.analyzeIntervalMs)
            .putBoolean("voice_enabled", settings.voiceEnabled)
            .putFloat("beauty_strength", settings.beautyStrength)
            .putFloat("whitening_strength", settings.whiteningStrength)
            .putString("selected_film", settings.selectedFilm.id)
            .putBoolean("save_original", settings.saveOriginal)
            .putBoolean("show_grid", settings.showGrid)
            .apply()
    }
}
