package com.dokaai.camera.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dokaai.camera.ai.DeepSeekClient
import com.dokaai.camera.model.AppSettings
import kotlinx.coroutines.launch

private val GoldAccent = Color(0xFFF5B841)
private val SheetBg = Color(0xFF16161A)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    settings: AppSettings,
    deepSeekClient: DeepSeekClient,
    onDismiss: () -> Unit,
    onSave: (AppSettings) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var draft by remember(settings) { mutableStateOf(settings) }
    var showKey by remember { mutableStateOf(false) }
    var isTestingApi by remember { mutableStateOf(false) }
    var testStatus by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SheetBg,
        contentColor = Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "DokaAI 相机设置",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )

            Text(
                text = "DeepSeek 视觉 API 配置",
                fontSize = 13.sp,
                color = GoldAccent,
                fontWeight = FontWeight.Medium
            )

            val fieldColors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = GoldAccent,
                unfocusedBorderColor = Color(0xFF3A3A44),
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                focusedLabelColor = GoldAccent,
                unfocusedLabelColor = Color(0xFF9E9EA8),
                cursorColor = GoldAccent
            )

            OutlinedTextField(
                value = draft.apiKey,
                onValueChange = {
                    draft = draft.copy(apiKey = it)
                    testStatus = null
                },
                label = { Text("DeepSeek API Key (sk-...)") },
                singleLine = true,
                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showKey = !showKey }) {
                        Icon(
                            imageVector = if (showKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = "显示或隐藏 Key",
                            tint = Color(0xFFB0B0BA)
                        )
                    }
                },
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = draft.modelName,
                onValueChange = {
                    draft = draft.copy(modelName = it)
                    testStatus = null
                },
                label = { Text("视觉模型名称 (默认 deepseek-flash)") },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = draft.baseUrl,
                onValueChange = {
                    draft = draft.copy(baseUrl = it)
                    testStatus = null
                },
                label = { Text("API Base URL") },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    enabled = !isTestingApi,
                    onClick = {
                        scope.launch {
                            isTestingApi = true
                            testStatus = null
                            testStatus = deepSeekClient.testConnection(draft)
                            isTestingApi = false
                        }
                    },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldAccent)
                ) {
                    if (isTestingApi) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = GoldAccent,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Text("测试 API 连接", fontSize = 13.sp)
                    }
                }

                testStatus?.let { (ok, msg) ->
                    Text(
                        text = if (ok) "✅ $msg" else "❌ $msg",
                        color = if (ok) Color(0xFF4ADE80) else Color(0xFFF87171),
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            HorizontalDivider(color = Color(0xFF2A2A32))

            Text(
                text = "AI 拍对象引导 & 自动快门",
                fontSize = 13.sp,
                color = GoldAccent,
                fontWeight = FontWeight.Medium
            )

            SettingSwitchRow(
                title = "开启 AI 实时指导",
                subtitle = "定时抽帧给 DeepSeek 分析构图、机位与姿势",
                checked = draft.aiGuideEnabled,
                onCheckedChange = { draft = draft.copy(aiGuideEnabled = it) }
            )

            SettingSwitchRow(
                title = "达标自动拍照",
                subtitle = "画面评分达标且手机稳住时自动按下快门",
                checked = draft.autoShootEnabled,
                onCheckedChange = { draft = draft.copy(autoShootEnabled = it) }
            )

            SettingSwitchRow(
                title = "语音播报建议",
                subtitle = "实时读出机位和摆姿建议，解放眼睛",
                checked = draft.voiceEnabled,
                onCheckedChange = { draft = draft.copy(voiceEnabled = it) }
            )

            SettingSliderRow(
                title = "AI 分析频率",
                valueLabel = "${"%.1f".format(draft.analyzeIntervalMs / 1000f)} 秒/次",
                value = draft.analyzeIntervalMs / 1000f,
                valueRange = 1.5f..5.0f,
                onValueChange = { draft = draft.copy(analyzeIntervalMs = (it * 1000L).toLong()) }
            )

            SettingSliderRow(
                title = "自动快门触发分数",
                valueLabel = "${"%.1f".format(draft.autoShootMinScore)} 分",
                value = draft.autoShootMinScore,
                valueRange = 7.0f..9.2f,
                onValueChange = { draft = draft.copy(autoShootMinScore = it) }
            )

            HorizontalDivider(color = Color(0xFF2A2A32))

            Text(
                text = "人像美颜 & 输出选项",
                fontSize = 13.sp,
                color = GoldAccent,
                fontWeight = FontWeight.Medium
            )

            SettingSliderRow(
                title = "自然磨皮强度",
                valueLabel = "${(draft.beautyStrength * 100).toInt()}%",
                value = draft.beautyStrength,
                valueRange = 0f..1f,
                onValueChange = { draft = draft.copy(beautyStrength = it) }
            )

            SettingSliderRow(
                title = "肤色提亮 / 气色",
                valueLabel = "${(draft.whiteningStrength * 100).toInt()}%",
                value = draft.whiteningStrength,
                valueRange = 0f..1f,
                onValueChange = { draft = draft.copy(whiteningStrength = it) }
            )

            SettingSwitchRow(
                title = "同时保存高清原图",
                subtitle = "相册 DCIM/DokaAI 同时保留原图与美化成片",
                checked = draft.saveOriginal,
                onCheckedChange = { draft = draft.copy(saveOriginal = it) }
            )

            SettingSwitchRow(
                title = "显示三分构图九宫格",
                subtitle = "辅助对齐人物与地平线",
                checked = draft.showGrid,
                onCheckedChange = { draft = draft.copy(showGrid = it) }
            )

            Spacer(modifier = Modifier.height(6.dp))

            Button(
                onClick = {
                    onSave(draft)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = GoldAccent,
                    contentColor = Color.Black
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text("保存设置", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(text = subtitle, color = Color(0xFF9A9AA6), fontSize = 12.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.Black,
                checkedTrackColor = GoldAccent
            )
        )
    }
}

@Composable
private fun SettingSliderRow(
    title: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = title, color = Color.White, fontSize = 14.sp)
            Text(text = valueLabel, color = GoldAccent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = GoldAccent,
                activeTrackColor = GoldAccent,
                inactiveTrackColor = Color(0xFF34343E)
            )
        )
    }
}
