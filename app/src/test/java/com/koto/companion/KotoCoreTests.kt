package com.koto.companion

import com.koto.companion.agent.TaskPlanParser
import com.koto.companion.agent.ToolRegistry
import com.koto.companion.data.ai.AiRequestPayloadBuilder
import com.koto.companion.data.ai.ConversationHistoryBuilder
import com.koto.companion.data.ai.HistoryMessage
import com.koto.companion.data.ai.HistoryValidationResult
import com.koto.companion.data.ai.MessageKind
import com.koto.companion.data.ai.SseDeltaParser
import com.koto.companion.data.local.MemoryEntryEntity
import com.koto.companion.data.local.NoteEntity
import com.koto.companion.data.local.TaskEntity
import com.koto.companion.data.repository.SystemPromptComposer
import com.koto.companion.data.security.KeystoreVault
import com.koto.companion.domain.model.AiProviderType
import com.koto.companion.domain.model.ApiFormat
import com.koto.companion.domain.model.ChatAttachment
import com.koto.companion.domain.model.GenerationParams
import com.koto.companion.domain.model.MascotPose
import com.koto.companion.domain.model.MascotState
import com.koto.companion.domain.model.PromptMessage
import com.koto.companion.domain.model.ToolRiskLevel
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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

    @Test
    fun historyBuilder_excludesEmptyErrorsSystemAndAgentReports_andNeverEndsWithModelTurn() {
        val uiHistory = listOf(
            HistoryMessage(id = 1, role = "assistant", content = "Привет!", timestamp = 100L, messageKind = MessageKind.SYSTEM_NOTICE),
            HistoryMessage(id = 2, role = "user", content = "Какая погода?", timestamp = 200L),
            HistoryMessage(id = 3, role = "assistant", content = "Я проверю.", timestamp = 300L),
            HistoryMessage(id = 4, role = "assistant", content = "HTTP 400 — ошибка", timestamp = 350L, messageKind = MessageKind.ERROR, isError = true),
            HistoryMessage(id = 5, role = "assistant", content = "Агент выполнил 2 шага", timestamp = 360L, messageKind = MessageKind.AGENT_REPORT),
            HistoryMessage(id = 6, role = "user", content = "Расскажи о планетах", timestamp = 400L),
            HistoryMessage(id = 7, role = "assistant", content = "", timestamp = 401L),
            HistoryMessage(id = 8, role = "assistant", content = "   ", timestamp = 402L)
        )

        val request = ConversationHistoryBuilder.buildRequestMessages(uiHistory)
        assertEquals(3, request.size)
        assertEquals("user", request[0].role)
        assertEquals("Какая погода?", request[0].text)
        assertEquals("assistant", request[1].role)
        assertEquals("Я проверю.", request[1].text)
        assertEquals("user", request[2].role)
        assertEquals("Расскажи о планетах", request[2].text)
    }

    @Test
    fun historyBuilder_trimsTrailingModelTurnsAndMergesConsecutiveSameRole() {
        val uiHistory = listOf(
            HistoryMessage(id = 1, role = "assistant", content = "Старый ответ", timestamp = 100L),
            HistoryMessage(id = 2, role = "user", content = "Привет", timestamp = 200L),
            HistoryMessage(id = 3, role = "user", content = "Как дела?", timestamp = 200L),
            HistoryMessage(id = 4, role = "assistant", content = "Хорошо!", timestamp = 300L),
            HistoryMessage(id = 5, role = "assistant", content = "Чем помочь?", timestamp = 301L)
        )

        val request = ConversationHistoryBuilder.buildRequestMessages(uiHistory)
        assertEquals(1, request.size)
        assertEquals("user", request[0].role)
        assertTrue(request[0].text.contains("Привет"))
        assertTrue(request[0].text.contains("Как дела?"))
    }

    @Test
    fun historyBuilder_deduplicatesRapidDoubleSendsAndAttachesFilesToLastUserTurn() {
        val att = ChatAttachment(displayName = "doc.png", mimeType = "image/png", base64Data = "AAAA")
        val uiHistory = listOf(
            HistoryMessage(id = 1, role = "user", content = "Привет", timestamp = 100L),
            HistoryMessage(id = 2, role = "user", content = "Привет", timestamp = 105L),
            HistoryMessage(id = 3, role = "assistant", content = "Здравствуйте!", timestamp = 200L),
            HistoryMessage(id = 4, role = "user", content = "Что на фото?", timestamp = 300L)
        )

        val request = ConversationHistoryBuilder.buildRequestMessages(uiHistory, currentAttachments = listOf(att))
        assertEquals(3, request.size)
        assertTrue(request[0].attachments.isEmpty())
        assertTrue(request[1].attachments.isEmpty())
        assertEquals(1, request[2].attachments.size)
        assertEquals("doc.png", request[2].attachments[0].displayName)
    }

    @Test
    fun historyBuilder_newConversationAndContinuingAfterErrorWorkCleanly() {
        val newConv = listOf(HistoryMessage(id = 1, role = "user", content = "Первый вопрос", timestamp = 10L))
        val firstReq = ConversationHistoryBuilder.buildRequestMessages(newConv)
        assertEquals(1, firstReq.size)
        assertEquals("user", firstReq.last().role)

        val afterError = listOf(
            HistoryMessage(id = 1, role = "user", content = "Первый вопрос", timestamp = 10L),
            HistoryMessage(id = 2, role = "assistant", content = "HTTP 400", timestamp = 15L, messageKind = MessageKind.ERROR, isError = true),
            HistoryMessage(id = 3, role = "user", content = "Повтори ответ", timestamp = 20L)
        )
        val retryReq = ConversationHistoryBuilder.buildRequestMessages(afterError)
        assertEquals(1, retryReq.size)
        assertEquals("user", retryReq[0].role)
        assertTrue(retryReq[0].text.contains("Первый вопрос"))
        assertTrue(retryReq[0].text.contains("Повтори ответ"))
    }

    @Test
    fun validateForProvider_rejectsEndingWithAssistantOrNonAlternatingGemini() {
        val endsWithModel = listOf(
            PromptMessage(role = "user", text = "Hi"),
            PromptMessage(role = "assistant", text = "Hello")
        )
        assertTrue(ConversationHistoryBuilder.validateForProvider(ApiFormat.GOOGLE_GEMINI, endsWithModel) is HistoryValidationResult.Invalid)
        assertTrue(ConversationHistoryBuilder.validateForProvider(ApiFormat.ANTHROPIC_MESSAGES, endsWithModel) is HistoryValidationResult.Invalid)
        assertTrue(ConversationHistoryBuilder.validateForProvider(ApiFormat.OPENAI_COMPATIBLE, endsWithModel) is HistoryValidationResult.Invalid)

        val duplicateRole = listOf(
            PromptMessage(role = "user", text = "One"),
            PromptMessage(role = "user", text = "Two")
        )
        assertTrue(ConversationHistoryBuilder.validateForProvider(ApiFormat.GOOGLE_GEMINI, duplicateRole) is HistoryValidationResult.Invalid)
        assertTrue(ConversationHistoryBuilder.validateForProvider(ApiFormat.ANTHROPIC_MESSAGES, duplicateRole) is HistoryValidationResult.Invalid)
    }

    @Test
    fun aiRequestPayloadBuilder_serializesGeminiAnthropicAndOpenAiCorrectly() {
        val validHistory = listOf(
            PromptMessage(role = "user", text = "Привет"),
            PromptMessage(role = "assistant", text = "Привет!"),
            PromptMessage(role = "user", text = "Как тебя зовут?")
        )
        val params = GenerationParams(temperature = 0.5f, maxTokens = 512, topP = 0.9f)

        val gemini = AiRequestPayloadBuilder.buildPayload(ApiFormat.GOOGLE_GEMINI, "gemini-2.5-flash", "sys", validHistory, params)
        val contents = gemini["contents"]!!.jsonArray
        assertEquals(3, contents.size)
        assertEquals("user", contents[0].jsonObject["role"]!!.jsonPrimitive.content)
        assertEquals("model", contents[1].jsonObject["role"]!!.jsonPrimitive.content)
        assertEquals("user", contents[2].jsonObject["role"]!!.jsonPrimitive.content)

        val anthropic = AiRequestPayloadBuilder.buildPayload(ApiFormat.ANTHROPIC_MESSAGES, "claude-3-5-sonnet", "sys", validHistory, params)
        val aMsgs = anthropic["messages"]!!.jsonArray
        assertEquals("user", aMsgs.last().jsonObject["role"]!!.jsonPrimitive.content)

        val openAi = AiRequestPayloadBuilder.buildPayload(ApiFormat.OPENAI_COMPATIBLE, "gpt-4o-mini", "sys", validHistory, params)
        val oMsgs = openAi["messages"]!!.jsonArray
        assertEquals("system", oMsgs[0].jsonObject["role"]!!.jsonPrimitive.content)
        assertEquals("user", oMsgs.last().jsonObject["role"]!!.jsonPrimitive.content)
    }

    @Test
    fun redactSensitiveParams_hidesApiKeysAndBearerTokens() {
        val leaked = "Error calling https://api.example.com/v1?alt=sse&key=AIzaSySecretKey123456789012345 Authorization: Bearer sk-supersecretkey999"
        val safe = ConversationHistoryBuilder.redactSensitiveParams(leaked)
        assertFalse(safe.contains("AIzaSySecretKey"))
        assertFalse(safe.contains("sk-supersecretkey999"))
        assertTrue(safe.contains("[REDACTED]"))
    }
}
