package com.zelife.android.voice

import com.zelife.android.data.model.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

class FullVoiceRoutingTest {

    private val zone = ZoneId.of("Asia/Shanghai")
    private val fixedNow = LocalDateTime.of(2026, 12, 15, 10, 0)

    private val sampleAccounts = listOf(
        FinanceAccount(1, "微信零钱", AccountType.WECHAT, 200_000L),
        FinanceAccount(2, "支付宝", AccountType.ALIPAY, 500_000L),
        FinanceAccount(3, "工资储蓄卡", AccountType.BANK, 1_000_000L)
    )

    private val sampleTodos = listOf(
        TodoItem(
            id = 10L,
            title = "开产品评审会",
            remindAtMillis = LocalDateTime.of(2026, 12, 15, 14, 0).atZone(zone).toInstant().toEpochMilli()
        ),
        TodoItem(id = 11L, title = "买牛奶")
    )

    private val sampleTrackers = listOf(
        CustomTracker(100L, "跑步", "记录有氧训练", TrackerMode.VALUE, "公里", voiceKeywords = "晨跑,慢跑"),
        CustomTracker(101L, "喝水", "每日饮水", TrackerMode.COUNT, "杯", voiceKeywords = "饮水")
    )

    private val sampleContext = VoiceRoutingContext(
        accounts = sampleAccounts,
        pendingTodos = sampleTodos,
        customTrackers = sampleTrackers,
        sleepTargetMinutes = 450
    )

    @Test
    fun parsesTodoCompleteDeleteAndRescheduleCommands() {
        val complete = LocalIntentParser.parse("完成开产品评审会", fixedNow, zone, sampleContext)
        assertTrue(complete is ParsedVoiceIntent.CompleteTodo)
        assertEquals("开产品评审会", (complete as ParsedVoiceIntent.CompleteTodo).queryTitle)

        val completePrefix = LocalIntentParser.parse("把买牛奶标记为已完成", fixedNow, zone, sampleContext)
        assertTrue(completePrefix is ParsedVoiceIntent.CompleteTodo)
        assertEquals("买牛奶", (completePrefix as ParsedVoiceIntent.CompleteTodo).queryTitle)

        val delete = LocalIntentParser.parse("删除待办买牛奶", fixedNow, zone, sampleContext)
        assertTrue(delete is ParsedVoiceIntent.DeleteTodo)
        assertTrue(delete.isDestructive)
        assertEquals("买牛奶", (delete as ParsedVoiceIntent.DeleteTodo).queryTitle)

        val rescheduleRel = LocalIntentParser.parse("把开产品评审会推迟30分钟", fixedNow, zone, sampleContext)
        assertTrue(rescheduleRel is ParsedVoiceIntent.RescheduleTodo)
        rescheduleRel as ParsedVoiceIntent.RescheduleTodo
        assertEquals("开产品评审会", rescheduleRel.queryTitle)
        val dt = LocalDateTime.ofInstant(Instant.ofEpochMilli(rescheduleRel.newRemindAtMillis), zone)
        assertEquals(LocalDateTime.of(2026, 12, 15, 14, 30), dt)
    }

    @Test
    fun parsesFinanceTransferBudgetAccountHideAndUndoCommands() {
        val transfer = LocalIntentParser.parse("从微信零钱转500元到支付宝", fixedNow, zone, sampleContext)
        assertTrue(transfer is ParsedVoiceIntent.CreateTransaction)
        transfer as ParsedVoiceIntent.CreateTransaction
        assertEquals(TransactionType.TRANSFER, transfer.type)
        assertEquals(50_000L, transfer.amountCents)
        assertEquals("微信零钱", transfer.accountHint)
        assertEquals("支付宝", transfer.toAccountHint)

        val undo = LocalIntentParser.parse("撤销上一笔流水", fixedNow, zone, sampleContext)
        assertTrue(undo is ParsedVoiceIntent.DeleteLastTransaction)
        assertTrue(undo.isDestructive)

        val budget = LocalIntentParser.parse("把月预算调成五千元", fixedNow, zone, sampleContext)
        assertTrue(budget is ParsedVoiceIntent.UpdateMonthlyBudget)
        assertEquals(500_000L, (budget as ParsedVoiceIntent.UpdateMonthlyBudget).budgetCents)

        val acct = LocalIntentParser.parse("新建账户招商信用卡初始余额2000", fixedNow, zone, sampleContext)
        assertTrue(acct is ParsedVoiceIntent.CreateAccount)
        acct as ParsedVoiceIntent.CreateAccount
        assertEquals("招商信用卡", acct.name)
        assertEquals(AccountType.CREDIT, acct.type)
        assertEquals(200_000L, acct.initialBalanceCents)

        val hide = LocalIntentParser.parse("开启金额打码", fixedNow, zone, sampleContext)
        assertEquals(ParsedVoiceIntent.SetHideAmounts(true), hide)
        val show = LocalIntentParser.parse("取消隐藏金额", fixedNow, zone, sampleContext)
        assertEquals(ParsedVoiceIntent.SetHideAmounts(false), show)
    }

