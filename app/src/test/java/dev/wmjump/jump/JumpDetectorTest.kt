package dev.wmjump.jump

import dev.wmjump.sensor.SensorSample
import dev.wmjump.sensor.Vector3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JumpDetectorTest {
    @Test
    fun detectsTakeoffFlightAndLanding() {
        val detector = calibratedDetector()

        assertNull(detector.process(sample(0, z = 1.0)))
        assertNull(detector.process(sample(100, z = 2.3)))
        assertNull(detector.process(sample(150, z = 0.1)))
        assertNull(detector.process(sample(175, z = 0.2)))
        val jump = detector.process(sample(500, z = 3.1), wallClockMillis = 1234)

        requireNotNull(jump)
        assertEquals(1234, jump.detectedAtMillis)
        assertEquals(350, jump.flightTimeMillis)
        assertTrue(jump.heightCm in 14.0..16.0)
        assertEquals(2.3, jump.takeoffPeakG, 0.001)
        assertEquals(350, jump.flightCoreMillis)
        assertEquals(0.1, jump.minimumAccelerationG, 0.001)
        assertEquals(3.1, jump.landingAccelerationG, 0.001)
    }

    @Test
    fun ignoresLateralImpactWithoutFlight() {
        val detector = calibratedDetector()

        assertNull(detector.process(sample(100, x = 4.0, z = 0.5)))
        assertNull(detector.process(sample(150, z = 1.0)))
        assertNull(detector.process(sample(500, z = 1.0)))
    }

    @Test
    fun rejectsShortStepLikeImpulse() {
        val detector = calibratedDetector()

        assertNull(detector.process(sample(0, z = 2.3)))
        assertNull(detector.process(sample(20, z = 0.2)))
        assertNull(detector.process(sample(45, z = 0.2)))
        assertNull(detector.process(sample(160, z = 3.1)))
        assertNull(detector.process(sample(500, z = 3.1)))
    }

    @Test
    fun ignoresSamplesUntilGravityAxisIsSet() {
        val detector = JumpDetector()

        assertNull(detector.process(sample(0, z = 2.3)))
        assertEquals(JumpDetectorPhase.NotCalibrated, detector.telemetry.phase)
        assertNull(detector.process(sample(20, z = 0.2)))
        assertNull(detector.process(sample(250, z = 3.1)))
    }

    @Test
    fun exposesTakeoffAndFlightPhases() {
        val detector = calibratedDetector()

        assertNull(detector.process(sample(100, z = 2.3)))
        assertEquals(JumpDetectorPhase.Takeoff, detector.telemetry.phase)
        assertNull(detector.process(sample(150, z = 0.2)))
        assertEquals(JumpDetectorPhase.Takeoff, detector.telemetry.phase)
        assertNull(detector.process(sample(175, z = 0.2)))
        assertEquals(JumpDetectorPhase.Flight, detector.telemetry.phase)
    }

    @Test
    fun ignoresPreparatoryUnweightingBeforeStrongTakeoff() {
        val detector = calibratedDetector()

        assertNull(detector.process(sample(100, z = 1.5)))
        assertNull(detector.process(sample(150, z = 0.2)))
        assertNull(detector.process(sample(175, z = 0.2)))
        assertEquals(JumpDetectorPhase.Ready, detector.telemetry.phase)

        assertNull(detector.process(sample(300, z = 2.3)))
        assertNull(detector.process(sample(350, z = 0.2)))
        assertNull(detector.process(sample(375, z = 0.2)))
        val jump = detector.process(sample(700, z = 3.1))

        requireNotNull(jump)
        assertEquals(350, jump.flightTimeMillis)
    }

    @Test
    fun detectsJumpWhenSensorRotates() {
        val detector = calibratedDetector()
        val rotated = Vector3(y = -90.0)

        assertNull(detector.process(sample(100, x = 2.3, z = 0.0, angle = rotated)))
        assertNull(detector.process(sample(150, x = 0.2, z = 0.0, angle = rotated)))
        assertNull(detector.process(sample(175, x = 0.2, z = 0.0, angle = rotated)))
        val jump = detector.process(sample(500, x = 3.1, z = 0.0, angle = rotated))

        requireNotNull(jump)
        assertEquals(350, jump.flightTimeMillis)
    }

    private fun calibratedDetector() = JumpDetector().apply {
        setGravityAxis(Vector3(z = 1.0))
    }

    private fun sample(
        timestampMillis: Long,
        x: Double = 0.0,
        z: Double,
        angle: Vector3 = Vector3(),
    ) = SensorSample(
        timestampNanos = timestampMillis * 1_000_000,
        accelerationG = Vector3(x = x, z = z),
        angularVelocityDps = Vector3(),
        angleDegrees = angle,
        rawHex = "",
    )
}
