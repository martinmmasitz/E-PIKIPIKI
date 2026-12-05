package com.example.data.ble

import java.util.UUID

object JbdUuids {
    val SERVICE_UUID: UUID = UUID.fromString("0000ff00-0000-1000-8000-00805f9b34fb")
    val NOTIFY_CHAR_UUID: UUID = UUID.fromString("0000ff01-0000-1000-8000-00805f9b34fb")
    val WRITE_CHAR_UUID: UUID = UUID.fromString("0000ff02-0000-1000-8000-00805f9b34fb")
    val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
}

enum class ProtectionFlag(val bitIndex: Int, val label: String, val isCritical: Boolean) {
    CELL_OVERVOLTAGE(0, "Cell Overvoltage", true),
    CELL_UNDERVOLTAGE(1, "Cell Undervoltage", true),
    PACK_OVERVOLTAGE(2, "Pack Overvoltage", true),
    PACK_UNDERVOLTAGE(3, "Pack Undervoltage", true),
    CHARGE_OVERTEMP(4, "Charge Overtemp", true),
    CHARGE_UNDERTEMP(5, "Charge Undertemp", false),
    DISCHARGE_OVERTEMP(6, "Discharge Overtemp", true),
    DISCHARGE_UNDERTEMP(7, "Discharge Undertemp", false),
    CHARGE_OVERCURRENT(8, "Charge Overcurrent", true),
    DISCHARGE_OVERCURRENT(9, "Discharge Overcurrent", true),
    SHORT_CIRCUIT(10, "Short Circuit", true),
    AFE_ERROR(11, "Front-End IC Error", true),
    SOFTWARE_LOCK_MOS(12, "Software MOS Lock", false);

    companion object {
        fun fromMask(mask: Int): List<ProtectionFlag> =
            entries.filter { (mask and (1 shl it.bitIndex)) != 0 }
    }
}

data class BmsBasicInfo(
    val totalVoltageV: Double,
    val currentA: Double,
    val remainingCapacityAh: Double,
    val nominalCapacityAh: Double,
    val cycleCount: Int,
    val balanceStatusMask: Int,
    val protectionStatusMask: Int,
    val softwareVersion: Int,
    val socPercent: Int,
    val chargeMosEnabled: Boolean,
    val dischargeMosEnabled: Boolean,
    val cellCount: Int,
    val ntcCount: Int,
    val ntcTemperaturesC: List<Double>
) {
    val powerWatts: Double get() = totalVoltageV * currentA
    val maxTempC: Double get() = ntcTemperaturesC.maxOrNull() ?: 0.0
    val minTempC: Double get() = ntcTemperaturesC.minOrNull() ?: 0.0
    val remainingWh: Double get() = totalVoltageV * remainingCapacityAh
    val protectionFlags: List<ProtectionFlag> get() = ProtectionFlag.fromMask(protectionStatusMask)

    fun isCellBalancing(cellIndexZeroBased: Int): Boolean {
        if (cellIndexZeroBased !in 0..31) return false
        return (balanceStatusMask and (1 shl cellIndexZeroBased)) != 0
    }
}

data class BmsCellVoltages(
    val cellVoltagesMv: List<Int>,
    val minCellMv: Int,
    val maxCellMv: Int,
    val deltaMv: Int,
    val minCellIndex: Int,
    val maxCellIndex: Int
) {
    companion object {
        fun fromList(voltagesMv: List<Int>): BmsCellVoltages {
            if (voltagesMv.isEmpty()) {
                return BmsCellVoltages(emptyList(), 0, 0, 0, -1, -1)
            }
            var minVal = Int.MAX_VALUE
            var maxVal = Int.MIN_VALUE
            var minIdx = 0
            var maxIdx = 0
            voltagesMv.forEachIndexed { idx, mv ->
                if (mv < minVal) {
                    minVal = mv
                    minIdx = idx
                }
                if (mv > maxVal) {
                    maxVal = mv
                    maxIdx = idx
                }
            }
            return BmsCellVoltages(
                cellVoltagesMv = voltagesMv,
                minCellMv = minVal,
                maxCellMv = maxVal,
                deltaMv = maxVal - minVal,
                minCellIndex = minIdx,
                maxCellIndex = maxIdx
            )
        }
    }
}

data class BmsSnapshot(
    val basicInfo: BmsBasicInfo? = null,
    val cellVoltages: BmsCellVoltages? = null,
    val lastUpdatedMs: Long = 0L,
    val framesDecoded: Long = 0L,
    val checksumErrors: Long = 0L
)

data class BleDeviceItem(
    val name: String,
    val address: String,
    val rssi: Int,
    val hasJbdService: Boolean = false
)

sealed class BleConnectionState {
    data object Disconnected : BleConnectionState()
    data object Scanning : BleConnectionState()
    data class Connecting(val deviceName: String) : BleConnectionState()
    data class Connected(val deviceName: String, val address: String) : BleConnectionState()
    data class Simulated(val deviceName: String = "JBD-SP16S-Demo") : BleConnectionState()
    data class Error(val message: String) : BleConnectionState()
}
