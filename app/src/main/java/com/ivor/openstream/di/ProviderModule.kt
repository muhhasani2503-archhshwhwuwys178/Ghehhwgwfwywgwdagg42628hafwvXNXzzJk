package com.ivor.cloudplay.di

import com.ivor.cloudplay.data.providers.CatalogProvider
import com.ivor.cloudplay.data.providers.lk21.LayarKacaProvider
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

@Module
@InstallIn(SingletonComponent::class)
abstract class ProviderModule {

    @Binds
    @IntoSet
    abstract fun bindLk21Provider(
        provider: LayarKacaProvider
    ): CatalogProvider
}