    @Test
    fun parsesSleepClockAndSleepTargetCommands() {
        val start = LocalIntentParser.parse("晚安我要睡觉了", fixedNow, zone, sampleContext)
        assertTrue(start is ParsedVoiceIntent.ToggleSleepClock)
        assertEquals(SleepClockVoiceAction.START_SLEEP, (start as ParsedVoiceIntent.ToggleSleepClock).actionMode)

        val wake = LocalIntentParser.parse("早安起床了", fixedNow, zone, sampleContext)
        assertTrue(wake is ParsedVoiceIntent.ToggleSleepClock)
        assertEquals(SleepClockVoiceAction.WAKE_UP, (wake as ParsedVoiceIntent.ToggleSleepClock).actionMode)

        val target = LocalIntentParser.parse("把睡眠目标改为七个半小时，入睡目标晚上11点，起床目标早上7点", fixedNow, zone, sampleContext)
        assertTrue(target is ParsedVoiceIntent.UpdateSleepTarget)
        target as ParsedVoiceIntent.UpdateSleepTarget
        assertEquals(450, target.targetMinutes)
        assertEquals(1380, target.bedtimeGoalMinutes)
        assertEquals(420, target.wakeGoalMinutes)
    }

    @Test
    fun parsesCustomTrackerCreationLoggingAndAnalysisCommands() {
        val create = LocalIntentParser.parse("新建自定义记录表冥想，描述静心减压，单位分钟，关键词打坐", fixedNow, zone, sampleContext)
        assertTrue(create is ParsedVoiceIntent.CreateCustomTracker)
        create as ParsedVoiceIntent.CreateCustomTracker
        assertEquals("冥想", create.name)
        assertEquals("静心减压", create.description)
        assertEquals(TrackerMode.DURATION, create.mode)
        assertEquals("分钟", create.unit)
        assertEquals("打坐", create.voiceKeywords)

        val logRun = LocalIntentParser.parse("昨天晨跑了五点五公里，备注公园拉练", fixedNow, zone, sampleContext)
        assertTrue(logRun is ParsedVoiceIntent.LogCustomTracker)
        logRun as ParsedVoiceIntent.LogCustomTracker
        assertEquals("跑步", logRun.trackerHint)
        assertEquals(1, logRun.count)
        assertEquals(5.5, logRun.numericValue!!, 0.001)
        assertEquals("2026-12-14", logRun.occurredDate)
        assertEquals("公园拉练", logRun.note)

        val logWater = LocalIntentParser.parse("今天喝水三杯", fixedNow, zone, sampleContext)
        assertTrue(logWater is ParsedVoiceIntent.LogCustomTracker)
        logWater as ParsedVoiceIntent.LogCustomTracker
        assertEquals("喝水", logWater.trackerHint)
        assertEquals(3, logWater.count)

        val analyzeTracker = LocalIntentParser.parse("分析一下跑步记录", fixedNow, zone, sampleContext)
        assertTrue(analyzeTracker is ParsedVoiceIntent.RunAnalysis)
        analyzeTracker as ParsedVoiceIntent.RunAnalysis
        assertEquals(AnalysisScope.CUSTOM_TRACKER, analyzeTracker.scope)
        assertEquals("跑步", analyzeTracker.trackerHint)

        val analyzeFinance = LocalIntentParser.parse("分析本月花销", fixedNow, zone, sampleContext)
        assertEquals(AnalysisScope.FINANCE, (analyzeFinance as ParsedVoiceIntent.RunAnalysis).scope)

        val analyzeSleep = LocalIntentParser.parse("总结最近睡眠", fixedNow, zone, sampleContext)
        assertEquals(AnalysisScope.SLEEP, (analyzeSleep as ParsedVoiceIntent.RunAnalysis).scope)

        val analyzeAll = LocalIntentParser.parse("做一次生活综合分析", fixedNow, zone, sampleContext)
        assertEquals(AnalysisScope.LIFE_OVERVIEW, (analyzeAll as ParsedVoiceIntent.RunAnalysis).scope)
    }

