package com.qmgrjx.ledger.core.domain

import androidx.room.withTransaction
import com.qmgrjx.ledger.core.database.QLedgerDatabase
import com.qmgrjx.ledger.core.database.entity.HoldingEntity
import com.qmgrjx.ledger.core.database.entity.NetWorthSnapshotEntity
import com.qmgrjx.ledger.core.database.mapper.toDomain
import com.qmgrjx.ledger.core.database.mapper.toEntity
import com.qmgrjx.ledger.core.datastore.UserPreferencesRepository
import com.qmgrjx.ledger.core.model.Budget
import com.qmgrjx.ledger.core.model.DebtDirection
import com.qmgrjx.ledger.core.model.Holding
import com.qmgrjx.ledger.core.model.InstallmentPlan
import com.qmgrjx.ledger.core.model.LoanPrepayment
import com.qmgrjx.ledger.core.model.MarketType
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.NetWorthSnapshot
import com.qmgrjx.ledger.core.model.RecurrenceFrequency
import com.qmgrjx.ledger.core.model.RecurringRule
import com.qmgrjx.ledger.core.model.ReimbursementStatus
import com.qmgrjx.ledger.core.model.RepaymentAmounts
import com.qmgrjx.ledger.core.model.Transaction
import com.qmgrjx.ledger.core.model.TransactionDetail
import com.qmgrjx.ledger.core.model.TransactionSource
import com.qmgrjx.ledger.core.model.TransactionType
import com.qmgrjx.ledger.core.network.FxRateProvider
import com.qmgrjx.ledger.core.network.QuoteRouter
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Clock
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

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
    loanPlans: LoanPlanEngine = LoanPlanEngine(db),
    private val clock: Clock = Clock.systemDefaultZone(),
) {
    // --- Observations ---

    fun observeHoldings(): Flow<List<Holding>> =
        db.holdingDao().observeAll().map { list -> list.map { it.toDomain() } }

    fun observeBudgets(ledgerId: Long): Flow<List<Budget>> =
        db.budgetDao().observeByLedger(ledgerId).map { list -> list.map { it.toDomain() } }

    fun observeRecurringRules(): Flow<List<RecurringRule>> =
        db.recurringRuleDao().observeAll().map { list -> list.map { it.toDomain() } }

    private val credit = CreditService(db, ledgerEngine, clock, loanPlans, ::captureTodayNetWorthSnapshot)
    private val debts = DebtService(db, ledgerEngine, clock, ::captureTodayNetWorthSnapshot)
    private val installments = InstallmentService(db, ledgerEngine, clock, ::captureTodayNetWorthSnapshot)

    fun observeDebts() = debts.observeDebts()
    fun observeInstallmentPlans() = installments.observeInstallmentPlans()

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

    fun observeCreditCardBills() = credit.observeCreditCardBills()
    fun observeAccountStatement(accountId: Long) = credit.observeAccountStatement(accountId)

    suspend fun repayCreditCard(
        fromAccountId: Long,
        creditCardAccountId: Long,
        amounts: RepaymentAmounts,
        ledgerId: Long,
        requestId: String,
        prepayment: LoanPrepayment? = null,
        occurredAtMs: Long = clock.millis(),
    ) = credit.repayCreditCard(fromAccountId, creditCardAccountId, amounts, ledgerId, requestId, prepayment, occurredAtMs)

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
                    occurredAtEpochMs = clock.millis(),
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
            require(TransactionClassifier.isExpense(original.type) && original.linkedTransactionId == null && original.type != TransactionType.INSTALLMENT_PAY &&
                original.originalAmount.isPositive
            ) {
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
                    occurredAtEpochMs = clock.millis(),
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
    ) = debts.createDebt(direction, counterparty, accountId, ledgerId, principal, dueEpochDay, note)

    suspend fun recordDebtRepayment(
        debtId: Long,
        repayAmount: Money,
        accountId: Long,
        requestId: String = UUID.randomUUID().toString(),
    ) = debts.recordDebtRepayment(debtId, repayAmount, accountId, requestId)

    fun observeDebtTransactions(debtId: Long) = debts.observeDebtTransactions(debtId)
    fun observeInstallmentPurchases() = installments.observeInstallmentPurchases()
    suspend fun createInstallmentPlan(plan: InstallmentPlan) = installments.createInstallmentPlan(plan)
    suspend fun postNextInstallmentPeriod(planId: Long, expectedCompletedPeriods: Int) =
        installments.postNextInstallmentPeriod(planId, expectedCompletedPeriods)
    suspend fun deleteInstallmentPlan(id: Long) = installments.deleteInstallmentPlan(id)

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

    suspend fun processDueAutomation(today: LocalDate = LocalDate.now(clock)): Int {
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
            if (postNextInstallmentPeriod(plan.id, plan.completedPeriods)) executed++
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
                occurredAtEpochMs = clock.millis(),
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
                        priceUpdatedAtMs = clock.millis(),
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
                        priceUpdatedAtMs = clock.millis(),
                    ),
                )
            }

            if (deductCashAccountId != null) {
                val tradeValue = Money.fromBigDecimal(addedShares.multiply(unitPrice))
                val fxRates = db.fxRateDao().observeAll().first().map { it.toDomain() }
                val cashAcc = db.accountDao().getById(deductCashAccountId)?.toDomain()
                if (cashAcc != null) {
                    val deductAmount = FxConverter.convert(tradeValue, currencyCode, cashAcc.currencyCode, fxRates)
                    ledgerEngine.saveTransaction(
                        Transaction(
                            ledgerId = ledgerId,
                            type = TransactionType.INVESTMENT_BUY,
                            accountId = deductCashAccountId,
                            targetAccountId = investmentAccountId,
                            originalAmount = tradeValue,
                            originalCurrency = currencyCode.uppercase(),
                            accountAmount = deductAmount,
                            occurredAtEpochMs = clock.millis(),
                            note = "买入 ${name.ifBlank { cleanSymbol }} × $sharesDecimal",
                        ),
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
                        priceUpdatedAtMs = clock.millis(),
                    ).toEntity(),
                )
            }

            if (creditCashAccountId != null) {
                val proceeds = Money.fromBigDecimal(actualSell.multiply(sellPrice))
                val fxRates = db.fxRateDao().observeAll().first().map { it.toDomain() }
                val cashAcc = db.accountDao().getById(creditCashAccountId)?.toDomain()
                if (cashAcc != null) {
                    val creditAmount = FxConverter.convert(proceeds, holding.currencyCode, cashAcc.currencyCode, fxRates)
                    ledgerEngine.saveTransaction(
                        Transaction(
                            ledgerId = ledgerId,
                            type = TransactionType.INVESTMENT_SELL,
                            accountId = creditCashAccountId,
                            originalAmount = proceeds,
                            originalCurrency = holding.currencyCode,
                            accountAmount = creditAmount,
                            occurredAtEpochMs = clock.millis(),
                            note = "卖出 ${holding.name} × ${actualSell.stripTrailingZeros().toPlainString()}",
                        ),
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
                    ledgerEngine.saveTransaction(
                        Transaction(
                            ledgerId = ledgerId,
                            type = TransactionType.INVESTMENT_DIVIDEND,
                            accountId = creditCashAccountId,
                            originalAmount = dividendAmount,
                            originalCurrency = holding.currencyCode,
                            accountAmount = creditAmount,
                            occurredAtEpochMs = clock.millis(),
                            note = "分红 · ${holding.name}",
                        ),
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
                priceUpdatedAtMs = clock.millis(),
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
        val todayDay = LocalDate.now(clock).toEpochDay()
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
