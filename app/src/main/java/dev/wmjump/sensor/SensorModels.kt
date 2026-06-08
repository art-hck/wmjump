package dev.wmjump.sensor

import kotlin.math.sqrt

data class Vector3(
    val x: Double = 0.0,
    val y: Double = 0.0,
    val z: Double = 0.0,
) {
    val magnitude: Double
        get() = sqrt(x * x + y * y + z * z)
}

data class SensorSample(
    val timestampNanos: Long,
    val accelerationG: Vector3,
    val angularVelocityDps: Vector3,
    val angleDegrees: Vector3,
    val rawHex: String,
)

data class DiscoveredDevice(
    val name: String,
    val address: String,
    val rssi: Int,
)

data class SensorBattery(
    val percent: Int,
    val voltage: Double,
)

data class SensorTransportMetrics(
    val actualRateHz: Double = 0.0,
    val droppedSamples: Long = 0,
    val maxGapMillis: Double = 0.0,
)

sealed interface SensorConnectionState {
    data object Idle : SensorConnectionState
    data object Scanning : SensorConnectionState
    data class Connecting(val deviceName: String) : SensorConnectionState
    data class Connected(val deviceName: String) : SensorConnectionState
    data class Error(val message: String) : SensorConnectionState
}
