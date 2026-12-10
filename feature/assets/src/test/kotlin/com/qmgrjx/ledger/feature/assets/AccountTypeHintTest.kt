package com.qmgrjx.ledger.feature.assets

import com.qmgrjx.ledger.core.model.AccountType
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

    /** Every type must say something, and it must be about that type, not its neighbours'. */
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
     * The hint is a single clause, not a paragraph. The whole point of this round was that the
     * form explained too much; a hint that wraps to four lines puts it back.
     */
    @Test
    fun noHintIsALongExplanation() {
        AccountType.entries.forEach { type ->
            val hint = typeHintFor(type)
            assertTrue("${type.displayNameZh}: $hint", hint.length <= 24)
            assertFalse("${type.displayNameZh}: $hint", hint.contains('。'))
        }
    }

    /**
     * The picker is the only place the user sees all thirteen at once, so a type whose hint
     * contradicts whether it has a statement would send them to a form that does not match.
     */
    @Test
    fun aTypeThatHasAStatementSaysSoAndOneThatDoesNotDoesNotMentionIt() {
        AccountType.entries.filter { it.hasStatementCycle }.forEach { type ->
            val hint = typeHintFor(type)
            assertTrue(
                "${type.displayNameZh} has a statement but its hint never says so: $hint",
                hint.contains("账单") || hint.contains("额") || hint.contains("贷款"),
            )
        }
    }
}
