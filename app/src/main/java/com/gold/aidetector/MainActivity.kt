package com.gold.aidetector

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import org.json.JSONArray
import java.util.UUID

/**
 * GOLD AI DETECTOR — Titanium Premium
 *
 * Hardware contract:
 * ESP32-S3 DevKitC + BLE Nordic UART Service (NUS)
 * Service:       6E400001-B5A3-F393-E0A9-E50E24DCCA9E
 * RX (phone->ESP):6E400002-B5A3-F393-E0A9-E50E24DCCA9E (WRITE)
 * TX (ESP->phone):6E400003-B5A3-F393-E0A9-E50E24DCCA9E (NOTIFY)
 *
 * Expected newline-delimited JSON packet:
 * {"type":"sensor","signal":1250,"noise":35,"stability":96,"battery":82,"sequence":1}
 *
 * Values above are examples only. No real detection is claimed until hardware,
 * calibration and a validated analysis model are connected.
 */
class MainActivity : Activity() {

    private val bg = Color.rgb(13, 16, 20)
    private val panel = Color.rgb(27, 32, 38)
    private val panel2 = Color.rgb(36, 42, 49)
    private val titanium = Color.rgb(174, 183, 191)
    private val platinum = Color.rgb(239, 242, 244)
    private val champagne = Color.rgb(205, 176, 112)
    private val muted = Color.rgb(132, 143, 153)
    private val green = Color.rgb(88, 190, 139)
    private val red = Color.rgb(218, 105, 105)

    private val pages = listOf("Home", "Scan", "AI Analysis", "3D Ground", "Minerals", "History", "Settings")
    private var currentPage = "Home"
    private var isPashto = false
    private var demoMode = true
    private var scanning = false
    private var connected = false
    private var gatt: BluetoothGatt? = null
    private var txCharacteristic: BluetoothGattCharacteristic? = null
    private var rxBuffer = StringBuilder()
    private var selectedDevice: BluetoothDevice? = null

    private var signal = 0
    private var noise = 0
    private var stability = 0
    private var battery = -1
    private var packetCount = 0
    private var lastPacket = "No sensor packet received"
    private val history = mutableListOf<String>()

    private lateinit var root: LinearLayout
    private lateinit var content: LinearLayout
    private lateinit var statusText: TextView
    private lateinit var bluetoothAdapter: BluetoothAdapter
    private val handler = Handler(Looper.getMainLooper())

    private val nusService = UUID.fromString("6E400001-B5A3-F393-E0A9-E50E24DCCA9E")
    private val nusRx = UUID.fromString("6E400002-B5A3-F393-E0A9-E50E24DCCA9E")
    private val nusTx = UUID.fromString("6E400003-B5A3-F393-E0A9-E50E24DCCA9E")
    private val cccd = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    private val demoRunnable = object : Runnable {
        override fun run() {
            if (demoMode && currentPage == "Scan") {
                // Clearly labelled simulated values; never presented as real sensor data.
                signal = (700..1450).random()
                noise = (18..65).random()
                stability = (78..98).random()
                battery = 100
                refreshPage()
            }
            handler.postDelayed(this, 1500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val manager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        bluetoothAdapter = manager.adapter
        loadHistory()
        buildShell()
        showPage("Home")
        handler.post(demoRunnable)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        stopBleScan()
        gatt?.close()
        gatt = null
        super.onDestroy()
    }

    private fun buildShell() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
            setPadding(dp(16), dp(12), dp(16), dp(8))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, dp(12))
        }
        header.addView(label("AFGHAN GOLD AI DETECTOR", 18, platinum, true))
        header.addView(label("TITANIUM PREMIUM  •  ESP32-S3 READY", 10, champagne, true))
        statusText = label(statusLabel(), 11, muted, false)
        statusText.setPadding(0, dp(8), 0, 0)
        header.addView(statusText)
        root.addView(header)

