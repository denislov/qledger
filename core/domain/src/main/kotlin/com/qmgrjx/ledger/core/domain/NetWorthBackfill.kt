package com.qmgrjx.ledger.core.domain

import com.qmgrjx.ledger.core.database.QLedgerDatabase
import com.qmgrjx.ledger.core.database.entity.NetWorthSnapshotEntity
import com.qmgrjx.ledger.core.database.mapper.toDomain
import com.qmgrjx.ledger.core.model.Money
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Rebuilds historical net worth from the transaction log.
 *
 * `net_worth_snapshots` only ever recorded the days the app happened to be opened, so the
 * analytics curve was a straight line between two arbitrary sample dates. Every balance change
 * is stored as an exact signed delta, so history can be reconstructed by walking transactions
 * backwards from today's balances.
 */
@Singleton
class NetWorthBackfill @Inject constructor(
    private val db: QLedgerDatabase,
) {

    /**
     * Writes one snapshot per day for the last [days] days.
     *
     * Days that already have a snapshot are skipped: a value captured live also accounts for
     * holdings and freshly refreshed quotes, so a reconstruction must never overwrite it.
     *
     * @return number of snapshots written.
     */
    suspend fun backfill(
        days: Int = 180,
        baseCurrency: String,
        zoneId: ZoneId = ZoneId.systemDefault(),
        today: LocalDate = LocalDate.now(zoneId),
    ): Int {
        if (days <= 0) return 0

        val accounts = db.accountDao().getAllOnce().map { it.toDomain() }
            .filter { !it.isArchived && it.scopeLedgerId == null && it.includeInNetWorth }
        if (accounts.isEmpty()) return 0

        val accountIds = accounts.map { it.id }.toSet()
        val fxTable = FxRateTable.of(db.fxRateDao().getAllOnce().map { it.toDomain() })

        // Total signed delta per account per day, restricted to accounts counted in net worth.
        val dailyDeltas = HashMap<Long, HashMap<Long, Money>>()
        db.transactionDao().getAllOnce().forEach { entity ->
            val tx = entity.toDomain()
            val day = Instant.ofEpochMilli(tx.occurredAtEpochMs).atZone(zoneId).toLocalDate().toEpochDay()
            BalanceDeltaCalculator.computeDeltas(tx).forEach { delta ->
                if (delta.accountId !in accountIds) return@forEach
                val perDay = dailyDeltas.getOrPut(delta.accountId) { HashMap() }
                perDay[day] = (perDay[day] ?: Money.ZERO) + delta.delta
            }
        }

        val existingDays = db.netWorthSnapshotDao().getAllOnce().map { it.dateEpochDay }.toHashSet()

        // Running balance per account, starting from today's known balance and walking back.
        val balances = accounts.associate { it.id to it.balance }.toMutableMap()
        val rows = mutableListOf<NetWorthSnapshotEntity>()

        val fromDay = today.minusDays((days - 1).toLong()).toEpochDay()
        var cursorDay = today.toEpochDay()

        while (cursorDay >= fromDay) {
            // `balances` currently holds the end-of-day balance for `cursorDay`.
            if (cursorDay !in existingDays) {
                var assets = Money.ZERO
                var liabilities = Money.ZERO
                accounts.forEach { account ->
                    val converted = fxTable.convert(
                        balances.getValue(account.id),
                        account.currencyCode,
                        baseCurrency,
                    )
                    if (converted.scaled >= 0L) assets += converted else liabilities += converted.abs()
                }
                rows += NetWorthSnapshotEntity(
                    dateEpochDay = cursorDay,
                    totalAssetsScaled = assets.scaled,
                    totalLiabilitiesScaled = liabilities.scaled,
                    netWorthScaled = (assets - liabilities).scaled,
                    currencyCode = baseCurrency,
                )
            }

            // Step back one day: remove everything that happened on `cursorDay`.
            dailyDeltas.forEach { (accountId, perDay) ->
                val delta = perDay[cursorDay] ?: return@forEach
                balances[accountId] = balances.getValue(accountId) - delta
            }
            cursorDay--
        }

        if (rows.isNotEmpty()) {
            db.netWorthSnapshotDao().upsertAll(rows)
        }
        return rows.size
    }
}
