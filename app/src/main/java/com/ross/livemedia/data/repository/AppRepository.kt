package com.ross.livemedia.data.repository

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import com.ross.livemedia.media.MusicProvider
import com.ross.livemedia.storage.AppButtonMode
import com.ross.livemedia.storage.StorageHelper

data class AppInfo(
    val name: String,
    val packageName: String,
    val isEnabled: Boolean,
    val isMediaApp: Boolean,
    val buttonMode: AppButtonMode = AppButtonMode.DEFAULT,
)

class AppRepository(
    private val context: Context,
    private val storageHelper: StorageHelper
) {
    private val packageManager = context.packageManager

    // Bounded LRU cache keeps icon memory under ~1 MB even on devices with 300+ installed apps
    private val iconCache = LruCache<String, ImageBitmap>(MAX_CACHED_ICONS)

    fun getAllApps(): List<AppInfo> {
        val launcherIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val knownMediaPackages = MusicProvider.entries
            .map { it.packageName }
            .toSet()

        // Detect apps declaring a MediaBrowserService
        val mediaBrowserPkgs = runCatching {
            packageManager.queryIntentServices(
                Intent("android.media.browse.MediaBrowserService"),
                0
            ).mapNotNull { it.serviceInfo?.packageName }.toSet()
        }.getOrDefault(emptySet())

        val resolvedInfoList = packageManager.queryIntentActivities(launcherIntent, 0)
        val seenPackages = HashSet<String>(resolvedInfoList.size)
        val disabled = storageHelper.disabledPackages
        val buttonOverrides = storageHelper.appButtonOverrides

        return resolvedInfoList
            .mapNotNull { resolveInfo ->
                val packageName = resolveInfo.activityInfo?.packageName ?: return@mapNotNull null
                if (packageName == context.packageName || !seenPackages.add(packageName)) {
                    return@mapNotNull null
                }
                try {
                    val appName = resolveInfo.loadLabel(packageManager).toString()
                    val appCategory = resolveInfo.activityInfo?.applicationInfo?.category
                    val isMedia = packageName in knownMediaPackages ||
                        packageName in mediaBrowserPkgs ||
                        appCategory == ApplicationInfo.CATEGORY_AUDIO ||
                        appCategory == ApplicationInfo.CATEGORY_VIDEO

                    AppInfo(
                        name = appName,
                        packageName = packageName,
                        isEnabled = !disabled.contains(packageName),
                        isMediaApp = isMedia,
                        buttonMode = buttonOverrides[packageName] ?: AppButtonMode.DEFAULT,
                    )
                } catch (_: Exception) {
                    null
                }
            }
            .sortedWith(
                compareByDescending<AppInfo> { it.isMediaApp }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            )
    }

    fun loadAppIcon(packageName: String): ImageBitmap? {
        iconCache.get(packageName)?.let { return it }
        val loaded = runCatching {
            packageManager.getApplicationIcon(packageName)
                .toBitmap(width = ICON_SIZE_PX, height = ICON_SIZE_PX)
                .asImageBitmap()
        }.getOrNull() ?: return null
        iconCache.put(packageName, loaded)
        return loaded
    }

    fun setAppEnabled(packageName: String, enabled: Boolean) {
        storageHelper.setAppEnabled(packageName, enabled)
    }

    fun setAllAppsEnabled(packageNames: List<String>, enabled: Boolean) {
        storageHelper.setAllAppsEnabled(packageNames, enabled)
    }

    fun setAppButtonMode(packageName: String, mode: AppButtonMode) {
        storageHelper.setAppButtonMode(packageName, mode)
    }

    companion object {
        private const val MAX_CACHED_ICONS = 48
        private const val ICON_SIZE_PX = 72
    }
}
