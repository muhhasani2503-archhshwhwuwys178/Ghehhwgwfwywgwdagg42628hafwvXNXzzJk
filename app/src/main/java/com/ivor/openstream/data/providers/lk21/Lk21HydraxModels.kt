package com.ivor.cloudplay.data.providers.lk21

data class HydraxData(
    val slug: String? = null,
    val md5Id: String? = null,
    val userId: String? = null,
    val media: String? = null
)

data class HydraxMedia(
    val mp4: HydraxMp4? = null
)

data class HydraxMp4(
    val sources: List<HydraxSource>? = null
)

data class HydraxSource(
    val label: String? = null,
    val codec: String? = null,
    val path: String? = null,
    val url: String? = null,
    val size: Long? = null
)

data class PlayCdnVerifyResponse(
    val status: String? = null,
    val fileUrl: String? = null,
    val message: String? = null
)
