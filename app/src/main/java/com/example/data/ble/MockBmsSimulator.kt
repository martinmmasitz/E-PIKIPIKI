package com.example.data.ble

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

data class SimulatedRideKinematics(
    val speedKmh: Double = 0.0,
    val latitude: Double = 37.7749,
    val longitude: Double = -122.4194,
    val elevationM: Double = 18.0
)

/**
 * Simulates a live 16S 60V Jiabaida Smart BMS + scooter ride physics.
 * Encodes genuine JBD binary frames, chunks them to 20-byte BLE MTU notifications,
 * and feeds them through JbdStreamAssembler so protocol assembly is exercised identically to hardware.
 */
class MockBmsSimulator {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val assembler = JbdStreamAssembler()

    private val _snapshot = MutableStateFlow(BmsSnapshot())
    val snapshot: StateFlow<BmsSnapshot> = _snapshot.asStateFlow()

    private val _kinematics = MutableStateFlow(SimulatedRideKinematics())
    val kinematics: StateFlow<SimulatedRideKinematics> = _kinematics.asStateFlow()

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private var simJob: Job? = null
    private var tick = 0
    private var pollBasicNext = true

    private var chargeMosOn = true
    private var dischargeMosOn = true
    private var socPercent = 82
    private var remainingAh = 24.60
    private val nominalAh = 30.00
    private var cycleCount = 47
    private var maxTemp = 29.4
    private var minTemp = 26.8

    // Center point for scenic circular test ride (San Francisco waterfront loop)
    private val centerLat = 37.8060
    private val centerLon = -122.4200
    private var routeAngleRad = 0.0

    fun start() {
        if (_isRunning.value) return
        _isRunning.value = true
        assembler.reset()
        tick = 0
        pollBasicNext = true

        // Emit initial 0x03 + 0x04 immediately so UI populates right away
        emitBasicInfoFrame()
        emitCellVoltagesFrame()

        simJob = scope.launch {
            while (isActive) {
                delay(1000L)
                tick++
                stepPhysics()
                if (pollBasicNext) {
                    emitBasicInfoFrame()
                } else {
                    emitCellVoltagesFrame()
                }
                pollBasicNext = !pollBasicNext
            }
        }
    }

    fun stop() {
        _isRunning.value = false
        simJob?.cancel()
        simJob = null
        assembler.reset()
    }

    fun setMosfetState(chargeEnabled: Boolean, dischargeEnabled: Boolean) {
        chargeMosOn = chargeEnabled
        dischargeMosOn = dischargeEnabled
        emitBasicInfoFrame()
    }

    private fun stepPhysics() {
        val wave = sin(tick * 0.14)
        val gust = cos(tick * 0.07)

        val targetSpeed = if (!dischargeMosOn) {
            0.0
        } else {
            // Oscillate realistically between 18 and 39 km/h with occasional regen slowdown
            (27.5 + 9.5 * wave + 2.5 * gust).coerceIn(0.0, 44.0)
        }

        val currentA = if (!dischargeMosOn) {
            0.0
        } else if (wave < -0.78 && chargeMosOn) {
            // Brief regenerative braking pulse
            3.2
        } else {
            // Draw proportional to speed + aero drag
            val draw = 4.5 + (targetSpeed / 40.0) * 24.5 + (gust * 2.1)
            -draw.coerceIn(1.5, 34.0)
        }

        // Advance remaining Ah (accelerated slightly by 2x for live visual feedback while riding)
        val deltaAh = (currentA / 3600.0) * 2.0
        remainingAh = (remainingAh + deltaAh).coerceIn(0.5, nominalAh)
        socPercent = ((remainingAh / nominalAh) * 100.0).toInt().coerceIn(1, 100)

        // Thermal simulation
        val loadHeat = kotlin.math.abs(currentA) * 0.015
        maxTemp = (maxTemp + loadHeat - 0.18).coerceIn(24.0, 48.0)
        minTemp = (maxTemp - 2.4).coerceIn(21.0, 45.0)

        // Advance simulated GPS coordinates along a ~900m scenic loop
        val distancePerSecMeters = targetSpeed / 3.6
        val radiusMeters = 420.0
        val angularStep = distancePerSecMeters / radiusMeters
        routeAngleRad = (routeAngleRad + angularStep) % (2.0 * PI)

        val latOffset = (radiusMeters * cos(routeAngleRad)) / 111_320.0
        val lonOffset = (radiusMeters * sin(routeAngleRad)) / (111_320.0 * cos(Math.toRadians(centerLat)))
        val elevation = 14.0 + 9.0 * sin(routeAngleRad * 2.0)

        _kinematics.value = SimulatedRideKinematics(
            speedKmh = targetSpeed,
            latitude = centerLat + latOffset,
            longitude = centerLon + lonOffset,
            elevationM = elevation
        )
    }

