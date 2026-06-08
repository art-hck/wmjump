package dev.wmjump.sensor

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

@SuppressLint("MissingPermission")
class WitMotionBleClient(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val bluetoothManager = appContext.getSystemService(BluetoothManager::class.java)
    private val adapter get() = bluetoothManager?.adapter
    private val parser = WitMotionPacketParser(SystemClock::elapsedRealtimeNanos)
    private val batteryParser = WitMotionBatteryParser()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val pendingOperations = ArrayDeque<GattOperation>()
    private var activeOperation: GattOperation? = null
    private var droppedSampleCount = 0L
    private var lastNotificationNanos: Long? = null
    private var maxNotificationGapNanos = 0L
    private var rateWindowStartedNanos: Long? = null
    private var rateWindowSamples = 0

    private val _devices = MutableStateFlow<List<DiscoveredDevice>>(emptyList())
    val devices: StateFlow<List<DiscoveredDevice>> = _devices.asStateFlow()

    private val _connectionState = MutableStateFlow<SensorConnectionState>(SensorConnectionState.Idle)
    val connectionState: StateFlow<SensorConnectionState> = _connectionState.asStateFlow()

    private val _samples = MutableSharedFlow<SensorSample>(extraBufferCapacity = 512)
    val samples: SharedFlow<SensorSample> = _samples.asSharedFlow()

    private val _battery = MutableStateFlow<SensorBattery?>(null)
    val battery: StateFlow<SensorBattery?> = _battery.asStateFlow()

    private val _metrics = MutableStateFlow(SensorTransportMetrics())
    val metrics: StateFlow<SensorTransportMetrics> = _metrics.asStateFlow()

    private var gatt: BluetoothGatt? = null
    private var writeCharacteristic: BluetoothGattCharacteristic? = null
    private val batteryRequest = object : Runnable {
        override fun run() {
            if (_connectionState.value is SensorConnectionState.Connected) {
                write(BATTERY_COMMAND)
                mainHandler.postDelayed(this, BATTERY_REQUEST_INTERVAL_MILLIS)
            }
        }
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val name = result.device.name ?: result.scanRecord?.deviceName ?: "BLE ${result.device.address.takeLast(5)}"
            val device = DiscoveredDevice(name, result.device.address, result.rssi)
            _devices.value = (_devices.value.filterNot { it.address == device.address } + device)
                .sortedWith(compareByDescending<DiscoveredDevice> { isLikelyWitMotion(it.name) }.thenByDescending { it.rssi })
        }

        override fun onScanFailed(errorCode: Int) {
            _connectionState.value = SensorConnectionState.Error("Ошибка BLE-сканирования: $errorCode")
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    this@WitMotionBleClient.gatt = gatt
                    gatt.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH)
                    gatt.discoverServices()
                }

                BluetoothProfile.STATE_DISCONNECTED -> {
                    val previous = _connectionState.value
                    gatt.close()
                    this@WitMotionBleClient.gatt = null
                    writeCharacteristic = null
                    parser.reset()
                    batteryParser.reset()
                    clearGattQueue()
                    _battery.value = null
                    stopBatteryPolling()
                    _connectionState.value = if (status == BluetoothGatt.GATT_SUCCESS) {
                        SensorConnectionState.Idle
                    } else {
                        SensorConnectionState.Error("Соединение потеряно, GATT status=$status (${previous.label()})")
                    }
                }
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                _connectionState.value = SensorConnectionState.Error("Не удалось прочитать BLE-сервисы: $status")
                return
            }

            val service = gatt.getService(SERVICE_UUID)
            val notifyCharacteristic = service?.getCharacteristic(NOTIFY_UUID)
            writeCharacteristic = service?.getCharacteristic(WRITE_UUID)
            if (service == null || notifyCharacteristic == null || writeCharacteristic == null) {
                _connectionState.value = SensorConnectionState.Error(
                    "Устройство подключено, но сервис WitMotion FFE5/FFE4/FFE9 не найден",
                )
                return
            }

            enableNotifications(gatt, notifyCharacteristic) {
                val name = runCatching { gatt.device.name }.getOrNull() ?: gatt.device.address
                _connectionState.value = SensorConnectionState.Connected(name)
                startBatteryPolling()
            }
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int,
        ) {
            completeActiveOperation(status == BluetoothGatt.GATT_SUCCESS)
        }

        override fun onDescriptorWrite(
            gatt: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int,
        ) {
            completeActiveOperation(status == BluetoothGatt.GATT_SUCCESS)
        }

        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            handleNotification(characteristic.uuid, characteristic.value)
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
        ) {
            handleNotification(characteristic.uuid, value)
        }
    }

    fun hasRequiredPermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_SCAN) ==
                PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    fun startScan() {
        if (!hasRequiredPermissions()) {
            _connectionState.value = SensorConnectionState.Error("Нет разрешений Bluetooth")
            return
        }
        val scanner = adapter?.bluetoothLeScanner
        if (adapter?.isEnabled != true || scanner == null) {
            _connectionState.value = SensorConnectionState.Error("Bluetooth выключен или BLE недоступен")
            return
        }
        _devices.value = emptyList()
        _connectionState.value = SensorConnectionState.Scanning
        scanner.startScan(scanCallback)
    }

    fun stopScan() {
        if (hasRequiredPermissions()) {
            adapter?.bluetoothLeScanner?.stopScan(scanCallback)
        }
        if (_connectionState.value is SensorConnectionState.Scanning) {
            _connectionState.value = SensorConnectionState.Idle
        }
    }

    fun connect(device: DiscoveredDevice) {
        if (!hasRequiredPermissions()) {
            _connectionState.value = SensorConnectionState.Error("Нет разрешений Bluetooth")
            return
        }
        stopScan()
        disconnect()
        parser.reset()
        batteryParser.reset()
        clearGattQueue()
        resetMetrics()
        _battery.value = null
        _connectionState.value = SensorConnectionState.Connecting(device.name)
        val remote = runCatching { adapter?.getRemoteDevice(device.address) }.getOrNull()
        if (remote == null) {
            _connectionState.value = SensorConnectionState.Error("Не удалось открыть ${device.address}")
            return
        }
        gatt = remote.connectGatt(
            appContext,
            false,
            gattCallback,
            android.bluetooth.BluetoothDevice.TRANSPORT_LE,
        )
    }

    fun disconnect() {
        stopBatteryPolling()
        gatt?.disconnect()
        gatt?.close()
        gatt = null
        writeCharacteristic = null
        parser.reset()
        batteryParser.reset()
        clearGattQueue()
        _battery.value = null
        _connectionState.value = SensorConnectionState.Idle
    }

    fun setOutputRate(hz: Int): Boolean {
        val rateValue = when (hz) {
            50 -> 8
            100 -> 9
            200 -> 11
            else -> return false
        }
        val rateCommand = byteArrayOf(0xff.toByte(), 0xaa.toByte(), 0x03, rateValue.toByte(), 0x00)
        val saveCommand = byteArrayOf(0xff.toByte(), 0xaa.toByte(), 0x00, 0x00, 0x00)
        if (writeCharacteristic == null || gatt == null) return false
        enqueue(
            GattOperation.WriteCharacteristic(rateCommand) {
                parser.setOutputRate(hz)
                resetMetrics()
            },
            GattOperation.Delay(150),
            GattOperation.WriteCharacteristic(saveCommand),
        )
        return true
    }

    private fun handleNotification(uuid: UUID, value: ByteArray) {
        if (uuid != NOTIFY_UUID) return
        val samples = parser.feed(value)
        if (samples.isNotEmpty()) {
            updateMetrics(SystemClock.elapsedRealtimeNanos(), samples.size)
        }
        samples.forEach { sample ->
            if (!_samples.tryEmit(sample)) {
                droppedSampleCount += 1
                publishMetrics()
            }
        }
        batteryParser.feed(value).lastOrNull()?.let { _battery.value = it }
    }

    private fun startBatteryPolling() {
        stopBatteryPolling()
        mainHandler.postDelayed(batteryRequest, BATTERY_REQUEST_INITIAL_DELAY_MILLIS)
    }

    private fun stopBatteryPolling() {
        mainHandler.removeCallbacks(batteryRequest)
    }

    private fun enableNotifications(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        onEnabled: () -> Unit,
    ) {
        gatt.setCharacteristicNotification(characteristic, true)
        val descriptor = characteristic.getDescriptor(CCCD_UUID) ?: run {
            _connectionState.value = SensorConnectionState.Error("У WitMotion не найден CCCD для уведомлений")
            return
        }
        enqueue(GattOperation.WriteDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE, onEnabled))
    }

    private fun write(bytes: ByteArray): Boolean {
        if (writeCharacteristic == null || gatt == null) return false
        enqueue(GattOperation.WriteCharacteristic(bytes))
        return true
    }

    @Synchronized
    private fun enqueue(vararg operations: GattOperation) {
        pendingOperations.addAll(operations)
        drainGattQueue()
    }

    @Synchronized
    private fun drainGattQueue() {
        if (activeOperation != null) return
        val operation = pendingOperations.removeFirstOrNull() ?: return
        activeOperation = operation
        when (operation) {
            is GattOperation.Delay -> {
                mainHandler.postDelayed(
                    {
                        if (activeOperation === operation) {
                            completeActiveOperation(success = true)
                        }
                    },
                    operation.millis,
                )
            }

            is GattOperation.WriteCharacteristic -> {
                val currentGatt = gatt
                val characteristic = writeCharacteristic
                val started = if (currentGatt == null || characteristic == null) {
                    false
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    currentGatt.writeCharacteristic(
                        characteristic,
                        operation.bytes,
                        BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT,
                    ) == BluetoothStatusCodes.SUCCESS
                } else {
                    @Suppress("DEPRECATION")
                    characteristic.value = operation.bytes
                    @Suppress("DEPRECATION")
                    currentGatt.writeCharacteristic(characteristic)
                }
                if (!started) completeActiveOperation(success = false)
                else scheduleOperationTimeout(operation)
            }

            is GattOperation.WriteDescriptor -> {
                val currentGatt = gatt
                val started = if (currentGatt == null) {
                    false
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    currentGatt.writeDescriptor(operation.descriptor, operation.value) == BluetoothStatusCodes.SUCCESS
                } else {
                    @Suppress("DEPRECATION")
                    operation.descriptor.value = operation.value
                    @Suppress("DEPRECATION")
                    currentGatt.writeDescriptor(operation.descriptor)
                }
                if (!started) completeActiveOperation(success = false)
                else scheduleOperationTimeout(operation)
            }
        }
    }

    @Synchronized
    private fun completeActiveOperation(success: Boolean) {
        val operation = activeOperation ?: return
        if (!success) {
            failGattQueue("Ошибка GATT-операции ${operation.label}")
            return
        }
        activeOperation = null
        operation.onSuccess()
        drainGattQueue()
    }

    @Synchronized
    private fun clearGattQueue() {
        pendingOperations.clear()
        activeOperation = null
    }

    private fun scheduleOperationTimeout(operation: GattOperation) {
        mainHandler.postDelayed(
            {
                synchronized(this) {
                    if (activeOperation === operation) {
                        failGattQueue("Таймаут GATT-операции ${operation.label}")
                    }
                }
            },
            GATT_OPERATION_TIMEOUT_MILLIS,
        )
    }

    @Synchronized
    private fun failGattQueue(message: String) {
        pendingOperations.clear()
        activeOperation = null
        _connectionState.value = SensorConnectionState.Error(message)
    }

    private fun updateMetrics(arrivalNanos: Long, sampleCount: Int) {
        rateWindowSamples += sampleCount
        val previous = lastNotificationNanos
        if (previous != null) {
            maxNotificationGapNanos = maxOf(maxNotificationGapNanos, arrivalNanos - previous)
        }
        lastNotificationNanos = arrivalNanos
        val windowStart = rateWindowStartedNanos ?: arrivalNanos.also {
            rateWindowStartedNanos = it
        }
        if (arrivalNanos - windowStart >= METRICS_WINDOW_NANOS) {
            publishMetrics(arrivalNanos - windowStart)
            rateWindowStartedNanos = arrivalNanos
            rateWindowSamples = 0
        }
    }

    private fun publishMetrics(windowNanos: Long? = null) {
        val actualRateHz = windowNanos
            ?.takeIf { it > 0L }
            ?.let { rateWindowSamples * 1_000_000_000.0 / it }
            ?: _metrics.value.actualRateHz
        _metrics.value = SensorTransportMetrics(
            actualRateHz = actualRateHz,
            droppedSamples = droppedSampleCount,
            maxGapMillis = maxNotificationGapNanos / 1_000_000.0,
        )
    }

    private fun resetMetrics() {
        droppedSampleCount = 0
        lastNotificationNanos = null
        maxNotificationGapNanos = 0L
        rateWindowStartedNanos = null
        rateWindowSamples = 0
        _metrics.value = SensorTransportMetrics()
    }

    private fun GattOperation.onSuccess() {
        when (this) {
            is GattOperation.Delay -> Unit
            is GattOperation.WriteCharacteristic -> onSuccess()
            is GattOperation.WriteDescriptor -> onSuccess()
        }
    }

    private sealed interface GattOperation {
        val label: String

        data class Delay(val millis: Long) : GattOperation {
            override val label: String = "delay"
        }

        data class WriteCharacteristic(
            val bytes: ByteArray,
            val onSuccess: () -> Unit = {},
        ) : GattOperation {
            override val label: String = "write characteristic"

            override fun equals(other: Any?): Boolean =
                this === other || other is WriteCharacteristic && bytes.contentEquals(other.bytes)

            override fun hashCode(): Int = bytes.contentHashCode()
        }

        data class WriteDescriptor(
            val descriptor: BluetoothGattDescriptor,
            val value: ByteArray,
            val onSuccess: () -> Unit = {},
        ) : GattOperation {
            override val label: String = "write descriptor"

            override fun equals(other: Any?): Boolean =
                this === other ||
                    other is WriteDescriptor &&
                    descriptor == other.descriptor &&
                    value.contentEquals(other.value)

            override fun hashCode(): Int {
                var result = descriptor.hashCode()
                result = 31 * result + value.contentHashCode()
                return result
            }
        }
    }

    private fun isLikelyWitMotion(name: String): Boolean {
        val normalized = name.uppercase()
        return normalized.contains("WT") || normalized.contains("BWT") || normalized.contains("WIT")
    }

    private fun SensorConnectionState.label(): String = when (this) {
        SensorConnectionState.Idle -> "idle"
        SensorConnectionState.Scanning -> "scanning"
        is SensorConnectionState.Connecting -> "connecting"
        is SensorConnectionState.Connected -> "connected"
        is SensorConnectionState.Error -> "error"
    }

    companion object {
        val SERVICE_UUID: UUID = UUID.fromString("0000ffe5-0000-1000-8000-00805f9a34fb")
        val NOTIFY_UUID: UUID = UUID.fromString("0000ffe4-0000-1000-8000-00805f9a34fb")
        val WRITE_UUID: UUID = UUID.fromString("0000ffe9-0000-1000-8000-00805f9a34fb")
        private val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        private val BATTERY_COMMAND = byteArrayOf(
            0xff.toByte(),
            0xaa.toByte(),
            0x27,
            0x64,
            0x00,
        )
        private const val BATTERY_REQUEST_INITIAL_DELAY_MILLIS = 1_000L
        private const val BATTERY_REQUEST_INTERVAL_MILLIS = 30_000L
        private const val METRICS_WINDOW_NANOS = 1_000_000_000L
        private const val GATT_OPERATION_TIMEOUT_MILLIS = 5_000L
    }
}
