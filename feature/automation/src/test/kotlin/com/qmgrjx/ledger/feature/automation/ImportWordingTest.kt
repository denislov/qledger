package com.qmgrjx.ledger.feature.automation

import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.AccountType
import com.qmgrjx.ledger.core.model.Money
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins the four sentences and the one list that this round of import work is made of.
 *
 * Every assertion here is about a sentence a user reads or a list a user picks from, because that is
 * where the import bugs that reached a real screen actually lived. The engine's numbers were pinned
 * on the real export some rounds ago; these are the words around them.
 */
class ImportWordingTest {

    // ---- ④ which half of the export is still missing -------------------------------------------

    /**
     * The sentence has to name the sheet, never a position. The unmatched list above it is truncated
     * at five groups, so "上面那张" can point at a row that is not on the screen — the exact mistake
     * that once produced 「上面这些」 for six groups of which five were visible.
     */
    @Test
    fun theMissingHalfIsNamedRatherThanPointedAt() {
        val onlyBills = missingCompanionSentence(setOf(BillSheetKind.BILLS))
        assertNotNull(onlyBills)
        assertTrue("must name the transfer sheet by name", onlyBills!!.contains("「转账还款」"))
        assertFalse("must not point at a list position", onlyBills.contains("上面"))
        assertFalse("must not point at a list position", onlyBills.contains("第"))
    }

    /** The opposite half says the opposite thing: spending is what is absent. */
    @Test
    fun theMissingHalfSaysWhatIsActuallyAbsent() {
        val onlyTransfers = missingCompanionSentence(setOf(BillSheetKind.TRANSFERS))
        assertNotNull(onlyTransfers)
        assertTrue(onlyTransfers!!.contains("「账单」"))
        assertTrue("must say spending is missing", onlyTransfers.contains("消费"))
    }

    /**
     * Silent in both terminal states, for two different reasons, and both matter:
     *
     * - nothing committed yet — warning about work not started reads as an error;
     * - both committed — the message disappears by itself instead of needing a flag cleared.
     */
    @Test
    fun theWarningIsSilentBeforeStartingAndAfterFinishing() {
        assertNull(missingCompanionSentence(emptySet()))
        assertNull(missingCompanionSentence(setOf(BillSheetKind.BILLS, BillSheetKind.TRANSFERS)))
    }

    // ---- ⑤ the stand-in button's reach ---------------------------------------------------------

    /**
     * The button fills one sheet, because one preview holds one file. If the companion is already
     * in, the sentence has to send the user back to that file rather than let them believe one press
     * finished the migration.
     */
    @Test
    fun theStandInButtonSaysWhichSheetItFills() {
        val withCompanion = standInScopeSentence(
            rows = 50,
            sheet = BillSheetKind.TRANSFERS,
            companionCommitted = true,
        )
        assertNotNull(withCompanion)
        assertTrue(withCompanion!!.contains("「转账还款」"))
        assertTrue("must give the count", withCompanion.contains("50"))
        assertTrue(
            "must send the user back to the other file",
            withCompanion.contains("再选一次"),
        )
    }

    /**
     * Without the companion there is nothing to send anyone back to yet, so the sentence must not
     * mention a second file — it would read as a step the user has already missed.
     */
    @Test
    fun theStandInButtonStaysBriefWhenThereIsNoOtherFileYet() {
        val alone = standInScopeSentence(
            rows = 50,
            sheet = BillSheetKind.TRANSFERS,
            companionCommitted = false,
        )
        assertNotNull(alone)
        assertTrue(alone!!.contains("50"))
        assertFalse(alone.contains("再选一次"))
    }

    /** A third-party file has no companion half, so promising one would be false. */
    @Test
    fun aFileThatIsNotAYimuSheetGetsNoCompanionClaim() {
        assertNull(standInScopeSentence(rows = 7, sheet = null, companionCommitted = false))
    }

    /** The existing-account variant says a number too: 「补进来」 alone read as "all of them". */
    @Test
    fun theExistingAccountButtonCountsWhatItWillTake() {
        val sentence = standInExistingAccountSentence(rows = 50)
        assertTrue(sentence.contains("50"))
        assertTrue("must still promise no duplicates", sentence.contains("不会重复"))
    }

    // ---- ⑥ where the mapping may be cleared ----------------------------------------------------

    /**
     * The one correct clear point. Both of the wrong ones were tried before this existed: on every
     * commit it re-fails the rows the mapping just fixed, and on every file selection it costs a
     * second click for two sheets that share thirteen of fourteen account names.
     */
    @Test
    fun aMigrationIsFinishedOnlyWhenBothHalvesAreIn() {
        assertFalse(isMigrationFinished(emptySet()))
        assertFalse(isMigrationFinished(setOf(BillSheetKind.BILLS)))
        assertFalse(isMigrationFinished(setOf(BillSheetKind.TRANSFERS)))
        assertTrue(isMigrationFinished(setOf(BillSheetKind.BILLS, BillSheetKind.TRANSFERS)))
    }

