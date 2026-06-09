package dev.wmjump

import android.Manifest
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.wmjump.jump.ActivityLabel
import dev.wmjump.jump.CsvExporter
import dev.wmjump.jump.DiagnosticCsvExporter
import dev.wmjump.sensor.DiscoveredDevice
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.OutputStream

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private var controller: SensorSessionController? = null
    private var controllerStateJob: Job? = null
    private var bound = false

    private val _uiState = MutableStateFlow(AppUiState())
    val uiState: StateFlow<AppUiState> = _uiState.asStateFlow()

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val boundService = (service as? SensorForegroundService.LocalBinder)?.service ?: return
            controller = boundService.controller
            bound = true
            controllerStateJob?.cancel()
            controllerStateJob = viewModelScope.launch {
                boundService.controller.uiState.collect { state ->
                    _uiState.value = state
                }
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            controllerStateJob?.cancel()
            controllerStateJob = null
            controller = null
            bound = false
        }
    }

    init {
        val intent = Intent(application, SensorForegroundService::class.java)
        application.bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
    }

    fun hasBluetoothPermissions(): Boolean = controller?.hasBluetoothPermissions() ?: localBluetoothPermissions()

    fun startScan() = controller?.startScan() ?: Unit

    fun stopScan() = controller?.stopScan() ?: Unit

    fun connect(device: DiscoveredDevice) = controller?.connect(device) ?: Unit

    fun disconnect() = controller?.disconnect() ?: Unit

    fun connectRememberedSensor(): Boolean = controller?.connectRememberedSensor() ?: false

    fun forgetRememberedSensor() = controller?.forgetRememberedSensor() ?: Unit

    fun setOutputRate(hz: Int) = controller?.setOutputRate(hz) ?: Unit

    fun toggleRecording() = controller?.toggleRecording() ?: Unit

    fun setDeveloperModeEnabled(enabled: Boolean) = controller?.setDeveloperModeEnabled(enabled) ?: Unit

    fun setThemeMode(mode: AppThemeMode) = controller?.setThemeMode(mode) ?: Unit

    fun deleteTrainingSession(id: String) = controller?.deleteTrainingSession(id) ?: Unit

    fun deleteCurrentJump(detectedAtMillis: Long) = controller?.deleteCurrentJump(detectedAtMillis) ?: Unit

    fun setCurrentJumpReference(detectedAtMillis: Long, referenceHeightCm: Double?) =
        controller?.setCurrentJumpReference(detectedAtMillis, referenceHeightCm) ?: Unit

    fun deleteTrainingJump(sessionId: String, detectedAtMillis: Long) =
        controller?.deleteTrainingJump(sessionId, detectedAtMillis) ?: Unit

    fun setTrainingJumpReference(sessionId: String, detectedAtMillis: Long, referenceHeightCm: Double?) =
        controller?.setTrainingJumpReference(sessionId, detectedAtMillis, referenceHeightCm) ?: Unit

    fun updateFlightThreshold(value: Double) = controller?.updateFlightThreshold(value) ?: Unit

    fun updateLandingThreshold(value: Double) = controller?.updateLandingThreshold(value) ?: Unit

    fun updateMinFlightMillis(value: Long) = controller?.updateMinFlightMillis(value) ?: Unit

    fun restartGravityCalibration() = controller?.restartGravityCalibration() ?: Unit

    fun writeCsv(output: OutputStream) {
        controller?.writeCsv(output) ?: output.writer().use { it.write(CsvExporter.create(_uiState.value.jumps)) }
    }

    fun writeTrainingSessionCsv(id: String, output: OutputStream) {
        controller?.writeTrainingSessionCsv(id, output)
            ?: output.writer().use { it.write(CsvExporter.create(_uiState.value.trainingHistory.firstOrNull { session -> session.id == id }?.jumps.orEmpty())) }
    }

    fun toggleDiagnosticRecording() = controller?.toggleDiagnosticRecording() ?: Unit

    fun setDiagnosticLabel(label: ActivityLabel) = controller?.setDiagnosticLabel(label) ?: Unit

    fun clearDiagnosticRecording() = controller?.clearDiagnosticRecording() ?: Unit

    fun writeDiagnosticCsv(output: OutputStream) {
        controller?.writeDiagnosticCsv(output) ?: output.writer().use { it.write("${DiagnosticCsvExporter.HEADER}\n") }
    }

    override fun onCleared() {
        controllerStateJob?.cancel()
        if (bound) {
            getApplication<Application>().unbindService(serviceConnection)
            bound = false
        }
        controller = null
        super.onCleared()
    }

    private fun localBluetoothPermissions(): Boolean {
        val app = getApplication<Application>()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(app, Manifest.permission.BLUETOOTH_SCAN) ==
                PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(app, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        }
    }
}
