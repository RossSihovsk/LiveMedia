package com.ross.livemedia.notification

import android.app.Application
import android.app.Notification
import android.content.SharedPreferences
import android.os.Build
import android.os.SystemClock
import android.service.notification.StatusBarNotification
import com.ross.livemedia.lockscreen.LockScreenManager
import com.ross.livemedia.media.AlbumArtCache
import com.ross.livemedia.media.MediaStateManager
import com.ross.livemedia.media.MusicState
import com.ross.livemedia.qs.QSStateProvider
import com.ross.livemedia.notification.NotificationRefreshPolicy.shouldRefreshProgress
import com.ross.livemedia.storage.HideOnPauseOption
import com.ross.livemedia.storage.SettingsSnapshot
import com.ross.livemedia.storage.StorageHelper
import com.ross.livemedia.utils.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong

private const val PAUSE_DEBOUNCE_MS = 350L
private const val PAUSE_HIDE_DELAY_MS = 60_000L
private const val HEADS_UP_COLLAPSE_COOLDOWN_MS = 650L

class NotificationViewModel(
    private val context: Application,
    private val onShowNotification: (Notification) -> Unit,
    private val onCancelNotification: () -> Unit,
    private val hasOtherLiveUpdateNotification: () -> Boolean = { false }
) {
    private val logger = Logger("NotificationViewModel")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var sourceUpdateScope = CoroutineScope(
        SupervisorJob(scope.coroutineContext[Job]) + Dispatchers.Main.immediate
    )

    private val storageHelper = StorageHelper(context)
    private val artCache = AlbumArtCache(context)
    private val sourceResolver = NotificationSourceResolver(context, artCache)
    private val transportActions = NotificationTransportActions(context)
    private val lockScreenMetricBuilder = LockScreenMetricNotificationBuilder(context, artCache, transportActions)
    private val standardNotificationBuilder = StandardNotificationBuilder(context, artCache, transportActions)

    private lateinit var mediaStateManager: MediaStateManager
    private lateinit var lockScreenManager: LockScreenManager
    private lateinit var notificationUpdateScheduler: NotificationUpdateScheduler

    private var isInitialized = false
    private var isMediaMonitoringSuspended = false
    private var isQsOpen = false
    private var isHeadsUpOpen = false
    private var headsUpClosedAtElapsedMs = 0L
    private var isNotificationDismissed = false
    private var isPausedHidden = false
    private var cachedOtherLiveUpdateActive: Boolean = false

    private var lastTrackKey: String? = null
    private var trackStartElapsedMs: Long = 0L
    private var lastRenderedFingerprint: String? = null

    private var renderJob: Job? = null
    private var renderJobIsPeriodic = false
    private var pauseHideJob: Job? = null
    private var activePauseHideOption: HideOnPauseOption? = null
    private var headsUpResumeJob: Job? = null
    private var unlockRefreshJob: Job? = null
    private val renderGeneration = AtomicLong(0L)

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == StorageHelper.KEY_APP_THEME_MODE ||
            key == StorageHelper.KEY_ACCESSIBILITY_PERMISSION_SKIPPED
        ) {
            return@OnSharedPreferenceChangeListener
        }

        if (reconcileMediaMonitoring()) return@OnSharedPreferenceChangeListener
        syncQsDetectorActivation()
        cachedOtherLiveUpdateActive = if (storageHelper.hideNotificationOnOtherLiveUpdate) {
            hasOtherLiveUpdateNotification()
        } else {
            false
        }

        val controllerPushedUpdate = if (key == StorageHelper.KEY_DISABLED_PACKAGES) {
            mediaStateManager.maybeUpdateMediaController()
        } else {
            false
        }

        if (!controllerPushedUpdate) {
            mediaStateManager.getUpdatedMusicState()?.let {
                updateNotification(it, isPeriodicTick = false, fromPrefsChange = true)
            }
        }
    }

    fun init() {
        if (isInitialized) {
            if (!reconcileMediaMonitoring()) mediaStateManager.start()
            return
        }
        isInitialized = true
        logger.info("init")

        lockScreenManager = LockScreenManager(
            context = context,
            deviceLocked = {
                unlockRefreshJob?.cancel()
                isQsOpen = false
                isHeadsUpOpen = false
                QSStateProvider.updateQsState(false)
                QSStateProvider.updateHeadsUpState(false)
                if (!reconcileMediaMonitoring()) {
                    cachedOtherLiveUpdateActive = if (storageHelper.hideNotificationOnOtherLiveUpdate) {
                        hasOtherLiveUpdateNotification()
                    } else {
                        false
                    }
                    mediaStateManager.getUpdatedMusicState()?.let {
                        updateNotification(it, isPeriodicTick = false)
                    }
                }
            },
            screenMayBeUnlocked = {
                logger.info("Screen may be unlocked: checking media state")
                // USER_PRESENT can arrive before Keyguard/PowerManager reflect the unlock.
                // Keep retrying even if the first state check still reports locked.
                unlockRefreshJob?.cancel()
                unlockRefreshJob = scope.launch {
                    repeat(6) { attempt ->
                        if (attempt > 0) delay(250L)
                        if (lockScreenManager.isScreenUnlocked() && !reconcileMediaMonitoring()) {
                            mediaStateManager.maybeUpdateMediaController()
                            val latestState = mediaStateManager.getUpdatedMusicState()
                            logger.info(
                                "Unlock media resync: attempt=${attempt + 1}, " +
                                    "hasSession=${mediaStateManager.hasActiveSession()}, " +
                                    "hasState=${latestState != null}"
                            )
                            if (latestState != null) {
                                updateNotification(latestState, isPeriodicTick = false)
                                return@launch
                            }
                        }
                    }
                    logger.info("Unlock media resync finished without an active media state")
                }
            }
        )

        mediaStateManager = MediaStateManager(
            context = context,
            isAppEnabled = { pkg -> storageHelper.isAppEnabled(pkg) },
            onStateUpdated = { state ->
                syncQsDetectorActivation(hasActiveMedia = true)
                updateNotification(state, isPeriodicTick = false)
            },
            noActiveMedia = {
                logger.info("No active media: clearing notification and artwork cache")
                NotificationPreviewState.clear()
                syncQsDetectorActivation(hasActiveMedia = false)
                isPausedHidden = false
                isNotificationDismissed = false
                lastTrackKey = null
                artCache.clearArtwork()
                cancelAndStop()
            }
        )

        notificationUpdateScheduler = NotificationUpdateScheduler {
            val state = mediaStateManager.getUpdatedMusicState()
            if (state != null) {
                updateNotification(state, isPeriodicTick = true)
            }
            null
        }

        storageHelper.registerListener(prefsListener)

        scope.launch {
            QSStateProvider.isQsOpen.collectLatest { isOpen ->
                val wasOpen = isQsOpen
                isQsOpen = isOpen
                if (isOpen) {
                    if (storageHelper.hideNotificationOnQsOpen) {
                        cancelAndStop()
                    }
                } else if (wasOpen) {
                    mediaStateManager.getUpdatedMusicState()?.let {
                        updateNotification(it, isPeriodicTick = false)
                    }
                }
            }
        }

        // Freeze periodic notify() ticks while the tapped Heads-Up Live Activity popup is open/animating
        // so SystemUI spring transitions and M3 Expressive action buttons never stutter or re-zoom.
        scope.launch {
            QSStateProvider.isHeadsUpOpen.collectLatest { open ->
                val wasOpen = isHeadsUpOpen
                isHeadsUpOpen = open
                if (open) {
                    headsUpResumeJob?.cancel()
                    headsUpResumeJob = null
                    val currentState = mediaStateManager.getUpdatedMusicState()
                    val progressNeedsRefresh = currentState != null &&
                        shouldRefreshProgress(currentState, storageHelper.readSnapshot())
                    if (!progressNeedsRefresh) notificationUpdateScheduler.stop()
                    if (!progressNeedsRefresh && renderJobIsPeriodic) {
                        renderGeneration.incrementAndGet()
                        renderJob?.cancel()
                        renderJob = null
                        renderJobIsPeriodic = false
                    }
                } else if (wasOpen) {
                    headsUpClosedAtElapsedMs = SystemClock.elapsedRealtime()
                    headsUpResumeJob?.cancel()
                    headsUpResumeJob = scope.launch {
                        delay(HEADS_UP_COLLAPSE_COOLDOWN_MS)
                        if (!isHeadsUpOpen && !isQsOpen) {
                            mediaStateManager.getUpdatedMusicState()?.let { state ->
                                val nextDelay = computeNextRefreshDelayMs(state, storageHelper.readSnapshot())
                                if (nextDelay != null && nextDelay > 0L) {
                                    notificationUpdateScheduler.scheduleAfter(nextDelay)
                                }
                            }
                        }
                    }
                }
            }
        }

        cachedOtherLiveUpdateActive = if (storageHelper.hideNotificationOnOtherLiveUpdate) {
            hasOtherLiveUpdateNotification()
        } else {
            false
        }

        if (!reconcileMediaMonitoring()) mediaStateManager.start()
        syncQsDetectorActivation(hasActiveMedia = mediaStateManager.hasActiveSession())
    }

    fun cleanup() {
        logger.info("cleanup")
        if (!isInitialized) return
        isInitialized = false
        NotificationPreviewState.clear()
        cancelAndStop()
        headsUpResumeJob?.cancel()
        headsUpResumeJob = null
        unlockRefreshJob?.cancel()
        unlockRefreshJob = null
        storageHelper.unregisterListener(prefsListener)
        lockScreenManager.cleanup()
        mediaStateManager.cleanup()
        artCache.clearAll()
        sourceResolver.clear()
        QSStateProvider.setMonitoringNeeded(false)
        scope.cancel()
    }

    fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (!isInitialized || sbn == null) return
        if (isMediaMonitoringSuspended || shouldSuspendForLock()) return
        val notification = sbn.notification ?: return
        val isMediaNotif = notification.category == Notification.CATEGORY_TRANSPORT ||
            notification.extras?.containsKey(Notification.EXTRA_MEDIA_SESSION) == true

        if (isMediaNotif) {
            sourceUpdateScope.launch {
                val actionsChanged = withContext(Dispatchers.IO) {
                    artCache.cacheSourceNotificationInfo(sbn)
                }
                if (shouldSuspendForLock()) return@launch
                val needsSessionCheck = actionsChanged || !mediaStateManager.hasActiveSession()
                val pushed = if (needsSessionCheck) {
                    mediaStateManager.maybeUpdateMediaController()
                } else {
                    false
                }
                if (actionsChanged && !pushed) {
                    mediaStateManager.getUpdatedMusicState()?.let { state ->
                        if (state.packageName == sbn.packageName) {
                            updateNotification(state, isPeriodicTick = false)
                        }
                    }
                }
            }
        }
    }

    fun onSourceNotificationRemoved(packageName: String) {
        if (!isInitialized) return
        if (isMediaMonitoringSuspended || shouldSuspendForLock()) return
        artCache.clearPackageActions(packageName)
        mediaStateManager.getUpdatedMusicState()?.let { state ->
            if (state.packageName == packageName && !state.isEffectivelyPlaying) {
                updateNotification(state, isPeriodicTick = false)
            }
        }
    }

    fun onTransportControlAction(action: String?) {
        mediaStateManager.handleTransportControl(action)
    }

    fun onNotificationDismissed() {
        isNotificationDismissed = true
        cancelAndStop()
        logger.info("Notification dismissed by user")
    }

    fun onAnyNotificationChanged() {
        if (!isInitialized) return
        if (isMediaMonitoringSuspended || shouldSuspendForLock()) return
        if (!storageHelper.hideNotificationOnOtherLiveUpdate) {
            cachedOtherLiveUpdateActive = false
            return
        }
        if (!mediaStateManager.hasActiveSession()) return

        val isOtherActive = hasOtherLiveUpdateNotification()
        if (isOtherActive != cachedOtherLiveUpdateActive) {
            cachedOtherLiveUpdateActive = isOtherActive
            mediaStateManager.getUpdatedMusicState()?.let {
                updateNotification(it, isPeriodicTick = false)
            }
        }
    }

    private fun syncQsDetectorActivation(
        hasActiveMedia: Boolean = mediaStateManager.hasActiveSession()
    ) {
        // Keep lightweight Shade/Heads-Up monitoring active whenever media plays so both
        // shade auto-hide AND Heads-Up animation freeze work with zero idle cost.
        QSStateProvider.setMonitoringNeeded(hasActiveMedia && !isMediaMonitoringSuspended)
    }

    private fun shouldSuspendForLock(): Boolean =
        !storageHelper.showOnAod && !lockScreenManager.isScreenUnlocked()

    /** Suspend app-owned media processing while lock screen notifications are disabled. */
    private fun reconcileMediaMonitoring(): Boolean {
        if (shouldSuspendForLock()) {
            if (!isMediaMonitoringSuspended) {
                isMediaMonitoringSuspended = true
                unlockRefreshJob?.cancel()
                sourceUpdateScope.cancel()
                mediaStateManager.cleanup()
                QSStateProvider.setMonitoringNeeded(false)
                NotificationPreviewState.clear()
                cancelAndStop()
            }
            return true
        }
        if (isMediaMonitoringSuspended) {
            isMediaMonitoringSuspended = false
            sourceUpdateScope = CoroutineScope(
                SupervisorJob(scope.coroutineContext[Job]) + Dispatchers.Main.immediate
            )
            mediaStateManager.start()
        }
        return false
    }

    private fun cancelAndStop() {
        renderGeneration.incrementAndGet()
        renderJob?.cancel()
        renderJob = null
        pauseHideJob?.cancel()
        pauseHideJob = null
        activePauseHideOption = null
        headsUpResumeJob?.cancel()
        headsUpResumeJob = null
        lastRenderedFingerprint = null
        notificationUpdateScheduler.stop()
        onCancelNotification()
    }

    private fun isInHeadsUpFreeze(): Boolean {
        if (isHeadsUpOpen) return true
        val sinceClosed = SystemClock.elapsedRealtime() - headsUpClosedAtElapsedMs
        return headsUpClosedAtElapsedMs > 0L && sinceClosed in 0L until HEADS_UP_COLLAPSE_COOLDOWN_MS
    }

    private fun updateNotification(
        musicState: MusicState,
        isPeriodicTick: Boolean,
        fromPrefsChange: Boolean = false,
    ) {
        if (reconcileMediaMonitoring()) return
        val prefs = storageHelper.readSnapshot()
        val effectivelyPlaying = musicState.isEffectivelyPlaying

        if (effectivelyPlaying) {
            isNotificationDismissed = false
            isPausedHidden = false
            pauseHideJob?.cancel()
            pauseHideJob = null
            activePauseHideOption = null
        } else {
            if (prefs.hideNotificationOnPause) {
                when (prefs.hideOnPauseOption) {
                    HideOnPauseOption.IMMEDIATELY -> {
                        if (isPausedHidden || fromPrefsChange) {
                            isPausedHidden = true
                            cancelAndStop()
                            return
                        }
                        // Cancel any in-flight IO render immediately so it cannot re-post after pause!
                        renderGeneration.incrementAndGet()
                        renderJob?.cancel()
                        renderJob = null
                        notificationUpdateScheduler.stop()

                        if (activePauseHideOption != HideOnPauseOption.IMMEDIATELY || pauseHideJob?.isActive != true) {
                            pauseHideJob?.cancel()
                            activePauseHideOption = HideOnPauseOption.IMMEDIATELY
                            pauseHideJob = scope.launch {
                                delay(PAUSE_DEBOUNCE_MS)
                                val latest = mediaStateManager.getUpdatedMusicState()
                                if (latest == null || !latest.isEffectivelyPlaying) {
                                    isPausedHidden = true
                                    cancelAndStop()
                                }
                            }
                        }
                        return
                    }
                    HideOnPauseOption.ONE_MINUTE -> {
                        if (isPausedHidden) {
                            cancelAndStop()
                            return
                        }
                        if (activePauseHideOption != HideOnPauseOption.ONE_MINUTE || pauseHideJob?.isActive != true) {
                            pauseHideJob?.cancel()
                            activePauseHideOption = HideOnPauseOption.ONE_MINUTE
                            logger.info("Scheduling hide-on-pause in 1 minute")
                            pauseHideJob = scope.launch {
                                delay(PAUSE_HIDE_DELAY_MS)
                                val latest = mediaStateManager.getUpdatedMusicState()
                                if (latest == null || !latest.isEffectivelyPlaying) {
                                    isPausedHidden = true
                                    cancelAndStop()
                                }
                            }
                        }
                    }
                }
            } else {
                isPausedHidden = false
                pauseHideJob?.cancel()
                pauseHideJob = null
                activePauseHideOption = null
            }
        }

        if (isNotificationDismissed) return

        val screenUnlocked = lockScreenManager.isScreenUnlocked()
        if ((!screenUnlocked && !prefs.showOnAod) ||
            (isQsOpen && prefs.hideNotificationOnQsOpen) ||
            prefs.disabledPackages.contains(musicState.packageName) ||
            (prefs.hideNotificationOnOtherLiveUpdate && cachedOtherLiveUpdateActive)
        ) {
            cancelAndStop()
            return
        }

        // Never interrupt a live chip-tap Heads-Up animation with routine periodic progress/timestamp ticks
        if (isPeriodicTick && isInHeadsUpFreeze() && !shouldRefreshProgress(musicState, prefs)) {
            notificationUpdateScheduler.stop()
            return
        }

        val nowElapsed = SystemClock.elapsedRealtime()
        if (musicState.trackKey != lastTrackKey) {
            lastTrackKey = musicState.trackKey
            trackStartElapsedMs = nowElapsed
        }

        val generation = renderGeneration.incrementAndGet()
        val lockScreenMetric = NotificationRefreshPolicy.useLockScreenMetric(
            prefs, screenUnlocked, Build.VERSION.SDK_INT >= 37
        )
        val elapsedSinceTrackStart = (nowElapsed - trackStartElapsedMs).coerceAtLeast(0L)

        notificationUpdateScheduler.stop()
        renderJob?.cancel()
        renderJobIsPeriodic = isPeriodicTick
        renderJob = scope.launch {
            val built = withContext(Dispatchers.IO) {
                buildNotification(musicState, prefs, elapsedSinceTrackStart, lockScreenMetric)
            }
            ensureActive()
            if (generation == renderGeneration.get()) {
                if (reconcileMediaMonitoring()) return@launch
                if (lockScreenMetric != NotificationRefreshPolicy.useLockScreenMetric(
                        prefs, lockScreenManager.isScreenUnlocked(), Build.VERSION.SDK_INT >= 37
                    )
                ) {
                    mediaStateManager.getUpdatedMusicState()?.let {
                        updateNotification(it, isPeriodicTick = false)
                    }
                    return@launch
                }
                if (isPeriodicTick && isInHeadsUpFreeze() && !shouldRefreshProgress(musicState, prefs)) {
                    notificationUpdateScheduler.stop()
                    return@launch
                }
                if (fromPrefsChange || built.fingerprint != lastRenderedFingerprint) {
                    lastRenderedFingerprint = built.fingerprint
                    onShowNotification(built.notification)
                }
                if (!isInHeadsUpFreeze() || shouldRefreshProgress(musicState, prefs)) {
                    val nextDelay = computeNextRefreshDelayMs(musicState, prefs)
                    if (nextDelay != null && nextDelay > 0L) {
                        notificationUpdateScheduler.scheduleAfter(nextDelay)
                    } else {
                        notificationUpdateScheduler.stop()
                    }
                }
            }
        }
    }

    private fun computeNextRefreshDelayMs(state: MusicState, prefs: SettingsSnapshot): Long? {
        return NotificationRefreshPolicy.nextDelayMs(
            state = state,
            prefs = prefs,
            screenUnlocked = lockScreenManager.isScreenUnlocked(),
            screenInteractive = lockScreenManager.isScreenInteractive(),
            supportsMetricStyle = Build.VERSION.SDK_INT >= 37,
            headsUpFrozen = isInHeadsUpFreeze(),
            elapsedSinceTrackStartMs = (SystemClock.elapsedRealtime() - trackStartElapsedMs).coerceAtLeast(0L),
        )
    }

    private fun buildNotification(
        musicState: MusicState,
        prefs: SettingsSnapshot,
        elapsedSinceTrackStartMs: Long,
        lockScreenMetric: Boolean,
    ): BuiltNotification {
        val positionMs = musicState.interpolatedPosition(SystemClock.elapsedRealtime())
        val source = sourceResolver.resolve(musicState)
        val artwork = if (prefs.showAlbumArt || prefs.useDynamicColor || (!lockScreenMetric && prefs.showProgress)) {
            artCache.getOrLoadArtwork(musicState)
        } else null

        NotificationPreviewPublisher.publish(
            state = musicState,
            providerName = source.name,
            positionMs = positionMs,
            artwork = artwork,
            useDynamicColor = prefs.useDynamicColor,
        )

        if (Build.VERSION.SDK_INT >= 37 && lockScreenMetric) {
            return lockScreenMetricBuilder.build(
                musicState, source.name, source.contentIntent, positionMs, prefs, source.smallIcon, artwork
            )
        }
        return standardNotificationBuilder.build(
            musicState, prefs, elapsedSinceTrackStartMs, positionMs, source.name,
            source.contentIntent, source.smallIcon, artwork
        )
    }
}
