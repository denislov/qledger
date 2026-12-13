package com.qmgrjx.ledger.core.model

import java.time.LocalDate
import java.time.MonthDay

fun validateCardTerms(card: Boolean, limit: Long, group: String, fee: Long?, day: String) {
    require(card || (group.isEmpty() && fee == null && day.isEmpty())) { "只有信用卡支持共享授信和年费" }
    require(group == group.trim() && group.length <= 32) { "授信组名最多 32 个字符，首尾不能有空格" }
    require(group.isEmpty() || limit > 0) { "加入授信组前请填写正数额度" }
    if (fee == null && day.isEmpty()) return
    require(fee != null && fee > 0) { "请填写大于零的年费" }
    require(runCatching { MonthDay.parse("--$day") }.isSuccess) { "年费日期请输入有效的 MM-DD" }
}

// MonthDay.atYear maps February 29 to February 28 in non-leap years.
fun AccountProfile.nextAnnualFeeDate(today: LocalDate): LocalDate? {
    if (annualFee == null) return null
    val day = MonthDay.parse("--$annualFeeDay")
    val date = day.atYear(today.year)
    return if (date < today) day.atYear(today.year + 1) else date
}

data class SharedCredit(val usage: LimitUsage, val cardCount: Int, val differentLimits: Boolean)

private data class GroupKey(val scope: Long?, val currency: String, val name: String)

/** Aggregate only for display. Statements, net worth and repayments remain per account. */
fun sharedCreditByAccount(accounts: List<Account>): Map<Long, SharedCredit> {
    val groups = accounts.filter { it.type == AccountType.CREDIT_CARD && it.profile.creditGroup.isNotBlank() }
        .groupBy { GroupKey(it.scopeLedgerId, it.currencyCode, it.profile.creditGroup) }
    return buildMap {
        for (cards in groups.values) {
            // Archiving does not settle a debt. Only active cards determine the current ceiling.
            val active = cards.filterNot { it.isArchived }
            val limit = active.minOfOrNull { it.creditLimit } ?: cards.minOf { it.creditLimit }
            val debt = cards.fold(0L) { used, card ->
                val balance = card.balance.scaled
                when {
                    balance >= 0L -> used
                    balance < used - Long.MAX_VALUE -> Long.MAX_VALUE
                    else -> used - balance
                }
            }
            val shared = SharedCredit(
                LimitUsage(Money(debt), limit, isRevolving = true),
                cards.size, active.any { it.creditLimit != limit },
            )
            cards.forEach { put(it.id, shared) }
        }
    }
}