    /**
     * Offering the undo mid-migration would be offering to break the retry chain: the mapping is what
     * the next press resolves through, so clearing it before both halves are in re-fails everything
     * the user just fixed.
     */
    @Test
    fun theUndoIsNotOfferedWhileAHalfIsStillMissing() {
        assertFalse(shouldOfferMappingReset(setOf(BillSheetKind.BILLS), mappedNameCount = 3))
        assertFalse(shouldOfferMappingReset(emptySet(), mappedNameCount = 3))
    }

    /** Nor when nothing was ever mapped: an undo button that does nothing is noise. */
    @Test
    fun theUndoIsNotOfferedWhenNothingWasMapped() {
        assertFalse(
            shouldOfferMappingReset(
                setOf(BillSheetKind.BILLS, BillSheetKind.TRANSFERS),
                mappedNameCount = 0,
            ),
        )
    }

    @Test
    fun theUndoIsOfferedAtTheEndOfAMigrationThatMappedSomething() {
        assertTrue(
            shouldOfferMappingReset(
                setOf(BillSheetKind.BILLS, BillSheetKind.TRANSFERS),
                mappedNameCount = 1,
            ),
        )
    }

    // ---- ⑦ the account picker ------------------------------------------------------------------

    private fun account(id: Long, name: String, sortOrder: Int = id.toInt()) = Account(
        id = id,
        name = name,
        type = AccountType.PAYABLE,
        balance = Money.ZERO,
        sortOrder = sortOrder,
    )

    /**
     * The regression this exists for. The stand-in payer is stored at sort order 999 so it stays out
     * of the way of everyday accounts, which under a flat `take(12)` pushed it to position 24 of 25 —
     * cut off, and it is the account the user had just created and was trying to select.
     */
    @Test
    fun theStandInPayerSurvivesTheTruncationThatHidItBefore() {
        val everyday = (1L..24L).map { account(it, "账户$it", sortOrder = it.toInt()) }
        val standIn = account(99L, UNSPECIFIED_PAYER_NAME, sortOrder = 999)
        val sections = accountPickerSections(everyday + standIn, UNSPECIFIED_PAYER_NAME)

        assertTrue(
            "the stand-in must be visible even though it sorts last",
            sections.visible.any { it.id == 99L },
        )
        // And the old behaviour really would have hidden it: 25 accounts, 12 shown, it sorted 25th.
        assertEquals(25, everyday.size + 1)
    }

    /** Pinned accounts rank first: the user pinned them on another screen, so do not demote them. */
    @Test
    fun pinnedAccountsAreNeverTruncatedAway() {
        val pinned = account(1L, "置顶的卡", sortOrder = -1)
        val everyday = (2L..30L).map { account(it, "账户$it", sortOrder = it.toInt()) }
        val sections = accountPickerSections(everyday + pinned, UNSPECIFIED_PAYER_NAME)

        assertEquals(listOf("置顶的卡"), sections.always.map { it.name })
        assertTrue(sections.visible.contains(pinned))
    }

    /** The tail is folded, never silently dropped: the count is stated so the list never lies. */
    @Test
    fun theFoldedTailIsCountedOutLoud() {
        val everyday = (1L..25L).map { account(it, "账户$it", sortOrder = it.toInt()) }
        val sections = accountPickerSections(everyday, UNSPECIFIED_PAYER_NAME)

        assertEquals(RECENT_ACCOUNT_LIMIT, sections.recent.size)
        assertEquals(25 - RECENT_ACCOUNT_LIMIT, sections.overflow.size)

        val sentence = hiddenAccountSentence(sections.overflow.size)
        assertNotNull(sentence)
        assertTrue("must state the number", sentence!!.contains("${25 - RECENT_ACCOUNT_LIMIT}"))
    }

    /** A short list folds nothing, so there is nothing to say. */
    @Test
    fun aShortListSaysNothingAboutAHiddenTail() {
        val everyday = (1L..5L).map { account(it, "账户$it", sortOrder = it.toInt()) }
        val sections = accountPickerSections(everyday, UNSPECIFIED_PAYER_NAME)

        assertTrue(sections.overflow.isEmpty())
        assertNull(hiddenAccountSentence(sections.overflow.size))
    }

