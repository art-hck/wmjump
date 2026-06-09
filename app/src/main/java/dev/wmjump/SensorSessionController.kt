package dev.wmjump

import android.content.Context
import android.os.SystemClock
import dev.wmjump.jump.ActivityLabel
import dev.wmjump.jump.GravityEstimator
import dev.wmjump.jump.DetectedJump
import dev.wmjump.jump.JumpDetector
import dev.wmjump.jump.JumpDetectorConfig
import dev.wmjump.jump.JumpDetectorPhase
import dev.wmjump.sensor.DiscoveredDevice
import dev.wmjump.sensor.SensorConnectionState
import dev.wmjump.sensor.SensorSample
import dev.wmjump.sensor.WitMotionBleClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.io.OutputStream

class SensorSessionController(
    context: Context,
    private val scope: CoroutineScope,
    private val onForegroundModeChanged: (String?) -> Unit,
) {
    private val appContext = context.applicationContext
    private val preferences = appContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    private val sensorClient = WitMotionBleClient(appContext)
    private val detector = JumpDetector()
    private val gravityEstimator = GravityEstimator()
    private val canRestoreActiveSession = sensorClient.hasRequiredPermissions()
    private val sessionDirectory = File(appContext.filesDir, "sessions")
    private val diagnosticStore = DiagnosticFileStore(File(sessionDirectory, "diagnostic-current.csv"))
    private val jumpStore = JumpFileStore(File(sessionDirectory, "jumps-current.csv"))
    private val historyStore = TrainingHistoryStore(File(appContext.filesDir, "training-history"))
    private val restoredRecording = canRestoreActiveSession && preferences.getBoolean(KEY_RECORDING, false)
    private val restoredDiagnosticRecording =
        canRestoreActiveSession && preferences.getBoolean(KEY_DIAGNOSTIC_RECORDING, false)
    private val restoredHistory = historyStore.load()
    private val restoredJumps = jumpStore.load().sortedByDescending { it.detectedAtMillis }
    private val initialHistory = if (!restoredRecording && restoredHistory.isEmpty() && restoredJumps.isNotEmpty()) {
        historyStore.save(
            startedAtMillis = restoredJumps.minOf { it.detectedAtMillis },
            endedAtMillis = restoredJumps.maxOf { it.detectedAtMillis },
            jumps = restoredJumps,
        )
        historyStore.load()
    } else {
        restoredHistory
    }

    private var lastTelemetryUpdateNanos = 0L
    private var packetCount = 0L
    private var peakVerticalAccelerationG = 0.0
    private var flightCandidateCount = 0
    private var lastDetectorPhase = JumpDetectorPhase.NotCalibrated
    private var outputRateAppliedForConnection = false
    private var reconnectJob: Job? = null
    private var manualDisconnect = false
    private var connectionInProgress = false
    private var hasConnectedBefore = false
    private var previousConnectionState: SensorConnectionState = SensorConnectionState.Idle

    private val _uiState = MutableStateFlow(
        AppUiState(
            recording = restoredRecording,
            recordingStartedAtMillis = preferences.getLong(KEY_RECORDING_STARTED_AT, 0L).takeIf {
                restoredRecording && it > 0L
            },
            jumps = restoredJumps.ifEmpty {
                if (restoredRecording) emptyList() else initialHistory.firstOrNull()?.jumps.orEmpty()
            },
            trainingHistory = initialHistory,
            developerModeEnabled = restoredDiagnosticRecording || preferences.getBoolean(KEY_DEVELOPER_MODE, false),
            themeMode = preferences.getString(KEY_THEME_MODE, null)
                ?.let { saved -> AppThemeMode.entries.firstOrNull { it.name == saved } }
                ?: AppThemeMode.System,
            requestedOutputRateHz = preferences.getInt(KEY_OUTPUT_RATE_HZ, DEFAULT_OUTPUT_RATE_HZ),
            diagnosticRecording = restoredDiagnosticRecording,
            diagnosticLabel = preferences.getString(KEY_DIAGNOSTIC_LABEL, null)
                ?.let { saved -> ActivityLabel.entries.firstOrNull { it.csvValue == saved } }
                ?: ActivityLabel.Rest,
            diagnosticSampleCount = diagnosticStore.sampleCount,
            diagnosticDurationMillis = diagnosticStore.durationMillis,
            hasDiagnosticData = diagnosticStore.hasData,
            rememberedSensorName = preferences.getString(KEY_SENSOR_NAME, null),
            rememberedSensorAddress = preferences.getString(KEY_SENSOR_ADDRESS, null),
        ),
    )
    val uiState: StateFlow<AppUiState> = _uiState.asStateFlow()

    init {
        scope.launch {
            sensorClient.connectionState.collect(::handleConnectionState)
        }
        scope.launch {
            sensorClient.devices.collect { devices ->
                _uiState.update { it.copy(devices = devices) }
            }
        }
        scope.launch {
            sensorClient.battery.collect { battery ->
                _uiState.update { it.copy(sensorBattery = battery) }
            }
        }
        scope.launch {
            sensorClient.metrics.collect { metrics ->
                _uiState.update {
                    it.copy(
                        actualOutputRateHz = metrics.actualRateHz,
                        droppedPacketCount = metrics.droppedSamples,
                        maxPacketGapMillis = metrics.maxGapMillis,
                    )
                }
            }
        }
        scope.launch {
            sensorClient.samples.collect(::processSample)
        }
        scope.launch {
            connectRememberedSensorInternal()
        }
        if (!canRestoreActiveSession) persistSessionState()
        syncForegroundState()
    }

    fun hasBluetoothPermissions(): Boolean = sensorClient.hasRequiredPermissions()

    fun startScan() {
        scope.launch { sensorClient.startScan() }
    }

    fun stopScan() {
        scope.launch { sensorClient.stopScan() }
    }

    fun connect(device: DiscoveredDevice) {
        preferences.edit()
            .putString(KEY_SENSOR_NAME, device.name)
            .putString(KEY_SENSOR_ADDRESS, device.address)
            .apply()
        _uiState.update {
            it.copy(
                rememberedSensorName = device.name,
                rememberedSensorAddress = device.address,
            )
        }
        scope.launch {
            manualDisconnect = false
            connectionInProgress = true
            restartGravityCalibrationInternal()
            sensorClient.connect(device)
        }
    }

    fun disconnect() {
        scope.launch {
            manualDisconnect = true
            connectionInProgress = false
            reconnectJob?.cancel()
            sensorClient.disconnect()
        }
    }

    fun connectRememberedSensor(): Boolean {
        val state = _uiState.value
        if (!sensorClient.hasRequiredPermissions() || state.rememberedSensorAddress == null) return false
        scope.launch { connectRememberedSensorInternal() }
        return true
    }

    fun forgetRememberedSensor() {
        scope.launch {
            manualDisconnect = true
            reconnectJob?.cancel()
            sensorClient.disconnect()
            preferences.edit()
                .remove(KEY_SENSOR_NAME)
                .remove(KEY_SENSOR_ADDRESS)
                .apply()
            _uiState.update {
                it.copy(rememberedSensorName = null, rememberedSensorAddress = null)
            }
        }
    }

    fun setOutputRate(hz: Int) {
        scope.launch {
            if (sensorClient.setOutputRate(hz)) {
                preferences.edit().putInt(KEY_OUTPUT_RATE_HZ, hz).apply()
                outputRateAppliedForConnection = true
                _uiState.update { it.copy(requestedOutputRateHz = hz) }
            }
        }
    }

    fun toggleRecording() {
        scope.launch {
            val state = _uiState.value
            if (!state.recording && !state.gravityCalibrated) return@launch
            val now = System.currentTimeMillis()
            detector.reset()
            if (state.recording) {
                val startedAt = state.recordingStartedAtMillis
                    ?: state.jumps.minOfOrNull { it.detectedAtMillis }
                    ?: now
                val completed = historyStore.save(startedAt, now, state.jumps)
                jumpStore.clear()
                _uiState.update {
                    it.copy(
                        recording = false,
                        recordingStartedAtMillis = null,
                        trainingHistory = completed?.let { session ->
                            listOf(session) + it.trainingHistory.filterNot { saved -> saved.id == session.id }
                        } ?: it.trainingHistory,
                    )
                }
            } else {
                resetDetectorSessionTelemetry()
                jumpStore.clear()
                _uiState.update {
                    it.copy(
                        recording = true,
                        recordingStartedAtMillis = now,
                        jumps = emptyList(),
                        peakVerticalAccelerationG = 0.0,
                        flightCandidateCount = 0,
                    )
                }
            }
            persistSessionState()
            syncForegroundState()
        }
    }

    fun setDeveloperModeEnabled(enabled: Boolean) {
        if (!enabled && _uiState.value.diagnosticRecording) {
            diagnosticStore.closeSegment()
            _uiState.update { it.copy(diagnosticRecording = false) }
            persistSessionState()
            syncForegroundState()
        }
        preferences.edit().putBoolean(KEY_DEVELOPER_MODE, enabled).apply()
        _uiState.update { it.copy(developerModeEnabled = enabled) }
    }

    fun setThemeMode(mode: AppThemeMode) {
        preferences.edit().putString(KEY_THEME_MODE, mode.name).apply()
        _uiState.update { it.copy(themeMode = mode) }
    }

    fun deleteTrainingSession(id: String) {
        scope.launch {
            if (!historyStore.delete(id)) return@launch
            _uiState.update { state ->
                state.copy(trainingHistory = state.trainingHistory.filterNot { it.id == id })
            }
        }
    }

    fun deleteCurrentJump(detectedAtMillis: Long) {
        scope.launch {
            val state = _uiState.value
            if (state.recording) {
                val updatedJumps = state.jumps.filterNot { it.detectedAtMillis == detectedAtMillis }
                jumpStore.replaceAll(updatedJumps)
                _uiState.update { it.copy(jumps = updatedJumps) }
            } else {
                updateSavedJumpFromCurrentScreen(detectedAtMillis) { null }
            }
        }
    }

    fun setCurrentJumpReference(detectedAtMillis: Long, referenceHeightCm: Double?) {
        scope.launch {
            val state = _uiState.value
            if (state.recording) {
                val updatedJumps = state.jumps.map { jump ->
                    if (jump.detectedAtMillis == detectedAtMillis) {
                        jump.copy(referenceHeightCm = referenceHeightCm)
                    } else {
                        jump
                    }
                }
                jumpStore.replaceAll(updatedJumps)
                _uiState.update { it.copy(jumps = updatedJumps) }
            } else {
                updateSavedJumpFromCurrentScreen(detectedAtMillis) { jump ->
                    jump.copy(referenceHeightCm = referenceHeightCm)
                }
            }
        }
    }

    fun deleteTrainingJump(sessionId: String, detectedAtMillis: Long) {
        scope.launch {
            updateTrainingJumps(sessionId) { jumps ->
                jumps.filterNot { it.detectedAtMillis == detectedAtMillis }
            }
        }
    }

    fun setTrainingJumpReference(sessionId: String, detectedAtMillis: Long, referenceHeightCm: Double?) {
        scope.launch {
            updateTrainingJumps(sessionId) { jumps ->
                jumps.map { jump ->
                    if (jump.detectedAtMillis == detectedAtMillis) {
                        jump.copy(referenceHeightCm = referenceHeightCm)
                    } else {
                        jump
                    }
                }
            }
        }
    }

    fun updateFlightThreshold(value: Double) {
        updateDetectorConfig(_uiState.value.detectorConfig.copy(flightThresholdG = value))
    }

    fun updateLandingThreshold(value: Double) {
        updateDetectorConfig(_uiState.value.detectorConfig.copy(landingThresholdG = value))
    }

    fun updateMinFlightMillis(value: Long) {
        updateDetectorConfig(_uiState.value.detectorConfig.copy(minFlightMillis = value))
    }

    fun restartGravityCalibration() {
        scope.launch { restartGravityCalibrationInternal() }
    }

    fun writeCsv(output: OutputStream) = jumpStore.writeTo(output, _uiState.value.jumps)

    fun writeTrainingSessionCsv(id: String, output: OutputStream) {
        if (!historyStore.writeTo(id, output)) {
            output.writer().use { it.write("${dev.wmjump.jump.CsvExporter.HEADER}\n") }
        }
    }

    fun toggleDiagnosticRecording() {
        scope.launch {
            _uiState.update { state ->
                state.copy(diagnosticRecording = !state.diagnosticRecording)
            }
            if (!_uiState.value.diagnosticRecording) diagnosticStore.closeSegment()
            refreshDiagnosticState()
            persistSessionState()
            syncForegroundState()
        }
    }

    fun setDiagnosticLabel(label: ActivityLabel) {
        preferences.edit().putString(KEY_DIAGNOSTIC_LABEL, label.csvValue).apply()
        _uiState.update { it.copy(diagnosticLabel = label) }
    }

    fun clearDiagnosticRecording() {
        scope.launch {
            diagnosticStore.clear()
            _uiState.update {
                it.copy(
                    diagnosticRecording = false,
                    diagnosticSampleCount = 0,
                    diagnosticDurationMillis = 0,
                    hasDiagnosticData = false,
                )
            }
            persistSessionState()
            syncForegroundState()
        }
    }

    fun writeDiagnosticCsv(output: OutputStream) = diagnosticStore.writeTo(output)

    fun currentForegroundMode(): String? {
        val state = _uiState.value
        return when {
            state.recording && state.diagnosticRecording -> "Тренировка и диагностическая запись"
            state.recording -> "Запись тренировки"
            state.diagnosticRecording -> "Диагностическая запись"
            else -> null
        }
    }

    fun close() {
        reconnectJob?.cancel()
        diagnosticStore.close()
        jumpStore.close()
        sensorClient.stopScan()
        sensorClient.disconnect()
    }

    private suspend fun handleConnectionState(connection: SensorConnectionState) {
        val wasConnected = previousConnectionState is SensorConnectionState.Connected
        previousConnectionState = connection
        _uiState.update { it.copy(connectionState = connection) }

        when (connection) {
            is SensorConnectionState.Connected -> {
                if (hasConnectedBefore && !wasConnected) {
                    _uiState.update { it.copy(reconnectionCount = it.reconnectionCount + 1) }
                }
                hasConnectedBefore = true
                connectionInProgress = false
                reconnectJob?.cancel()
                if (!outputRateAppliedForConnection) {
                    outputRateAppliedForConnection = sensorClient.setOutputRate(
                        _uiState.value.requestedOutputRateHz ?: DEFAULT_OUTPUT_RATE_HZ,
                    )
                }
            }

            is SensorConnectionState.Connecting -> {
                connectionInProgress = true
                outputRateAppliedForConnection = false
            }

            SensorConnectionState.Scanning -> Unit

            SensorConnectionState.Idle,
            is SensorConnectionState.Error,
            -> {
                if (wasConnected) restartGravityCalibrationInternal()
                connectionInProgress = false
                outputRateAppliedForConnection = false
                scheduleReconnectIfNeeded()
            }
        }
    }

    private fun scheduleReconnectIfNeeded() {
        if (manualDisconnect || connectionInProgress || currentForegroundMode() == null) return
        if (_uiState.value.rememberedSensorAddress == null || !sensorClient.hasRequiredPermissions()) return
        if (reconnectJob?.isActive == true) return
        reconnectJob = scope.launch {
            delay(RECONNECT_DELAY_MILLIS)
            connectRememberedSensorInternal()
        }
    }

    private fun connectRememberedSensorInternal() {
        if (!sensorClient.hasRequiredPermissions() || connectionInProgress) return
        val state = _uiState.value
        val address = state.rememberedSensorAddress ?: return
        val name = state.rememberedSensorName ?: address
        manualDisconnect = false
        connectionInProgress = true
        restartGravityCalibrationInternal()
        sensorClient.connect(DiscoveredDevice(name = name, address = address, rssi = 0))
    }

    private fun updateDetectorConfig(config: JumpDetectorConfig) {
        scope.launch {
            detector.config = config
            detector.reset()
            _uiState.update { it.copy(detectorConfig = config) }
        }
    }

    private fun processSample(sample: SensorSample) {
        packetCount += 1
        val state = _uiState.value
        processGravityCalibration(sample, state)
        recordDiagnosticSample(sample, state)
        val jump = detector.process(sample)
        val detectorTelemetry = detector.telemetry
        if (state.recording) {
            peakVerticalAccelerationG = maxOf(peakVerticalAccelerationG, detectorTelemetry.verticalAccelerationG)
            if (
                detectorTelemetry.phase == JumpDetectorPhase.Flight &&
                lastDetectorPhase != JumpDetectorPhase.Flight
            ) {
                flightCandidateCount += 1
            }
        }
        lastDetectorPhase = detectorTelemetry.phase
        val now = SystemClock.elapsedRealtimeNanos()
        val shouldUpdateTelemetry = now - lastTelemetryUpdateNanos >= TELEMETRY_UPDATE_INTERVAL_NANOS

        if (jump != null && state.recording) {
            jumpStore.append(jump)
            _uiState.update {
                it.copy(jumps = listOf(jump) + it.jumps)
            }
        }

        if (shouldUpdateTelemetry) {
            lastTelemetryUpdateNanos = now
            _uiState.update {
                it.copy(
                    latestSample = sample,
                    packetCount = packetCount,
                    diagnosticSampleCount = diagnosticStore.sampleCount,
                    diagnosticDurationMillis = diagnosticStore.durationMillis,
                    hasDiagnosticData = diagnosticStore.hasData,
                    detectorPhase = detectorTelemetry.phase,
                    verticalAccelerationG = detectorTelemetry.verticalAccelerationG,
                    peakVerticalAccelerationG = peakVerticalAccelerationG,
                    flightCandidateCount = flightCandidateCount,
                )
            }
        }
    }

    private fun processGravityCalibration(sample: SensorSample, state: AppUiState) {
        if (state.gravityCalibrated) return
        val axis = gravityEstimator.process(sample)
        if (axis != null) {
            detector.setGravityAxis(axis)
            _uiState.update { it.copy(gravityCalibrated = true, gravityCalibrationProgress = 1.0) }
        } else if (packetCount % 10L == 0L) {
            _uiState.update { it.copy(gravityCalibrationProgress = gravityEstimator.progress) }
        }
    }

    private fun recordDiagnosticSample(sample: SensorSample, state: AppUiState) {
        if (!state.diagnosticRecording) return
        diagnosticStore.append(sample, state.diagnosticLabel, System.currentTimeMillis())
    }

    private fun restartGravityCalibrationInternal() {
        gravityEstimator.reset()
        detector.reset()
        _uiState.update {
            it.copy(gravityCalibrated = false, gravityCalibrationProgress = 0.0)
        }
    }

    private fun resetDetectorSessionTelemetry() {
        peakVerticalAccelerationG = 0.0
        flightCandidateCount = 0
        lastDetectorPhase = detector.telemetry.phase
    }

    private fun refreshDiagnosticState() {
        _uiState.update {
            it.copy(
                diagnosticSampleCount = diagnosticStore.sampleCount,
                diagnosticDurationMillis = diagnosticStore.durationMillis,
                hasDiagnosticData = diagnosticStore.hasData,
            )
        }
    }

    private fun updateSavedJumpFromCurrentScreen(
        detectedAtMillis: Long,
        transform: (DetectedJump) -> DetectedJump?,
    ) {
        val session = _uiState.value.trainingHistory.firstOrNull { history ->
            history.jumps.any { it.detectedAtMillis == detectedAtMillis }
        } ?: return
        updateTrainingJumps(session.id) { jumps ->
            jumps.mapNotNull { jump ->
                if (jump.detectedAtMillis == detectedAtMillis) transform(jump) else jump
            }
        }
    }

    private fun updateTrainingJumps(
        sessionId: String,
        transform: (List<DetectedJump>) -> List<DetectedJump>,
    ) {
        val state = _uiState.value
        val session = state.trainingHistory.firstOrNull { it.id == sessionId } ?: return
        val updatedJumps = transform(session.jumps)
        val updatedSession = historyStore.updateJumps(sessionId, updatedJumps)
        val currentShowsSession = !state.recording && state.jumps.any { currentJump ->
            session.jumps.any { it.detectedAtMillis == currentJump.detectedAtMillis }
        }
        if (currentShowsSession) jumpStore.replaceAll(updatedJumps)
        _uiState.update { current ->
            val updatedHistory = if (updatedSession == null) {
                current.trainingHistory.filterNot { it.id == sessionId }
            } else {
                current.trainingHistory.map { saved ->
                    if (saved.id == sessionId) updatedSession else saved
                }
            }
            current.copy(
                jumps = if (currentShowsSession) updatedJumps else current.jumps,
                trainingHistory = updatedHistory,
            )
        }
    }

    private fun persistSessionState() {
        val state = _uiState.value
        val editor = preferences.edit()
            .putBoolean(KEY_RECORDING, state.recording)
            .putBoolean(KEY_DIAGNOSTIC_RECORDING, state.diagnosticRecording)
        state.recordingStartedAtMillis?.let {
            editor.putLong(KEY_RECORDING_STARTED_AT, it)
        } ?: editor.remove(KEY_RECORDING_STARTED_AT)
        editor.apply()
    }

    private fun syncForegroundState() {
        onForegroundModeChanged(currentForegroundMode())
    }

    companion object {
        private const val PREFERENCES_NAME = "wmjump_settings"
        private const val KEY_SENSOR_NAME = "sensor_name"
        private const val KEY_SENSOR_ADDRESS = "sensor_address"
        private const val KEY_OUTPUT_RATE_HZ = "output_rate_hz"
        private const val KEY_RECORDING = "recording"
        private const val KEY_RECORDING_STARTED_AT = "recording_started_at"
        private const val KEY_DIAGNOSTIC_RECORDING = "diagnostic_recording"
        private const val KEY_DIAGNOSTIC_LABEL = "diagnostic_label"
        private const val KEY_DEVELOPER_MODE = "developer_mode"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val DEFAULT_OUTPUT_RATE_HZ = 200
        private const val TELEMETRY_UPDATE_INTERVAL_NANOS = 50_000_000L
        private const val RECONNECT_DELAY_MILLIS = 3_000L
    }
}
