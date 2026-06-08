package dev.wmjump.sensor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WitMotionPacketParserTest {
    @Test
    fun parsesMotionPacketAndKeepsFragmentedTail() {
        var timestamp = 10L
        val parser = WitMotionPacketParser(clockNanos = { timestamp++ })
        val frame = motionFrame(
            accX = 1.0,
            accY = -0.5,
            accZ = 0.25,
            gyroX = 100.0,
            angleZ = 90.0,
        )

        assertTrue(parser.feed(byteArrayOf(0x01, 0x02) + frame.copyOfRange(0, 9)).isEmpty())
        val samples = parser.feed(frame.copyOfRange(9, frame.size))

        assertEquals(1, samples.size)
        assertEquals(1.0, samples.single().accelerationG.x, 0.001)
        assertEquals(-0.5, samples.single().accelerationG.y, 0.001)
        assertEquals(0.25, samples.single().accelerationG.z, 0.001)
        assertEquals(100.0, samples.single().angularVelocityDps.x, 0.1)
        assertEquals(90.0, samples.single().angleDegrees.z, 0.1)
    }

    @Test
    fun parsesMultipleFramesFromOneNotification() {
        val parser = WitMotionPacketParser(clockNanos = { 100_000_000L }, outputRateHz = 200)
        val bytes = motionFrame(accZ = 1.0) + motionFrame(accZ = 0.0)

        val samples = parser.feed(bytes)

        assertEquals(2, samples.size)
        assertEquals(1.0, samples[0].accelerationG.z, 0.001)
        assertEquals(0.0, samples[1].accelerationG.z, 0.001)
        assertEquals(5_000_000L, samples[1].timestampNanos - samples[0].timestampNanos)
        assertEquals(100_000_000L, samples[1].timestampNanos)
    }

    @Test
    fun continuesUsingConfiguredSamplePeriodAcrossNotifications() {
        var arrival = 100_000_000L
        val parser = WitMotionPacketParser(clockNanos = { arrival }, outputRateHz = 200)

        val first = parser.feed(motionFrame())
        arrival = 106_000_000L
        val second = parser.feed(motionFrame())

        assertEquals(5_000_000L, second.single().timestampNanos - first.single().timestampNanos)
    }

    private fun motionFrame(
        accX: Double = 0.0,
        accY: Double = 0.0,
        accZ: Double = 0.0,
        gyroX: Double = 0.0,
        gyroY: Double = 0.0,
        gyroZ: Double = 0.0,
        angleX: Double = 0.0,
        angleY: Double = 0.0,
        angleZ: Double = 0.0,
    ): ByteArray {
        val frame = ByteArray(20)
        frame[0] = 0x55
        frame[1] = 0x61
        putScaled(frame, 2, accX, 16.0)
        putScaled(frame, 4, accY, 16.0)
        putScaled(frame, 6, accZ, 16.0)
        putScaled(frame, 8, gyroX, 2000.0)
        putScaled(frame, 10, gyroY, 2000.0)
        putScaled(frame, 12, gyroZ, 2000.0)
        putScaled(frame, 14, angleX, 180.0)
        putScaled(frame, 16, angleY, 180.0)
        putScaled(frame, 18, angleZ, 180.0)
        return frame
    }

    private fun putScaled(frame: ByteArray, offset: Int, value: Double, scale: Double) {
        val raw = (value / scale * 32768.0).toInt().toShort().toInt()
        frame[offset] = (raw and 0xff).toByte()
        frame[offset + 1] = ((raw shr 8) and 0xff).toByte()
    }
}