    @Test
    fun parsesNavigationThemeSoundAndVaultLockCommands() {
        assertEquals(VoiceNavTarget.FINANCE, (LocalIntentParser.parse("打开资金页", fixedNow, zone, sampleContext) as ParsedVoiceIntent.NavigateTo).targetRoute)
        assertEquals(VoiceNavTarget.SETTINGS, (LocalIntentParser.parse("进入设置", fixedNow, zone, sampleContext) as ParsedVoiceIntent.NavigateTo).targetRoute)
        assertEquals(VoiceNavTarget.TRACKERS, (LocalIntentParser.parse("切换到自定义记录", fixedNow, zone, sampleContext) as ParsedVoiceIntent.NavigateTo).targetRoute)
        assertEquals(ThemePreference.DARK, (LocalIntentParser.parse("切换到深色模式", fixedNow, zone, sampleContext) as ParsedVoiceIntent.UpdateTheme).preference)
        assertEquals(ThemePreference.LIGHT, (LocalIntentParser.parse("开启浅色模式", fixedNow, zone, sampleContext) as ParsedVoiceIntent.UpdateTheme).preference)
        assertEquals(false, (LocalIntentParser.parse("关闭按钮音效", fixedNow, zone, sampleContext) as ParsedVoiceIntent.SetButtonSound).enabled)
        assertTrue(LocalIntentParser.parse("锁定密码本", fixedNow, zone, sampleContext) is ParsedVoiceIntent.LockVault)
    }

    @Test
    fun parsesCompoundMultiActionUtterancesAndProtectsPasswords() {
        val plan = LocalIntentParser.parseAll(
            "午饭花了三十八块五用支付宝，然后明天早上八点半提醒我开会，顺便隐藏金额",
            sampleContext,
            fixedNow,
            zone
        )
        assertEquals(3, plan.actions.size)
        assertTrue(plan.actions[0] is ParsedVoiceIntent.CreateTransaction)
        assertTrue(plan.actions[1] is ParsedVoiceIntent.CreateTodo)
        assertEquals(ParsedVoiceIntent.SetHideAmounts(true), plan.actions[2])

        // Create tracker then immediately log to it in one sentence
        val chainPlan = LocalIntentParser.parseAll(
            "新建自定义记录表背单词，然后今天背单词两次",
            sampleContext,
            fixedNow,
            zone
        )
        assertEquals(2, chainPlan.actions.size)
        assertTrue(chainPlan.actions[0] is ParsedVoiceIntent.CreateCustomTracker)
        val log = chainPlan.actions[1] as ParsedVoiceIntent.LogCustomTracker
        assertEquals("背单词", log.trackerHint)
        assertEquals(2, log.count)

        // Password tail with semicolon/conjunction must NOT be split!
        val secretPlan = LocalIntentParser.parseAll(
            "保存GitHub账号tom密码Abc;然后123",
            sampleContext,
            fixedNow,
            zone
        )
        assertEquals(1, secretPlan.actions.size)
        val vault = secretPlan.actions.single() as ParsedVoiceIntent.CreateVaultEntry
        assertEquals("Abc;然后123", vault.passwordPlain)
    }

