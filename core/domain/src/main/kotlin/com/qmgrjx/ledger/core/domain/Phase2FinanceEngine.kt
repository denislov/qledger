package com.qmgrjx.ledger.core.domain

import androidx.room.withTransaction
import com.qmgrjx.ledger.core.database.QLedgerDatabase
import com.qmgrjx.ledger.core.database.entity.DebtRecordEntity
import com.qmgrjx.ledger.core.database.entity.HoldingEntity
import com.qmgrjx.ledger.core.database.entity.NetWorthSnapshotEntity
import com.qmgrjx.ledger.core.database.mapper.toDomain
import com.qmgrjx.ledger.core.database.mapper.toEntity
import com.qmgrjx.ledger.core.datastore.UserPreferencesRepository
import com.qmgrjx.ledger.core.model.AccountType
import com.qmgrjx.ledger.core.model.Budget
import com.qmgrjx.ledger.core.model.CreditCardBillSummary
import com.qmgrjx.ledger.core.model.DebtDirection
import com.qmgrjx.ledger.core.model.DebtRecord
import com.qmgrjx.ledger.core.model.DebtStatus
import com.qmgrjx.ledger.core.model.Holding
import com.qmgrjx.ledger.core.model.InstallmentPlan
import com.qmgrjx.ledger.core.model.MarketType
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.NetWorthSnapshot
import com.qmgrjx.ledger.core.model.RecurrenceFrequency
import com.qmgrjx.ledger.core.model.RecurringRule
import com.qmgrjx.ledger.core.model.ReimbursementStatus
import com.qmgrjx.ledger.core.model.Transaction
import com.qmgrjx.ledger.core.model.TransactionDetail
import com.qmgrjx.ledger.core.model.TransactionSource
import com.qmgrjx.ledger.core.model.TransactionType
import com.qmgrjx.ledger.core.model.hasStatementCycle
import com.qmgrjx.ledger.core.network.FxRateProvider
import com.qmgrjx.ledger.core.network.QuoteRouter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Phase 2 Finance Engine:
 * - Credit card billing cycles & repayment
 * - Reimbursement settlement, refunds, debt tracking, installment plans
 * - Hierarchical budgets (with monthly rollover) & recurring rules
 * - Investment holdings (CN Stock/ETF/Fund/Crypto) + live quote & FX sync
 * - Historical net worth snapshots
 */
