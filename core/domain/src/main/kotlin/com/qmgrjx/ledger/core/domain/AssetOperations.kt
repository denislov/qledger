package com.qmgrjx.ledger.core.domain

import androidx.room.withTransaction
import com.qmgrjx.ledger.core.database.QLedgerDatabase
import com.qmgrjx.ledger.core.database.mapper.toDomain
import com.qmgrjx.ledger.core.database.mapper.toEntity
import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.AccountType
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.TermDeposit
import com.qmgrjx.ledger.core.model.Transaction
import com.qmgrjx.ledger.core.model.TransactionType
import com.qmgrjx.ledger.core.model.TransactionSource
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject

class AssetOperations @Inject constructor(
    private val db: QLedgerDatabase,
    private val ledger: LedgerEngine,
    private val clock: Clock,
) {
    fun today(): LocalDate = LocalDate.now(clock)

    private suspend fun current(expected: Account): Account {
        val account = db.accountDao().getById(expected.id)?.toDomain()
        require(account != null && !account.isArchived && account == expected) { "账户已变更，请刷新后重新确认" }
        return account
    }

    suspend fun setDeposit(expected: Account, deposit: TermDeposit?) = db.withTransaction {
        val bank = current(expected)
        require(bank.type == AccountType.BANK) { "请选择储蓄卡" }
        if (deposit != null) {
            require(bank.deposit == null) { "已有定期存款" }
            require(deposit.start <= today() && deposit.principal <= bank.balance) { "起存日不能晚于今天，本金不能超过账户余额" }
            require(db.transactionDao().countByDedupHash(depositKey(bank.id, deposit)) == 0) { "这笔存款已结算" }
        }
        db.accountDao().update(bank.copy(deposit = deposit).toEntity())
    }

    private fun depositKey(id: Long, terms: TermDeposit) =
        "asset-event:deposit:$id:${terms.start.toEpochDay()}:${terms.months}:${terms.principal.scaled}"

    suspend fun settleDeposit(expected: Account, ledgerId: Long) = db.withTransaction {
        val bank = current(expected)
        val terms = requireNotNull(bank.deposit) { "存款已结算或取消" }
        require(bank.type == AccountType.BANK && today() >= terms.maturity) { "定期存款尚未到期" }
        require(bank.balance >= terms.principal) { "账户余额已低于定期本金，请先核对" }
        // The principal was part of this account before registration. Never credit it a second time.
        db.accountDao().update(bank.copy(deposit = null).toEntity())
        post(bank, ledger.postingLedgerId(bank.id, ledgerId), TransactionType.INCOME, terms.interest,
            depositKey(bank.id, terms), "定期利息 · ${terms.start} 至 ${terms.maturity} · ${terms.rate}%")
    }

    suspend fun dispose(expected: Account, ledgerId: Long, proceeds: Money, targetId: Long?) = db.withTransaction {
        val asset = current(expected)
        require(asset.type == AccountType.FIXED_ASSET || asset.type == AccountType.VALUABLE) { "请选择可处置资产" }
        require(!asset.balance.isNegative && !proceeds.isNegative) { "估值和回款不能为负" }
        val key = "asset-event:disposal:${asset.id}"
        require(db.transactionDao().countByDedupHash(key) == 0) { "该资产已经处置" }
        val scope = ledger.postingLedgerId(asset.id, ledgerId)
        val time = clock.millis()
        val target = if (proceeds.isPositive) {
            val cash = db.accountDao().getById(requireNotNull(targetId) { "请选择回款账户" })?.toDomain()
            require(cash != null && cash.type in setOf(AccountType.CASH, AccountType.BANK, AccountType.E_WALLET) &&
                !cash.isArchived && cash.scopeLedgerId == asset.scopeLedgerId && cash.currencyCode == asset.currencyCode
            ) { "请选择同币种、同账本范围的收款账户" }
            cash.id
        } else null
        // Revalue to sale price, then transfer the proceeds. Neither step is ordinary income.
        val delta = proceeds - asset.balance
        if (!delta.isZero || target == null) {
            post(asset, scope, TransactionType.BALANCE_ADJUSTMENT, delta,
                if (target == null) key else "$key:value", if (target == null) "资产报废" else "处置估值调整", time)
        }
        if (target != null) post(asset, scope, TransactionType.TRANSFER, proceeds, key, "资产出售回款", time, target)
        db.accountDao().setArchived(asset.id, archived = true)
    }

    suspend fun syncIncome(expected: Account, ledgerId: Long, rows: List<WalletIncome>): Int = db.withTransaction {
        val wallet = current(expected)
        require(wallet.type == AccountType.E_WALLET && rows.size in 1..500) { "请选择电子钱包和有效的收益明细" }
        val scope = ledger.postingLedgerId(wallet.id, ledgerId)
        var added = 0
        for (row in rows) {
            require(row.day <= today()) { "收益日期不能晚于今天" }
            val key = "asset-event:yield:${wallet.id}:${row.reference}"
            val dao = db.transactionDao()
            val existing = dao.findIdByDedupHash(key)?.let { dao.getById(it)?.toDomain() }
            if (existing != null) {
                require(existing.accountId == wallet.id && existing.accountAmount == row.amount &&
                    Instant.ofEpochMilli(existing.occurredAtEpochMs).atZone(clock.zone).toLocalDate() == row.day
                ) { "流水号 ${row.reference} 的日期或金额与历史记录不一致" }
                continue
            }
            post(wallet, scope, TransactionType.INCOME, row.amount, key, "钱包收益 · ${row.reference}",
                row.day.atStartOfDay(clock.zone).toInstant().toEpochMilli())
            added++
        }
        added
    }

    private suspend fun post(
        account: Account, scope: Long, type: TransactionType, amount: Money, key: String, note: String,
        time: Long = clock.millis(), target: Long? = null,
    ) {
        val id = ledger.saveTransaction(Transaction(
            ledgerId = scope, type = type, accountId = account.id, targetAccountId = target,
            originalCurrency = account.currencyCode, originalAmount = amount, accountAmount = amount,
            targetAmount = amount.takeIf { target != null }, occurredAtEpochMs = time, dedupHash = key, note = note,
            source = if (key.startsWith("asset-event:yield:")) TransactionSource.BILL_IMPORT else TransactionSource.MANUAL,
        ))
        check(id > 0) { "该记录已入账" }
    }
}
