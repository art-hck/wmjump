package dev.wmjump.jump

import dev.wmjump.sensor.SensorSample
import dev.wmjump.sensor.Vector3
import java.util.ArrayDeque
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

data class JumpDetectorConfig(
    val flightThresholdG: Double = 0.65,
    val takeoffThresholdG: Double = 2.20,
    val landingThresholdG: Double = 2.90,
    val minFlightMillis: Long = 180,
    val maxFlightMillis: Long = 900,
    val lowAccelerationMillis: Long = 20,
    val takeoffWindowMillis: Long = 200,
    val refractoryMillis: Long = 1_500,
)

data class DetectedJump(
    val detectedAtMillis: Long,
    val flightTimeMillis: Long,
    val heightCm: Double,
    val referenceHeightCm: Double? = null,
    val takeoffPeakG: Double = 0.0,
    val flightCoreMillis: Long = 0,
    val minimumAccelerationG: Double = 0.0,
    val landingAccelerationG: Double = 0.0,
)

enum class JumpDetectorPhase {
    NotCalibrated,
    Ready,
    Takeoff,
    Flight,
}

data class JumpDetectorTelemetry(
    val phase: JumpDetectorPhase = JumpDetectorPhase.NotCalibrated,
    val verticalAccelerationG: Double = 0.0,
    val accelerationMagnitudeG: Double = 0.0,
)

