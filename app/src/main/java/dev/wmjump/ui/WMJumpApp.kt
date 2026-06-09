package dev.wmjump.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.KeyboardDoubleArrowUp
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.SettingsBrightness
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.wmjump.AppUiState
import dev.wmjump.AppThemeMode
import dev.wmjump.BuildConfig
import dev.wmjump.MainViewModel
import dev.wmjump.TrainingSession
import dev.wmjump.jump.ActivityLabel
import dev.wmjump.jump.DetectedJump
import dev.wmjump.jump.JumpDetectorPhase
import dev.wmjump.sensor.DiscoveredDevice
import dev.wmjump.sensor.SensorConnectionState
import dev.wmjump.sensor.Vector3
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt

private enum class AppTab(val label: String) {
    Workout("Тренировка"),
    History("История"),
    Diagnostics("Диагностика"),
}

private enum class SettingsPage {
    Sensor,
    Telemetry,
}

private val LightColors = lightColorScheme(
    primary = Color(0xFF1C5D99),
    onPrimary = Color.White,
    secondary = Color(0xFF2D6A4F),
    tertiary = Color(0xFF9A5B13),
    surface = Color(0xFFF7F8FA),
    surfaceVariant = Color(0xFFE8EDF2),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF9CCAFF),
    secondary = Color(0xFF89D5B0),
    tertiary = Color(0xFFFFB86B),
    surface = Color(0xFF14171A),
    surfaceVariant = Color(0xFF252A2F),
)

@Composable
fun WMJumpApp(
    viewModel: MainViewModel,
    onRequestBluetoothPermissions: () -> Unit,
    onExportTrainingCsv: (TrainingSession) -> Unit,
    onExportDiagnosticCsv: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var selectedTab by rememberSaveable { mutableStateOf(AppTab.Workout) }
    var selectedTrainingId by rememberSaveable { mutableStateOf<String?>(null) }
    var settingsPage by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    val selectedTraining = state.trainingHistory.firstOrNull { it.id == selectedTrainingId }
    val tabs = if (state.developerModeEnabled) AppTab.entries else AppTab.entries.filterNot { it == AppTab.Diagnostics }
    val nestedScreen = selectedTraining != null || settingsPage != null
    val useDarkTheme = when (state.themeMode) {
        AppThemeMode.System -> isSystemInDarkTheme()
        AppThemeMode.Dark -> true
        AppThemeMode.Light -> false
    }

    fun navigateBack() {
        when {
            settingsPage != null -> settingsPage = null
            selectedTraining != null -> selectedTrainingId = null
        }
    }

    BackHandler(enabled = nestedScreen, onBack = ::navigateBack)

    MaterialTheme(colorScheme = if (useDarkTheme) DarkColors else LightColors) {
        Scaffold(
            bottomBar = {
                if (!nestedScreen) {
                    NavigationBar {
                        tabs.forEach { tab ->
                            NavigationBarItem(
                                selected = selectedTab == tab,
                                onClick = {
                                    selectedTab = tab
                                    selectedTrainingId = null
                                },
                                icon = {
                                    Icon(
                                        imageVector = tabIcon(tab),
                                        contentDescription = null,
                                    )
                                },
                                label = { Text(tab.label) },
                            )
                        }
                    }
                }
            },
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            ) {
                AppHeader(
                    title = when {
                        settingsPage == SettingsPage.Sensor -> "Датчик"
                        settingsPage == SettingsPage.Telemetry -> "Телеметрия"
                        selectedTraining != null -> "Тренировка"
                        else -> selectedTab.label
                    },
                    connectionState = state.connectionState,
                    batteryPercent = state.sensorBattery?.percent,
                    onBack = if (nestedScreen) {
                        ::navigateBack
                    } else {
                        null
                    },
                    onOpenSensor = {
                        settingsPage = SettingsPage.Sensor
                    },
                    themeMode = state.themeMode,
                    developerModeEnabled = state.developerModeEnabled,
                    onThemeModeChange = viewModel::setThemeMode,
                    onDeveloperModeChange = { enabled ->
                        viewModel.setDeveloperModeEnabled(enabled)
                        if (!enabled && selectedTab == AppTab.Diagnostics) selectedTab = AppTab.Workout
                        if (!enabled && settingsPage == SettingsPage.Telemetry) settingsPage = null
                    },
                    onOpenTelemetry = { settingsPage = SettingsPage.Telemetry },
                )
                when {
                    settingsPage != null -> when (settingsPage) {
                        SettingsPage.Sensor -> SensorConnectionScreen(
                            state = state,
                            hasPermissions = viewModel.hasBluetoothPermissions(),
                            onRequestPermissions = onRequestBluetoothPermissions,
                            onScan = viewModel::startScan,
                            onStopScan = viewModel::stopScan,
                            onConnect = viewModel::connect,
                            onConnectRemembered = viewModel::connectRememberedSensor,
                            onDisconnect = viewModel::disconnect,
                            onForgetRemembered = viewModel::forgetRememberedSensor,
                            onSetOutputRate = viewModel::setOutputRate,
                        )

                        SettingsPage.Telemetry -> DeveloperTelemetryScreen(state)
                        null -> Unit
                    }

                    else -> when (selectedTab) {
                    AppTab.Workout -> WorkoutScreen(
                        state = state,
                        onToggleRecording = viewModel::toggleRecording,
                        onSetJumpReference = viewModel::setCurrentJumpReference,
                        onDeleteJump = viewModel::deleteCurrentJump,
                    )

                    AppTab.History -> if (selectedTraining == null) {
                        HistoryScreen(
                            sessions = state.trainingHistory,
                            onOpenSession = { selectedTrainingId = it.id },
                            onExportSession = onExportTrainingCsv,
                            onDeleteSession = viewModel::deleteTrainingSession,
                            onOpenWorkout = { selectedTab = AppTab.Workout },
                        )
                    } else {
                        HistoryDetailScreen(
                            session = selectedTraining,
                            onExport = { onExportTrainingCsv(selectedTraining) },
                            onDelete = {
                                viewModel.deleteTrainingSession(selectedTraining.id)
                                selectedTrainingId = null
                            },
                            onSetJumpReference = { jumpId, referenceHeightCm ->
                                viewModel.setTrainingJumpReference(
                                    selectedTraining.id,
                                    jumpId,
                                    referenceHeightCm,
                                )
                            },
                            onDeleteJump = { jumpId ->
                                viewModel.deleteTrainingJump(selectedTraining.id, jumpId)
                            },
                        )
                    }

                    AppTab.Diagnostics -> CalibrationScreen(
                            state = state,
                            onRestartGravityCalibration = viewModel::restartGravityCalibration,
                            onFlightThresholdChange = viewModel::updateFlightThreshold,
                            onLandingThresholdChange = viewModel::updateLandingThreshold,
                            onMinFlightChange = viewModel::updateMinFlightMillis,
                            onToggleDiagnosticRecording = viewModel::toggleDiagnosticRecording,
                            onDiagnosticLabelChange = viewModel::setDiagnosticLabel,
                            onClearDiagnosticRecording = viewModel::clearDiagnosticRecording,
                            onExportDiagnosticCsv = onExportDiagnosticCsv,
                        )
                }
                }
            }
        }
    }
}