    @Test
    fun cloudProviderInjectsContextAndDecodesMultiActionJson() {
        val provider = OpenAiCompatibleIntentProvider()
        val prompt = provider.buildSystemPrompt(sampleContext, fixedNow)
        assertTrue(prompt.contains("微信零钱"))
        assertTrue(prompt.contains("开产品评审会"))
        assertTrue(prompt.contains("跑步"))
        assertTrue(prompt.contains("晨跑,慢跑"))

        val llmOutput = """
            ```json
            {
              "actions": [
                {"action": "finance", "type": "TRANSFER", "amount_yuan": 600, "account_hint": "工资储蓄卡", "to_account_hint": "支付宝", "note": "转生活费"},
                {"action": "log_custom_tracker", "tracker_hint": "跑步", "count": 1, "numeric_value": 6.2, "occurred_date": "2026-12-15", "note": "夜跑"},
                {"action": "update_sleep_target", "target_minutes": 480, "bedtime_goal": "23:00", "wake_goal": "07:00"},
                {"action": "run_analysis", "scope": "CUSTOM_TRACKER", "tracker_hint": "跑步"},
                {"action": "navigate", "target": "TRACKERS"},
                {"action": "lock_vault"}
              ]
            }
            ```
        """.trimIndent()

        val actions = provider.decodeJsonToActions(llmOutput, "复合测试", sampleContext, zone)
        assertEquals(6, actions.size)
        val tx = actions[0] as ParsedVoiceIntent.CreateTransaction
        assertEquals(TransactionType.TRANSFER, tx.type)
        assertEquals(60_000L, tx.amountCents)
        assertEquals("支付宝", tx.toAccountHint)

        val log = actions[1] as ParsedVoiceIntent.LogCustomTracker
        assertEquals("跑步", log.trackerHint)
        assertEquals(6.2, log.numericValue!!, 0.001)

        val sleepTarget = actions[2] as ParsedVoiceIntent.UpdateSleepTarget
        assertEquals(480, sleepTarget.targetMinutes)
        assertEquals(1380, sleepTarget.bedtimeGoalMinutes)
        assertEquals(420, sleepTarget.wakeGoalMinutes)

        assertEquals(AnalysisScope.CUSTOM_TRACKER, (actions[3] as ParsedVoiceIntent.RunAnalysis).scope)
        assertEquals(VoiceNavTarget.TRACKERS, (actions[4] as ParsedVoiceIntent.NavigateTo).targetRoute)
        assertTrue(actions[5] is ParsedVoiceIntent.LockVault)
    }

    @Test
    fun routerUsesLocalFirstAndFallsBackToContextAwareRemoteWhenUnrecognized() = runBlocking {
        var remoteCalls = 0
        var receivedContext: VoiceRoutingContext? = null
        val fakeRemote = object : RemoteIntentProvider {
            override suspend fun parseActions(
                transcript: String,
                config: VoiceApiConfig,
                context: VoiceRoutingContext
            ): Result<List<ParsedVoiceIntent>> {
                remoteCalls++
                receivedContext = context
                return Result.success(
                    listOf(
                        ParsedVoiceIntent.NavigateTo(VoiceNavTarget.FINANCE),
                        ParsedVoiceIntent.SetHideAmounts(true)
                    )
                )
            }

            override suspend fun parseIntent(transcript: String, config: VoiceApiConfig): Result<ParsedVoiceIntent> =
                parseActions(transcript, config, VoiceRoutingContext()).map { it.first() }
        }

        val router = VoiceActionRouter(fakeRemote)
        val cloudConfig = VoiceApiConfig(enabled = true, apiKey = "sk-test", llmModel = "gpt-4o-mini")

        // 1. Local handles compound command -> zero cloud calls
        val localResult = router.routeText("打开资金页，然后隐藏金额", cloudConfig, sampleContext)
        assertEquals(0, remoteCalls)
        assertEquals(2, localResult.actions.size)
        assertTrue(localResult.sourceLabel.contains("本地离线"))

        // 2. Ambiguous utterance -> falls back to cloud with context
        val cloudResult = router.routeText("帮我把账本藏一下顺便切过去看看", cloudConfig, sampleContext)
        assertEquals(1, remoteCalls)
        assertEquals(sampleContext, receivedContext)
        assertEquals(2, cloudResult.actions.size)
        assertTrue(cloudResult.sourceLabel.contains("云端 AI"))
    }

    @Test
    fun parsesManageRecordSearchEditAndDeleteCommands() {
        val search = LocalIntentParser.parse("查询流水餐饮", fixedNow, zone, sampleContext)
        assertTrue(search is ParsedVoiceIntent.ManageRecord)
        search as ParsedVoiceIntent.ManageRecord
        assertEquals(RecordOperation.SEARCH, search.operation)
        assertEquals(VoiceNavTarget.FINANCE, search.module)
        assertFalse(search.isDestructive)

        val edit = LocalIntentParser.parse("修改待办买牛奶改为买燕麦奶", fixedNow, zone, sampleContext)
        assertTrue(edit is ParsedVoiceIntent.ManageRecord)
        edit as ParsedVoiceIntent.ManageRecord
        assertEquals(RecordOperation.EDIT, edit.operation)
        assertEquals("买燕麦奶", edit.replacement)

        val del = LocalIntentParser.parse("删除记录表喝水", fixedNow, zone, sampleContext)
        assertTrue(del is ParsedVoiceIntent.ManageRecord)
        assertTrue(del.isDestructive)
    }