        val scroll = ScrollView(this).apply { isFillViewport = true }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(12))
        }
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val navScroll = ScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val nav = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        pages.forEach { page ->
            nav.addView(actionButton(shortName(page), champagne, bg) { showPage(page) },
                LinearLayout.LayoutParams(dp(104), dp(44)).apply { setMargins(dp(3), dp(5), dp(3), dp(5)) })
        }
        navScroll.addView(nav)
        root.addView(navScroll)
        setContentView(root)
    }

    private fun showPage(page: String) {
        currentPage = page
        content.removeAllViews()
        when (page) {
            "Home" -> homePage()
            "Scan" -> scanPage()
            "AI Analysis" -> aiPage()
            "3D Ground" -> groundPage()
            "Minerals" -> mineralsPage()
            "History" -> historyPage()
            "Settings" -> settingsPage()
        }
        statusText.text = statusLabel()
    }

    private fun refreshPage() {
        if (::content.isInitialized) showPage(currentPage)
    }

    private fun homePage() {
        title(if (isPashto) "اصلي صفحه" else "Command Center")
        panelCard {
            addView(label("SYSTEM STATUS", 10, champagne, true))
            addView(label(if (connected) "ESP32-S3 CONNECTED" else "HARDWARE NOT CONNECTED", 18,
                if (connected) green else titanium, true))
            addView(label(if (demoMode) "DEMO MODE — SIMULATED DATA" else "LIVE MODE — WAITING FOR SENSOR",
                11, muted, true))
        }
        metricRow("Signal", if (demoMode) signal.toString() else "—", "Noise", if (demoMode) noise.toString() else "—")
        metricRow("Stability", if (demoMode) "$stability%" else "—", "Battery", if (battery >= 0) "$battery%" else "—")
        panelCard {
            addView(label("PROJECT ARCHITECTURE", 11, champagne, true))
            addView(label("ESP32-S3 DevKitC  →  PI Sensor Front-End  →  BLE NUS  →  Android App",
                13, platinum, false))
            addView(label("Gold/mineral identification is not active until real sensor data, calibration and a validated model are available.",
                11, muted, false))
        }
        actionButton("OPEN SCAN", champagne, bg) { showPage("Scan") }
    }

    private fun scanPage() {
        title("Live Scan")
        panelCard {
            addView(label(if (demoMode) "DEMO MODE ACTIVE" else "LIVE SENSOR MODE", 12,
                if (demoMode) champagne else green, true))
            addView(label(if (demoMode) "Displayed values are simulated." else "Waiting for ESP32-S3 sensor packets.",
                11, muted, false))
        }
        metricRow("Signal", if (demoMode || packetCount > 0) signal.toString() else "—",
            "Noise", if (demoMode || packetCount > 0) noise.toString() else "—")
        metricRow("Stability", if (demoMode || packetCount > 0) "$stability%" else "—",
            "Battery", if (battery >= 0) "$battery%" else "—")
        panelCard {
            addView(label("DATA LINK", 10, champagne, true))
            addView(label(lastPacket, 12, platinum, false))
            addView(label("Packets received: $packetCount", 11, muted, false))
        }
        actionButton(if (demoMode) "SWITCH TO LIVE MODE" else "SWITCH TO DEMO MODE",
            panel2, platinum) {
            demoMode = !demoMode
            signal = 0; noise = 0; stability = 0; battery = -1
            refreshPage()
        }
        actionButton("SCAN FOR ESP32-S3", champagne, bg) { startBleScan() }
        actionButton("STOP BLUETOOTH SCAN", panel2, platinum) { stopBleScan() }
        actionButton(if (connected) "DISCONNECT DEVICE" else "DISCONNECT",
            panel2, platinum) { disconnectDevice() }
    }

    private fun aiPage() {
        title("AI Analysis")
        panelCard {
            addView(label("ANALYSIS ENGINE: NOT YET TRAINED", 12, champagne, true))
            addView(label("The app currently has no validated gold/mineral classification model. It will only analyse real, calibrated sensor records after the hardware protocol is verified.",
                12, platinum, false))
        }
        metricRow("Input packets", packetCount.toString(), "Data source", if (demoMode) "Demo" else "Live")
        panelCard {
            addView(label("PLANNED PIPELINE", 11, champagne, true))
            addView(label("Signal conditioning → Noise rejection → Ground calibration → Feature extraction → Validated classification",
                13, platinum, false))
        }
    }

    private fun groundPage() {
        title("3D Ground")
        panelCard {
            addView(label("GROUND SCAN VISUALIZATION", 11, champagne, true))
            addView(label("3D mapping will activate after calibrated position/depth samples are available. Current screen is a framework preview only.",
                12, platinum, false))
            addView(label("No real target position or depth is being displayed.", 11, muted, false))
        }
        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        repeat(5) {
            val row = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.HORIZONTAL }
            repeat(5) {
                val cell = TextView(this@MainActivity).apply {
                    text = "·"
                    textSize = 25f
                    gravity = Gravity.CENTER
                    setTextColor(muted)
                    background = rounded(panel2, 8)
                }
                row.addView(cell, LinearLayout.LayoutParams(0, dp(42), 1f).apply {
                    setMargins(dp(3), dp(3), dp(3), dp(3))
                })
            }
            grid.addView(row)
        }
        content.addView(grid)
    }

    private fun mineralsPage() {
        title("Mineral Library")
        listOf(
            "Gold — requires validated sensor signature",
            "Iron — reference profile to be added",
            "Copper — reference profile to be added",
            "Silver — reference profile to be added",
            "Aluminium — reference profile to be added"
        ).forEach { item ->
            panelCard { addView(label(item, 13, platinum, false)) }
        }
        panelCard {
            addView(label("IMPORTANT", 10, champagne, true))
            addView(label("These are planned reference categories, not detected results. The app cannot identify a mineral from placeholder values.",
                11, muted, false))
        }
    }

    private fun historyPage() {
        title("Scan History")
        if (history.isEmpty()) {
            panelCard { addView(label("No saved real scans yet.", 13, muted, false)) }
        } else {
            history.forEach { item -> panelCard { addView(label(item, 12, platinum, false)) } }
        }
        actionButton("SAVE CURRENT RECORD", champagne, bg) {
            if (!demoMode && packetCount > 0) {
                history.add(0, "Signal $signal | Noise $noise | Stability $stability% | Battery $battery%")
                saveHistory()
                Toast.makeText(this, "Record saved in this session", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Connect hardware and receive a real packet first", Toast.LENGTH_LONG).show()
            }
            refreshPage()
        }
        actionButton("CLEAR SESSION HISTORY", panel2, platinum) {
            history.clear()
            saveHistory()
            refreshPage()
        }
    }

    private fun settingsPage() {
        title("System Settings")
        panelCard {
            addView(label("HARDWARE PROFILE", 10, champagne, true))
            addView(label("ESP32-S3 DevKitC • PI Detector • BLE NUS", 13, platinum, false))
            addView(label("Protocol version: 1.0 • JSON UTF-8 • newline-delimited packets",
                11, muted, false))
        }
        actionButton(if (isPashto) "Switch to English" else "ژبه پښتو ته واړوئ", panel2, platinum) {
            isPashto = !isPashto
            refreshPage()
        }
        actionButton("REQUEST SENSOR STATUS", champagne, bg) {
            sendCommand("""{"type":"command","name":"status"}""")
        }
        panelCard {
            addView(label("NUS UUIDs", 10, champagne, true))
            addView(label("Service: $nusService\nWrite: $nusRx\nNotify: $nusTx", 10, muted, false))
        }
    }


    private fun loadHistory() {
        val raw = getSharedPreferences("detector_history", MODE_PRIVATE)
            .getString("records", "[]") ?: "[]"
        try {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) history.add(array.getString(i))
        } catch (_: Exception) {
            history.clear()
        }
    }

    private fun saveHistory() {
        val array = JSONArray()
        history.take(100).forEach { array.put(it) }
        getSharedPreferences("detector_history", MODE_PRIVATE)
            .edit().putString("records", array.toString()).apply()
    }

    private fun title(value: String) {
        content.addView(label(value, 23, platinum, true).apply {
            setPadding(0, dp(8), 0, dp(14))
        })
    }

    private fun metricRow(name1: String, value1: String, name2: String, value2: String) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(metricCard(name1, value1), LinearLayout.LayoutParams(0, dp(92), 1f).apply {
            setMargins(0, dp(4), dp(5), dp(4))
        })
        row.addView(metricCard(name2, value2), LinearLayout.LayoutParams(0, dp(92), 1f).apply {
            setMargins(dp(5), dp(4), 0, dp(4))
        })
        content.addView(row)
    }

    private fun metricCard(name: String, value: String): View {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = rounded(panel, 15)
            addView(label(name.uppercase(), 9, muted, true))
            addView(label(value, 22, champagne, true))
        }
    }

    private fun panelCard(block: LinearLayout.() -> Unit) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(14), dp(15), dp(14))
            background = rounded(panel, 16)
        }
        card.block()
        content.addView(card, LinearLayout.LayoutParams(-1, -2).apply {
            setMargins(0, dp(5), 0, dp(7))
        })
    }

    private fun actionButton(text: String, color: Int, textColor: Int, click: () -> Unit): Button {
        return Button(this).apply {
            this.text = text
            isAllCaps = false
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(textColor)
            background = rounded(color, 12)
            setOnClickListener { click() }
        }
    }

    private fun label(text: String, size: Int, color: Int, bold: Boolean): TextView =
        TextView(this).apply {
            this.text = text
            textSize = size.toFloat()
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(3), 0, dp(3))
        }

    private fun rounded(color: Int, radius: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            setStroke(dp(1), Color.rgb(48, 56, 64))
        }

    private fun shortName(page: String): String = when (page) {
        "AI Analysis" -> "AI"
        "3D Ground" -> "3D"
        else -> page
    }

    private fun statusLabel(): String =
        "BLE: ${if (connected) "CONNECTED" else "DISCONNECTED"}  •  MODE: ${if (demoMode) "DEMO" else "LIVE"}"

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    // ---------------- BLE / NUS ----------------

    private fun hasPermission(permission: String): Boolean =
        Build.VERSION.SDK_INT < 23 || checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private fun requiredBlePermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }

    private fun ensureBlePermissions(onGranted: () -> Unit) {
        val missing = requiredBlePermissions().filterNot { hasPermission(it) }
        if (missing.isEmpty()) onGranted()
        else if (Build.VERSION.SDK_INT >= 23) requestPermissions(missing.toTypedArray(), 410)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 410 && grantResults.isNotEmpty() &&
            grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
            startBleScan()
        } else if (requestCode == 410) {
            Toast.makeText(this, "Bluetooth permission is required", Toast.LENGTH_LONG).show()
        }
    }

    private var activeScanCallback: ScanCallback? = null

    @SuppressLint("MissingPermission")
    private fun startBleScan() {
        ensureBlePermissions {
            if (!bluetoothAdapter.isEnabled) {
                Toast.makeText(this, "Please turn on Bluetooth", Toast.LENGTH_LONG).show()
                return@ensureBlePermissions
            }
            val scanner = bluetoothAdapter.bluetoothLeScanner
            if (scanner == null) {
                Toast.makeText(this, "BLE scanner unavailable", Toast.LENGTH_LONG).show()
                return@ensureBlePermissions
            }
            stopBleScan()
            demoMode = false
            activeScanCallback = object : ScanCallback() {
                override fun onScanResult(callbackType: Int, result: ScanResult) {
                    val device = result.device
                    val name = device.name ?: result.scanRecord?.deviceName ?: "Unknown BLE device"
                    runOnUiThread {
                        Toast.makeText(this@MainActivity, "Found: $name", Toast.LENGTH_SHORT).show()
                        // Connect only to a device advertising the configured NUS service.
                        val hasNus = result.scanRecord?.serviceUuids?.any {
                            it.uuid == nusService
                        } == true
                        if (hasNus && !connected) {
                            stopBleScan()
                            connectDevice(device)
                        }
                    }
                }

                override fun onScanFailed(errorCode: Int) {
                    runOnUiThread {
                        Toast.makeText(this@MainActivity, "BLE scan failed: $errorCode", Toast.LENGTH_LONG).show()
                    }
                }
            }
            try {
                scanner.startScan(activeScanCallback)
                scanning = true
                handler.postDelayed({ stopBleScan() }, 12000)
                Toast.makeText(this, "Searching for ESP32-S3 NUS device…", Toast.LENGTH_SHORT).show()
                statusText.text = statusLabel()
            } catch (e: Exception) {
                Toast.makeText(this, "Could not start BLE scan: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopBleScan() {
        val callback = activeScanCallback ?: return
        try { bluetoothAdapter.bluetoothLeScanner?.stopScan(callback) } catch (_: Exception) {}
        activeScanCallback = null
        scanning = false
    }

    @SuppressLint("MissingPermission")
    private fun connectDevice(device: BluetoothDevice) {
        ensureBlePermissions {
            selectedDevice = device
            gatt?.close()
            gatt = device.connectGatt(this, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
            Toast.makeText(this, "Connecting to ${device.name ?: "ESP32-S3"}", Toast.LENGTH_SHORT).show()
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            runOnUiThread {
                if (status == BluetoothGatt.GATT_SUCCESS &&
                    newState == BluetoothProfile.STATE_CONNECTED) {
                    connected = true
                    gatt = g
                    if (Build.VERSION.SDK_INT >= 31 && !hasPermission(Manifest.permission.BLUETOOTH_CONNECT)) {
                        requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 410)
                    } else {
                        g.discoverServices()
                    }
                } else {
                    connected = false
                    txCharacteristic = null
                    g.close()
                    if (gatt == g) gatt = null
                }
                statusText.text = statusLabel()
                if (currentPage == "Home" || currentPage == "Scan") refreshPage()
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) return
            val service = g.getService(nusService)
            val tx = service?.getCharacteristic(nusTx)
            val rx = service?.getCharacteristic(nusRx)
            if (tx == null || rx == null) {
                runOnUiThread {
                    Toast.makeText(this@MainActivity, "NUS service/characteristics not found", Toast.LENGTH_LONG).show()
                }
                return
            }
            txCharacteristic = rx
            enableNotifications(g, tx)
            runOnUiThread {
                Toast.makeText(this@MainActivity, "NUS service ready", Toast.LENGTH_SHORT).show()
                statusText.text = statusLabel()
            }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                sendCommand("""{"type":"command","name":"hello","protocol":1}""")
            }
        }

        @Deprecated("Deprecated on newer Android versions; retained for API 23-32")
        override fun onCharacteristicChanged(
            g: BluetoothGatt, characteristic: BluetoothGattCharacteristic
        ) {
            if (characteristic.uuid == nusTx) parseIncoming(characteristic.value)
        }

        override fun onCharacteristicChanged(
            g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray
        ) {
            if (characteristic.uuid == nusTx) parseIncoming(value)
        }
    }

    @SuppressLint("MissingPermission")
    private fun enableNotifications(g: BluetoothGatt, tx: BluetoothGattCharacteristic) {
        g.setCharacteristicNotification(tx, true)
        val descriptor = tx.getDescriptor(cccd) ?: return
        descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        g.writeDescriptor(descriptor)
    }

    private fun parseIncoming(bytes: ByteArray) {
        val text = bytes.toString(Charsets.UTF_8)
        synchronized(rxBuffer) {
            rxBuffer.append(text)
            while (true) {
                val end = rxBuffer.indexOf("\n")
                if (end < 0) break
                val line = rxBuffer.substring(0, end).trim()
                rxBuffer.delete(0, end + 1)
                if (line.isNotEmpty()) parsePacket(line)
            }
            // Prevent unbounded memory use if firmware omits newline.
            if (rxBuffer.length > 4096) rxBuffer.clear()
        }
    }

    private fun parsePacket(line: String) {
        try {
            val json = JSONObject(line)
            if (json.optString("type") != "sensor") return
            val newSignal = json.optInt("signal", -1)
            val newNoise = json.optInt("noise", -1)
            val newStability = json.optInt("stability", -1)
            val newBattery = json.optInt("battery", -1)
            if (newSignal < 0 || newNoise < 0 || newStability !in 0..100) return
            runOnUiThread {
                signal = newSignal
                noise = newNoise
                stability = newStability
                battery = newBattery
                packetCount++
                lastPacket = "Last valid sensor packet received"
                demoMode = false
                if (currentPage == "Scan" || currentPage == "Home") refreshPage()
            }
        } catch (_: Exception) {
            // Invalid/incomplete JSON packet is ignored, never treated as a detection.
        }
    }

    @SuppressLint("MissingPermission")
    private fun sendCommand(message: String) {
        val currentGatt = gatt ?: return
        val characteristic = txCharacteristic ?: return
        if (!connected) return
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                currentGatt.writeCharacteristic(
                    characteristic, message.toByteArray(Charsets.UTF_8),
                    BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                )
            } else {
                @Suppress("DEPRECATION")
                characteristic.value = message.toByteArray(Charsets.UTF_8)
                @Suppress("DEPRECATION")
                characteristic.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                @Suppress("DEPRECATION")
                currentGatt.writeCharacteristic(characteristic)
            }
        } catch (e: Exception) {
            Toast.makeText(this, "BLE command failed: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    @SuppressLint("MissingPermission")
    private fun disconnectDevice() {
        try { gatt?.disconnect() } catch (_: Exception) {}
        connected = false
        txCharacteristic = null
        statusText.text = statusLabel()
        refreshPage()
    }
}
