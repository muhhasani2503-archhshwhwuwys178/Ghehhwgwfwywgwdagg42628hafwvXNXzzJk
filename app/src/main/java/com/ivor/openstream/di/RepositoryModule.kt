package com.ivor.cloudplay.di

import com.ivor.cloudplay.data.repository.AnimeRepositoryImpl
import com.ivor.cloudplay.data.repository.DownloadRepositoryImpl
import com.ivor.cloudplay.data.repository.WatchLaterRepositoryImpl
import com.ivor.cloudplay.data.repository.WatchProgressRepositoryImpl
import com.ivor.cloudplay.data.repository.CombinedSubtitleRepository
import com.ivor.cloudplay.domain.repository.SubtitleRepository
import com.ivor.cloudplay.data.extensions.ExtensionRepositoryImpl
import com.ivor.cloudplay.domain.repository.AnimeRepository
import com.ivor.cloudplay.domain.repository.DownloadRepository
import com.ivor.cloudplay.domain.repository.ExtensionRepository
import com.ivor.cloudplay.domain.repository.WatchLaterRepository
import com.ivor.cloudplay.domain.repository.WatchProgressRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    abstract fun bindAnimeRepository(
        animeRepositoryImpl: AnimeRepositoryImpl
    ): AnimeRepository

    @Binds
    abstract fun bindWatchLaterRepository(
        watchLaterRepositoryImpl: WatchLaterRepositoryImpl
    ): WatchLaterRepository

    @Binds
    abstract fun bindDownloadRepository(
        downloadRepositoryImpl: DownloadRepositoryImpl
    ): DownloadRepository

    @Binds
    abstract fun bindExtensionRepository(
        extensionRepositoryImpl: ExtensionRepositoryImpl
    ): ExtensionRepository

    @Binds
    abstract fun bindWatchProgressRepository(
        watchProgressRepositoryImpl: WatchProgressRepositoryImpl
    ): WatchProgressRepository

    @Binds
    abstract fun bindSubtitleRepository(
        combinedSubtitleRepository: CombinedSubtitleRepository
    ): SubtitleRepository
}
