package com.dokaai.camera.ai

import android.graphics.Bitmap
import android.util.Base64
import com.dokaai.camera.camera.NormalizedFaceBox
import com.dokaai.camera.model.AppSettings
import com.dokaai.camera.model.FilmPreset
import com.dokaai.camera.model.GuidanceResult
import com.dokaai.camera.model.MoveDirection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

class DeepSeekClient {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(12, TimeUnit.SECONDS)
        .build()

    private val systemPrompt = """
        你是一位专业、客观、克制的手机人像摄影师，实时观察取景画面并结合手机传感器数据，给出精准可执行的构图建议。

        【核心原则 — 严格遵守】
        1. 尊重传感器真实俯仰角：
           - 如果传感器显示当前已经是“平拍”或“仰拍”（俯仰角 >= -3°），**严禁**再让用户压低机位或蹲低！过度仰拍反而会拍出双下巴/鼻孔。
           - 只有当明显是“全身站姿”且俯仰角明显俯拍（< -8°）时，才建议适当放低机位。
        2. 先判断景别与横竖屏，再给对应建议：
           - 横屏拍摄：更适合环境人像与电影感构图，可将人物放在左右三分线处，给视线方向留出空间。
           - 近景/半身/坐姿：重点看脸部光线、头顶留白（约 15%~25% 最佳，不要太满也不要太顶）、人物在画面水平位置（居中或三分线）、背景有无电线杆/杂物穿头、以及表情自然度。
           - 全身站姿：重点看脚底贴近画面下方（留白 5%~12%）、头顶呼吸感、水平不歪。
        3. 禁止机械复读：参考传入的“上一条建议”，如果用户已经改善，直接肯定并转向下一个真正需要微调的点，或直接提示可以拍了。
        4. 果断出片：不要吹毛求疵！只要构图平衡、主体清晰、光线和表情自然，综合打分 >= 8.0 且 ready_to_shoot 设为 true，告诉用户“稳住别动”。

        请严格只输出一个 JSON 对象，不要包含多余解释，字段如下：
        {
          "score": 0.0到10.0的浮点数,
          "ready_to_shoot": 布尔值（构图、光线、状态合适且评分>=8.0时为true）,
          "move_direction": 枚举值之一 ["none","left","right","up","down","lower_camera","step_back","step_closer","hold"],
          "tip": "给拍摄者的简短具体建议，14字以内，基于画面真实问题（不要套话）",
          "pose_tip": "给被拍对象的简短自然建议，12字以内；如果姿态已经自然可留空字符串",
          "film_preset": 推荐胶片风格，枚举值之一 ["fuji_clear","kodak_warm","soft_portrait","hk_retro","cool_cinema"],
          "exposure_delta": -0.15到0.15的浮点数,
          "warmth_delta": -0.10到0.10的浮点数
        }
    """.trimIndent()

