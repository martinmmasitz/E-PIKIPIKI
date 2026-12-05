package com.example.data.ble

import kotlin.math.roundToInt

data class JbdFrame(
    val command: Int,
    val status: Int,
    val payload: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is JbdFrame) return false
        return command == other.command && status == other.status && payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = command
        result = 31 * result + status
        result = 31 * result + payload.contentHashCode()
        return result
    }
}

/**
 * Byte-buffer stream assembler for Jiabaida (JBD) Smart BMS BLE notifications.
 *
 * Frame layout (BMS -> App response):
 * [0xDD] [cmd] [status] [length] [payload (length bytes)] [checksumHi] [checksumLo] [0x77]
 * Checksum = (0x10000 - (status + length + sum(payload))) & 0xFFFF
 */
class JbdStreamAssembler {
    private val buffer = ArrayList<Byte>(256)
    var checksumErrors: Long = 0L
        private set

    fun reset() {
        buffer.clear()
    }

    fun append(chunk: ByteArray): List<JbdFrame> {
        for (b in chunk) {
            buffer.add(b)
        }
        val frames = mutableListOf<JbdFrame>()

        while (true) {
            val startIdx = buffer.indexOf(JbdProtocolCodec.START_BYTE)
            if (startIdx < 0) {
                buffer.clear()
                break
            }
            if (startIdx > 0) {
                repeat(startIdx) { buffer.removeAt(0) }
            }

            // Need at least header (4 bytes: 0xDD, cmd, status, length)
            if (buffer.size < 4) break

            val cmd = buffer[1].toInt() and 0xFF
            val status = buffer[2].toInt() and 0xFF
            val length = buffer[3].toInt() and 0xFF

            // Guard against corrupted header claiming absurd payload size
            if (length > MAX_PAYLOAD_LENGTH) {
                buffer.removeAt(0)
                continue
            }

            val totalFrameSize = 4 + length + 3
            if (buffer.size < totalFrameSize) break

            val stopByte = buffer[totalFrameSize - 1]
            if (stopByte != JbdProtocolCodec.STOP_BYTE) {
                // Resynchronize after the false 0xDD start byte
                buffer.removeAt(0)
                continue
            }

            val payload = ByteArray(length) { idx -> buffer[4 + idx] }
            val checksumHi = buffer[4 + length].toInt() and 0xFF
            val checksumLo = buffer[4 + length + 1].toInt() and 0xFF
            val receivedChecksum = (checksumHi shl 8) or checksumLo

            val expectedChecksum = JbdProtocolCodec.computeResponseChecksum(status, length, payload)
            if (receivedChecksum == expectedChecksum) {
                frames.add(JbdFrame(command = cmd, status = status, payload = payload))
                repeat(totalFrameSize) { buffer.removeAt(0) }
            } else {
                checksumErrors++
                // Drop false start byte and keep scanning
                buffer.removeAt(0)
            }
        }

        return frames
    }

    companion object {
        private const val MAX_PAYLOAD_LENGTH = 128
    }
}

object JbdProtocolCodec {
    const val START_BYTE: Byte = 0xDD.toByte()
    const val STOP_BYTE: Byte = 0x77.toByte()
    const val DIR_READ: Byte = 0xA5.toByte()
    const val DIR_WRITE: Byte = 0x5A.toByte()

    const val CMD_BASIC_INFO: Int = 0x03
    const val CMD_CELL_VOLTAGES: Int = 0x04
    const val CMD_MOSFET_CONTROL: Int = 0xE1

    fun buildReadBasicInfoCommand(): ByteArray = buildRequestFrame(
        direction = DIR_READ,
        command = CMD_BASIC_INFO,
        payload = byteArrayOf()
    )

    fun buildReadCellVoltagesCommand(): ByteArray = buildRequestFrame(
        direction = DIR_READ,
        command = CMD_CELL_VOLTAGES,
        payload = byteArrayOf()
    )

