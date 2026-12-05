package com.qmgrjx.ledger.core.capture.accessibility

import android.accessibilityservice.AccessibilityService
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.app.NotificationCompat
import com.qmgrjx.ledger.core.capture.CapturePipeline
import com.qmgrjx.ledger.core.capture.CaptureResult
import com.qmgrjx.ledger.core.model.Money
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

@EntryPoint
@InstallIn(SingletonComponent::class)
interface AccessibilityCaptureEntryPoint {
    fun capturePipeline(): CapturePipeline
}

/**
 * Monitors whitelisted payment completion screens (WeChat Pay, Alipay, UnionPay),
 * feeds structured TransactionDrafts into the unified CapturePipeline, and notifies the user.
 */
class PaymentAccessibilityService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var lastTriggerSignature: String = ""
    private var lastTriggerAtMs: Long = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        if (pkg !in PaymentNodeTextParser.supportedPackages) return
        val root = rootInActiveWindow ?: return

        val texts = ArrayList<String>(48)
        collectTexts(root, texts, 0)
        if (texts.isEmpty()) return

        val now = System.currentTimeMillis()
        val draft = PaymentNodeTextParser.parse(pkg, texts, now) ?: return

        val sig = "$pkg|${draft.amountScaled}|${draft.merchant}"
        if (sig == lastTriggerSignature && now - lastTriggerAtMs < 5_000L) return
        lastTriggerSignature = sig
        lastTriggerAtMs = now

        val entryPoint = EntryPointAccessors.fromApplication(
            applicationContext,
            AccessibilityCaptureEntryPoint::class.java,
        )
        scope.launch {
            val result = entryPoint.capturePipeline().submitDraft(draft, packageName = pkg)
            if (result == CaptureResult.SAVED_AS_DRAFT || result == CaptureResult.COMMITTED_AUTO) {
                showCaptureNotification(
                    title = if (result == CaptureResult.COMMITTED_AUTO) "已自动记账" else "捕获到一笔支付，点击确认",
                    body = "${draft.merchant.ifBlank { "支付记录" }} · ${Money(draft.amountScaled).format(draft.currencyCode)}",
                )
            }
        }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }

    private fun collectTexts(node: AccessibilityNodeInfo?, out: MutableList<String>, depth: Int) {
        if (node == null || depth > 12 || out.size >= 80) return
        node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let(out::add)
        node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let(out::add)
        for (i in 0 until node.childCount) {
            collectTexts(node.getChild(i), out, depth + 1)
        }
    }

    private fun showCaptureNotification(title: String, body: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "自动记账捕获提醒",
            NotificationManager.IMPORTANCE_HIGH,
        )
        nm.createNotificationChannel(channel)

        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)?.apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("open_route", "automation")
        }
        val pi = launchIntent?.let {
            PendingIntent.getActivity(this, 1001, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_edit)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        runCatching { nm.notify((System.currentTimeMillis() % 100_000).toInt(), notification) }
    }

    companion object {
        private const val CHANNEL_ID = "qledger_auto_capture"

        fun isServiceEnabled(context: Context): Boolean {
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ) ?: return false
            return enabled.contains(PaymentAccessibilityService::class.java.name)
        }
    }
}
