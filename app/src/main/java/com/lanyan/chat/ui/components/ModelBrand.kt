package com.lanyan.chat.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lanyan.chat.R

/**
 * 主流大模型品牌。只根据模型名做一次宽松的字符串检测，认不出来时用 GENERIC。
 * 所有图标都是 24dp 的单色矢量图，放到品牌色圆角徽章上显示，浅色/深色主题都清楚。
 */
enum class ModelBrand(
    val displayName: String,
    val color: Color,
    val gradientEnd: Color? = null,
    @DrawableRes val iconRes: Int? = null,
) {
    DEEPSEEK("DeepSeek", Color(0xFF4D6BFE), Color(0xFF6F8EFF), R.drawable.ic_model_deepseek),
    OPENAI("OpenAI", Color(0xFF10A37F), null, R.drawable.ic_model_openai),
    ANTHROPIC("Claude", Color(0xFFD97757), null, R.drawable.ic_model_claude),
    GEMINI("Gemini", Color(0xFF4285F4), Color(0xFF9B72CB), R.drawable.ic_model_gemini),
    QWEN("Qwen", Color(0xFF615CED), Color(0xFF8A6BFF), R.drawable.ic_model_qwen),
    ZHIPU("智谱 GLM", Color(0xFF3062FF), null, R.drawable.ic_model_zhipu),
    DOUBAO("豆包", Color(0xFF2F7BFF), Color(0xFF1FC8FF), R.drawable.ic_model_doubao),
    KIMI("Kimi", Color(0xFF3B5BDB), null, R.drawable.ic_model_kimi),
    WENXIN("文心", Color(0xFF2932E1), null, R.drawable.ic_model_wenxin),
    HUNYUAN("混元", Color(0xFF0052D9), null, R.drawable.ic_model_hunyuan),
    GROK("Grok", Color(0xFF374151), null, R.drawable.ic_model_grok),
    MISTRAL("Mistral", Color(0xFFF47D20), null, R.drawable.ic_model_mistral),
    LLAMA("Llama", Color(0xFF0081FB), null, R.drawable.ic_model_meta),
    OLLAMA("Ollama", Color(0xFF4B5563), null, R.drawable.ic_model_ollama),
    GENERIC("AI 模型", Color(0xFF6B7280), null, null);

    companion object {
        fun detect(modelName: String?): ModelBrand {
            val name = modelName.orEmpty().trim().lowercase()
            if (name.isEmpty()) return GENERIC
            return when {
                "deepseek" in name -> DEEPSEEK
                "claude" in name || "anthropic" in name || "sonnet" in name ||
                    "opus" in name || "haiku" in name -> ANTHROPIC
                "gemini" in name || "gemma" in name -> GEMINI
                "qwen" in name || "qwq" in name || "tongyi" in name || "通义" in name -> QWEN
                "glm" in name || "zhipu" in name || "智谱" in name -> ZHIPU
                "doubao" in name || "豆包" in name -> DOUBAO
                "kimi" in name || "moonshot" in name -> KIMI
                "ernie" in name || "wenxin" in name || "文心" in name -> WENXIN
                "hunyuan" in name || "混元" in name -> HUNYUAN
                "grok" in name -> GROK
                "mistral" in name || "mixtral" in name || "codestral" in name -> MISTRAL
                name == "ollama" || name == "local" || name == "本地" || name == "ollama/local" -> OLLAMA
                "llama" in name || name.contains("meta-") || name == "meta" -> LLAMA
                "gpt" in name || "openai" in name || "chatgpt" in name || "codex" in name ||
                    name.startsWith("o1") || name.startsWith("o3") || name.startsWith("o4") -> OPENAI
                else -> GENERIC
            }
        }
    }
}

/** 品牌徽章：品牌色渐变圆角方块 + 白色图标。size 变小时图标按比例缩小。 */
@Composable
fun ModelBrandBadge(
    brand: ModelBrand,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
    contentDescription: String? = null,
) {
    val shape = RoundedCornerShape(percent = 30)
    val background = brand.gradientEnd?.let { end ->
        Brush.linearGradient(listOf(brand.color, end))
    } ?: SolidColor(brand.color)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(background, shape),
        contentAlignment = Alignment.Center,
    ) {
        val iconRes = brand.iconRes
        if (iconRes != null) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = contentDescription,
                tint = Color.White,
                modifier = Modifier.size(size * 0.62f),
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = contentDescription,
                tint = Color.White,
                modifier = Modifier.size(size * 0.56f),
            )
        }
    }
}
