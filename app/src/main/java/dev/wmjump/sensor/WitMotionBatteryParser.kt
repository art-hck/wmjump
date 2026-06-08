package dev.wmjump.sensor

import kotlin.math.roundToInt

class WitMotionBatteryParser {
    private var buffer = ByteArray(0)

    fun feed(bytes: ByteArray): List<SensorBattery> {
        buffer += bytes
        val readings = mutableListOf<SensorBattery>()

        while (buffer.size >= FRAME_SIZE) {
            val frameStart = findFrameStart(buffer)
            if (frameStart < 0) {
                buffer = buffer.takeLast(1).toByteArray()
                break
            }
            if (frameStart > 0) {
                buffer = buffer.copyOfRange(frameStart, buffer.size)
            }
            if (buffer.size < FRAME_SIZE) break

            val frame = buffer.copyOfRange(0, FRAME_SIZE)
            buffer = buffer.copyOfRange(FRAME_SIZE, buffer.size)
            if (frame[1] == REGISTER_PACKET && frame[2] == BATTERY_REGISTER) {
                val rawVoltage = unsignedShort(frame[4], frame[5])
                val voltage = rawVoltage / 100.0
                readings += SensorBattery(
                    percent = batteryPercent(voltage).roundToInt().coerceIn(0, 100),
                    voltage = voltage,
                )
            }
        }

        return readings
    }

    fun reset() {
        buffer = ByteArray(0)
    }

    private fun findFrameStart(bytes: ByteArray): Int =
        (0 until bytes.lastIndex).firstOrNull { index ->
            bytes[index] == HEADER &&
                (bytes[index + 1] == MOTION_PACKET || bytes[index + 1] == REGISTER_PACKET)
        } ?: -1

    private fun unsignedShort(low: Byte, high: Byte): Int =
        ((high.toInt() and 0xff) shl 8) or (low.toInt() and 0xff)

    private fun batteryPercent(voltage: Double): Double {
        val voltagePoints = doubleArrayOf(3.40, 3.50, 3.68, 3.70, 3.73, 3.77, 3.79, 3.82, 3.87, 3.93, 3.96, 3.99)
        val percentPoints = doubleArrayOf(0.0, 5.0, 10.0, 15.0, 20.0, 30.0, 40.0, 50.0, 60.0, 75.0, 90.0, 100.0)
        if (voltage <= voltagePoints.first()) return percentPoints.first()
        if (voltage >= voltagePoints.last()) return percentPoints.last()

        for (index in 0 until voltagePoints.lastIndex) {
            if (voltage <= voltagePoints[index + 1]) {
                val ratio = (voltage - voltagePoints[index]) /
                    (voltagePoints[index + 1] - voltagePoints[index])
                return percentPoints[index] + ratio * (percentPoints[index + 1] - percentPoints[index])
            }
        }
        return 0.0
    }

    companion object {
        private const val FRAME_SIZE = 20
        private const val HEADER: Byte = 0x55
        private const val MOTION_PACKET: Byte = 0x61
        private const val REGISTER_PACKET: Byte = 0x71
        private const val BATTERY_REGISTER: Byte = 0x64
    }
}
