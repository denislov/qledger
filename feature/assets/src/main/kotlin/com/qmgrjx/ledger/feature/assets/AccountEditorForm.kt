package com.qmgrjx.ledger.feature.assets

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.AccountLoanTerms
import com.qmgrjx.ledger.core.model.AccountProfile
import com.qmgrjx.ledger.core.model.AccountType
import com.qmgrjx.ledger.core.model.CurrencyCatalog
import com.qmgrjx.ledger.core.model.DEFAULT_BILLING_DAY
import com.qmgrjx.ledger.core.model.DEFAULT_REPAYMENT_DAY
import com.qmgrjx.ledger.core.model.Ledger
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.editingFields
import com.qmgrjx.ledger.core.model.hasStatementCycle
import com.qmgrjx.ledger.core.model.suggestedBillingDay
import com.qmgrjx.ledger.core.model.suggestedRepaymentDay
import com.qmgrjx.ledger.core.model.validateCardTerms
import com.qmgrjx.ledger.core.ui.components.IconRegistry
import java.time.LocalDate

/** What the form hands back. One object instead of eleven positional arguments. */
internal data class AccountDraft(
    val account: Account,
    val isPinned: Boolean,
)

/**
 * One chip per *distinct picture*: `wallet`/`cash`/`pay_wallet` all draw the same wallet, so only
 * one is offered. Labels are distinct too — two chips that look and read the same are not a choice.
 */
private val ACCOUNT_ICON_KEYS = listOf(
    "bank", "credit_card", "credit_pay", "loan", "mortgage", "prepaid",
    "wallet", "trending_up", "savings", "payments", "home", "valuable",
    "favorite", "work", "transfer", "chat_wallet",
)

private val ACCOUNT_COLORS = listOf(
    0xFF0E7C66L, 0xFF1565C0L, 0xFF07C160L, 0xFF6B4EFFL,
    0xFFEF6C00L, 0xFFC62828L, 0xFF00838FL, 0xFF546E7AL,
)

/** What the limit field is called for each kind of debt. */
private fun limitLabelFor(type: AccountType): String = when (type) {
    AccountType.CREDIT_CARD -> "总额度（这张卡最多能刷多少）"
    AccountType.CREDIT_PAY -> "总额度（白条 / 分付给的额度）"
    AccountType.LOAN -> "借款总额（一共借了多少）"
    AccountType.MORTGAGE -> "贷款总额（房贷车贷一共贷了多少）"
    else -> "总额度"
}

/**
 * The same label without the parenthetical, for the one-line read-back. A loan the editor called
 * 借款总额 must not be read back as 总额度: one field with two names is how the user stops
 * trusting the number.
 */
internal fun limitLabelShortFor(type: AccountType): String =
    limitLabelFor(type).substringBefore('（')

/** Whether the balance field means "how much is left" or "how much is still owed". */
private fun balanceFromInput(raw: String, owed: Boolean): Money? = runCatching {
    val amount = raw.trim().replace(",", "").ifEmpty { "0" }.toBigDecimal()
    Money.fromBigDecimal(if (owed) amount.negate() else amount)
}.getOrNull()

private fun Money.editText(): String = toBigDecimal().stripTrailingZeros().toPlainString()

