package com.qmgrjx.ledger.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.qmgrjx.ledger.core.database.QLedgerDatabase
import com.qmgrjx.ledger.core.database.mapper.toDomain
import com.qmgrjx.ledger.core.datastore.UserPreferencesRepository
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.TransactionType
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first
import java.time.YearMonth
import java.time.ZoneId

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun database(): QLedgerDatabase
    fun preferencesRepository(): UserPreferencesRepository
}

class QLedgerGlanceWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val entryPoint = EntryPointAccessors.fromApplication(context.applicationContext, WidgetEntryPoint::class.java)
        val db = entryPoint.database()
        val prefs = entryPoint.preferencesRepository().preferences.first()

        val ym = YearMonth.now()
        val zone = ZoneId.systemDefault()
        val startMs = ym.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val endMs = ym.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val rows = db.transactionDao().observeByLedgerAndRange(prefs.activeLedgerId, startMs, endMs).first()

        var expense = Money.ZERO
        var income = Money.ZERO
        rows.forEach { row ->
            val tx = row.transaction.toDomain()
            when (tx.type) {
                TransactionType.EXPENSE -> expense += tx.accountAmount
                TransactionType.INCOME -> income += tx.accountAmount
                TransactionType.REFUND -> expense -= tx.accountAmount
                else -> Unit
            }
        }
        if (expense.isNegative) expense = Money.ZERO

        val launchMainIntent = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: Intent()
        val quickAddIntent = (context.packageManager.getLaunchIntentForPackage(context.packageName) ?: Intent()).apply {
            putExtra("open_route", "editor")
        }

        provideContent {
            GlanceTheme {
                WidgetBody(
                    monthTitle = "${ym.monthValue}月收支",
                    expenseText = expense.format(prefs.baseCurrency, hideAmount = prefs.hideAmounts),
                    incomeText = income.format(prefs.baseCurrency, hideAmount = prefs.hideAmounts),
                    netText = (income - expense).format(prefs.baseCurrency, showSign = true, hideAmount = prefs.hideAmounts),
                    onOpenApp = launchMainIntent,
                    onQuickAdd = quickAddIntent,
                )
            }
        }
    }
}

@Composable
private fun WidgetBody(
    monthTitle: String,
    expenseText: String,
    incomeText: String,
    netText: String,
    onOpenApp: Intent,
    onQuickAdd: Intent,
) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(20.dp)
            .background(GlanceTheme.colors.surface)
            .clickable(actionStartActivity(onOpenApp))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = "钱管家 · $monthTitle",
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 12.sp,
                    ),
                )
                Spacer(GlanceModifier.height(2.dp))
                Text(
                    text = "结余 $netText",
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                )
            }
            Row(
                modifier = GlanceModifier
                    .cornerRadius(12.dp)
                    .background(GlanceTheme.colors.primary)
                    .clickable(actionStartActivity(onQuickAdd))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "+ 记一笔",
                    style = TextStyle(
                        color = GlanceTheme.colors.onPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                )
            }
        }
        Spacer(GlanceModifier.height(10.dp))
        Row(modifier = GlanceModifier.fillMaxWidth()) {
            Text(
                text = "支出 $expenseText",
                style = TextStyle(color = GlanceTheme.colors.error, fontSize = 13.sp, fontWeight = FontWeight.Medium),
            )
            Spacer(GlanceModifier.width(14.dp))
            Text(
                text = "收入 $incomeText",
                style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 13.sp, fontWeight = FontWeight.Medium),
            )
        }
    }
}

class QLedgerGlanceWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = QLedgerGlanceWidget()
}
