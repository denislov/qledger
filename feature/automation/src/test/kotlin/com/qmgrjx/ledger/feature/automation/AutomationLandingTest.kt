package com.qmgrjx.ledger.feature.automation

import com.qmgrjx.ledger.core.model.AutomationBlock
import com.qmgrjx.ledger.core.model.AutomationEntry
import com.qmgrjx.ledger.core.model.AutomationLanding
import com.qmgrjx.ledger.core.model.AutomationSection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Which entry shows the section chips, what the title says, and which block it lands on.
 *
 * The user's complaint was concrete: pressing 「云端备份」 in settings landed on the backup section
 * with a row of four chips on top, three of which led away from the job they had just asked for. The
 * rule that fixes it is "the chips belong to the area, not to the screen", so it is asserted here
 * rather than left to whoever next edits the settings list.
 */
class AutomationLandingTest {

    @Test
    fun oneJobEntryHasNoChipsAndTheAreaEntryDoes() {
        assertTrue("整块进来要能换板块", AutomationLanding.Sections.showsSectionChips)
        AutomationEntry.entries.forEach { entry ->
            assertTrue(
                "「${entry.title}」是从设置里点名进来的，不该在顶上摆另外三个板块",
                !AutomationLanding.FromSettings(entry).showsSectionChips,
            )
        }
    }

    @Test
    fun theTitleIsTheRowTheUserPressed() {
        // Word for word the settings row, so the screen confirms the choice instead of renaming it.
        // 「自动记账」 and 「自动分类」 are two rows and must not both come back as 「自动规则」.
        assertEquals("自动记账", AutomationEntry.RULES.title)
        assertEquals("自动分类", AutomationEntry.CATEGORY.title)
        assertEquals("导入账单", AutomationEntry.IMPORT.title)
        assertEquals("云端备份", AutomationEntry.CLOUD.title)
        assertEquals("换机备份", AutomationEntry.MIGRATE.title)
        assertEquals("AI 记账", AutomationEntry.AI.title)
    }

    /**
     * Two rows share the backup section, and they must not land on the same block.
     *
     * 「云端备份」 asks for a network form; 「换机备份」 asks for an offline file. Landing both at the
     * top of the section handed the second one the first one's form — measured on device before this
     * test existed: pressing 「换机备份」 showed 网盘地址 / 网盘账号 / 网盘应用密码, and the offline card
     * was a full screen below.
     */
    @Test
    fun theTwoBackupRowsShareASectionButNotABlock() {
        assertEquals(AutomationSection.BACKUP, AutomationEntry.CLOUD.section)
        assertEquals(AutomationSection.BACKUP, AutomationEntry.MIGRATE.section)
        assertNotEquals(
            "两行都落在同一块，等于「换机备份」又看到网盘那张表",
            AutomationEntry.CLOUD.block,
            AutomationEntry.MIGRATE.block,
        )
        assertEquals(
            "「换机备份」要落在它自己那块，不是网盘那块",
            AutomationBlock.Backup.OFFLINE,
            AutomationEntry.MIGRATE.block,
        )
        assertEquals(
            "「云端备份」要落在网盘那块",
            AutomationBlock.Backup.NETWORK,
            AutomationEntry.CLOUD.block,
        )
    }

    /**
     * The two rules rows are two jobs, measured rather than assumed.
     *
     * The section holds `intro_rules` + `accessibility_card` + `deep_capture_card` (all about reading
     * a payment as it happens) and then `rules_card`, whose own title is 「自动归类规则」 and whose
     * subtitle is 「自己定：看到哪些字，就归到哪个分类」. A user who pressed 「自动分类」 has no reason
     * to be shown three cards about payment capture, so they are separate blocks.
     */
    @Test
    fun theTwoRulesRowsAreTwoBlocksAndEachSaysItsOwnName() {
        assertEquals(AutomationSection.RULES, AutomationEntry.RULES.section)
        assertEquals(AutomationSection.RULES, AutomationEntry.CATEGORY.section)
        assertNotEquals(
            "两行落在同一块，等于「自动分类」还是看到付款识别的三张卡",
            AutomationEntry.RULES.block,
            AutomationEntry.CATEGORY.block,
        )
        assertEquals("自动记账", AutomationEntry.RULES.title)
        assertEquals("自动分类", AutomationEntry.CATEGORY.title)

        val category = AutomationLanding.FromSettings(AutomationEntry.CATEGORY)
        assertTrue("「自动分类」要画规则那卡", category.drawsBlock(AutomationSection.RULES, AutomationBlock.Rules.CATEGORY))
        assertTrue(
            "「自动分类」不能把三张付款识别卡也画出来",
            !category.drawsBlock(AutomationSection.RULES, AutomationBlock.Rules.PAYMENT),
        )

        val payment = AutomationLanding.FromSettings(AutomationEntry.RULES)
        assertTrue("「自动记账」要画付款识别那块", payment.drawsBlock(AutomationSection.RULES, AutomationBlock.Rules.PAYMENT))
        assertTrue(
            "「自动记账」不能把分类规则也画出来",
            !payment.drawsBlock(AutomationSection.RULES, AutomationBlock.Rules.CATEGORY),
        )
    }

