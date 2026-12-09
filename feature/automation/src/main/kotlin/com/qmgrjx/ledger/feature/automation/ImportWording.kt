package com.qmgrjx.ledger.feature.automation

import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.Money

/**
 * The sentences the import screen says, as plain functions.
 *
 * They live here rather than inside the composables for one reason: every import bug found so far
 * that a user could *read* was a wording bug. A count that referred to a list truncated at five
 * groups. A button that priced one set of rows and re-ran another. A total that was offered as the
 * expected value in a state where it could not be reached. None of those needed a device to catch —
 * they needed the sentence to be a function of numbers somebody had checked.
 *
 * So: no `@Composable`, no `Context`, no `String` built from a `remember`. Every sentence below is a
 * function of counts and of which sheets have been committed, which means every sentence below can
 * be asserted in a unit test that runs in milliseconds.
 */

/** What the user calls each half of a 一木 export. Never the enum name. */
internal fun sheetName(kind: BillSheetKind): String = when (kind) {
    BillSheetKind.BILLS -> "账单"
    BillSheetKind.TRANSFERS -> "转账还款"
}

/**
 * The half of the export that has been committed but whose companion has not, or null when there is
 * nothing to say.
 *
 * Null in two different situations, both deliberately silent:
 *
 * - **Nothing committed yet.** Before the first import the user is looking at a preview and a
 *   「另一张表还没导」 card would be a warning about work they have not started.
 * - **Both committed.** That is the finished state, and the wording disappears by itself rather
 *   than needing a flag cleared.
 *
 * The sentence names the sheet (`账单`, `转账还款`) and never a position in a list. This screen shows
 * the unmatched groups truncated at five, so "上面那张" / "第一个" can point at a row that is not on
 * the screen — the same mistake that once made a note say 「上面这些」 about six groups of which five
 * were visible.
 */
internal fun missingCompanionSentence(committed: Set<BillSheetKind>): String? {
    val bills = BillSheetKind.BILLS in committed
    val transfers = BillSheetKind.TRANSFERS in committed
    return when {
        bills && transfers -> null
        !bills && !transfers -> null
        // Only spending arrived: every repayment is missing, so no credit line's debt moves and the
        // result screen still said the import succeeded.
        bills -> "现在只有平日记的消费，还款和转账还没进来 —— 信用卡和贷款的欠款不会跟着变。" +
            "把一木的「转账还款」那张表也导进来，两边才算齐。"
        else -> "现在只有还款和转账，平日记的消费还没进来 —— 账本会看着有钱，其实花掉的都没有。" +
            "把一木的「账单」那张表也导进来，两边才算齐。"
    }
}

/**
 * The line under the stand-in button that says the button only covers one sheet.
 *
 * The button reads `importResult` (what the last commit left unhandled) and re-runs `importPreview`
 * (whatever file is selected now), and each of those is replaced on every commit. So its reach is
 * one sheet, always — not because of a limitation we could lift cheaply, but because one preview
 * holds one file. Saying so is the whole fix for `867`: the number was right and the sentence around
 * it was not.
 *
 * Null for a file that is not one of 一木's pair: a third-party CSV has no other half, and telling its
 * user to go find one would be false.
 */
internal fun standInScopeSentence(
    rows: Int,
    sheet: BillSheetKind?,
    companionCommitted: Boolean,
): String? {
    if (sheet == null) return null
    val mine = "这次只补「${sheetName(sheet)}」这张表里的 $rows 笔"
    return if (companionCommitted) {
        "$mine，另一张表里的要再选一次那个文件。"
    } else {
        "$mine。"
    }
}

/**
 * The sentence above the stand-in button when the account already exists, so the button only maps
 * and re-runs instead of creating anything.
 *
 * Says what the button will do, in rows: 「把这 N 笔记进去」. It used to say 「补进来」 with no count at
 * all, which read as "all of them" while `gapRows` only ever came from the current preview.
 */
internal fun standInExistingAccountSentence(rows: Int): String =
    "把这 $rows 笔记到这个账户里。已经导进来的不会重复，只补还没进来的那些。"

/**
 * True once both halves of the export have been committed — the one point where the account mapping
 * may be cleared without breaking anything.
 *
 * The other two candidate points are both wrong, and both were tried before this was written:
 *
 * - **On every commit** breaks the retry chain. `mapAccountAndRetry` writes a mapping and
 *   immediately re-runs the import; clearing there re-fails the rows the mapping had just fixed, so
 *   a migration with eighteen missing accounts never converges.
 * - **On every file selection** costs the user a second click and buys almost nothing: the two
 *   sheets share thirteen of the transfer sheet's fourteen account names, so a name mapped on one
 *   sheet reports itself as unmatched again on the other.
 *
 * A migration is over when both halves are in, which is a fact this app already knows — it is the
 * same fact `missingCompanionSentence` reports.
 */
