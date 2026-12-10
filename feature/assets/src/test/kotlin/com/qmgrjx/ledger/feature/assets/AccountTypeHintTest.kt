package com.qmgrjx.ledger.feature.assets

import com.qmgrjx.ledger.core.model.AccountType
import com.qmgrjx.ledger.core.model.hasRevolvingLimit
import com.qmgrjx.ledger.core.model.hasStatementCycle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The form was six sections of explanation with a label above every box. What replaced it is a
 * label on the left and a value on the right, so the only thing left carrying words is the line
 * under each type in the picker.
 *
 * These assertions exist because that line is the one place a type can silently end up with no
 * description at all — the picker iterates AccountType.entries, so a new type without a sentence
 * would show a blank row and nobody would notice until a user did.
 */
class AccountTypeHintTest {

    /**
     * Every type must say something, and it must say something *different*. Length alone is not
     * the test: an earlier version had thirteen hints of twelve to nineteen characters, and nine of
     * them ended with the same four words, so the list read as one sentence printed nine times.
     */
    @Test
    fun everyTypeHasItsOwnSentence() {
        AccountType.entries.forEach { type ->
            val hint = typeHintFor(type)
            assertTrue("${type.displayNameZh} has no hint", hint.isNotBlank())
        }
        assertEquals(
            "two types describe themselves identically, so one of them is wrong",
            AccountType.entries.size,
            AccountType.entries.map { typeHintFor(it) }.toSet().size,
        )
    }

    /**
     * 「只有余额」 is a fact about a field that is not on screen yet. It answered "is there an 额度
     * box?" to a user who has typed nothing, and it was the same answer for nine of the thirteen
     * types — so it told him nothing about which one to pick. What the form does instead is not
     * draw the 额度 card for those types, which the user sees the moment he chooses one.
     */
    @Test
    fun noHintRepeatsTheMissingFieldClause() {
        AccountType.entries.forEach { type ->
            val hint = typeHintFor(type)
            assertFalse(
                "${type.displayNameZh}: $hint — 只有余额 says what the form lacks, not where the money is",
                hint.contains("只有余额"),
            )
        }
    }

    /**
     * The hint is a single clause, not a paragraph. The whole point of this round was that the
     * form explained too much; a hint that wraps to four lines puts it back.
     *
     * 14, down from 24: the longest hint is 12 characters, so a new sentence needing more than two
     * characters of slack is a sign the writer started explaining again rather than naming the
     * thing. The cap is here to stop the hints growing back, so it is set close to what they are.
     */
    @Test
    fun noHintIsALongExplanation() {
        AccountType.entries.forEach { type ->
            val hint = typeHintFor(type)
            assertTrue("${type.displayNameZh}: $hint", hint.length <= 14)
            assertFalse("${type.displayNameZh}: $hint", hint.contains('。'))
        }
    }

    /**
     * The picker is the only place the user sees all thirteen at once, so a type whose hint
     * contradicts whether it has a statement would send them to a form that does not match.
     *
     * Only the two types with a revolving limit may say 额度. A loan gets a 借款总额 box, so saying
     * 额度 of it would name a field the user will not find — the 网贷「可用 ¥50,000」 mistake, one
     * layer earlier.
     */
    @Test
    fun aTypeThatHasAStatementSaysSoAndTheRestDoNot() {
        AccountType.entries.filter { it.hasStatementCycle }.forEach { type ->
            val hint = typeHintFor(type)
            assertTrue(
                "${type.displayNameZh} has a statement but its hint never says so: $hint",
                hint.contains("账单") || hint.contains("额") || hint.contains("贷款"),
            )
        }
        AccountType.entries.filter { it.hasRevolvingLimit }.forEach { type ->
            assertTrue(
                "${type.displayNameZh} has a revolving limit but its hint never says 额度: " +
                    typeHintFor(type),
                typeHintFor(type).contains("额度"),
            )
        }
        AccountType.entries.filterNot { it.hasRevolvingLimit }.forEach { type ->
            assertFalse(
                "${type.displayNameZh} has no revolving limit but its hint says 额度: " +
                    typeHintFor(type),
                typeHintFor(type).contains("额度"),
            )
        }
    }
}