    /**
     * A one-job page draws its own block and nothing else, and that is what makes the page solo.
     *
     * This is the part that a scroll offset could not do: measured on device, 「换机备份」 still
     * opened with the cloud form's tail on top, because the offline card is shorter than the screen
     * and the list clamps at its maximum scroll. Not drawing the neighbour at all cannot have that
     * failure mode.
     */
    @Test
    fun aSoloPageDrawsItsOwnBlockAndDropsTheOther() {
        val migrate = AutomationLanding.FromSettings(AutomationEntry.MIGRATE)
        assertTrue(
            "换机备份要画它自己那块",
            migrate.drawsBlock(AutomationSection.BACKUP, AutomationBlock.Backup.OFFLINE),
        )
        assertTrue(
            "换机备份不能把网盘那张表也画出来",
            !migrate.drawsBlock(AutomationSection.BACKUP, AutomationBlock.Backup.NETWORK),
        )

        val cloud = AutomationLanding.FromSettings(AutomationEntry.CLOUD)
        assertTrue(
            "云端备份要画网盘那块",
            cloud.drawsBlock(AutomationSection.BACKUP, AutomationBlock.Backup.NETWORK),
        )
        assertTrue(
            "云端备份不能把换机备份那块也画出来",
            !cloud.drawsBlock(AutomationSection.BACKUP, AutomationBlock.Backup.OFFLINE),
        )
    }

    /**
     * Only the section the user came in through is filtered.
     *
     * The screen can move itself to another section: 「去开启自动记录」 on 待确认 goes to 自动规则. That
     * move was not a request for one block of 自动规则, and filtering would blank it down to whatever
     * block 0 happens to be — on 自动规则 that would silently drop the rules list.
     */
    @Test
    fun theOtherSectionsStayWholeWhenTheScreenMovesItself() {
        AutomationEntry.entries.forEach { entry ->
            val landing = AutomationLanding.FromSettings(entry)
            AutomationSection.entries.filter { it != entry.section }.forEach { other ->
                (0 until other.blocks).forEach { block ->
                    assertTrue(
                        "「${entry.title}」进来后被移到 ${other.label}，那一页要完整",
                        landing.drawsBlock(other, block),
                    )
                }
            }
        }
    }

    @Test
    fun everyEntryDrawsABlockThatExistsAndTheAreaDrawsThemAll() {
        AutomationEntry.entries.forEach { entry ->
            assertTrue(
                "「${entry.title}」的 block 不能是负数",
                entry.block >= 0,
            )
            assertTrue(
                "「${entry.title}」落在了它那个板块没有的一块上，那一页会是空白",
                entry.block < entry.section.blocks,
            )
        }
        // The area form drops nothing, or the four chips would lead to half-empty pages.
        AutomationSection.entries.forEach { section ->
            (0 until section.blocks).forEach { block ->
                assertTrue(
                    "整块进来时 ${section.label} 的第 $block 块要画",
                    AutomationLanding.Sections.drawsBlock(section, block),
                )
            }
        }
    }

    /**
     * The title always names what is on screen, and a solo page falls back to the chip's words when
     * the screen has moved itself somewhere else.
     */
    @Test
    fun theTitleNamesWhatIsOnScreenAfterTheLinkMoves() {
        assertEquals("自动记账", AutomationLanding.Sections.titleFor(AutomationSection.BACKUP))

        val ai = AutomationLanding.FromSettings(AutomationEntry.AI)
        assertEquals("AI 记账", ai.titleFor(AutomationSection.PENDING))
        // Pressing 「去开启自动记录」 moves 待确认 → 自动规则; the title must follow, or it keeps
        // naming a section the user is not looking at.
        assertEquals("自动规则", ai.titleFor(AutomationSection.RULES))

        assertEquals(
            "两个都开备份板块，标题各用自己的话",
            "云端备份/换机备份",
            listOf(
                AutomationLanding.FromSettings(AutomationEntry.CLOUD).titleFor(AutomationSection.BACKUP),
                AutomationLanding.FromSettings(AutomationEntry.MIGRATE).titleFor(AutomationSection.BACKUP),
            ).joinToString("/"),
        )
    }

    @Test
    fun theSectionOrderMatchesTheRouteAndTheChipOrder() {
        // automation?tab=N is a published route shape; reordering would silently land users on
        // a different section after an upgrade.
        assertEquals(
            listOf(
                AutomationSection.PENDING,
                AutomationSection.IMPORT,
                AutomationSection.RULES,
                AutomationSection.BACKUP,
            ),
            AutomationSection.entries.toList(),
        )
        assertEquals(0, AutomationSection.PENDING.ordinal)
        assertEquals(1, AutomationSection.IMPORT.ordinal)
        assertEquals(2, AutomationSection.RULES.ordinal)
        assertEquals(3, AutomationSection.BACKUP.ordinal)
    }

    @Test
    fun aRouteFromAnOlderVersionCannotLandOutsideTheList() {
        assertEquals(AutomationSection.PENDING, AutomationSection.ofOrdinal(-1))
        assertEquals(AutomationSection.BACKUP, AutomationSection.ofOrdinal(99))
        assertEquals(AutomationSection.RULES, AutomationSection.ofOrdinal(2))
    }

    /**
     * The section's own words are only what the chip says, never a page title.
     *
     * This is the original bug in one assertion: 「换机备份」 was titled 「备份与恢复」 because the
     * screen took its title from the section. The label stays because the chip needs words, but no
     * entry may take its title from it — two rows open one section and each says something else.
     */
    @Test
    fun theSectionLabelIsAChipWordNotAPageTitle() {
        assertEquals(
            listOf("待确认", "导入导出", "自动规则", "云端备份"),
            AutomationSection.entries.map { it.label },
        )
        AutomationEntry.entries.forEach { entry ->
            assertEquals(
                "「${entry.title}」的标题必须用自己的话",
                entry.title,
                AutomationLanding.FromSettings(entry).titleFor(entry.section),
            )
        }
        // 换机备份 and 云端备份 share a section, and their titles cannot be the section's words.
        assertTrue(
            "共享板块的那一行如果把板块名当标题，就回到原来的 bug 了",
            AutomationLanding.FromSettings(AutomationEntry.MIGRATE)
                .titleFor(AutomationSection.BACKUP) != AutomationSection.BACKUP.label,
        )
    }
}
