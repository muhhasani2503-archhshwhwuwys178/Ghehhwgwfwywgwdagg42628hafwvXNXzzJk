package com.ivor.cloudplay.data.providers

import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ProviderRegistry @Inject constructor(
    providers: Set<@JvmSuppressWildcards CatalogProvider>
) {
    private val providersById = providers.associateBy { it.id }

    fun getAll(): List<CatalogProvider> =
        providersById.values.toList()

    fun get(id: String): CatalogProvider? =
        providersById[id]
}
