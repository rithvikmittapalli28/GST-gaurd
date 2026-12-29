package com.billguard.app.core.di

import com.billguard.app.data.remote.service.FirestoreTrustScoreRepository
import com.billguard.app.data.repository.BillRepositoryImpl
import com.billguard.app.data.repository.GstinRepositoryImpl
import com.billguard.app.data.repository.RateRepositoryImpl
import com.billguard.app.data.repository.UserPreferencesRepositoryImpl
import com.billguard.app.domain.repo.*
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindBillRepository(impl: BillRepositoryImpl): BillRepository

    @Binds
    @Singleton
    abstract fun bindGstinRepository(impl: GstinRepositoryImpl): GstinRepository

    @Binds
    @Singleton
    abstract fun bindRateRepository(impl: RateRepositoryImpl): RateRepository

    @Binds
    @Singleton
    abstract fun bindTrustScoreRepository(impl: FirestoreTrustScoreRepository): TrustScoreRepository

    @Binds
    @Singleton
    abstract fun bindUserPreferencesRepository(impl: UserPreferencesRepositoryImpl): UserPreferencesRepository
}
