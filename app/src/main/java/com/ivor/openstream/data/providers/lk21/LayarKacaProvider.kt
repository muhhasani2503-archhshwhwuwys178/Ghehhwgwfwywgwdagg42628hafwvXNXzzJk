package com.ivor.cloudplay.data.providers.lk21

import com.ivor.cloudplay.data.providers.CatalogProvider
import com.ivor.cloudplay.data.providers.ProviderTitle
import javax.inject.Inject

class LayarKacaProvider @Inject constructor() : CatalogProvider {

    override val id = "lk21"
    override val name = "LK21"

    override suspend fun getCatalog(): Result<List<ProviderTitle>> {
        return Result.success(emptyList())
    }
}
