package com.example.data

import android.content.Context
import com.example.data.ble.BleConnectionState
import com.example.data.ble.BleDeviceItem
import com.example.data.ble.BmsSnapshot
import com.example.data.ble.JbdBleManager
import com.example.data.ble.MockBmsSimulator
import com.example.data.location.LocationTracker
import com.example.data.location.LocationTrackingState
import com.example.data.location.RoutePoint
import com.example.data.weather.WeatherRepository
import com.example.data.weather.WeatherState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

data class RideTelemetryState(
    val bleConnectionState: BleConnectionState = BleConnectionState.Disconnected,
    val bmsSnapshot: BmsSnapshot = BmsSnapshot(),
    val isDemoMode: Boolean = false,
    val discoveredDevices: List<BleDeviceItem> = emptyList(),
    val bleError: String? = null,
    val speedKmh: Double = 0.0,
    val maxSpeedKmh: Double = 0.0,
    val tripDistanceKm: Double = 0.0,
    val elevationM: Double = 0.0,
    val currentLatitude: Double? = null,
    val currentLongitude: Double? = null,
    val routePoints: List<RoutePoint> = emptyList(),
    val hasLocationPermission: Boolean = false,
    val isLocationTracking: Boolean = false,
    val tripDurationSeconds: Long = 0L,
    val rollingWhPerKm: Double = DEFAULT_WH_PER_KM,
    val estimatedRangeKm: Double = 0.0,
    val weather: WeatherState = WeatherState(),
    val isForegroundServiceActive: Boolean = false
) {
    companion object {
        const val DEFAULT_WH_PER_KM = 22.0
    }
}

/**
 * Central repository / ride telemetry engine shared across UI ViewModel and RideForegroundService.
 */
