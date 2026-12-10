package com.qmgrjx.ledger.core.model

/**
 * Where the user was standing when they asked for the automation screen, and therefore how much of
 * it they asked to see.
 *
 * The screen has four sections (待确认 / 导入导出 / 自动规则 / 云端备份). They are separate jobs:
 * nobody opens 「云端备份」 and also wants 「自动规则」. So the screen is entered in one of two ways,
 * and the difference is a fact about the *request*, not about the screen:
 *
 * - [Sections] — the whole thing. Shows the four section chips so the user can move between them.
 *   This is the only form a launcher shortcut or a link from the capture notification may use: both
 *   mean "the automation area", and neither names one job.
 * - [FromSettings] — one settings row, by name. No chips: the user asked for that job, and a row of
 *   three other jobs on top of it invites them to wander off it.
 *
 * Modelled as a value rather than a `solo: Boolean` because the two cases carry different data:
 * [FromSettings] must also know *which* row, and it must know the words to print in the title bar.
 * A boolean plus an int lets the caller build 「换机备份」 landing on a section titled something else —
 * which compiles. Here it cannot be expressed.
 */
sealed interface AutomationLanding {

    /**
     * Whether the four section chips are drawn.
     *
     * Part of the value, not of the screen, because it answers "what did the user ask for" — and
     * because a rule that lives in a composable can only be checked by looking at it.
     */
    val showsSectionChips: Boolean

    /**
     * What the title bar says while [section] is on screen.
     *
     * A section, not "nothing", because the screen can end up on a section the user did not ask
     * for: the 「去开启自动记录」 button on the 待确认 page moves to 自动规则 by itself. The rule is
     * therefore "the title names what is on screen, always" — after that button is pressed the
     * title must say 自动规则, not keep saying the row the user came in through.
     */
    fun titleFor(section: AutomationSection): String

    /**
     * Whether the block numbered [block] of [section] is drawn.
     *
     * Only [AutomationSection.BACKUP] has more than one block, so this is a no-op everywhere else —
     * see [AutomationEntry.block]. It filters rather than scrolls: an earlier version scrolled the
     * list to the block's index, and on device 「换机备份」 still opened with the cloud form's tail on
     * screen, because a block shorter than the viewport cannot be scrolled to the top.
     */
    fun drawsBlock(section: AutomationSection, block: Int): Boolean

    /** The automation area as a whole: four sections, chips to move between them. */
    data object Sections : AutomationLanding {
        override val showsSectionChips: Boolean get() = true

        override fun titleFor(section: AutomationSection): String = "自动记账"

        override fun drawsBlock(section: AutomationSection, block: Int): Boolean = true
    }

    /**
     * One row of the settings list, opened on its own.
     *
     * The entry — not the section — is what the user pressed, and two entries can share a section
     * while naming different things. That is why this carries [AutomationEntry] and not
     * [AutomationSection]: the title must be the row's own words, and only that row's own block is
     * drawn.
     */
    data class FromSettings(val entry: AutomationEntry) : AutomationLanding {
        override val showsSectionChips: Boolean get() = false

        override fun titleFor(section: AutomationSection): String =
            if (section == entry.section) entry.title else section.label

        /*
         * The other sections stay whole. The screen can be moved to one of them by its own button
         * (「去开启自动记录」 on 待确认 goes to 自动规则), and the user was not sent there to see one
         * block of it — filtering would blank the page down to whatever block 0 happens to be.
         */
        override fun drawsBlock(section: AutomationSection, block: Int): Boolean =
            section != entry.section || block == entry.block
    }
}

/**
 * The four jobs the automation screen does.
 *
 * The ordinal is part of the route (`automation?tab=N`) and of the existing chip order, so it is
 * kept as the declaration order and must not be rearranged.
 */
