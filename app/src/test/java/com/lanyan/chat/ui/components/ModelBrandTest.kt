package com.lanyan.chat.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class ModelBrandTest {
    @Test
    fun `detects mainstream model names`() {
        assertEquals(ModelBrand.DEEPSEEK, ModelBrand.detect("deepseek-chat"))
        assertEquals(ModelBrand.DEEPSEEK, ModelBrand.detect("DeepSeek-V3"))
        assertEquals(ModelBrand.DEEPSEEK, ModelBrand.detect("deepseek-reasoner"))
        assertEquals(ModelBrand.OPENAI, ModelBrand.detect("gpt-4o-mini"))
        assertEquals(ModelBrand.OPENAI, ModelBrand.detect("o3-mini"))
        assertEquals(ModelBrand.OPENAI, ModelBrand.detect("openai/gpt-5"))
        assertEquals(ModelBrand.ANTHROPIC, ModelBrand.detect("claude-sonnet-4-5"))
        assertEquals(ModelBrand.GEMINI, ModelBrand.detect("gemini-2.5-pro"))
        assertEquals(ModelBrand.QWEN, ModelBrand.detect("qwen-max"))
        assertEquals(ModelBrand.QWEN, ModelBrand.detect("qwq-32b"))
        assertEquals(ModelBrand.ZHIPU, ModelBrand.detect("glm-4.5"))
        assertEquals(ModelBrand.DOUBAO, ModelBrand.detect("doubao-seed-1.6"))
        assertEquals(ModelBrand.KIMI, ModelBrand.detect("kimi-k2"))
        assertEquals(ModelBrand.WENXIN, ModelBrand.detect("ernie-4.0"))
        assertEquals(ModelBrand.HUNYUAN, ModelBrand.detect("hunyuan-turbos"))
        assertEquals(ModelBrand.GROK, ModelBrand.detect("grok-4"))
        assertEquals(ModelBrand.MINIMAX, ModelBrand.detect("MiniMax-M3.1-Flash"))
        assertEquals(ModelBrand.MINIMAX, ModelBrand.detect("abab6.5s-chat"))
        assertEquals(ModelBrand.MISTRAL, ModelBrand.detect("mistral-large"))
        assertEquals(ModelBrand.LLAMA, ModelBrand.detect("llama-3.1-70b"))
        assertEquals(ModelBrand.OLLAMA, ModelBrand.detect("ollama"))
    }

    @Test
    fun `unknown or blank names fall back to generic badge`() {
        assertEquals(ModelBrand.GENERIC, ModelBrand.detect(null))
        assertEquals(ModelBrand.GENERIC, ModelBrand.detect(""))
        assertEquals(ModelBrand.GENERIC, ModelBrand.detect("my-private-model"))
    }
}
