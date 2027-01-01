package com.zelife.android

import android.app.Application
import com.zelife.android.analytics.LifeAgentAnalyzer
import com.zelife.android.data.db.LifeButlerDatabase
import com.zelife.android.data.db.LifeRepository
import com.zelife.android.data.db.SettingsStore
import com.zelife.android.finance.FinanceReportImporter
import com.zelife.android.reminder.ExactReminderScheduler
import com.zelife.android.security.AndroidKeyStoreCrypto
import com.zelife.android.voice.OfflineSpeechEngine
import com.zelife.android.voice.VoiceActionRouter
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
    lateinit var financeReportImporter: FinanceReportImporter
        private set
    lateinit var offlineSpeechEngine: OfflineSpeechEngine
        private set
    lateinit var lifeAgentAnalyzer: LifeAgentAnalyzer
        private set

    override fun onCreate() {
        super.onCreate()
        ExactReminderScheduler.ensureChannel(this)
        cryptoEngine = AndroidKeyStoreCrypto()
        settingsStore = SettingsStore(this, cryptoEngine)
        val db = LifeButlerDatabase(this)
        repository = LifeRepository(this, db, cryptoEngine, settingsStore)
        voiceRouter = VoiceActionRouter()
        financeReportImporter = FinanceReportImporter()
        offlineSpeechEngine = OfflineSpeechEngine(this)
        lifeAgentAnalyzer = LifeAgentAnalyzer()

        appScope.launch {
            repository.refreshAll()
            repository.rescheduleAllFutureReminders()
        }
    }
}
