package com.qmgrjx.ledger.core.capture.bill

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The three numbers the import result card shows must add up to the rows it was given.
 *
 * This exists because of a real board round: a device import of 788 bill rows displayed
 * `0 / 0 / 786` — 进账本 0 / 跳过 0 / 没能导入 786. Every individual number looked right; the sum was
 * two short. It took two agents re-reading the commit loop to establish that the screen had been
 * quoting the state *after* a second, successful press rather than the one before it.
 *
 * That outcome was fine. The reason to write this down is that **nothing in the repository could
 * have told us so.** There was no assertion anywhere that `imported + duplicate + failed` equals the
 * batch size, so a row leaving the loop uncounted would have been invisible: it does not throw, it
 * does not appear in `failures`, and each remaining number stays plausible on its own.
 */
class BillImportRowAccountingTest {

    /**
     * The ordinary case: every row in exactly one bucket, nothing left over.
     *
     * These are the three figures the device actually produced after the stand-in press —
     * `2 + 0 + 786 = 788` — which is also the proof that the number that alarmed us was the correct
     * one for the state it was read in.
     */
    @Test
    fun theCountsAddUpToTheRowsTheyCameFrom() {
        assertEquals(0, rowShortfall(imported = 2, duplicate = 0, failed = 786, total = 788))
        assertEquals(0, rowShortfall(imported = 788, duplicate = 0, failed = 0, total = 788))
        assertEquals(0, rowShortfall(imported = 0, duplicate = 788, failed = 0, total = 788))
        assertEquals(0, rowShortfall(imported = 0, duplicate = 2, failed = 786, total = 788))
    }

    /**
     * The shape that was reported and rejected: `0 + 0 + 786` against 788 rows is two rows short, and
     * that is exactly what [rowShortfall] is for.
     */
    @Test
    fun theReportedShapeLeavesTwoRowsUnaccounted() {
        assertEquals(2, rowShortfall(imported = 0, duplicate = 0, failed = 786, total = 788))
    }

    /** An empty batch is closed too — 0 == 0, and `commitDrafts` returns early on it. */
    @Test
    fun anEmptyBatchIsClosed() {
        assertEquals(0, rowShortfall(imported = 0, duplicate = 0, failed = 0, total = 0))
    }

    /**
     * Two states of the same file, one press apart. Both are correct; both must close. This is the
     * pair that made the display look wrong: `786` belongs to the state after the press, `788` to the
     * one before it, and neither is a miscount.
     */
    @Test
    fun bothStatesOfTheSameFileClose() {
        val beforeThePress = 788 // every row failed: no account exists yet
        assertEquals(0, rowShortfall(0, 0, beforeThePress, 788))

        val afterThePress = 786 // two rows landed, the rest still have no account
        assertEquals(0, rowShortfall(imported = 2, duplicate = 0, failed = afterThePress, total = 788))
    }

    // ---- the same question asked of a finished summary -----------------------------------------

    private fun summary(imported: Int, duplicate: Int, failed: Int, rolledBack: Boolean = false) =
        BillImportCommitSummary(
            importedCount = imported,
            duplicateCount = duplicate,
            failedCount = failed,
            rolledBack = rolledBack,
        )

    @Test
    fun aFinishedSummaryIsCheckedAgainstTheBatchItCameFrom() {
        assertTrue(summary(2, 0, 786).accountsForEveryRow(788))
        assertTrue(summary(786, 0, 2).accountsForEveryRow(788))
        assertTrue(summary(0, 0, 788).accountsForEveryRow(788))
    }

    @Test
    fun aSummaryThatLeavesRowsOutDoesNotClose() {
        assertFalse(summary(0, 0, 786).accountsForEveryRow(788))
        assertFalse(summary(1, 0, 786).accountsForEveryRow(788))
    }

    /**
     * A rolled-back batch is deliberately not "closed": nothing was written, so the three counts
     * describe a transaction that no longer exists and adding them up would be arithmetic about an
     * abstraction. The card says 「这次整体没有写入」 instead of quoting them.
     */
    @Test
    fun aRolledBackSummaryIsNotJudgedByArithmetic() {
        assertFalse(summary(0, 0, 1, rolledBack = true).accountsForEveryRow(788))
        assertTrue(summary(788, 0, 0, rolledBack = false).accountsForEveryRow(788))
    }

    /**
     * The failure sample is capped at twenty, so `failures.size` can never be used as the failed
     * count. Worth pinning next to the closure arithmetic: the two numbers disagree by design.
     */
    @Test
    fun theFailureSampleLimitIsNotTheFailureCount() {
        assertTrue(BillImportCommitSummary.FAILURE_SAMPLE_LIMIT < 786)
        // 786 failures is a legitimate shape — the other two rows landed — and it still closes.
        assertTrue(summary(2, 0, 786).accountsForEveryRow(788))
        // Same failure count, but nothing landed: two rows are unaccounted for. If the count were
        // derived from the sample size, this shape would be indistinguishable from the one above.
        assertFalse(summary(0, 0, 786).accountsForEveryRow(788))
    }
}