enum class AutomationSection(
    /**
     * The words already printed on this section's chip.
     *
     * Not a page title: two rows can open one section naming different things, so a page title must
     * come from [AutomationEntry.title]. This is only what the chip says, and what the title falls
     * back to when the user is on a section they did not enter through.
     */
    val label: String,

    /**
     * How many blocks this section holds, counted from 0.
     *
     * Every section but the backup one is a single job and has exactly one block. Declared here so
     * that [AutomationEntry.block] can be checked against it: a row pointing at block 1 of a
     * one-block section would draw an empty page, and nothing else would notice.
     */
    val blocks: Int,
) {
    /** AI 记账 + the queue of captured drafts waiting for confirmation. */
    PENDING("待确认", blocks = 1),

    /** Import a statement, export the ledger. */
    IMPORT("导入导出", blocks = 1),

    /** Payment recognition and the category rules. */
    RULES("自动规则", blocks = 1),

    /**
     * Two blocks: the cloud backup card and the offline encrypted file card.
     *
     * They share one section because they answer one question — "how do I get my ledger back" —
     * with two answers, one needing a network and one not.
     */
    BACKUP("云端备份", blocks = 2),
    ;

    companion object {
        /** Clamped so a route built by an older version cannot land outside the list. */
        fun ofOrdinal(raw: Int): AutomationSection = entries[raw.coerceIn(0, entries.lastIndex)]
    }
}

/**
 * The settings rows that open the automation screen, one constant per row.
 *
 * [title] is the row's own label, word for word, so the screen confirms the choice the user made
 * instead of renaming it.
 *
 * [block] is which block of [section] this row is about, counted from 0 within the section. Block 0
 * also brings the section's one-sentence intro, because that sentence describes the section from the
 * first block's point of view; later blocks do not, since it would describe a different form.
 *
 * In a section that is split into blocks, a solo page draws **only** this block. The earlier attempt
 * scrolled the list to the block's index instead, and it did not work: measured on device,
 * 「换机备份」 still opened with the cloud form's tail (网盘地址 / 网盘账号 / 网盘应用密码) filling the
 * top of the screen, because the offline card is shorter than the viewport and the list clamps at
 * its maximum scroll offset. Scrolling cannot put a block at the top when there is not enough
 * content below it.
 *
 * Only the backup section is split, and deliberately so. The other sections draw several cards each
 * (导入导出 has the import card and the export card), but a block is only a block when it is a
 * *different form asking for different input*: the cloud card asks for a 网盘地址 and the offline card
 * asks for a file. A ledger export further down the import page is not an insult to someone who
 * pressed 导入账单 — and hiding it would take away the only way to reach export from that row. A
 * 坚果云 address form is a different matter.
 */
enum class AutomationEntry(
    val title: String,
    val section: AutomationSection,
    val block: Int,
) {
    /** 「自动记账」 and 「自动分类」 both mean the rules; 「自动记账」 is the umbrella, 「自动分类」 a part. */
    RULES("自动规则", AutomationSection.RULES, block = 0),

    /** 「AI 记账」. */
    AI("AI 记账", AutomationSection.PENDING, block = 0),

    /** 「导入微信 / 支付宝账单」. */
    IMPORT("导入账单", AutomationSection.IMPORT, block = 0),

    /** 「云端备份」 — the network form, which is the first block of the backup section. */
    CLOUD("云端备份", AutomationSection.BACKUP, block = AutomationBackupBlock.NETWORK),

    /** 「换机备份」 — the offline encrypted file, the second block of the same section. */
    MIGRATE("换机备份", AutomationSection.BACKUP, block = AutomationBackupBlock.OFFLINE),
    ;
}

/**
 * The blocks of [AutomationSection.BACKUP], named.
 *
 * The rows pick a block and the screen asks whether to draw it, so the numbers are a contract
 * between the two, and neither side is covered by a test that would catch an off-by-one: the wrong
 * number would show one job and hide the other, quietly. Naming them keeps the literal out of both
 * places, and lets a test assert which row means which block.
 */
object AutomationBackupBlock {
    /** The network form: 网盘地址, 网盘账号, 网盘应用密码. What 「云端备份」 asks for. */
    const val NETWORK: Int = 0

    /** The offline encrypted file, generated on the phone. What 「换机备份」 asks for. */
    const val OFFLINE: Int = 1
}