    /**
     * JBD register 0xE1 MOSFET software lock control:
     * bit 0 = lock Charge MOS (1 = OFF, 0 = ON)
     * bit 1 = lock Discharge MOS (1 = OFF, 0 = ON)
     */
    fun buildMosfetControlCommand(chargeEnabled: Boolean, dischargeEnabled: Boolean): ByteArray {
        val lockChargeBit = if (chargeEnabled) 0x00 else 0x01
        val lockDischargeBit = if (dischargeEnabled) 0x00 else 0x02
        val controlByte = (lockChargeBit or lockDischargeBit).toByte()
        return buildRequestFrame(
            direction = DIR_WRITE,
            command = CMD_MOSFET_CONTROL,
            payload = byteArrayOf(0x00, controlByte)
        )
    }

    fun buildRequestFrame(direction: Byte, command: Int, payload: ByteArray): ByteArray {
        val length = payload.size and 0xFF
        val sum = (command and 0xFF) + length + payload.sumOf { it.toInt() and 0xFF }
        val checksum = (0x10000 - sum) and 0xFFFF
        val frame = ByteArray(4 + length + 3)
        frame[0] = START_BYTE
        frame[1] = direction
        frame[2] = (command and 0xFF).toByte()
        frame[3] = length.toByte()
        payload.copyInto(frame, destinationOffset = 4)
        frame[4 + length] = ((checksum ushr 8) and 0xFF).toByte()
        frame[4 + length + 1] = (checksum and 0xFF).toByte()
        frame[4 + length + 2] = STOP_BYTE
        return frame
    }

    fun computeResponseChecksum(status: Int, length: Int, payload: ByteArray): Int {
        val sum = (status and 0xFF) + (length and 0xFF) + payload.sumOf { it.toInt() and 0xFF }
        return (0x10000 - sum) and 0xFFFF
    }

    fun buildResponseFrame(command: Int, status: Int, payload: ByteArray): ByteArray {
        val length = payload.size and 0xFF
        val checksum = computeResponseChecksum(status, length, payload)
        val frame = ByteArray(4 + length + 3)
        frame[0] = START_BYTE
        frame[1] = (command and 0xFF).toByte()
        frame[2] = (status and 0xFF).toByte()
        frame[3] = length.toByte()
        payload.copyInto(frame, destinationOffset = 4)
        frame[4 + length] = ((checksum ushr 8) and 0xFF).toByte()
        frame[4 + length + 1] = (checksum and 0xFF).toByte()
        frame[4 + length + 2] = STOP_BYTE
        return frame
    }

    fun parseBasicInfo(payload: ByteArray): BmsBasicInfo? {
        if (payload.size < 23) return null

        val totalVoltageV = readUInt16(payload, 0) * 0.01
        val currentA = readInt16(payload, 2) * 0.01
        val remainingCapacityAh = readUInt16(payload, 4) * 0.01
        val nominalCapacityAh = readUInt16(payload, 6) * 0.01
        val cycleCount = readUInt16(payload, 8)
        // bytes 10..11: production date
        val balanceLow = readUInt16(payload, 12)
        val balanceHigh = readUInt16(payload, 14)
        val balanceMask = (balanceHigh shl 16) or balanceLow
        val protectionMask = readUInt16(payload, 16)
        val softwareVersion = payload[18].toInt() and 0xFF
        val socPercent = (payload[19].toInt() and 0xFF).coerceIn(0, 100)
        val fetControl = payload[20].toInt() and 0xFF
        val chargeMosEnabled = (fetControl and 0x01) != 0
        val dischargeMosEnabled = (fetControl and 0x02) != 0
        val cellCount = payload[21].toInt() and 0xFF
        val ntcCount = payload[22].toInt() and 0xFF

        val temps = mutableListOf<Double>()
        for (i in 0 until ntcCount) {
            val offset = 23 + i * 2
            if (offset + 1 < payload.size) {
                val rawKelvinTenths = readUInt16(payload, offset)
                temps.add((rawKelvinTenths - 2731) * 0.1)
            }
        }

        return BmsBasicInfo(
            totalVoltageV = totalVoltageV,
            currentA = currentA,
            remainingCapacityAh = remainingCapacityAh,
            nominalCapacityAh = nominalCapacityAh,
            cycleCount = cycleCount,
            balanceStatusMask = balanceMask,
            protectionStatusMask = protectionMask,
            softwareVersion = softwareVersion,
            socPercent = socPercent,
            chargeMosEnabled = chargeMosEnabled,
            dischargeMosEnabled = dischargeMosEnabled,
            cellCount = cellCount,
            ntcCount = ntcCount,
            ntcTemperaturesC = temps
        )
    }

