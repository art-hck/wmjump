package dev.wmjump.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.wmjump.AppUiState
import dev.wmjump.MainViewModel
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

private enum class AppTab(val label: String) {
    Workout("Тренировка"),
    Sensor("Датчик"),
    Calibration("Калибровка"),
}

private val LightColors = lightColorScheme(
    primary = Color(0xFF1C5D99),
    onPrimary = Color.White,
    secondary = Color(0xFF2D6A4F),
    tertiary = Color(0xFF9A5B13),
    surface = Color(0xFFF7F8FA),
    surfaceVariant = Color(0xFFE8EDF2),
)

@Composable
fun WMJumpApp(
    viewModel: MainViewModel,
    onRequestBluetoothPermissions: () -> Unit,
    onExportCsv: () -> Unit,
    onExportDiagnosticCsv: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var selectedTab by remember { mutableStateOf(AppTab.Workout) }

    MaterialTheme(colorScheme = LightColors) {
        Scaffold(
            bottomBar = {
                NavigationBar {
                    AppTab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = selectedTab == tab,
                            onClick = { selectedTab = tab },
                            icon = { Text(tabIcon(tab), fontWeight = FontWeight.Bold) },
                            label = { Text(tab.label) },
                        )
                    }
                }
            },
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            ) {
                AppHeader(state.connectionState, state.sensorBattery?.percent)
                when (selectedTab) {
                    AppTab.Workout -> WorkoutScreen(
                        state = state,
                        onToggleRecording = viewModel::toggleRecording,
                        onArmSingle = viewModel::armSingleJump,
                        onClear = viewModel::clearResults,
                        onExport = onExportCsv,
                    )

                    AppTab.Sensor -> SensorScreen(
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

                    AppTab.Calibration -> CalibrationScreen(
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

@Composable
private fun AppHeader(connectionState: SensorConnectionState, batteryPercent: Int?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column {
            Text("WM Jump", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text("WT9011DCL", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = connectionLabel(connectionState),
                color = connectionColor(connectionState),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
            if (connectionState is SensorConnectionState.Connected) {
                Text(
                    text = batteryPercent?.let { "Заряд $it%" } ?: "Заряд —",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    HorizontalDivider()
}

@Composable
private fun WorkoutScreen(
    state: AppUiState,
    onToggleRecording: () -> Unit,
    onArmSingle: () -> Unit,
    onClear: () -> Unit,
    onExport: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            if (state.recording || state.singleJumpArmed) {
                Text(
                    "Фоновая запись активна. Можно открыть камеру или погасить экран.",
                    color = MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(10.dp))
            }
            if (state.connectionState is SensorConnectionState.Connected && !state.gravityCalibrated) {
                Text(
                    "Стойте неподвижно, пока приложение определяет вертикаль датчика.",
                    color = MaterialTheme.colorScheme.tertiary,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(12.dp))
            }
            SectionTitle("Разовый замер")
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onArmSingle,
                    enabled = state.connectionState is SensorConnectionState.Connected &&
                        state.gravityCalibrated &&
                        !state.recording,
                ) {
                    Text(if (state.singleJumpArmed) "Отменить ожидание" else "Ждать прыжок")
                }
                state.singleJump?.let { JumpMetric(it) }
            }
        }

        item {
            HorizontalDivider()
            Spacer(Modifier.height(18.dp))
            SectionTitle("Тренировка")
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onToggleRecording,
                    enabled = state.connectionState is SensorConnectionState.Connected &&
                        (state.gravityCalibrated || state.recording),
                    colors = if (state.recording) {
                        ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    } else {
                        ButtonDefaults.buttonColors()
                    },
                ) {
                    Text(if (state.recording) "Завершить запись" else "Начать запись")
                }
                OutlinedButton(onClick = onExport, enabled = state.jumps.isNotEmpty()) {
                    Text("Экспорт CSV")
                }
                OutlinedButton(onClick = onClear, enabled = state.jumps.isNotEmpty() || state.singleJump != null) {
                    Text("Очистить")
                }
            }
        }

        item {
            StatsRow(state)
        }

        item {
            LabelValue("Состояние детектора", detectorPhaseLabel(state.detectorPhase))
            LabelValue("Вертикальное ускорение", "${format(state.verticalAccelerationG, 2)} g")
            LabelValue("Фаз полёта найдено", state.flightCandidateCount.toString())
            LabelValue("Пиковое вертикальное", "${format(state.peakVerticalAccelerationG, 2)} g")
            LabelValue("Порог приземления", "${format(state.detectorConfig.landingThresholdG, 2)} g")
        }

        item {
            HorizontalDivider()
            Spacer(Modifier.height(18.dp))
            SectionTitle("Прыжки")
        }

        if (state.jumps.isEmpty()) {
            item {
                Text(
                    "Нет записанных прыжков",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            items(state.jumps) { jump ->
                JumpRow(jump)
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun SensorScreen(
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
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!hasPermissions) {
                    Button(onClick = onRequestPermissions) { Text("Разрешить Bluetooth") }
                } else if (state.connectionState is SensorConnectionState.Scanning) {
                    Button(onClick = onStopScan) { Text("Остановить поиск") }
                } else {
                    Button(onClick = onScan) { Text("Найти датчик") }
                }
                OutlinedButton(
                    onClick = onDisconnect,
                    enabled = state.connectionState is SensorConnectionState.Connected ||
                        state.connectionState is SensorConnectionState.Connecting,
                ) {
                    Text("Отключить")
                }
            }
        }

        if (state.rememberedSensorAddress != null) {
            item {
                SectionTitle("Сохранённый датчик")
                Spacer(Modifier.height(4.dp))
                Text(
                    state.rememberedSensorName ?: state.rememberedSensorAddress,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    state.rememberedSensorAddress,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { onConnectRemembered() },
                        enabled = hasPermissions &&
                            state.connectionState !is SensorConnectionState.Connected &&
                            state.connectionState !is SensorConnectionState.Connecting,
                    ) {
                        Text("Подключить")
                    }
                    OutlinedButton(onClick = onForgetRemembered) {
                        Text("Забыть датчик")
                    }
                }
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

        if (state.devices.isNotEmpty()) {
            item { SectionTitle("Найденные устройства") }
            items(state.devices, key = { it.address }) { device ->
                DeviceRow(device, onConnect)
                HorizontalDivider()
            }
        }

        item {
            Spacer(Modifier.height(4.dp))
            SectionTitle("Частота данных")
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(50, 100, 200).forEach { hz ->
                    if (state.requestedOutputRateHz == hz) {
                        Button(
                            onClick = { onSetOutputRate(hz) },
                            enabled = state.connectionState is SensorConnectionState.Connected,
                        ) { Text("$hz Гц") }
                    } else {
                        OutlinedButton(
                            onClick = { onSetOutputRate(hz) },
                            enabled = state.connectionState is SensorConnectionState.Connected,
                        ) { Text("$hz Гц") }
                    }
                }
            }
            Text(
                "Выбранная частота запоминается и применяется после каждого подключения.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        item {
            Spacer(Modifier.height(4.dp))
            SectionTitle("Телеметрия")
        }

        state.latestSample?.let { sample ->
            item { VectorRow("Ускорение, g", sample.accelerationG) }
            item { VectorRow("Гироскоп, °/с", sample.angularVelocityDps) }
            item { VectorRow("Углы, °", sample.angleDegrees) }
            item {
                LabelValue("Модуль ускорения", format(sample.accelerationG.magnitude, 3) + " g")
                LabelValue(
                    "Заряд датчика",
                    state.sensorBattery?.let { "${it.percent}% · ${format(it.voltage, 2)} В" } ?: "—",
                )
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
                    !state.recording &&
                    !state.singleJumpArmed,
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
    val average = state.jumps.takeIf { it.isNotEmpty() }?.map { it.heightCm }?.average()
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Stat("Прыжков", state.jumps.size.toString())
        Stat("Лучший", best?.let { "${format(it, 1)} см" } ?: "—")
        Stat("Средний", average?.let { "${format(it, 1)} см" } ?: "—")
    }
}

@Composable
private fun Stat(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun JumpMetric(jump: DetectedJump) {
    Column {
        Text("${format(jump.heightCm, 1)} см", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("${jump.flightTimeMillis} мс", style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun JumpRow(jump: DetectedJump) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(formatTime(jump.detectedAtMillis))
        Text("${format(jump.heightCm, 1)} см", fontWeight = FontWeight.Bold)
        Text("${jump.flightTimeMillis} мс", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun DeviceRow(device: DiscoveredDevice, onConnect: (DiscoveredDevice) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.fillMaxWidth(0.68f)) {
            Text(device.name, fontWeight = FontWeight.SemiBold)
            Text("${device.address}  •  ${device.rssi} dBm", style = MaterialTheme.typography.bodySmall)
        }
        OutlinedButton(onClick = { onConnect(device) }) { Text("Подключить") }
    }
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

private fun tabIcon(tab: AppTab): String = when (tab) {
    AppTab.Workout -> "J"
    AppTab.Sensor -> "S"
    AppTab.Calibration -> "C"
}

private fun connectionLabel(state: SensorConnectionState): String = when (state) {
    SensorConnectionState.Idle -> "Не подключён"
    SensorConnectionState.Scanning -> "Поиск…"
    is SensorConnectionState.Connecting -> "Подключение…"
    is SensorConnectionState.Connected -> "Подключён"
    is SensorConnectionState.Error -> "Ошибка"
}

private fun connectionColor(state: SensorConnectionState): Color = when (state) {
    is SensorConnectionState.Connected -> Color(0xFF2D6A4F)
    is SensorConnectionState.Error -> Color(0xFFB3261E)
    else -> Color(0xFF6C757D)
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
    DateTimeFormatter.ofPattern("HH:mm:ss.SSS")
        .withZone(ZoneId.systemDefault())
        .format(Instant.ofEpochMilli(millis))

private fun formatDuration(millis: Long): String {
    val totalSeconds = millis / 1000
    return "%02d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}
