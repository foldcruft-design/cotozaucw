package com.koto.companion

import com.koto.companion.agent.TaskPlanParser
import com.koto.companion.agent.ToolRegistry
import com.koto.companion.data.ai.SseDeltaParser
import com.koto.companion.data.local.MemoryEntryEntity
import com.koto.companion.data.local.NoteEntity
import com.koto.companion.data.local.TaskEntity
import com.koto.companion.data.repository.SystemPromptComposer
import com.koto.companion.data.security.KeystoreVault
import com.koto.companion.domain.model.AiProviderType
import com.koto.companion.domain.model.ApiFormat
import com.koto.companion.domain.model.MascotPose
import com.koto.companion.domain.model.MascotState
import com.koto.companion.domain.model.ToolRiskLevel
import com.koto.companion.overlay.AnimationController
import com.koto.companion.overlay.MovementController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
            assertTrue(provider.shortCode.isNotBlank())
        }
    }

    @Test
    fun allEighteenMascotStatesExist() {
        assertEquals(18, MascotState.entries.size)
    }

    @Test
    fun toolRegistry_containsCoreAndDestructiveToolsWithSafetyLevels() {
        assertTrue(ToolRegistry.allTools.size >= 10)
        val deleteTool = ToolRegistry.find("delete_file")
        assertNotNull(deleteTool)
        assertEquals(ToolRiskLevel.CONFIRM_REQUIRED, deleteTool?.riskLevel)

        val noteTool = ToolRegistry.find("create_note")
        assertNotNull(noteTool)
        assertTrue(noteTool?.reversible == true)

        val sortTool = ToolRegistry.find("sort_files_by_type")
        assertNotNull(sortTool)
        assertEquals(ToolRiskLevel.CONFIRM_REQUIRED, sortTool?.riskLevel)
    }

    @Test
    fun taskPlanParser_extractsValidStepsAndDropsUnknownTools() {
        val raw = """
            ```json
            [
              {"tool":"create_note","title":"Записать идею","args":{"title":"Идея","content":"Прогулка"}},
              {"tool":"non_existent_tool","title":"Игнорируется","args":{}},
              {"tool":"delete_file","title":"Удалить старый файл","args":{"name":"old.txt"}}
            ]
            ```
        """.trimIndent()
        val steps = TaskPlanParser.parse(raw)
        assertEquals(2, steps.size)
        assertEquals("create_note", steps[0].toolName)
        assertFalse(steps[0].requiresConfirmation)
        assertTrue(steps[0].reversible)
        assertEquals("delete_file", steps[1].toolName)
        assertTrue(steps[1].requiresConfirmation)
    }

    @Test
    fun taskPlanParser_returnsEmptyForMalformedOrEmptyResponse() {
        assertTrue(TaskPlanParser.parse("[]").isEmpty())
        assertTrue(TaskPlanParser.parse("без плана").isEmpty())
    }

    @Test
    fun animationController_switchesPosesAndMaintainsUniformScaleBounds() {
        val controller = AnimationController()
        controller.setFacing(true)
        controller.setState(MascotState.WALK, durationSec = 2f)
        val walkFrame = controller.tick(dtSec = 0.25f, batterySaver = false)
        assertEquals(MascotPose.SIDE_LEFT, walkFrame.pose)
        assertTrue(walkFrame.uniformScale in 0.90f..1.10f)

        controller.setState(MascotState.SLEEP)
        val sleepFrame = controller.tick(dtSec = 0.1f, batterySaver = false)
        assertEquals(MascotPose.SIDE_RIGHT, sleepFrame.pose)
        assertTrue(sleepFrame.alphaMultiplier < 1f)

        controller.setState(MascotState.JOY, durationSec = 1f)
        val expiredFrame = controller.tick(dtSec = 1.5f, batterySaver = false)
        assertEquals(MascotState.IDLE_BREATHING, controller.currentState)
        assertTrue(expiredFrame.uniformScale in 0.90f..1.10f)
    }

    @Test
    fun movementController_nudgesToNearestScreenEdgeAndWakesOnInteraction() {
        val anim = AnimationController()
        val movement = MovementController(anim)
        movement.setPosition(x = 80, y = 400)
        val (leftEdgeX, leftEdgeY) = movement.nudgeToNearestEdge(screenW = 1080, mascotSize = 220)
        assertEquals(16, leftEdgeX)
        assertEquals(400, leftEdgeY)

        movement.setPosition(x = 760, y = 400)
        val (rightEdgeX, _) = movement.nudgeToNearestEdge(screenW = 1080, mascotSize = 220)
        assertEquals(1080 - 220 - 16, rightEdgeX)

        anim.setState(MascotState.SLEEP)
        movement.onUserInteracted()
        assertEquals(MascotState.WAKE, anim.currentState)
    }
}
