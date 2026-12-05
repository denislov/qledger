package com.qmgrjx.ledger.core.capture.privileged

import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.TransactionSource
import com.qmgrjx.ledger.core.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PrivilegedNotificationParserTest {

    @Test
    fun parsesDumpsysNotificationAndBankSms() {
        val sampleDumpsys = """
            NotificationRecord(0x1a2b3c: pkg=cmb.pb user=UserHandle{0} id=101 key=0|cmb.pb|101|null|10050)
              postTime=1796450000000
              extras={
                android.title=String (招商银行动账提醒)
                android.text=String (您尾号8848的招商银行信用卡消费人民币268.00元（山姆会员商店）)
              }
            NotificationRecord(0x4d5e6f: pkg=com.android.mms user=UserHandle{0} id=102 key=0|com.android.mms|102|null|10051)
              postTime=1796450060000
              extras={
                android.title=String (95588)
                android.text=String (【工商银行】验证码882134，切勿泄露)
              }
            NotificationRecord(0x7a8b9c: pkg=com.tencent.mm user=UserHandle{0} id=103 key=0|com.tencent.mm|103|null|10052)
              postTime=1796450120000
              extras={
                android.title=String (微信收款助手)
                android.text=String (微信支付收款50.00元)
              }
        """.trimIndent()

        val records = PrivilegedNotificationParser.parseDumpsysOutput(sampleDumpsys)
        assertEquals(3, records.size)

        val cmbDraft = PrivilegedNotificationParser.parseNotificationToDraft(records[0])
        assertNotNull(cmbDraft)
        assertEquals(TransactionType.EXPENSE.name, cmbDraft!!.typeName)
        assertEquals(Money.parse("268.00")!!.scaled, cmbDraft.amountScaled)
        assertEquals("山姆会员商店", cmbDraft.merchant)
        assertEquals("招行信用卡", cmbDraft.suggestedAccountHint)
        assertEquals(TransactionSource.SHIZUKU_ROOT.name, cmbDraft.sourceName)

        // OTP SMS must be ignored
        assertNull(PrivilegedNotificationParser.parseNotificationToDraft(records[1]))

        // WeChat income notification
        val wxIncome = PrivilegedNotificationParser.parseNotificationToDraft(records[2])
        assertNotNull(wxIncome)
        assertEquals(TransactionType.INCOME.name, wxIncome!!.typeName)
        assertEquals(Money.parse("50.00")!!.scaled, wxIncome.amountScaled)
        assertEquals("微信零钱", wxIncome.suggestedAccountHint)
    }
}
