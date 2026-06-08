package dev.wmjump.jump

import dev.wmjump.sensor.SensorSample
import dev.wmjump.sensor.Vector3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GravityEstimatorTest {
    @Test
    fun returnsNormalizedAverageAfterStationarySamples() {
        val estimator = GravityEstimator(requiredSamples = 3)

        assertNull(estimator.process(sample(acceleration = Vector3(x = -0.88, z = 0.48))))
        assertNull(estimator.process(sample(acceleration = Vector3(x = -0.88, z = 0.48))))
        val axis = estimator.process(sample(acceleration = Vector3(x = -0.88, z = 0.48)))

        requireNotNull(axis)
        assertEquals(1.0, axis.magnitude, 0.000001)
        assertEquals(-0.8779, axis.x, 0.001)
        assertEquals(0.4789, axis.z, 0.001)
    }

    @Test
    fun movementRestartsCalibration() {
        val estimator = GravityEstimator(requiredSamples = 3)

        assertNull(estimator.process(sample(acceleration = Vector3(z = 1.0))))
        assertNull(
            estimator.process(
                sample(
                    acceleration = Vector3(z = 1.0),
                    angularVelocity = Vector3(x = 30.0),
                ),
            ),
        )

        assertEquals(0.0, estimator.progress, 0.0)
    }

    private fun sample(
        acceleration: Vector3,
        angularVelocity: Vector3 = Vector3(),
    ) = SensorSample(
        timestampNanos = 0,
        accelerationG = acceleration,
        angularVelocityDps = angularVelocity,
        angleDegrees = Vector3(),
        rawHex = "",
    )
}