    private fun computePackValues(): Pair<BmsBasicInfo, List<Int>> {
        val currentA = if (!dischargeMosOn) {
            0.0
        } else {
            val wave = sin(tick * 0.14)
            val gust = cos(tick * 0.07)
            if (wave < -0.78 && chargeMosOn) 3.2
            else -(4.5 + (_kinematics.value.speedKmh / 40.0) * 24.5 + (gust * 2.1)).coerceIn(1.5, 34.0)
        }

        // 16S Li-Ion open-circuit voltage ~ 3.25V..4.18V per cell + sag from internal resistance (0.095 ohm)
        val baseCellMv = (3280.0 + (socPercent / 100.0) * 890.0).toInt()
        val sagMv = (currentA * 5.8).toInt() // negative current reduces cell mv

        val cellsMv = List(16) { idx ->
            val offset = when (idx) {
                2 -> -11
                6 -> 9
                11 -> -6
                14 -> 13
                else -> ((idx * 5) % 7) - 3
            }
            (baseCellMv + sagMv + offset).coerceIn(2900, 4250)
        }

        val packVoltageV = cellsMv.sum() / 1000.0
        val maxCellIdx = cellsMv.indices.maxByOrNull { cellsMv[it] } ?: 0
        val minVal = cellsMv.minOrNull() ?: 0
        val maxVal = cellsMv.maxOrNull() ?: 0
        val balanceMask = if (maxVal - minVal >= 18) (1 shl maxCellIdx) else 0

        val protMask = buildProtectionMask(maxTemp, chargeMosOn, dischargeMosOn)

        val info = BmsBasicInfo(
            totalVoltageV = packVoltageV,
            currentA = currentA,
            remainingCapacityAh = remainingAh,
            nominalCapacityAh = nominalAh,
            cycleCount = cycleCount,
            balanceStatusMask = balanceMask,
            protectionStatusMask = protMask,
            softwareVersion = 0x24,
            socPercent = socPercent,
            chargeMosEnabled = chargeMosOn,
            dischargeMosEnabled = dischargeMosOn,
            cellCount = 16,
            ntcCount = 3,
            ntcTemperaturesC = listOf(maxTemp, (maxTemp + minTemp) / 2.0, minTemp)
        )
        return info to cellsMv
    }

    private fun buildProtectionMask(temp: Double, chargeOn: Boolean, dischargeOn: Boolean): Int {
        var mask = 0
        if (!chargeOn || !dischargeOn) {
            mask = mask or (1 shl ProtectionFlag.SOFTWARE_LOCK_MOS.bitIndex)
        }
        if (temp > 46.0) {
            mask = mask or (1 shl ProtectionFlag.DISCHARGE_OVERTEMP.bitIndex)
        }
        return mask
    }

    private fun emitBasicInfoFrame() {
        val (info, _) = computePackValues()
        val payload = JbdProtocolCodec.encodeBasicInfoPayload(info)
        val fullFrame = JbdProtocolCodec.buildResponseFrame(
            command = JbdProtocolCodec.CMD_BASIC_INFO,
            status = 0x00,
            payload = payload
        )
        feedChunkedToAssembler(fullFrame)
    }

    private fun emitCellVoltagesFrame() {
        val (_, cells) = computePackValues()
        val payload = JbdProtocolCodec.encodeCellVoltagesPayload(cells)
        val fullFrame = JbdProtocolCodec.buildResponseFrame(
            command = JbdProtocolCodec.CMD_CELL_VOLTAGES,
            status = 0x00,
            payload = payload
        )
        feedChunkedToAssembler(fullFrame)
    }

    /**
     * Slices the encoded JBD frame into 20-byte BLE MTU notifications to test real fragmentation.
     */
    private fun feedChunkedToAssembler(frame: ByteArray) {
        var offset = 0
        while (offset < frame.size) {
            val end = minOf(offset + 20, frame.size)
            val chunk = frame.copyOfRange(offset, end)
            val decoded = assembler.append(chunk)
            if (decoded.isNotEmpty()) {
                _snapshot.update { current ->
                    var basic = current.basicInfo
                    var cells = current.cellVoltages
                    var count = current.framesDecoded
                    for (f in decoded) {
                        when (f.command) {
                            JbdProtocolCodec.CMD_BASIC_INFO -> {
                                JbdProtocolCodec.parseBasicInfo(f.payload)?.let {
                                    basic = it
                                    count++
                                }
                            }
                            JbdProtocolCodec.CMD_CELL_VOLTAGES -> {
                                JbdProtocolCodec.parseCellVoltages(f.payload)?.let {
                                    cells = it
                                    count++
                                }
                            }
                        }
                    }
                    current.copy(
                        basicInfo = basic,
                        cellVoltages = cells,
                        lastUpdatedMs = System.currentTimeMillis(),
                        framesDecoded = count,
                        checksumErrors = assembler.checksumErrors
                    )
                }
            }
            offset = end
        }
    }
}
