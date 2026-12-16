package com.dokaai.camera.model

enum class FilmPreset(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val exposure: Float,    // -0.3 .. +0.3
    val contrast: Float,    // 0.8 .. 1.35
    val saturation: Float,  // 0.7 .. 1.3
    val warmth: Float,      // -0.3 .. +0.3 (negative = cool, positive = warm)
    val tint: Float,        // -0.2 .. +0.2 (negative = green, positive = magenta)
    val fade: Float,        // 0.0 .. 0.25 (lifted blacks for film look)
    val vignette: Float,    // 0.0 .. 0.5
    val grain: Float        // 0.0 .. 0.35
) {
    AUTO(
        id = "auto",
        displayName = "AI 智选",
        subtitle = "根据光线自动匹配",
        exposure = 0.02f,
        contrast = 1.04f,
        saturation = 1.04f,
        warmth = 0.04f,
        tint = 0.01f,
        fade = 0.04f,
        vignette = 0.12f,
        grain = 0.08f
    ),
    FUJI_CLEAR(
        id = "fuji_clear",
        displayName = "富士清透",
        subtitle = "日系空气感",
        exposure = 0.06f,
        contrast = 0.96f,
        saturation = 1.05f,
        warmth = -0.05f,
        tint = -0.03f,
        fade = 0.08f,
        vignette = 0.08f,
        grain = 0.07f
    ),
    KODAK_WARM(
        id = "kodak_warm",
        displayName = "柯达暖金",
        subtitle = "阳光复古胶片",
        exposure = 0.03f,
        contrast = 1.08f,
        saturation = 1.12f,
        warmth = 0.14f,
        tint = 0.02f,
        fade = 0.06f,
        vignette = 0.20f,
        grain = 0.14f
    ),
    SOFT_PORTRAIT(
        id = "soft_portrait",
        displayName = "柔光奶杏",
        subtitle = "人像奶油肌",
        exposure = 0.07f,
        contrast = 0.92f,
        saturation = 0.96f,
        warmth = 0.07f,
        tint = 0.05f,
        fade = 0.10f,
        vignette = 0.10f,
        grain = 0.05f
    ),
    HK_RETRO(
        id = "hk_retro",
        displayName = "港风胶片",
        subtitle = "电影氛围感",
        exposure = -0.03f,
        contrast = 1.14f,
        saturation = 1.06f,
        warmth = 0.06f,
        tint = -0.07f,
        fade = 0.09f,
        vignette = 0.30f,
        grain = 0.20f
    ),
    COOL_CINEMA(
        id = "cool_cinema",
        displayName = "清冷质感",
        subtitle = "高级杂志调",
        exposure = 0.0f,
        contrast = 1.10f,
        saturation = 0.88f,
        warmth = -0.10f,
        tint = 0.01f,
        fade = 0.05f,
        vignette = 0.18f,
        grain = 0.10f
    ),
    ORIGINAL(
        id = "original",
        displayName = "原片色彩",
        subtitle = "不加胶片调色",
        exposure = 0f,
        contrast = 1f,
        saturation = 1f,
        warmth = 0f,
        tint = 0f,
        fade = 0f,
        vignette = 0f,
        grain = 0f
    );

    companion object {
        fun fromId(id: String?): FilmPreset {
            return entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: FUJI_CLEAR
        }

        val selectableForPreview: List<FilmPreset>
            get() = listOf(FUJI_CLEAR, SOFT_PORTRAIT, KODAK_WARM, HK_RETRO, COOL_CINEMA, ORIGINAL)
    }
}
