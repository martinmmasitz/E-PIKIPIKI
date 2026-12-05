package com.example.data.ble

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JbdProtocolCodecTest {

    @Test
    fun buildReadCommands_matchJbdSpecBytes() {
        val readBasic = JbdProtocolCodec.buildReadBasicInfoCommand()
        assertArrayEquals(
            byteArrayOf(
                0xDD.toByte(),
                0xA5.toByte(),
                0x03.toByte(),
                0x00.toByte(),
                0xFF.toByte(),
                0xFD.toByte(),
                0x77.toByte()
            ),
            readBasic
        )

        val readCells = JbdProtocolCodec.buildReadCellVoltagesCommand()
        assertArrayEquals(
            byteArrayOf(
                0xDD.toByte(),
                0xA5.toByte(),
                0x04.toByte(),
                0x00.toByte(),
                0xFF.toByte(),
                0xFC.toByte(),
                0x77.toByte()
            ),
            readCells
        )
    }

    @Test
    fun buildMosfetControlCommand_encodesLockBitsAndChecksum() {
        // Both unlocked (ON) -> 0x00, 0x00
        val bothOn = JbdProtocolCodec.buildMosfetControlCommand(
            chargeEnabled = true,
            dischargeEnabled = true
        )
        assertArrayEquals(
            byteArrayOf(
                0xDD.toByte(), 0x5A.toByte(), 0xE1.toByte(), 0x02.toByte(),
                0x00.toByte(), 0x00.toByte(),
                0xFF.toByte(), 0x1D.toByte(), 0x77.toByte()
            ),
            bothOn
        )

        // Discharge disabled -> bit 1 set (0x02)
        val dischargeOff = JbdProtocolCodec.buildMosfetControlCommand(
            chargeEnabled = true,
            dischargeEnabled = false
        )
        assertArrayEquals(
            byteArrayOf(
                0xDD.toByte(), 0x5A.toByte(), 0xE1.toByte(), 0x02.toByte(),
                0x00.toByte(), 0x02.toByte(),
                0xFF.toByte(), 0x1B.toByte(), 0x77.toByte()
            ),
            dischargeOff
        )
    }

    @Test
    fun streamAssembler_reassemblesFragmentedBasicInfo_andDecodesTelemetry() {
        val original = BmsBasicInfo(
            totalVoltageV = 63.42,
            currentA = -18.75,
            remainingCapacityAh = 21.50,
            nominalCapacityAh = 30.00,
            cycleCount = 52,
            balanceStatusMask = 0x0004, // cell 3 balancing
            protectionStatusMask = (1 shl ProtectionFlag.DISCHARGE_OVERCURRENT.bitIndex),
            softwareVersion = 0x25,
            socPercent = 72,
            chargeMosEnabled = true,
            dischargeMosEnabled = true,
            cellCount = 16,
            ntcCount = 2,
            ntcTemperaturesC = listOf(31.5, 28.2)
        )

        val payload = JbdProtocolCodec.encodeBasicInfoPayload(original)
        val frame = JbdProtocolCodec.buildResponseFrame(
            command = JbdProtocolCodec.CMD_BASIC_INFO,
            status = 0x00,
            payload = payload
        )

        // Prepend noisy bytes and split into 7-byte fragmented BLE notifications
        val noisyStream = byteArrayOf(0x01, 0x02, 0x77) + frame
        val assembler = JbdStreamAssembler()
        val collected = mutableListOf<JbdFrame>()

        var idx = 0
        while (idx < noisyStream.size) {
            val end = minOf(idx + 7, noisyStream.size)
            collected.addAll(assembler.append(noisyStream.copyOfRange(idx, end)))
            idx = end
        }

        assertEquals(1, collected.size)
        assertEquals(0L, assembler.checksumErrors)
        val parsed = JbdProtocolCodec.parseBasicInfo(collected.first().payload)
        assertNotNull(parsed)
        parsed!!

        assertEquals(63.42, parsed.totalVoltageV, 0.01)
        assertEquals(-18.75, parsed.currentA, 0.01)
        assertEquals(21.50, parsed.remainingCapacityAh, 0.01)
        assertEquals(30.00, parsed.nominalCapacityAh, 0.01)
        assertEquals(52, parsed.cycleCount)
        assertEquals(72, parsed.socPercent)
        assertTrue(parsed.chargeMosEnabled)
        assertTrue(parsed.dischargeMosEnabled)
        assertTrue(parsed.isCellBalancing(2))
        assertFalse(parsed.isCellBalancing(0))
        assertEquals(listOf(ProtectionFlag.DISCHARGE_OVERCURRENT), parsed.protectionFlags)
        assertEquals(31.5, parsed.ntcTemperaturesC[0], 0.1)
        assertEquals(28.2, parsed.ntcTemperaturesC[1], 0.1)
    }

    @Test
    fun streamAssembler_handlesPayloadContainingStartAndStopBytes_andParsesCells() {
        // 0x1077 = 4215 mV (contains 0x77!), 0x0DDD = 3549 mV (contains 0xDD!)
        val cells = listOf(4215, 3549, 4010, 4005)
        val payload = JbdProtocolCodec.encodeCellVoltagesPayload(cells)
        val frame = JbdProtocolCodec.buildResponseFrame(
            command = JbdProtocolCodec.CMD_CELL_VOLTAGES,
            status = 0x00,
            payload = payload
        )

        val assembler = JbdStreamAssembler()
        val parsedFrames = mutableListOf<JbdFrame>()
        for (b in frame) {
            parsedFrames.addAll(assembler.append(byteArrayOf(b)))
        }

        assertEquals(1, parsedFrames.size)
        val cellResult = JbdProtocolCodec.parseCellVoltages(parsedFrames.first().payload)
        assertNotNull(cellResult)
        cellResult!!

        assertEquals(cells, cellResult.cellVoltagesMv)
        assertEquals(3549, cellResult.minCellMv)
        assertEquals(4215, cellResult.maxCellMv)
        assertEquals(666, cellResult.deltaMv)
        assertEquals(1, cellResult.minCellIndex)
        assertEquals(0, cellResult.maxCellIndex)
    }
}
