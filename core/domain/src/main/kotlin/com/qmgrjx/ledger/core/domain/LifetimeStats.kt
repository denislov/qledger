package com.qmgrjx.ledger.core.domain

/**
 * Lifetime bookkeeping totals used by the profile banner.
 *
 * Kept in the domain layer so presentation modules never need to reach into `core:database`
 * types. Aggregated in SQLite (`COUNT`, `COUNT(DISTINCT date(...))`) rather than materialising
 * every transaction with all of its ledger / account / category / tag joins.
 */
data class LifetimeStats(
    val transactionCount: Int = 0,
    val activeDays: Int = 1,
)
