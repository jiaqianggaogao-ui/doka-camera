package com.dokaai.camera.ai

import android.graphics.Bitmap
import android.util.Base64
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
        你是一位顶级的手机人像摄影师（类似 Doka 相机内置 AI 摄影师），专门帮助用户给对象（伴侣）拍出自然、显高、显气质的大片。
        请根据传入的实时取景画面，快速给出简短、直接、可立刻执行的拍照指导，并判断当前是否适合立刻自动按下快门。

        评判重点（拍对象防踩坑）：
        1. 机位与比例：避免俯拍显矮；拍全身/半身时脚底贴近画面下方（底部留白约5%~12%），头顶留出呼吸感但不要过多。
        2. 裁切与构图：避免在头顶、手腕、膝盖、脚踝处尴尬裁切；人物在三分线或居中更稳妥。
        3. 光线与背景：提醒是否严重逆光黑脸、头顶是否“长出”杂物（电线杆/树枝）。
        4. 人物状态：画面中有人像且自然清晰时才可高分；若画面中还没有人，温和提示让对象入镜。

        请严格只输出一个 JSON 对象，不要包含多余解释，字段如下：
        {
          "score": 0.0到10.0的浮点数,
          "ready_to_shoot": 布尔值（构图、光线、状态都好且评分>=8.0时为true）,
          "move_direction": 枚举值之一 ["none","left","right","up","down","lower_camera","step_back","step_closer","hold"],
          "tip": "给拍摄者的简短口语建议，14字以内，例如：手机压低一点更显腿长",
          "pose_tip": "给被拍对象的简短姿势建议，12字以内，可选，例如：微微侧身自然笑一下",
          "film_preset": 推荐胶片风格，枚举值之一 ["fuji_clear","kodak_warm","soft_portrait","hk_retro","cool_cinema"],
          "exposure_delta": -0.15到0.15的浮点数（画面偏暗给正值，过曝给负值）,
          "warmth_delta": -0.10到0.10的浮点数
        }
    """.trimIndent()

    suspend fun analyzeFrame(
        frameBitmap: Bitmap,
        settings: AppSettings,
        rollDegrees: Float,
        faceCount: Int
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
            val scaled = scaleBitmap(frameBitmap, 512)
            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 72, baos)
            if (scaled !== frameBitmap) {
                scaled.recycle()
            }
            val base64Image = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)

            val userContext = "当前手机水平倾斜角约 ${"%.1f".format(rollDegrees)}°，端侧检测到人脸数：$faceCount。请分析当前取景并输出 JSON。"

            val contentArray = JSONArray().apply {
                put(JSONObject().apply {
                    put("type", "text")
                    put("text", userContext)
                })
                put(JSONObject().apply {
                    put("type", "image_url")
                    put("image_url", JSONObject().apply {
                        put("url", "data:image/jpeg;base64,$base64Image")
                        put("detail", "low")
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
                put("temperature", 0.25)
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