    @Test
    fun cloudProviderDecodesAllRemainingOperations() {
        val provider = OpenAiCompatibleIntentProvider()
        val payload = """
            {
              "actions": [
                {"action": "complete_todo", "query_title": "开产品评审会"},
                {"action": "delete_todo", "query_title": "买牛奶"},
                {"action": "reschedule_todo", "query_title": "开产品评审会", "remind_iso": "2026-12-16T09:00"},
                {"action": "delete_last_transaction"},
                {"action": "create_account", "name": "招行卡", "type": "BANK", "initial_balance_yuan": 1200.5},
                {"action": "update_budget", "budget_yuan": 4500},
                {"action": "set_hide_amounts", "hide": true},
                {"action": "toggle_sleep_clock", "mode": "START_SLEEP"},
                {"action": "create_custom_tracker", "name": "喝咖啡", "description": "控制咖啡因", "mode": "COUNT", "unit": "杯", "voice_keywords": "美式,拿铁"},
                {"action": "update_theme", "preference": "DARK"},
                {"action": "set_button_sound", "enabled": false},
                {"action": "manage_record", "operation": "SEARCH", "module": "FINANCE", "query": "餐饮"}
              ]
            }
        """.trimIndent()

        val actions = provider.decodeJsonToActions(payload, "全操作解码", sampleContext, zone)
        assertEquals(12, actions.size)
        assertTrue(actions[0] is ParsedVoiceIntent.CompleteTodo)
        assertTrue(actions[1] is ParsedVoiceIntent.DeleteTodo && actions[1].isDestructive)
        assertTrue(actions[2] is ParsedVoiceIntent.RescheduleTodo)
        assertTrue(actions[3] is ParsedVoiceIntent.DeleteLastTransaction && actions[3].isDestructive)
        assertEquals(120_050L, (actions[4] as ParsedVoiceIntent.CreateAccount).initialBalanceCents)
        assertEquals(450_000L, (actions[5] as ParsedVoiceIntent.UpdateMonthlyBudget).budgetCents)
        assertEquals(true, (actions[6] as ParsedVoiceIntent.SetHideAmounts).hide)
        assertEquals(SleepClockVoiceAction.START_SLEEP, (actions[7] as ParsedVoiceIntent.ToggleSleepClock).actionMode)
        assertEquals("喝咖啡", (actions[8] as ParsedVoiceIntent.CreateCustomTracker).name)
        assertEquals(ThemePreference.DARK, (actions[9] as ParsedVoiceIntent.UpdateTheme).preference)
        assertEquals(false, (actions[10] as ParsedVoiceIntent.SetButtonSound).enabled)
        assertEquals(RecordOperation.SEARCH, (actions[11] as ParsedVoiceIntent.ManageRecord).operation)
    }

    @Test
    fun whisperProviderRejectsDisabledConfigOrEmptyAudio() = runBlocking {
        val whisper = OpenAiWhisperSpeechProvider()
        val disabledRes = whisper.transcribe(byteArrayOf(1, 2, 3), "audio/wav", VoiceApiConfig(enabled = false))
        assertTrue(disabledRes.isFailure)

        val emptyAudioRes = whisper.transcribe(
            ByteArray(0),
            "audio/wav",
            VoiceApiConfig(enabled = true, apiKey = "sk-test", baseUrl = "https://example.com/v1")
        )
        assertTrue(emptyAudioRes.isFailure)
    }

    @Test
    fun normalizerHandlesHalfHourExpressionsAndChineseQuantities() {
        assertEquals("把睡眠目标改为7.5小时", ChineseSpeechNormalizer.normalize("把睡眠目标调成七个半小时"))
        assertEquals("昨天跑了5.5公里", ChineseSpeechNormalizer.normalize("昨天跑了五点五公里"))
        assertEquals("今天喝水3杯", ChineseSpeechNormalizer.normalize("今天喝水三杯"))
        assertEquals("把预算改为5000", ChineseSpeechNormalizer.normalize("把预算调成五千"))
    }

    @Test
    fun voiceRouteResultMaintainsBackwardCompatibleSingleIntentAccessor() {
        val single = ParsedVoiceIntent.LockVault()
        val res = VoiceRouteResult(single, "本地", "锁定密码本")
        assertEquals(1, res.actions.size)
        assertEquals(single, res.intent)

        val emptyRes = VoiceRouteResult(emptyList(), "本地", "空")
        assertTrue(emptyRes.intent is ParsedVoiceIntent.Unrecognized)
    }
}
