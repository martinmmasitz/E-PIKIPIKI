package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.RideTelemetryState
import com.example.data.ble.BmsBasicInfo
import com.example.data.ble.BmsCellVoltages
import com.example.ui.MosfetConfirmDialogState
import com.example.ui.MosfetTarget
import com.example.ui.components.GlassCockpitCard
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BatteryDetailScreen(
    state: RideTelemetryState,
    mosfetDialogState: MosfetConfirmDialogState?,
    onRequestMosfetToggle: (MosfetTarget) -> Unit,
    onConfirmMosfetToggle: () -> Unit,
    onDismissMosfetDialog: () -> Unit,
    onOpenScanSheet: () -> Unit,
    modifier: Modifier = Modifier
) {
    val basic = state.bmsSnapshot.basicInfo
    val cells = state.bmsSnapshot.cellVoltages

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(CockpitBackground)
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
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Battery & Cells",
                    style = MaterialTheme.typography.headlineMedium,
                    color = CockpitTextPrimary
                )

                if (basic == null) {
                    GlassCockpitCard(
                        borderColor = CockpitBorder,
                        onClick = onOpenScanSheet
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.BatteryAlert,
                                contentDescription = "No BMS Connected",
                                tint = CockpitAmber,
                                modifier = Modifier.size(36.dp)
                            )
                            Text(
                                text = "Waiting for JBD BMS Frames (0x03 / 0x04)",
                                style = MaterialTheme.typography.titleMedium,
                                color = CockpitTextPrimary
                            )
                            Text(
                                text = "Tap here to connect a JBD Smart BMS over BLE or enable Demo Simulator Mode.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = CockpitTextSecondary
                            )
                        }
                    }
                    return@Column
                }

                // 1. Protection Flags Banner
                ProtectionFlagsBanner(basic = basic)

                // 2. Charge / Discharge MOS Control Chips
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MosfetControlChip(
                        label = stringResource(R.string.label_charge_mos),
                        enabled = basic.chargeMosEnabled,
                        onClick = { onRequestMosfetToggle(MosfetTarget.CHARGE) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("charge_mos_chip")
                    )
                    MosfetControlChip(
                        label = stringResource(R.string.label_discharge_mos),
                        enabled = basic.dischargeMosEnabled,
                        onClick = { onRequestMosfetToggle(MosfetTarget.DISCHARGE) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("discharge_mos_chip")
                    )
                }

                // 3. Cell Delta & Pack Summary Card
                if (cells != null) {
                    CellSummaryCard(basic = basic, cells = cells)
                }

                // 4. NTC Thermistors Row
                if (basic.ntcTemperaturesC.isNotEmpty()) {
                    GlassCockpitCard {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.Thermostat,
                                    contentDescription = "NTC Sensors",
                                    tint = CockpitCyan,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "NTC Temperature Sensors",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = CockpitTextPrimary
                                )
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                basic.ntcTemperaturesC.forEachIndexed { idx, temp ->
                                    val tempColor = when {
                                        temp >= 50.0 -> CockpitRed
                                        temp >= 40.0 -> CockpitAmber
                                        else -> CockpitCyan
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = CockpitSurfaceElevated,
                                        border = BorderStroke(1.dp, tempColor.copy(alpha = 0.4f))
                                    ) {
                                        Text(
                                            text = String.format(Locale.US, "T%d  %.1f °C", idx + 1, temp),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = tempColor,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 5. Individual Cell Voltage Bars
                if (cells != null && cells.cellVoltagesMv.isNotEmpty()) {
                    GlassCockpitCard {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(R.string.label_cell_voltages),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = CockpitTextPrimary
                                )
                                Text(
                                    text = "${cells.cellVoltagesMv.size}S Pack",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = CockpitCyan
                                )
                            }

                            cells.cellVoltagesMv.forEachIndexed { index, mv ->
                                CellVoltageBarRow(
                                    cellNumber = index + 1,
                                    voltageMv = mv,
                                    isHighest = index == cells.maxCellIndex,
                                    isLowest = index == cells.minCellIndex,
                                    isBalancing = basic.isCellBalancing(index)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Safety confirmation dialog before writing 0xE1 MOS control frame
    if (mosfetDialogState != null) {
        val mosName = if (mosfetDialogState.target == MosfetTarget.CHARGE) {
            stringResource(R.string.label_charge_mos)
        } else {
            stringResource(R.string.label_discharge_mos)
        }
        val actionWord = if (mosfetDialogState.newEnabledState) "ENABLE" else "DISABLE"

        AlertDialog(
            onDismissRequest = onDismissMosfetDialog,
            containerColor = CockpitSurfaceElevated,
            titleContentColor = CockpitTextPrimary,
            textContentColor = CockpitTextSecondary,
            icon = {
                Icon(
                    imageVector = Icons.Filled.Warning,
                    contentDescription = "MOSFET Safety Warning",
                    tint = CockpitAmber
                )
            },
            title = {
                Text(text = stringResource(R.string.mos_dialog_title))
            },
            text = {
                Text(
                    text = "You are about to $actionWord the $mosName via JBD register 0xE1. " +
                        "Disabling Discharge MOS cuts traction power immediately — only toggle while stationary."
                )
            },
            confirmButton = {
                Button(
                    onClick = onConfirmMosfetToggle,
                    modifier = Modifier.testTag("mos_confirm_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (mosfetDialogState.newEnabledState) CockpitCyan else CockpitRed,
                        contentColor = CockpitBackground
                    )
                ) {
                    Text(stringResource(R.string.mos_dialog_confirm), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismissMosfetDialog,
                    modifier = Modifier.testTag("mos_cancel_button")
                ) {
                    Text(stringResource(R.string.mos_dialog_cancel), color = CockpitTextPrimary)
                }
            }
        )
    }
}

@Composable
private fun ProtectionFlagsBanner(basic: BmsBasicInfo) {
    val flags = basic.protectionFlags
    if (flags.isEmpty()) {
        GlassCockpitCard(
            borderColor = CockpitGreen.copy(alpha = 0.45f),
            backgroundColor = CockpitGreen.copy(alpha = 0.08f)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = "All Protections Clear",
                        tint = CockpitGreen,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "All Protections Nominal",
                        style = MaterialTheme.typography.titleMedium,
                        color = CockpitGreen
                    )
                }
                Text(
                    text = "Cycles ${basic.cycleCount} • FW v${basic.softwareVersion}",
                    style = MaterialTheme.typography.labelSmall,
                    color = CockpitTextSecondary
                )
            }
        }
    } else {
        val hasCritical = flags.any { it.isCritical }
        val bannerColor = if (hasCritical) CockpitRed else CockpitAmber
        GlassCockpitCard(
            modifier = Modifier.testTag("protection_flags_banner"),
            borderColor = bannerColor,
            backgroundColor = bannerColor.copy(alpha = 0.14f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Shield,
                        contentDescription = "Active Protection Flags",
                        tint = bannerColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "BMS Protection Active",
                        style = MaterialTheme.typography.titleMedium,
                        color = bannerColor
                    )
                }
                Text(
                    text = flags.joinToString(" • ") { it.label },
                    style = MaterialTheme.typography.bodyMedium,
                    color = CockpitTextPrimary
                )
            }
        }
    }
}

@Composable
private fun MosfetControlChip(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = if (enabled) CockpitGreen else CockpitRed
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 56.dp),
        shape = RoundedCornerShape(16.dp),
        color = accent.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.PowerSettingsNew,
                    contentDescription = label,
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium,
                    color = CockpitTextPrimary
                )
            }
            Text(
                text = if (enabled) "ON" else "OFF",
                style = MaterialTheme.typography.labelLarge.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = accent
            )
        }
    }
}

