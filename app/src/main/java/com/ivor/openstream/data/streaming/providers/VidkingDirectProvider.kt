package com.ivor.cloudplay.data.streaming.providers

import com.ivor.cloudplay.data.streaming.StreamProvider
import com.ivor.cloudplay.domain.model.MediaIdentity
import com.ivor.cloudplay.domain.model.VideoServer

class VidkingDirectProvider(
    private val api: VidkingDirectApi,
    private val spec: VidkingServerSpec
) : StreamProvider {
    override val id: String = "vidking-${spec.id}"
    override val displayName: String = "Vidking · ${spec.name}"
    override val priority: Int = spec.priority
    override val isEnabled: Boolean = true

    override suspend fun resolve(identity: MediaIdentity): Result<List<VideoServer>> =
        runCatching { api.resolve(spec, identity) }
}
