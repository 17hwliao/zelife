package com.zelife.android.finance

import com.zelife.android.data.model.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class FinanceReportTest {

    private val zone = ZoneId.of("Asia/Shanghai")
    private val sampleAccounts = listOf(
        FinanceAccount(1L, "微信零钱", AccountType.WECHAT, 200_000L),
        FinanceAccount(2L, "支付宝", AccountType.ALIPAY, 500_000L),
        FinanceAccount(3L, "工资储蓄卡", AccountType.BANK, 1_000_000L)
    )

    @Test
    fun proprietaryReportExportAndLosslessReimportVerifyIntegrity() = runBlocking {
        val now = LocalDateTime.of(2026, 12, 7, 17, 0)
        val t1 = LocalDateTime.of(2026, 12, 6, 12, 30).atZone(zone).toInstant().toEpochMilli()
        val t2 = LocalDateTime.of(2026, 12, 7, 9, 0).atZone(zone).toInstant().toEpochMilli()
        val txs = listOf(
            FinanceTransaction(10L, TransactionType.EXPENSE, 3850L, "餐饮", 2L, null, "轻食午餐", t1),
            FinanceTransaction(11L, TransactionType.INCOME, 1250000L, "工资", 3L, null, "12月薪资", t2)
        )

        val exported = ZelifeFinanceReportCodec.exportReport(
            accounts = sampleAccounts,
            transactions = txs,
            monthlyBudgetCents = 350_000L,
            scope = ReportExportScope.CURRENT_MONTH,
            now = now,
            zoneId = zone
        )

        assertEquals(ZelifeFinanceReportCodec.FORMAT_ID, exported.formatVersion)
        assertTrue(exported.fileName.endsWith(".zelife.json"))
        assertEquals(2, exported.recordCount)
        assertEquals(3850L, exported.totalExpenseCents)
        assertEquals(1250000L, exported.totalIncomeCents)
        assertTrue(ZelifeFinanceReportCodec.verifyDigest(JSONObject(exported.jsonContent)))

        // Round-trip import into empty ledger -> READY & integrityVerified == true
        val importer = FinanceReportImporter()
        val analysis = importer.analyze(
            rawContent = exported.jsonContent,
            accounts = sampleAccounts,
            existingTransactions = emptyList(),
            voiceApiConfig = VoiceApiConfig(enabled = false),
            zoneId = zone
        )
        assertEquals(ImportReadiness.READY, analysis.readiness)
        assertEquals(true, analysis.integrityVerified)
        assertEquals(2, analysis.readyCount)

        // Tamper amount -> integrity check must fail and warn immediately
        val tamperedJson = exported.jsonContent.replace("3850", "9999")
        val tamperedAnalysis = importer.analyze(
            rawContent = tamperedJson,
            accounts = sampleAccounts,
            existingTransactions = emptyList(),
            voiceApiConfig = VoiceApiConfig(enabled = false),
            zoneId = zone
        )
        assertEquals(false, tamperedAnalysis.integrityVerified)
        assertTrue(tamperedAnalysis.issues.any { it.message.contains("完整性校验未通过") })
    }

    @Test
    fun csvImportDetectsMissingAccountAndQuickFixResolvesToReady() = runBlocking {
        val wechatStyleCsv = """
            微信支付账单明细
            ----------------------
            交易时间,交易类型,商品,收/支,金额(元),支付方式
            2026-12-06 12:15:00,餐饮,牛肉面,支出,¥28.50,支付宝
            2026-12-06 18:40:00,交通,地铁通勤,支出,¥6.00,未知卡片
        """.trimIndent()

        val importer = FinanceReportImporter()
        val initial = importer.analyze(
            rawContent = wechatStyleCsv,
            accounts = sampleAccounts,
            existingTransactions = emptyList(),
            voiceApiConfig = VoiceApiConfig(enabled = false),
            zoneId = zone
        )

        assertEquals(ImportReadiness.NEEDS_CLARIFICATION, initial.readiness)
        assertEquals(2, initial.drafts.size)
        assertEquals(1, initial.readyCount)
        assertEquals(1, initial.blockingCount)
        assertTrue(initial.drafts[1].missingFields.contains(ImportMissingField.ACCOUNT))
        assertTrue(initial.issues.any { it.message.contains("未匹配") })

        // Quick-fix missing account to 微信零钱 (id = 1L)
        val fixed = importer.applyQuickFixes(initial, fallbackAccountId = 1L, fallbackDateMillis = null)
        assertEquals(ImportReadiness.READY, fixed.readiness)
        assertEquals(2, fixed.readyCount)
        assertEquals(0, fixed.blockingCount)
    }

    @Test
    fun aiImportImmediatelySurfacesMissingFieldsFeedback() = runBlocking {
        val fakeAi = object : RemoteFinanceReportParser {
            override suspend fun parse(
                rawContent: String,
                accounts: List<FinanceAccount>,
                config: VoiceApiConfig
            ): Result<JSONObject> = Result.success(
                JSONObject(
                    """
                    {
                      "detected_format": "AI 银行短信账单",
                      "warnings": ["第2条缺少具体金额，请手动核实"],
                      "records": [
                        {
                          "line": 1,
                          "type": "EXPENSE",
                          "amount_yuan": 68.0,
                          "category": "餐饮",
                          "account_hint": "支付宝",
                          "occurred_at_iso": "2026-12-07T12:10:00",
                          "note": "团队聚餐AA"
                        },
                        {
                          "line": 2,
                          "type": "EXPENSE",
                          "amount_yuan": null,
                          "category": "购物",
                          "account_hint": null,
                          "occurred_at_iso": null,
                          "note": "买了几件日用品",
                          "missing_reason": "缺少金额、归属账户和交易日期"
                        }
                      ]
                    }
                    """.trimIndent()
                )
            )
        }

        val importer = FinanceReportImporter(remoteParser = fakeAi)
        val res = importer.analyze(
            rawContent = "团队聚餐68元支付宝；买了几件日用品",
            accounts = sampleAccounts,
            existingTransactions = emptyList(),
            voiceApiConfig = VoiceApiConfig(enabled = true, apiKey = "sk-test", llmModel = "gpt-4o-mini"),
            preferAi = true,
            zoneId = zone
        )

        assertTrue(res.sourceEngine.contains("云端 AI"))
        assertEquals(ImportReadiness.NEEDS_CLARIFICATION, res.readiness)
        assertEquals(1, res.readyCount)
        assertEquals(1, res.blockingCount)
        val second = res.drafts[1]
        assertTrue(second.missingFields.contains(ImportMissingField.AMOUNT))
        assertTrue(second.missingFields.contains(ImportMissingField.ACCOUNT))
        assertTrue(second.missingFields.contains(ImportMissingField.DATE))
        assertTrue(res.issues.any { it.message.contains("缺少金额") })
    }

    @Test
    fun emptyOrUnparseableInputIsBlockedWithClearGuidance() = runBlocking {
        val importer = FinanceReportImporter()
        val blocked = importer.analyze(
            rawContent = "今天天气真好，出去散了个步",
            accounts = sampleAccounts,
            existingTransactions = emptyList(),
            voiceApiConfig = VoiceApiConfig(enabled = false),
            zoneId = zone
        )
        assertEquals(ImportReadiness.BLOCKED, blocked.readiness)
        assertTrue(blocked.drafts.isEmpty())
        assertTrue(blocked.issues.isNotEmpty())
        assertTrue(blocked.issues.first().suggestion.contains("补充金额"))
    }

    @Test
    fun transferDraftWithoutDistinctTargetAccountIsBlocked() = runBlocking {
        val fakeAi = object : RemoteFinanceReportParser {
            override suspend fun parse(
                rawContent: String,
                accounts: List<FinanceAccount>,
                config: VoiceApiConfig
            ): Result<JSONObject> = Result.success(
                JSONObject(
                    """
                    {
                      "detected_format": "转账测试",
                      "warnings": [],
                      "records": [
                        {
                          "line": 1,
                          "type": "TRANSFER",
                          "amount_yuan": 500.0,
                          "category": "转账",
                          "account_hint": "微信零钱",
                          "to_account_hint": null,
                          "occurred_at_iso": "2026-12-07T12:00:00",
                          "note": "缺目标账户"
                        },
                        {
                          "line": 2,
                          "type": "TRANSFER",
                          "amount_yuan": 200.0,
                          "category": "转账",
                          "account_hint": "支付宝",
                          "to_account_hint": "支付宝",
                          "occurred_at_iso": "2026-12-07T12:05:00",
                          "note": "同账户转账"
                        },
                        {
                          "line": 3,
                          "type": "TRANSFER",
                          "amount_yuan": 300.0,
                          "category": "转账",
                          "account_hint": "微信零钱",
                          "to_account_hint": "支付宝",
                          "occurred_at_iso": "2026-12-07T12:10:00",
                          "note": "有效转账"
                        }
                      ]
                    }
                    """.trimIndent()
                )
            )
        }

        val importer = FinanceReportImporter(remoteParser = fakeAi)
        val res = importer.analyze(
            rawContent = "transfer test",
            accounts = sampleAccounts,
            existingTransactions = emptyList(),
            voiceApiConfig = VoiceApiConfig(enabled = true, apiKey = "sk-test", llmModel = "gpt-4o-mini"),
            preferAi = true,
            zoneId = zone
        )
        assertEquals(ImportReadiness.NEEDS_CLARIFICATION, res.readiness)
        assertEquals(1, res.readyCount)
        assertEquals(2, res.blockingCount)
        assertTrue(res.drafts[0].isBlocking && res.drafts[0].missingFields.contains(ImportMissingField.ACCOUNT))
        assertTrue(res.drafts[1].isBlocking && res.drafts[1].missingFields.contains(ImportMissingField.ACCOUNT))
        assertFalse(res.drafts[2].isBlocking)
    }

    @Test
    fun openAiFinanceReportParserExtractsFencedJsonWithProse() = runBlocking {
        val parser = OpenAiCompatibleFinanceReportParser { _, _, _ ->
            """
            解析结果如下：
            ```json
            {"detected_format":"测试","warnings":[],"records":[]}
            ```
            """.trimIndent()
        }
        val res = parser.parse(
            "test",
            sampleAccounts,
            VoiceApiConfig(enabled = true, apiKey = "sk-secret", baseUrl = "https://example.com/v1")
        )
        assertTrue(res.isSuccess)
        assertEquals("测试", res.getOrThrow().getString("detected_format"))
    }
}
