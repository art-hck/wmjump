package dev.wmjump

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import dev.wmjump.ui.WMJumpApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.OutputStream
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()
    private var pendingCsvWriter: ((OutputStream) -> Unit)? = null

    private val permissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        if (viewModel.hasBluetoothPermissions()) {
            if (!viewModel.connectRememberedSensor()) {
                viewModel.startScan()
            }
        }
    }

    private val csvLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        val writer = pendingCsvWriter
        if (uri != null && writer != null) {
            lifecycleScope.launch(Dispatchers.IO) {
                contentResolver.openOutputStream(uri)?.use(writer)
            }
        }
        pendingCsvWriter = null
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestNotificationPermission()
        setContent {
            WMJumpApp(
                viewModel = viewModel,
                onRequestBluetoothPermissions = { permissionsLauncher.launch(requiredPermissions()) },
                onExportTrainingCsv = { session ->
                    pendingCsvWriter = { output -> viewModel.writeTrainingSessionCsv(session.id, output) }
                    val timestamp = LocalDateTime.ofInstant(
                        java.time.Instant.ofEpochMilli(session.startedAtMillis),
                        java.time.ZoneId.systemDefault(),
                    ).format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmm"))
                    csvLauncher.launch("wmjump-training-$timestamp.csv")
                },
                onExportDiagnosticCsv = {
                    pendingCsvWriter = viewModel::writeDiagnosticCsv
                    val timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmm"))
                    csvLauncher.launch("wmjump-diagnostic-$timestamp.csv")
                },
            )
        }
    }

    private fun requestNotificationPermission() {
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun requiredPermissions(): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT,
            )
        } else {
            arrayOf(
                Manifest.permission.ACCESS_COARSE_LOCATION,
                Manifest.permission.ACCESS_FINE_LOCATION,
            )
        }
    }
}
