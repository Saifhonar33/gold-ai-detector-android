import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothProfile
import android.annotation.SuppressLint

private val gattCallback = object : BluetoothGattCallback() {

    override fun onConnectionStateChange(
        gatt: BluetoothGatt,
        status: Int,
        newState: Int
    ) {
        runOnUiThread {

            if (status == BluetoothGatt.GATT_SUCCESS &&
                newState == BluetoothProfile.STATE_CONNECTED
            ) {
                bluetoothGatt = gatt
                connectionStatus = "CONNECTED"

                try {
                    gatt.discoverServices()
                } catch (_: SecurityException) {
                    scanError = "Bluetooth permission required"
                }

                toast("ESP32 BLE Connected")

            } else {
                connectionStatus = "DISCONNECTED"
                connectedDeviceName = "Not connected"

                try {
                    gatt.close()
                } catch (_: Exception) {
                }

                if (bluetoothGatt == gatt) {
                    bluetoothGatt = null
                }

                toast("Device disconnected")
            }

            if (currentPage == "Scan") renderPage()
            updateStatus()
        }
    }

    override fun onServicesDiscovered(
        gatt: BluetoothGatt,
        status: Int
    ) {
        runOnUiThread {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                toast("BLE services discovered")
            } else {
                scanError = "Service discovery failed"
            }

            if (currentPage == "Scan") renderPage()
        }
    }
}

private fun hasBlePermissions(): Boolean {
    return if (Build.VERSION.SDK_INT >= 31) {
        checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) ==
            PackageManager.PERMISSION_GRANTED &&
        checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) ==
            PackageManager.PERMISSION_GRANTED
    } else {
        checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
    }
}

private fun requestBlePermissions() {
    if (Build.VERSION.SDK_INT >= 31) {
        requestPermissions(
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT
            ),
            1001
        )
    } else {
        requestPermissions(
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION),
            1001
        )
    }
}

@SuppressLint("MissingPermission")
private fun startBleScan() {

    if (!hasBlePermissions()) {
        requestBlePermissions()
        toast("Allow Bluetooth permissions first")
        return
    }

    try {
        val adapter = bluetoothAdapter

        if (adapter == null || !adapter.isEnabled) {
            toast("Please turn on Bluetooth")
            return
        }

        bleScanner = adapter.bluetoothLeScanner

        if (bleScanner == null) {
            toast("BLE scanner unavailable")
            return
        }

        if (isScanning) return

        foundDevices.clear()
        scanError = ""

        bleScanner?.startScan(scanCallback)
        isScanning = true

        toast("Searching for BLE devices")

        if (currentPage == "Scan") renderPage()

    } catch (e: Exception) {
        isScanning = false
        scanError = e.message ?: "Scan failed"

        toast(scanError)

        if (currentPage == "Scan") renderPage()
    }
}

@SuppressLint("MissingPermission")
private fun stopBleScan() {

    try {
        if (isScanning) {
            bleScanner?.stopScan(scanCallback)
        }
    } catch (_: Exception) {
    }

    isScanning = false
}

@SuppressLint("MissingPermission")
private fun connectToDevice(device: BluetoothDevice) {

    if (!hasBlePermissions()) {
        requestBlePermissions()
        toast("Allow Bluetooth permission first")
        return
    }

    try {
        stopBleScan()

        try {
            bluetoothGatt?.disconnect()
            bluetoothGatt?.close()
        } catch (_: Exception) {
        }

        bluetoothGatt = null

        connectedDeviceName = device.name ?: "BLE Device"
        connectionStatus = "CONNECTING"
        scanError = ""

        renderPage()

        bluetoothGatt = device.connectGatt(
            this,
            false,
            gattCallback,
            BluetoothDevice.TRANSPORT_LE
        )

    } catch (e: Exception) {
        connectionStatus = "DISCONNECTED"
        scanError = e.message ?: "Connection failed"
        renderPage()
    }
}

@SuppressLint("MissingPermission")
private fun disconnectDevice() {

    try {
        bluetoothGatt?.disconnect()
    } catch (_: Exception) {
        connectionStatus = "DISCONNECTED"
        renderPage()
    }
}

private fun scanPage() {

    addTitle(
        tr("ADVANCED SCAN CENTER", "پرمختللی سکین مرکز"),
        tr("BLE connection and detector monitor",
            "د بلوتوث اتصال او د کشف سیستم څار")
    )

    card(
        tr("CONNECTION STATUS", "د اتصال حالت"),
        "STATUS: $connectionStatus\nDEVICE: $connectedDeviceName\nSCANNING: $isScanning"
    )

    card(
        tr("DETECTOR HARDWARE", "د کشف هارډویر"),
        "Controller: ESP32-S3\nProtocol: Bluetooth LE\nDetection mode: PI\nSensor: Waiting for data"
    )

    addButton(
        content,
        tr("START DEVICE SEARCH", "د وسیلې لټون پیل کړه")
    ) {
        startBleScan()
    }

    addButton(
        content,
        tr("STOP SEARCH", "لټون بند کړه")
    ) {
        stopBleScan()
        renderPage()
    }

    addButton(
        content,
        tr("DISCONNECT DEVICE", "وسیله قطع کړه")
    ) {
        disconnectDevice()
    }

    card(
        tr("DISCOVERED DEVICES", "پیدا شوي وسایل"),
        "Devices found: ${foundDevices.size}"
    )

    if (foundDevices.isEmpty()) {
        card(
            tr("NO DEVICES FOUND", "وسیله نه ده پیدا شوې"),
            tr("Turn on ESP32-S3 and start searching.",
                "ESP32-S3 چالان کړه او لټون پیل کړه.")
        )
    }

    for (device in foundDevices.toList()) {

        val name = try {
            device.name ?: "Unknown BLE Device"
        } catch (_: SecurityException) {
            "BLE Device"
        }

        val address = try {
            device.address
        } catch (_: SecurityException) {
            "Unavailable"
        }

        card(name, "Address: $address")

        addButton(
            content,
            tr("CONNECT TO THIS DEVICE", "له دې وسیلې سره وصل شه")
        ) {
            connectToDevice(device)
        }
    }

    card(
        tr("LIVE SENSOR MONITOR", "د سنسر ژوندی څار"),
        "Signal: $sensorSignal\nNoise: $sensorNoise\nStability: $sensorStability\nReceived packets: $receivedPackets"
    )

    card(
        tr("BLE COMMUNICATION", "د بلوتوث اړیکه"),
        "Bluetooth LE scanning: Available\nDevice connection: Available\nService discovery: Available\nSensor data: Waiting for ESP32 firmware"
    )

    if (scanError.isNotEmpty()) {
        card(
            tr("SYSTEM MESSAGE", "د سیستم پیغام"),
            scanError
        )
    }

    card(
        tr("DETECTION STATUS", "د کشف حالت"),
        tr(
            "Waiting for real sensor measurements. Gold detection is not active yet.",
            "د حقیقي سنسر معلوماتو ته انتظار. د سرو زرو کشف لا فعال نه دی."
        )
    )
}
