package dev.wmjump.sensor

class WitMotionPacketParser(
    private val clockNanos: () -> Long = System::nanoTime,
    outputRateHz: Int = DEFAULT_OUTPUT_RATE_HZ,
) {
    private var buffer = ByteArray(0)
    private var samplePeriodNanos = periodFor(outputRateHz)
    private var lastSampleTimestampNanos: Long? = null

    fun feed(bytes: ByteArray): List<SensorSample> {
        buffer += bytes
        val frames = mutableListOf<ByteArray>()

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
            frames += frame
        }

        if (frames.isEmpty()) return emptyList()

        val arrivalTimestamp = clockNanos()
        val timestamp = firstTimestampForBatch(arrivalTimestamp, frames.size)
        return frames.mapIndexed { index, frame ->
            parseMotionFrame(frame, timestamp + index * samplePeriodNanos)
        }.also {
            lastSampleTimestampNanos = it.last().timestampNanos
        }
    }

    fun reset() {
        buffer = ByteArray(0)
        lastSampleTimestampNanos = null
    }

    fun setOutputRate(hz: Int) {
        samplePeriodNanos = periodFor(hz)
        lastSampleTimestampNanos = null
    }

    private fun parseMotionFrame(frame: ByteArray, timestampNanos: Long): SensorSample {
        fun scaledShort(offset: Int, scale: Double): Double {
            val low = frame[offset].toInt() and 0xff
            val high = frame[offset + 1].toInt()
            val value = ((high shl 8) or low).toShort()
            return value.toDouble() / 32768.0 * scale
        }

        return SensorSample(
            timestampNanos = timestampNanos,
            accelerationG = Vector3(
                x = scaledShort(2, 16.0),
                y = scaledShort(4, 16.0),
                z = scaledShort(6, 16.0),
            ),
            angularVelocityDps = Vector3(
                x = scaledShort(8, 2000.0),
                y = scaledShort(10, 2000.0),
                z = scaledShort(12, 2000.0),
            ),
            angleDegrees = Vector3(
                x = scaledShort(14, 180.0),
                y = scaledShort(16, 180.0),
                z = scaledShort(18, 180.0),
            ),
            rawHex = frame.joinToString(" ") { "%02X".format(it.toInt() and 0xff) },
        )
    }

    private fun findFrameStart(bytes: ByteArray): Int {
        return (0 until bytes.lastIndex).firstOrNull { index ->
            bytes[index] == HEADER && bytes[index + 1] == MOTION_PACKET
        } ?: -1
    }

    private fun firstTimestampForBatch(arrivalTimestamp: Long, frameCount: Int): Long {
        val batchStartAtArrival = arrivalTimestamp - (frameCount - 1) * samplePeriodNanos
        val expectedNext = lastSampleTimestampNanos?.plus(samplePeriodNanos) ?: return batchStartAtArrival
        return if (batchStartAtArrival - expectedNext > samplePeriodNanos * GAP_TOLERANCE_SAMPLES) {
            batchStartAtArrival
        } else {
            expectedNext
        }
    }

    companion object {
        private const val FRAME_SIZE = 20
        private const val DEFAULT_OUTPUT_RATE_HZ = 200
        private const val GAP_TOLERANCE_SAMPLES = 4
        private const val HEADER: Byte = 0x55
        private const val MOTION_PACKET: Byte = 0x61

        private fun periodFor(hz: Int): Long {
            require(hz > 0) { "Output rate must be positive" }
            return 1_000_000_000L / hz
        }
    }
}
