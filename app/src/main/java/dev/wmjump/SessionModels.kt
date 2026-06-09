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
    val recordingStartedAtMillis: Long? = null,
    val jumps: List<DetectedJump> = emptyList(),
    val trainingHistory: List<TrainingSession> = emptyList(),
    val developerModeEnabled: Boolean = false,
    val themeMode: AppThemeMode = AppThemeMode.System,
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

enum class AppThemeMode {
    System,
    Dark,
    Light,
}

data class TrainingSession(
    val id: String,
    val startedAtMillis: Long,
    val endedAtMillis: Long,
    val jumps: List<DetectedJump>,
) {
    val durationMillis: Long
        get() = (endedAtMillis - startedAtMillis).coerceAtLeast(0)

    val bestHeightCm: Double?
        get() = jumps.maxOfOrNull { it.heightCm }

    val averageHeightCm: Double?
        get() = jumps.takeIf { it.isNotEmpty() }?.map { it.heightCm }?.average()
}
