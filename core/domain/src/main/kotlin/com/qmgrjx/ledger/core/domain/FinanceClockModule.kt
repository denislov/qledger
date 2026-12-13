package com.qmgrjx.ledger.core.domain

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.time.Clock

@Module
@InstallIn(SingletonComponent::class)
internal object FinanceClockModule {
    @Provides fun clock(): Clock = Clock.systemDefaultZone()
}
