package com.example.echomusic.di

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.DownloadManager
import com.example.echomusic.service.EchoCacheManager
import com.example.echomusic.service.EchoDataSourceFactory
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.Executors
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object MediaModule {

    @OptIn(UnstableApi::class)
    @Provides
    @Singleton
    fun provideDownloadManager(
        @ApplicationContext context: Context,
        cacheManager: EchoCacheManager,
        dataSourceFactory: EchoDataSourceFactory
    ): DownloadManager {
        return DownloadManager(
            context,
            cacheManager.databaseProvider,
            cacheManager.simpleCache,
            dataSourceFactory.createDownloadDataSourceFactory(),
            Executors.newFixedThreadPool(3)
        ).apply {
            maxParallelDownloads = 2
        }
    }
}
