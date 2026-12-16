package com.dokaai.camera.model

enum class MoveDirection(val label: String) {
    NONE(""),
    LEFT("向左移"),
    RIGHT("向右移"),
    UP("镜头抬高"),
    DOWN("镜头压低"),
    LOWER_CAMERA("蹲低仰拍显腿长"),
    STEP_BACK("往后退一步"),
    STEP_CLOSER("靠近一点"),
    HOLD("完美！稳住别动");

    companion object {
        fun fromString(value: String?): MoveDirection {
            return when (value?.lowercase()?.trim()) {
                "left" -> LEFT
                "right" -> RIGHT
                "up" -> UP
                "down" -> DOWN
                "lower_camera", "lower", "crouch" -> LOWER_CAMERA
                "step_back", "back" -> STEP_BACK
                "step_closer", "closer" -> STEP_CLOSER
                "hold", "perfect", "shoot" -> HOLD
                else -> NONE
            }
        }
    }
}

data class GuidanceResult(
    val score: Float,
    val readyToShoot: Boolean,
    val tip: String,
    val poseTip: String = "",
    val moveDirection: MoveDirection = MoveDirection.NONE,
    val recommendedFilm: FilmPreset = FilmPreset.FUJI_CLEAR,
    val exposureDelta: Float = 0f,
    val warmthDelta: Float = 0f,
    val errorMessage: String? = null
)
