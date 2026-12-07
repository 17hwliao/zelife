package com.lifebutler.android

import android.app.Application
import com.lifebutler.android.data.db.LifeButlerDatabase
import com.lifebutler.android.data.db.LifeRepository
import com.lifebutler.android.data.db.SettingsStore
import com.lifebutler.android.reminder.ExactReminderScheduler
import com.lifebutler.android.security.AndroidKeyStoreCrypto
import com.lifebutler.android.voice.VoiceActionRouter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class LifeButlerApp : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var cryptoEngine: AndroidKeyStoreCrypto
        private set
    lateinit var settingsStore: SettingsStore
        private set
    lateinit var repository: LifeRepository
        private set
    lateinit var voiceRouter: VoiceActionRouter
        private set

    override fun onCreate() {
        super.onCreate()
        ExactReminderScheduler.ensureChannel(this)
        cryptoEngine = AndroidKeyStoreCrypto()
        settingsStore = SettingsStore(this, cryptoEngine)
        val db = LifeButlerDatabase(this)
        repository = LifeRepository(this, db, cryptoEngine, settingsStore)
        voiceRouter = VoiceActionRouter()

        appScope.launch {
            repository.refreshAll()
            repository.rescheduleAllFutureReminders()
        }
    }
}
