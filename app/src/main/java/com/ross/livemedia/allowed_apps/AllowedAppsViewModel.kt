package com.ross.livemedia.allowed_apps

import android.app.Application
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ross.livemedia.data.repository.AppInfo
import com.ross.livemedia.data.repository.AppRepository
import com.ross.livemedia.storage.AppButtonMode
import com.ross.livemedia.storage.StorageHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class AppFilterMode {
    MEDIA_ONLY,
    ALL,
    ENABLED
}

class AllowedAppsViewModel(application: Application) : AndroidViewModel(application) {
    private val appRepository = AppRepository(application, StorageHelper(application))

    private var hasStartedLoad = false
    private val _allApps = MutableStateFlow<List<AppInfo>>(emptyList())
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _filterMode = MutableStateFlow(AppFilterMode.MEDIA_ONLY)
    val filterMode: StateFlow<AppFilterMode> = _filterMode.asStateFlow()

    private val _isLoading = MutableStateFlow(true)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _editingApp = MutableStateFlow<AppInfo?>(null)
    val editingApp: StateFlow<AppInfo?> = _editingApp.asStateFlow()

    val uiState: StateFlow<List<AppInfo>> = combine(
        _allApps,
        _searchQuery,
        _filterMode
    ) { apps, query, filter ->
        val filteredByCategory = when (filter) {
            AppFilterMode.MEDIA_ONLY -> apps.filter { it.isMediaApp }
            AppFilterMode.ALL -> apps
            AppFilterMode.ENABLED -> apps.filter { it.isEnabled }
        }
        if (query.isBlank()) {
            filteredByCategory
        } else {
            filteredByCategory.filter {
                it.name.contains(query, ignoreCase = true) ||
                    it.packageName.contains(query, ignoreCase = true)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    fun refresh() {
        val firstLoad = !hasStartedLoad
        hasStartedLoad = true
        viewModelScope.launch {
            if (firstLoad) {
                _isLoading.value = true
            }
            val apps = withContext(Dispatchers.IO) {
                appRepository.getAllApps()
            }
            if (firstLoad && apps.none { it.isMediaApp }) {
                _filterMode.value = AppFilterMode.ALL
            }
            _allApps.value = apps
            _isLoading.value = false
        }
    }

    suspend fun loadIcon(packageName: String): ImageBitmap? = withContext(Dispatchers.IO) {
        appRepository.loadAppIcon(packageName)
    }

    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
    }

    fun onFilterChanged(mode: AppFilterMode) {
        _filterMode.value = mode
    }

    fun toggleApp(packageName: String, enabled: Boolean) {
        appRepository.setAppEnabled(packageName, enabled)
        _allApps.value = _allApps.value.map {
            if (it.packageName == packageName) it.copy(isEnabled = enabled) else it
        }
    }

    fun setVisibleEnabled(enabled: Boolean) {
        val targets = uiState.value
        if (targets.isEmpty()) return
        appRepository.setAllAppsEnabled(targets.map { it.packageName }, enabled)
        val targetPkgs = targets.mapTo(HashSet()) { it.packageName }
        _allApps.value = _allApps.value.map {
            if (it.packageName in targetPkgs) it.copy(isEnabled = enabled) else it
        }
    }

    fun openButtonModeDialog(app: AppInfo) {
        _editingApp.value = app
    }

    fun dismissButtonModeDialog() {
        _editingApp.value = null
    }

    fun setAppButtonMode(packageName: String, mode: AppButtonMode) {
        appRepository.setAppButtonMode(packageName, mode)
        _allApps.value = _allApps.value.map {
            if (it.packageName == packageName) it.copy(buttonMode = mode) else it
        }
        _editingApp.value = null
    }
}