@Composable
private fun AppHeader(
    title: String,
    connectionState: SensorConnectionState,
    batteryPercent: Int?,
    onBack: (() -> Unit)?,
    onOpenSensor: () -> Unit,
    themeMode: AppThemeMode,
    developerModeEnabled: Boolean,
    onThemeModeChange: (AppThemeMode) -> Unit,
    onDeveloperModeChange: (Boolean) -> Unit,
    onOpenTelemetry: () -> Unit,
) {
    val statusText = if (connectionState is SensorConnectionState.Connected) {
        batteryPercent?.let { "Подключён $it%" } ?: "Подключён"
    } else {
        connectionLabel(connectionState)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = if (onBack != null) 4.dp else 20.dp,
                end = 8.dp,
                top = 14.dp,
                bottom = 14.dp,
            ),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                }
            }
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        AppOverflowMenu(
            connectionState = connectionState,
            statusText = statusText,
            onOpenSensor = onOpenSensor,
            themeMode = themeMode,
            developerModeEnabled = developerModeEnabled,
            onThemeModeChange = onThemeModeChange,
            onDeveloperModeChange = onDeveloperModeChange,
            onOpenTelemetry = onOpenTelemetry,
        )
    }
    HorizontalDivider()
}

@Composable
private fun AppOverflowMenu(
    connectionState: SensorConnectionState,
    statusText: String,
    onOpenSensor: () -> Unit,
    themeMode: AppThemeMode,
    developerModeEnabled: Boolean,
    onThemeModeChange: (AppThemeMode) -> Unit,
    onDeveloperModeChange: (Boolean) -> Unit,
    onOpenTelemetry: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    var versionTapCount by rememberSaveable { mutableStateOf(0) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Default.MoreVert, contentDescription = "Меню приложения")
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.width(280.dp),
        ) {
            DropdownMenuItem(
                text = {
                    Text(
                        statusText,
                        color = connectionColor(connectionState),
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                leadingIcon = {
                    Icon(
                        Icons.Default.Bluetooth,
                        contentDescription = null,
                        tint = connectionColor(connectionState),
                    )
                },
                trailingIcon = {
                    Icon(Icons.Default.ChevronRight, contentDescription = null)
                },
                onClick = {
                    expanded = false
                    onOpenSensor()
                },
            )
            HorizontalDivider()
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "Тема",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ThemeIconSelector(
                    selected = themeMode,
                    onSelect = onThemeModeChange,
                )
            }
            if (developerModeEnabled) {
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text("Телеметрия датчика") },
                    leadingIcon = { Icon(Icons.Default.Sensors, contentDescription = null) },
                    onClick = {
                        expanded = false
                        onOpenTelemetry()
                    },
                )
            }
            HorizontalDivider()
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clickable {
                        if (versionTapCount >= 6) {
                            versionTapCount = 0
                            onDeveloperModeChange(!developerModeEnabled)
                        } else {
                            versionTapCount += 1
                        }
                    }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "Версия ${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ThemeIconSelector(
    selected: AppThemeMode,
    onSelect: (AppThemeMode) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .background(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(8.dp),
            )
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        listOf(AppThemeMode.System, AppThemeMode.Light, AppThemeMode.Dark).forEach { mode ->
            val isSelected = mode == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .background(
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            Color.Transparent
                        },
                        shape = RoundedCornerShape(6.dp),
                    )
                    .selectable(
                        selected = isSelected,
                        role = Role.RadioButton,
                        onClick = { onSelect(mode) },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = themeModeIcon(mode),
                    modifier = Modifier.size(20.dp),
                    contentDescription = if (isSelected) {
                        "${themeModeLabel(mode)}, выбрана"
                    } else {
                        themeModeLabel(mode)
                    },
                    tint = if (isSelected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
    }
}

private fun themeModeIcon(mode: AppThemeMode): ImageVector = when (mode) {
    AppThemeMode.System -> Icons.Default.SettingsBrightness
    AppThemeMode.Dark -> Icons.Default.DarkMode
    AppThemeMode.Light -> Icons.Default.LightMode
}

