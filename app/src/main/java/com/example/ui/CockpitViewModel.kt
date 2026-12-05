package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.RideRepository
import com.example.data.RideTelemetryState
import com.example.service.RideForegroundService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class MosfetTarget {
    CHARGE,
    DISCHARGE
}

data class MosfetConfirmDialogState(
    val target: MosfetTarget,
    val newEnabledState: Boolean
)

class CockpitViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = RideRepository.getInstance(application)

    val telemetryState: StateFlow<RideTelemetryState> = repository.telemetryState

    private val _isScanSheetVisible = MutableStateFlow(false)
    val isScanSheetVisible: StateFlow<Boolean> = _isScanSheetVisible.asStateFlow()

    private val _mosfetDialogState = MutableStateFlow<MosfetConfirmDialogState?>(null)
    val mosfetDialogState: StateFlow<MosfetConfirmDialogState?> = _mosfetDialogState.asStateFlow()

    init {
        if (repository.locationTracker.hasPermission()) {
            repository.locationTracker.startTracking()
        }
    }

    fun openScanSheet() {
        _isScanSheetVisible.value = true
    }

    fun closeScanSheet() {
        _isScanSheetVisible.value = false
        repository.stopBleScan()
    }

    fun toggleDemoMode(enabled: Boolean) {
        repository.setDemoMode(enabled)
        if (enabled && repository.locationTracker.hasPermission() && !telemetryState.value.isForegroundServiceActive) {
            RideForegroundService.start(getApplication())
        }
    }

    fun startBleScan() {
        repository.startBleScan()
    }

    fun stopBleScan() {
        repository.stopBleScan()
    }

    fun connectBleDevice(address: String) {
        repository.connectBleDevice(address)
        _isScanSheetVisible.value = false
        RideForegroundService.start(getApplication())
    }

    fun disconnectBle() {
        repository.disconnectBle()
    }

    fun requestMosfetToggle(target: MosfetTarget) {
        val basic = telemetryState.value.bmsSnapshot.basicInfo ?: return
        val desired = when (target) {
            MosfetTarget.CHARGE -> !basic.chargeMosEnabled
            MosfetTarget.DISCHARGE -> !basic.dischargeMosEnabled
        }
        _mosfetDialogState.value = MosfetConfirmDialogState(
            target = target,
            newEnabledState = desired
        )
    }

    fun confirmMosfetToggle() {
        val dialog = _mosfetDialogState.value ?: return
        val basic = telemetryState.value.bmsSnapshot.basicInfo ?: return
        val nextCharge = if (dialog.target == MosfetTarget.CHARGE) {
            dialog.newEnabledState
        } else {
            basic.chargeMosEnabled
        }
        val nextDischarge = if (dialog.target == MosfetTarget.DISCHARGE) {
            dialog.newEnabledState
        } else {
            basic.dischargeMosEnabled
        }
        repository.setMosfetState(chargeEnabled = nextCharge, dischargeEnabled = nextDischarge)
        _mosfetDialogState.value = null
    }

    fun dismissMosfetDialog() {
        _mosfetDialogState.value = null
    }

    fun onPermissionsUpdated() {
        repository.onLocationPermissionResult()
        if (repository.locationTracker.hasPermission()) {
            RideForegroundService.start(getApplication())
        }
    }

    fun toggleBackgroundService() {
        val ctx = getApplication<Application>()
        if (telemetryState.value.isForegroundServiceActive) {
            RideForegroundService.stop(ctx)
        } else {
            RideForegroundService.start(ctx)
        }
    }

    fun resetTripStats() {
        repository.resetTripStats()
    }

    fun refreshWeather() {
        viewModelScope.launch {
            repository.refreshWeatherNow()
        }
    }

    fun clearBleError() {
        repository.clearBleError()
    }

    override fun onCleared() {
        super.onCleared()
        repository.stopBleScan()
    }
}
