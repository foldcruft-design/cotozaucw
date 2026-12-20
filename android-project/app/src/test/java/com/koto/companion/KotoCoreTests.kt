package com.koto.companion

import com.koto.companion.data.ai.SseDeltaParser
import com.koto.companion.data.local.MemoryEntryEntity
import com.koto.companion.data.local.NoteEntity
import com.koto.companion.data.local.TaskEntity
import com.koto.companion.data.repository.SystemPromptComposer
import com.koto.companion.data.security.KeystoreVault
import com.koto.companion.domain.model.AiProviderType
import com.koto.companion.domain.model.ApiFormat
import com.koto.companion.domain.model.MascotState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KotoCoreTests {

    @Test
    fun parseOpenAiSseDelta_extractsText() {
        val sample = """{"choices":[{"delta":{"content":"Привет"}}]}"""
        val delta = SseDeltaParser.extractDelta(ApiFormat.OPENAI_COMPATIBLE, sample)
        assertEquals("Привет", delta)
    }

    @Test
    fun parseGeminiSseDelta_extractsPartsText() {
        val sample = """{"candidates":[{"content":{"parts":[{"text":"Koto "},{"text":"рядом"}]}}]}"""
        val delta = SseDeltaParser.extractDelta(ApiFormat.GOOGLE_GEMINI, sample)
        assertEquals("Koto рядом", delta)
    }

    @Test
    fun parseAnthropicSseDelta_ignoresNonDeltaEvents() {
        val ping = """{"type":"ping"}"""
        assertNull(SseDeltaParser.extractDelta(ApiFormat.ANTHROPIC_MESSAGES, ping))

        val deltaEvent = """{"type":"content_block_delta","delta":{"text":"Готово"}}"""
        assertEquals("Готово", SseDeltaParser.extractDelta(ApiFormat.ANTHROPIC_MESSAGES, deltaEvent))
    }

    @Test
    fun maskKey_hidesMiddleCharacters() {
        assertEquals("", KeystoreVault.maskKey(""))
        assertEquals("••••••••", KeystoreVault.maskKey("123456"))
        assertEquals("sk-a••••wxyz", KeystoreVault.maskKey("sk-abcdefg-wxyz"))
    }

    @Test
    fun systemPromptComposer_respectsEmptyConsentLists() {
        val prompt = SystemPromptComposer.compose(
            memory = emptyList(),
            notes = emptyList(),
            tasks = emptyList()
        )
        assertFalse(prompt.contains("Контекст памяти"))
        assertFalse(prompt.contains("Заметки пользователя"))
        assertFalse(prompt.contains("Активные задачи"))
    }

    @Test
    fun systemPromptComposer_includesConsentedEntries() {
        val prompt = SystemPromptComposer.compose(
            memory = listOf(MemoryEntryEntity(category = "PREFERENCE", key = "Язык", value = "Русский")),
            notes = listOf(NoteEntity(title = "Учёба", content = "Повторить алгоритмы")),
            tasks = listOf(TaskEntity(title = "Сдать отчёт"))
        )
        assertTrue(prompt.contains("Язык: Русский"))
        assertTrue(prompt.contains("Учёба: Повторить алгоритмы"))
        assertTrue(prompt.contains("Сдать отчёт"))
    }

    @Test
    fun allTenProvidersAreConfigured() {
        assertEquals(10, AiProviderType.entries.size)
        AiProviderType.entries.forEach { provider ->
            assertTrue(provider.defaultBaseUrl.startsWith("http"))
            assertTrue(provider.defaultModelHint.isNotBlank())
        }
    }

    @Test
    fun allEighteenMascotStatesExist() {
        assertEquals(18, MascotState.entries.size)
    }
}
