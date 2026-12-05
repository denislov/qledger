package com.qmgrjx.ledger.core.domain.capture

import com.qmgrjx.ledger.core.model.TransactionDraft
import com.qmgrjx.ledger.core.model.TransactionSource
import kotlinx.coroutines.flow.Flow

/**
 * Pluggable contract for Phase 3/4 automated bookkeeping capture sources:
 * - AccessibilityCaptureSource (Phase 3)
 * - BillImportCaptureSource (Phase 3: WeChat/Alipay/Bank CSV/XLSX)
 * - AiCaptureSource (Phase 3: BYOK Voice & Receipt OCR)
 * - ShizukuRootCaptureSource (Phase 4: Privileged capture via Shizuku/Root)
 */
interface AutoCaptureSource {
    val source: TransactionSource
    val isAvailable: Boolean
    fun drafts(): Flow<TransactionDraft>
}

interface CaptureRuleEngine {
    suspend fun enrich(draft: TransactionDraft): TransactionDraft
}
