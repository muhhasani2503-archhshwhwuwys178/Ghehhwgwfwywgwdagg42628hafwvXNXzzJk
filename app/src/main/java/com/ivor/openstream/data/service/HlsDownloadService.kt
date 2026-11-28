package com.ivor.cloudplay.data.service

import android.app.Notification
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadService
import androidx.media3.exoplayer.scheduler.Scheduler
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class HlsDownloadService : DownloadService(
    1, // NOTIFICATION_ID
    DEFAULT_FOREGROUND_NOTIFICATION_UPDATE_INTERVAL,
    "download_channel",
    com.ivor.cloudplay.R.string.download_channel_name,
    0
) {

    @Inject
    lateinit var media3DownloadManager: DownloadManager

    @Inject
    lateinit var notificationHelper: androidx.media3.exoplayer.offline.DownloadNotificationHelper

    @Inject
    lateinit var backgroundGate: DownloadBackgroundGate

    override fun onCreate() {
        super.onCreate()
        // After super: creating the service is what resumes the DownloadManager.
        backgroundGate.onServiceCreated()
    }

    override fun getDownloadManager(): DownloadManager = media3DownloadManager

    override fun getScheduler(): Scheduler? = null

    @OptIn(UnstableApi::class)
    override fun getForegroundNotification(
        downloads: MutableList<Download>,
        notMetRequirements: Int
    ): Notification {
        return notificationHelper.buildProgressNotification(
            this,
            com.ivor.cloudplay.R.drawable.ic_stat_cloudplay,
            null,
            null,
            downloads,
            notMetRequirements
        )
    }
}