    suspend fun testConnection(settings: AppSettings): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        if (settings.apiKey.isBlank()) {
            return@withContext false to "请先填写 API Key"
        }
        try {
            val modelId = settings.modelName.ifBlank { "deepseek-flash" }
            val messages = JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "user")
                    put("content", "回复OK")
                })
            }
            val payload = JSONObject().apply {
                put("model", modelId)
                put("messages", messages)
                put("max_tokens", 16)
                if (modelId.contains("deepseek", ignoreCase = true)) {
                    put("thinking", JSONObject().put("type", "disabled"))
                    put("reasoning_effort", "none")
                }
            }
            val url = "${settings.baseUrl.trimEnd('/')}/chat/completions"
            val request = Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bearer ${settings.apiKey.trim()}")
                .addHeader("Content-Type", "application/json")
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            httpClient.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                if (response.isSuccessful) {
                    true to "连接成功（$modelId 已就绪）"
                } else {
                    false to parseApiError(bodyStr, response.code)
                }
            }
        } catch (e: Exception) {
            false to "连接失败：${e.localizedMessage?.take(36) ?: "请检查网络"}"
        }
    }

    suspend fun analyzeFrame(
        frameBitmap: Bitmap,
        settings: AppSettings,
        rollDegrees: Float,
        pitchDegrees: Float,
        isLandscape: Boolean,
        faces: List<NormalizedFaceBox>,
        previousTip: String
    ): GuidanceResult = withContext(Dispatchers.IO) {
        if (settings.apiKey.isBlank()) {
            return@withContext GuidanceResult(
                score = 0f,
                readyToShoot = false,
                tip = "请先点击右上角设置 DeepSeek API Key",
                errorMessage = "API Key 未配置"
            )
        }

        try {
            val scaled = scaleBitmap(frameBitmap, 640)
            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 78, baos)
            if (scaled !== frameBitmap) {
                scaled.recycle()
            }
            val base64Image = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)

            val pitchLabel = when {
                pitchDegrees >= 4f -> "仰拍(${"%.1f".format(pitchDegrees)}°，机位已足够低，不要再让压低)"
                pitchDegrees <= -8f -> "俯拍(${"%.1f".format(pitchDegrees)}°)"
                else -> "平拍(${"%.1f".format(pitchDegrees)}°，角度自然，不要再让压低)"
            }

            val faceSummary = if (faces.isEmpty()) {
                "端侧未检测到清晰正脸"
            } else {
                val main = faces.maxBy { (it.right - it.left) * (it.bottom - it.top) }
                val cx = ((main.left + main.right) * 50f).toInt()
                val topPct = (main.top * 100f).toInt()
                val faceH = ((main.bottom - main.top) * 100f).toInt()
                val shotType = when {
                    faceH >= 22 -> "近景/特写"
                    faceH >= 12 -> "半身像"
                    else -> "中景/全身像"
                }
                "人脸数=${faces.size}，主脸水平位置=${cx}%（50%为居中），头顶留白约=${topPct}%，人脸高度占比=${faceH}%（判断为${shotType}）"
            }

            val orientLabel = if (isLandscape) "横屏拍摄" else "竖屏拍摄"
            val prevCtx = if (previousTip.isNotBlank()) "；上一条建议：「$previousTip」" else ""
            val userContext = "传感器实测：${orientLabel}，水平倾斜=${"%.1f".format(rollDegrees)}°，俯仰状态=$pitchLabel；$faceSummary$prevCtx。请客观分析画面并输出 JSON。"

            val contentArray = JSONArray().apply {
                put(JSONObject().apply {
                    put("type", "text")
                    put("text", userContext)
                })
                put(JSONObject().apply {
                    put("type", "image_url")
                    put("image_url", JSONObject().apply {
                        put("url", "data:image/jpeg;base64,$base64Image")
                        put("detail", "auto")
                    })
                })
            }

            val messages = JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "system")
                    put("content", systemPrompt)
                })
                put(JSONObject().apply {
                    put("role", "user")
                    put("content", contentArray)
                })
            }

            val modelId = settings.modelName.ifBlank { "deepseek-flash" }
            val payload = JSONObject().apply {
                put("model", modelId)
                put("messages", messages)
                put("temperature", 0.3)
                put("max_tokens", 512)
                put("response_format", JSONObject().put("type", "json_object"))
                if (modelId.contains("deepseek", ignoreCase = true)) {
                    put("thinking", JSONObject().put("type", "disabled"))
                    put("reasoning_effort", "none")
                }
            }

            val url = "${settings.baseUrl.trimEnd('/')}/chat/completions"
            val request = Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bearer ${settings.apiKey}")
                .addHeader("Content-Type", "application/json")
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            httpClient.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val shortErr = parseApiError(bodyStr, response.code)
                    return@withContext GuidanceResult(
                        score = 0f,
                        readyToShoot = false,
                        tip = shortErr,
                        errorMessage = shortErr
                    )
                }

                val root = JSONObject(bodyStr)
                val messageObj = root
                    .getJSONArray("choices")
                    .getJSONObject(0)
                    .getJSONObject("message")
                val content = messageObj.optString("content", "").trim()
                val rawText = content.ifBlank {
                    messageObj.optString("reasoning_content", "").trim()
                }
                if (rawText.isBlank()) {
                    return@withContext GuidanceResult(
                        score = 0f,
                        readyToShoot = false,
                        tip = "AI 返回内容为空，请重试",
                        errorMessage = "Empty content"
                    )
                }

                parseGuidanceJson(rawText, settings.autoShootMinScore)
            }
        } catch (e: Exception) {
            GuidanceResult(
                score = 0f,
                readyToShoot = false,
                tip = "AI 连接波动：${e.localizedMessage?.take(28) ?: "请检查网络"}",
                errorMessage = e.localizedMessage
            )
        }
    }

    private fun parseGuidanceJson(rawContent: String, minScore: Float): GuidanceResult {
        val cleaned = rawContent
            .trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()

        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        val jsonStr = if (start >= 0 && end > start) cleaned.substring(start, end + 1) else cleaned
        val obj = JSONObject(jsonStr)

        val score = obj.optDouble("score", 6.5).toFloat().coerceIn(0f, 10f)
        val readyFlag = obj.optBoolean("ready_to_shoot", false)
        val direction = MoveDirection.fromString(obj.optString("move_direction", "none"))
        val tip = obj.optString("tip", "构图不错，微调后即可拍摄").trim()
        val poseTip = obj.optString("pose_tip", "").trim()
        val film = FilmPreset.fromId(obj.optString("film_preset", "fuji_clear"))
        val expDelta = obj.optDouble("exposure_delta", 0.0).toFloat().coerceIn(-0.18f, 0.18f)
        val warmthDelta = obj.optDouble("warmth_delta", 0.0).toFloat().coerceIn(-0.12f, 0.12f)

        return GuidanceResult(
            score = score,
            readyToShoot = readyFlag && score >= minScore,
            tip = tip.ifBlank { direction.label.ifBlank { "继续构图中..." } },
            poseTip = poseTip,
            moveDirection = direction,
            recommendedFilm = film,
            exposureDelta = expDelta,
            warmthDelta = warmthDelta
        )
    }

    private fun parseApiError(body: String, code: Int): String {
        return try {
            val msg = JSONObject(body).optJSONObject("error")?.optString("message").orEmpty()
            when {
                code == 401 -> "API Key 无效，请在设置中检查"
                code == 402 -> "DeepSeek 余额不足"
                code == 429 -> "请求过快，请调大分析间隔"
                msg.isNotBlank() -> "API($code): ${msg.take(36)}"
                else -> "API 请求失败 ($code)"
            }
        } catch (_: Exception) {
            "API 请求失败 ($code)"
        }
    }

    private fun scaleBitmap(src: Bitmap, maxDim: Int): Bitmap {
        val w = src.width
        val h = src.height
        val longest = maxOf(w, h)
        if (longest <= maxDim) return src
        val ratio = maxDim.toFloat() / longest.toFloat()
        val nw = (w * ratio).toInt().coerceAtLeast(1)
        val nh = (h * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, nw, nh, true)
    }
}
