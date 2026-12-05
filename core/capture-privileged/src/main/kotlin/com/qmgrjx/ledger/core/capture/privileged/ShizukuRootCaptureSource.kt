package com.qmgrjx.ledger.core.capture.privileged

import com.qmgrjx.ledger.core.capture.CapturePipeline
import com.qmgrjx.ledger.core.capture.CaptureResult
import com.qmgrjx.ledger.core.domain.capture.AutoCaptureSource
import com.qmgrjx.ledger.core.model.TransactionDraft
import com.qmgrjx.ledger.core.model.TransactionSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import javax.inject.Inject
import javax.inject.Singleton

data class PrivilegedScanSummary(
    val scannedNotifications: Int,
    val parsedPayments: Int,
    val newlyCaptured: Int,
    val duplicatesSkipped: Int,
)

/**
 * Shizuku / Root implementation of [AutoCaptureSource].
 * Captures unredacted payment & bank notifications via `dumpsys notification --noredact`
 * without requiring AccessibilityService keep-alive.
 */
@Singleton
class ShizukuRootCaptureSource @Inject constructor(
    private val shellExecutor: PrivilegedShellExecutor,
    private val capturePipeline: CapturePipeline,
) : AutoCaptureSource {

    private val _drafts = MutableSharedFlow<TransactionDraft>(extraBufferCapacity = 32)

    override val source: TransactionSource = TransactionSource.SHIZUKU_ROOT

    override val isAvailable: Boolean
        get() = shellExecutor.checkShizukuStatus() == ShizukuStatus.READY

    override fun drafts(): Flow<TransactionDraft> = _drafts.asSharedFlow()

    suspend fun probeEnvironment(mode: PrivilegedMode): PrivilegedEnvironmentStatus =
        shellExecutor.probeEnvironment(mode)

    fun requestShizukuPermission(): Boolean = shellExecutor.requestShizukuPermission()

    suspend fun scanSystemNotificationsOnce(mode: PrivilegedMode): Result<PrivilegedScanSummary> {
        val rawResult = shellExecutor.executeShell("dumpsys notification --noredact", mode)
        val output = rawResult.getOrElse { return Result.failure(it) }

        val records = PrivilegedNotificationParser.parseDumpsysOutput(output)
        var parsed = 0
        var captured = 0
        var dupes = 0

        for (rec in records) {
            val draft = PrivilegedNotificationParser.parseNotificationToDraft(rec) ?: continue
            parsed++
            _drafts.tryEmit(draft)
            when (capturePipeline.submitDraft(draft, packageName = rec.packageName)) {
                CaptureResult.SAVED_AS_DRAFT, CaptureResult.COMMITTED_AUTO -> captured++
                CaptureResult.SKIPPED_DUPLICATE -> dupes++
                CaptureResult.INVALID -> Unit
            }
        }
        return Result.success(
            PrivilegedScanSummary(
                scannedNotifications = records.size,
                parsedPayments = parsed,
                newlyCaptured = captured,
                duplicatesSkipped = dupes,
            ),
        )
    }

    /**
     * Simulates a privileged bank credit card alert through the real parser & CapturePipeline
     * so users can verify Shizuku/Root rule matching even on unrooted emulators.
     */
    suspend fun simulateBankSmsNotification(): CaptureResult {
        val fakeRecord = RawNotificationRecord(
            packageName = "cmb.pb",
            key = "0|cmb.pb|9981|null|10200",
            postTimeMs = System.currentTimeMillis(),
            title = "招商银行动账提醒",
            text = "您尾号8848的招商银行信用卡消费人民币268.00元（山姆会员商店）",
        )
        val draft = PrivilegedNotificationParser.parseNotificationToDraft(fakeRecord)
            ?: return CaptureResult.INVALID
        _drafts.tryEmit(draft)
        return capturePipeline.submitDraft(draft, packageName = fakeRecord.packageName)
    }
}
