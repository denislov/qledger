package com.qmgrjx.ledger

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.qmgrjx.ledger.core.datastore.UserPreferencesRepository
import com.qmgrjx.ledger.core.domain.LedgerEngine
import com.qmgrjx.ledger.core.domain.NetWorthBackfill
import com.qmgrjx.ledger.core.domain.Phase2FinanceEngine
import com.qmgrjx.ledger.core.domain.worker.AutomationWorker
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class QLedgerApplication : Application(), Configuration.Provider {

    @Inject
    lateinit var ledgerEngine: LedgerEngine

    @Inject
    lateinit var phase2Engine: Phase2FinanceEngine

    @Inject
    lateinit var netWorthBackfill: NetWorthBackfill

    @Inject
    lateinit var prefsRepo: UserPreferencesRepository

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    private var hasBackfilled = false

    /**
     * Whether the user has unlocked this process. Held on the application, in a snapshot
     * state, for two reasons: rotating the device recreates the activity and must not drop
     * the user back to the lock screen mid-read, and the composition needs to observe the
     * change to swap the gate for the shell.
     */
    val isUnlocked = mutableStateOf(false)

    override fun onCreate() {
        super.onCreate()
        appScope.launch {
            ledgerEngine.ensureInitialized()
            phase2Engine.captureTodayNetWorthSnapshot()
            // Fill in days the app was never opened so the net worth curve shows real history
            // instead of a straight line between two arbitrary sample dates. Runs once per
            // process and only writes days that have no snapshot yet.
            if (!hasBackfilled) {
                hasBackfilled = true
                runCatching {
                    netWorthBackfill.backfill(
                        days = 180,
                        baseCurrency = prefsRepo.preferences.first().baseCurrency,
                    )
                }
            }
        }
        AutomationWorker.schedule(this)
    }
}