@Composable
private fun CellSummaryCard(
    basic: BmsBasicInfo,
    cells: BmsCellVoltages
) {
    val deltaColor = when {
        cells.deltaMv >= 50 -> CockpitRed
        cells.deltaMv >= 25 -> CockpitAmber
        else -> CockpitCyan
    }
    val balancingCount = (0 until basic.cellCount).count { basic.isCellBalancing(it) }

    GlassCockpitCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            SummaryStat(
                label = "Min Cell",
                value = "${cells.minCellMv} mV",
                color = CockpitAmber
            )
            SummaryStat(
                label = "Max Cell",
                value = "${cells.maxCellMv} mV",
                color = CockpitCyan
            )
            SummaryStat(
                label = stringResource(R.string.label_delta_mv),
                value = "${cells.deltaMv} mV",
                color = deltaColor
            )
            SummaryStat(
                label = stringResource(R.string.label_balancing),
                value = if (balancingCount > 0) "$balancingCount active" else "Idle",
                color = if (balancingCount > 0) CockpitAmber else CockpitTextSecondary
            )
        }
    }
}

@Composable
private fun SummaryStat(
    label: String,
    value: String,
    color: Color
) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = CockpitTextSecondary
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge.copy(
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold
            ),
            color = color
        )
    }
}

@Composable
private fun CellVoltageBarRow(
    cellNumber: Int,
    voltageMv: Int,
    isHighest: Boolean,
    isLowest: Boolean,
    isBalancing: Boolean
) {
    val fraction = ((voltageMv - 2800f) / (4250f - 2800f)).coerceIn(0.05f, 1f)
    val barColor = when {
        isLowest && voltageMv < 3250 -> CockpitRed
        isLowest -> CockpitAmber
        isHighest -> CockpitCyan
        else -> CockpitCyan.copy(alpha = 0.72f)
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = String.format(Locale.US, "C%02d", cellNumber),
            style = MaterialTheme.typography.labelLarge,
            color = CockpitTextSecondary,
            modifier = Modifier.width(34.dp)
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .height(10.dp)
                .clip(RoundedCornerShape(50))
                .background(CockpitBackground)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(10.dp)
                    .clip(RoundedCornerShape(50))
                    .background(barColor)
            )
        }

        if (isBalancing) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = CockpitAmber.copy(alpha = 0.2f),
                border = BorderStroke(1.dp, CockpitAmber.copy(alpha = 0.6f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Bolt,
                        contentDescription = "Cell Balancing",
                        tint = CockpitAmber,
                        modifier = Modifier.size(11.dp)
                    )
                    Text(
                        text = "BAL",
                        style = MaterialTheme.typography.labelSmall,
                        color = CockpitAmber
                    )
                }
            }
        } else if (isHighest || isLowest) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = barColor.copy(alpha = 0.16f)
            ) {
                Text(
                    text = if (isHighest) "MAX" else "MIN",
                    style = MaterialTheme.typography.labelSmall,
                    color = barColor,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }

        Text(
            text = "$voltageMv mV",
            style = MaterialTheme.typography.labelLarge.copy(
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.SemiBold
            ),
            color = if (isHighest || isLowest) barColor else CockpitTextPrimary,
            modifier = Modifier.width(68.dp)
        )
    }
}
