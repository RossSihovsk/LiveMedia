package com.ross.livemedia.notification

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.ross.livemedia.BuildConfig
import com.ross.livemedia.R
import com.ross.livemedia.utils.Logger

class MediaNotificationListenerService : NotificationListenerService() {
    private val logger = Logger("MediaListenerService")
    private var viewModel: NotificationViewModel? = null

    private val notificationManager by lazy {
        getSystemService(NOTIFICATION_SERVICE) as NotificationManager
    }

    override fun onCreate() {
        super.onCreate()
        logger.info("onCreate")
        createNotificationChannel()
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        logger.info("onListenerConnected")

        val vm = viewModel ?: NotificationViewModel(
            context = application,
            onShowNotification = { notification ->
                if (BuildConfig.DEBUG) {
                    val promotable = notification.hasPromotableCharacteristics()
                    val canPromote = notificationManager.canPostPromotedNotifications()
                    logger.info("notify() promotable=$promotable canPostPromoted=$canPromote chip=${notification.shortCriticalText}")
                }
                notificationManager.notify(NOTIFICATION_ID, notification)
            },
            onCancelNotification = {
                notificationManager.cancel(NOTIFICATION_ID)
            },
            hasOtherLiveUpdateNotification = {
                checkOtherLiveUpdateNotification()
            }
        ).also { viewModel = it }

        MediaActionReceiver.actionHandler = { action ->
            vm.onTransportControlAction(action)
        }

        vm.init()

        // Warm up source player smallIcons & colors from any already-posted media notifications
        runCatching {
            activeNotifications?.forEach { sbn ->
                vm.onNotificationPosted(sbn)
            }
        }
    }

    override fun onListenerDisconnected() {
        logger.info("onListenerDisconnected")
        MediaActionReceiver.actionHandler = null
        viewModel?.cleanup()
        viewModel = null
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        MediaActionReceiver.actionHandler = null
        viewModel?.cleanup()
        viewModel = null
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val vm = viewModel ?: return
        vm.onNotificationPosted(sbn)
        vm.onAnyNotificationChanged()
    }

    override fun onNotificationRemoved(
        sbn: StatusBarNotification?,
        rankingMap: RankingMap?,
        reason: Int
    ) {
        val vm = viewModel ?: return
        if (sbn != null) {
            if (sbn.id == NOTIFICATION_ID && sbn.packageName == packageName) {
                if (reason == REASON_CANCEL || reason == REASON_CANCEL_ALL) {
                    vm.onNotificationDismissed()
                }
            } else if (sbn.packageName != packageName) {
                vm.onSourceNotificationRemoved(sbn.packageName)
            }
        }
        vm.onAnyNotificationChanged()
    }

    override fun onNotificationRankingUpdate(rankingMap: RankingMap?) {
        viewModel?.onAnyNotificationChanged()
    }

    private fun checkOtherLiveUpdateNotification(): Boolean {
        val active = runCatching { activeNotifications }.getOrNull()
        if (active.isNullOrEmpty()) return false
        val ourPkg = packageName
        for (sbn in active) {
            if (sbn.packageName == ourPkg) continue
            val notification = sbn.notification ?: continue
            // Ground-truth Android 16+ flag indicating an actively promoted Live Update notification
            if ((notification.flags and Notification.FLAG_PROMOTED_ONGOING) != 0) {
                return true
            }
        }
        return false
    }

    private fun createNotificationChannel() {
        notificationManager.deleteNotificationChannel(LEGACY_CHANNEL_ID)
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.channel_media_live_updates),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
            enableLights(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        notificationManager.createNotificationChannel(channel)
    }

    companion object {
        private const val NOTIFICATION_ID = 1337
        private const val LEGACY_CHANNEL_ID = "MediaLiveUpdateChannel"
        internal const val CHANNEL_ID = "MediaLiveUpdateChannel_v2"
    }
}
