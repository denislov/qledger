package com.qmgrjx.ledger.core.capture

import com.qmgrjx.ledger.core.capture.accessibility.PaymentNodeTextParser
import com.qmgrjx.ledger.core.capture.ai.AiBookkeepingClient
import com.qmgrjx.ledger.core.capture.bill.BillImportParser
import com.qmgrjx.ledger.core.model.FlowType
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.TransactionSource
import com.qmgrjx.ledger.core.model.TransactionType
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class CaptureModuleTest {

    @Test
    fun parsesWeChatAndAlipayPaymentScreens() {
        val wxDraft = PaymentNodeTextParser.parse(
            packageName = "com.tencent.mm",
            nodeTexts = listOf("微信支付", "支付成功", "瑞幸咖啡", "¥19.90", "零钱", "完成"),
        )
        assertNotNull(wxDraft)
        assertEquals(Money.parse("19.90")!!.scaled, wxDraft!!.amountScaled)
        assertEquals("瑞幸咖啡", wxDraft.merchant)
        assertEquals("微信零钱", wxDraft.suggestedAccountHint)

        val alipayDraft = PaymentNodeTextParser.parse(
            packageName = "com.eg.android.AlipayGphone",
            nodeTexts = listOf("付款成功", "收款方", "盒马鲜生", "￥128.50", "招商银行信用卡"),
        )
        assertNotNull(alipayDraft)
        assertEquals(Money.parse("128.50")!!.scaled, alipayDraft!!.amountScaled)
        assertEquals("盒马鲜生", alipayDraft.merchant)
        assertEquals("招行信用卡", alipayDraft.suggestedAccountHint)
    }

    @Test
    fun parsesWeChatAndAlipayCsvStatements() {
        val wxCsv = """
            微信支付账单明细
            交易时间,交易类型,交易对方,商品,收/支,金额(元),支付方式,当前状态,交易单号,商户单号,备注
            2026-12-05 12:30:00,商户消费,星巴克,拿铁,支出,¥38.00,零钱,支付成功,42000012345,M001,/
            2026-12-05 15:00:00,转账,公司财务,报销,收入,¥200.00,零钱,已收钱,42000012346,M002,差旅
        """.trimIndent()

        val preview = BillImportParser.parseTableRows(BillImportParser.parseCsvRows(wxCsv))
        assertEquals("微信账单", preview.formatLabel)
        assertEquals(2, preview.drafts.size)
        assertEquals(TransactionType.EXPENSE.name, preview.drafts[0].typeName)
        assertEquals(Money.parse("38.00")!!.scaled, preview.drafts[0].amountScaled)
        assertEquals("星巴克", preview.drafts[0].merchant)
        assertEquals(TransactionType.INCOME.name, preview.drafts[1].typeName)
        assertEquals(Money.parse("200.00")!!.scaled, preview.drafts[1].amountScaled)
    }

    @Test
    fun parsesAiJsonArrayWithMarkdownFence() {
        val ai = AiBookkeepingClient(OkHttpClient(), Json { ignoreUnknownKeys = true; isLenient = true })
        val reply = """
            ```json
            [
              {"type":"EXPENSE","amount":45.5,"currency":"CNY","category":"餐饮","account":"支付宝","merchant":"麦当劳","note":"午餐","datetime":"2026-12-05 12:15"},
              {"type":"EXPENSE","amount":12,"currency":"CNY","category":"交通","account":"微信零钱","merchant":"地铁","note":"通勤","datetime":""}
            ]
            ```
        """.trimIndent()

        val drafts = ai.parseAiJsonToDrafts(reply, TransactionSource.AI_VOICE)
        assertEquals(2, drafts.size)
        assertEquals(Money.parse("45.50")!!.scaled, drafts[0].amountScaled)
        assertEquals("麦当劳", drafts[0].merchant)
        assertEquals("餐饮", drafts[0].suggestedCategoryHint)
        assertEquals(Money.parse("12.00")!!.scaled, drafts[1].amountScaled)
    }

    @Test
    fun semanticCategoryInferenceMatchesChineseMerchants() {
        assertEquals("餐饮", CapturePipeline.inferSemanticCategoryName("美团外卖 瑞幸咖啡", FlowType.EXPENSE))
        assertEquals("交通", CapturePipeline.inferSemanticCategoryName("滴滴出行 高德打车", FlowType.EXPENSE))
        assertEquals("工资", CapturePipeline.inferSemanticCategoryName("12月基本工资发放", FlowType.INCOME))
    }
}