    /**
     * Every account appears exactly once across the three sections. A picker that shows one account
     * twice is worse than one that hides it: the second entry looks like a second account.
     */
    @Test
    fun noAccountIsListedTwiceAndNoneIsLost() {
        val all = mutableListOf(account(1L, UNSPECIFIED_PAYER_NAME, sortOrder = 999))
        all += account(2L, "置顶", sortOrder = -1)
        all += (3L..30L).map { account(it, "账户$it", sortOrder = it.toInt()) }
        val sections = accountPickerSections(all, UNSPECIFIED_PAYER_NAME)

        val shown = (sections.always + sections.recent + sections.overflow).map { it.id }
        assertEquals("every account must appear exactly once", all.size, shown.size)
        assertEquals("no duplicates", all.size, shown.toSet().size)
    }

    /** Sheet names are the user's words, never the enum names. */
    @Test
    fun sheetNamesAreTheUsersWords() {
        assertEquals("账单", sheetName(BillSheetKind.BILLS))
        assertEquals("转账还款", sheetName(BillSheetKind.TRANSFERS))
    }

    // ---- the preview card hands over to the result card ----------------------------------------

    /**
     * Both cards were saying it. A 788-row import that fails 786 rows keeps its preview on screen
     * (`importPreview` is only cleared when nothing failed), so the preview card and the result card
     * drew two versions of 「另一张表还没导」 a few lines apart — the app talking to itself.
     */
    @Test
    fun thePreviewCardStopsSpeakingOnceTheResultCardCan() {
        assertFalse(
            shouldShowCompanionPrompt(companionMissing = true, resultExplainsCompanion = true),
        )
    }

    /**
     * But not before that: with no result card the preview card is the only thing on screen, and
     * 「另一张表还没导」 is exactly what the user has to know before pressing confirm.
     */
    @Test
    fun thePreviewCardKeepsSpeakingWhileThereIsNoResult() {
        assertTrue(
            shouldShowCompanionPrompt(companionMissing = true, resultExplainsCompanion = false),
        )
    }

    /** And it stays quiet about a file that has no companion half at all. */
    @Test
    fun thePreviewCardNeverSpeaksAboutAFileWithNoCompanion() {
        assertFalse(
            shouldShowCompanionPrompt(companionMissing = false, resultExplainsCompanion = false),
        )
    }

    /**
     * The two cards must agree about who is speaking, so this predicate is derived from the very
     * function the result card renders rather than from a separate condition that could drift.
     */
    @Test
    fun theResultCardSpeaksOnlyExactlyWhenItHasASentenceToShow() {
        assertFalse(resultExplainsCompanion(hasResult = false, committed = setOf(BillSheetKind.BILLS)))
        assertFalse(
            resultExplainsCompanion(
                hasResult = true,
                committed = setOf(BillSheetKind.BILLS, BillSheetKind.TRANSFERS),
            ),
        )
        assertTrue(resultExplainsCompanion(hasResult = true, committed = setOf(BillSheetKind.BILLS)))
    }

    /**
     * The situation that produced the duplicate sentence, asserted end to end: bills committed, a
     * result on screen, the preview block still drawn — exactly one of the two cards may speak.
     */
    @Test
    fun aPartialImportSaysItOnce() {
        val committed = setOf(BillSheetKind.BILLS)
        assertNotNull("the result card does have something to say", missingCompanionSentence(committed))
        assertFalse(
            shouldShowCompanionPrompt(
                companionMissing = true, // the preview is still for the bill sheet
                resultExplainsCompanion = resultExplainsCompanion(
                    hasResult = true,
                    committed = committed,
                ),
            ),
        )
    }

    /** After a rollback nothing is committed, so the result card has no half to report. */
    @Test
    fun aRolledBackImportLeavesTheWarningWithThePreviewCard() {
        val committed = emptySet<BillSheetKind>()
        assertNull(missingCompanionSentence(committed))
        assertTrue(
            shouldShowCompanionPrompt(
                companionMissing = true,
                resultExplainsCompanion = resultExplainsCompanion(
                    hasResult = true,
                    committed = committed,
                ),
            ),
        )
    }

    /**
     * The failure line names the amount, never a row number.
     *
     * It used to say 「第 N 行」 from `index + 1` among the drafts. On the reference export that number
     * was wrong for all 788 rows, because 54 dropped fee rows sit among them (drift 1..55, never 0).
     * A wrong row number is worse than none: it sends the user to a real, different transaction.
     */
    @Test
    fun aFailedRowIsNamedByItsAmountNotByAPosition() {
        val sentence = failedRowSentence(
            // Money keeps four decimals, so 1_265_000 is 126.50 — the unit is not "cents".
            amountScaled = 1_265_000,
            reasonText = "账户在钱管家里不存在",
            detail = "微信钱包-零钱",
        )

        assertTrue(sentence, sentence.contains("126.50"))
        assertTrue(sentence, sentence.contains("账户在钱管家里不存在"))
        assertTrue(sentence, sentence.contains("微信钱包-零钱"))
        assertFalse("不能出现行号", sentence.contains("行"))
    }

