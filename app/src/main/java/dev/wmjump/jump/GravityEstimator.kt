package dev.wmjump.jump

import dev.wmjump.sensor.SensorSample
import dev.wmjump.sensor.Vector3

class GravityEstimator(
    private val requiredSamples: Int = 200,
) {
    private var sum = Vector3()
    private var count = 0

    val progress: Double
        get() = (count.toDouble() / requiredSamples).coerceIn(0.0, 1.0)

    fun process(sample: SensorSample): Vector3? {
        val magnitude = sample.accelerationG.magnitude
        val stationary = magnitude in 0.92..1.08 && sample.angularVelocityDps.magnitude < 25.0
        if (!stationary) {
            reset()
            return null
        }

        sum = Vector3(
            x = sum.x + sample.accelerationG.x,
            y = sum.y + sample.accelerationG.y,
            z = sum.z + sample.accelerationG.z,
        )
        count += 1

        if (count < requiredSamples) return null
        val length = sum.magnitude
        return if (length > 0.0) {
            Vector3(sum.x / length, sum.y / length, sum.z / length)
        } else {
            null
        }
    }

    fun reset() {
        sum = Vector3()
        count = 0
    }
}
