package com.ross.livemedia.notification

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import com.ross.livemedia.R
import com.ross.livemedia.media.AlbumArtCache
import com.ross.livemedia.media.MusicProvider
import com.ross.livemedia.media.MusicState
import com.ross.livemedia.utils.getAppName
import java.util.concurrent.ConcurrentHashMap

internal data class NotificationSource(
    val name: String,
    val smallIcon: Icon,
    val contentIntent: PendingIntent?,
)

internal class NotificationSourceResolver(
    private val context: Context,
    private val artCache: AlbumArtCache,
) {
    // Avoid repeated PackageManager & Icon allocations on every periodic notification refresh
    private val appNameCache = ConcurrentHashMap<String, String>()
    private val launchPendingIntentCache = ConcurrentHashMap<String, PendingIntent>()
    private val providerSmallIconCache = ConcurrentHashMap<Int, Icon>()

    fun resolve(state: MusicState): NotificationSource {
        val contentIntent = state.sessionActivity ?: resolveFallbackContentIntent(state.packageName)
        val name = resolveAppName(state.packageName)
        return NotificationSource(name, resolveSmallIcon(name, state.packageName), contentIntent)
    }

    fun clear() {
        appNameCache.clear()
        launchPendingIntentCache.clear()
        providerSmallIconCache.clear()
    }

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
}