@Singleton
class Phase2FinanceEngine @Inject constructor(
    private val db: QLedgerDatabase,
    private val ledgerEngine: LedgerEngine,
    private val prefsRepo: UserPreferencesRepository,
    private val fxRateProvider: FxRateProvider,
    private val quoteRouter: QuoteRouter,
) {
    private companion object {
        /** Two billing cycles plus slack; a statement never needs deeper history. */
        const val CARD_STATEMENT_WINDOW_MS = 75L * 24 * 60 * 60 * 1000
    }

    // --- Observations ---

    fun observeHoldings(): Flow<List<Holding>> =
        db.holdingDao().observeAll().map { list -> list.map { it.toDomain() } }

    fun observeBudgets(ledgerId: Long): Flow<List<Budget>> =
        db.budgetDao().observeByLedger(ledgerId).map { list -> list.map { it.toDomain() } }

    fun observeRecurringRules(): Flow<List<RecurringRule>> =
        db.recurringRuleDao().observeAll().map { list -> list.map { it.toDomain() } }

    fun observeDebts(): Flow<List<DebtRecord>> =
        db.debtRecordDao().observeAll().map { list -> list.map { it.toDomain() } }

    fun observeInstallmentPlans(): Flow<List<InstallmentPlan>> =
        db.installmentPlanDao().observeAll().map { list -> list.map { it.toDomain() } }

    fun observeNetWorthSnapshots(): Flow<List<NetWorthSnapshot>> =
        db.netWorthSnapshotDao().observeAll().map { list -> list.map { it.toDomain() } }

    fun observeAllTransactionsWithDetails(): Flow<List<TransactionDetail>> = combine(
        db.transactionDao().observeAll(),
        ledgerEngine.observeLedgers(),
        ledgerEngine.observeAccounts(),
        ledgerEngine.observeCategories(),
    ) { rows, ledgers, accounts, categories ->
        val ledgerMap = ledgers.associateBy { it.id }
        val accountMap = accounts.associateBy { it.id }
        val categoryMap = categories.associateBy { it.id }
        rows.map { row ->
            val tx = row.transaction.toDomain()
            val cat = tx.categoryId?.let { categoryMap[it] }
            val parent = cat?.parentId?.let { categoryMap[it] }
            TransactionDetail(
                transaction = tx,
                ledger = ledgerMap[tx.ledgerId],
                account = accountMap[tx.accountId],
                targetAccount = tx.targetAccountId?.let { accountMap[it] },
                category = cat,
                parentCategory = parent,
                tags = row.tags.map { it.toDomain() },
            )
        }
    }

    fun observePendingReimbursements(): Flow<List<TransactionDetail>> = combine(
        db.transactionDao().observePendingReimbursements(),
        ledgerEngine.observeLedgers(),
        ledgerEngine.observeAccounts(),
        ledgerEngine.observeCategories(),
    ) { rows, ledgers, accounts, categories ->
        val ledgerMap = ledgers.associateBy { it.id }
        val accountMap = accounts.associateBy { it.id }
        val categoryMap = categories.associateBy { it.id }
        rows.map { row ->
            val tx = row.transaction.toDomain()
            val cat = tx.categoryId?.let { categoryMap[it] }
            TransactionDetail(
                transaction = tx,
                ledger = ledgerMap[tx.ledgerId],
                account = accountMap[tx.accountId],
                targetAccount = null,
                category = cat,
                parentCategory = cat?.parentId?.let { categoryMap[it] },
                tags = row.tags.map { it.toDomain() },
            )
        }
    }

    /**
     * Credit-card statements.
     *
     * Each statement only looks back two billing cycles, so the query is bounded to the cards
     * in question plus a time window. The previous version observed the entire ledger (with all
     * tag joins) and then re-scanned it once per card on every single transaction change.
     */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun observeCreditCardBills(): Flow<List<CreditCardBillSummary>> =
        ledgerEngine.observeAccounts().flatMapLatest { accounts ->
            val cards = accounts.filter { it.type.hasStatementCycle && !it.isArchived }
            if (cards.isEmpty()) {
                flowOf(emptyList())
            } else {
                val sinceMs = System.currentTimeMillis() - CARD_STATEMENT_WINDOW_MS
                db.transactionDao()
                    .observeForAccountsSince(cards.map { it.id }, sinceMs)
                    .map { rows ->
                        val txs = rows.map { it.transaction.toDomain() }
                        val today = LocalDate.now()
                        cards.map { card -> CreditCardBillCalculator.calculate(card, txs, today) }
                    }
            }
        }

    fun observeAccountCreditBill(accountId: Long): Flow<CreditCardBillSummary?> =
        ledgerEngine.observeAccount(accountId).flatMapLatest { account ->
            if (account == null || account.isArchived || !account.type.hasStatementCycle) {
                flowOf(null)
            } else {
                val sinceMs = System.currentTimeMillis() - CARD_STATEMENT_WINDOW_MS
                db.transactionDao().observeForAccountsSince(listOf(accountId), sinceMs).map { rows ->
                    CreditCardBillCalculator.calculate(account, rows.map { it.transaction.toDomain() }, LocalDate.now())
                }
            }
        }

    // --- Credit Card Repayment ---

    suspend fun repayCreditCard(
        fromAccountId: Long,
        creditCardAccountId: Long,
        amount: Money,
        ledgerId: Long,
        note: String = "信用卡还款",
    ) {
        if (!amount.isPositive) return
        val fromAcc = db.accountDao().getById(fromAccountId)?.toDomain() ?: return
        val cardAcc = db.accountDao().getById(creditCardAccountId)?.toDomain() ?: return
        val fxRates = db.fxRateDao().observeAll().first().map { it.toDomain() }
        val targetAmount = FxConverter.convert(amount, fromAcc.currencyCode, cardAcc.currencyCode, fxRates)

        ledgerEngine.saveTransaction(
            Transaction(
                ledgerId = ledgerEngine.postingLedgerId(creditCardAccountId, ledgerId),
                type = TransactionType.REPAYMENT,
                accountId = fromAccountId,
                targetAccountId = creditCardAccountId,
                originalAmount = amount,
                originalCurrency = fromAcc.currencyCode,
                accountAmount = amount,
                targetAmount = targetAmount,
                occurredAtEpochMs = System.currentTimeMillis(),
                note = note,
            ),
        )
        captureTodayNetWorthSnapshot()
    }

    // --- Reimbursements & Refunds ---

    suspend fun settleReimbursements(
        expenseIds: List<Long>,
        receiveAccountId: Long,
        receivedAmount: Money,
        ledgerId: Long,
        note: String = "报销到账",
    ) {
        if (expenseIds.isEmpty() || !receivedAmount.isPositive) return
        db.withTransaction {
            val receiveAcc = db.accountDao().getById(receiveAccountId)?.toDomain() ?: return@withTransaction
            ledgerEngine.saveTransaction(
                Transaction(
                    ledgerId = ledgerId,
                    type = TransactionType.REIMBURSE_SETTLE,
                    accountId = receiveAccountId,
                    originalAmount = receivedAmount,
                    originalCurrency = receiveAcc.currencyCode,
                    accountAmount = receivedAmount,
                    occurredAtEpochMs = System.currentTimeMillis(),
                    linkedTransactionId = expenseIds.first(),
                    reimbursementStatus = ReimbursementStatus.SETTLED,
                    note = note,
                ),
            )
            expenseIds.forEach { id ->
                db.transactionDao().updateReimbursementStatus(id, ReimbursementStatus.SETTLED.name)
            }
        }
        captureTodayNetWorthSnapshot()
    }

    suspend fun postRefund(
        originalTransactionId: Long,
        refundAmount: Money,
        note: String = "消费退款",
    ): Result<Long> = runCatching {
        require(refundAmount.isPositive) { "退款金额必须大于 0" }
        db.withTransaction {
            val transactionDao = db.transactionDao()
            val original = checkNotNull(transactionDao.getById(originalTransactionId)?.toDomain()) {
                "原消费记录不存在"
            }
            require(TransactionClassifier.isExpense(original.type) && original.originalAmount.isPositive) {
                "请选择可退款的消费记录"
            }
            require(refundAmount <= original.originalAmount) { "退款金额不能超过原消费金额" }
            val accountRefund = Money.fromBigDecimal(
                refundAmount.toBigDecimal().multiply(original.accountAmount.toBigDecimal())
                    .divide(original.originalAmount.toBigDecimal(), Money.SCALE, RoundingMode.HALF_UP),
            )
            require(accountRefund.isPositive) { "折算后的退款金额必须大于 0" }
            val alreadyRefunded = Money(transactionDao.getRefundedScaledFor(originalTransactionId))
            require(accountRefund <= original.accountAmount - alreadyRefunded) {
                "累计退款金额不能超过原消费金额"
            }

            val id = ledgerEngine.saveTransaction(
                Transaction(
                    ledgerId = original.ledgerId,
                    type = TransactionType.REFUND,
                    accountId = original.accountId,
                    categoryId = original.categoryId,
                    originalAmount = refundAmount,
                    originalCurrency = original.originalCurrency,
                    exchangeRate = original.exchangeRate,
                    accountAmount = accountRefund,
                    occurredAtEpochMs = System.currentTimeMillis(),
                    linkedTransactionId = originalTransactionId,
                    merchant = original.merchant,
                    note = note.ifBlank { "退款：${original.note}" },
                ),
            )
            captureTodayNetWorthSnapshot()
            id
        }
    }.onFailure {
        if (it is CancellationException) throw it
    }

    // --- Debt Tracking ---

    suspend fun createDebt(
        direction: DebtDirection,
        counterparty: String,
        accountId: Long,
        ledgerId: Long,
        principal: Money,
        dueEpochDay: Long?,
        note: String = "",
    ) {
        if (!principal.isPositive || counterparty.isBlank()) return
        db.withTransaction {
            val account = db.accountDao().getById(accountId)?.toDomain() ?: return@withTransaction
            val now = System.currentTimeMillis()
            db.debtRecordDao().insert(
                DebtRecordEntity(
                    ledgerId = ledgerId,
                    direction = direction.name,
                    counterparty = counterparty.trim(),
                    accountId = accountId,
                    currencyCode = account.currencyCode,
                    principalScaled = principal.scaled,
                    repaidScaled = 0L,
                    occurredAtEpochMs = now,
                    dueEpochDay = dueEpochDay,
                    status = DebtStatus.OPEN.name,
                    note = note.trim(),
                ),
            )
            // Reflect immediate cashflow on the selected account
            val delta = when (direction) {
                DebtDirection.LENT_OUT -> -principal
                DebtDirection.BORROWED_IN -> principal
            }
            ledgerEngine.adjustAccountBalance(accountId, delta)
            db.transactionDao().insert(
                Transaction(
                    ledgerId = ledgerId,
                    type = if (direction == DebtDirection.LENT_OUT) TransactionType.LOAN_OUT else TransactionType.LOAN_IN,
                    accountId = accountId,
                    originalAmount = principal,
                    originalCurrency = account.currencyCode,
                    accountAmount = principal,
                    occurredAtEpochMs = now,
                    merchant = counterparty.trim(),
                    note = note.ifBlank { "${direction.displayNameZh} · ${counterparty.trim()}" },
                ).toEntity(),
            )
        }
        captureTodayNetWorthSnapshot()
    }

    suspend fun recordDebtRepayment(
        debtId: Long,
        repayAmount: Money,
        accountId: Long,
    ) {
        if (!repayAmount.isPositive) return
        db.withTransaction {
            val debt = db.debtRecordDao().getById(debtId)?.toDomain() ?: return@withTransaction
            val clamped = if (repayAmount > debt.remainingAmount) debt.remainingAmount else repayAmount
            if (!clamped.isPositive) return@withTransaction

            val newRepaid = debt.repaidAmount + clamped
            val newStatus = if (newRepaid >= debt.principal) DebtStatus.SETTLED else DebtStatus.OPEN
            db.debtRecordDao().update(
                debt.copy(repaidAmount = newRepaid, status = newStatus).toEntity(),
            )

            // Lent out repaid -> cash comes back (+); Borrowed repaid -> cash goes out (-)
            val delta = when (debt.direction) {
                DebtDirection.LENT_OUT -> clamped
                DebtDirection.BORROWED_IN -> -clamped
            }
            ledgerEngine.adjustAccountBalance(accountId, delta)
            db.transactionDao().insert(
                Transaction(
                    ledgerId = debt.ledgerId,
                    type = if (debt.direction == DebtDirection.LENT_OUT) {
                        TransactionType.LOAN_COLLECT
                    } else {
                        TransactionType.LOAN_REPAY
                    },
                    accountId = accountId,
                    originalAmount = clamped,
                    originalCurrency = debt.currencyCode,
                    accountAmount = clamped,
                    occurredAtEpochMs = System.currentTimeMillis(),
                    merchant = debt.counterparty,
                    note = if (debt.direction == DebtDirection.LENT_OUT) "收回借款 · ${debt.counterparty}" else "归还借款 · ${debt.counterparty}",
                ).toEntity(),
            )
        }
        captureTodayNetWorthSnapshot()
    }

    // --- Installment Plans ---

    suspend fun createInstallmentPlan(plan: InstallmentPlan): Long {
        val id = db.installmentPlanDao().insert(plan.toEntity())
        return id
    }

    suspend fun postNextInstallmentPeriod(planId: Long): Boolean {
        var posted = false
        db.withTransaction {
            val plan = db.installmentPlanDao().getById(planId)?.toDomain() ?: return@withTransaction
            if (plan.isCompleted) return@withTransaction

            val nextPeriodIndex = plan.completedPeriods + 1
            val acc = db.accountDao().getById(plan.accountId)?.toDomain() ?: return@withTransaction

            ledgerEngine.saveTransaction(
                Transaction(
                    ledgerId = plan.ledgerId,
                    type = TransactionType.INSTALLMENT_PAY,
                    accountId = plan.accountId,
                    categoryId = plan.categoryId,
                    originalAmount = plan.perPeriodPrincipal,
                    originalCurrency = acc.currencyCode,
                    accountAmount = plan.perPeriodPrincipal,
                    feeAmount = plan.feePerPeriod,
                    occurredAtEpochMs = System.currentTimeMillis(),
                    note = "${plan.title}（第 $nextPeriodIndex/${plan.totalPeriods} 期）",
                    source = TransactionSource.RECURRING,
                ),
            )

            val nextDue = LocalDate.ofEpochDay(plan.nextDueEpochDay).plusMonths(1).toEpochDay()
            db.installmentPlanDao().update(
                plan.copy(
                    completedPeriods = nextPeriodIndex,
                    nextDueEpochDay = nextDue,
                ).toEntity(),
            )
            posted = true
        }
        if (posted) captureTodayNetWorthSnapshot()
        return posted
    }

    suspend fun deleteInstallmentPlan(id: Long) {
        db.installmentPlanDao().deleteById(id)
    }

    // --- Budgets ---

    suspend fun saveBudget(budget: Budget): Long =
        if (budget.id > 0L) {
            db.budgetDao().update(budget.toEntity())
            budget.id
        } else {
            db.budgetDao().insert(budget.toEntity())
        }

    suspend fun deleteBudget(id: Long) = db.budgetDao().deleteById(id)

    // --- Recurring Rules ---

    suspend fun saveRecurringRule(rule: RecurringRule): Long =
        if (rule.id > 0L) {
            db.recurringRuleDao().update(rule.toEntity())
            rule.id
        } else {
            db.recurringRuleDao().insert(rule.toEntity())
        }

    suspend fun toggleRecurringRule(id: Long, enabled: Boolean) {
        val existing = db.recurringRuleDao().getById(id) ?: return
        db.recurringRuleDao().update(existing.copy(isEnabled = enabled))
    }

    suspend fun deleteRecurringRule(id: Long) = db.recurringRuleDao().deleteById(id)

    suspend fun runRecurringRuleNow(ruleId: Long) {
        db.withTransaction {
            val rule = db.recurringRuleDao().getById(ruleId)?.toDomain() ?: return@withTransaction
            executeRecurringRule(rule)
        }
        captureTodayNetWorthSnapshot()
    }

    suspend fun processDueAutomation(today: LocalDate = LocalDate.now()): Int {
        val todayDay = today.toEpochDay()
        var executed = 0

        val dueRules = db.recurringRuleDao().getDueAutoRules(todayDay)
        for (entity in dueRules) {
            db.withTransaction {
                executeRecurringRule(entity.toDomain())
            }
            executed++
        }

        val duePlans = db.installmentPlanDao().getDuePlans(todayDay)
        for (plan in duePlans) {
            if (postNextInstallmentPeriod(plan.id)) executed++
        }

        captureTodayNetWorthSnapshot()
        return executed
    }

    private suspend fun executeRecurringRule(rule: RecurringRule) {
        ledgerEngine.saveTransaction(
            Transaction(
                ledgerId = rule.ledgerId,
                type = rule.type,
                accountId = rule.accountId,
                targetAccountId = rule.targetAccountId,
                categoryId = rule.categoryId,
                originalAmount = rule.amount,
                originalCurrency = rule.currencyCode,
                accountAmount = rule.amount,
                targetAmount = if (rule.type == TransactionType.TRANSFER) rule.amount else null,
                occurredAtEpochMs = System.currentTimeMillis(),
                note = rule.note.ifBlank { "[周期] ${rule.name}" },
                source = TransactionSource.RECURRING,
            ),
        )
        val currentNext = LocalDate.ofEpochDay(rule.nextRunEpochDay)
        val updatedNext = when (rule.frequency) {
            RecurrenceFrequency.DAILY -> currentNext.plusDays(1)
            RecurrenceFrequency.WEEKLY -> currentNext.plusWeeks(1)
            RecurrenceFrequency.MONTHLY -> currentNext.plusMonths(1)
            RecurrenceFrequency.YEARLY -> currentNext.plusYears(1)
        }
        db.recurringRuleDao().update(rule.copy(nextRunEpochDay = updatedNext.toEpochDay()).toEntity())
    }

    // --- Investment Holdings & Live Quotes / FX ---

    suspend fun buyHolding(
        investmentAccountId: Long,
        marketType: MarketType,
        symbol: String,
        name: String,
        sharesDecimal: String,
        unitPriceDecimal: String,
        currencyCode: String = marketType.defaultCurrency,
        deductCashAccountId: Long? = null,
        ledgerId: Long = 1L,
    ) {
        val addedShares = sharesDecimal.toBigDecimalOrNull() ?: return
        val unitPrice = unitPriceDecimal.toBigDecimalOrNull() ?: return
        if (addedShares <= BigDecimal.ZERO || unitPrice <= BigDecimal.ZERO) return

        val cleanSymbol = symbol.trim().uppercase()
        db.withTransaction {
            val existing = db.holdingDao().findByAccountAndSymbol(investmentAccountId, cleanSymbol, marketType.name)?.toDomain()
            if (existing != null) {
                val oldShares = existing.shares
                val newShares = oldShares.add(addedShares)
                val totalCost = oldShares.multiply(existing.avgCost).add(addedShares.multiply(unitPrice))
                val newAvgCost = totalCost.divide(newShares, 6, RoundingMode.HALF_UP)
                db.holdingDao().update(
                    existing.copy(
                        name = name.ifBlank { existing.name },
                        sharesDecimal = newShares.stripTrailingZeros().toPlainString(),
                        avgCostDecimal = newAvgCost.stripTrailingZeros().toPlainString(),
                        latestPriceDecimal = unitPrice.stripTrailingZeros().toPlainString(),
                        priceUpdatedAtMs = System.currentTimeMillis(),
                    ).toEntity(),
                )
            } else {
                db.holdingDao().insert(
                    HoldingEntity(
                        accountId = investmentAccountId,
                        marketType = marketType.name,
                        symbol = cleanSymbol,
                        name = name.trim().ifBlank { cleanSymbol },
                        sharesDecimal = addedShares.stripTrailingZeros().toPlainString(),
                        avgCostDecimal = unitPrice.stripTrailingZeros().toPlainString(),
                        currencyCode = currencyCode.uppercase(),
                        latestPriceDecimal = unitPrice.stripTrailingZeros().toPlainString(),
                        totalDividendsScaled = 0L,
                        priceUpdatedAtMs = System.currentTimeMillis(),
                    ),
                )
            }

            if (deductCashAccountId != null) {
                val tradeValue = Money.fromBigDecimal(addedShares.multiply(unitPrice))
                val fxRates = db.fxRateDao().observeAll().first().map { it.toDomain() }
                val cashAcc = db.accountDao().getById(deductCashAccountId)?.toDomain()
                if (cashAcc != null) {
                    val deductAmount = FxConverter.convert(tradeValue, currencyCode, cashAcc.currencyCode, fxRates)
                    ledgerEngine.adjustAccountBalance(deductCashAccountId, -deductAmount)
                    db.transactionDao().insert(
                        Transaction(
                            ledgerId = ledgerId,
                            type = TransactionType.INVESTMENT_BUY,
                            accountId = deductCashAccountId,
                            targetAccountId = investmentAccountId,
                            originalAmount = tradeValue,
                            originalCurrency = currencyCode.uppercase(),
                            accountAmount = deductAmount,
                            occurredAtEpochMs = System.currentTimeMillis(),
                            note = "买入 ${name.ifBlank { cleanSymbol }} × $sharesDecimal",
                        ).toEntity(),
                    )
                }
            }
        }
        captureTodayNetWorthSnapshot()
    }

    suspend fun sellHolding(
        holdingId: Long,
        sharesToSellDecimal: String,
        unitPriceDecimal: String,
        creditCashAccountId: Long? = null,
        ledgerId: Long = 1L,
    ) {
        val sellShares = sharesToSellDecimal.toBigDecimalOrNull() ?: return
        val sellPrice = unitPriceDecimal.toBigDecimalOrNull() ?: return
        if (sellShares <= BigDecimal.ZERO || sellPrice <= BigDecimal.ZERO) return

        db.withTransaction {
            val holding = db.holdingDao().getById(holdingId)?.toDomain() ?: return@withTransaction
            val actualSell = sellShares.min(holding.shares)
            val remaining = holding.shares.subtract(actualSell)

            if (remaining.compareTo(BigDecimal.ZERO) <= 0) {
                db.holdingDao().deleteById(holdingId)
            } else {
                db.holdingDao().update(
                    holding.copy(
                        sharesDecimal = remaining.stripTrailingZeros().toPlainString(),
                        latestPriceDecimal = sellPrice.stripTrailingZeros().toPlainString(),
                        priceUpdatedAtMs = System.currentTimeMillis(),
                    ).toEntity(),
                )
            }

            if (creditCashAccountId != null) {
                val proceeds = Money.fromBigDecimal(actualSell.multiply(sellPrice))
                val fxRates = db.fxRateDao().observeAll().first().map { it.toDomain() }
                val cashAcc = db.accountDao().getById(creditCashAccountId)?.toDomain()
                if (cashAcc != null) {
                    val creditAmount = FxConverter.convert(proceeds, holding.currencyCode, cashAcc.currencyCode, fxRates)
                    ledgerEngine.adjustAccountBalance(creditCashAccountId, creditAmount)
                    db.transactionDao().insert(
                        Transaction(
                            ledgerId = ledgerId,
                            type = TransactionType.INVESTMENT_SELL,
                            accountId = creditCashAccountId,
                            originalAmount = proceeds,
                            originalCurrency = holding.currencyCode,
                            accountAmount = creditAmount,
                            occurredAtEpochMs = System.currentTimeMillis(),
                            note = "卖出 ${holding.name} × ${actualSell.stripTrailingZeros().toPlainString()}",
                        ).toEntity(),
                    )
                }
            }
        }
        captureTodayNetWorthSnapshot()
    }

    suspend fun recordDividend(
        holdingId: Long,
        dividendAmount: Money,
        creditCashAccountId: Long? = null,
        ledgerId: Long = 1L,
    ) {
        if (!dividendAmount.isPositive) return
        db.withTransaction {
            val holding = db.holdingDao().getById(holdingId)?.toDomain() ?: return@withTransaction
            db.holdingDao().update(
                holding.copy(totalDividends = holding.totalDividends + dividendAmount).toEntity(),
            )
            if (creditCashAccountId != null) {
                val fxRates = db.fxRateDao().observeAll().first().map { it.toDomain() }
                val cashAcc = db.accountDao().getById(creditCashAccountId)?.toDomain()
                if (cashAcc != null) {
                    val creditAmount = FxConverter.convert(dividendAmount, holding.currencyCode, cashAcc.currencyCode, fxRates)
                    ledgerEngine.adjustAccountBalance(creditCashAccountId, creditAmount)
                    db.transactionDao().insert(
                        Transaction(
                            ledgerId = ledgerId,
                            type = TransactionType.INVESTMENT_DIVIDEND,
                            accountId = creditCashAccountId,
                            originalAmount = dividendAmount,
                            originalCurrency = holding.currencyCode,
                            accountAmount = creditAmount,
                            occurredAtEpochMs = System.currentTimeMillis(),
                            note = "分红 · ${holding.name}",
                        ).toEntity(),
                    )
                }
            }
        }
        captureTodayNetWorthSnapshot()
    }

    suspend fun updateHoldingPriceManually(holdingId: Long, newPriceDecimal: String) {
        val price = newPriceDecimal.toBigDecimalOrNull() ?: return
        if (price <= BigDecimal.ZERO) return
        val existing = db.holdingDao().getById(holdingId) ?: return
        db.holdingDao().update(
            existing.copy(
                latestPriceDecimal = price.stripTrailingZeros().toPlainString(),
                priceUpdatedAtMs = System.currentTimeMillis(),
            ),
        )
        captureTodayNetWorthSnapshot()
    }

    suspend fun deleteHolding(holdingId: Long) {
        db.holdingDao().deleteById(holdingId)
        captureTodayNetWorthSnapshot()
    }

    suspend fun refreshAllQuotes(): Int {
        val holdings = db.holdingDao().getAllOnce().map { it.toDomain() }
        if (holdings.isEmpty()) return 0

        val grouped = holdings.groupBy({ it.marketType }, { it.symbol })
        val quotes = quoteRouter.fetchQuotes(grouped)
        var updated = 0

        db.withTransaction {
            for (h in holdings) {
                val quote = quotes[h.marketType to h.symbol] ?: continue
                db.holdingDao().update(
                    h.copy(
                        name = quote.name?.takeIf { it.isNotBlank() } ?: h.name,
                        latestPriceDecimal = quote.priceDecimal,
                        currencyCode = quote.currencyCode,
                        priceUpdatedAtMs = quote.updatedAtMs,
                    ).toEntity(),
                )
                updated++
            }
        }
        if (updated > 0) captureTodayNetWorthSnapshot()
        return updated
    }

    suspend fun refreshFxRates(): Result<Int> {
        val result = fxRateProvider.fetchRatesToCny()
        val rates = result.getOrElse { return Result.failure(it) }
        db.fxRateDao().upsertAll(rates.map { it.toEntity() })
        captureTodayNetWorthSnapshot()
        return Result.success(rates.size)
    }

    suspend fun captureTodayNetWorthSnapshot() {
        val prefs = prefsRepo.preferences.first()
        val accounts = db.accountDao().getAllOnce().filterNot { it.isArchived }.map { it.toDomain() }
        val holdings = db.holdingDao().getAllOnce().map { it.toDomain() }
        if (accounts.isEmpty() && holdings.isEmpty()) return
        val fxRates = db.fxRateDao().getAllOnce().map { it.toDomain() }

        val overview = AnalyticsCalculator.computeAssetOverview(
            accounts = accounts,
            baseCurrency = prefs.baseCurrency,
            fxRates = fxRates,
            holdings = holdings,
        )
        val todayDay = LocalDate.now(ZoneId.systemDefault()).toEpochDay()
        db.netWorthSnapshotDao().upsert(
            NetWorthSnapshotEntity(
                dateEpochDay = todayDay,
                totalAssetsScaled = overview.totalAssets.scaled,
                totalLiabilitiesScaled = overview.totalLiabilities.scaled,
                netWorthScaled = overview.netWorth.scaled,
                currencyCode = overview.baseCurrency,
            ),
        )
    }
}
