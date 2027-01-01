package com.lanyan.chat.ui.screens

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchTest {

    @Test
    fun `blank query matches everything`() {
        assertTrue(matchesSettingsQuery("", "模型服务", "1 个模型", "API"))
        assertTrue(matchesSettingsQuery("   ", "模型服务", "1 个模型", "API"))
    }

    @Test
    fun `matches title summary and keywords case insensitively`() {
        assertTrue(matchesSettingsQuery("模型", "模型服务", "API 配置", ""))
        assertTrue(matchesSettingsQuery("api", "模型服务", "当前配置", "API 地址 密钥"))
        assertTrue(matchesSettingsQuery("密钥", "模型服务", "1 个模型", "API 地址 密钥"))
        assertTrue(matchesSettingsQuery("DEEPSEEK", "聊天记录与导入", "ZIP 备份", "DeepSeek 分享链接"))
    }

    @Test
    fun `multiple tokens must all match`() {
        assertTrue(matchesSettingsQuery("deepseek 导入", "聊天记录与导入", "备份", "DeepSeek 分享链接"))
        assertFalse(matchesSettingsQuery("deepseek 颜色", "聊天记录与导入", "备份", "DeepSeek 分享链接"))
        assertFalse(matchesSettingsQuery("温度", "外观", "深色模式", "配色来源"))
    }
}