internal fun isMigrationFinished(committed: Set<BillSheetKind>): Boolean =
    BillSheetKind.BILLS in committed && BillSheetKind.TRANSFERS in committed

/**
 * Whether to offer the 「清空对应关系」 button.
 *
 * Only when there is something to clear and clearing it cannot cost the user a row: both halves are
 * committed (so nothing is waiting on a mapping), and at least one name was mapped by hand.
 */
internal fun shouldOfferMappingReset(committed: Set<BillSheetKind>, mappedNameCount: Int): Boolean =
    mappedNameCount > 0 && isMigrationFinished(committed)

/**
 * The account picker's contents, split so that nothing important can be truncated away.
 *
 * The list used to be `candidates.take(12)` over accounts ordered by `sortOrder`. The stand-in payer
 * is stored at sort order 999 precisely so it stays out of the way of everyday accounts, which means
 * with twenty-five accounts it sorted 24th and was cut — and it is the account the user just created
 * and is now trying to select. The copy then told the user to go pin it in another screen, which is
 * asking them to repair something the list should have done.
 *
 * Pinned accounts sort to a negative order, so "pinned" needs no extra field: it is `sortOrder < 0`.
 */
internal data class AccountPickerSections(
    /** Always shown first: accounts the user pinned, plus the stand-in payer when it exists. */
    val always: List<Account>,
    val recent: List<Account>,
    val overflow: List<Account>,
) {
    val visible: List<Account> get() = always + recent
}

/**
 * Splits the picker so the stand-in payer can never be truncated.
 *
 * Two kinds of account are kept unconditionally, and for different reasons:
 *
 * - **Pinned** (`sortOrder < 0`): the user put them on top, so demoting them here would contradict a
 *   choice they made on another screen.
 * - **[standInName] when it exists**: it is stored at sort order 999 *on purpose* (a placeholder has
 *   no business among accounts used every day), which is exactly what pushed it past the old
 *   `take(12)` limit. It is also the account the user just created and is now looking for.
 */
internal fun accountPickerSections(
    candidates: List<Account>,
    standInName: String,
    maxRecent: Int = RECENT_ACCOUNT_LIMIT,
): AccountPickerSections {
    val always = mutableListOf<Account>()
    val rest = mutableListOf<Account>()
    candidates.forEach { account ->
        val keep = account.sortOrder < 0 || account.name == standInName
        if (keep) always += account else rest += account
    }
    return AccountPickerSections(
        always = always,
        recent = rest.take(maxRecent),
        overflow = rest.drop(maxRecent),
    )
}

/**
 * How many accounts the picker is not showing, said as a number rather than as 「还有几个」.
 *
 * The overflow count is stated so the screen never claims a list is complete when it is not; the
 * picker also always keeps the stand-in payer visible, so this number is only about the tail.
 */
internal fun hiddenAccountSentence(hidden: Int): String? =
    if (hidden <= 0) null else "另外还有 $hidden 个账户没列在这里。如果找不到，先在「资产」里把它置顶。"

/** How many non-pinned accounts the picker shows before the tail is folded away. */
internal const val RECENT_ACCOUNT_LIMIT: Int = 10

/**
 * Whether the preview card is still the right place to say "the other half is missing".
 *
 * The preview card has to say it: before anything is confirmed it is the only thing on screen, and
 * 「另一张表还没导」 is exactly what the user must know before pressing confirm.
 *
 * The result card says the same thing more accurately, because by then the app knows which halves are
 * really written rather than which files were read. The two are not alternatives — one hands over to
 * the other — and the preview block stays on screen after a partial import, which is precisely the
 * situation where the result card exists (a file that keeps a preview keeps it because rows failed).
 * Left ungated, a 788-row import with 786 failures drew both sentences a few lines apart and read as
 * the app saying one thing twice.
 *
 * [resultExplainsCompanion] rather than "a result exists": after a rolled-back import the result card
 * is on screen but says nothing about the companion half (nothing was committed, so there is no half
 * to report), and then the preview card is still the only source. Saying "there is a result" would
 * silence both.
 */
internal fun shouldShowCompanionPrompt(
    companionMissing: Boolean,
    resultExplainsCompanion: Boolean,
): Boolean = companionMissing && !resultExplainsCompanion

/**
 * Whether the result card is the one currently telling the user about the missing half.
 *
 * Deliberately the same expression the card itself renders, so the two can never disagree about
 * whether that sentence is on screen. `rolledBack` is not part of it: the card describes which halves
 * are committed, not what this commit did, so it keeps drawing the sentence after a rollback — and it
 * is the better speaker there too, because the preview belongs to a file the app has already read.
 */
internal fun resultExplainsCompanion(
    hasResult: Boolean,
    committed: Set<BillSheetKind>,
): Boolean = hasResult && missingCompanionSentence(committed) != null

