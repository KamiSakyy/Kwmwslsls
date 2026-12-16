package ru.kwmwslsls.tsuyu;

import android.app.Notification;

import androidx.media3.common.util.NotificationUtil;
import androidx.media3.exoplayer.offline.Download;
import androidx.media3.exoplayer.offline.DownloadManager;
import androidx.media3.exoplayer.offline.DownloadNotificationHelper;
import androidx.media3.exoplayer.offline.DownloadService;

import java.util.List;

public final class TsuyuDownloadService extends DownloadService {
    private static final int NOTIFICATION_ID = 811;
    private static final int DONE_NOTIFICATION_ID = 812;
    private static final String CHANNEL_ID = "tsuyu_downloads";
    private static volatile DownloadNotificationHelper notificationHelper;
    private static boolean downloadListenerRegistered;

    public TsuyuDownloadService() {
        super(NOTIFICATION_ID, DEFAULT_FOREGROUND_NOTIFICATION_UPDATE_INTERVAL,
                CHANNEL_ID, R.string.download_channel_name, R.string.download_channel_description);
    }

    @Override
    protected synchronized DownloadManager getDownloadManager() {
        DownloadManager manager = DownloadCenter.manager(this);
        if (!downloadListenerRegistered) {
            manager.addListener(new DownloadManager.Listener() {
                @Override
                public void onDownloadChanged(DownloadManager downloadManager, Download download, Exception finalException) {
                    if (download.state != Download.STATE_COMPLETED && download.state != Download.STATE_FAILED) return;
                    String title = DownloadCenter.savedTitle(download);
                    Notification notification = download.state == Download.STATE_COMPLETED
                            ? helper().buildDownloadCompletedNotification(
                                    getApplicationContext(), R.drawable.ic_stat_download, null, title)
                            : helper().buildDownloadFailedNotification(
                                    getApplicationContext(), R.drawable.ic_stat_download, null, title);
                    NotificationUtil.setNotification(getApplicationContext(), DONE_NOTIFICATION_ID, notification);
                }
            });
            downloadListenerRegistered = true;
        }
        return manager;
    }

    @Override
    protected androidx.media3.exoplayer.scheduler.Scheduler getScheduler() {
        return null;
    }

    @Override
    protected Notification getForegroundNotification(List<Download> downloads, int notMetRequirements) {
        return helper().buildProgressNotification(this, R.drawable.ic_stat_download,
                null, null, downloads, notMetRequirements);
    }

    private DownloadNotificationHelper helper() {
        if (notificationHelper == null) {
            synchronized (TsuyuDownloadService.class) {
                if (notificationHelper == null) notificationHelper = new DownloadNotificationHelper(this, CHANNEL_ID);
            }
        }
        return notificationHelper;
    }
}