private fun String.asOptionalDate(): LocalDate? = runCatching { LocalDate.parse(trim()) }.getOrNull()

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun AccountEditorForm(
    initial: Account?,
    defaultScopeLedgerId: Long?,
    ledgers: List<Ledger>,
    busy: Boolean,
    onDismiss: () -> Unit,
    onArchive: (() -> Unit)?,
    onCalibrate: (() -> Unit)?,
    onSave: (AccountDraft) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initial?.name.orEmpty()) }
    var type by rememberSaveable { mutableStateOf(initial?.type ?: AccountType.BANK) }
    var currency by rememberSaveable { mutableStateOf(initial?.currencyCode ?: "CNY") }
    var balanceStr by rememberSaveable { mutableStateOf("0") }
    var limitStr by rememberSaveable { mutableStateOf(initial?.principalOrLimit?.takeUnless { it.isZero }?.editText().orEmpty()) }
    var scopeLedgerId by rememberSaveable { mutableStateOf(if (initial == null) defaultScopeLedgerId else initial.scopeLedgerId) }
    var alias by rememberSaveable { mutableStateOf(initial?.profile?.alias.orEmpty()) }
    var notes by rememberSaveable { mutableStateOf(initial?.profile?.note.orEmpty()) }
    var group by rememberSaveable { mutableStateOf(initial?.profile?.displayGroup.orEmpty()) }
    var institution by rememberSaveable { mutableStateOf(initial?.profile?.institution.orEmpty()) }
    var lastFour by rememberSaveable { mutableStateOf(initial?.profile?.cardLastFour.orEmpty()) }
    var creditGroup by rememberSaveable { mutableStateOf(initial?.profile?.creditGroup.orEmpty()) }
    var feeText by rememberSaveable { mutableStateOf(initial?.profile?.annualFee?.editText().orEmpty()) }
    var feeDay by rememberSaveable { mutableStateOf(initial?.profile?.annualFeeDay.orEmpty()) }
    var expires by rememberSaveable { mutableStateOf(initial?.profile?.expiresOn?.toString().orEmpty()) }
    var acquired by rememberSaveable { mutableStateOf(initial?.profile?.acquiredOn?.toString().orEmpty()) }
    var purchaseCost by rememberSaveable { mutableStateOf(initial?.profile?.acquisitionCost?.editText().orEmpty()) }
    var loanStart by rememberSaveable { mutableStateOf(initial?.loanTerms?.startsOn?.toString().orEmpty()) }
    var loanMonths by rememberSaveable { mutableStateOf(initial?.loanTerms?.termMonths?.toString().orEmpty()) }
    var annualRate by rememberSaveable { mutableStateOf(initial?.loanTerms?.annualInterestPercent.orEmpty()) }
    // Empty when the account has no day stored. A placeholder that reads "5" looks like a value
    // the user already entered, and saving it would quietly move the card's cycle from the 1st
    // (what the detail page and the calculator both use) to the 5th.
    var billDayStr by rememberSaveable { mutableStateOf(initial?.billingDay?.toString().orEmpty()) }
    var repayDayStr by rememberSaveable { mutableStateOf(initial?.repaymentDay?.toString().orEmpty()) }
    var includeNetWorth by rememberSaveable {
        mutableStateOf(initial?.includeInNetWorth ?: (defaultScopeLedgerId == null))
    }
    var iconKey by rememberSaveable { mutableStateOf(initial?.icon?.takeIf { it.isNotBlank() } ?: "") }
    var colorArgb by rememberSaveable {
        mutableStateOf(initial?.colorArgb?.takeIf { it != 0L } ?: AssetsViewModel.defaultColorFor(type))
    }
    /** Once the user picks a colour (or already had one), switching type must not repaint it. */
    var colorPicked by rememberSaveable { mutableStateOf(initial != null) }
    var pinned by rememberSaveable { mutableStateOf(initial?.sortOrder == AssetsViewModel.PINNED_SORT_ORDER) }

    val owed = type.isLiability
    val fields = type.editingFields
    // The set of "has a monthly statement" types lives in core:model as hasStatementCycle, so the
    // form, the calculator and the detail page can never disagree about which accounts have a bill.
    val hasStatement = type.hasStatementCycle
    val parsedBillDay = billDayStr.trim().toIntOrNull()
    val parsedRepayDay = repayDayStr.trim().toIntOrNull()
    val billDayBad = billDayStr.isNotBlank() && (parsedBillDay == null || parsedBillDay !in 1..31)
    val repayDayBad = repayDayStr.isNotBlank() && (parsedRepayDay == null || parsedRepayDay !in 1..31)
    val billDaySaved = parsedBillDay?.takeIf { it in 1..31 }
    val repayDaySaved = parsedRepayDay?.takeIf { it in 1..31 }
    val dayFieldsOk = !hasStatement || (!billDayBad && !repayDayBad)

    val effectiveIcon = iconKey.ifBlank { AssetsViewModel.defaultIconFor(type) }
    var showTypePicker by remember { mutableStateOf(false) }
    var showIconPicker by remember { mutableStateOf(false) }
    var showColorPicker by remember { mutableStateOf(false) }
    var showCurrencyPicker by remember { mutableStateOf(false) }
    var showScopePicker by remember { mutableStateOf(false) }
    /** Which row is currently open for typing. Null means no number dialog is up. */
    var typing by remember { mutableStateOf<TypingField?>(null) }

    val openingBalance = if (initial == null) balanceFromInput(balanceStr, owed) else null
    val amount = Money.parse(limitStr).takeUnless { limitStr.isBlank() }
    val limitValid = !hasStatement || limitStr.isBlank() ||
        (amount != null && (!amount.isNegative || amount == initial?.principalOrLimit && type == initial?.type))
    val expiration = expires.asOptionalDate()
    val acquisition = acquired.asOptionalDate()
    val startsOn = loanStart.asOptionalDate()
    val months = loanMonths.trim().toIntOrNull()
    val cost = Money.parse(purchaseCost)
    val rate = annualRate.trim().takeIf { it.isNotEmpty() }
    val isCard = type == AccountType.CREDIT_CARD
    val groupName = if (isCard) creditGroup.trim() else ""
    val annualFee = if (isCard) Money.parse(feeText) else null
    val annualFeeDay = if (isCard) feeDay.trim() else ""
    val cardError = if (isCard && feeText.isNotBlank() && annualFee == null) {
        "请输入有效的年费金额"
    } else runCatching {
        validateCardTerms(isCard, amount?.scaled ?: 0L, groupName, annualFee?.scaled, annualFeeDay)
    }.exceptionOrNull()?.message
    val detailsError = when {
        initial == null && openingBalance == null -> "请输入有效的期初金额"
        !limitValid -> "请输入有效的额度或本金"
        fields.cardLastFour && lastFour.isNotBlank() && !lastFour.trim().matches(Regex("[0-9]{4}")) -> "卡号末四位须为四位数字"
        fields.expiration && expires.isNotBlank() && expiration == null -> "有效期请输入 YYYY-MM-DD"
        fields.acquisition && acquired.isNotBlank() && acquisition == null -> "取得日期请输入 YYYY-MM-DD"
        fields.acquisition && purchaseCost.isNotBlank() && (cost == null || cost.isNegative) -> "请输入非负的购置成本"
        fields.loan && loanStart.isNotBlank() && startsOn == null -> "放款日期请输入 YYYY-MM-DD"
        fields.loan && loanMonths.isNotBlank() && (months == null || months <= 0) -> "贷款期数须为正整数"
        fields.loan && rate != null && (rate.toBigDecimalOrNull()?.signum() ?: -1) < 0 -> "年利率须为非负数字"
        else -> null
    }
    val canSave = !busy && name.isNotBlank() && dayFieldsOk && detailsError == null && cardError == null
    val summary = draftSummary(
        name = name,
        type = type,
        currency = currency,
        balance = openingBalance,
        limit = Money.parseOrZero(limitStr),
        billDay = billDaySaved,
        repayDay = repayDaySaved,
        hasStatement = hasStatement,
        pinned = pinned,
    )

    Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
        Column(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (initial == null) "新增账户" else "编辑账户",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    // What this will be saved as, on one line, instead of a block at the bottom:
                    // it answers "did I get it right" without adding a screen of height.
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(
                    enabled = canSave,
                    onClick = {
                        onSave(
                            AccountDraft(
                                account = Account(
                                    id = initial?.id ?: 0L,
                                    name = name,
                                    type = type,
                                    currencyCode = currency,
                                    balance = openingBalance ?: Money.ZERO,
                                    creditLimit = if (fields.revolvingCredit) amount ?: Money.ZERO else Money.ZERO,
                                    billingDay = if (hasStatement) billDaySaved else null,
                                    repaymentDay = if (hasStatement) repayDaySaved else null,
                                    scopeLedgerId = scopeLedgerId,
                                    includeInNetWorth = includeNetWorth,
                                    icon = effectiveIcon,
                                    colorArgb = colorArgb,
                                    profile = AccountProfile(
                                        alias, notes, group, institution, lastFour, expiration, acquisition, cost,
                                        creditGroup = groupName, annualFee = annualFee, annualFeeDay = annualFeeDay,
                                    ),
                                    loanTerms = if (fields.loan) {
                                        AccountLoanTerms(amount ?: Money.ZERO, startsOn, months, rate)
                                    } else AccountLoanTerms(),
                                ),
                                isPinned = pinned,
                            ),
                        )
                    },
                ) {
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = "保存",
                        tint = if (canSave) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        },
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (detailsError != null) {
                    Text(detailsError, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 20.dp))
                }

                EditorCard {
                    EditorTextRow(
                        label = "名称",
                        value = name,
                        onValueChange = { name = it },
                        placeholder = "招商银行储蓄卡",
                    )
                    if (initial == null) {
                        EditorDivider()
                        EditorTextRow(
                            label = if (owed) "期初欠款" else "期初余额",
                            value = balanceStr,
                            onValueChange = { balanceStr = it },
                            placeholder = if (owed) "还欠多少，还清了填 0" else "现在有多少",
                        )
                    }
                    EditorDivider()
                    EditorValueRow(
                        label = "类型",
                        value = type.displayNameZh,
                        onClick = { showTypePicker = true },
                    )
                    EditorDivider()
                    EditorTextRow("简称", alias, { alias = it }, "选填，可用于识别账户")
                    EditorDivider()
                    EditorTextRow("备注", notes, { notes = it }, "选填")
                    EditorDivider()
                    EditorTextRow("显示分组", group, { group = it }, type.groupNameZh)
                }

                if (fields.institutionLabel != null || fields.cardLastFour || fields.expiration || fields.acquisition) {
                    EditorCard {
                        fields.institutionLabel?.let { label -> EditorTextRow(label, institution, { institution = it }, "选填") }
                        if (fields.cardLastFour) {
                            EditorDivider()
                            EditorTextRow("卡号末四位", lastFour, { lastFour = it }, "选填，仅保存末四位")
                        }
                        if (fields.expiration) {
                            EditorDivider()
                            EditorTextRow("有效期至", expires, { expires = it }, "YYYY-MM-DD")
                        }
                        if (fields.acquisition) {
                            EditorTextRow("取得日期", acquired, { acquired = it }, "YYYY-MM-DD")
                            EditorDivider()
                            EditorTextRow("购置成本", purchaseCost, { purchaseCost = it }, currency)
                        }
                    }
                }

                if (hasStatement) {
                    EditorCard {
                        EditorValueRow(
                            label = limitLabelShortFor(type),
                            value = limitStr,
                            placeholder = "不填",
                            onClick = { typing = TypingField.Limit },
                        )
                        EditorDivider()
                        EditorValueRow(
                            label = "账单日",
                            value = billDayStr,
                            placeholder = "不填按 $DEFAULT_BILLING_DAY 号",
                            isError = billDayBad,
                            onClick = { typing = TypingField.BillDay },
                        )
                        EditorDivider()
                        EditorValueRow(
                            label = "还款日",
                            value = repayDayStr,
                            placeholder = "不填按 $DEFAULT_REPAYMENT_DAY 号",
                            isError = repayDayBad,
                            onClick = { typing = TypingField.RepayDay },
                        )
                        if (initial?.type == type && (initial.billingDay != billDaySaved || initial.repaymentDay != repayDaySaved)) {
                            Text("新日期从下一账期生效，短月按月底计算。", style = MaterialTheme.typography.bodySmall)
                        }
                        if (fields.loan) {
                            EditorDivider()
                            EditorTextRow("放款日期", loanStart, { loanStart = it }, "YYYY-MM-DD")
                            EditorDivider()
                            EditorTextRow("贷款期数", loanMonths, { loanMonths = it }, "月")
                            EditorDivider()
                            EditorTextRow("年利率", annualRate, { annualRate = it }, "%")
                        }
                    }
                }

                if (isCard) {
                    EditorCard {
                        EditorTextRow("授信组", creditGroup, { creditGroup = it }, "选填，同组填写相同名称")
                        Text(
                            "同一账本范围、同币种的信用卡共享额度。额度不同时取在用卡的最低值，归档卡欠款仍占额度。清空组名即可退出。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        EditorDivider()
                        EditorTextRow("年费", feeText, { feeText = it }, "选填，$currency")
                        EditorDivider()
                        EditorTextRow("每年扣费日", feeDay, { feeDay = it }, "MM-DD")
                        Text(
                            cardError ?: "年费和日期请一起填写。仅显示预计扣费日，不自动记账。",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (cardError == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                        )
                    }
                }

                EditorCard {
                    EditorValueRow(
                        label = "图标",
                        value = iconLabelFor(effectiveIcon),
                        onClick = { showIconPicker = true },
                        leading = {
                            Icon(
                                imageVector = IconRegistry.resolve(effectiveIcon),
                                contentDescription = null,
                                modifier = Modifier.size(22.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                    )
                    EditorDivider()
                    EditorValueRow(
                        label = "颜色",
                        value = "",
                        onClick = { showColorPicker = true },
                        leading = {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(Color(colorArgb)),
                            )
                        },
                    )
                    EditorDivider()
                    EditorValueRow(
                        label = "币种",
                        value = currency,
                        onClick = { showCurrencyPicker = true },
                    )
                    EditorDivider()
                    EditorValueRow(
                        label = "归属账本",
                        value = scopeLedgerId?.let { id -> ledgers.firstOrNull { it.id == id }?.name ?: "原独立账本" } ?: "共用账户",
                        onClick = { showScopePicker = true },
                    )
                }

                EditorCard {
                    EditorSwitchRow(title = "置顶", checked = pinned, onCheckedChange = { pinned = it })
                    EditorDivider()
                    EditorSwitchRow(
                        title = "计入净资产",
                        checked = includeNetWorth,
                        onCheckedChange = { includeNetWorth = it },
                    )
                }

                if (onCalibrate != null) {
                    TextButton(onClick = onCalibrate, enabled = !busy, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                        Text("余额校准")
                    }
                }

                if (onArchive != null) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        TextButton(onClick = onArchive) {
                            Text("归档这个账户", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }

    if (showScopePicker) {
        AlertDialog(
            onDismissRequest = { showScopePicker = false },
            title = { Text("选择归属账本") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    TextButton(onClick = {
                        scopeLedgerId = null
                        showScopePicker = false
                    }) { Text("共用账户") }
                    for (ledger in ledgers) {
                        TextButton(onClick = {
                            scopeLedgerId = ledger.id
                            showScopePicker = false
                        }) { Text(ledger.name) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showScopePicker = false }) { Text("取消") } },
        )
    }

    if (showTypePicker) {
        AccountTypePickerDialog(
            selected = type,
            onDismiss = { showTypePicker = false },
            onPick = { option ->
                if (option != type) {
                    val nextFields = option.editingFields
                    if (fields.loan != nextFields.loan || fields.revolvingCredit != nextFields.revolvingCredit) {
                        limitStr = ""
                    }
                    if (!fields.loan && nextFields.loan) {
                        loanStart = ""
                        loanMonths = ""
                        annualRate = ""
                    }
                    if (!type.hasStatementCycle) {
                        billDayStr = option.suggestedBillingDay?.toString().orEmpty()
                        repayDayStr = option.suggestedRepaymentDay?.toString().orEmpty()
                    }
                    type = option
                }
                // Follow the new type's colour until the user chooses one.
                if (!colorPicked) colorArgb = AssetsViewModel.defaultColorFor(option)
                showTypePicker = false
            },
        )
    }

    if (showIconPicker) {
        IconPickerDialog(
            selected = effectiveIcon,
            onDismiss = { showIconPicker = false },
            onPick = { key ->
                iconKey = if (key == effectiveIcon) "" else key
                showIconPicker = false
            },
        )
    }

    if (showColorPicker) {
        ColorPickerDialog(
            selected = colorArgb,
            onDismiss = { showColorPicker = false },
            onPick = { color ->
                colorArgb = color
                colorPicked = true
                showColorPicker = false
            },
        )
    }

    if (showCurrencyPicker) {
        CurrencyPickerDialog(
            selected = currency,
            onDismiss = { showCurrencyPicker = false },
            onPick = { code ->
                currency = code
                showCurrencyPicker = false
            },
        )
    }

    typing?.let { field ->
        NumberEntryDialog(
            field = field,
            initial = when (field) {
                TypingField.Limit -> limitStr
                TypingField.BillDay -> billDayStr
                TypingField.RepayDay -> repayDayStr
            },
            currency = currency,
            limitLabel = limitLabelFor(type),
            onDismiss = { typing = null },
            onConfirm = { raw ->
                when (field) {
                    TypingField.Limit -> limitStr = raw
                    TypingField.BillDay -> billDayStr = raw
                    TypingField.RepayDay -> repayDayStr = raw
                }
                typing = null
            },
        )
    }
}

/** The three rows that open the number keypad. One enum keeps their state in one place. */
private enum class TypingField { Limit, BillDay, RepayDay }

@Composable
private fun EditorCard(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        content()
    }
}

@Composable
private fun EditorDivider() {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
}

/**
 * A label on the left and an editable value on the right, in one line.
 *
 * The label is not a floating caption above a box: the value is where the user is looking, and a
 * box drawn around every field turns six settings into six form controls.
 */
@Composable
private fun EditorTextRow(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(end = 16.dp),
        )
        Box(modifier = Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** A label on the left, the current value and an arrow on the right. Tapping opens a picker. */
@Composable
private fun EditorValueRow(
    label: String,
    value: String,
    onClick: () -> Unit,
    placeholder: String? = null,
    isError: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
) {
    val shown = value.ifBlank { placeholder.orEmpty() }
    val focus = LocalFocusManager.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "修改$label") {
                // The name row is an inline text field and keeps focus until something takes it.
                // Without this the keyboard stays up under a picker the user just opened.
                focus.clearFocus()
                onClick()
            }
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(end = 16.dp),
        )
        Spacer(Modifier.weight(1f))
        if (leading != null) {
            leading()
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = shown,
            style = MaterialTheme.typography.bodyMedium,
            color = when {
                isError -> MaterialTheme.colorScheme.error
                value.isBlank() -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun EditorSwitchRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun NumberEntryDialog(
    field: TypingField,
    initial: String,
    currency: String,
    limitLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var input by remember { mutableStateOf(initial) }
    val trimmed = input.trim()
    val asDay = trimmed.toIntOrNull()
    val bad = when (field) {
        TypingField.Limit -> false
        TypingField.BillDay, TypingField.RepayDay ->
            trimmed.isNotEmpty() && (asDay == null || asDay !in 1..31)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when (field) {
                    TypingField.Limit -> limitLabel
                    TypingField.BillDay -> "账单日"
                    TypingField.RepayDay -> "还款日"
                },
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    singleLine = true,
                    isError = bad,
                    placeholder = {
                        Text(
                            when (field) {
                                TypingField.Limit -> "不填就只看余额"
                                TypingField.BillDay -> "不填按 $DEFAULT_BILLING_DAY 号"
                                TypingField.RepayDay -> "不填按 $DEFAULT_REPAYMENT_DAY 号"
                            },
                        )
                    },
                    suffix = if (field == TypingField.Limit) ({ Text(currency) }) else null,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (bad) {
                    Text(
                        text = "填写 1 到 31 号，短月按月底",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !bad,
                onClick = {
                    onConfirm(if (field == TypingField.Limit) trimmed else asDay?.toString() ?: "")
                },
            ) { Text("确定") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/** The 13 account types, one list, each row showing what the type is for. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccountTypePickerDialog(
    selected: AccountType,
    onDismiss: () -> Unit,
    onPick: (AccountType) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("账户类型") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                AccountType.entries.forEach { option ->
                    val isSelected = option == selected
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClickLabel = "选${option.displayNameZh}") { onPick(option) }
                            .padding(vertical = 10.dp, horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = option.displayNameZh,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = typeHintFor(option),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            // Two lines, not one: at font_scale 1.3 one line cuts the hint to
                            // "银行信用卡，能填额度和每…", which is the half of the sentence that
                            // says what the type is for. One line is enough at the default scale,
                            // so this only ever wraps when the reader asked for bigger text.
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IconPickerDialog(
    selected: String,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("图标") },
        text = {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ACCOUNT_ICON_KEYS.forEach { key ->
                    val isSelected = selected == key
                    FilterChip(
                        selected = isSelected,
                        onClick = { onPick(key) },
                        label = { Text(iconLabelFor(key)) },
                        leadingIcon = {
                            Icon(
                                imageVector = IconRegistry.resolve(key),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorPickerDialog(
    selected: Long,
    onDismiss: () -> Unit,
    onPick: (Long) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("颜色") },
        text = {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ACCOUNT_COLORS.forEach { color ->
                    val isSelected = selected == color
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color(color))
                            .clickable(onClickLabel = if (isSelected) "已选中" else "用这个颜色") { onPick(color) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CurrencyPickerDialog(
    selected: String,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("币种") },
        text = {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CurrencyCatalog.supported.forEach { cur ->
                    FilterChip(
                        selected = selected == cur.code,
                        onClick = { onPick(cur.code) },
                        label = { Text("${cur.nameZh} ${cur.code}") },
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/** The one-line read-back the user confirms before saving. */
/**
 * Puts the group whose accounts owe money above the ones that hold it.
 *
 * The overview groups accounts by type family and hands them over in account order, so which
 * group lands first depends on when each account was created. The reference app always draws
 * the credit group first: it is the only group with a due date attached and an amount to pay,
 * and the cash total below it is what is left afterwards. Order within the same kind is kept,
 * and an empty group is not promoted just because its title mentions credit.
 */
internal fun draftSummary(
    name: String,
    type: AccountType,
    currency: String,
    balance: Money?,
    limit: Money,
    billDay: Int?,
    repayDay: Int?,
    hasStatement: Boolean,
    pinned: Boolean,
): String {
    val parts = buildList {
        add(name.trim().ifBlank { "未命名账户" })
        add(type.displayNameZh)
        add(currency)
        if (hasStatement && limit.isPositive) add("${limitLabelShortFor(type)} ${limit.format(currency)}")
        if (hasStatement && billDay != null && repayDay != null) {
            add("每月 $billDay 号出账 / $repayDay 号还款")
        }
        if (balance != null && type.isLiability) {
            add(
                when {
                    balance.isNegative -> "还欠 ${balance.abs().format(currency)}"
                    balance.isPositive -> "多还了 ${balance.format(currency)}"
                    else -> "已经还清"
                },
            )
        } else if (balance != null) {
            add(if (balance.isNegative) "透支 ${balance.abs().format(currency)}" else "余额 ${balance.format(currency)}")
        }
        if (pinned) add("置顶")
        if (!type.isLiability && balance?.isNegative == true) add("这笔算负债")
    }
    return parts.joinToString(" · ")
}

/**
 * What the chosen type actually means for this form, in the smallest number of words that still
 * lets the user tell it apart from its neighbours.
 *
 * The sentence has one job: say where the money is. An earlier version ended nine of the thirteen
 * with 「只有余额」, which is a fact about a field that is not on screen yet — the user has filled
 * nothing in, so "there is no 额度 here" answers a question he has not asked, and the nine hints
 * that shared it were indistinguishable from each other. The absence of the limit card is said by
 * the form itself: pick 储蓄卡 and the second card does not appear.
 *
 * 额度 is now named only on the two types that really have a revolving limit. Naming it elsewhere
 * would promise a field the user will not get.
 *
 * Why a list and not the grouped icon grid the reference app uses: 一木 fills a grid because it
 * ships forty-odd brand icons (支付宝 / 微信 / 京东 / 抖音月付 …) that tell the cells apart. We have
 * no brand icons, so thirteen types in a grid would share one set of generic marks and read as a
 * wall of identical shapes. A list has the horizontal room for the sentence above, and that
 * sentence is doing the job the icons do there.
 */
internal fun typeHintFor(type: AccountType): String = when (type) {
    AccountType.CASH -> "手上有多少现金"
    AccountType.BANK -> "银行卡、存折"
    AccountType.E_WALLET -> "微信、支付宝、云闪付"
    AccountType.PREPAID -> "饭卡、公交卡，先充后用"
    AccountType.CREDIT_CARD -> "能填额度和每月账单日"
    AccountType.CREDIT_PAY -> "花呗、白条、分付，有额度"
    AccountType.LOAN -> "借呗、微粒贷，填借款总额"
    AccountType.MORTGAGE -> "房贷、车贷这类长期贷款"
    AccountType.INVESTMENT -> "股票、基金、理财"
    AccountType.RECEIVABLE -> "别人欠你的钱"
    AccountType.PAYABLE -> "你欠别人的钱"
    AccountType.FIXED_ASSET -> "房子、车子这类"
    AccountType.VALUABLE -> "转手能卖的旧东西"
}

internal fun iconLabelFor(key: String): String = when (key) {
    "wallet" -> "钱包"
    "bank" -> "银行"
    "credit_card" -> "信用卡"
    "credit_pay" -> "信用支付"
    "loan" -> "网贷"
    "mortgage" -> "房贷车贷"
    "prepaid" -> "储值卡"
    "trending_up" -> "投资"
    "savings" -> "储蓄"
    "payments" -> "债务"
    "home" -> "房"
    "valuable" -> "数码"
    "favorite" -> "常用"
    "work" -> "工作"
    "transfer" -> "转账"
    "chat_wallet" -> "聊天钱包"
    else -> "其他"
}

@Composable
internal fun CalibrateBalanceDialog(
    account: Account,
    onDismiss: () -> Unit,
    onConfirm: (Money) -> Unit,
) {
    var input by rememberSaveable { mutableStateOf(account.balance.editText()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("余额校准 · ${account.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("系统将自动生成一笔「余额校准」差额流水，保证历史账务可追溯。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(value = input, onValueChange = { input = it }, label = { Text("实际余额 (${account.currencyCode})") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(onClick = { Money.parse(input)?.let(onConfirm) }) { Text("确认校准") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
