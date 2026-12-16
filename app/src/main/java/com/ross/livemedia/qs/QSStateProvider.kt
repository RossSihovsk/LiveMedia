package com.ross.livemedia.qs

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object QSStateProvider {
    private val _isQsOpen = MutableStateFlow(false)
    val isQsOpen: StateFlow<Boolean> = _isQsOpen.asStateFlow()

    private val _isHeadsUpOpen = MutableStateFlow(false)
    val isHeadsUpOpen: StateFlow<Boolean> = _isHeadsUpOpen.asStateFlow()

    private val _isMonitoringNeeded = MutableStateFlow(false)
    val isMonitoringNeeded: StateFlow<Boolean> = _isMonitoringNeeded.asStateFlow()

    fun updateQsState(isOpen: Boolean) {
        if (_isQsOpen.value != isOpen) {
            _isQsOpen.value = isOpen
        }
    }

    fun updateHeadsUpState(isOpen: Boolean) {
        if (_isHeadsUpOpen.value != isOpen) {
            _isHeadsUpOpen.value = isOpen
        }
    }

    fun setMonitoringNeeded(needed: Boolean) {
        if (_isMonitoringNeeded.value != needed) {
            _isMonitoringNeeded.value = needed
        }
    }
}
