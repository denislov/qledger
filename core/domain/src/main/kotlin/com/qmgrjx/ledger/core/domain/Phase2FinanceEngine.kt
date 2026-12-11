package com.qmgrjx.ledger.core.domain

import androidx.room.withTransaction
import com.qmgrjx.ledger.core.database.QLedgerDatabase
import com.qmgrjx.ledger.core.database.entity.DebtRecordEntity
import com.qmgrjx.ledger.core.database.entity.HoldingEntity
import com.qmgrjx.ledger.core.database.entity.NetWorthSnapshotEntity
import com.qmgrjx.ledger.core.database.mapper.toDomain
import com.qmgrjx.ledger.core.database.mapper.toEntity
import com.qmgrjx.ledger.core.datastore.UserPreferencesRepository
import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.AccountType
import com.qmgrjx.ledger.core.model.Budget
import com.qmgrjx.ledger.core.model.CreditCardBillSummary
import com.qmgrjx.ledger.core.model.CreditStatementRule
import com.qmgrjx.ledger.core.model.DebtDirection
import com.qmgrjx.ledger.core.model.DebtRecord
import com.qmgrjx.ledger.core.model.DebtStatus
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
import com.qmgrjx.ledger.core.model.editingFields
import com.qmgrjx.ledger.core.model.Transaction
import com.qmgrjx.ledger.core.model.TransactionDetail
import com.qmgrjx.ledger.core.model.TransactionSource
import com.qmgrjx.ledger.core.model.TransactionType
import com.qmgrjx.ledger.core.model.hasStatementCycle
import com.qmgrjx.ledger.core.network.FxRateProvider
import com.qmgrjx.ledger.core.network.QuoteRouter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.Instant
import java.time.ZoneId
import java.time.YearMonth
import java.util.UUID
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
    private val loanPlans: LoanPlanEngine = LoanPlanEngine(db),
) {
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

    fun observeCreditCardBills(): Flow<List<CreditCardBillSummary>> =
        statementInvalidations().map {
            db.withTransaction {
                db.accountDao().getAllOnce().filter { !it.isArchived }.map { it.toDomain() }
                    .filter { it.type.hasStatementCycle }.map { readStatement(it) }
            }.map { it.calculate().summary }
        }.flowOn(Dispatchers.Default)

    fun observeAccountStatement(accountId: Long): Flow<CreditStatementHistory?> =
        statementInvalidations().map {
            db.withTransaction {
                db.accountDao().getById(accountId)?.toDomain()?.takeIf { it.type.hasStatementCycle }?.let { readStatement(it) }
            }?.calculate()
        }.flowOn(Dispatchers.Default)

    private fun statementInvalidations() = db.invalidationTracker.createFlow("accounts", "transactions", "account_statement_rules")

    private suspend fun readStatement(account: Account) = StatementInput(
        account,
        db.transactionDao().getStatementTransactions(account.id, account.type.editingFields.loan).map { it.toDomain() },
        db.accountDao().getStatementRules(account.id).map { it.toDomain() },
    )

    private data class StatementInput(val account: Account, val transactions: List<Transaction>, val rules: List<CreditStatementRule>) {
        fun calculate(): CreditStatementHistory {
            val zone = ZoneId.systemDefault()
            return CreditCardBillCalculator.history(account, transactions, rules, LocalDate.now(zone), zone)
        }
    }

    // --- Credit Card Repayment ---

    suspend fun repayCreditCard(
        fromAccountId: Long,
        creditCardAccountId: Long,
        amounts: RepaymentAmounts,
        ledgerId: Long,
        requestId: String,
        prepayment: LoanPrepayment? = null,
        occurredAtMs: Long = System.currentTimeMillis(),
    ) = db.withTransaction {
        val amount = amounts.principal
        require(!amount.isNegative && !amounts.interest.isNegative && !amounts.fee.isNegative && amounts.total.isPositive) { "请检查还款金额" }
        val dedupHash = "credit-repayment:$creditCardAccountId:$requestId"
        if (db.transactionDao().countByDedupHash(dedupHash) > 0) return@withTransaction
        val from = checkNotNull(db.accountDao().getById(fromAccountId)?.toDomain()) { "付款账户已不存在" }
        val card = checkNotNull(db.accountDao().getById(creditCardAccountId)?.toDomain()) { "还款账户已不存在" }
        require(!from.type.isLiability && card.type.hasStatementCycle) { "请选择可用于还款的账户" }
        val rates = db.fxRateDao().getAllOnce().map { it.toDomain() }
        fun inLoanCurrency(value: Money) = FxConverter.convert(value, from.currencyCode, card.currencyCode, rates)
        val targetAmount = inLoanCurrency(amount)
        require(!amount.isPositive || targetAmount.isPositive) { "折算后的本金须大于 0" }
        val loan = card.type.editingFields.loan
        if (loan) {
            val debt = if (card.balance.isNegative) card.balance.abs() else Money.ZERO
            require(targetAmount <= debt) { "偿还本金不能超过当前贷款欠款" }
        } else {
            require(targetAmount.isPositive && amounts.interest.isZero && amounts.fee.isZero && prepayment == null) {
                "信用还款需要填写还款金额"
            }
        }
        val postingLedger = ledgerEngine.postingLedgerId(card.id, ledgerId)
        val repayment = ledgerEngine.saveTransaction(
            Transaction(
                ledgerId = postingLedger, type = TransactionType.REPAYMENT, accountId = from.id,
                targetAccountId = card.id, originalAmount = amount, originalCurrency = from.currencyCode,
                exchangeRate = FxConverter.resolveRate(from.currencyCode, card.currencyCode, rates).stripTrailingZeros().toPlainString(),
                accountAmount = amount, targetAmount = targetAmount, feeAmount = amounts.fee,
                occurredAtEpochMs = occurredAtMs, note = when {
                    prepayment != null -> "提前偿还贷款本金"
                    loan && targetAmount.isZero -> "结算贷款利息或费用"
                    loan -> "偿还贷款本金"
                    else -> "信用还款"
                },
                dedupHash = dedupHash,
            ),
        )
        if (amounts.interest.isPositive) {
            ledgerEngine.saveTransaction(
                Transaction(
                    ledgerId = postingLedger, type = TransactionType.EXPENSE, accountId = from.id,
                    originalAmount = amounts.interest, originalCurrency = from.currencyCode, accountAmount = amounts.interest,
                    occurredAtEpochMs = occurredAtMs, note = "贷款利息 · ${card.name}", linkedTransactionId = repayment,
                    dedupHash = "$dedupHash:interest",
                ),
            )
        }
        if (loan) {
            val postedOn = Instant.ofEpochMilli(occurredAtMs).atZone(ZoneId.systemDefault()).toLocalDate()
            loanPlans.recordPayment(card, repayment, RepaymentAmounts(targetAmount, inLoanCurrency(amounts.interest), inLoanCurrency(amounts.fee)),
                postedOn, prepayment)
        }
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
        require(principal.isPositive && counterparty.isNotBlank()) { "请输入对手方和有效的本金" }
        dueEpochDay?.let(LocalDate::ofEpochDay)
        db.withTransaction {
            val account = checkNotNull(db.accountDao().getById(accountId)?.toDomain()) { "账户已不存在" }
            val postingLedger = ledgerEngine.postingLedgerId(accountId, ledgerId)
            val now = System.currentTimeMillis()
            val debtId = db.debtRecordDao().insert(
                DebtRecordEntity(
                    ledgerId = postingLedger, direction = direction.name, counterparty = counterparty.trim(),
                    accountId = accountId, currencyCode = account.currencyCode, principalScaled = principal.scaled,
                    repaidScaled = 0L, occurredAtEpochMs = now, dueEpochDay = dueEpochDay,
                    status = DebtStatus.OPEN.name, note = note.trim(),
                ),
            )
            ledgerEngine.saveTransaction(
                Transaction(
                    ledgerId = postingLedger,
                    type = if (direction == DebtDirection.LENT_OUT) TransactionType.LOAN_OUT else TransactionType.LOAN_IN,
                    accountId = accountId, originalAmount = principal, originalCurrency = account.currencyCode,
                    accountAmount = principal, occurredAtEpochMs = now, merchant = counterparty.trim(),
                    note = note.ifBlank { "${direction.displayNameZh} · ${counterparty.trim()}" },
                    dedupHash = "debt:$debtId:opening",
                ),
            )
            captureTodayNetWorthSnapshot()
        }
    }

    suspend fun recordDebtRepayment(
        debtId: Long,
        repayAmount: Money,
        accountId: Long,
        requestId: String = UUID.randomUUID().toString(),
    ) {
        require(repayAmount.isPositive) { "请输入有效的结算金额" }
        db.withTransaction {
            val hash = "debt:$debtId:payment:$requestId"
            if (db.transactionDao().countByDedupHash(hash) > 0) return@withTransaction
            val debt = checkNotNull(db.debtRecordDao().getById(debtId)?.toDomain()) { "债务记录已不存在" }
            require(repayAmount <= debt.remainingAmount) { "结算金额不能超过剩余本金" }
            val account = checkNotNull(db.accountDao().getById(accountId)) { "账户已不存在" }
            require(account.currencyCode.equals(debt.currencyCode, ignoreCase = true)) { "请选择与债务币种一致的账户" }
            val newRepaid = debt.repaidAmount + repayAmount
            ledgerEngine.saveTransaction(
                Transaction(
                    ledgerId = debt.ledgerId,
                    type = if (debt.direction == DebtDirection.LENT_OUT) TransactionType.LOAN_COLLECT else TransactionType.LOAN_REPAY,
                    accountId = accountId, originalAmount = repayAmount, originalCurrency = debt.currencyCode,
                    accountAmount = repayAmount, occurredAtEpochMs = System.currentTimeMillis(), merchant = debt.counterparty,
                    note = if (debt.direction == DebtDirection.LENT_OUT) "收回借款 · ${debt.counterparty}" else "归还借款 · ${debt.counterparty}",
                    dedupHash = hash,
                ),
            )
            db.debtRecordDao().update(debt.copy(
                repaidAmount = newRepaid,
                status = if (newRepaid == debt.principal) DebtStatus.SETTLED else DebtStatus.OPEN,
            ).toEntity())
            captureTodayNetWorthSnapshot()
        }
    }

    fun observeDebtTransactions(debtId: Long): Flow<List<Transaction>> =
        db.transactionDao().observeDebtPostings(debtId).map { rows -> rows.map { it.toDomain() } }

    // --- Installment Plans ---

    fun observeInstallmentPurchases(): Flow<List<Transaction>> =
        db.transactionDao().observeInstallmentPurchases().map { rows -> rows.map { it.toDomain() } }

    suspend fun createInstallmentPlan(plan: InstallmentPlan): Long = db.withTransaction {
        require(plan.totalPeriods in 1..60 && plan.totalPrincipal.scaled >= plan.totalPeriods &&
            !plan.feePerPeriod.isNegative && plan.completedPeriods == 0 && plan.title.isNotBlank()
        ) { "请检查金额、手续费和分期期数" }
        val account = checkNotNull(db.accountDao().getById(plan.accountId)) { "付款账户已不存在" }
        val postingLedger = ledgerEngine.postingLedgerId(account.id, plan.ledgerId)
        val original = plan.originalTransactionId?.let { id ->
            checkNotNull(db.transactionDao().getById(id)) { "原消费已不存在" }.also {
                val target = checkNotNull(db.accountDao().getById(it.accountId)) { "原消费账户已不存在" }
                require(it.type == TransactionType.INSTALLMENT_BUY.name && it.ledgerId == postingLedger &&
                    it.accountId != account.id && target.scopeLedgerId == account.scopeLedgerId &&
                    target.currencyCode == account.currencyCode && !target.isArchived &&
                    it.accountAmountScaled == plan.totalPrincipal.scaled
                ) { "请选择同账本、同币种且金额一致的另一账户的分期消费" }
                require(!db.installmentPlanDao().hasOriginalTransaction(id)) { "这笔消费已添加分期计划" }
            }
        }
        db.installmentPlanDao().insert(plan.copy(
            ledgerId = postingLedger, currencyCode = account.currencyCode,
            postedPrincipal = Money.ZERO, categoryId = original?.categoryId ?: plan.categoryId,
        ).toEntity())
    }

    suspend fun postNextInstallmentPeriod(planId: Long, expectedCompletedPeriods: Int): Boolean = db.withTransaction {
        val dao = db.installmentPlanDao()
        val plan = dao.getById(planId)?.toDomain() ?: return@withTransaction false
        if (plan.isCompleted || plan.completedPeriods != expectedCompletedPeriods) return@withTransaction false
        val period = plan.completedPeriods + 1
        val account = checkNotNull(db.accountDao().getById(plan.accountId)) { "付款账户已不存在" }
        require(account.currencyCode == plan.currencyCode || plan.postedPrincipal == null) { "分期计划币种与账户币种不一致" }
        val target = plan.originalTransactionId?.let { id ->
            checkNotNull(db.transactionDao().getById(id)) { "原分期消费已不存在" }.accountId
        }
        val principal = plan.perPeriodPrincipal
        val id = ledgerEngine.saveTransaction(
            Transaction(
                ledgerId = plan.ledgerId, type = TransactionType.INSTALLMENT_PAY, accountId = plan.accountId,
                targetAccountId = target, targetAmount = principal.takeIf { target != null },
                categoryId = plan.categoryId, originalAmount = principal, originalCurrency = account.currencyCode,
                accountAmount = principal, feeAmount = plan.feePerPeriod, occurredAtEpochMs = System.currentTimeMillis(),
                note = "${plan.title}（第 $period/${plan.totalPeriods} 期）", source = TransactionSource.RECURRING,
                linkedTransactionId = plan.originalTransactionId, dedupHash = "installment:$planId:$period",
            ),
        )
        check(id > 0L) { "这期已入账，请刷新分期计划" }
        val month = YearMonth.from(LocalDate.ofEpochDay(plan.nextDueEpochDay)).plusMonths(1)
        val anchorDay = LocalDate.ofEpochDay(plan.startEpochDay).dayOfMonth
        val due = month.atDay(minOf(anchorDay, month.lengthOfMonth()))
        dao.update(plan.copy(
            completedPeriods = period, nextDueEpochDay = due.toEpochDay(), currencyCode = account.currencyCode,
            postedPrincipal = plan.postedPrincipalToDate + principal,
        ).toEntity())
        captureTodayNetWorthSnapshot()
        true
    }

    suspend fun deleteInstallmentPlan(id: Long) = db.withTransaction {
        val plan = db.installmentPlanDao().getById(id) ?: return@withTransaction
        require(plan.completedPeriods == 0) { "已有分期记录的计划保留历史" }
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
                    ledgerEngine.saveTransaction(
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
                    ledgerEngine.saveTransaction(
                        Transaction(
                            ledgerId = ledgerId,
                            type = TransactionType.INVESTMENT_SELL,
                            accountId = creditCashAccountId,
                            originalAmount = proceeds,
                            originalCurrency = holding.currencyCode,
                            accountAmount = creditAmount,
                            occurredAtEpochMs = System.currentTimeMillis(),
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
                            occurredAtEpochMs = System.currentTimeMillis(),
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
