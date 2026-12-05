package com.example.data.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

interface BmsDataSource {
    val connectionState: StateFlow<BleConnectionState>
    val snapshot: StateFlow<BmsSnapshot>
    val discoveredDevices: StateFlow<List<BleDeviceItem>>
    val lastError: StateFlow<String?>

    fun startScan()
    fun stopScan()
    fun connect(address: String)
    fun disconnect()
    fun setMosfetState(chargeEnabled: Boolean, dischargeEnabled: Boolean)
    fun clearError()
}

class JbdBleManager(
    private val context: Context
) : BmsDataSource {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val assembler = JbdStreamAssembler()

    private val bluetoothManager: BluetoothManager? =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter? = bluetoothManager?.adapter

    private val _connectionState = MutableStateFlow<BleConnectionState>(BleConnectionState.Disconnected)
    override val connectionState: StateFlow<BleConnectionState> = _connectionState.asStateFlow()

    private val _snapshot = MutableStateFlow(BmsSnapshot())
    override val snapshot: StateFlow<BmsSnapshot> = _snapshot.asStateFlow()

    private val _discoveredDevices = MutableStateFlow<List<BleDeviceItem>>(emptyList())
    override val discoveredDevices: StateFlow<List<BleDeviceItem>> = _discoveredDevices.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    override val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private var scanner: BluetoothLeScanner? = null
    private var scanJob: Job? = null
    private var pollingJob: Job? = null
    private var activeGatt: BluetoothGatt? = null
    private var notifyCharacteristic: BluetoothGattCharacteristic? = null
    private var writeCharacteristic: BluetoothGattCharacteristic? = null

    private var pollBasicNext = true
    private var isScanning = false

    fun hasBleScanPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.BLUETOOTH_SCAN
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun hasBleConnectPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    @SuppressLint("MissingPermission")
    override fun startScan() {
        val adapter = bluetoothAdapter
        if (adapter == null || !adapter.isEnabled) {
            _lastError.value = "Bluetooth is turned off or unavailable on this device."
            _connectionState.value = BleConnectionState.Error("Bluetooth disabled")
            return
        }
        if (!hasBleScanPermission() || !hasBleConnectPermission()) {
            _lastError.value = "Bluetooth scan/connect permission is required."
            _connectionState.value = BleConnectionState.Error("Missing BLE permission")
            return
        }

        stopScanInternal()
        _discoveredDevices.value = emptyList()
        _lastError.value = null
        scanner = adapter.bluetoothLeScanner

        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        try {
            scanner?.startScan(null, settings, scanCallback)
            isScanning = true
            _connectionState.value = BleConnectionState.Scanning

            scanJob = scope.launch {
                delay(12_000L)
                stopScan()
            }
        } catch (se: SecurityException) {
            _lastError.value = "BLE scan blocked: ${se.message}"
            _connectionState.value = BleConnectionState.Error("Permission denied")
        } catch (e: Exception) {
            _lastError.value = "Failed to start BLE scan: ${e.message}"
            _connectionState.value = BleConnectionState.Error("Scan failed")
        }
    }

    override fun stopScan() {
        stopScanInternal()
        if (_connectionState.value is BleConnectionState.Scanning) {
            _connectionState.value = if (activeGatt != null) {
                val dev = activeGatt?.device
                BleConnectionState.Connected(
                    deviceName = safeDeviceName(dev),
                    address = dev?.address.orEmpty()
                )
            } else {
                BleConnectionState.Disconnected
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopScanInternal() {
        scanJob?.cancel()
        scanJob = null
        if (isScanning) {
            try {
                scanner?.stopScan(scanCallback)
            } catch (e: Exception) {
                Log.w(TAG, "stopScan error: ${e.message}")
            } finally {
                isScanning = false
            }
        }
    }

    @SuppressLint("MissingPermission")
    override fun connect(address: String) {
        val adapter = bluetoothAdapter
        if (adapter == null || !adapter.isEnabled) {
            _lastError.value = "Bluetooth adapter unavailable."
            return
        }
        if (!hasBleConnectPermission()) {
            _lastError.value = "BLUETOOTH_CONNECT permission required."
            return
        }

        stopScanInternal()
        closeGattInternal()
        assembler.reset()

        try {
            val device = adapter.getRemoteDevice(address)
            val name = safeDeviceName(device)
            _connectionState.value = BleConnectionState.Connecting(name)
            activeGatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        } catch (e: Exception) {
            _lastError.value = "BLE connect failed: ${e.message}"
            _connectionState.value = BleConnectionState.Error("Connect failed")
        }
    }

    override fun disconnect() {
        stopScanInternal()
        pollingJob?.cancel()
        pollingJob = null
        closeGattInternal()
        assembler.reset()
        _connectionState.value = BleConnectionState.Disconnected
    }

    @SuppressLint("MissingPermission")
    override fun setMosfetState(chargeEnabled: Boolean, dischargeEnabled: Boolean) {
        val gatt = activeGatt ?: return
        val characteristic = writeCharacteristic ?: return
        if (!hasBleConnectPermission()) {
            _lastError.value = "Missing BLUETOOTH_CONNECT permission for MOS write."
            return
        }
        val frame = JbdProtocolCodec.buildMosfetControlCommand(chargeEnabled, dischargeEnabled)
        writeBytes(gatt, characteristic, frame)
        // Follow up with BasicInfo query after brief delay to confirm new MOS bits
        scope.launch {
            delay(250L)
            writeCharacteristic?.let { ch ->
                activeGatt?.let { g ->
                    writeBytes(g, ch, JbdProtocolCodec.buildReadBasicInfoCommand())
                }
            }
        }
    }

    override fun clearError() {
        _lastError.value = null
    }

    fun release() {
        disconnect()
    }

    private val scanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device ?: return
            val address = device.address ?: return
            val name = safeDeviceName(device, result.scanRecord?.deviceName)
            val serviceUuids = result.scanRecord?.serviceUuids.orEmpty()
            val hasJbd = serviceUuids.any { it.uuid == JbdUuids.SERVICE_UUID } ||
                name.contains("JBD", ignoreCase = true) ||
                name.contains("xiaoxiang", ignoreCase = true) ||
                name.contains("BMS", ignoreCase = true)

            val item = BleDeviceItem(
                name = name,
                address = address,
                rssi = result.rssi,
                hasJbdService = hasJbd
            )

            _discoveredDevices.update { current ->
                val filtered = current.filterNot { it.address == address }
                (filtered + item).sortedWith(
                    compareByDescending<BleDeviceItem> { it.hasJbdService }
                        .thenByDescending { it.rssi }
                )
            }
        }

        override fun onScanFailed(errorCode: Int) {
            isScanning = false
            _lastError.value = "BLE scan error code: $errorCode"
            _connectionState.value = BleConnectionState.Error("Scan failed ($errorCode)")
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS && newState != BluetoothProfile.STATE_CONNECTED) {
                Log.w(TAG, "GATT error status=$status newState=$newState")
                pollingJob?.cancel()
                closeGattInternal()
                _lastError.value = "BMS connection lost (GATT status $status)."
                _connectionState.value = BleConnectionState.Disconnected
                return
            }

            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    if (!hasBleConnectPermission()) return
                    try {
                        gatt.requestMtu(247)
                    } catch (_: Exception) {
                        gatt.discoverServices()
                    }
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    pollingJob?.cancel()
                    closeGattInternal()
                    _connectionState.value = BleConnectionState.Disconnected
                }
            }
        }

        @SuppressLint("MissingPermission")
        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            if (hasBleConnectPermission()) {
                gatt.discoverServices()
            }
        }

        @SuppressLint("MissingPermission")
        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                _lastError.value = "Service discovery failed ($status)."
                disconnect()
                return
            }

            val service = gatt.getService(JbdUuids.SERVICE_UUID)
            if (service == null) {
                _lastError.value = "JBD BMS service 0xFF00 not found on device."
                disconnect()
                return
            }

            val notifyChar = service.getCharacteristic(JbdUuids.NOTIFY_CHAR_UUID)
            val writeChar = service.getCharacteristic(JbdUuids.WRITE_CHAR_UUID)
            if (notifyChar == null || writeChar == null) {
                _lastError.value = "JBD BMS characteristics 0xFF01/0xFF02 missing."
                disconnect()
                return
            }

            notifyCharacteristic = notifyChar
            writeCharacteristic = writeChar

            if (!hasBleConnectPermission()) return
            gatt.setCharacteristicNotification(notifyChar, true)
            val descriptor = notifyChar.getDescriptor(JbdUuids.CCCD_UUID)
            if (descriptor != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    gatt.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                } else {
                    @Suppress("DEPRECATION")
                    descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    @Suppress("DEPRECATION")
                    gatt.writeDescriptor(descriptor)
                }
            } else {
                onReadyForPolling(gatt)
            }
        }

        override fun onDescriptorWrite(
            gatt: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int
        ) {
            if (descriptor.uuid == JbdUuids.CCCD_UUID) {
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    onReadyForPolling(gatt)
                } else {
                    _lastError.value = "Failed to enable BMS notifications (status $status)."
                    disconnect()
                }
            }
        }

        @Deprecated("Deprecated in Android 13, kept for API 24-32 compatibility")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU &&
                characteristic.uuid == JbdUuids.NOTIFY_CHAR_UUID
            ) {
                @Suppress("DEPRECATION")
                val bytes = characteristic.value ?: return
                handleIncomingBytes(bytes)
            }
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            if (characteristic.uuid == JbdUuids.NOTIFY_CHAR_UUID) {
                handleIncomingBytes(value)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun onReadyForPolling(gatt: BluetoothGatt) {
        val device = gatt.device
        _connectionState.value = BleConnectionState.Connected(
            deviceName = safeDeviceName(device),
            address = device.address.orEmpty()
        )
        startPollingLoop()
    }

    private fun startPollingLoop() {
        pollingJob?.cancel()
        pollBasicNext = true
        pollingJob = scope.launch {
            while (isActive) {
                val gatt = activeGatt ?: break
                val writeChar = writeCharacteristic ?: break
                if (hasBleConnectPermission()) {
                    val cmd = if (pollBasicNext) {
                        JbdProtocolCodec.buildReadBasicInfoCommand()
                    } else {
                        JbdProtocolCodec.buildReadCellVoltagesCommand()
                    }
                    pollBasicNext = !pollBasicNext
                    writeBytes(gatt, writeChar, cmd)
                }
                delay(1000L)
            }
        }
    }

    private fun handleIncomingBytes(bytes: ByteArray) {
        val frames = assembler.append(bytes)
        if (frames.isEmpty()) return

        _snapshot.update { current ->
            var basic = current.basicInfo
            var cells = current.cellVoltages
            var decodedCount = current.framesDecoded

            for (frame in frames) {
                if (frame.status != 0x00) continue
                when (frame.command) {
                    JbdProtocolCodec.CMD_BASIC_INFO -> {
                        JbdProtocolCodec.parseBasicInfo(frame.payload)?.let {
                            basic = it
                            decodedCount++
                        }
                    }
                    JbdProtocolCodec.CMD_CELL_VOLTAGES -> {
                        JbdProtocolCodec.parseCellVoltages(frame.payload)?.let {
                            cells = it
                            decodedCount++
                        }
                    }
                }
            }

            current.copy(
                basicInfo = basic,
                cellVoltages = cells,
                lastUpdatedMs = System.currentTimeMillis(),
                framesDecoded = decodedCount,
                checksumErrors = assembler.checksumErrors
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun writeBytes(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        data: ByteArray
    ) {
        try {
            val writeType = if (
                (characteristic.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
            ) {
                BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            } else {
                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                gatt.writeCharacteristic(characteristic, data, writeType)
            } else {
                @Suppress("DEPRECATION")
                characteristic.writeType = writeType
                @Suppress("DEPRECATION")
                characteristic.value = data
                @Suppress("DEPRECATION")
                gatt.writeCharacteristic(characteristic)
            }
        } catch (e: Exception) {
            Log.w(TAG, "writeBytes error: ${e.message}")
            _lastError.value = "BLE write failed: ${e.message}"
        }
    }

    @SuppressLint("MissingPermission")
    private fun closeGattInternal() {
        notifyCharacteristic = null
        writeCharacteristic = null
        try {
            activeGatt?.let { gatt ->
                if (hasBleConnectPermission()) {
                    gatt.disconnect()
                    gatt.close()
                } else {
                    gatt.close()
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "closeGattInternal error: ${e.message}")
        } finally {
            activeGatt = null
        }
    }

    @SuppressLint("MissingPermission")
    private fun safeDeviceName(device: BluetoothDevice?, fallbackName: String? = null): String {
        val raw = try {
            if (hasBleConnectPermission()) device?.name else null
        } catch (_: SecurityException) {
            null
        }
        return raw?.takeIf { it.isNotBlank() }
            ?: fallbackName?.takeIf { it.isNotBlank() }
            ?: "Unknown BLE Device"
    }

    companion object {
        private const val TAG = "JbdBleManager"
    }
}
