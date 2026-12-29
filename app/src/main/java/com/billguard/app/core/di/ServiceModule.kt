package com.billguard.app.core.di

import com.billguard.app.data.remote.service.GeminiLlmService
import com.billguard.app.data.remote.service.MlKitOcrService
import com.billguard.app.data.remote.service.OnlineGstinLookupService
import com.billguard.app.domain.service.GstinLookupService
import com.billguard.app.domain.service.LlmService
import com.billguard.app.domain.service.OcrService
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class ServiceModule {

    @Binds
    @Singleton
    abstract fun bindGstinLookupService(impl: OnlineGstinLookupService): GstinLookupService

    @Binds
    @Singleton
    abstract fun bindLlmService(impl: GeminiLlmService): LlmService

    @Binds
    @Singleton
    abstract fun bindOcrService(impl: MlKitOcrService): OcrService
}