    fun parseCellVoltages(payload: ByteArray): BmsCellVoltages? {
        if (payload.size < 2) return null
        val cellCount = payload.size / 2
        val cells = ArrayList<Int>(cellCount)
        for (i in 0 until cellCount) {
            cells.add(readUInt16(payload, i * 2))
        }
        return BmsCellVoltages.fromList(cells)
    }

    fun encodeBasicInfoPayload(info: BmsBasicInfo): ByteArray {
        val ntcCount = info.ntcTemperaturesC.size.coerceAtMost(8)
        val payload = ByteArray(23 + ntcCount * 2)
        writeUInt16(payload, 0, (info.totalVoltageV * 100.0).roundToInt().coerceIn(0, 65535))
        writeInt16(payload, 2, (info.currentA * 100.0).roundToInt().coerceIn(-32768, 32767))
        writeUInt16(payload, 4, (info.remainingCapacityAh * 100.0).roundToInt().coerceIn(0, 65535))
        writeUInt16(payload, 6, (info.nominalCapacityAh * 100.0).roundToInt().coerceIn(0, 65535))
        writeUInt16(payload, 8, info.cycleCount.coerceIn(0, 65535))
        writeUInt16(payload, 10, 0x2C85) // sample prod date
        writeUInt16(payload, 12, info.balanceStatusMask and 0xFFFF)
        writeUInt16(payload, 14, (info.balanceStatusMask ushr 16) and 0xFFFF)
        writeUInt16(payload, 16, info.protectionStatusMask and 0xFFFF)
        payload[18] = (info.softwareVersion and 0xFF).toByte()
        payload[19] = (info.socPercent.coerceIn(0, 100) and 0xFF).toByte()
        val fet = (if (info.chargeMosEnabled) 0x01 else 0x00) or
            (if (info.dischargeMosEnabled) 0x02 else 0x00)
        payload[20] = fet.toByte()
        payload[21] = (info.cellCount and 0xFF).toByte()
        payload[22] = (ntcCount and 0xFF).toByte()
        for (i in 0 until ntcCount) {
            val rawTemp = (info.ntcTemperaturesC[i] * 10.0 + 2731.0).roundToInt().coerceIn(0, 65535)
            writeUInt16(payload, 23 + i * 2, rawTemp)
        }
        return payload
    }

    fun encodeCellVoltagesPayload(cellVoltagesMv: List<Int>): ByteArray {
        val payload = ByteArray(cellVoltagesMv.size * 2)
        cellVoltagesMv.forEachIndexed { idx, mv ->
            writeUInt16(payload, idx * 2, mv.coerceIn(0, 65535))
        }
        return payload
    }

    private fun readUInt16(bytes: ByteArray, offset: Int): Int {
        return ((bytes[offset].toInt() and 0xFF) shl 8) or (bytes[offset + 1].toInt() and 0xFF)
    }

    private fun readInt16(bytes: ByteArray, offset: Int): Int {
        val raw = readUInt16(bytes, offset)
        return if ((raw and 0x8000) != 0) raw - 0x10000 else raw
    }

    private fun writeUInt16(bytes: ByteArray, offset: Int, value: Int) {
        bytes[offset] = ((value ushr 8) and 0xFF).toByte()
        bytes[offset + 1] = (value and 0xFF).toByte()
    }

    private fun writeInt16(bytes: ByteArray, offset: Int, value: Int) {
        writeUInt16(bytes, offset, value and 0xFFFF)
    }
}
