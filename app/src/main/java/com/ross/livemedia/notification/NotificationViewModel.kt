package com.ross.livemedia.notification

import android.app.Application
import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.drawable.Icon
import android.media.session.PlaybackState
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.service.notification.StatusBarNotification
import com.ross.livemedia.R
import com.ross.livemedia.lockscreen.LockScreenManager
import com.ross.livemedia.media.AlbumArtCache
import com.ross.livemedia.media.MediaStateManager
import com.ross.livemedia.media.MusicProvider
import com.ross.livemedia.media.MusicState
import com.ross.livemedia.qs.QSStateProvider
import com.ross.livemedia.storage.HideOnPauseOption
import com.ross.livemedia.storage.NotificationActionType
import com.ross.livemedia.storage.NotificationCardStyle
import com.ross.livemedia.storage.PillContent
import com.ross.livemedia.storage.SettingsSnapshot
import com.ross.livemedia.storage.StorageHelper
import com.ross.livemedia.utils.Logger
import com.ross.livemedia.utils.buildArtistAlbumTitle
import com.ross.livemedia.utils.buildBaseBigTextStyle
import com.ross.livemedia.utils.buildNativeProgressStyle
import com.ross.livemedia.utils.brightenProgressAccent
import com.ross.livemedia.utils.combineProviderAndTimestamp
import com.ross.livemedia.utils.createDirectOutputSwitcherAction
import com.ross.livemedia.utils.createNativeMediaAction
import com.ross.livemedia.utils.getAppName
import com.ross.livemedia.utils.needsTickerScroll
import com.ross.livemedia.utils.provideShortCriticalText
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
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs

private const val BRIEF_TITLE_DURATION_MS = 3_500L
private const val WORD_TICKER_INTERVAL_MS = 1_600L
private const val NON_UNIT_SPEED_UPDATE_MS = 1_000L
private const val TIMESTAMP_REFRESH_MS = 2_000L
private const val PROGRESS_REFRESH_MS = 1_000L
private const val PAUSE_DEBOUNCE_MS = 350L
private const val PAUSE_HIDE_DELAY_MS = 60_000L
private const val HEADS_UP_COLLAPSE_COOLDOWN_MS = 650L
private const val CHANNEL_ID = MediaNotificationListenerService.CHANNEL_ID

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

    // Avoid repeated PackageManager & Icon allocations on every periodic notification refresh
    private val appNameCache = ConcurrentHashMap<String, String>()
    private val launchPendingIntentCache = ConcurrentHashMap<String, PendingIntent>()
    private val providerSmallIconCache = ConcurrentHashMap<Int, Icon>()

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
        appNameCache.clear()
        launchPendingIntentCache.clear()
        providerSmallIconCache.clear()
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
        val elapsedSinceTrackStart = (nowElapsed - trackStartElapsedMs).coerceAtLeast(0L)

        notificationUpdateScheduler.stop()
        renderJob?.cancel()
        renderJobIsPeriodic = isPeriodicTick
        renderJob = scope.launch {
            val built = withContext(Dispatchers.IO) {
                buildNotification(musicState, prefs, elapsedSinceTrackStart)
            }
            ensureActive()
            if (generation == renderGeneration.get()) {
                if (reconcileMediaMonitoring()) return@launch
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
        if (!lockScreenManager.isScreenUnlocked() && !prefs.showOnAod) return null
        if (!state.isPlaying) return null
        val progressNeedsRefresh = shouldRefreshProgress(state, prefs)
        if (isInHeadsUpFreeze() && !progressNeedsRefresh) return null

        val nowElapsed = SystemClock.elapsedRealtime()
        val elapsedSinceStart = (nowElapsed - trackStartElapsedMs).coerceAtLeast(0L)
        val pillMode = prefs.pillContent
        val styleMode = prefs.notificationStyle
        val isNormalSpeed = abs(state.playbackSpeed - 1f) < 0.01f

        var minDelay: Long? = null
        fun consider(ms: Long) {
            minDelay = if (minDelay == null) ms else minOf(minDelay!!, ms)
        }

        if (pillMode == PillContent.TITLE_THEN_CHRONO && elapsedSinceStart < BRIEF_TITLE_DURATION_MS) {
            consider((BRIEF_TITLE_DURATION_MS - elapsedSinceStart).coerceAtLeast(150L))
        }

        if (!isNormalSpeed && (pillMode == PillContent.ELAPSED || pillMode == PillContent.REMAINING || pillMode == PillContent.TITLE_THEN_CHRONO)) {
            consider(NON_UNIT_SPEED_UPDATE_MS)
        }

        if (pillMode == PillContent.TITLE &&
            prefs.isScrollEnabled &&
            needsTickerScroll(state.title, state.artist, prefs.includeArtistInPill)
        ) {
            consider(WORD_TICKER_INTERVAL_MS)
        }

        if (prefs.showTimestamp) {
            consider(TIMESTAMP_REFRESH_MS)
        }

        val showingProgressBar = progressNeedsRefresh
        if (showingProgressBar) {
            consider(PROGRESS_REFRESH_MS)
        }

        return minDelay
    }

    private fun shouldRefreshProgress(state: MusicState, prefs: SettingsSnapshot): Boolean =
        prefs.showProgress && !state.isLiveStream && state.duration > 0L && state.isPlaying

    private fun resolveAppName(packageName: String): String {
        return appNameCache.getOrPut(packageName) {
            context.packageManager.getAppName(
                packageName,
                context.getString(R.string.unknown_app)
            ).toString()
        }
    }

    private fun resolveFallbackContentIntent(packageName: String): PendingIntent? {
        launchPendingIntentCache[packageName]?.let { return it }
        val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return null
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pi = PendingIntent.getActivity(
            context,
            packageName.hashCode(),
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        launchPendingIntentCache[packageName] = pi
        return pi
    }

    private fun resolveSmallIcon(musicAppName: String, packageName: String): Icon {
        val provider = MusicProvider.getByAppNameOrPackage(musicAppName, packageName)
        if (provider != MusicProvider.UNKNOWN) {
            // Lightweight cached resource Icon avoids 64x64 Bitmap Binder parceling on every notify()
            return providerSmallIconCache.getOrPut(provider.iconRes) {
                Icon.createWithResource(context, provider.iconRes)
            }
        }
        return artCache.getSourceSmallIcon(packageName)
            ?: providerSmallIconCache.getOrPut(MusicProvider.UNKNOWN.iconRes) {
                Icon.createWithResource(context, MusicProvider.UNKNOWN.iconRes)
            }
    }

    private data class BuiltNotification(
        val notification: Notification,
        val fingerprint: String,
    )

    private fun buildNotification(
        musicState: MusicState,
        prefs: SettingsSnapshot,
        elapsedSinceTrackStartMs: Long,
    ): BuiltNotification {
        val nowElapsed = SystemClock.elapsedRealtime()
        val positionMs = musicState.interpolatedPosition(nowElapsed)
        val durationMs = musicState.duration

        val contentIntent = musicState.sessionActivity ?: resolveFallbackContentIntent(musicState.packageName)
        val musicAppName = resolveAppName(musicState.packageName)

        val cachedArtwork = if (prefs.showAlbumArt || prefs.useDynamicColor || prefs.showProgress) {
            artCache.getOrLoadArtwork(musicState)
        } else {
            null
        }

        // Use only a color extracted from this track's cover. Player notification colors
        // are often unrelated to the artwork and can make the bar/icon visibly disagree.
        val progressAccentColor = cachedArtwork?.accentColor
        val accentColor: Int? = if (prefs.useDynamicColor) {
            progressAccentColor
        } else {
            null
        }

        val smallIcon = resolveSmallIcon(musicAppName, musicState.packageName)
        val provider = MusicProvider.getByAppNameOrPackage(musicAppName, musicState.packageName)
        NotificationPreviewState.publish(
            NotificationPreviewTrack(
                packageName = musicState.packageName,
                title = musicState.title,
                artist = musicState.artist,
                album = musicState.albumName,
                providerName = musicAppName,
                providerIconRes = provider.iconRes,
                positionMs = positionMs,
                durationMs = durationMs,
                isPlaying = musicState.isEffectivelyPlaying,
                albumArt = cachedArtwork?.bitmap ?: musicState.albumArt,
                accentColor = progressAccentColor?.let(::brightenProgressAccent)
            )
        )

        val effectiveStyle = prefs.notificationStyle

        val pillMode = prefs.pillContent
        val shortCriticalText = provideShortCriticalText(
            title = musicState.title,
            artist = musicState.artist,
            positionMs = positionMs,
            durationMs = durationMs,
            isPlaying = musicState.isPlaying,
            playbackSpeed = musicState.playbackSpeed,
            pillContent = pillMode,
            isScrollEnabled = prefs.isScrollEnabled,
            includeArtistInPill = prefs.includeArtistInPill,
            elapsedSinceTrackStartMs = elapsedSinceTrackStartMs,
            canUseNativeChronometer = false,
            briefTitleDurationMs = BRIEF_TITLE_DURATION_MS,
        )

        val subText = combineProviderAndTimestamp(
            musicProvider = musicAppName,
            showMusicProvider = prefs.showMusicProvider,
            showTimestamp = prefs.showTimestamp,
            positionMs = positionMs,
            durationMs = durationMs
        )

        val builder = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(smallIcon)
            .setContentTitle(musicState.title)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_PROGRESS)
            .setVisibility(
                if (prefs.showOnAod) Notification.VISIBILITY_PUBLIC
                else Notification.VISIBILITY_PRIVATE
            )
            .setShortCriticalText(shortCriticalText)
            .setSubText(subText)
            .setShowWhen(false)
            .setUsesChronometer(false)

        if (Build.VERSION.SDK_INT >= 37) {
            builder.setRequestPromotedOngoing(true)
            builder.addExtras(Bundle().apply {
                putBoolean(Notification.EXTRA_PREFER_SMALL_ICON, true)
            })
        } else {
            builder.addExtras(Bundle().apply {
                putBoolean("android.requestPromotedOngoing", true)
            })
        }

        if (accentColor != null) {
            builder.setColor(accentColor)
        }

        var progressUnit = -1
        when (effectiveStyle) {
            NotificationCardStyle.PROGRESS -> {
                if (prefs.showProgress) {
                    progressUnit = (positionMs / 1000L).toInt()
                    builder.setStyle(
                        buildNativeProgressStyle(
                            context = context,
                            durationMs = durationMs,
                            positionMs = positionMs,
                            accentColor = progressAccentColor,
                            isIndeterminate = musicState.isLiveStream
                        )
                    )
                } else {
                    builder.setStyle(buildBaseBigTextStyle())
                }
            }
            NotificationCardStyle.COMPACT -> {
                builder.setStyle(buildBaseBigTextStyle())
                if (prefs.showProgress && !musicState.isLiveStream) {
                    progressUnit = (positionMs / 1000L).toInt()
                    builder.setProgress(
                        (durationMs / 1000L).coerceIn(1L, Int.MAX_VALUE.toLong()).toInt(),
                        (positionMs / 1000L).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
                        false
                    )
                }
            }
        }

        if (prefs.showAlbumArt && cachedArtwork?.bitmap != null) {
            builder.setLargeIcon(cachedArtwork.bitmap)
        }

        val contentText = if (prefs.showArtistName || prefs.showAlbumName) {
            buildArtistAlbumTitle(
                showArtistName = prefs.showArtistName,
                showAlbumName = prefs.showAlbumName,
                musicState = musicState
            )
        } else {
            ""
        }
        if (contentText.isNotEmpty()) {
            builder.setContentText(contentText)
        }

        val sourceActions = artCache.getSourceActions(musicState.packageName)
        val effectiveActions = prefs.resolveActions(musicState.packageName)
        if (prefs.showActionButtons) {
            addSmartTransportActions(
                builder = builder,
                state = musicState,
                prefs = prefs,
                effectiveActions = effectiveActions,
                sourceActions = sourceActions,
                artworkAccentColor = progressAccentColor
            )
        }

        if (contentIntent != null) {
            builder.setContentIntent(contentIntent)
        }

        val fingerprint = buildString {
            append(musicState.trackKey).append('|')
            append(musicState.isEffectivelyPlaying).append('|')
            append(musicState.isPlaying).append('|')
            append(musicState.artCacheKey).append('|')
            append(effectiveStyle.ordinal).append('|')
            append(shortCriticalText).append('|')
            append(subText).append('|')
            append(contentText).append('|')
            append(progressUnit).append('|')
            append(accentColor).append('|')
            append(prefs.showAlbumArt).append('|')
            append(prefs.showActionButtons).append('|')
            append(prefs.useIconOnlyActions).append('|')
            effectiveActions.forEach { append(it).append('|') }
            append(prefs.showOnAod).append('|')
            append(prefs.includeArtistInPill).append('|')
            append(sourceActions?.hashCode() ?: 0)
        }

        return BuiltNotification(builder.build(), fingerprint)
    }

    private fun addSmartTransportActions(
        builder: Notification.Builder,
        state: MusicState,
        prefs: SettingsSnapshot,
        effectiveActions: List<NotificationActionType>,
        sourceActions: com.ross.livemedia.media.SourceMediaActions?,
        artworkAccentColor: Int?,
    ) {
        val iconOnly = prefs.useIconOnlyActions
        effectiveActions.forEach { slotAction ->
            addActionForType(
                builder = builder,
                actionType = slotAction,
                state = state,
                iconOnly = iconOnly,
                sourceActions = sourceActions,
                artworkAccentColor = artworkAccentColor
            )
        }
    }

    private fun addActionForType(
        builder: Notification.Builder,
        actionType: NotificationActionType,
        state: MusicState,
        iconOnly: Boolean,
        sourceActions: com.ross.livemedia.media.SourceMediaActions?,
        artworkAccentColor: Int?,
    ) {
        when (actionType) {
            NotificationActionType.OUTPUT_SWITCHER -> {
                builder.addAction(
                    createDirectOutputSwitcherAction(
                        context = context,
                        targetPackage = state.packageName,
                        sessionToken = state.sessionToken,
                        requestCode = MediaStateManager.REQUEST_CODE_MEDIA_OUTPUT,
                        iconOnly = iconOnly
                    )
                )
            }
            NotificationActionType.PREVIOUS -> {
                if (state.actions == 0L || state.supportsAction(PlaybackState.ACTION_SKIP_TO_PREVIOUS)) {
                    builder.addAction(
                        createNativeMediaAction(
                            context = context,
                            iconRes = R.drawable.ic_skip_previous_rounded,
                            title = context.getString(R.string.action_previous),
                            action = MediaStateManager.ACTION_SKIP_TO_PREVIOUS,
                            requestCode = MediaStateManager.REQUEST_CODE_PREVIOUS,
                            iconOnly = iconOnly,
                            primaryEmphasis = false,
                            directPendingIntent = sourceActions?.previousIntent
                        )
                    )
                } else if (state.supportsAction(PlaybackState.ACTION_REWIND)) {
                    builder.addAction(
                        createNativeMediaAction(
                            context = context,
                            iconRes = R.drawable.ic_replay_10_rounded,
                            title = context.getString(R.string.action_rewind),
                            action = MediaStateManager.ACTION_REWIND,
                            requestCode = MediaStateManager.REQUEST_CODE_REWIND,
                            iconOnly = iconOnly,
                            primaryEmphasis = false,
                            directPendingIntent = sourceActions?.rewindIntent
                        )
                    )
                }
            }
            NotificationActionType.PLAY_PAUSE -> {
                val showPause = state.isEffectivelyPlaying
                builder.addAction(
                    createNativeMediaAction(
                        context = context,
                        iconRes = if (showPause) R.drawable.ic_pause_rounded else R.drawable.ic_play_rounded,
                        title = context.getString(if (showPause) R.string.action_pause else R.string.action_play),
                        action = MediaStateManager.ACTION_PLAY_PAUSE,
                        requestCode = MediaStateManager.REQUEST_CODE_PLAY_PAUSE,
                        iconOnly = iconOnly,
                        primaryEmphasis = true,
                        directPendingIntent = sourceActions?.playPauseIntent,
                        iconTintColor = artworkAccentColor,
                        semanticAction = if (showPause) {
                            Notification.Action.SEMANTIC_ACTION_PAUSE
                        } else {
                            Notification.Action.SEMANTIC_ACTION_PLAY
                        }
                    )
                )
            }
            NotificationActionType.NEXT -> {
                if (state.actions == 0L || state.supportsAction(PlaybackState.ACTION_SKIP_TO_NEXT)) {
                    builder.addAction(
                        createNativeMediaAction(
                            context = context,
                            iconRes = R.drawable.ic_skip_next_rounded,
                            title = context.getString(R.string.action_next),
                            action = MediaStateManager.ACTION_SKIP_TO_NEXT,
                            requestCode = MediaStateManager.REQUEST_CODE_NEXT,
                            iconOnly = iconOnly,
                            primaryEmphasis = false,
                            directPendingIntent = sourceActions?.nextIntent
                        )
                    )
                } else if (state.supportsAction(PlaybackState.ACTION_FAST_FORWARD)) {
                    builder.addAction(
                        createNativeMediaAction(
                            context = context,
                            iconRes = R.drawable.ic_forward_30_rounded,
                            title = context.getString(R.string.action_fast_forward),
                            action = MediaStateManager.ACTION_FAST_FORWARD,
                            requestCode = MediaStateManager.REQUEST_CODE_FAST_FORWARD,
                            iconOnly = iconOnly,
                            primaryEmphasis = false,
                            directPendingIntent = sourceActions?.fastForwardIntent
                        )
                    )
                }
            }
            NotificationActionType.SEEK_BACKWARD -> {
                builder.addAction(
                    createNativeMediaAction(
                        context = context,
                        iconRes = R.drawable.ic_replay_10_rounded,
                        title = context.getString(R.string.action_seek_backward_short),
                        action = MediaStateManager.ACTION_SEEK_BACKWARD_10,
                        requestCode = MediaStateManager.REQUEST_CODE_SEEK_BACKWARD_10,
                        iconOnly = iconOnly,
                        primaryEmphasis = false
                    )
                )
            }
            NotificationActionType.SEEK_FORWARD -> {
                builder.addAction(
                    createNativeMediaAction(
                        context = context,
                        iconRes = R.drawable.ic_forward_30_rounded,
                        title = context.getString(R.string.action_seek_forward_short),
                        action = MediaStateManager.ACTION_SEEK_FORWARD_10,
                        requestCode = MediaStateManager.REQUEST_CODE_SEEK_FORWARD_10,
                        iconOnly = iconOnly,
                        primaryEmphasis = false
                    )
                )
            }
        }
    }
}