class RideRepository private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val bleManager = JbdBleManager(appContext)
    val simulator = MockBmsSimulator()
    val locationTracker = LocationTracker(appContext)
    val weatherRepository = WeatherRepository()

    private val _isDemoMode = MutableStateFlow(false)
    private val _tripDurationSeconds = MutableStateFlow(0L)
    private val _rollingWhPerKm = MutableStateFlow(RideTelemetryState.DEFAULT_WH_PER_KM)
    private val _isServiceActive = MutableStateFlow(false)

    // Demo route accumulation state
    private val _demoLocationState = MutableStateFlow(LocationTrackingState())
    private var lastDemoPoint: RoutePoint? = null
    private var timerJob: Job? = null
    private var simObserverJob: Job? = null

    private val bmsSourceFlow = combine(
        _isDemoMode,
        bleManager.connectionState,
        bleManager.snapshot,
        simulator.snapshot
    ) { demo, bleState, bleSnap, simSnap ->
        if (demo) {
            BleConnectionState.Simulated() to simSnap
        } else {
            bleState to bleSnap
        }
    }

    private val locationSourceFlow = combine(
        _isDemoMode,
        locationTracker.state,
        _demoLocationState
    ) { demo, gpsLoc, simLoc ->
        if (demo && !gpsLoc.isTracking) {
            simLoc.copy(hasLocationPermission = gpsLoc.hasLocationPermission)
        } else if (demo && gpsLoc.speedKmh < 1.0) {
            // In demo mode indoors, use simulated speed/path while preserving real permission flag
            simLoc.copy(hasLocationPermission = gpsLoc.hasLocationPermission)
        } else {
            gpsLoc
        }
    }

    val telemetryState: StateFlow<RideTelemetryState> = combine(
        bmsSourceFlow,
        bleManager.discoveredDevices,
        bleManager.lastError,
        locationSourceFlow,
        weatherRepository.weatherState,
        _tripDurationSeconds,
        _rollingWhPerKm,
        _isServiceActive,
        _isDemoMode
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val blePair = values[0] as Pair<BleConnectionState, BmsSnapshot>
        @Suppress("UNCHECKED_CAST")
        val devices = values[1] as List<BleDeviceItem>
        val bleErr = values[2] as String?
        val loc = values[3] as LocationTrackingState
        val weather = values[4] as WeatherState
        val duration = values[5] as Long
        val whPerKm = values[6] as Double
        val serviceActive = values[7] as Boolean
        val demo = values[8] as Boolean

        val basic = blePair.second.basicInfo
        val remainingWh = basic?.remainingWh ?: 0.0
        val rangeKm = if (remainingWh > 0.0 && whPerKm > 0.1) {
            (remainingWh / whPerKm).coerceIn(0.0, 250.0)
        } else {
            0.0
        }

        RideTelemetryState(
            bleConnectionState = blePair.first,
            bmsSnapshot = blePair.second,
            isDemoMode = demo,
            discoveredDevices = devices,
            bleError = bleErr,
            speedKmh = loc.speedKmh,
            maxSpeedKmh = loc.maxSpeedKmh,
            tripDistanceKm = loc.tripDistanceKm,
            elevationM = loc.elevationM,
            currentLatitude = loc.latitude,
            currentLongitude = loc.longitude,
            routePoints = loc.routePoints,
            hasLocationPermission = loc.hasLocationPermission,
            isLocationTracking = loc.isTracking,
            tripDurationSeconds = duration,
            rollingWhPerKm = whPerKm,
            estimatedRangeKm = rangeKm,
            weather = weather,
            isForegroundServiceActive = serviceActive
        )
    }.stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = RideTelemetryState()
    )

    init {
        startSessionObservers()
    }

    private fun startSessionObservers() {
        // Trip duration & rolling Wh/km estimator + periodic weather refresh
        timerJob = scope.launch {
            while (isActive) {
                delay(1000L)
                val state = telemetryState.value
                val riding = _isDemoMode.value ||
                    state.bleConnectionState is BleConnectionState.Connected ||
                    state.isLocationTracking

                if (riding) {
                    _tripDurationSeconds.update { it + 1L }
                }

                // Update rolling Wh/km when discharging at speed >= 4 km/h
                val basic = state.bmsSnapshot.basicInfo
                if (basic != null && basic.currentA < -0.5 && state.speedKmh >= 4.0) {
                    val instantWhPerKm = (abs(basic.powerWatts) / state.speedKmh).coerceIn(8.0, 65.0)
                    _rollingWhPerKm.update { prev -> prev * 0.92 + instantWhPerKm * 0.08 }
                }

                // Refresh Open-Meteo weather when coordinates are available
                val lat = state.currentLatitude
                val lon = state.currentLongitude
                if (lat != null && lon != null) {
                    weatherRepository.refreshIfNeeded(lat, lon)
                }
            }
        }
    }

    fun setDemoMode(enabled: Boolean) {
        if (_isDemoMode.value == enabled) return
        _isDemoMode.value = enabled
        if (enabled) {
            bleManager.disconnect()
            lastDemoPoint = null
            _demoLocationState.value = LocationTrackingState()
            simulator.start()
            simObserverJob?.cancel()
            simObserverJob = scope.launch {
                simulator.kinematics.collect { kin ->
                    val point = RoutePoint(
                        latitude = kin.latitude,
                        longitude = kin.longitude,
                        speedKmh = kin.speedKmh,
                        elevationM = kin.elevationM,
                        timestampMs = System.currentTimeMillis()
                    )
                    val prev = lastDemoPoint
                    val distKm = if (prev != null) {
                        LocationTracker.haversineMeters(
                            prev.latitude,
                            prev.longitude,
                            point.latitude,
                            point.longitude
                        ) / 1000.0
                    } else {
                        0.0
                    }
                    lastDemoPoint = point
                    _demoLocationState.update { current ->
                        current.copy(
                            latitude = kin.latitude,
                            longitude = kin.longitude,
                            speedKmh = kin.speedKmh,
                            maxSpeedKmh = maxOf(current.maxSpeedKmh, kin.speedKmh),
                            tripDistanceKm = current.tripDistanceKm + distKm,
                            elevationM = kin.elevationM,
                            routePoints = (current.routePoints + point).takeLast(900),
                            isTracking = true
                        )
                    }
                }
            }
        } else {
            simObserverJob?.cancel()
            simObserverJob = null
            simulator.stop()
        }
    }

    fun startBleScan() {
        if (_isDemoMode.value) setDemoMode(false)
        bleManager.startScan()
    }

    fun stopBleScan() {
        bleManager.stopScan()
    }

    fun connectBleDevice(address: String) {
        if (_isDemoMode.value) setDemoMode(false)
        bleManager.connect(address)
    }

    fun disconnectBle() {
        if (_isDemoMode.value) {
            setDemoMode(false)
        } else {
            bleManager.disconnect()
        }
    }

    fun setMosfetState(chargeEnabled: Boolean, dischargeEnabled: Boolean) {
        if (_isDemoMode.value) {
            simulator.setMosfetState(chargeEnabled, dischargeEnabled)
        } else {
            bleManager.setMosfetState(chargeEnabled, dischargeEnabled)
        }
    }

    fun onLocationPermissionResult() {
        locationTracker.refreshPermissionState()
        if (locationTracker.hasPermission()) {
            locationTracker.startTracking()
        }
    }

    fun resetTripStats() {
        _tripDurationSeconds.value = 0L
        _rollingWhPerKm.value = RideTelemetryState.DEFAULT_WH_PER_KM
        locationTracker.resetTrip()
        lastDemoPoint = null
        _demoLocationState.update {
            it.copy(tripDistanceKm = 0.0, maxSpeedKmh = 0.0, routePoints = emptyList())
        }
    }

    fun refreshWeatherNow() {
        val state = telemetryState.value
        val lat = state.currentLatitude ?: return
        val lon = state.currentLongitude ?: return
        scope.launch {
            weatherRepository.refreshIfNeeded(lat, lon, force = true)
        }
    }

    fun setServiceActive(active: Boolean) {
        _isServiceActive.value = active
    }

    fun clearBleError() {
        bleManager.clearError()
    }

    companion object {
        @Volatile
        private var INSTANCE: RideRepository? = null

        fun getInstance(context: Context): RideRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: RideRepository(context).also { INSTANCE = it }
            }
        }
    }
}
