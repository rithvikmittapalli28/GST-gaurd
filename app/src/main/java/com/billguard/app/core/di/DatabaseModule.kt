package com.billguard.app.core.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import com.billguard.app.data.local.dao.*
import com.billguard.app.data.local.db.BillGuardDatabase
import com.billguard.app.data.local.db.DatabasePassphraseProvider
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import net.sqlcipher.database.SupportFactory
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(
        @ApplicationContext context: Context,
        passphraseProvider: DatabasePassphraseProvider
    ): BillGuardDatabase {
        val factory = SupportFactory(passphraseProvider.getPassphrase())
        return Room.databaseBuilder(
            context,
            BillGuardDatabase::class.java,
            "billguard_encrypted.db"
        )
            .openHelperFactory(factory)
            .fallbackToDestructiveMigration()
            .build()
    }

    @Provides
    fun provideBillDao(database: BillGuardDatabase): BillDao = database.billDao()

    @Provides
    fun provideGstinDao(database: BillGuardDatabase): GstinDao = database.gstinDao()

    @Provides
    fun provideRateDao(database: BillGuardDatabase): RateDao = database.rateDao()

    @Provides
    fun provideCategoryOverrideDao(database: BillGuardDatabase): CategoryOverrideDao = database.categoryOverrideDao()

    @Provides
    fun providePendingUploadDao(database: BillGuardDatabase): PendingUploadDao = database.pendingUploadDao()

    @Provides
    @Singleton
    fun providePreferencesDataStore(@ApplicationContext context: Context): DataStore<Preferences> {
        return PreferenceDataStoreFactory.create(
            produceFile = { context.preferencesDataStoreFile("billguard_preferences") }
        )
    }
}
