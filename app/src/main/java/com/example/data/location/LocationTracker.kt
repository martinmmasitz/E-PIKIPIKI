package com.example.data.location

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.os.Looper
import androidx.core.content.ContextCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class RoutePoint(
    val latitude: Double,
    val longitude: Double,
    val speedKmh: Double,
    val elevationM: Double,
    val timestampMs: Long
)

data class LocationTrackingState(
    val latitude: Double? = null,
    val longitude: Double? = null,
    val speedKmh: Double = 0.0,
    val maxSpeedKmh: Double = 0.0,
    val tripDistanceKm: Double = 0.0,
    val elevationM: Double = 0.0,
    val routePoints: List<RoutePoint> = emptyList(),
    val isTracking: Boolean = false,
    val hasLocationPermission: Boolean = false
)

class LocationTracker(private val context: Context) {

    private val fusedClient: FusedLocationProviderClient =
        LocationServices.getFusedLocationProviderClient(context)

    private val _state = MutableStateFlow(
        LocationTrackingState(hasLocationPermission = hasPermission())
    )
    val state: StateFlow<LocationTrackingState> = _state.asStateFlow()

    private var lastFix: Location? = null
    private var trackingActive = false

    fun hasPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun refreshPermissionState() {
        _state.update { it.copy(hasLocationPermission = hasPermission()) }
    }

    @SuppressLint("MissingPermission")
    fun startTracking() {
        val granted = hasPermission()
        _state.update { it.copy(hasLocationPermission = granted) }
        if (!granted || trackingActive) return

        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1000L)
            .setMinUpdateIntervalMillis(500L)
            .setMinUpdateDistanceMeters(1.0f)
            .build()

        try {
            fusedClient.lastLocation.addOnSuccessListener { loc ->
                if (loc != null && _state.value.latitude == null) {
                    handleNewLocation(loc, initialSeed = true)
                }
            }
            fusedClient.requestLocationUpdates(request, locationCallback, Looper.getMainLooper())
            trackingActive = true
            _state.update { it.copy(isTracking = true) }
        } catch (_: SecurityException) {
            trackingActive = false
            _state.update { it.copy(isTracking = false, hasLocationPermission = false) }
        }
    }

    fun stopTracking() {
        if (!trackingActive) return
        try {
            fusedClient.removeLocationUpdates(locationCallback)
        } catch (_: Exception) {
        } finally {
            trackingActive = false
            _state.update { it.copy(isTracking = false) }
        }
    }

    fun resetTrip() {
        lastFix = null
        _state.update {
            it.copy(
                tripDistanceKm = 0.0,
                maxSpeedKmh = 0.0,
                routePoints = emptyList()
            )
        }
    }

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val location = result.lastLocation ?: return
            handleNewLocation(location, initialSeed = false)
        }
    }

    private fun handleNewLocation(location: Location, initialSeed: Boolean) {
        val prev = lastFix
        var addedDistanceKm = 0.0
        var computedSpeedKmh = if (location.hasSpeed()) {
            (location.speed * 3.6).coerceAtLeast(0.0)
        } else {
            0.0
        }

        if (prev != null && !initialSeed) {
            val distMeters = haversineMeters(
                prev.latitude,
                prev.longitude,
                location.latitude,
                location.longitude
            )
            val dtSec = ((location.time - prev.time) / 1000.0).coerceAtLeast(0.1)
            if (!location.hasSpeed() && distMeters > 1.5) {
                computedSpeedKmh = (distMeters / dtSec) * 3.6
            }
            if (distMeters >= 2.0 && distMeters <= 250.0) {
                addedDistanceKm = distMeters / 1000.0
            }
        }

        // Suppress low-speed GPS drift (< 1.2 km/h)
        if (computedSpeedKmh < 1.2) {
            computedSpeedKmh = 0.0
        }

        lastFix = location
        val elevation = if (location.hasAltitude()) location.altitude else _state.value.elevationM
        val point = RoutePoint(
            latitude = location.latitude,
            longitude = location.longitude,
            speedKmh = computedSpeedKmh,
            elevationM = elevation,
            timestampMs = System.currentTimeMillis()
        )

        _state.update { current ->
            val updatedRoute = if (
                current.routePoints.isEmpty() ||
                haversineMeters(
                    current.routePoints.last().latitude,
                    current.routePoints.last().longitude,
                    point.latitude,
                    point.longitude
                ) >= 3.0
            ) {
                (current.routePoints + point).takeLast(1500)
            } else {
                current.routePoints
            }

            current.copy(
                latitude = location.latitude,
                longitude = location.longitude,
                speedKmh = computedSpeedKmh,
                maxSpeedKmh = maxOf(current.maxSpeedKmh, computedSpeedKmh),
                tripDistanceKm = current.tripDistanceKm + addedDistanceKm,
                elevationM = elevation,
                routePoints = updatedRoute,
                hasLocationPermission = true
            )
        }
    }

    companion object {
        fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val r = 6_371_000.0
            val dLat = Math.toRadians(lat2 - lat1)
            val dLon = Math.toRadians(lon2 - lon1)
            val a = sin(dLat / 2) * sin(dLat / 2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(dLon / 2) * sin(dLon / 2)
            val c = 2 * atan2(sqrt(a), sqrt(1 - a))
            return r * c
        }
    }
}
