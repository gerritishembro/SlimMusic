package com.example.echomusic.service

import android.app.Notification
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadNotificationHelper
import androidx.media3.exoplayer.offline.DownloadService
import androidx.media3.exoplayer.scheduler.Scheduler
import com.example.R
import com.example.echomusic.data.local.SongDao
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(UnstableApi::class)
@AndroidEntryPoint
class MusicDownloadService : DownloadService(
    FOREGROUND_NOTIFICATION_ID,
    DEFAULT_FOREGROUND_NOTIFICATION_UPDATE_INTERVAL,
    CHANNEL_ID,
    R.string.download_channel_name,
    R.string.download_channel_description
) {
    @Inject
    lateinit var injectedDownloadManager: DownloadManager

    @Inject
    lateinit var songDao: SongDao

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var notificationHelper: DownloadNotificationHelper

    private val downloadListener = object : DownloadManager.Listener {
        override fun onDownloadChanged(
            downloadManager: DownloadManager,
            download: Download,
            finalException: Exception?
        ) {
            val songId = download.request.id
            serviceScope.launch {
                when (download.state) {
                    Download.STATE_COMPLETED -> songDao.setDownloadState(songId, downloaded = true, progress = 1f)
                    Download.STATE_FAILED, Download.STATE_STOPPED -> {
                        songDao.setDownloadState(songId, downloaded = false, progress = 0f)
                    }
                    Download.STATE_QUEUED, Download.STATE_RESTARTING -> {
                        songDao.setDownloadState(songId, downloaded = false, progress = 0.04f)
                    }
                    Download.STATE_DOWNLOADING -> {
                        val rawPct = download.percentDownloaded
                        val pct = if (rawPct > 0f) (rawPct / 100f).coerceIn(0.06f, 0.99f) else 0.06f
                        songDao.setDownloadState(songId, downloaded = false, progress = pct)
                    }
                    Download.STATE_REMOVING -> songDao.setDownloadState(songId, downloaded = false, progress = 0f)
                    else -> Unit
                }
            }
        }

        override fun onDownloadRemoved(downloadManager: DownloadManager, download: Download) {
            serviceScope.launch {
                songDao.setDownloadState(download.request.id, downloaded = false, progress = 0f)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        notificationHelper = DownloadNotificationHelper(this, CHANNEL_ID)
        injectedDownloadManager.addListener(downloadListener)
    }

    override fun getDownloadManager(): DownloadManager = injectedDownloadManager

    override fun getScheduler(): Scheduler? = null

    override fun getForegroundNotification(
        downloads: MutableList<Download>,
        notMetRequirements: Int
    ): Notification {
        return notificationHelper.buildProgressNotification(
            this,
            android.R.drawable.stat_sys_download,
            null,
            null,
            downloads,
            notMetRequirements
        )
    }

    override fun onDestroy() {
        injectedDownloadManager.removeListener(downloadListener)
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "echo_downloads"
        private const val FOREGROUND_NOTIFICATION_ID = 2001
    }
}
