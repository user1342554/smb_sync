package com.smb.sync.di

import android.content.Context
import com.smb.sync.data.credentials.CredentialStore
import com.smb.sync.data.db.AppDatabase
import com.smb.sync.data.db.SyncTaskDao
import com.smb.sync.data.local.LocalFs
import com.smb.sync.data.remote.RemoteFsFactory
import com.smb.sync.sync.SyncEngine
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideAppDatabase(@ApplicationContext context: Context): AppDatabase {
        return AppDatabase.getInstance(context)
    }

    @Provides
    @Singleton
    fun provideSyncTaskDao(database: AppDatabase): SyncTaskDao {
        return database.syncTaskDao()
    }

    @Provides
    @Singleton
    fun provideCredentialStore(@ApplicationContext context: Context): CredentialStore {
        return CredentialStore(context)
    }

    @Provides
    @Singleton
    fun provideLocalFs(@ApplicationContext context: Context): LocalFs {
        return LocalFs(context)
    }

    @Provides
    @Singleton
    fun provideRemoteFsFactory(): RemoteFsFactory {
        return RemoteFsFactory()
    }

    @Provides
    @Singleton
    fun provideSyncEngine(
        localFs: LocalFs,
        remoteFsFactory: RemoteFsFactory,
        credentialStore: CredentialStore
    ): SyncEngine {
        return SyncEngine(localFs, remoteFsFactory, credentialStore)
    }
}
