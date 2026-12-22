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
import com.koto.companion.domain.model.LiquidGlassSettings
import com.koto.companion.domain.model.MascotPose
import com.koto.companion.domain.model.MascotState
import com.koto.companion.domain.model.PromptMessage
import com.koto.companion.domain.model.ToolRiskLevel
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import com.koto.companion.domain.model.OverlaySettings
import com.koto.companion.domain.model.PlannedToolStep
import com.koto.companion.domain.model.WalkFrequency
import com.koto.companion.overlay.AdaptiveBehaviorEvaluator
import com.koto.companion.overlay.AnimationController
import com.koto.companion.overlay.MovementController
import com.koto.companion.overlay.ProactiveAssistant
import com.koto.companion.overlay.ProactiveEventKind
import com.koto.companion.ui.components.ModelBrandIconResolver.BrandKey
import com.koto.companion.widgets.KotoGlassTokens
import com.koto.companion.widgets.WidgetContrastMode
import com.koto.companion.widgets.WidgetGlassStyle
import com.koto.companion.widgets.WidgetSpec
import com.koto.companion.widgets.WidgetSpecParser
import com.koto.companion.widgets.WidgetTemplate
import com.koto.companion.widgets.WidgetTint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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

    @Test
    fun widgetSpecParser_validatesSafeTemplatesAndClampsGlassBounds() {
        val validJson = """
            ```json
            {
              "template": "CHECKLIST",
              "title": "Учёба",
              "items": ["Алгебра", {"id":"2","label":"Физика","done":true}],
              "style": {"opacity": 1.8, "cornerRadiusDp": 99, "tint": "GRAPHITE"}
            }
            ```
        """.trimIndent()
        val spec = WidgetSpecParser.parseFromAiJson(validJson)
        assertNotNull(spec)
        assertEquals(WidgetTemplate.CHECKLIST, spec?.template)
        assertEquals(2, spec?.items?.size)
        assertEquals(0.96f, spec!!.style.opacity, 0.001f)
        assertEquals(32, spec?.style?.cornerRadiusDp)
        assertEquals(WidgetTint.GRAPHITE, spec?.style?.tint)

        val unsafe = """{"template":"EXEC_SHELL","title":"Hack"}"""
        assertNull(WidgetSpecParser.parseFromAiJson(unsafe))
    }

    @Test
    fun widgetSpecParser_generatesAllMajorTemplatesFromRussianPrompts() {
        assertEquals(WidgetTemplate.WEATHER, WidgetSpecParser.generateFromPrompt("Сделай виджет погоды в Казани").template)
        assertEquals(WidgetTemplate.HABITS, WidgetSpecParser.generateFromPrompt("Трекер привычек: вода, чтение").template)
        assertEquals(WidgetTemplate.TIMER, WidgetSpecParser.generateFromPrompt("Таймер 25 мин").template)
        assertEquals(WidgetTemplate.COUNTDOWN, WidgetSpecParser.generateFromPrompt("Обратный отсчёт 10 дней до отпуска").template)
        assertEquals(WidgetTemplate.SCHEDULE, WidgetSpecParser.generateFromPrompt("Расписание уроков: математика, история").template)
        assertEquals(WidgetTemplate.CALENDAR, WidgetSpecParser.generateFromPrompt("Календарь на неделю").template)
        assertEquals(WidgetTemplate.PROGRESS, WidgetSpecParser.generateFromPrompt("Прогресс чтения книги").template)
    }

    @Test
    fun kotoGlassTokens_adaptsContrastAndUsesZeroPurpleHues() {
        val light = KotoGlassTokens.resolve(
            WidgetGlassStyle(tint = WidgetTint.MILKY_WHITE, contrastMode = WidgetContrastMode.LIGHT_WALLPAPER),
            systemDark = false
        )
        assertTrue(light.isLightSurface)

        val dark = KotoGlassTokens.resolve(
            WidgetGlassStyle(tint = WidgetTint.GRAPHITE, contrastMode = WidgetContrastMode.DARK_WALLPAPER),
            systemDark = true
        )
        assertFalse(dark.isLightSurface)

        // Verify accent red/blue channels stay muted olive/slate (never purple R>G && B>G)
        listOf(light.accentArgb, dark.accentArgb).forEach { argb ->
            val r = (argb shr 16) and 0xFFL
            val g = (argb shr 8) and 0xFFL
            val b = argb and 0xFFL
            assertFalse("Unexpected purple hue in accent", r > g + 15 && b > g + 15)
        }
    }

    @Test
    fun adaptiveBehavior_handlesGameModeNightScheduleScreenOffAndDnd() {
        val settings = OverlaySettings(
            enabled = true,
            smartGameMode = true,
            homeScreenOnly = false,
            nightModeEnabled = true,
            nightStartHour = 23,
            nightEndHour = 7,
            sleepOnScreenOff = true,
            autoBatterySaver = true,
            lowBatteryThreshold = 20,
            respectDnd = true,
            walkFrequency = WalkFrequency.NORMAL
        )

        val gameDecision = AdaptiveBehaviorEvaluator.evaluate(
            settings = settings, isHiddenByUser = false, isScreenOn = true,
            isInGame = true, isInExcludedApp = false, isOnHomeScreen = false,
            currentHour = 14, batteryPercent = 80, isDndActive = false
        )
        assertFalse(gameDecision.shouldShowMascot)
        assertFalse(gameDecision.shouldRunAnimations)

        val screenOff = AdaptiveBehaviorEvaluator.evaluate(
            settings = settings, isHiddenByUser = false, isScreenOn = false,
            isInGame = false, isInExcludedApp = false, isOnHomeScreen = true,
            currentHour = 14, batteryPercent = 80, isDndActive = false
        )
        assertFalse(screenOff.shouldRunAnimations)
        assertTrue(screenOff.forceSleep)

        val night = AdaptiveBehaviorEvaluator.evaluate(
            settings = settings, isHiddenByUser = false, isScreenOn = true,
            isInGame = false, isInExcludedApp = false, isOnHomeScreen = true,
            currentHour = 2, batteryPercent = 80, isDndActive = false
        )
        assertTrue(night.shouldShowMascot)
        assertTrue(night.forceSleep)
        assertFalse(night.soundAllowed)
        assertTrue(night.batterySaverEffective)

        val dndLowBattery = AdaptiveBehaviorEvaluator.evaluate(
            settings = settings, isHiddenByUser = false, isScreenOn = true,
            isInGame = false, isInExcludedApp = false, isOnHomeScreen = true,
            currentHour = 13, batteryPercent = 15, isDndActive = true
        )
        assertFalse(dndLowBattery.soundAllowed)
        assertTrue(dndLowBattery.batterySaverEffective)
    }

    @Test
    fun proactiveAssistant_throttlesSuggestionsWithoutSpamming() {
        ProactiveAssistant.resetCooldownsForTest()
        assertTrue(ProactiveAssistant.emit(ProactiveEventKind.SUGGESTION, "Совет", "Проверь задачи", nowMs = 1_000L))
        assertFalse(ProactiveAssistant.emit(ProactiveEventKind.SUGGESTION, "Совет", "Дубль", nowMs = 20_000L))
        assertTrue(ProactiveAssistant.emit(ProactiveEventKind.SUGGESTION, "Совет", "Позже", nowMs = 50 * 60_000L))
    }

    @Test
    fun toolRegistry_includesAllSevenNewInteractiveTools() {
        val required = listOf(
            "create_widget",
            "update_widget",
            "delete_widget",
            "create_reminder",
            "create_timer",
            "create_checklist",
            "schedule_task"
        )
        required.forEach { name ->
            assertNotNull("Missing tool $name", ToolRegistry.find(name))
        }
        assertEquals(ToolRiskLevel.CONFIRM_REQUIRED, ToolRegistry.find("delete_widget")?.riskLevel)
    }

    @Test
    fun toolRegistry_includesLocalAiAndWorkspaceTools() {
        val required = listOf(
            "workspace_tree",
            "workspace_read",
            "workspace_write",
            "workspace_search",
            "workspace_index",
            "workspace_scaffold",
            "workspace_export_zip",
            "local_model_status"
        )
        required.forEach { name ->
            assertNotNull("Missing tool $name", ToolRegistry.find(name))
        }
    }

    @Test
    fun smartModelRouter_strictlyBlocksCloudInOfflineMode() {
        val decision = com.koto.companion.data.localai.SmartModelRouter.selectRoute(
            prompt = "Проанализируй архитектуру проекта",
            mode = com.koto.companion.data.localai.RouterMode.OFFLINE,
            downloadedModels = emptyList(),
            selectedManualModelId = null,
            safeRamBudgetMb = 10_000L,
            allowCloudFallback = true,
            hasCloudKey = true,
            isNetworkConnected = true
        )
        assertTrue(decision is com.koto.companion.data.localai.RoutingDecision.Unavailable)
    }

    @Test
    fun smartModelRouter_selectsCoderModelForCodingPrompts() {
        val models = listOf(
            com.koto.companion.data.localai.LocalModelCandidate(
                id = "qwen3-1.7b", displayName = "Qwen3 1.7B",
                purpose = com.koto.companion.data.localai.ModelPurpose.GENERAL,
                estimatedRamMb = 1800L, fileSizeBytes = 1_100_000_000L, isDownloaded = true
            ),
            com.koto.companion.data.localai.LocalModelCandidate(
                id = "qwen2.5-coder-7b", displayName = "Qwen2.5-Coder 7B",
                purpose = com.koto.companion.data.localai.ModelPurpose.CODING,
                estimatedRamMb = 5600L, fileSizeBytes = 4_700_000_000L, isDownloaded = true
            )
        )
        val pick = com.koto.companion.data.localai.SmartModelRouter.selectRoute(
            prompt = "Исправь ошибку компиляции Kotlin Gradle",
            mode = com.koto.companion.data.localai.RouterMode.BALANCED,
            downloadedModels = models,
            selectedManualModelId = null,
            safeRamBudgetMb = 10_000L,
            allowCloudFallback = false,
            hasCloudKey = false,
            isNetworkConnected = false
        )
        assertTrue(pick is com.koto.companion.data.localai.RoutingDecision.UseLocal)
        assertEquals("qwen2.5-coder-7b", (pick as com.koto.companion.data.localai.RoutingDecision.UseLocal).modelId)
    }

    @Test
    fun deviceTuningMath_detectsOnePlusAce3AndPreservesHeadroom() {
        assertTrue(com.koto.companion.data.localai.DeviceTuningMath.isOnePlusAce3("OnePlus", "PJE110", "SM8550"))
        assertFalse(com.koto.companion.data.localai.DeviceTuningMath.isOnePlusAce3("Google", "Pixel 8", "Tensor G3"))

        val budget = com.koto.companion.data.localai.DeviceTuningMath.computeSafeModelBudgetMb(
            totalRamMb = 16_384L,
            availableRamMb = 11_000L,
            profile = com.koto.companion.data.localai.PerformanceProfile.BALANCED
        )
        // Must leave at least 4096 MB reserved on 16 GB devices
        assertTrue(budget <= 16_384L - 4096L)

        val tuning = com.koto.companion.data.localai.DeviceTuningMath.recommendTuning(
            profile = com.koto.companion.data.localai.PerformanceProfile.BALANCED,
            cpuCores = 8,
            safeModelBudgetMb = budget,
            modelEstimatedRamMb = 4500L,
            thermalLevel = com.koto.companion.data.localai.ThermalLevel.NORMAL,
            vulkanReady = false,
            isOnePlusAce3 = true
        )
        assertEquals(5, tuning.nThreads)
        assertEquals(0, tuning.gpuLayers)
    }

    @Test
    fun localModelCatalog_usesOnlyHttpsAllowlistedHosts() {
        assertTrue(com.koto.companion.data.localai.LocalModelCatalog.entries.size >= 8)
        com.koto.companion.data.localai.LocalModelCatalog.entries.forEach { spec ->
            assertTrue("Must be HTTPS: ${spec.downloadUrl}", spec.downloadUrl.startsWith("https://"))
            val host = java.net.URI(spec.downloadUrl).host.orEmpty().lowercase()
            assertTrue(
                "Host not allowlisted: $host",
                host in com.koto.companion.data.localai.LocalModelCatalog.allowedDownloadHosts
            )
        }
    }

    @Test
    fun localChatTemplateFormatter_formatsChatMlAndRespectsBudget() {
        val msgs = listOf(
            PromptMessage(role = "user", text = "Привет, Кото"),
            PromptMessage(role = "assistant", text = "Привет!"),
            PromptMessage(role = "user", text = "Помоги с кодом")
        )
        val out = com.koto.companion.data.localai.LocalChatTemplateFormatter.format("chatml", "Ты Koto", msgs, maxPromptChars = 500)
        assertTrue(out.contains("<|im_start|>system"))
        assertTrue(out.contains("Помоги с кодом"))
        assertTrue(out.endsWith("<|im_start|>assistant\n"))
    }

    @Test
    fun workspaceDiffEngine_blocksPathTraversalAndComputesUnifiedDiff() {
        assertTrue(com.koto.companion.workspace.WorkspaceDiffEngine.sanitizeRelativePath("../etc/passwd").isFailure)
        assertTrue(com.koto.companion.workspace.WorkspaceDiffEngine.sanitizeRelativePath("/data/data/secret").isFailure)
        assertTrue(com.koto.companion.workspace.WorkspaceDiffEngine.sanitizeRelativePath("C:\\Windows\\cmd.exe").isFailure)
        assertEquals("src/Main.kt", com.koto.companion.workspace.WorkspaceDiffEngine.sanitizeRelativePath("src/./Main.kt").getOrNull())

        val diff = com.koto.companion.workspace.WorkspaceDiffEngine.computeDiff("Main.kt", "val a = 1\nval b = 2", "val a = 1\nval b = 3")
        val unified = com.koto.companion.workspace.WorkspaceDiffEngine.formatUnified(diff)
        assertTrue(unified.contains("- val b = 2"))
        assertTrue(unified.contains("+ val b = 3"))
    }

    @Test
    fun projectAnalyzer_extractsSymbolsAndRanksRagContext() {
        val kt = """
            package demo
            import kotlinx.coroutines.flow.Flow
            class AuthManager {
                fun signIn(user: String): Boolean = true
            }
        """.trimIndent()
        val analyzed = com.koto.companion.workspace.ProjectAnalyzer.analyzeFile("src/AuthManager.kt", kt)
        assertEquals("Kotlin", analyzed.language)
        assertTrue(analyzed.symbols.any { it.contains("AuthManager") })
        assertTrue(analyzed.imports.any { it.contains("kotlinx.coroutines") })

        val rag = com.koto.companion.workspace.ProjectAnalyzer.retrieveRelevantContext(
            query = "AuthManager signIn",
            filesWithContent = listOf(analyzed to kt),
            charBudget = 1000
        )
        assertEquals(1, rag.size)
        assertEquals("src/AuthManager.kt", rag[0].relativePath)
    }

    @Test
    fun widgetSpecParser_supportsLocalModelAndAgentStatusTemplates() {
        assertEquals(WidgetTemplate.LOCAL_MODEL, WidgetSpecParser.generateFromPrompt("Статус локальной модели GGUF").template)
        assertEquals(WidgetTemplate.AGENT_STATUS, WidgetSpecParser.generateFromPrompt("Статус агента и прогресс задачи").template)
    }

    @Test
    fun qwen3_0_6bCatalogAndTuning_usesF16KvAndFitsAce3() {
        val qwen3 = com.koto.companion.data.localai.LocalModelCatalog.findById("qwen3-0.6b-q4km")
        assertNotNull(qwen3)
        assertEquals("Qwen3", qwen3!!.family)
        assertEquals("b5401", qwen3.minLlamaTag)
        val tuning = com.koto.companion.data.localai.DeviceTuningMath.recommendTuning(
            profile = com.koto.companion.data.localai.PerformanceProfile.BALANCED,
            cpuCores = 8,
            safeModelBudgetMb = 9000L,
            modelEstimatedRamMb = qwen3.estimatedRamMb,
            thermalLevel = com.koto.companion.data.localai.ThermalLevel.NORMAL,
            vulkanReady = false,
            isOnePlusAce3 = true
        )
        assertEquals("f16", tuning.kvCacheType)
        assertTrue(tuning.nCtx >= 2048)
        assertEquals(0, tuning.gpuLayers)
    }

    @Test
    fun ggufHeaderValidator_acceptsValidAndRejectsCorruptFiles() {
        val validFile = java.io.File.createTempFile("koto_valid_", ".gguf")
        val corruptMagic = java.io.File.createTempFile("koto_bad_magic_", ".gguf")
        val corruptVer = java.io.File.createTempFile("koto_bad_ver_", ".gguf")
        val tinyFile = java.io.File.createTempFile("koto_tiny_", ".gguf")
        try {
            val validHdr = java.nio.ByteBuffer.allocate(24).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            validHdr.put("GGUF".toByteArray(Charsets.US_ASCII))
            validHdr.putInt(3)
            validHdr.putLong(120L)
            validHdr.putLong(24L)
            validFile.writeBytes(validHdr.array())
            val ok = com.koto.companion.data.localai.ModelDownloadManager.verifyGgufHeader(validFile)
            assertTrue(ok.valid)
            assertEquals(3, ok.version)
            assertEquals(120L, ok.tensorCount)

            corruptMagic.writeBytes(ByteArray(24) { 0x42 })
            assertFalse(com.koto.companion.data.localai.ModelDownloadManager.verifyGgufHeader(corruptMagic).valid)

            val badVerHdr = java.nio.ByteBuffer.allocate(24).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            badVerHdr.put("GGUF".toByteArray(Charsets.US_ASCII))
            badVerHdr.putInt(99)
            badVerHdr.putLong(10L)
            badVerHdr.putLong(5L)
            corruptVer.writeBytes(badVerHdr.array())
            assertFalse(com.koto.companion.data.localai.ModelDownloadManager.verifyGgufHeader(corruptVer).valid)

            tinyFile.writeBytes("GGUF".toByteArray(Charsets.US_ASCII))
            assertFalse(com.koto.companion.data.localai.ModelDownloadManager.verifyGgufHeader(tinyFile).valid)
        } finally {
            validFile.delete()
            corruptMagic.delete()
            corruptVer.delete()
            tinyFile.delete()
        }
    }

    @Test
    fun contentRangeValidator_rejectsMismatchedResumeOffset() {
        val valid = com.koto.companion.data.localai.ModelDownloadManager.validateContentRangeForResume("bytes 100-999/1000", 100L)
        assertNotNull(valid)
        assertEquals(1000L, valid!!.total)
        assertNull(com.koto.companion.data.localai.ModelDownloadManager.validateContentRangeForResume("bytes 0-999/1000", 100L))
        assertNull(com.koto.companion.data.localai.ModelDownloadManager.validateContentRangeForResume("bytes 100-1000/1000", 100L))
        assertNull(com.koto.companion.data.localai.ModelDownloadManager.validateContentRangeForResume(null, 100L))
    }

    @Test
    fun agentOperationKeys_areDeterministicAndSubstituteOutputs() {
        val step = PlannedToolStep(id = "s1", toolName = "create_note", title = "Заметка", argumentsJson = """{"content":"{{prev_output}}","ref":"{{prev_id}}"}""")
        val key1 = com.koto.companion.agent.AgentOperationKeys.buildOpId("run-1", 0, step)
        val key2 = com.koto.companion.agent.AgentOperationKeys.buildOpId("run-1", 0, step)
        val key3 = com.koto.companion.agent.AgentOperationKeys.buildOpId("run-1", 1, step)
        assertEquals(key1, key2)
        assertNotEquals(key1, key3)

        val resolved = com.koto.companion.agent.AgentOperationKeys.substitutePreviousOutputs(step.argumentsJson, "Привет \"мир\"", "42")
        assertTrue(resolved.contains("Привет \\\"мир\\\""))
        assertTrue(resolved.contains("\"ref\":\"42\""))
    }

    @Test
    fun safIntegrityVerifier_requiresExactSizeAndHashAndPermission() {
        assertTrue(com.koto.companion.domain.tools.SafIntegrityVerifier.matches(1024L, "abc123", 1024L, "ABC123"))
        assertFalse(com.koto.companion.domain.tools.SafIntegrityVerifier.matches(1024L, "abc123", 1020L, "abc123"))
        assertFalse(com.koto.companion.domain.tools.SafIntegrityVerifier.matches(1024L, "abc123", 1024L, "def456"))
        assertTrue(com.koto.companion.domain.tools.SafIntegrityVerifier.isPermissionStillGranted("content://tree/1", setOf("content://tree/1")))
        assertFalse(com.koto.companion.domain.tools.SafIntegrityVerifier.isPermissionStillGranted("content://tree/2", setOf("content://tree/1")))
    }

    @Test
    fun projectAnalyzer_excludesSecretsAndScrubsTokensFromRag() {
        assertTrue(com.koto.companion.workspace.ProjectAnalyzer.isSecretFile(".env"))
        assertTrue(com.koto.companion.workspace.ProjectAnalyzer.isSecretFile("app/google-services.json"))
        assertTrue(com.koto.companion.workspace.ProjectAnalyzer.isSecretFile("keys/release.jks"))
        assertFalse(com.koto.companion.workspace.ProjectAnalyzer.isTextSourceFile(".env.local"))

        val dirty = "val apiKey = \"AIzaSyExampleKey123456789012345\"\nfun auth() { val token = \"sk-1234567890abcdef12345\" }"
        val scrubbed = com.koto.companion.workspace.ProjectAnalyzer.scrubSecrets(dirty)
        assertFalse(scrubbed.contains("AIzaSyExampleKey"))
        assertFalse(scrubbed.contains("sk-1234567890"))
        assertTrue(scrubbed.contains("[REDACTED_SECRET]"))
    }

    @Test
    fun widgetBindingResolver_keepsMultipleInstancesIndependent() {
        val w1 = WidgetSpec(id = 1L, title = "Таймер", template = WidgetTemplate.TIMER)
        val w2 = WidgetSpec(id = 2L, title = "Задачи", template = WidgetTemplate.CHECKLIST)
        val bindings = mapOf(101 to 1L, 102 to 2L)

        assertEquals(1L, com.koto.companion.widgets.WidgetBindingResolver.resolve(101, bindings, listOf(w1, w2))?.id)
        assertEquals(2L, com.koto.companion.widgets.WidgetBindingResolver.resolve(102, bindings, listOf(w1, w2))?.id)
        assertNull(com.koto.companion.widgets.WidgetBindingResolver.resolve(999, bindings, listOf(w1, w2)))
    }

    @Test
    fun localRuntimeState_tracksCancellingAndTemplateFlags() {
        val st = com.koto.companion.data.localai.LocalRuntimeState(
            loadedModelId = "qwen3-0.6b-q4km",
            loadedModelName = "Qwen3 0.6B Instruct",
            loadedArch = "qwen3",
            usesEmbeddedTemplate = true,
            isGenerating = true,
            isCancelling = true
        )
        assertTrue(st.usesEmbeddedTemplate)
        assertTrue(st.isCancelling)
        assertEquals("qwen3", st.loadedArch)
    }

    @Test
    fun streamingThinkingFilter_handlesSplitTagsOrphanCloseAndControlTokens() {
        val filter = com.koto.companion.data.localai.StreamingThinkingFilter(stripThinking = true)
        val tokens = listOf("<th", "ink>\nСкрытое ", "рассуждение\n</th", "ink>\n\n", "Ответ: **42**", "<|im_", "end|>")
        val visible = buildString {
            tokens.forEach { append(filter.feed(it)) }
            append(filter.flush())
        }
        assertEquals("Ответ: **42**", visible.trim())
        assertTrue(filter.hadThinkingContent)
        assertFalse(filter.isInsideThinking)

        val orphan = com.koto.companion.data.localai.StreamingThinkingFilter(stripThinking = true)
        val orphanOut = orphan.feed("Черновик</think>Итог") + orphan.flush()
        assertEquals("Итог", orphanOut.trim())

        val unclosed = com.koto.companion.data.localai.StreamingThinkingFilter(stripThinking = true)
        val unclosedOut = unclosed.feed("<think>Бесконечное мышление...") + unclosed.flush()
        assertEquals("", unclosedOut.trim())
        assertTrue(unclosed.isInsideThinking)

        val cleaned = com.koto.companion.data.localai.StreamingThinkingFilter.stripThinkingBlocks(
            "<think>plan</think>\nПривет!<|im_end|>\n<reasoning>secret</reasoning>Мир"
        )
        assertEquals("Привет!\nМир", cleaned)
    }

    @Test
    fun localChatTemplateFormatter_disablesQwen3ThinkingByDefaultAndStripsPriorThink() {
        val prompt = com.koto.companion.data.localai.LocalChatTemplateFormatter.format(
            templateFamily = "chatml",
            systemInstruction = "Ты Koto.",
            messages = listOf(
                PromptMessage(role = "user", text = "Привет"),
                PromptMessage(role = "assistant", text = "<think>старое мышление</think>\nПривет!"),
                PromptMessage(role = "user", text = "2+2?")
            ),
            enableThinking = false,
            isQwen3 = true
        )
        assertFalse(prompt.contains("старое мышление"))
        assertTrue(prompt.contains("/no_think"))
        assertTrue(prompt.endsWith("<think>\n\n</think>\n\n"))

        val rendered = "<|im_start|>user\nТест<|im_end|>\n<|im_start|>assistant\n"
        val patched = com.koto.companion.data.localai.LocalChatTemplateFormatter.applyThinkingControlToRenderedPrompt(
            renderedPrompt = rendered,
            isQwen3 = true,
            enableThinking = false
        )
        assertTrue(patched.contains("/no_think"))
        assertTrue(patched.endsWith("<think>\n\n</think>\n\n"))
    }

    @Test
    fun historyBuilder_stripsThinkingBlocksFromPriorAssistantTurns() {
        val uiHistory = listOf(
            HistoryMessage(id = 1, role = "user", content = "Сколько 2+2?", timestamp = 100L),
            HistoryMessage(id = 2, role = "assistant", content = "<think>2+2=4</think>\nЧетыре.", timestamp = 200L),
            HistoryMessage(id = 3, role = "user", content = "А 3+3?", timestamp = 300L)
        )
        val req = ConversationHistoryBuilder.buildRequestMessages(uiHistory)
        assertEquals(3, req.size)
        assertFalse(req[1].text.contains("<think>"))
        assertEquals("Четыре.", req[1].text)
    }

    @Test
    fun mathEvaluator_evaluatesArithmeticRussianCommasPercentAndPlots() {
        assertEquals("14", com.koto.companion.domain.math.MathEvaluator.tryEvaluateDirectQuery("2 + 3 * 4")?.formattedValue)
        assertEquals("5", com.koto.companion.domain.math.MathEvaluator.tryEvaluateDirectQuery("сколько будет sqrt(25)")?.formattedValue)
        assertEquals("3,5", com.koto.companion.domain.math.MathEvaluator.tryEvaluateDirectQuery("посчитай 1,5 + 2")?.formattedValue?.replace('.', ','))
        assertEquals("20", com.koto.companion.domain.math.MathEvaluator.tryEvaluateDirectQuery("10% от 200")?.formattedValue)
        assertTrue(com.koto.companion.domain.math.MathEvaluator.evaluate("1/0").isFailure)
        assertNotNull(com.koto.companion.domain.math.MathEvaluator.buildCalculatorHint("вычисли 123 * 45"))
        val sinVal = com.koto.companion.domain.math.MathEvaluator.evaluateAt("sin(x)", 0.0)
        assertNotNull(sinVal)
        assertEquals(0.0, sinVal!!, 1e-6)
    }

    @Test
    fun visionCapabilityHelper_marksQwen3TextOnlyAndSupportsCloudVision() {
        val qwen3 = com.koto.companion.data.localai.LocalModelCatalog.findById("qwen3-0.6b-q4km")
        assertFalse(com.koto.companion.data.localai.VisionCapabilityHelper.supportsVisionLocal(qwen3))
        assertTrue(com.koto.companion.data.localai.VisionCapabilityHelper.isImageMime("image/jpeg"))
        assertTrue(com.koto.companion.data.localai.VisionCapabilityHelper.isImageFileName("photo.PNG"))
        assertTrue(com.koto.companion.data.localai.VisionCapabilityHelper.supportsVisionCloud(AiProviderType.GEMINI, "gemini-2.5-flash"))
        val warn = com.koto.companion.data.localai.VisionCapabilityHelper.unsupportedImageMessage("Qwen3 0.6B", isLocal = true)
        assertTrue(warn.contains("Qwen3 0.6B"))
    }

    @Test
    fun richMarkdownParser_parsesGfmBlocksCodeMathPlotsAndIncompleteStreaming() {
        val sample = """
            # Заголовок
            Текст с **жирным**, *курсивом*, формулой ${'$'}\frac{1}{2}${'$'} и эмодзи 🐱.
            - [x] Готово
            - [ ] Осталось
            | A | B |
            |---|---|
            | 1 | 2 |
            > Цитата
            ```kotlin
            fun hi() = 42
            ```
            ```plot
            title: Синусоида
            expr: sin(x)
            xmin: -3.14
            xmax: 3.14
            ```
            $$
            \int_0^1 x^2 \, dx = \frac{1}{3}
            $$
        """.trimIndent()
        val blocks = com.koto.companion.data.markdown.RichMarkdownParser.parseBlocks(sample, isStreaming = false)
        assertTrue(blocks.any { it is com.koto.companion.data.markdown.RichBlock.Heading })
        assertTrue(blocks.any { it is com.koto.companion.data.markdown.RichBlock.TaskList })
        assertTrue(blocks.any { it is com.koto.companion.data.markdown.RichBlock.Table })
        assertTrue(blocks.any { it is com.koto.companion.data.markdown.RichBlock.Blockquote })
        assertTrue(blocks.any { it is com.koto.companion.data.markdown.RichBlock.CodeBlock && it.isComplete })
        assertTrue(blocks.any { it is com.koto.companion.data.markdown.RichBlock.PlotBlock && it.spec.expression == "sin(x)" })
        assertTrue(blocks.any { it is com.koto.companion.data.markdown.RichBlock.MathBlock && it.isComplete })

        val partial = "```python\nprint(1)"
        val streamBlocks = com.koto.companion.data.markdown.RichMarkdownParser.parseBlocks(partial, isStreaming = true)
        assertTrue(streamBlocks.single() is com.koto.companion.data.markdown.RichBlock.CodeBlock)
        assertFalse((streamBlocks.single() as com.koto.companion.data.markdown.RichBlock.CodeBlock).isComplete)
    }

    @Test
    fun latexAstParserAndSyntaxHighlighter_coverFractionsRootsMatricesChemAndCode() {
        val fracNode = com.koto.companion.data.markdown.LatexAstParser.parse("""\frac{a+b}{\sqrt{c}}""")
        val pretty = com.koto.companion.data.markdown.LatexAstParser.toPrettyUnicode("""\frac{\alpha}{\beta} + \ce{H2O}""")
        assertNotNull(fracNode)
        assertTrue(pretty.contains("α"))
        assertTrue(pretty.contains("β"))
        assertTrue(pretty.contains("H₂O"))

        val mat = com.koto.companion.data.markdown.LatexAstParser.parse("""\begin{pmatrix} 1 & 2 \\ 3 & 4 \end{pmatrix}""")
        assertTrue(mat is com.koto.companion.data.markdown.LatexNode.Matrix)
        assertEquals(2, (mat as com.koto.companion.data.markdown.LatexNode.Matrix).rows.size)

        val cases = com.koto.companion.data.markdown.LatexAstParser.parse("""\begin{cases} x, & x \ge 0 \\ -x, & x < 0 \end{cases}""")
        assertTrue(cases is com.koto.companion.data.markdown.LatexNode.Matrix)
        assertEquals("cases", (cases as com.koto.companion.data.markdown.LatexNode.Matrix).kind)

        val tokens = com.koto.companion.data.markdown.SyntaxHighlighter.tokenize("fun main() { val x = 123 }", "kotlin")
        assertTrue(tokens.any { it.kind == com.koto.companion.data.markdown.CodeTokenKind.KEYWORD && it.text == "fun" })
        assertTrue(tokens.any { it.kind == com.koto.companion.data.markdown.CodeTokenKind.NUMBER && it.text == "123" })
    }

    @Test
    fun chatInsetsMath_eliminatesDoublePaddingForImeAndNavModes() {
        val gestureClosed = com.koto.companion.ui.components.ChatInsetsMath.chatInputBottomClearanceDp(
            imeBottomDp = 0,
            navBarBottomDp = 16,
            dockVisible = true
        )
        val threeButtonClosed = com.koto.companion.ui.components.ChatInsetsMath.chatInputBottomClearanceDp(
            imeBottomDp = 0,
            navBarBottomDp = 48,
            dockVisible = true
        )
        assertTrue(threeButtonClosed > gestureClosed)
        assertEquals(32, threeButtonClosed - gestureClosed)

        val imeOpen = com.koto.companion.ui.components.ChatInsetsMath.chatInputBottomClearanceDp(
            imeBottomDp = 310,
            navBarBottomDp = 48,
            dockVisible = false
        )
        assertEquals(320, imeOpen)
        assertTrue(com.koto.companion.ui.components.ChatInsetsMath.isImeOpen(310))
        assertFalse(com.koto.companion.ui.components.ChatInsetsMath.isImeOpen(0))
        assertEquals(48, com.koto.companion.ui.components.ChatInsetsMath.dockReserveDp(48, dockVisible = false))
    }

    @Test
    fun liquidGlassSettingsAndThemePalette_clampRangesAndIncludeAmoled() {
        val clamped = LiquidGlassSettings(
            blurIntensity = 2.5f,
            glassOpacity = 0.01f,
            specularIntensity = -0.3f,
            animationsEnabled = false,
            batterySaverEffects = true
        ).normalized()
        assertEquals(LiquidGlassSettings.MAX_BLUR_INTENSITY, clamped.blurIntensity, 1e-4f)
        assertEquals(0.20f, LiquidGlassSettings.MIN_GLASS_OPACITY, 1e-4f)
        assertEquals(LiquidGlassSettings.MIN_GLASS_OPACITY, clamped.glassOpacity, 1e-4f)
        assertEquals(LiquidGlassSettings.MIN_SPECULAR_INTENSITY, clamped.specularIntensity, 1e-4f)
        assertFalse(clamped.animationsEnabled)
        assertTrue(clamped.batterySaverEffects)

        val clampedOpposite = LiquidGlassSettings(
            blurIntensity = -0.5f,
            glassOpacity = 1.5f,
            specularIntensity = 1.8f
        ).normalized()
        assertEquals(LiquidGlassSettings.MIN_BLUR_INTENSITY, clampedOpposite.blurIntensity, 1e-4f)
        assertEquals(1.0f, LiquidGlassSettings.MAX_GLASS_OPACITY, 1e-4f)
        assertEquals(LiquidGlassSettings.MAX_GLASS_OPACITY, clampedOpposite.glassOpacity, 1e-4f)
        assertEquals(LiquidGlassSettings.MAX_SPECULAR_INTENSITY, clampedOpposite.specularIntensity, 1e-4f)

        assertTrue(com.koto.companion.domain.model.AppThemeMode.entries.contains(com.koto.companion.domain.model.AppThemeMode.AMOLED))
        assertEquals(4f, com.koto.companion.ui.theme.KotoSpacing.xs.value, 1e-4f)
        assertEquals(8f, com.koto.companion.ui.theme.KotoSpacing.sm.value, 1e-4f)
        assertEquals(12f, com.koto.companion.ui.theme.KotoSpacing.md.value, 1e-4f)
        assertEquals(16f, com.koto.companion.ui.theme.KotoSpacing.lg.value, 1e-4f)
        assertEquals(24f, com.koto.companion.ui.theme.KotoSpacing.xl.value, 1e-4f)
        assertEquals(32f, com.koto.companion.ui.theme.KotoSpacing.xxl.value, 1e-4f)
    }

    @Test
    fun modelBrandIconResolver_mapsEveryProviderAndLocalFamilyWithoutFallbacksOnKnownBrands() {
        val resolver = com.koto.companion.ui.components.ModelBrandIconResolver
        for (provider in AiProviderType.entries) {
            val key = resolver.resolveKeyForProvider(provider)
            if (provider == AiProviderType.CUSTOM) {
                assertEquals(BrandKey.CUSTOM_API, key)
            } else {
                assertTrue("Provider $provider mapped to fallback $key", key != BrandKey.UNKNOWN_GGUF)
            }
        }
        assertEquals(BrandKey.QWEN, resolver.resolveKeyForLocalModel("Qwen3", "Alibaba", "Qwen3 1.7B"))
        assertEquals(BrandKey.DEEPSEEK, resolver.resolveKeyForLocalModel("DeepSeek-R1", "DeepSeek", "DeepSeek R1 Distill"))
        assertEquals(BrandKey.META, resolver.resolveKeyForLocalModel("Llama 3.2", "Meta", "Llama 3.2 3B"))
        assertEquals(BrandKey.GEMMA, resolver.resolveKeyForLocalModel("Gemma 3", "Google", "Gemma 3 4B"))
        assertEquals(BrandKey.MISTRAL, resolver.resolveKeyForLocalModel("Mistral", "Mistral AI", "Mistral 7B"))
        assertEquals(BrandKey.PHI, resolver.resolveKeyForLocalModel("Phi-4", "Microsoft", "Phi-4 Mini"))
        assertEquals(BrandKey.HUGGINGFACE, resolver.resolveKeyForLocalModel("SmolLM2", "HuggingFace", "SmolLM2 1.7B"))
        assertEquals(BrandKey.USER_IMPORTED, resolver.resolveKeyForLocalModel("", "", "my-custom.gguf", isUserImported = true))
        assertEquals(BrandKey.UNKNOWN_GGUF, resolver.resolveKeyForLocalModel("", "", "mystery.gguf", isUserImported = false))
    }

    @Test
    fun widgetTemplates_supportClockAndQuickLaunchWithNeutralGlassTokens() {
        val clock = com.koto.companion.widgets.WidgetSpecParser.generateFromPrompt("Создай виджет часы")
        assertEquals(com.koto.companion.widgets.WidgetTemplate.CLOCK, clock.template)
        val launch = com.koto.companion.widgets.WidgetSpecParser.generateFromPrompt("Виджет быстрый запуск")
        assertEquals(com.koto.companion.widgets.WidgetTemplate.QUICK_LAUNCH, launch.template)

        val darkPalette = com.koto.companion.widgets.KotoGlassTokens.resolve(clock.style, systemDark = true)
        val lightPalette = com.koto.companion.widgets.KotoGlassTokens.resolve(clock.style, systemDark = false)
        assertEquals(0xFFF6F8FAL, darkPalette.accentArgb)
        assertEquals(0xFF14171CL, lightPalette.accentArgb)
    }

    @Test
    fun liquidGlassMorphEngine_computesSdfUnionCornerMorphAndDropletStretch() {
        val engine = com.koto.companion.ui.glass.LiquidGlassMorphEngine
        assertTrue(engine.sdRoundedBox(0f, 0f, 40f, 20f, 10f) < 0f)
        assertEquals(0f, engine.sdRoundedBox(40f, 0f, 40f, 20f, 10f), 1e-3f)
        assertTrue(engine.sdRoundedBox(55f, 0f, 40f, 20f, 10f) > 0f)

        assertTrue(engine.sdCircle(0f, 0f, 16f) < 0f)
        assertEquals(0f, engine.sdCircle(16f, 0f, 16f), 1e-3f)
        assertEquals(4f, engine.sdCircle(20f, 0f, 16f), 1e-3f)

        val d1 = -2f
        val d2 = 2f
        val hardMin = minOf(d1, d2)
        val smooth = engine.smoothUnion(d1, d2, 8f)
        assertTrue("smoothUnion should blend below hard min", smooth < hardMin)
        assertEquals(hardMin, engine.smoothUnion(d1, d2, 0f), 1e-4f)

        assertEquals(12f, engine.cornerRadiusMorph(24f, 12f, 0f), 1e-4f)
        assertEquals(24f, engine.cornerRadiusMorph(24f, 12f, 1f), 1e-4f)
        assertEquals(18f, engine.cornerRadiusMorph(24f, 12f, 0.5f), 1e-4f)

        val stretchRest = engine.pillStretchFactor(0f)
        val stretchMid = engine.pillStretchFactor(0.5f)
        val stretchEnd = engine.pillStretchFactor(1f)
        assertEquals(1f, stretchRest, 1e-4f)
        assertTrue(stretchMid > 1.2f)
        assertEquals(1f, stretchEnd, 1e-4f)
        assertTrue(engine.pillSquashScaleY(stretchMid) in 0.82f..0.99f)
        assertEquals(1f, engine.pillSquashScaleY(1f), 1e-4f)

        assertEquals(0f, engine.edgeRefractionWeight(-30f, 14f), 1e-4f)
        assertTrue(engine.edgeRefractionWeight(-0.5f, 14f) > 0.9f)
        assertEquals(0f, engine.edgeRefractionWeight(2f, 14f), 1e-4f)
    }

    @Test
    fun liquidGlassQualityResolver_handlesSdkThermalStreamingAndAccessibility() {
        val resolver = com.koto.companion.ui.glass.LiquidGlassQualityResolver
        val defaultCfg = LiquidGlassSettings()

        assertEquals(
            com.koto.companion.ui.glass.LiquidGlassQuality.ULTRA,
            resolver.resolve(androidSdk = 35, settings = defaultCfg)
        )
        assertEquals(
            com.koto.companion.ui.glass.LiquidGlassQuality.HIGH,
            resolver.resolve(androidSdk = 35, settings = defaultCfg, isStreamingLocalLlm = true)
        )
        assertEquals(
            com.koto.companion.ui.glass.LiquidGlassQuality.BALANCED,
            resolver.resolve(
                androidSdk = 35,
                settings = defaultCfg,
                thermalLevel = com.koto.companion.data.localai.ThermalLevel.WARM
            )
        )
        assertEquals(
            com.koto.companion.ui.glass.LiquidGlassQuality.ECO,
            resolver.resolve(
                androidSdk = 35,
                settings = defaultCfg,
                thermalLevel = com.koto.companion.data.localai.ThermalLevel.HOT
            )
        )
        assertEquals(
            com.koto.companion.ui.glass.LiquidGlassQuality.ECO,
            resolver.resolve(androidSdk = 35, settings = defaultCfg.copy(batterySaverEffects = true))
        )
        assertEquals(
            com.koto.companion.ui.glass.LiquidGlassQuality.ECO,
            resolver.resolve(androidSdk = 35, settings = defaultCfg.copy(reducedTransparency = true))
        )
        assertEquals(
            com.koto.companion.ui.glass.LiquidGlassQuality.BALANCED,
            resolver.resolve(androidSdk = 31, settings = defaultCfg)
        )
        assertEquals(
            com.koto.companion.ui.glass.LiquidGlassQuality.ECO,
            resolver.resolve(androidSdk = 29, settings = defaultCfg)
        )
    }

    @Test
    fun liquidGlassMaterialsAndSettings_coverSixPresetsAndOpticalNormalization() {
        val materials = com.koto.companion.ui.glass.LiquidGlassMaterial.entries
        assertEquals(6, materials.size)
        assertTrue(materials.contains(com.koto.companion.ui.glass.LiquidGlassMaterial.PRISM))
        assertEquals(
            com.koto.companion.ui.glass.LiquidGlassMaterial.PRISM,
            com.koto.companion.ui.glass.LiquidGlassMaterial.fromName("prism")
        )
        val opticalSignatures = materials.map { it.baseOpacity to it.refractionStrength }.toSet()
        assertEquals(6, opticalSignatures.size)

        val normalized = LiquidGlassSettings(
            refractionStrength = 9.0f,
            lensThickness = 0.01f,
            saturation = 5.0f,
            dispersionStrength = -1.0f,
            backgroundDimAlpha = 0.99f,
            prismRainbowsEnabled = false,
            materialPreset = "invalid_mat",
            backgroundPreset = "invalid_bg",
            highContrast = true,
            reducedTransparency = true,
            reducedMotion = true,
            qualityPreference = "invalid_tier"
        ).normalized()
        assertEquals(LiquidGlassSettings.MAX_REFRACTION_STRENGTH, normalized.refractionStrength, 1e-4f)
        assertEquals(LiquidGlassSettings.MIN_LENS_THICKNESS, normalized.lensThickness, 1e-4f)
        assertEquals(LiquidGlassSettings.MAX_SATURATION, normalized.saturation, 1e-4f)
        assertEquals(LiquidGlassSettings.MIN_DISPERSION_STRENGTH, normalized.dispersionStrength, 1e-4f)
        assertEquals(LiquidGlassSettings.MAX_BACKGROUND_DIM, normalized.backgroundDimAlpha, 1e-4f)
        assertFalse(normalized.prismRainbowsEnabled)
        assertEquals(LiquidGlassSettings.DEFAULT_MATERIAL_PRESET, normalized.materialPreset)
        assertEquals(LiquidGlassSettings.DEFAULT_BACKGROUND_PRESET, normalized.backgroundPreset)
        assertTrue(normalized.highContrast)
        assertTrue(normalized.reducedTransparency)
        assertTrue(normalized.reducedMotion)
        assertEquals(LiquidGlassSettings.DEFAULT_QUALITY_PREF, normalized.qualityPreference)

        val kept = LiquidGlassSettings(
            qualityPreference = "balanced",
            materialPreset = "prism",
            backgroundPreset = "water_reflections"
        ).normalized()
        assertEquals("BALANCED", kept.qualityPreference)
        assertEquals("PRISM", kept.materialPreset)
        assertEquals("WATER_REFLECTIONS", kept.backgroundPreset)
    }

    @Test
    fun liquidGlassBackgroundResolver_mapsAllOfflineWallpapersAndFallback() {
        val resolver = com.koto.companion.ui.glass.LiquidGlassBackgroundResolver
        val bundled = listOf(
            com.koto.companion.domain.model.GlassBackgroundPreset.SILVER_ABSTRACT,
            com.koto.companion.domain.model.GlassBackgroundPreset.FLORAL_MACRO,
            com.koto.companion.domain.model.GlassBackgroundPreset.DARK_FOREST,
            com.koto.companion.domain.model.GlassBackgroundPreset.WATER_REFLECTIONS,
            com.koto.companion.domain.model.GlassBackgroundPreset.MONO_MINIMAL,
            com.koto.companion.domain.model.GlassBackgroundPreset.NATURE_GRADIENT
        )
        bundled.forEach { preset ->
            val res = resolver.drawableResFor(preset)
            assertNotNull("Expected offline drawable for $preset", res)
            assertTrue(res!! != 0)
        }
        assertEquals(
            null,
            resolver.drawableResFor(com.koto.companion.domain.model.GlassBackgroundPreset.ADAPTIVE_GRADIENT)
        )
        assertEquals(
            null,
            resolver.drawableResFor(com.koto.companion.domain.model.GlassBackgroundPreset.CUSTOM_GALLERY)
        )
        assertEquals(
            com.koto.companion.domain.model.GlassBackgroundPreset.SILVER_ABSTRACT,
            resolver.parsePreset("unknown_value")
        )
    }

    @Test
    fun liquidGlassShaderCache_allocatesUniqueInstanceKeys() {
        val k1 = com.koto.companion.ui.glass.LiquidGlassShaderCache.allocateInstanceKey("lens")
        val k2 = com.koto.companion.ui.glass.LiquidGlassShaderCache.allocateInstanceKey("lens")
        assertTrue(k1 != k2)
        assertTrue(com.koto.companion.ui.glass.LiquidGlassShader.REFRACTION_AGSL.contains("uPrismEnabled"))
        assertTrue(com.koto.companion.ui.glass.LiquidGlassShader.REFRACTION_AGSL.contains("uDispersion"))
    }

    @Test
    fun providerConnectionStatus_hasSixDistinctStates() {
        val states = com.koto.companion.domain.model.ProviderConnectionStatus.entries
        assertEquals(6, states.size)
        assertEquals(6, states.map { it.label }.toSet().size)
        assertFalse(com.koto.companion.domain.model.ProviderConnectionStatus.NOT_CONFIGURED.isReady)
        assertFalse(com.koto.companion.domain.model.ProviderConnectionStatus.NOT_CONFIGURED.isError)
        assertTrue(com.koto.companion.domain.model.ProviderConnectionStatus.CONFIGURED.isReady)
        assertTrue(com.koto.companion.domain.model.ProviderConnectionStatus.VERIFIED.isReady)
        assertTrue(com.koto.companion.domain.model.ProviderConnectionStatus.SELECTED.isReady)
        assertTrue(com.koto.companion.domain.model.ProviderConnectionStatus.ACTIVE_NOW.isReady)
        assertTrue(com.koto.companion.domain.model.ProviderConnectionStatus.ERROR.isError)
        assertFalse(com.koto.companion.domain.model.ProviderConnectionStatus.ERROR.isReady)
    }

    @Test
    fun visionAndToolsCapabilityHelper_checksConcreteModels() {
        val helper = com.koto.companion.data.localai.VisionCapabilityHelper
        val qwen3Small = com.koto.companion.data.localai.LocalModelSpec(
            id = "qwen3-0.6b-q4_k_m",
            displayName = "Qwen3 0.6B",
            family = "Qwen3",
            developer = "Alibaba",
            paramCountLabel = "0.6B",
            quantization = "Q4_K_M",
            fileSizeBytes = 400_000_000L,
            estimatedRamMb = 900L,
            purpose = com.koto.companion.data.localai.ModelPurpose.FAST,
            russianSupport = com.koto.companion.data.localai.RussianSupport.GOOD,
            license = "Apache-2.0",
            templateFamily = "chatml",
            defaultCtx = 4096,
            fileName = "qwen3-0.6b.gguf",
            downloadUrl = "https://example.com/qwen3-0.6b.gguf",
            shortNote = "Tiny test spec"
        )
        val qwenCoder = qwen3Small.copy(
            id = "qwen2.5-coder-1.5b-q4_k_m",
            displayName = "Qwen2.5-Coder 1.5B",
            family = "Qwen2.5",
            paramCountLabel = "1.5B",
            estimatedRamMb = 1800L,
            purpose = com.koto.companion.data.localai.ModelPurpose.CODING
        )
        assertFalse(helper.supportsToolsLocal(qwen3Small))
        assertTrue(helper.supportsToolsLocal(qwenCoder))

        assertTrue(helper.supportsToolsCloud(AiProviderType.OPENAI, "gpt-4o-mini"))
        assertTrue(helper.supportsToolsCloud(AiProviderType.GEMINI, "gemini-2.5-flash"))
        assertFalse(helper.supportsToolsCloud(AiProviderType.GEMINI, "gemini-embedding-001"))
        assertFalse(helper.supportsToolsCloud(AiProviderType.CUSTOM, "my-random-model"))

        assertFalse(helper.supportsVisionCloud(AiProviderType.GEMINI, "gemini-embedding-001"))
        assertTrue(helper.supportsVisionCloud(AiProviderType.GEMINI, "gemini-2.5-flash"))
        assertFalse(helper.supportsVisionCloud(AiProviderType.QWEN, "qwen-plus"))
        assertTrue(helper.supportsVisionCloud(AiProviderType.QWEN, "qwen-vl-max"))
    }

    @Test
    fun modelBrandIconResolver_separatesNativeColorFromMonoAssets() {
        val resolver = com.koto.companion.ui.components.ModelBrandIconResolver
        val colorKeys = listOf(
            BrandKey.GEMINI, BrandKey.CLAUDE, BrandKey.QWEN, BrandKey.DEEPSEEK,
            BrandKey.META, BrandKey.GEMMA, BrandKey.MISTRAL, BrandKey.PHI, BrandKey.HUGGINGFACE
        )
        val monoKeys = listOf(
            BrandKey.OPENAI, BrandKey.ANTHROPIC, BrandKey.GROQ, BrandKey.OPENROUTER,
            BrandKey.XAI, BrandKey.CUSTOM_API, BrandKey.USER_IMPORTED, BrandKey.UNKNOWN_GGUF
        )
        for (key in colorKeys) {
            assertTrue("Expected native color asset for $key", resolver.hasNativeColorAsset(key))
            assertTrue(resolver.colorDrawableResFor(key) != 0)
            assertTrue(resolver.monoDrawableResFor(key) != 0)
        }
        for (key in monoKeys) {
            assertFalse("Expected mono asset for $key", resolver.hasNativeColorAsset(key))
            assertTrue(resolver.colorDrawableResFor(key) != 0)
            assertTrue(resolver.monoDrawableResFor(key) != 0)
        }
    }

    @Test
    fun mascotSkinRules_containsAllTenBuiltInsAndSchedulesByTimeOfDay() {
        val rules = com.koto.companion.domain.model.MascotSkinRules
        assertEquals(10, rules.builtInIds.size)
        val expected = setOf(
            "classic", "business", "developer", "gentleman", "cyber",
            "snow", "dark", "cozy", "royal", "detective"
        )
        assertEquals(expected, rules.builtInIds)

        assertEquals("snow", rules.resolveAutoSkinForHour(7))
        assertEquals("business", rules.resolveAutoSkinForHour(13))
        assertEquals("cozy", rules.resolveAutoSkinForHour(18))
        assertEquals("cyber", rules.resolveAutoSkinForHour(21))
        assertEquals("dark", rules.resolveAutoSkinForHour(2))
        assertEquals("dark", rules.resolveAutoSkinForHour(-1))

        val autoCfg = com.koto.companion.domain.model.MascotSkinSettings(
            activeSkinId = "royal",
            autoByTimeOfDay = true
        )
        assertEquals("business", rules.resolveEffectiveSkinId(autoCfg, hourOfDay = 12))

        val fallbackCfg = com.koto.companion.domain.model.MascotSkinSettings(
            activeSkinId = "does_not_exist",
            autoByTimeOfDay = false
        )
        assertEquals("classic", rules.resolveEffectiveSkinId(fallbackCfg, hourOfDay = 12))
    }

    @Test
    fun mascotSkinRules_validatesZipEntriesAndClassifiesPoseFilenames() {
        val rules = com.koto.companion.domain.model.MascotSkinRules
        assertTrue(rules.isSafeZipEntryName("front.png"))
        assertTrue(rules.isSafeZipEntryName("pack/side_left.webp"))
        assertFalse(rules.isSafeZipEntryName("../evil.png"))
        assertFalse(rules.isSafeZipEntryName("/etc/passwd.png"))
        assertFalse(rules.isSafeZipEntryName("C:\\temp\\cat.png"))
        assertFalse(rules.isSafeZipEntryName("sub/../../escape.webp"))
        assertFalse(rules.isSafeZipEntryName("bad\u0000name.png"))
        assertFalse(rules.isSafeDirName("../escape"))
        assertTrue(rules.isSafeDirName("custom_abc123"))

        assertEquals(MascotPose.FRONT, rules.classifyPoseFromFilename("front.png"))
        assertEquals(MascotPose.SIDE_LEFT, rules.classifyPoseFromFilename("pack/side_left.webp"))
        assertEquals(MascotPose.SIDE_RIGHT, rules.classifyPoseFromFilename("side_right.png"))
        assertEquals(MascotPose.THREE_QUARTER_LEFT, rules.classifyPoseFromFilename("tq_left.png"))
        assertEquals(MascotPose.THREE_QUARTER_RIGHT, rules.classifyPoseFromFilename("three_quarter_right.png"))
        assertEquals(MascotPose.BACK, rules.classifyPoseFromFilename("back.webp"))
        assertEquals(MascotPose.BACK_THREE_QUARTER, rules.classifyPoseFromFilename("back_three_quarter.png"))
        assertNull(rules.classifyPoseFromFilename("readme.txt"))
    }

    @Test
    fun mascotSkinSettings_normalizesRangesFavoritesAndCustomRecords() {
        val badRecord = com.koto.companion.domain.model.CustomSkinRecord(
            id = "bad",
            name = "Bad",
            dirName = "../traversal"
        )
        val goodRecord = com.koto.companion.domain.model.CustomSkinRecord(
            id = "custom_01",
            name = "My Koto",
            dirName = "custom_01",
            supportedPoseNames = listOf("FRONT", "SIDE_LEFT")
        )
        val raw = com.koto.companion.domain.model.MascotSkinSettings(
            activeSkinId = "  BUSINESS ",
            favoriteSkinIds = setOf(" Cyber ", "", "business"),
            previewScale = 4.0f,
            customSkins = listOf(badRecord, goodRecord, goodRecord)
        ).normalized()

        assertEquals("business", raw.activeSkinId)
        assertEquals(setOf("cyber", "business"), raw.favoriteSkinIds)
        assertEquals(com.koto.companion.domain.model.MascotSkinSettings.MAX_PREVIEW_SCALE, raw.previewScale, 1e-4f)
        assertEquals(1, raw.customSkins.size)
        assertEquals("custom_01", raw.customSkins.first().id)
        assertEquals(listOf(MascotPose.FRONT, MascotPose.SIDE_LEFT), raw.customSkins.first().supportedPoses)
    }

    @Test
    fun diagnosticsReport_scrubsSecretsAndFormatsHardwareSummary() {
        val snap = com.koto.companion.domain.model.DiagnosticsSnapshot(
            appVersion = "2.1.0",
            androidSdk = 35,
            deviceModel = "CPH2581",
            manufacturer = "OnePlus",
            socName = "Snapdragon 8 Gen 2",
            abi = "arm64-v8a",
            cpuCores = 8,
            totalRamMb = 16384L,
            availableRamMb = 9200L,
            freeStorageMb = 48000L,
            batteryTempC = 34.5f,
            thermalLabel = "Нормальная",
            nativeLibraryLoaded = true,
            hasLlamaCpp = true,
            llamaTag = "b5401",
            vulkanCompiled = false,
            gpuOffloadSupported = false,
            npuSupported = false,
            neon = true,
            fp16 = true,
            dotprod = true,
            i8mm = true,
            loadedModelName = "Qwen3-4B-Q4_K_M",
            loadedArch = "qwen3",
            activeBackend = "CPU ARM64 NEON",
            activeCtx = 4096,
            activeKvType = "F16",
            lastDecodeTokPerSec = 11.4,
            lastErrorCode = null,
            statusNote = "api_key=sk-1234567890abcdef12345 ok",
            overlayGranted = true,
            micGranted = true,
            notificationsGranted = true,
            calendarGranted = false,
            agentToolCount = 16,
            lastAgentStatus = "token: secret_abc_999",
            activeSkinId = "business"
        )
        val report = com.koto.companion.domain.model.DiagnosticsReportBuilder.formatPlainText(snap)
        assertTrue(report.contains("OnePlus CPH2581"))
        assertTrue(report.contains("b5401"))
        assertTrue(report.contains("NPU поддерживается: нет"))
        assertTrue(report.contains("Qwen3-4B-Q4_K_M"))
        assertTrue(report.contains("[REDACTED]"))
        assertFalse(report.contains("sk-1234567890abcdef12345"))
        assertFalse(report.contains("secret_abc_999"))
    }

    @Test
    fun onboardingLogic_triggersOnFreshInstallAndMajorUpgradeOnly() {
        val logic = com.koto.companion.domain.model.OnboardingLogic
        assertTrue(logic.shouldShowOnboarding(storedVersion = 0, currentVersion = 2))
        assertTrue(logic.shouldShowOnboarding(storedVersion = 1, currentVersion = 2))
        assertFalse(logic.shouldShowOnboarding(storedVersion = 2, currentVersion = 2))
        assertFalse(logic.shouldShowOnboarding(storedVersion = 3, currentVersion = 2))

        val entries = listOf(
            com.koto.companion.domain.model.DeviceCapabilityEntry(
                id = com.koto.companion.domain.model.DeviceCapabilityId.SAF_FILES,
                title = "SAF",
                reason = "Test",
                status = com.koto.companion.domain.model.CapabilityStatus.GRANTED
            ),
            com.koto.companion.domain.model.DeviceCapabilityEntry(
                id = com.koto.companion.domain.model.DeviceCapabilityId.OVERLAY,
                title = "Overlay",
                reason = "Test",
                status = com.koto.companion.domain.model.CapabilityStatus.DENIED
            ),
            com.koto.companion.domain.model.DeviceCapabilityEntry(
                id = com.koto.companion.domain.model.DeviceCapabilityId.DEFAULT_ASSISTANT,
                title = "Assistant",
                reason = "Test",
                status = com.koto.companion.domain.model.CapabilityStatus.UNSUPPORTED
            )
        )
        assertEquals(1, logic.countGranted(entries))
    }

    @Test
    fun safIntegrityVerifier_checksBytesAndChecksumAndPersistedGrants() {
        val verifier = com.koto.companion.domain.tools.SafIntegrityVerifier
        assertTrue(verifier.matches(128L, "abc123", 128L, "ABC123"))
        assertFalse(verifier.matches(128L, "abc123", 64L, "abc123"))
        assertFalse(verifier.matches(128L, "abc123", 128L, "def456"))
        assertFalse(verifier.matches(128L, "", 128L, ""))

        val grants = setOf("content://com.android.externalstorage.documents/tree/primary%3ADocuments")
        assertTrue(verifier.isPermissionStillGranted("content://com.android.externalstorage.documents/tree/primary%3ADocuments", grants))
        assertFalse(verifier.isPermissionStillGranted("content://other", grants))
        assertFalse(verifier.isPermissionStillGranted(null, grants))
    }
}