class JumpDetector(
    var config: JumpDetectorConfig = JumpDetectorConfig(),
) {
    private var gravityAxis: Vector3? = null
    private var recentTakeoffNanos: Long? = null
    private var lowAccelerationStartedNanos: Long? = null
    private var candidateStartedNanos: Long? = null
    private var lastJumpNanos: Long = Long.MIN_VALUE
    private val recentAcceleration = ArrayDeque<AccelerationPoint>()
    private var potentialCoreStartedNanos: Long? = null
    private var candidateCoreStartedNanos: Long? = null
    private var candidateLongestCoreMillis = 0L
    private var candidateMinimumAccelerationG = Double.POSITIVE_INFINITY
    private var candidateTakeoffPeakG = 0.0

    var telemetry: JumpDetectorTelemetry = JumpDetectorTelemetry()
        private set

    fun process(sample: SensorSample, wallClockMillis: Long = System.currentTimeMillis()): DetectedJump? {
        val magnitude = sample.accelerationG.magnitude
        val axis = gravityAxis ?: run {
            updateTelemetry(JumpDetectorPhase.NotCalibrated, 0.0, magnitude)
            return null
        }
        val verticalG = sample.verticalAccelerationG(axis)
        val candidate = candidateStartedNanos
        trackRecentAcceleration(sample.timestampNanos, magnitude)
        if (candidate == null) {
            potentialCoreStartedNanos = if (magnitude <= FLIGHT_CORE_THRESHOLD_G) {
                potentialCoreStartedNanos ?: sample.timestampNanos
            } else {
                null
            }
        } else {
            updateCandidateMetrics(sample.timestampNanos, magnitude)
        }

        if (magnitude >= config.takeoffThresholdG) {
            recentTakeoffNanos = sample.timestampNanos
        }

        if (candidate == null) {
            if (!outsideRefractory(sample.timestampNanos)) {
                updateTelemetry(JumpDetectorPhase.Ready, verticalG, magnitude)
                return null
            }
            val takeoff = recentTakeoffNanos ?: run {
                updateTelemetry(JumpDetectorPhase.Ready, verticalG, magnitude)
                return null
            }
            val withinTakeoffWindow = sample.timestampNanos - takeoff <= config.takeoffWindowMillis.toNanos()

            if (withinTakeoffWindow && magnitude <= config.flightThresholdG) {
                val lowStartedAt = lowAccelerationStartedNanos ?: sample.timestampNanos.also {
                    lowAccelerationStartedNanos = it
                }
                if (sample.timestampNanos - lowStartedAt >= config.lowAccelerationMillis.toNanos()) {
                    candidateStartedNanos = lowStartedAt
                    candidateCoreStartedNanos = potentialCoreStartedNanos
                    candidateMinimumAccelerationG = recentAcceleration
                        .filter { it.timestampNanos >= lowStartedAt }
                        .minOfOrNull { it.magnitudeG }
                        ?: magnitude
                    candidateTakeoffPeakG = recentAcceleration
                        .filter { it.timestampNanos >= takeoff - TAKEOFF_PEAK_WINDOW_MILLIS.toNanos() }
                        .maxOfOrNull { it.magnitudeG }
                        ?: magnitude
                    updateTelemetry(JumpDetectorPhase.Flight, verticalG, magnitude)
                    return null
                }
            } else {
                lowAccelerationStartedNanos = null
            }
            updateTelemetry(
                if (withinTakeoffWindow) JumpDetectorPhase.Takeoff else JumpDetectorPhase.Ready,
                verticalG,
                magnitude,
            )
            return null
        }

        updateTelemetry(JumpDetectorPhase.Flight, verticalG, magnitude)
        val flightMillis = (sample.timestampNanos - candidate) / 1_000_000
        if (flightMillis > config.maxFlightMillis) {
            resetCandidate()
            updateTelemetry(JumpDetectorPhase.Ready, verticalG, magnitude)
            return null
        }

        if (magnitude >= config.landingThresholdG) {
            val takeoffPeakG = candidateTakeoffPeakG
            val flightCoreMillis = candidateLongestCoreMillis
            val minimumAccelerationG = candidateMinimumAccelerationG
            resetCandidate()
            updateTelemetry(JumpDetectorPhase.Ready, verticalG, magnitude)
            if (flightMillis < config.minFlightMillis) return null

            lastJumpNanos = sample.timestampNanos
            val flightSeconds = flightMillis / 1000.0
            val heightCm = GRAVITY * flightSeconds * flightSeconds / 8.0 * 100.0
            return DetectedJump(
                detectedAtMillis = wallClockMillis,
                flightTimeMillis = flightMillis,
                heightCm = heightCm,
                takeoffPeakG = takeoffPeakG,
                flightCoreMillis = flightCoreMillis,
                minimumAccelerationG = minimumAccelerationG,
                landingAccelerationG = magnitude,
            )
        }

        return null
    }

    fun setGravityAxis(axis: Vector3) {
        val length = axis.magnitude
        require(length > 0.0) { "Gravity axis must be non-zero" }
        gravityAxis = Vector3(axis.x / length, axis.y / length, axis.z / length)
        reset()
    }

    fun reset() {
        resetCandidate()
        recentTakeoffNanos = null
        lastJumpNanos = Long.MIN_VALUE
        recentAcceleration.clear()
        potentialCoreStartedNanos = null
        telemetry = telemetry.copy(
            phase = if (gravityAxis == null) JumpDetectorPhase.NotCalibrated else JumpDetectorPhase.Ready,
        )
    }

    private fun resetCandidate() {
        candidateStartedNanos = null
        lowAccelerationStartedNanos = null
        candidateCoreStartedNanos = null
        candidateLongestCoreMillis = 0
        candidateMinimumAccelerationG = Double.POSITIVE_INFINITY
        candidateTakeoffPeakG = 0.0
    }

    private fun trackRecentAcceleration(timestampNanos: Long, magnitudeG: Double) {
        recentAcceleration.addLast(AccelerationPoint(timestampNanos, magnitudeG))
        val oldestAllowed = timestampNanos - TAKEOFF_PEAK_WINDOW_MILLIS.toNanos()
        while (recentAcceleration.firstOrNull()?.timestampNanos?.let { it < oldestAllowed } == true) {
            recentAcceleration.removeFirst()
        }
    }

    private fun updateCandidateMetrics(timestampNanos: Long, magnitudeG: Double) {
        candidateMinimumAccelerationG = min(candidateMinimumAccelerationG, magnitudeG)
        if (magnitudeG <= FLIGHT_CORE_THRESHOLD_G) {
            if (candidateCoreStartedNanos == null) candidateCoreStartedNanos = timestampNanos
        } else {
            candidateCoreStartedNanos?.let { coreStarted ->
                candidateLongestCoreMillis = maxOf(
                    candidateLongestCoreMillis,
                    (timestampNanos - coreStarted) / 1_000_000,
                )
            }
            candidateCoreStartedNanos = null
        }
    }

    private fun outsideRefractory(timestampNanos: Long): Boolean =
        lastJumpNanos == Long.MIN_VALUE || timestampNanos - lastJumpNanos >= config.refractoryMillis.toNanos()

    private fun updateTelemetry(phase: JumpDetectorPhase, verticalG: Double, magnitudeG: Double) {
        telemetry = JumpDetectorTelemetry(phase, verticalG, magnitudeG)
    }

    private fun Vector3.dot(other: Vector3): Double = x * other.x + y * other.y + z * other.z

    private fun SensorSample.verticalAccelerationG(fallbackAxis: Vector3): Double {
        val roll = Math.toRadians(angleDegrees.x)
        val pitch = Math.toRadians(angleDegrees.y)
        val currentGravityAxis = Vector3(
            x = -sin(pitch),
            y = sin(roll) * cos(pitch),
            z = cos(roll) * cos(pitch),
        )
        return accelerationG.dot(currentGravityAxis).takeIf { it.isFinite() }
            ?: accelerationG.dot(fallbackAxis)
    }

    private fun Long.toNanos(): Long = this * 1_000_000

    companion object {
        private const val GRAVITY = 9.80665
        private const val FLIGHT_CORE_THRESHOLD_G = 1.20
        private const val TAKEOFF_PEAK_WINDOW_MILLIS = 500L
    }

    private data class AccelerationPoint(
        val timestampNanos: Long,
        val magnitudeG: Double,
    )
}
