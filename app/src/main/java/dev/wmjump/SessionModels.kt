package dev.wmjump

import dev.wmjump.jump.ActivityLabel
import dev.wmjump.jump.DetectedJump
import dev.wmjump.jump.JumpDetectorConfig
import dev.wmjump.jump.JumpDetectorPhase
import dev.wmjump.sensor.DiscoveredDevice
import dev.wmjump.sensor.SensorBattery
import dev.wmjump.sensor.SensorConnectionState
import dev.wmjump.sensor.SensorSample

data class AppUiState(
    val connectionState: SensorConnectionState = SensorConnectionState.Idle,
    val devices: List<DiscoveredDevice> = emptyList(),
    val latestSample: SensorSample? = null,
    val packetCount: Long = 0,
    val actualOutputRateHz: Double = 0.0,
    val droppedPacketCount: Long = 0,
    val maxPacketGapMillis: Double = 0.0,
    val reconnectionCount: Int = 0,
    val recording: Boolean = false,
    val singleJumpArmed: Boolean = false,
    val jumps: List<DetectedJump> = emptyList(),
    val singleJump: DetectedJump? = null,
    val detectorConfig: JumpDetectorConfig = JumpDetectorConfig(),
    val requestedOutputRateHz: Int? = null,
    val diagnosticRecording: Boolean = false,
    val diagnosticLabel: ActivityLabel = ActivityLabel.Rest,
    val diagnosticSampleCount: Int = 0,
    val diagnosticDurationMillis: Long = 0,
    val hasDiagnosticData: Boolean = false,
    val gravityCalibrated: Boolean = false,
    val gravityCalibrationProgress: Double = 0.0,
    val detectorPhase: JumpDetectorPhase = JumpDetectorPhase.NotCalibrated,
    val verticalAccelerationG: Double = 0.0,
    val peakVerticalAccelerationG: Double = 0.0,
    val flightCandidateCount: Int = 0,
    val rememberedSensorName: String? = null,
    val rememberedSensorAddress: String? = null,
    val sensorBattery: SensorBattery? = null,
)
