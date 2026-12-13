package com.qmgrjx.ledger.feature.assets

import com.qmgrjx.ledger.core.domain.FxConverter
import com.qmgrjx.ledger.core.model.Account
import com.qmgrjx.ledger.core.model.Money

internal data class AccountQuote(val rate: String, val received: Money)

/** Use the same rate and rounding path in both dialogs and the transfer write. */
internal fun AccountDetailUiState.quote(from: Account?, to: Account?, amount: Money?): AccountQuote? {
    if (from == null || to == null || amount == null) return null
    if (from.currencyCode.equals(to.currencyCode, true)) return AccountQuote("1.0000", amount)
    return try {
        val rate = FxConverter.resolveRate(from.currencyCode, to.currencyCode, fxRates)
        if (rate.signum() <= 0) return null
        AccountQuote(rate.stripTrailingZeros().toPlainString(), FxConverter.convert(amount, from.currencyCode, to.currencyCode, fxRates))
    } catch (_: ArithmeticException) {
        null
    }
}
