package com.zelife.android.voice

import com.zelife.android.data.db.LifeDashboardSnapshot
import com.zelife.android.data.model.*
import com.zelife.android.voice.ParsedVoiceIntent.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class VoiceFullCrudTest {
    private val today = LocalDate.of(2026, 12, 31)
    private val zone = ZoneId.systemDefault()
    private fun ms(days: Long, hour: Int) = today.plusDays(days).atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
    private val data = LifeDashboardSnapshot(
        sleepRecords = listOf(
            SleepRecord(1, ms(-4, 23), ms(-3, 7), note = "出差"),
            SleepRecord(3, ms(-1, 23), ms(0, 8)),
            SleepRecord(2, ms(-2, 23), ms(-1, 7))
        ),
        todos = listOf(
            TodoItem(1, "买牛奶", createdAtMillis = ms(-2, 8)),
            TodoItem(2, "散步", isCompleted = true, createdAtMillis = ms(-1, 8)),
            TodoItem(3, "收快递", isCompleted = true, createdAtMillis = ms(0, 8))
        ),
        accounts = listOf(FinanceAccount(1, "微信零钱", AccountType.WECHAT, 10000),
            FinanceAccount(2, "支付宝", AccountType.ALIPAY, 20000)),
        transactions = listOf(
            FinanceTransaction(1, TransactionType.EXPENSE, 3800, "餐饮", 1, note = "午饭", occurredAtMillis = ms(-1, 12)),
            FinanceTransaction(2, TransactionType.INCOME, 50000, "工资", 2, occurredAtMillis = ms(0, 10))
        ),
        customTrackers = listOf(CustomTracker(10, "跑步", mode = TrackerMode.VALUE, unit = "公里", voiceKeywords = "晨跑,慢跑"),
            CustomTracker(11, "喝水")),
        customTrackerEntries = listOf(
            CustomTrackerEntry(1, 10, "2026-12-30", ms(-1, 9)),
            CustomTrackerEntry(2, 10, "2026-12-31", ms(0, 9)),
            CustomTrackerEntry(3, 11, "2026-12-31", ms(0, 11))
        ),
        vaultEntries = listOf(VaultEntry(9, "GitHub", "tom", "original-secret", notes = "旧备注"))
    )
    private val context = VoiceRoutingContext(data.accounts, data.todos.filterNot { it.isCompleted }, data.customTrackers)
    private val provider = OpenAiCompatibleIntentProvider()

    private fun parse(text: String, tab: VoiceNavTarget = VoiceNavTarget.TODAY) =
        LocalIntentParser.parse(text, today.atTime(12, 0), zone, context.copy(activeTab = tab))
    private fun request(text: String, tab: VoiceNavTarget = VoiceNavTarget.TODAY) =
        requireNotNull(VoiceRecordCrudEngine.asRecord(parse(text, tab))) { "未进入记录操作：$text" }
    private fun plan(text: String, unlocked: Boolean = false) =
        VoiceRecordCrudEngine.plan(request(text), data, unlocked, today, zone)
    private fun edit(text: String) = plan(text, true).edits.single()
    private fun deletion(text: String, vararg ids: Long) {
        val plan = plan(text)
        assertTrue(text, plan.intent.isDestructive)
        assertFalse(plan.message, plan.error)
        assertEquals(text, ids.toList(), plan.ids)
        val result = VoiceRouteResult(plan.preview(), "本地", text)
        assertEquals(VoiceAutoDispatchMode.REQUIRE_CONFIRMATION, VoiceAutoDispatchPolicy.evaluate(result).mode)
        assertTrue(plan.preview().summaryDetail.contains("${ids.size} 条"))
    }

    @Test fun currentSleepHistoryNeverDeletesTodo() {
        for (text in listOf("删除当前的睡眠历史", "删除当前睡眠", "删掉最新的睡眠记录", "删除最近一条睡眠",
            "删除睡眠历史", "把最近睡眠删掉", "移除当前的作息记录", "将第一条睡眠记录删除")) {
            val action = parse(text) as ManageRecord
            assertEquals(VoiceNavTarget.SLEEP, action.module)
            assertEquals("", action.query)
            assertEquals(RecordTargetScope.LATEST, action.targetScope)
            deletion(text, 3)
            assertTrue(plan(text).message.contains("剩余 2 条"))
        }
    }

    @Test fun sleepClearRequiresExplicitBatch() {
        for (text in listOf("清空睡眠历史", "删除全部睡眠历史", "删除所有睡眠记录", "把睡眠历史全部清空")) {
            assertEquals(RecordTargetScope.ALL, request(text).targetScope)
            assertEquals("将清空全部睡眠历史", request(text).summaryTitle)
            deletion(text, 3, 2, 1)
        }
    }

    @Test fun nightsUseBedDateAndDaysPreferWakeDate() {
        deletion("删除昨晚的睡眠记录", 3)
        deletion("删掉昨晚睡眠", 3)
        deletion("删除昨天的睡眠历史", 2)
        deletion("删除今早的睡眠", 3)
        deletion("删除12月28日的睡眠", 1)
        deletion("删除十二月二十八号的睡眠", 1)
        deletion("删除2026-12-28的睡眠记录", 1)
        assertTrue(plan("删除2月30日的睡眠").error)
    }

    @Test fun sleepCreateAndRead() {
        assertTrue(parse("昨晚十一点睡到今早七点") is CreateSleepRecord)
        assertTrue(plan("查看睡眠历史").message.contains("3 条"))
        assertEquals(listOf(1L), plan("看看出差的睡眠记录").ids)
    }

    @Test fun sleepEditScoreAndNote() {
        for (text in listOf("把昨晚睡眠评分改为5分", "修改当前睡眠评分为5分", "将昨晚睡眠质量改成五分")) {
            assertEquals(5, (edit(text) as VoiceRecordEdit.Sleep).item.qualityScore)
        }
        assertEquals("早睡很香", (edit("把当前睡眠备注改为早睡很香") as VoiceRecordEdit.Sleep).item.note)
        assertTrue(plan("修改睡眠评分为6分").error)
    }

    @Test fun stalePreviewNeverDeletesAnotherNight() {
        val preview = plan("删除当前的睡眠历史").preview()
        val changed = data.copy(sleepRecords = data.sleepRecords.filterNot { it.id == 3L })
        assertTrue(VoiceRecordCrudEngine.plan(preview, changed).error)
        val batch = plan("清空睡眠历史").preview()
        assertTrue(VoiceRecordCrudEngine.plan(batch, changed).error)
    }

    @Test fun currentTabSelectsOnlyBusinessModules() {
        for (tab in listOf(VoiceNavTarget.SLEEP, VoiceNavTarget.FINANCE, VoiceNavTarget.TODO,
            VoiceNavTarget.TRACKERS, VoiceNavTarget.VAULT)) {
            assertEquals(tab, request("删除当前这条", tab).module)
            assertEquals(RecordTargetScope.LATEST, request("删除最新一条记录", tab).targetScope)
            assertEquals(RecordTargetScope.ALL, request("清空当前历史", tab).targetScope)
            assertEquals(VoiceNavTarget.SLEEP, request("删除睡眠历史", tab).module)
        }
        assertTrue(parse("删除当前这条") is Unrecognized)
        assertTrue(parse("清空当前记录", VoiceNavTarget.SETTINGS) is Unrecognized)
    }

    @Test fun todoCreateAndSearch() {
        assertTrue(parse("明天早上八点提醒我买菜") is CreateTodo)
        assertEquals(listOf(1L), plan("查询买牛奶的待办事项").ids)
        assertEquals(2, plan("查看已完成任务").ids.size)
    }

    @Test fun todoFields() {
        fun todo(s: String) = (edit(s) as VoiceRecordEdit.Todo).item
        assertEquals("买面包", todo("把待办买牛奶标题改为买面包").title)
        assertEquals(TodoPriority.HIGH, todo("修改买牛奶任务优先级为高").priority)
        assertEquals(RepeatRule.WEEKDAYS, todo("把待办买牛奶重复规则改成工作日").repeatRule)
        assertEquals("低脂", todo("更新待办买牛奶备注为低脂").notes)
    }

    @Test fun todoSingleAndCompletedDeletes() {
        deletion("删除待办买牛奶", 1)
        deletion("删除最新日程", 3)
        deletion("清空已完成待办", 3, 2)
        deletion("清空已完成", 3, 2)
        deletion("删除已完成待办", 3, 2)
        deletion("清空全部待办", 3, 2, 1)
    }

    @Test fun financeCreateTransferAndSearch() {
        assertEquals(3800L, (parse("午饭花了38元") as CreateTransaction).amountCents)
        assertEquals(TransactionType.TRANSFER, (parse("从微信零钱转500元到支付宝") as CreateTransaction).type)
        assertTrue(plan("查询餐饮流水").message.contains("¥38"))
        assertEquals(listOf(1L), plan("查看消费").ids)
        assertEquals(listOf(2L), plan("查找今天的收入").ids)
    }

    @Test fun transactionFieldsAndInvalidAmounts() {
        fun tx(s: String) = (edit(s) as VoiceRecordEdit.Transaction).item
        assertEquals(3950L, tx("修改午饭流水金额为39.50元").amountCents)
        assertEquals("交通", tx("把昨天的账单分类改为交通").category)
        assertEquals("返款", tx("更新最近流水备注为返款").note)
        assertTrue(plan("把流水金额改成0元").error)
        assertTrue(plan("把流水金额改成3.456元").error)
    }

    @Test fun transactionsDelete() {
        deletion("撤销上一笔流水", 2)
        deletion("删除午饭流水", 1)
        deletion("删除昨天的记账记录", 1)
        deletion("清空所有流水", 2, 1)
    }

    @Test fun accountCrudIsSeparateFromTransactions() {
        assertTrue(parse("新建账户招商储蓄卡余额300元") is CreateAccount)
        assertEquals(RecordSubTarget.ACCOUNT, request("查看微信零钱").subTarget)
        assertEquals(RecordSubTarget.DEFAULT, request("查询支付宝流水").subTarget)
        assertEquals("日用", (edit("把支付宝账户改名为日用") as VoiceRecordEdit.Account).item.name)
        assertEquals(5600L, (edit("修改微信零钱余额为五十六元") as VoiceRecordEdit.Account).item.balanceCents)
        deletion("删除支付宝账户", 2)
        deletion("把微信零钱删掉", 1)
    }

    @Test fun trackerTableCreateAndChange() {
        assertTrue(parse("新建自定义记录表跳绳") is CreateCustomTracker)
        fun table(s: String) = (edit(s) as VoiceRecordEdit.Table).item
        assertEquals("长跑", table("将跑步记录表改名为长跑").name)
        assertEquals("户外", table("修改跑步打卡表描述为户外").description)
        assertEquals("米", table("更新跑步自定义表单位为米").unit)
        assertEquals(listOf(10L), plan("搜索跑步记录表").ids)
    }

    @Test fun deletingTableIncludesCascadedEntries() {
        val text = "删除跑步记录表"
        deletion(text, 10)
        val preview = plan(text).preview()
        assertEquals(listOf(1L, 2L), preview.previewChildren)
        assertTrue(preview.summaryDetail.contains("同时删除 2 条打卡"))
        assertTrue(VoiceRecordCrudEngine.plan(preview, data.copy(customTrackerEntries = emptyList())).error)
    }

    @Test fun trackerLogAndQueryByAlias() {
        assertTrue(parse("昨天晨跑五公里") is LogCustomTracker)
        assertEquals(listOf(2L, 1L), plan("查看晨跑历史").ids)
        assertEquals(listOf(3L), plan("查看今天喝水打卡记录").ids)
    }

    @Test fun trackerEntryEdits() {
        fun entry(s: String) = (edit(s) as VoiceRecordEdit.Entry).item
        assertEquals(3, entry("修改今天喝水打卡记录次数为三次").count)
        assertEquals(5.5, entry("把昨天晨跑记录数值改为5.5公里").numericValue!!, 0.001)
        assertEquals("公园", entry("把最近跑步打卡备注改为公园").note)
        assertTrue(plan("修改今天喝水打卡记录次数为0次").error)
    }

    @Test fun trackerEntryDeletesStayInsideTable() {
        deletion("删除跑步最近一条打卡记录", 2)
        deletion("删掉昨天的晨跑记录", 1)
        deletion("清空跑步打卡历史", 2, 1)
        deletion("删除12月31日的喝水记录条目", 3)
    }

    @Test fun vaultCreateReadDelete() {
        assertEquals("Abc#123", (parse("保存GitHub账号tom密码是Abc#123") as CreateVaultEntry).passwordPlain)
        assertEquals(listOf(9L), plan("查询 GitHub 密码").ids)
        assertEquals(listOf(9L), plan("查看密码库GitHub").ids)
        deletion("删除 GitHub 的密码", 9)
        deletion("移除GitHub凭证", 9)
        assertTrue(parse("GitHub密码是秘密") is Unrecognized)
    }

    @Test fun vaultEditsPreserveOtherFieldsAndNeverEchoSecrets() {
        val cmd = "把GitHub密码改成Abc#三块五;然后123"
        val password = (edit(cmd) as VoiceRecordEdit.Vault).item
        assertEquals("Abc#三块五;然后123", password.passwordPlain)
        assertEquals("tom", password.username)
        val account = (edit("修改密码本GitHub账号为alice") as VoiceRecordEdit.Vault).item
        assertEquals("alice", account.username)
        assertEquals("original-secret", account.passwordPlain)
        assertEquals("工作用", (edit("更新GitHub凭证备注为工作用") as VoiceRecordEdit.Vault).item.notes)
        for (text in listOf(cmd, "查看GitHub密码", "删除GitHub密码")) {
            val result = plan(text, true)
            val visible = result.message + result.intent.summaryTitle + result.intent.summaryDetail
            assertFalse(visible.contains("original-secret"))
            assertFalse(visible.contains("Abc#"))
        }
    }

    @Test fun lockedOrMissingPlaintextBlocksAllVaultEdits() {
        for (cmd in listOf("修改GitHub密码为new123", "把密码本GitHub账号改为alice", "把GitHub凭证备注改为测试")) {
            assertEquals("请先解锁密码本后再通过语音修改凭证", plan(cmd).message)
            assertTrue(plan(cmd).edits.isEmpty())
            val masked = data.copy(vaultEntries = listOf(data.vaultEntries.first().copy(passwordPlain = "")))
            assertTrue(VoiceRecordCrudEngine.plan(request(cmd), masked, true).error)
        }
    }
    @Test fun cloudContractsCoverAllModules() {
        val ctx = context.copy(activeTab = VoiceNavTarget.SLEEP)
        assertTrue(provider.buildSystemPrompt(ctx).contains("activeTab：SLEEP"))
        val json = """{"actions":[
            {"action":"manage_record","operation":"DELETE","target_scope":"LATEST"},
            {"action":"manage_record","operation":"DELETE","module":"TODO","target_scope":"ALL","query":"已完成"},
            {"action":"manage_record","operation":"EDIT","module":"FINANCE","sub_target":"ACCOUNT","query":"支付宝","field":"余额","replacement":"25元"},
            {"action":"manage_record","operation":"SEARCH","module":"FINANCE","query":"餐饮"},
            {"action":"manage_record","operation":"DELETE","module":"TRACKERS","sub_target":"TRACKER_TABLE","query":"喝水"},
            {"action":"manage_record","operation":"EDIT","module":"TRACKERS","sub_target":"TRACKER_ENTRY","target_scope":"MATCH","query":"昨天晨跑","replacement":"次数:3"},
            {"action":"manage_record","module":"VAULT","operation":"EDIT","query":"GitHub","field":"密码","replacement":"new-secret"}
        ]}"""
        val plans = provider.decodeJsonToActions(json, "测试", ctx).map {
            VoiceRecordCrudEngine.plan(it as ManageRecord, data, true, today, zone)
        }
        assertEquals(listOf(3L), plans[0].ids)
        assertEquals(listOf(3L, 2L), plans[1].ids)
        assertEquals(2500L, (plans[2].edits.single() as VoiceRecordEdit.Account).item.balanceCents)
        assertTrue(plans[3].message.contains("¥38"))
        assertEquals(listOf(11L), plans[4].ids)
        assertEquals(3, (plans[5].edits.single() as VoiceRecordEdit.Entry).item.count)
        assertFalse(plans[6].message.contains("new-secret"))
        assertEquals("new-secret", (plans[6].edits.single() as VoiceRecordEdit.Vault).item.passwordPlain)
    }

    @Test fun malformedCloudDeleteDoesNotDefaultToTodo() {
        for (bad in listOf(""""module":"OTHER"""", """"module":"SLEEP","target_scope":"BAD"""",
            """"module":"TODO","sub_target":"ACCOUNT"""")) {
            val json = """{"action":"manage_record","operation":"DELETE",$bad}"""
            assertTrue(provider.decodeJsonToActions(json, "删除记录").single() is Unrecognized)
        }
    }

    @Test fun multipleMatchesRequireExplicitScopeAndEmptyTargetsFail() {
        assertTrue(plan("删除待办已完成的不存在").error)
        assertTrue(plan("修改跑步记录次数为2次").error)
        assertEquals(2, plan("修改全部跑步记录次数为2次").edits.size)
        assertEquals(0, plan("查看不存在的待办").ids.size)
    }

    @Test fun credentialTextStaysLocalEvenWhenAiEnabled() = runBlocking {
        var calls = 0
        val router = VoiceActionRouter(OpenAiCompatibleIntentProvider { _, _, _ -> calls++; "[]" })
        val result = router.routeText("修改GitHub密码为abc123", VoiceApiConfig(enabled = true, apiKey = "test"),
            context, forceCloudAi = true)
        assertEquals(0, calls)
        assertTrue(result.intent is ManageRecord)
    }

    @Test fun tableQualifiedEntrySelectorsNeverDeleteTheTable() {
        for (text in listOf("删除跑步记录表最近一条", "删除跑步打卡表的最新一条记录",
            "删除跑步自定义表2026-12-31的记录", "把跑步记录表今天的打卡删掉")) {
            assertEquals(RecordSubTarget.TRACKER_ENTRY, request(text).subTarget)
            deletion(text, 2)
        }
        val text = "清空跑步记录表记录"
        assertEquals(RecordSubTarget.TRACKER_ENTRY, request(text).subTarget)
        deletion(text, 2, 1)
        assertEquals(RecordSubTarget.TRACKER_TABLE, request("删除跑步记录表").subTarget)
    }

    @Test fun clearAllBeforeModuleRetainsBatchScopeAndConfirmation() {
        deletion("全部清空睡眠历史", 3, 2, 1)
        deletion("全部清空跑步打卡记录", 2, 1)
    }
}