/**
 * What happened when the screen asked to run the file it already has.
 *
 * Three outcomes, not a Boolean, because the two ways of doing nothing need *opposite* advice:
 *
 * - [BUSY]: another import is in flight — wait, then press again.
 * - [NO_PREVIEW]: no file is selected at all — nothing is coming, so waiting would be waiting
 *   forever. The file has to be chosen again.
 *
 * Collapsing them into "did not start" produced a sentence that told the user to wait for a batch
 * that did not exist. [NO_PREVIEW] is reachable with no import running: import a file that leaves
 * failures behind, press 「先不导入」, and the result card stays on screen with no preview under it.
 */
/*
 * Public, not internal: `AutomationViewModel.commitBillPreview` returns it, and a public
 * function cannot expose an internal type. It is a UI contract either way.
 */
enum class CommitOutcome { STARTED, BUSY, NO_PREVIEW }

/**
 * Which outcome a commit attempt would have, from the only two things that decide it.
 *
 * Split out of the view model so the easily-mistaken case is asserted without a database: no preview
 * with nothing running is [NO_PREVIEW], not [BUSY]. Writing that branch as BUSY is the whole bug this
 * exists to prevent — it compiles, it reads fine, and it tells the user to wait for nothing.
 */
internal fun commitOutcomeFor(hasPreview: Boolean, isActive: Boolean): CommitOutcome = when {
    !hasPreview -> CommitOutcome.NO_PREVIEW
    isActive -> CommitOutcome.BUSY
    else -> CommitOutcome.STARTED
}

/**
 * One line of the 「没能导入」 list: what the row was, never where it sat.
 *
 * It used to read 「第 N 行」, computed as `index + 1` among the drafts. That is not the line in the
 * user's spreadsheet — the parser drops rows first, and on the reference export 54 dropped fee rows
 * sit among the 788 kept ones, so the number was wrong for every single row, by up to 55. A row
 * number that is off by a few is worse than no row number: the user checks one line in Excel, sees
 * the wrong transaction, and stops believing the count as well as the row.
 *
 * The amount is what is left, and it is a clue rather than a key.
 *
 * Numbers below are from the 788 kept rows of the reference export, and the sign convention matters
 * enough to state: the same file yields 224, 226 or 241 unique amounts depending on whether `abs()`
 * is applied to every row or only to the rows the parser actually unsigns. A percentage quoted
 * without that convention is not reproducible, and this comment exists because two of us produced
 * two different answers on the same file and both were "right".
 *
 * Counting what the screen really prints — magnitude for ordinary rows, sign kept for a balance
 * correction, because that is what `BillImportExportEngine` stores — of the 788 rows the amount
 * alone narrows the file to one row for 226 (29%), and amount plus account name, which the detail
 * already carries, reaches 305 (39%). The rest repeat: 53 rows at ¥0.05, 48 at ¥10.00.
 *
 * The other conventions, for anyone re-measuring:
 *
 *     abs() on every row, corrections included   224 unique (28%), 305 with account, 2.60/amount
 *     sign kept on every row                     241 unique (31%), 317 with account, 2.48/amount
 *     as stored (this comment's numbers)         226 unique (29%), 305 with account, 2.59/amount
 *
 * None of this makes it worse than what it replaced.「第 N 行」 was wrong for every single row and
 * looked exact, so it sent the user to a real but unrelated transaction; this points into the right
 * neighbourhood and is honest about being a neighbourhood. But it is a starting point for the eye,
 * not a search that returns one hit, and the KDoc must not promise otherwise.
 *
 * [hideAmount] is passed to [Money.format] rather than masking here, so 「隐藏金额」 behaves exactly
 * as it does everywhere else in the app instead of growing a second definition of "hidden". It
 * matters more on this line than anywhere else: a failed row is an amount the user really does have,
 * printed on a screen they may well be holding in public — which is the entire reason the setting
 * exists. A batch-level failure carries no amount (0), and then the line is the reason alone rather
 * than a masked zero.
 *
 * Known gap, left deliberately: other places on this screen still print amounts unmasked.
 *
 * Stated as a criterion rather than a list, because a list reads as complete and is not — I first
 * wrote "the preview rows and the fee note" and there were three. To find them:
 *
 *     grep -n "Money(" feature/automation/src/main/kotlin/.../AutomationScreen.kt
 *
 * Every hit inside the import section either passes `hideAmount` already, or is this function.
 * Fixing the rest is its own round; this flag exists so the work does not have to invent it twice.
 */
internal fun failedRowSentence(
    amountScaled: Long,
    reasonText: String,
    detail: String = "",
    hideAmount: Boolean = false,
): String {
    val tail = if (detail.isNotBlank() && detail != reasonText) "（$detail）" else ""
    return when {
        amountScaled == 0L -> "· $reasonText$tail"
        else -> "· ${Money(amountScaled).format(hideAmount = hideAmount)}：$reasonText$tail"
    }
}


