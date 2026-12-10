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
     * Sections split into blocks are [AutomationSection.BACKUP] and [AutomationSection.RULES] — see
     * [AutomationBlock]. It filters rather than scrolls: an earlier version scrolled the list to the
     * block's index, and on device 「换机备份」 still opened with the cloud form's tail on screen,
     * because a block shorter than the viewport cannot be scrolled to the top.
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
     * Every section but the backup and rules ones is a single job and has exactly one block.
     * Declared here so that [AutomationEntry.block] can be checked against it: a row pointing at
     * block 1 of a one-block section would draw an empty page, and nothing else would notice.
     */
    val blocks: Int,
) {
    /** AI 记账 + the queue of captured drafts waiting for confirmation. */
    PENDING("待确认", blocks = 1),

    /** Import a statement, export the ledger. */
    IMPORT("导入导出", blocks = 1),

    /**
     * Two blocks: recognising payments, and the category rules.
     *
     * Measured, not assumed: the section holds `accessibility_card` + `deep_capture_card` (both
     * about reading a payment as it happens) and then `rules_card`, whose own title is
     * 「自动归类规则」 and whose subtitle is 「自己定：看到哪些字，就归到哪个分类」. They share a
     * section because they answer one question — "how do I stop typing every entry" — and a user
     * who pressed 「自动分类」 has no reason to be shown three cards about payment capture.
     */
    RULES("自动规则", blocks = 2),

    /**
     * Two blocks: the cloud backup card and the offline encrypted file card.
     *
     * They share one section because they answer one question — "how do I get my ledger back" —
     * with two answers, one needing a network and one not.
     */
    BACKUP("云端备份", blocks = 2),
    ;

    companion object {
        /**
         * Clamped as a defence, not as a patch for a past release: no shipped version ever built a
         * route value outside this list, and the only caller passes `tab` from the route. It is here
         * for a *future* encoding — or a partial build — that names a section this build does not
         * have, so that it lands on a real page instead of throwing.
         */
        fun ofOrdinal(raw: Int): AutomationSection = entries[raw.coerceIn(0, entries.lastIndex)]
    }
}

/**
 * The settings rows that open the automation screen, one constant per row.
 *
 * [title] is the row's own label, word for word, so the screen confirms the choice the user made
 * instead of renaming it. That is why 「自动记账」 and 「自动分类」 are two entries and not one:
 * they are two different rows in settings, and one constant cannot print two titles.
 *
 * [block] is which block of [section] this row is about — see [AutomationBlock]. Block 0 also
 * brings the section's one-sentence intro, because that sentence describes the section from the
 * first block's point of view; later blocks do not, since it would describe a different job.
 *
 * In a section that is split into blocks, a solo page draws **only** this block. The earlier attempt
 * scrolled the list to the block's index instead, and it did not work: measured on device,
 * 「换机备份」 still opened with the cloud form's tail (网盘地址 / 网盘账号 / 网盘应用密码) filling the
 * top of the screen, because the offline card is shorter than the viewport and the list clamps at
 * its maximum scroll offset. Scrolling cannot put a block at the top when there is not enough
 * content below it.
 *
 * A block is only a block when it is a *different job*: two cards asking for the same kind of input
 * (导入账单 next to 导出账本) stay on one page, because hiding the second would take away the only
 * way to reach it from that row.
 */
enum class AutomationEntry(
    val title: String,
    val section: AutomationSection,
    val block: Int,
) {
    /** 「自动记账」 — recognising a payment and recording it. The row's own words, not 「自动规则」. */
    RULES("自动记账", AutomationSection.RULES, block = AutomationBlock.Rules.PAYMENT),

    /** 「自动分类」 — the keyword rules that override the guessed category. */
    CATEGORY("自动分类", AutomationSection.RULES, block = AutomationBlock.Rules.CATEGORY),

    /** 「AI 记账」. */
    AI("AI 记账", AutomationSection.PENDING, block = 0),

    /** 「导入微信 / 支付宝账单」. */
    IMPORT("导入账单", AutomationSection.IMPORT, block = 0),

    /** 「云端备份」 — the network form, which is the first block of the backup section. */
    CLOUD("云端备份", AutomationSection.BACKUP, block = AutomationBlock.Backup.NETWORK),

    /** 「换机备份」 — the offline encrypted file, the second block of the same section. */
    MIGRATE("换机备份", AutomationSection.BACKUP, block = AutomationBlock.Backup.OFFLINE),
    ;
}

/**
 * The blocks of the two sections that are split, named.
 *
 * The rows pick a block and the screen asks whether to draw it, so the numbers are a contract
 * between the two, and no test would catch an off-by-one: the wrong number would show one job and
 * hide the other, quietly. Naming them keeps the literal out of both places, and lets a test assert
 * which row means which block.
 */
object AutomationBlock {

    /** Blocks of [AutomationSection.BACKUP], in screen order. */
    object Backup {
        /** The network form: 网盘地址, 网盘账号, 网盘应用密码. What 「云端备份」 asks for. */
        const val NETWORK: Int = 0

        /** The offline encrypted file, generated on the phone. What 「换机备份」 asks for. */
        const val OFFLINE: Int = 1
    }

    /** Blocks of [AutomationSection.RULES], in screen order. */
    object Rules {
        /**
         * 「付款页面自动识别」 + 「深度自动识别」. What 「自动记账」 asks for.
         *
         * This block keeps the section's intro sentence, because that sentence is about a payment
         * being recorded without typing.
         */
        const val PAYMENT: Int = 0

        /**
         * 「自动归类规则」. What 「自动分类」 asks for.
         *
         * Carries its own title and subtitle — 「自己定：看到哪些字，就归到哪个分类」 — so a solo page
         * opening here still says what it is before the first control. The intro sentence is not
         * drawn, because it describes payment capture.
         */
        const val CATEGORY: Int = 1
    }
}
