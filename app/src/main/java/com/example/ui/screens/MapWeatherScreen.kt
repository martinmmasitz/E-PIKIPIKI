package com.example.ui.screens

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.drawable.GradientDrawable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.GpsNotFixed
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.data.RideTelemetryState
import com.example.data.weather.HourlyForecastSlot
import com.example.ui.components.GlassCockpitCard
import com.example.ui.components.weatherConditionIcon
import com.example.ui.theme.CockpitAmber
import com.example.ui.theme.CockpitBackground
import com.example.ui.theme.CockpitBorder
import com.example.ui.theme.CockpitCyan
import com.example.ui.theme.CockpitSurfaceElevated
import com.example.ui.theme.CockpitTextMuted
import com.example.ui.theme.CockpitTextPrimary
import com.example.ui.theme.CockpitTextSecondary
import com.example.ui.theme.JetBrainsMonoFontFamily
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.Polyline
import java.io.File
import java.util.Locale

@Composable
fun MapWeatherScreen(
    state: RideTelemetryState,
    onRefreshWeather: () -> Unit,
    onResetTrip: () -> Unit,
    onRequestLocationPermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val defaultPoint = remember { GeoPoint(37.8060, -122.4200) }
    val currentGeoPoint = remember(state.currentLatitude, state.currentLongitude) {
        if (state.currentLatitude != null && state.currentLongitude != null) {
            GeoPoint(state.currentLatitude, state.currentLongitude)
        } else {
            defaultPoint
        }
    }

    var followScooter by remember { mutableStateOf(true) }

    // Configure osmdroid cleanly with internal cacheDir (no external storage permissions needed)
    remember(context) {
        val osmConfig = Configuration.getInstance()
        osmConfig.userAgentValue = context.packageName
        val basePath = File(context.cacheDir, "osmdroid").apply { mkdirs() }
        osmConfig.osmdroidBasePath = basePath
        val tileCache = File(basePath, "tile").apply { mkdirs() }
        osmConfig.osmdroidTileCache = tileCache
        true
    }

    val darkTileFilter = remember {
        // Invert luminance + cool slate tint for dark cockpit night map appearance
        val invertMatrix = ColorMatrix(
            floatArrayOf(
                -0.88f, 0f, 0f, 0f, 235f,
                0f, -0.84f, 0f, 0f, 238f,
                0f, 0f, -0.78f, 0f, 245f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        ColorMatrixColorFilter(invertMatrix)
    }

    val scooterDotDrawable = remember(context) {
        val sizePx = (18 * context.resources.displayMetrics.density).toInt()
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(CockpitCyan.toArgb())
            setStroke((3 * context.resources.displayMetrics.density).toInt(), CockpitTextPrimary.toArgb())
            setSize(sizePx, sizePx)
        }
    }

    val mapView = remember {
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            isTilesScaledToDpi = true
            overlayManager.tilesOverlay.apply {
                setColorFilter(darkTileFilter)
                loadingBackgroundColor = CockpitBackground.toArgb()
                loadingLineColor = CockpitBorder.toArgb()
            }
            controller.setZoom(15.0)
            controller.setCenter(currentGeoPoint)
        }
    }

    val rangeCircleOverlay = remember {
        Polygon().apply {
            fillPaint.color = CockpitCyan.copy(alpha = 0.11f).toArgb()
            outlinePaint.color = CockpitCyan.copy(alpha = 0.70f).toArgb()
            outlinePaint.strokeWidth = 4f
        }
    }

    val routePolylineOverlay = remember {
        Polyline().apply {
            outlinePaint.color = CockpitCyan.toArgb()
            outlinePaint.strokeWidth = 10f
            outlinePaint.strokeCap = android.graphics.Paint.Cap.ROUND
        }
    }

    val scooterMarker = remember(mapView) {
        Marker(mapView).apply {
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            icon = scooterDotDrawable
            title = "E-pikipiki"
        }
    }

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onDetach()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(CockpitBackground)
    ) {
        // Free, keyless OpenStreetMap view via osmdroid
        AndroidView(
            factory = {
                mapView.apply {
                    overlays.clear()
                    overlays.add(rangeCircleOverlay)
                    overlays.add(routePolylineOverlay)
                    overlays.add(scooterMarker)
                }
            },
            update = { view ->
                // 1. Update translucent remaining-range circle
                val rangeRadiusMeters = (state.estimatedRangeKm * 1000.0).coerceAtLeast(0.0)
                if (rangeRadiusMeters > 50.0) {
                    rangeCircleOverlay.points = Polygon.pointsAsCircle(currentGeoPoint, rangeRadiusMeters)
                    rangeCircleOverlay.isVisible = true
                } else {
                    rangeCircleOverlay.isVisible = false
                }

                // 2. Update breadcrumb polyline
                val geoPoints = state.routePoints.map { GeoPoint(it.latitude, it.longitude) }
                routePolylineOverlay.setPoints(geoPoints)

                // 3. Update scooter marker
                scooterMarker.position = currentGeoPoint
                scooterMarker.snippet = String.format(
                    Locale.US,
                    "%.1f km/h • Range %.1f km",
                    state.speedKmh,
                    state.estimatedRangeKm
                )

                // 4. Center camera when follow mode is active
                if (followScooter) {
                    view.controller.animateTo(currentGeoPoint)
                }

                view.invalidate()
            },
            modifier = Modifier
                .fillMaxSize()
                .testTag("osm_map_view")
        )

        // Top Overlay Controls & Ride Summary
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassCockpitCard {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "SPEED",
                                style = MaterialTheme.typography.labelSmall,
                                color = CockpitTextSecondary
                            )
                            Text(
                                text = String.format(Locale.US, "%.1f km/h", state.speedKmh),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = JetBrainsMonoFontFamily
                                ),
                                color = CockpitCyan
                            )
                        }
                        Column {
                            Text(
                                text = "TRIP",
                                style = MaterialTheme.typography.labelSmall,
                                color = CockpitTextSecondary
                            )
                            Text(
                                text = String.format(Locale.US, "%.2f km", state.tripDistanceKm),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = JetBrainsMonoFontFamily
                                ),
                                color = CockpitTextPrimary
                            )
                        }
                        Column {
                            Text(
                                text = "RANGE RING",
                                style = MaterialTheme.typography.labelSmall,
                                color = CockpitTextSecondary
                            )
                            Text(
                                text = String.format(Locale.US, "%.1f km", state.estimatedRangeKm),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = JetBrainsMonoFontFamily
                                ),
                                color = CockpitAmber
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        onClick = { followScooter = !followScooter },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("follow_gps_button"),
                        shape = RoundedCornerShape(14.dp),
                        color = CockpitSurfaceElevated,
                        border = BorderStroke(
                            1.dp,
                            if (followScooter) CockpitCyan else CockpitBorder
                        )
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (followScooter) {
                                    Icons.Filled.GpsFixed
                                } else {
                                    Icons.Filled.GpsNotFixed
                                },
                                contentDescription = "Toggle Camera Follow",
                                tint = if (followScooter) CockpitCyan else CockpitTextSecondary
                            )
                        }
                    }

                    Surface(
                        onClick = onResetTrip,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("reset_trip_button"),
                        shape = RoundedCornerShape(14.dp),
                        color = CockpitSurfaceElevated,
                        border = BorderStroke(1.dp, CockpitBorder)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.RestartAlt,
                                contentDescription = "Reset Trip Route",
                                tint = CockpitTextPrimary
                            )
                        }
                    }
                }
            }

            if (!state.hasLocationPermission && !state.isDemoMode) {
                Surface(
                    onClick = onRequestLocationPermission,
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = CockpitCyan.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, CockpitCyan)
                ) {
                    Text(
                        text = "Grant Location Permission for Live GPS Tracking",
                        style = MaterialTheme.typography.labelMedium,
                        color = CockpitCyan,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                    )
                }
            }
        }

        // Bottom Glass Weather Card (Current + Next 3 Hours) + OSM Attribution
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.End
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = CockpitBackground.copy(alpha = 0.78f)
            ) {
                Text(
                    text = "© OpenStreetMap contributors",
                    style = MaterialTheme.typography.labelSmall,
                    color = CockpitTextSecondary,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }

            GlassCockpitCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("weather_forecast_card"),
                borderColor = CockpitBorder
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = weatherConditionIcon(state.weather.condition),
                                contentDescription = state.weather.condition.label,
                                tint = CockpitAmber,
                                modifier = Modifier.size(28.dp)
                            )
                            Column {
                                Text(
                                    text = state.weather.temperatureC?.let {
                                        String.format(
                                            Locale.US,
                                            "%.1f °C • %s",
                                            it,
                                            state.weather.condition.label
                                        )
                                    } ?: stringResource(R.string.weather_forecast_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = CockpitTextPrimary
                                )
                                val wind = state.weather.windSpeedKmh?.let {
                                    String.format(Locale.US, "Wind %.0f km/h", it)
                                } ?: "Wind --"
                                val rain = state.weather.rainProbabilityPercent?.let {
                                    "Rain $it%"
                                } ?: "Rain --%"
                                Text(
                                    text = "$wind  •  $rain",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CockpitTextSecondary
                                )
                            }
                        }

                        if (state.weather.isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = CockpitCyan,
                                strokeWidth = 2.dp
                            )
                        } else {
                            IconButton(
                                onClick = onRefreshWeather,
                                modifier = Modifier.testTag("refresh_weather_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = "Refresh Weather",
                                    tint = CockpitCyan
                                )
                            }
                        }
                    }

                    if (state.weather.next3Hours.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            state.weather.next3Hours.forEach { slot ->
                                ForecastSlotPill(
                                    slot = slot,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    } else {
                        Text(
                            text = state.weather.errorMessage
                                ?: "Open-Meteo 3-hour forecast loads automatically once GPS coordinates arrive.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = CockpitTextMuted
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ForecastSlotPill(
    slot: HourlyForecastSlot,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = CockpitSurfaceElevated,
        border = BorderStroke(1.dp, CockpitBorder)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = slot.hourLabel,
                style = MaterialTheme.typography.labelSmall,
                color = CockpitTextSecondary
            )
            Icon(
                imageVector = weatherConditionIcon(slot.condition),
                contentDescription = slot.condition.label,
                tint = CockpitAmber,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = String.format(Locale.US, "%.0f°C", slot.temperatureC),
                style = MaterialTheme.typography.labelLarge.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = CockpitTextPrimary
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.WaterDrop,
                        contentDescription = "Rain Probability",
                        tint = CockpitCyan,
                        modifier = Modifier.size(11.dp)
                    )
                    Text(
                        text = "${slot.rainProbabilityPercent}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = CockpitCyan
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Air,
                        contentDescription = "Wind Speed",
                        tint = CockpitTextSecondary,
                        modifier = Modifier.size(11.dp)
                    )
                    Text(
                        text = String.format(Locale.US, "%.0f", slot.windSpeedKmh),
                        style = MaterialTheme.typography.labelSmall,
                        color = CockpitTextSecondary
                    )
                }
            }
        }
    }
}
