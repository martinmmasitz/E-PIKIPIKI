package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BluetoothSearching
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Science
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.RideTelemetryState
import com.example.data.ble.BleConnectionState
import com.example.data.ble.BleDeviceItem
import com.example.ui.components.GlassCockpitCard
import com.example.ui.theme.CockpitAmber
import com.example.ui.theme.CockpitBackground
import com.example.ui.theme.CockpitBorder
import com.example.ui.theme.CockpitCyan
import com.example.ui.theme.CockpitGreen
import com.example.ui.theme.CockpitRed
import com.example.ui.theme.CockpitSurface
import com.example.ui.theme.CockpitSurfaceElevated
import com.example.ui.theme.CockpitTextMuted
import com.example.ui.theme.CockpitTextPrimary
import com.example.ui.theme.CockpitTextSecondary
import com.example.ui.theme.JetBrainsMonoFontFamily

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceScanSheet(
    state: RideTelemetryState,
    onDismiss: () -> Unit,
    onToggleDemoMode: (Boolean) -> Unit,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onConnectDevice: (String) -> Unit,
    onDisconnect: () -> Unit,
    onRequestBlePermissions: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isScanning = state.bleConnectionState is BleConnectionState.Scanning
    val isConnected = state.bleConnectionState is BleConnectionState.Connected

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CockpitSurface,
        contentColor = CockpitTextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.scan_sheet_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = CockpitTextPrimary
                    )
                    Text(
                        text = "Service 0xFF00 • Notify 0xFF01 • Write 0xFF02",
                        style = MaterialTheme.typography.labelSmall,
                        color = CockpitTextSecondary
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("close_scan_sheet_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close scanner",
                        tint = CockpitTextSecondary
                    )
                }
            }

            // Demo Simulator Mode Toggle Card
            GlassCockpitCard(
                borderColor = if (state.isDemoMode) CockpitCyan.copy(alpha = 0.7f) else CockpitBorder,
                backgroundColor = if (state.isDemoMode) {
                    CockpitCyan.copy(alpha = 0.09f)
                } else {
                    CockpitSurfaceElevated
                }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Science,
                            contentDescription = "Demo Simulator Mode",
                            tint = CockpitCyan,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.demo_mode_label),
                                style = MaterialTheme.typography.titleMedium,
                                color = CockpitTextPrimary
                            )
                            Text(
                                text = "Streams chunked 0x03/0x04 JBD frames + ride loop",
                                style = MaterialTheme.typography.bodyMedium,
                                color = CockpitTextSecondary
                            )
                        }
                    }
                    Switch(
                        checked = state.isDemoMode,
                        onCheckedChange = onToggleDemoMode,
                        modifier = Modifier.testTag("demo_mode_switch"),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = CockpitBackground,
                            checkedTrackColor = CockpitCyan
                        )
                    )
                }
            }

            if (state.bleError != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = CockpitRed.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, CockpitRed.copy(alpha = 0.5f))
                ) {
                    Text(
                        text = state.bleError,
                        style = MaterialTheme.typography.bodyMedium,
                        color = CockpitRed,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp)
                    )
                }
            }

            // Scan / Disconnect Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        onRequestBlePermissions()
                        if (isScanning) onStopScan() else onStartScan()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("ble_scan_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isScanning) CockpitAmber else CockpitCyan,
                        contentColor = CockpitBackground
                    )
                ) {
                    if (isScanning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = CockpitBackground,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Stop Scan", fontWeight = FontWeight.Bold)
                    } else {
                        Icon(
                            imageVector = Icons.Filled.BluetoothSearching,
                            contentDescription = "Scan for BMS",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Scan BLE BMS", fontWeight = FontWeight.Bold)
                    }
                }

                if (isConnected) {
                    OutlinedButton(
                        onClick = onDisconnect,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("ble_disconnect_button"),
                        border = BorderStroke(1.dp, CockpitRed)
                    ) {
                        Text("Disconnect", color = CockpitRed)
                    }
                }
            }

            // Discovered BLE Devices List
            if (state.discoveredDevices.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = CockpitSurfaceElevated,
                    border = BorderStroke(1.dp, CockpitBorder)
                ) {
                    Text(
                        text = if (isScanning) {
                            "Searching nearby Bluetooth LE peripherals for JBD Smart BMS…"
                        } else {
                            "Tap 'Scan BLE BMS' to search for nearby Jiabaida / XiaoXiang BMS adapters, or toggle Demo Simulator above."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = CockpitTextMuted,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(state.discoveredDevices, key = { it.address }) { device ->
                        BleDeviceRow(
                            device = device,
                            onClick = { onConnectDevice(device.address) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BleDeviceRow(
    device: BleDeviceItem,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .testTag("ble_device_item"),
        shape = RoundedCornerShape(14.dp),
        color = CockpitSurfaceElevated,
        border = BorderStroke(
            1.dp,
            if (device.hasJbdService) CockpitCyan.copy(alpha = 0.6f) else CockpitBorder
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Memory,
                    contentDescription = "BLE BMS Device",
                    tint = if (device.hasJbdService) CockpitCyan else CockpitTextSecondary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = device.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = CockpitTextPrimary
                        )
                        if (device.hasJbdService) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = CockpitGreen.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = "JBD",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CockpitGreen,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = device.address,
                        style = MaterialTheme.typography.labelSmall,
                        color = CockpitTextSecondary
                    )
                }
            }
            Text(
                text = "${device.rssi} dBm",
                style = MaterialTheme.typography.labelLarge.copy(
                    fontFamily = JetBrainsMonoFontFamily
                ),
                color = CockpitCyan
            )
        }
    }
}