    /** A batch-level failure has no amount, so the line is the reason rather than 「¥0.00」. */
    @Test
    fun aFailureWithNoAmountDoesNotPrintZero() {
        val sentence = failedRowSentence(
            amountScaled = 0L,
            reasonText = "写入时出错",
            detail = "有 2 行没有落进任何统计，已按没进来计",
        )

        assertFalse(sentence, sentence.contains("0.00"))
        assertTrue(sentence, sentence.contains("写入时出错"))
        assertTrue(sentence, sentence.contains("有 2 行没有落进任何统计"))
    }

    /** The detail is dropped when it merely repeats the reason, rather than printed twice. */
    @Test
    fun aDetailThatRepeatsTheReasonIsNotPrintedTwice() {
        val sentence = failedRowSentence(
            amountScaled = 100,
            reasonText = "金额读不出来",
            detail = "金额读不出来",
        )

        assertEquals("· ¥0.01：金额读不出来", sentence)
    }
    /**
     * 「隐藏金额」 masks the amount on a failed row too.
     *
     * This screen never honoured the setting, and a failed row is the worst place to leak: it quotes
     * an amount the user really does have, on a phone they may be holding in public. Asserting the
     * digits are *absent* rather than asserting a literal mask — the mask has one definition and it
     * is not this test's business; leaking the number is what this test is for.
     */
    @Test
    fun aHiddenFailureLineDoesNotShowTheAmount() {
        val sentence = failedRowSentence(
            amountScaled = 1_265_000,
            reasonText = "账户在钱管家里不存在",
            detail = "微信钱包-零钱",
            hideAmount = true,
        )

        assertFalse("隐藏金额时不能出现数字", sentence.contains("126.50"))
        assertFalse("隐藏金额时不能出现数字", sentence.contains("126.5"))
        assertTrue("原因仍然要说", sentence.contains("账户在钱管家里不存在"))
    }

    /** And with the setting off, the amount is back — the flag must not be a permanent mask. */
    @Test
    fun aShownFailureLineStillCarriesTheAmount() {
        val sentence = failedRowSentence(
            amountScaled = 1_265_000,
            reasonText = "账户在钱管家里不存在",
            detail = "微信钱包-零钱",
            hideAmount = false,
        )

        assertTrue(sentence, sentence.contains("126.50"))
    }

    /** A batch-level failure has no amount, so hiding changes nothing about it. */
    @Test
    fun hidingDoesNotAlterAFailureThatHasNoAmount() {
        val shown = failedRowSentence(0L, "写入时出错", "有 2 行没有落进任何统计")
        val hidden = failedRowSentence(0L, "写入时出错", "有 2 行没有落进任何统计", hideAmount = true)

        assertEquals(shown, hidden)
    }
    /**
     * No preview with nothing running is NO_PREVIEW, never BUSY.
     *
     * This is the branch that used to be missed. Both conditions return "did not start", so the two
     * collapse into one message very easily — and then the user is told 「等这一批导完再点一次」 when
     * there is no batch at all. The state is reachable with a single button: any import that leaves
     * failures keeps its preview, 「先不导入」 clears it, and the result card outlives both.
     */
    @Test
    fun noPreviewWithNothingRunningIsNotBusy() {
        assertEquals(CommitOutcome.NO_PREVIEW, commitOutcomeFor(hasPreview = false, isActive = false))
    }

    /**
     * A running import is BUSY — but not when there is no file at all.
     *
     * Precedence matters here and I had it backwards the first time: with no preview, "wait for the
     * batch to finish" is still wrong advice, because when it finishes there will still be nothing to
     * import. Reselecting the file is the only step that gets anywhere, so NO_PREVIEW wins over BUSY.
     */
    @Test
    fun aRunningImportIsBusyWhileAPreviewExists() {
        assertEquals(CommitOutcome.BUSY, commitOutcomeFor(hasPreview = true, isActive = true))
    }

    /** No file beats "busy": waiting for a batch cannot produce a file. */
    @Test
    fun noPreviewOutranksBusy() {
        assertEquals(CommitOutcome.NO_PREVIEW, commitOutcomeFor(hasPreview = false, isActive = true))
    }

    /** The only path that actually imports. */
    @Test
    fun aPreviewWithNothingRunningStarts() {
        assertEquals(CommitOutcome.STARTED, commitOutcomeFor(hasPreview = true, isActive = false))
    }

    /**
     * The two non-starting outcomes are distinct values, so they cannot silently share a sentence.
     *
     * Stated as an assertion because the failure mode is a refactor making one of them an alias of
     * the other — at which point every `when` that distinguishes them still compiles.
     */
    @Test
    fun theTwoWaysOfNotStartingAreDifferentValues() {
        assertTrue(CommitOutcome.BUSY != CommitOutcome.NO_PREVIEW)
        assertEquals(3, CommitOutcome.entries.size)
    }
}
