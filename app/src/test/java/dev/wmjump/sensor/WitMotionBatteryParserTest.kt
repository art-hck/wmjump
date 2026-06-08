package dev.wmjump.sensor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WitMotionBatteryParserTest {
    @Test
    fun parsesBatteryVoltageAndPercentage() {
        val parser = WitMotionBatteryParser()

        val battery = parser.feed(batteryFrame(387)).single()

        assertEquals(3.87, battery.voltage, 0.001)
        assertEquals(60, battery.percent)
    }

    @Test
    fun parsesSplitBatteryFrameAndIgnoresMotionFrame() {
        val parser = WitMotionBatteryParser()
        val battery = batteryFrame(396)

        assertTrue(parser.feed(motionFrame() + battery.copyOfRange(0, 8)).isEmpty())
        val result = parser.feed(battery.copyOfRange(8, battery.size)).single()

        assertEquals(90, result.percent)
    }

    private fun batteryFrame(rawVoltage: Int) = ByteArray(20).apply {
        this[0] = 0x55
        this[1] = 0x71
        this[2] = 0x64
        this[4] = (rawVoltage and 0xff).toByte()
        this[5] = ((rawVoltage shr 8) and 0xff).toByte()
    }

    private fun motionFrame() = ByteArray(20).apply {
        this[0] = 0x55
        this[1] = 0x61
    }
}
