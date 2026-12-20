package com.koto.companion

import android.app.Application
import com.koto.companion.agent.AgentEngine
import com.koto.companion.agent.CheckpointManager
import com.koto.companion.agent.ContextManager
import com.koto.companion.agent.PermissionManager
import com.koto.companion.agent.TaskHistory
import com.koto.companion.agent.TaskPlanner
import com.koto.companion.agent.TaskVerifier
import com.koto.companion.agent.ToolExecutor
import com.koto.companion.data.ai.AiProviderClient
import com.koto.companion.data.local.KotoDatabase
import com.koto.companion.data.local.SettingsStore
import com.koto.companion.data.localai.DeviceProfiler
import com.koto.companion.data.localai.LocalInferenceEngine
import com.koto.companion.data.localai.ModelDownloadManager
import com.koto.companion.data.repository.KotoRepository
import com.koto.companion.data.security.KeystoreVault
import com.koto.companion.domain.tools.CalendarAndAppsHelper
import com.koto.companion.domain.tools.SafFileManager
import com.koto.companion.service.ReminderWorker
import com.koto.companion.workspace.KotoWorkspaceManager

class KotoApplication : Application() {

    lateinit var database: KotoDatabase
        private set
    lateinit var settingsStore: SettingsStore
        private set
    lateinit var keystoreVault: KeystoreVault
        private set
    lateinit var repository: KotoRepository
        private set
    lateinit var permissionManager: PermissionManager
        private set
    lateinit var agentEngine: AgentEngine
        private set
    lateinit var deviceProfiler: DeviceProfiler
        private set
    lateinit var modelDownloadManager: ModelDownloadManager
        private set
    lateinit var localInferenceEngine: LocalInferenceEngine
        private set
    lateinit var workspaceManager: KotoWorkspaceManager
        private set
    lateinit var checkpointManager: CheckpointManager
        private set

    override fun onCreate() {
        super.onCreate()
        database = KotoDatabase.getInstance(this)
        settingsStore = SettingsStore(this)
        keystoreVault = KeystoreVault(this)
        val aiClient = AiProviderClient()
        val safManager = SafFileManager(this)
        val calendarApps = CalendarAndAppsHelper(this)
        permissionManager = PermissionManager(this)

        deviceProfiler = DeviceProfiler(this)
        modelDownloadManager = ModelDownloadManager(this, database)
        localInferenceEngine = LocalInferenceEngine(database, settingsStore, deviceProfiler)
        workspaceManager = KotoWorkspaceManager(this, database)
        checkpointManager = CheckpointManager(database)

        repository = KotoRepository(
            db = database,
            settingsStore = settingsStore,
            keystoreVault = keystoreVault,
            aiClient = aiClient
        )

        agentEngine = AgentEngine(
            contextManager = ContextManager(database, settingsStore),
            planner = TaskPlanner(aiClient, settingsStore, keystoreVault, localInferenceEngine, deviceProfiler),
            permissionManager = permissionManager,
            executor = ToolExecutor(
                context = this,
                db = database,
                safManager = safManager,
                calendarApps = calendarApps,
                workspaceManager = workspaceManager,
                localEngine = localInferenceEngine,
                deviceProfiler = deviceProfiler,
                settingsStore = settingsStore
            ),
            verifier = TaskVerifier(database, safManager),
            taskHistory = TaskHistory(database, safManager),
            checkpointManager = checkpointManager,
            db = database
        )

        ReminderWorker.ensureChannel(this)
    }
}
