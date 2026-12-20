package com.koto.companion

import android.app.Application
import com.koto.companion.data.ai.AiProviderClient
import com.koto.companion.data.local.KotoDatabase
import com.koto.companion.data.local.SettingsStore
import com.koto.companion.data.repository.KotoRepository
import com.koto.companion.data.security.KeystoreVault
import com.koto.companion.service.ReminderWorker

class KotoApplication : Application() {

    lateinit var database: KotoDatabase
        private set
    lateinit var settingsStore: SettingsStore
        private set
    lateinit var keystoreVault: KeystoreVault
        private set
    lateinit var repository: KotoRepository
        private set

    override fun onCreate() {
        super.onCreate()
        database = KotoDatabase.getInstance(this)
        settingsStore = SettingsStore(this)
        keystoreVault = KeystoreVault(this)
        repository = KotoRepository(
            db = database,
            settingsStore = settingsStore,
            keystoreVault = keystoreVault,
            aiClient = AiProviderClient()
        )
        ReminderWorker.ensureChannel(this)
    }
}