@Composable
private fun WorkoutScreen(
    state: AppUiState,
    onToggleRecording: () -> Unit,
    onSetJumpReference: (Long, Double?) -> Unit,
    onDeleteJump: (Long) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            Button(
                onClick = onToggleRecording,
                enabled = state.recording ||
                    (state.connectionState is SensorConnectionState.Connected && state.gravityCalibrated),
                colors = if (state.recording) {
                    ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                } else {
                    ButtonDefaults.buttonColors(
                        disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(workoutButtonLabel(state))
            }
        }

        item {
            StatsRow(state)
        }

        if (state.jumps.isNotEmpty()) {
            item {
                val startedAtMillis = state.recordingStartedAtMillis
                    ?: state.jumps.minOf { it.detectedAtMillis }
                val latestJumpMillis = state.jumps.maxOf { it.detectedAtMillis }
                val elapsedMillis = if (state.recording) {
                    maxOf(System.currentTimeMillis(), latestJumpMillis) - startedAtMillis
                } else {
                    latestJumpMillis - startedAtMillis
                }
                HorizontalDivider()
                JumpHeightChart(
                    jumps = state.jumps,
                    startedAtMillis = startedAtMillis,
                    durationMillis = elapsedMillis,
                )
                HorizontalDivider()
            }
        }

        if (state.jumps.isEmpty()) {
            item {
                HorizontalDivider()
                Spacer(Modifier.height(16.dp))
                Text(
                    "Нет записанных прыжков",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            items(state.jumps) { jump ->
                JumpRow(
                    jump = jump,
                    onSetReference = { onSetJumpReference(jump.detectedAtMillis, it) },
                    onDelete = { onDeleteJump(jump.detectedAtMillis) },
                )
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun HistoryScreen(
    sessions: List<TrainingSession>,
    onOpenSession: (TrainingSession) -> Unit,
    onExportSession: (TrainingSession) -> Unit,
    onDeleteSession: (String) -> Unit,
    onOpenWorkout: () -> Unit,
) {
    var pendingDelete by remember { mutableStateOf<TrainingSession?>(null) }
    pendingDelete?.let { session ->
        DeleteTrainingDialog(
            onDismiss = { pendingDelete = null },
            onConfirm = {
                onDeleteSession(session.id)
                pendingDelete = null
            },
        )
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (sessions.isEmpty()) {
            item {
                EmptyHistory(onOpenWorkout)
            }
        } else {
            item {
                HistorySummary(sessions)
                Spacer(Modifier.height(10.dp))
                HorizontalDivider()
            }
            items(sessions, key = { it.id }) { session ->
                TrainingSessionCard(
                    session = session,
                    onOpenSession = onOpenSession,
                    onExport = { onExportSession(session) },
                    onDelete = { pendingDelete = session },
                )
            }
        }
    }
}

@Composable
private fun HistorySummary(sessions: List<TrainingSession>) {
    val jumpCount = sessions.sumOf { it.jumps.size }
    val best = sessions.mapNotNull { it.bestHeightCm }.maxOrNull()
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Stat("Тренировок", sessions.size.toString(), Modifier.weight(1f))
        Stat("Прыжков", jumpCount.toString(), Modifier.weight(1f))
        Stat("Лучший", best?.let { "${format(it, 1)} см" } ?: "—", Modifier.weight(1f))
    }
}

@Composable
private fun EmptyHistory(onOpenWorkout: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            Icons.Default.History,
            contentDescription = null,
            modifier = Modifier.size(40.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            "История пока пуста",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
        Text(
            "Завершите тренировку, и её результаты появятся здесь.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = onOpenWorkout) {
            Text("Перейти к тренировке")
        }
    }
}

@Composable
private fun TrainingSessionCard(
    session: TrainingSession,
    onOpenSession: (TrainingSession) -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(
        onClick = { onOpenSession(session) },
        modifier = Modifier
            .fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.clearAndSetSemantics {
                            contentDescription = "Лучший прыжок: ${formatHeight(session.bestHeightCm)}"
                        },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Default.EmojiEvents,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.tertiary,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            session.bestHeightCm?.let { "${format(it, 1)} см" } ?: "—",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    SessionCardMetric(
                        icon = Icons.Default.KeyboardDoubleArrowUp,
                        semanticsLabel = "Количество прыжков",
                        value = session.jumps.size.toString(),
                    )
                    SessionCardMetric(
                        icon = Icons.Default.Timer,
                        semanticsLabel = "Продолжительность",
                        value = formatDuration(session.durationMillis),
                    )
                }
                Text(
                    formatSessionListDate(session.startedAtMillis),
                    modifier = Modifier.clearAndSetSemantics {
                        contentDescription = "Дата и время: ${formatSessionListDate(session.startedAtMillis)}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(4.dp))
            TrainingOverflowMenu(onExport = onExport, onDelete = onDelete)
        }
    }
}

@Composable
private fun SessionCardMetric(
    icon: ImageVector,
    semanticsLabel: String,
    value: String,
) {
    Row(
        modifier = Modifier.clearAndSetSemantics {
            contentDescription = "$semanticsLabel: $value"
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(4.dp))
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun HistoryDetailScreen(
    session: TrainingSession,
    onExport: () -> Unit,
    onDelete: () -> Unit,
    onSetJumpReference: (Long, Double?) -> Unit,
    onDeleteJump: (Long) -> Unit,
) {
    var confirmDelete by remember { mutableStateOf(false) }
    if (confirmDelete) {
        DeleteTrainingDialog(
            onDismiss = { confirmDelete = false },
            onConfirm = {
                confirmDelete = false
                onDelete()
            },
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Text(formatSessionDate(session.startedAtMillis), style = MaterialTheme.typography.titleLarge)
            Text(
                formatSessionTimeRange(session),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Stat("Прыжков", session.jumps.size.toString())
                Stat("Лучший", session.bestHeightCm?.let { "${format(it, 1)} см" } ?: "—")
                Stat("Средний", session.averageHeightCm?.let { "${format(it, 1)} см" } ?: "—")
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onExport, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.FileDownload, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Экспорт")
                }
                TextButton(
                    onClick = { confirmDelete = true },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(6.dp))
                    Text("Удалить", color = MaterialTheme.colorScheme.error)
                }
            }
        }
        item {
            HorizontalDivider()
            JumpHeightChart(
                jumps = session.jumps,
                startedAtMillis = session.startedAtMillis,
                durationMillis = session.durationMillis,
            )
            HorizontalDivider()
        }
        items(session.jumps, key = { it.detectedAtMillis }) { jump ->
            JumpRow(
                jump = jump,
                onSetReference = { onSetJumpReference(jump.detectedAtMillis, it) },
                onDelete = { onDeleteJump(jump.detectedAtMillis) },
            )
            HorizontalDivider()
        }
    }
}

@Composable
private fun JumpHeightChart(
    jumps: List<DetectedJump>,
    startedAtMillis: Long,
    durationMillis: Long,
) {
    val orderedJumps = remember(jumps) { jumps.sortedBy { it.detectedAtMillis } }
    var selectedJumpMillis by rememberSaveable(startedAtMillis) { mutableStateOf<Long?>(null) }
    val selectedJump = orderedJumps.firstOrNull { it.detectedAtMillis == selectedJumpMillis }
    val maxHeightCm = remember(jumps) {
        ceil((orderedJumps.maxOfOrNull { it.heightCm } ?: 0.0) / 10.0)
            .times(10.0)
            .coerceAtLeast(10.0)
    }
    val chartDurationMillis = durationMillis.coerceAtLeast(1L)
    val primaryColor = MaterialTheme.colorScheme.primary
    val bestColor = MaterialTheme.colorScheme.tertiary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val chartDescription = remember(orderedJumps, selectedJump) {
        val min = orderedJumps.minOfOrNull { it.heightCm }
        val max = orderedJumps.maxOfOrNull { it.heightCm }
        buildString {
            append("График высоты прыжков по времени. Прыжков: ${orderedJumps.size}.")
            if (min != null && max != null) {
                append(" Минимальная высота: ${format(min, 1)} см.")
                append(" Максимальная высота: ${format(max, 1)} см.")
            }
            if (selectedJump != null) {
                append(" Выбран прыжок ${orderedJumps.indexOf(selectedJump) + 1}: ")
                append("${format(selectedJump.heightCm, 1)} см.")
            }
        }
    }

    Column(
        modifier = Modifier.padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
        ) {
            Column(
                modifier = Modifier
                    .width(40.dp)
                    .height(180.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End,
            ) {
                listOf(maxHeightCm, maxHeightCm / 2.0, 0.0).forEach { height ->
                    Text(
                        formatAxisHeight(height),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            JumpHeightPlot(
                orderedJumps = orderedJumps,
                selectedJump = selectedJump,
                startedAtMillis = startedAtMillis,
                chartDurationMillis = chartDurationMillis,
                maxHeightCm = maxHeightCm,
                primaryColor = primaryColor,
                bestColor = bestColor,
                gridColor = gridColor,
                chartDescription = chartDescription,
                onSelectJump = { selectedJumpMillis = it.detectedAtMillis },
                onDismissSelection = { selectedJumpMillis = null },
                modifier = Modifier
                    .weight(1f)
                    .height(180.dp),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
        ) {
            Spacer(Modifier.width(48.dp))
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                listOf(0L, chartDurationMillis / 2L, chartDurationMillis).forEach { elapsed ->
                    Text(
                        formatChartTime(elapsed),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun JumpHeightPlot(
    orderedJumps: List<DetectedJump>,
    selectedJump: DetectedJump?,
    startedAtMillis: Long,
    chartDurationMillis: Long,
    maxHeightCm: Double,
    primaryColor: Color,
    bestColor: Color,
    gridColor: Color,
    chartDescription: String,
    onSelectJump: (DetectedJump) -> Unit,
    onDismissSelection: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var plotSize by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val insetPx = with(density) { 8.dp.toPx() }
    val tooltipWidthPx = with(density) { 152.dp.roundToPx() }
    val tooltipHeightPx = with(density) { 60.dp.roundToPx() }
    val tooltipGapPx = with(density) { 8.dp.roundToPx() }
    val selectedPoint = selectedJump?.let { jump ->
        chartPoint(
            jump = jump,
            startedAtMillis = startedAtMillis,
            chartDurationMillis = chartDurationMillis,
            maxHeightCm = maxHeightCm,
            width = plotSize.width.toFloat(),
            height = plotSize.height.toFloat(),
            inset = insetPx,
        )
    }

    Box(modifier = modifier.onSizeChanged { plotSize = it }) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(orderedJumps, startedAtMillis, chartDurationMillis, maxHeightCm) {
                    detectTapGestures { tap ->
                        val nearest = orderedJumps
                            .map { jump ->
                                jump to (
                                    chartPoint(
                                        jump = jump,
                                        startedAtMillis = startedAtMillis,
                                        chartDurationMillis = chartDurationMillis,
                                        maxHeightCm = maxHeightCm,
                                        width = size.width.toFloat(),
                                        height = size.height.toFloat(),
                                        inset = 8.dp.toPx(),
                                    ) - tap
                                    ).getDistance()
                            }
                            .minByOrNull { it.second }
                        if (nearest != null && nearest.second <= 28.dp.toPx()) {
                            onSelectJump(nearest.first)
                        }
                    }
                }
                .clearAndSetSemantics { contentDescription = chartDescription },
        ) {
            val inset = 8.dp.toPx()
            val plotHeight = (size.height - inset * 2).coerceAtLeast(1f)
            repeat(3) { index ->
                val y = inset + plotHeight * index / 2f
                drawLine(
                    color = gridColor,
                    start = Offset(inset, y),
                    end = Offset(size.width - inset, y),
                    strokeWidth = 1.dp.toPx(),
                )
            }

            val points = orderedJumps.map { jump ->
                chartPoint(
                    jump = jump,
                    startedAtMillis = startedAtMillis,
                    chartDurationMillis = chartDurationMillis,
                    maxHeightCm = maxHeightCm,
                    width = size.width,
                    height = size.height,
                    inset = inset,
                )
            }
            if (points.size > 1) {
                val path = Path().apply {
                    moveTo(points.first().x, points.first().y)
                    points.drop(1).forEach { point -> lineTo(point.x, point.y) }
                }
                drawPath(
                    path = path,
                    color = primaryColor,
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
                )
            }
            val bestHeight = orderedJumps.maxOfOrNull { it.heightCm }
            points.forEachIndexed { index, point ->
                val jump = orderedJumps[index]
                val isBest = jump.heightCm == bestHeight
                val isSelected = jump.detectedAtMillis == selectedJump?.detectedAtMillis
                drawCircle(
                    color = primaryColor,
                    radius = if (isSelected) 5.dp.toPx() else 4.dp.toPx(),
                    center = point,
                )
                if (isBest || isSelected) {
                    drawCircle(
                        color = if (isSelected) primaryColor else bestColor,
                        radius = if (isSelected) 9.dp.toPx() else 7.dp.toPx(),
                        center = point,
                        style = Stroke(width = 2.dp.toPx()),
                    )
                }
            }
        }

        if (selectedJump != null && selectedPoint != null && plotSize != IntSize.Zero) {
            val x = (selectedPoint.x - tooltipWidthPx / 2f)
                .roundToInt()
                .coerceIn(0, (plotSize.width - tooltipWidthPx).coerceAtLeast(0))
            val pointY = selectedPoint.y.roundToInt()
            val y = if (pointY >= tooltipHeightPx + tooltipGapPx) {
                pointY - tooltipHeightPx - tooltipGapPx
            } else {
                pointY + tooltipGapPx
            }
            Popup(
                alignment = Alignment.TopStart,
                offset = IntOffset(x, y),
                onDismissRequest = onDismissSelection,
                properties = PopupProperties(
                    focusable = true,
                    dismissOnBackPress = true,
                    dismissOnClickOutside = true,
                ),
            ) {
                JumpPointPopup(
                    jump = selectedJump,
                    index = orderedJumps.indexOf(selectedJump),
                    startedAtMillis = startedAtMillis,
                )
            }
        }
    }
}

@Composable
private fun JumpPointPopup(
    jump: DetectedJump,
    index: Int,
    startedAtMillis: Long,
) {
    Surface(
        modifier = Modifier
            .width(152.dp)
            .clearAndSetSemantics {
                contentDescription = selectedJumpDescription(jump, index, startedAtMillis)
            },
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.9f),
        tonalElevation = 4.dp,
        shadowElevation = 4.dp,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    "Прыжок ${index + 1}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    formatChartTime((jump.detectedAtMillis - startedAtMillis).coerceAtLeast(0L)),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                "${format(jump.heightCm, 1)} см",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            jump.referenceHeightCm?.let { referenceHeightCm ->
                Text(
                    "Эталон ${format(referenceHeightCm, 1)} см",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

private fun chartPoint(
    jump: DetectedJump,
    startedAtMillis: Long,
    chartDurationMillis: Long,
    maxHeightCm: Double,
    width: Float,
    height: Float,
    inset: Float,
): Offset {
    val plotWidth = (width - inset * 2).coerceAtLeast(1f)
    val plotHeight = (height - inset * 2).coerceAtLeast(1f)
    val elapsedMillis = (jump.detectedAtMillis - startedAtMillis)
        .coerceIn(0L, chartDurationMillis)
    return Offset(
        x = inset + plotWidth * elapsedMillis.toFloat() / chartDurationMillis.toFloat(),
        y = inset + plotHeight * (1f - (jump.heightCm / maxHeightCm).toFloat()),
    )
}

@Composable
private fun SensorConnectionScreen(
    state: AppUiState,
    hasPermissions: Boolean,
    onRequestPermissions: () -> Unit,
    onScan: () -> Unit,
    onStopScan: () -> Unit,
    onConnect: (DiscoveredDevice) -> Unit,
    onConnectRemembered: () -> Boolean,
    onDisconnect: () -> Unit,
    onForgetRemembered: () -> Unit,
    onSetOutputRate: (Int) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            SectionTitle("Датчик")
            Spacer(Modifier.height(6.dp))
            LabelValue("Состояние", connectionLabel(state.connectionState))
            LabelValue(
                "Заряд",
                state.sensorBattery?.let { "${it.percent}% · ${format(it.voltage, 2)} В" } ?: "—",
            )
            Spacer(Modifier.height(10.dp))
            if (!hasPermissions) {
                Button(onClick = onRequestPermissions, modifier = Modifier.fillMaxWidth()) {
                    Text("Разрешить Bluetooth")
                }
            } else {
                when (state.connectionState) {
                    SensorConnectionState.Scanning -> Button(
                        onClick = onStopScan,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Остановить поиск")
                    }

                    is SensorConnectionState.Connected,
                    is SensorConnectionState.Connecting,
                    -> OutlinedButton(
                        onClick = onDisconnect,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Отключить")
                    }

                    else -> Button(onClick = onScan, modifier = Modifier.fillMaxWidth()) {
                        Text("Найти датчик")
                    }
                }
            }
        }

        if (state.rememberedSensorAddress != null) {
            item {
                SectionTitle("Сохранённый датчик")
                Spacer(Modifier.height(4.dp))
                RememberedSensorRow(
                    name = state.rememberedSensorName ?: state.rememberedSensorAddress,
                    address = state.rememberedSensorAddress,
                    connected = state.connectionState is SensorConnectionState.Connected,
                    enabled = hasPermissions &&
                        state.connectionState !is SensorConnectionState.Connected &&
                        state.connectionState !is SensorConnectionState.Connecting,
                    onConnect = { onConnectRemembered() },
                    onForget = onForgetRemembered,
                )
            }
        }

        if (state.connectionState is SensorConnectionState.Error) {
            item {
                Text(
                    (state.connectionState as SensorConnectionState.Error).message,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }

        if (
            state.devices.isNotEmpty() &&
            state.connectionState !is SensorConnectionState.Connected &&
            state.connectionState !is SensorConnectionState.Connecting
        ) {
            item { SectionTitle("Найденные устройства") }
            items(state.devices, key = { it.address }) { device ->
                DeviceRow(
                    device = device,
                    enabled = state.connectionState !is SensorConnectionState.Connected &&
                        state.connectionState !is SensorConnectionState.Connecting,
                    onConnect = onConnect,
                )
                HorizontalDivider()
            }
        }

        if (state.connectionState is SensorConnectionState.Connected) {
            item {
                SectionTitle("Частота данных")
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(50, 100, 200).forEach { hz ->
                        if (state.requestedOutputRateHz == hz) {
                            Button(onClick = { onSetOutputRate(hz) }) { Text("$hz Гц") }
                        } else {
                            OutlinedButton(onClick = { onSetOutputRate(hz) }) { Text("$hz Гц") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DeveloperTelemetryScreen(state: AppUiState) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            LabelValue("Состояние детектора", detectorPhaseLabel(state.detectorPhase))
            LabelValue("Вертикальное ускорение", "${format(state.verticalAccelerationG, 2)} g")
            LabelValue("Фаз полёта найдено", state.flightCandidateCount.toString())
            LabelValue("Пиковое вертикальное", "${format(state.peakVerticalAccelerationG, 2)} g")
            LabelValue("Порог приземления", "${format(state.detectorConfig.landingThresholdG, 2)} g")
            HorizontalDivider()
        }
        state.latestSample?.let { sample ->
            item { VectorRow("Ускорение, g", sample.accelerationG) }
            item { VectorRow("Гироскоп, °/с", sample.angularVelocityDps) }
            item { VectorRow("Углы, °", sample.angleDegrees) }
            item {
                LabelValue("Модуль ускорения", format(sample.accelerationG.magnitude, 3) + " g")
                LabelValue("Обработано пакетов", state.packetCount.toString())
                LabelValue("Фактическая частота", "${format(state.actualOutputRateHz, 1)} Гц")
                LabelValue("Отброшено приложением", state.droppedPacketCount.toString())
                LabelValue("Макс. разрыв BLE", "${format(state.maxPacketGapMillis, 1)} мс")
                LabelValue("Переподключений", state.reconnectionCount.toString())
                Text(
                    sample.rawHex,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } ?: item {
            Text("Данные ещё не поступали", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun CalibrationScreen(
    state: AppUiState,
    onRestartGravityCalibration: () -> Unit,
    onFlightThresholdChange: (Double) -> Unit,
    onLandingThresholdChange: (Double) -> Unit,
    onMinFlightChange: (Long) -> Unit,
    onToggleDiagnosticRecording: () -> Unit,
    onDiagnosticLabelChange: (ActivityLabel) -> Unit,
    onClearDiagnosticRecording: () -> Unit,
    onExportDiagnosticCsv: () -> Unit,
) {
    val config = state.detectorConfig
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item {
            SectionTitle("Положение датчика")
            Spacer(Modifier.height(6.dp))
            Text(
                when {
                    state.gravityCalibrated -> "Вертикаль определена. Детектор готов к записи прыжков."
                    state.connectionState !is SensorConnectionState.Connected -> "Подключите датчик для калибровки."
                    else -> "Закрепите датчик на поясе и стойте неподвижно около секунды."
                },
                color = if (state.gravityCalibrated) {
                    MaterialTheme.colorScheme.secondary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            Spacer(Modifier.height(8.dp))
            LabelValue(
                "Калибровка вертикали",
                if (state.gravityCalibrated) {
                    "Готово"
                } else {
                    "${(state.gravityCalibrationProgress * 100).toInt()}%"
                },
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onRestartGravityCalibration,
                enabled = state.connectionState is SensorConnectionState.Connected &&
                    !state.recording,
            ) {
                Text("Калибровать заново")
            }
            Spacer(Modifier.height(8.dp))
            HorizontalDivider()
        }
        item {
            SectionTitle("Диагностическая запись")
            Spacer(Modifier.height(6.dp))
            Text(
                "Запиши по очереди покой, ходьбу, боковые перемещения и прыжки. Перед каждым движением выбери соответствующую метку.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state.diagnosticRecording) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "Фоновая запись активна. Можно открыть камеру или погасить экран.",
                    color = MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DiagnosticLabelButton(ActivityLabel.Rest, state, onDiagnosticLabelChange)
                DiagnosticLabelButton(ActivityLabel.Walk, state, onDiagnosticLabelChange)
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DiagnosticLabelButton(ActivityLabel.Lateral, state, onDiagnosticLabelChange)
                DiagnosticLabelButton(ActivityLabel.Jump, state, onDiagnosticLabelChange)
            }
        }
        item {
            Button(
                onClick = onToggleDiagnosticRecording,
                enabled = state.connectionState is SensorConnectionState.Connected,
                colors = if (state.diagnosticRecording) {
                    ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                } else {
                    ButtonDefaults.buttonColors()
                },
            ) {
                Text(if (state.diagnosticRecording) "Остановить запись" else "Начать запись")
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onExportDiagnosticCsv,
                    enabled = state.hasDiagnosticData && !state.diagnosticRecording,
                ) {
                    Text("Экспорт raw CSV")
                }
                OutlinedButton(
                    onClick = onClearDiagnosticRecording,
                    enabled = state.hasDiagnosticData || state.diagnosticRecording,
                ) {
                    Text("Очистить")
                }
            }
        }
        item {
            LabelValue("Текущая метка", state.diagnosticLabel.displayName)
            LabelValue("Samples", state.diagnosticSampleCount.toString())
            LabelValue("Длительность", formatDuration(state.diagnosticDurationMillis))
            Text(
                "Лимит записи: 10 минут при 200 Гц.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HorizontalDivider()
        }
        item {
            SectionTitle("Детектор прыжка")
            Spacer(Modifier.height(6.dp))
            Text(
                "Пороги настроены по диагностической записи от 8 июня.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item {
            SliderSetting(
                label = "Порог фазы полёта",
                valueLabel = "${format(config.flightThresholdG, 2)} g",
                value = config.flightThresholdG.toFloat(),
                range = 0.1f..0.8f,
                onValueChange = { onFlightThresholdChange(it.toDouble()) },
            )
        }
        item {
            SliderSetting(
                label = "Порог приземления",
                valueLabel = "${format(config.landingThresholdG, 2)} g",
                value = config.landingThresholdG.toFloat(),
                range = 1.1f..3.5f,
                onValueChange = { onLandingThresholdChange(it.toDouble()) },
            )
        }
        item {
            SliderSetting(
                label = "Минимальное время полёта",
                valueLabel = "${config.minFlightMillis} мс",
                value = config.minFlightMillis.toFloat(),
                range = 120f..350f,
                onValueChange = { onMinFlightChange(it.toLong()) },
            )
        }
        item {
            state.latestSample?.let {
                HorizontalDivider()
                Spacer(Modifier.height(18.dp))
                LabelValue("Текущий модуль", "${format(it.accelerationG.magnitude, 3)} g")
                LabelValue("Вращение", "${format(it.angularVelocityDps.magnitude, 1)} °/с")
            }
        }
    }
}

@Composable
private fun DiagnosticLabelButton(
    label: ActivityLabel,
    state: AppUiState,
    onLabelChange: (ActivityLabel) -> Unit,
) {
    if (state.diagnosticLabel == label) {
        Button(onClick = { onLabelChange(label) }) {
            Text(label.displayName)
        }
    } else {
        OutlinedButton(onClick = { onLabelChange(label) }) {
            Text(label.displayName)
        }
    }
}

@Composable
private fun StatsRow(state: AppUiState) {
    val best = state.jumps.maxOfOrNull { it.heightCm }
    val latest = state.jumps.firstOrNull()?.heightCm
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Stat("Прыжков", state.jumps.size.toString())
        Stat("Лучший", best?.let { "${format(it, 1)} см" } ?: "—")
        Stat("Последний", latest?.let { "${format(it, 1)} см" } ?: "—")
    }
}

@Composable
private fun Stat(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.clearAndSetSemantics {
            contentDescription = "$label: $value"
        },
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun JumpRow(
    jump: DetectedJump,
    onSetReference: (Double?) -> Unit,
    onDelete: () -> Unit,
) {
    var editReference by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    if (editReference) {
        ReferenceHeightDialog(
            currentHeightCm = jump.referenceHeightCm,
            onDismiss = { editReference = false },
            onSave = {
                editReference = false
                onSetReference(it)
            },
        )
    }
    if (confirmDelete) {
        DeleteJumpDialog(
            onDismiss = { confirmDelete = false },
            onConfirm = {
                confirmDelete = false
                onDelete()
            },
        )
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(formatTime(jump.detectedAtMillis), modifier = Modifier.weight(1f))
        Column(horizontalAlignment = Alignment.End) {
            Text("${format(jump.heightCm, 1)} см", fontWeight = FontWeight.Bold)
            jump.referenceHeightCm?.let { referenceHeightCm ->
                Text(
                    "Эталон ${format(referenceHeightCm, 1)} см",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        JumpOverflowMenu(
            onEditReference = { editReference = true },
            onDelete = { confirmDelete = true },
        )
    }
}

@Composable
private fun JumpOverflowMenu(
    onEditReference: () -> Unit,
    onDelete: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Default.MoreVert, contentDescription = "Действия с прыжком")
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            DropdownMenuItem(
                text = { Text("Эталонный замер") },
                leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                onClick = {
                    expanded = false
                    onEditReference()
                },
            )
            DropdownMenuItem(
                text = { Text("Удалить", color = MaterialTheme.colorScheme.error) },
                leadingIcon = {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                    )
                },
                onClick = {
                    expanded = false
                    onDelete()
                },
            )
        }
    }
}

@Composable
private fun ReferenceHeightDialog(
    currentHeightCm: Double?,
    onDismiss: () -> Unit,
    onSave: (Double?) -> Unit,
) {
    var value by rememberSaveable(currentHeightCm) {
        mutableStateOf(currentHeightCm?.let { format(it, 1) }.orEmpty())
    }
    val parsedValue = value.replace(',', '.').toDoubleOrNull()
    val valid = parsedValue != null && parsedValue > 0.0 && parsedValue <= 200.0
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Эталонный замер") },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text("Реальная высота, см") },
                supportingText = {
                    if (value.isNotBlank() && !valid) {
                        Text("Введите значение от 0,1 до 200 см")
                    }
                },
                isError = value.isNotBlank() && !valid,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(parsedValue) },
                enabled = valid,
            ) {
                Text("Сохранить")
            }
        },
        dismissButton = {
            Row {
                if (currentHeightCm != null) {
                    TextButton(onClick = { onSave(null) }) {
                        Text("Удалить замер", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Отмена")
                }
            }
        },
    )
}

@Composable
private fun DeleteJumpDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Удалить прыжок?") },
        text = { Text("Прыжок будет исключён из результатов тренировки и экспорта.") },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Удалить", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена")
            }
        },
    )
}

@Composable
private fun DeviceRow(
    device: DiscoveredDevice,
    enabled: Boolean,
    onConnect: (DiscoveredDevice) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onConnect(device) }
            .padding(vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(device.name, fontWeight = FontWeight.SemiBold)
            Text("${device.address}  •  ${device.rssi} dBm", style = MaterialTheme.typography.bodySmall)
        }
        Icon(Icons.Default.ChevronRight, contentDescription = null)
    }
}

@Composable
private fun RememberedSensorRow(
    name: String,
    address: String,
    connected: Boolean,
    enabled: Boolean,
    onConnect: () -> Unit,
    onForget: () -> Unit,
) {
    var confirmForget by remember { mutableStateOf(false) }
    if (confirmForget) {
        AlertDialog(
            onDismissRequest = { confirmForget = false },
            title = { Text("Забыть датчик?") },
            text = {
                Text("Приложение удалит сохранённое подключение. Чтобы использовать датчик снова, потребуется найти его заново.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmForget = false
                        onForget()
                    },
                ) {
                    Text("Забыть", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmForget = false }) {
                    Text("Отмена")
                }
            },
        )
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onConnect)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(name, fontWeight = FontWeight.SemiBold)
            Text(
                if (connected) "Подключён · $address" else address,
                style = MaterialTheme.typography.bodySmall,
                color = if (connected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = { confirmForget = true }) {
            Icon(
                Icons.Default.Delete,
                contentDescription = "Забыть датчик",
                tint = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun TrainingOverflowMenu(
    onExport: () -> Unit,
    onDelete: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Default.MoreVert, contentDescription = "Действия с тренировкой")
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            DropdownMenuItem(
                text = { Text("Экспорт") },
                leadingIcon = { Icon(Icons.Default.FileDownload, contentDescription = null) },
                onClick = {
                    expanded = false
                    onExport()
                },
            )
            DropdownMenuItem(
                text = { Text("Удалить", color = MaterialTheme.colorScheme.error) },
                leadingIcon = {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                    )
                },
                onClick = {
                    expanded = false
                    onDelete()
                },
            )
        }
    }
}

@Composable
private fun DeleteTrainingDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Удалить тренировку?") },
        text = { Text("Результаты этой тренировки нельзя будет восстановить.") },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Удалить", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена")
            }
        },
    )
}

@Composable
private fun VectorRow(label: String, vector: Vector3) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("X ${format(vector.x, 3)}")
            Text("Y ${format(vector.y, 3)}")
            Text("Z ${format(vector.z, 3)}")
        }
    }
}

@Composable
private fun SliderSetting(
    label: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, fontWeight = FontWeight.SemiBold)
            Text(valueLabel, color = MaterialTheme.colorScheme.primary)
        }
        Slider(value = value, onValueChange = onValueChange, valueRange = range)
    }
}

@Composable
private fun LabelValue(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
}

private fun tabIcon(tab: AppTab): ImageVector = when (tab) {
    AppTab.Workout -> Icons.Default.KeyboardDoubleArrowUp
    AppTab.History -> Icons.Default.History
    AppTab.Diagnostics -> Icons.Default.BugReport
}

private fun connectionLabel(state: SensorConnectionState): String = when (state) {
    SensorConnectionState.Idle -> "Не подключён"
    SensorConnectionState.Scanning -> "Поиск…"
    is SensorConnectionState.Connecting -> "Подключение…"
    is SensorConnectionState.Connected -> "Подключён"
    is SensorConnectionState.Error -> "Ошибка"
}

private fun workoutButtonLabel(state: AppUiState): String {
    if (state.recording) return "Завершить"
    return when (state.connectionState) {
        SensorConnectionState.Idle -> "Датчик не подключён"
        SensorConnectionState.Scanning -> "Поиск датчика..."
        is SensorConnectionState.Connecting -> "Подключение..."
        is SensorConnectionState.Error -> "Ошибка подключения"
        is SensorConnectionState.Connected -> if (state.gravityCalibrated) "Начать" else "Калибровка..."
    }
}

private fun themeModeLabel(mode: AppThemeMode): String = when (mode) {
    AppThemeMode.System -> "Как в системе"
    AppThemeMode.Dark -> "Тёмная"
    AppThemeMode.Light -> "Светлая"
}

@Composable
private fun connectionColor(state: SensorConnectionState): Color = when (state) {
    is SensorConnectionState.Connected -> MaterialTheme.colorScheme.secondary
    is SensorConnectionState.Error -> MaterialTheme.colorScheme.error
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

private fun detectorPhaseLabel(phase: JumpDetectorPhase): String = when (phase) {
    JumpDetectorPhase.NotCalibrated -> "Нет калибровки"
    JumpDetectorPhase.Ready -> "Готов"
    JumpDetectorPhase.Takeoff -> "Найден толчок"
    JumpDetectorPhase.Flight -> "Фаза полёта"
}

private fun format(value: Double, decimals: Int): String =
    String.format(Locale.US, "%.${decimals}f", value)

private fun formatTime(millis: Long): String =
    DateTimeFormatter.ofPattern("HH:mm:ss")
        .withZone(ZoneId.systemDefault())
        .format(Instant.ofEpochMilli(millis))

private fun formatSessionDate(millis: Long): String =
    DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.forLanguageTag("ru-RU"))
        .withZone(ZoneId.systemDefault())
        .format(Instant.ofEpochMilli(millis))

private fun formatSessionListDate(millis: Long): String =
    DateTimeFormatter.ofPattern("d MMMM yyyy · HH:mm", Locale.forLanguageTag("ru-RU"))
        .withZone(ZoneId.systemDefault())
        .format(Instant.ofEpochMilli(millis))

private fun formatSessionTimeRange(session: TrainingSession): String {
    val formatter = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault())
    val start = formatter.format(Instant.ofEpochMilli(session.startedAtMillis))
    val end = formatter.format(Instant.ofEpochMilli(session.endedAtMillis))
    return "$start–$end · ${formatDuration(session.durationMillis)}"
}

private fun formatHeight(heightCm: Double?): String =
    heightCm?.let { "${format(it, 1)} см" } ?: "нет данных"

private fun selectedJumpDescription(
    jump: DetectedJump,
    index: Int,
    startedAtMillis: Long,
): String =
    "Прыжок ${index + 1}: ${format(jump.heightCm, 1)} см, " +
        "через ${formatChartTime((jump.detectedAtMillis - startedAtMillis).coerceAtLeast(0L))} от начала"

private fun formatAxisHeight(heightCm: Double): String =
    if (heightCm % 1.0 == 0.0) heightCm.toInt().toString() else format(heightCm, 1)

private fun formatChartTime(millis: Long): String {
    val totalSeconds = millis / 1000
    val hours = totalSeconds / 3600
    val minutes = totalSeconds % 3600 / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}

private fun formatDuration(millis: Long): String {
    val totalSeconds = millis / 1000
    return "%02d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}
