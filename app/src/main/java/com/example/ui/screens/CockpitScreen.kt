package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.RideTelemetryState
import com.example.data.ble.BleConnectionState
import com.example.ui.components.BreadcrumbMiniMapCanvas
import com.example.ui.components.ConnectionDot
import com.example.ui.components.GlassCockpitCard
import com.example.ui.components.RadialSpeedometerHero
import com.example.ui.components.weatherConditionIcon
import com.example.ui.theme.CockpitAmber
import com.example.ui.theme.CockpitBackground
import com.example.ui.theme.CockpitBorder
import com.example.ui.theme.CockpitCyan
import com.example.ui.theme.CockpitGreen
import com.example.ui.theme.CockpitRed
import com.example.ui.theme.CockpitSurfaceElevated
import com.example.ui.theme.CockpitTextMuted
import com.example.ui.theme.CockpitTextPrimary
import com.example.ui.theme.CockpitTextSecondary
import com.example.ui.theme.JetBrainsMonoFontFamily
import java.util.Locale

@Composable
fun CockpitScreen(
    state: RideTelemetryState,
    onOpenScanSheet: () -> Unit,
    onEnableDemoMode: () -> Unit,
    onOpenMapWeather: () -> Unit,
    onRefreshWeather: () -> Unit,
    onToggleBackgroundService: () -> Unit,
    modifier: Modifier = Modifier
) {
    val basic = state.bmsSnapshot.basicInfo
    val isLiveOrSim = state.bleConnectionState is BleConnectionState.Connected ||
        state.bleConnectionState is BleConnectionState.Simulated

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        CockpitBackground,
                        Color(0xFF0E151E),
                        CockpitBackground
                    )
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 1. Top Status Bar: BLE Connection Badge, Compact Weather Pill, Trip Duration
                TopCockpitStatusBar(
                    state = state,
                    onBleBadgeClick = onOpenScanSheet,
                    onWeatherClick = onRefreshWeather,
                    onDurationClick = onToggleBackgroundService
                )

                // Quick action banner when neither BLE nor Demo Mode is active
                if (state.bleConnectionState is BleConnectionState.Disconnected ||
                    state.bleConnectionState is BleConnectionState.Error
                ) {
                    GlassCockpitCard(
                        borderColor = CockpitCyan.copy(alpha = 0.35f)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "No Smart BMS Connected",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = CockpitTextPrimary
                                )
                                Text(
                                    text = "Pair a JBD BMS or run Demo Simulator for live telemetry.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = CockpitTextSecondary
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = onOpenScanSheet,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("quick_scan_button"),
                                    border = BorderStroke(1.dp, CockpitBorder)
                                ) {
                                    Text("Scan", color = CockpitTextPrimary)
                                }
                                Button(
                                    onClick = onEnableDemoMode,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("quick_demo_button"),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = CockpitCyan,
                                        contentColor = CockpitBackground
                                    ),
                                    contentPadding = PaddingValues(horizontal = 14.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.PlayArrow,
                                        contentDescription = "Start Demo Simulator",
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Demo", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                // 2. Center Hero: Extra-Large GPS Speedometer + SOC% Radial Arc + Real-Time Wattage
                GlassCockpitCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = if (isLiveOrSim) CockpitCyan.copy(alpha = 0.28f) else CockpitBorder
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        RadialSpeedometerHero(
                            speedKmh = state.speedKmh,
                            socPercent = basic?.socPercent,
                            powerWatts = basic?.powerWatts,
                            isConnectedOrSimulated = isLiveOrSim,
                            modifier = Modifier.size(258.dp)
                        )
                    }
                }

                // 3. 2x2 Telemetry Grid: Pack Voltage, Current, Max Temp, Estimated Range
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TelemetryTile(
                            label = stringResource(R.string.label_pack_voltage),
                            value = basic?.let { String.format(Locale.US, "%.2f V", it.totalVoltageV) } ?: "-- V",
                            subtitle = basic?.let {
                                String.format(Locale.US, "%.1f / %.1f Ah", it.remainingCapacityAh, it.nominalCapacityAh)
                            } ?: "Waiting for 0x03",
                            icon = Icons.Filled.BatteryChargingFull,
                            accentColor = CockpitCyan,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("tile_pack_voltage")
                        )

                        val currentColor = when {
                            basic == null -> CockpitTextMuted
                            basic.currentA > 0.2 -> CockpitGreen
                            basic.currentA < -22.0 -> CockpitRed
                            basic.currentA < -12.0 -> CockpitAmber
                            else -> CockpitCyan
                        }
                        TelemetryTile(
                            label = stringResource(R.string.label_current),
                            value = basic?.let {
                                val prefix = if (it.currentA > 0.05) "+" else ""
                                String.format(Locale.US, "%s%.1f A", prefix, it.currentA)
                            } ?: "-- A",
                            subtitle = when {
                                basic == null -> "Idle"
                                basic.currentA > 0.2 -> "Charging / Regen"
                                basic.currentA < -0.2 -> "Discharging"
                                else -> "Standby"
                            },
                            icon = Icons.Filled.BluetoothConnected,
                            accentColor = currentColor,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("tile_current")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val maxTemp = basic?.maxTempC
                        val tempColor = when {
                            maxTemp == null -> CockpitTextMuted
                            maxTemp >= 50.0 -> CockpitRed
                            maxTemp >= 40.0 -> CockpitAmber
                            else -> CockpitCyan
                        }
                        TelemetryTile(
                            label = stringResource(R.string.label_max_temp),
                            value = maxTemp?.let { String.format(Locale.US, "%.1f °C", it) } ?: "-- °C",
                            subtitle = basic?.let {
                                String.format(Locale.US, "Min %.1f °C (%d NTC)", it.minTempC, it.ntcCount)
                            } ?: "No thermistor data",
                            icon = Icons.Filled.Thermostat,
                            accentColor = tempColor,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("tile_max_temp")
                        )

                        TelemetryTile(
                            label = stringResource(R.string.label_est_range),
                            value = if (basic != null) {
                                String.format(Locale.US, "%.1f km", state.estimatedRangeKm)
                            } else {
                                "-- km"
                            },
                            subtitle = String.format(
                                Locale.US,
                                "%.1f Wh/km • %.0f Wh left",
                                state.rollingWhPerKm,
                                basic?.remainingWh ?: 0.0
                            ),
                            icon = Icons.Filled.Explore,
                            accentColor = CockpitCyan,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("tile_est_range")
                        )
                    }
                }

                // 4. Interactive Mini-Map Card with Breadcrumb Trail
                GlassCockpitCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mini_map_card"),
                    onClick = onOpenMapWeather
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.Route,
                                    contentDescription = "Route preview",
                                    tint = CockpitCyan,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.label_route_preview),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = CockpitTextPrimary
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = stringResource(R.string.action_open_map),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = CockpitCyan
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = "Open full map",
                                    tint = CockpitCyan,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        BreadcrumbMiniMapCanvas(
                            routePoints = state.routePoints,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(132.dp)
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            val coordText = if (state.currentLatitude != null && state.currentLongitude != null) {
                                String.format(
                                    Locale.US,
                                    "%.4f, %.4f",
                                    state.currentLatitude,
                                    state.currentLongitude
                                )
                            } else {
                                "Waiting for GPS fix"
                            }
                            Text(
                                text = coordText,
                                style = MaterialTheme.typography.labelSmall,
                                color = CockpitTextSecondary
                            )
                            Text(
                                text = String.format(
                                    Locale.US,
                                    "%.2f km • %.0f m elev",
                                    state.tripDistanceKm,
                                    state.elevationM
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = CockpitCyan
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TopCockpitStatusBar(
    state: RideTelemetryState,
    onBleBadgeClick: () -> Unit,
    onWeatherClick: () -> Unit,
    onDurationClick: () -> Unit
) {
    val (dotColor, bleLabel) = when (val conn = state.bleConnectionState) {
        is BleConnectionState.Connected -> CockpitGreen to conn.deviceName
        is BleConnectionState.Simulated -> CockpitCyan to stringResource(R.string.ble_simulated)
        is BleConnectionState.Scanning -> CockpitAmber to stringResource(R.string.ble_scanning)
        is BleConnectionState.Connecting -> CockpitAmber to stringResource(R.string.ble_connecting)
        is BleConnectionState.Error -> CockpitRed to "BLE Error"
        is BleConnectionState.Disconnected -> CockpitTextMuted to "Connect BMS"
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // BLE Connection Badge
        Surface(
            onClick = onBleBadgeClick,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("ble_connection_badge"),
            shape = RoundedCornerShape(14.dp),
            color = CockpitSurfaceElevated,
            border = BorderStroke(1.dp, dotColor.copy(alpha = 0.45f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ConnectionDot(color = dotColor)
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Filled.Bluetooth,
                    contentDescription = "BLE Connection",
                    tint = dotColor,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = bleLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = CockpitTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Compact Weather Pill (Icon, °C, wind km/h, rain %)
        Surface(
            onClick = onWeatherClick,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("weather_pill"),
            shape = RoundedCornerShape(14.dp),
            color = CockpitSurfaceElevated,
            border = BorderStroke(1.dp, CockpitBorder)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = weatherConditionIcon(state.weather.condition),
                    contentDescription = state.weather.condition.label,
                    tint = CockpitAmber,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = state.weather.temperatureC?.let {
                        String.format(Locale.US, "%.0f°C", it)
                    } ?: "--°",
                    style = MaterialTheme.typography.labelLarge,
                    color = CockpitTextPrimary
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Air,
                        contentDescription = "Wind speed",
                        tint = CockpitTextSecondary,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                    Text(
                        text = state.weather.windSpeedKmh?.let {
                            String.format(Locale.US, "%.0f", it)
                        } ?: "--",
                        style = MaterialTheme.typography.labelSmall,
                        color = CockpitTextSecondary
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.WaterDrop,
                        contentDescription = "Rain probability",
                        tint = CockpitCyan,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(1.dp))
                    Text(
                        text = state.weather.rainProbabilityPercent?.let { "$it%" } ?: "--%",
                        style = MaterialTheme.typography.labelSmall,
                        color = CockpitCyan
                    )
                }
            }
        }

        // Trip Duration Pill
        Surface(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .minimumInteractiveComponentSize()
                .clickable(onClick = onDurationClick)
                .testTag("trip_duration_pill"),
            shape = RoundedCornerShape(14.dp),
            color = CockpitSurfaceElevated,
            border = BorderStroke(
                1.dp,
                if (state.isForegroundServiceActive) CockpitCyan.copy(alpha = 0.6f) else CockpitBorder
            )
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.Timer,
                    contentDescription = "Trip Duration",
                    tint = if (state.isForegroundServiceActive) CockpitCyan else CockpitTextSecondary,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = formatDuration(state.tripDurationSeconds),
                    style = MaterialTheme.typography.labelLarge,
                    color = CockpitTextPrimary
                )
            }
        }
    }
}

@Composable
private fun TelemetryTile(
    label: String,
    value: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    GlassCockpitCard(
        modifier = modifier,
        borderColor = CockpitBorder
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = accentColor,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = CockpitTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontFamily = JetBrainsMonoFontFamily
                ),
                color = accentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = CockpitTextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

fun formatDuration(totalSeconds: Long): String {
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}
