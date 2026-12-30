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
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.media.AudioManager
import android.media.ToneGenerator
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.ArrayDeque
import java.util.Locale
import java.util.UUID

class MainActivity : Activity() {

    private companion object {
        val UART_SERVICE_UUID: UUID = UUID.fromString("6E400001-B5A3-F393-E0A9-E50E24DCCA9E")
        val UART_RX_UUID: UUID = UUID.fromString("6E400002-B5A3-F393-E0A9-E50E24DCCA9E")
        val UART_TX_UUID: UUID = UUID.fromString("6E400003-B5A3-F393-E0A9-E50E24DCCA9E")
        val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805F9B34FB")
    }

    // TITANIUM PREMIUM DESIGN SYSTEM
    private val bgColor = Color.rgb(13, 16, 19)          // graphite black
    private val surfaceColor = Color.rgb(27, 32, 37)    // titanium panel
    private val surfaceAlt = Color.rgb(36, 42, 48)
    private val platinum = Color.rgb(229, 233, 236)
    private val titanium = Color.rgb(169, 178, 185)
    private val champagne = Color.rgb(190, 166, 125) // restrained premium accent
    private val electricCyan = Color.rgb(83, 190, 210)
    private val steelBlue = Color.rgb(49, 78, 91)
    private val muted = Color.rgb(145, 155, 163)
    private val lineColor = Color.rgb(65, 74, 81)
    private val green = Color.rgb(105, 177, 139)
    private val red = Color.rgb(202, 112, 105)

    private lateinit var root: LinearLayout
    private lateinit var content: LinearLayout
    private lateinit var statusText: TextView
    private val telemetryViews = mutableListOf<TextView>()
    private val sectionAnchors = mutableMapOf<String, View>()
    private var dashboardScroll: ScrollView? = null
    private var spectrumGraph: DigitalSpectrumView? = null
    private var spectrumStatusText: TextView? = null
    private val signalSamples = ArrayDeque<Int>()
    private var signalIsElevated = false
    private var alarmToneGenerator: ToneGenerator? = null
    private var lastAlarmAtMs = 0L

    private var pashto = false
    private var currentSection = "DASHBOARD"

    // BLUETOOTH LOW ENERGY
    private val bluetoothManager by lazy {
        getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    }
    private val bluetoothAdapter: BluetoothAdapter?
        get() = bluetoothManager.adapter

    private var bleScanner: BluetoothLeScanner? = null
    private var bluetoothGatt: BluetoothGatt? = null
    private var isScanning = false
    private var connectionStatus = "DISCONNECTED"
    private var connectedDeviceName = "Not connected"
    private var scanError = ""
    private var rxCharacteristic: BluetoothGattCharacteristic? = null
    private var txCharacteristic: BluetoothGattCharacteristic? = null
    private var notificationsReady = false
    private val packetBuffer = StringBuilder()
    private var scanActive = false
    private var sensorBattery = "--"
    private val historyDb by lazy { ScanHistoryDb(this) }
    private val foundDevices = mutableListOf<BluetoothDevice>()

    // Live values are populated only by valid ESP32 sensor packets.
    private var sensorSignal = "--"
    private var sensorNoise = "--"
    private var sensorStability = "--"
    private var sensorSignalValue: Int? = null
    private var sensorNoiseValue: Int? = null
    private var sensorStabilityValue: Int? = null
    private var receivedPackets = 0
    private var sensitivity = 50

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            runOnUiThread {
                try {
                    val address = result.device.address
                    if (foundDevices.none { safeAddress(it) == address }) {
                        foundDevices.add(result.device)
                        if (currentSection == "DEVICE") renderPage()
                    }
                } catch (_: SecurityException) {
                    scanError = "Bluetooth permission required"
                }
            }
        }

        override fun onScanFailed(errorCode: Int) {
            runOnUiThread {
                isScanning = false
                scanError = "BLE scan failed: $errorCode"
                renderPage()
            }
        }
    }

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
                    scanError = ""
                    try {
                        gatt.discoverServices()
                    } catch (_: SecurityException) {
                        scanError = "Bluetooth connect permission required"
                    }
                } else {
                    if (bluetoothGatt == gatt) bluetoothGatt = null
                    rxCharacteristic = null
                    txCharacteristic = null
                    notificationsReady = false
                    scanActive = false
                    signalSamples.clear()
                    signalIsElevated = false
                    sensorSignalValue = null
                    sensorNoiseValue = null
                    sensorStabilityValue = null
                    sensorSignal = "--"
                    sensorNoise = "--"
                    sensorStability = "--"
                    spectrumGraph?.setLiveSamples(emptyList(), false)
                    spectrumStatusText?.text = "WAITING FOR ESP32-S3 SENSOR DATA"
                    spectrumStatusText?.setTextColor(muted)
                    connectionStatus = "DISCONNECTED"
                    connectedDeviceName = "Not connected"
                    try { gatt.close() } catch (_: Exception) { }
                }
                updateStatus()
                renderPage()
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                runOnUiThread {
                    scanError = "Service discovery failed: $status"
                    renderPage()
                }
                return
            }
            val service = gatt.getService(UART_SERVICE_UUID)
            val tx = service?.getCharacteristic(UART_TX_UUID)
            val rx = service?.getCharacteristic(UART_RX_UUID)
            if (service == null || tx == null || rx == null) {
                runOnUiThread {
                    scanError = "Nordic UART service/characteristics not found. Check ESP32 firmware UUIDs."
                    renderPage()
                }
                return
            }
            txCharacteristic = tx
            rxCharacteristic = rx
            try {
                val enabled = gatt.setCharacteristicNotification(tx, true)
                val cccd = tx.getDescriptor(CCCD_UUID)
                if (!enabled || cccd == null) {
                    runOnUiThread {
                        scanError = "Could not enable sensor notifications (CCCD missing)"
                        renderPage()
                    }
                    return
                }
                val result = if (Build.VERSION.SDK_INT >= 33) {
                    gatt.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                } else {
                    @Suppress("DEPRECATION")
                    cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    @Suppress("DEPRECATION")
                    if (gatt.writeDescriptor(cccd)) BluetoothGatt.GATT_SUCCESS else BluetoothGatt.GATT_FAILURE
                }
                if (Build.VERSION.SDK_INT >= 33 && result != BluetoothGatt.GATT_SUCCESS) {
                    runOnUiThread {
                        scanError = "Notification setup failed: $result"
                        renderPage()
                    }
                }
            } catch (e: SecurityException) {
                runOnUiThread {
                    scanError = "Bluetooth permission required to enable notifications"
                    renderPage()
                }
            }
        }

        override fun onDescriptorWrite(
            gatt: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int
        ) {
            runOnUiThread {
                if (descriptor.uuid == CCCD_UUID && status == BluetoothGatt.GATT_SUCCESS) {
                    notificationsReady = true
                    scanError = ""
                    toast("ESP32 sensor stream is ready")
                } else {
                    scanError = "Notification descriptor write failed: $status"
                }
                renderPage()
            }
        }

        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            if (characteristic.uuid == UART_TX_UUID) {
                handleIncomingBytes(characteristic.value ?: byteArrayOf())
            }
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            if (characteristic.uuid == UART_TX_UUID) handleIncomingBytes(value)
        }
    }

    private fun handleIncomingBytes(bytes: ByteArray) {
        if (bytes.isEmpty()) return
        val text = bytes.toString(Charsets.UTF_8)
        synchronized(packetBuffer) {
            packetBuffer.append(text)
            while (true) {
                val newline = packetBuffer.indexOf("\n")
                if (newline < 0) break
                val line = packetBuffer.substring(0, newline).trim()
                packetBuffer.delete(0, newline + 1)
                if (line.isNotEmpty()) parseSensorPacket(line)
            }
            // Prevent malformed/unterminated input from growing forever.
            if (packetBuffer.length > 8192) packetBuffer.setLength(0)
        }
    }

    private fun parseSensorPacket(line: String) {
        try {
            val json = JSONObject(line)
            if (json.optString("type") != "sensor") return
            val signal = json.optInt("signal", -1)
            val noise = json.optInt("noise", -1)
            val stability = json.optInt("stability", -1)
            val battery = json.optInt("battery", -1)
            if (signal < 0 || noise < 0 || stability < 0) return
            runOnUiThread {
                sensorSignal = signal.toString()
                sensorNoise = noise.toString()
                sensorStability = stability.toString()
                sensorSignalValue = signal
                sensorNoiseValue = noise
                sensorStabilityValue = stability
                signalSamples.addLast(signal)
                while (signalSamples.size > 48) signalSamples.removeFirst()
                signalIsElevated = isElevatedStableSignal(signal, noise, stability)
                if (battery in 0..100) sensorBattery = "$battery%"
                receivedPackets++
                updateStatus()
                refreshTelemetryViews()
                spectrumGraph?.setLiveSamples(signalSamples.toList(), signalIsElevated)
                spectrumStatusText?.text = if (signalIsElevated)
                    "ELEVATED STABLE SIGNAL • CHECK TARGET" else "LIVE SENSOR SIGNAL • NORMAL RANGE"
                spectrumStatusText?.setTextColor(if (signalIsElevated) red else muted)
                updateSignalAlarm(signal, noise, stability)
            }
        } catch (_: Exception) {
            // Ignore malformed lines; never present unvalidated data as a reading.
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bgColor
        window.navigationBarColor = bgColor
        if (Build.VERSION.SDK_INT >= 29) {
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
        }
        renderPage()
    }

    @Deprecated("Deprecated in Android API; retained for compatibility with the current permission flow")
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 1001) {
            if (grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
                toast("Bluetooth permissions granted. Start searching again.")
                scanError = ""
            } else {
                scanError = "Bluetooth permissions were denied"
                toast(scanError)
            }
            renderPage()
        }
    }

    @Deprecated("Deprecated in Android API; retained for compatibility")
    override fun onBackPressed() {
        if (currentSection != "DASHBOARD") {
            currentSection = "DASHBOARD"
            renderPage()
        } else {
            super.onBackPressed()
        }
    }

    override fun onDestroy() {
        stopBleScan()
        try {
            bluetoothGatt?.disconnect()
            bluetoothGatt?.close()
        } catch (_: Exception) {
        }
        bluetoothGatt = null
        historyDb.close()
        try { alarmToneGenerator?.release() } catch (_: Exception) { }
        alarmToneGenerator = null
        super.onDestroy()
    }

    private fun tr(en: String, ps: String): String = if (pashto) ps else en

    // DASHBOARD + INDIVIDUAL MODULE PAGES
    private fun renderPage() {
        telemetryViews.clear()
        sectionAnchors.clear()
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bgColor)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(15), dp(18), dp(10))
        }
        header.addView(label("AFGHAN GOLD", 21f, platinum, true))
        header.addView(
            label("AI DETECTOR  /  TITANIUM PREMIUM", 10f, electricCyan, true).apply {
                setPadding(0, dp(3), 0, dp(8))
            }
        )
        statusText = label("", 11f, if (connectionStatus == "CONNECTED") green else muted)
        header.addView(statusText)
        val headerRule = View(this).apply {
            background = rounded(electricCyan, 2, electricCyan)
        }
        header.addView(headerRule, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(2)
        ).apply { topMargin = dp(10) })
        root.addView(header)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
        }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(13), dp(15), dp(28))
        }
        scroll.addView(content)
        dashboardScroll = scroll
        root.addView(scroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        setContentView(root)
        updateStatus()

        if (currentSection == "DASHBOARD") {
            // Main page contains only the live spectrum and the nine module buttons.
            addDigitalSpectrumPanel()
            addModuleGrid()
            return
        }

        fullButton("← BACK TO MAIN MENU") {
            currentSection = "DASHBOARD"
            renderPage()
        }

        when (currentSection) {
            "DETECTOR" -> homePage()
            "SCAN" -> scanPage()
            "AI" -> aiPage()
            "GROUND" -> groundPage()
            "MINERALS" -> mineralsPage()
            "HISTORY" -> historyPage()
            "SETTINGS" -> settingsPage()
            "DEVICE" -> devicePage()
            "CALIBRATION" -> calibrationPage()
            else -> {
                currentSection = "DASHBOARD"
                renderPage()
            }
        }
    }

    private fun addDigitalSpectrumPanel() {
        panel("DIGITAL SPECTRUM", "LIVE SIGNAL • REAL ESP32-S3 DATA") {
            val graph = DigitalSpectrumView(this@MainActivity)
            spectrumGraph = graph
            graph.setLiveSamples(signalSamples.toList(), signalIsElevated)
            addView(graph, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(132)
            ))
            spectrumStatusText = label(
                if (sensorSignalValue == null) "WAITING FOR ESP32-S3 SENSOR DATA"
                else if (signalIsElevated) "ELEVATED STABLE SIGNAL • CHECK TARGET"
                else "LIVE SENSOR SIGNAL • NORMAL RANGE",
                9f, if (signalIsElevated) red else muted, true
            ).apply { setPadding(0, dp(7), 0, 0) }
            addView(spectrumStatusText)
            addView(label("Red indicates an elevated stable signal only; it does not identify gold.",
                9f, muted).apply { setPadding(0, dp(3), 0, 0) })
        }
    }

    private fun addModuleGrid() {
        panel("DETECTOR MODULES", "NINE QUICK ACCESS CONTROLS") {
            val rows = listOf(
                listOf("DETECTOR" to "DETECTOR", "LIVE SCAN" to "SCAN", "AI ANALYSIS" to "AI"),
                listOf("3D GROUND" to "GROUND", "MINERALS" to "MINERALS", "HISTORY" to "HISTORY"),
                listOf("SETTINGS" to "SETTINGS", "DEVICE CONNECT" to "DEVICE", "CALIBRATION" to "CALIBRATION")
            )
            rows.forEach { items ->
                val row = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                }
                items.forEach { (caption, target) ->
                    val button = Button(this@MainActivity).apply {
                        text = caption
                        textSize = 9f
                        isAllCaps = false
                        minHeight = 0
                        minimumHeight = 0
                        setPadding(dp(3), dp(4), dp(3), dp(4))
                        setTextColor(if (target == "CALIBRATION") champagne else platinum)
                        background = rounded(surfaceAlt, 10, steelBlue)
                        setOnClickListener { navigateToSection(target) }
                    }
                    row.addView(button, LinearLayout.LayoutParams(
                        0, dp(58), 1f
                    ).apply { setMargins(dp(3), dp(4), dp(3), dp(4)) })
                }
                addView(row)
            }
        }
    }

    private fun navigateToSection(key: String) {
        currentSection = key
        renderPage()
    }

    private fun isElevatedStableSignal(signal: Int, noise: Int, stability: Int): Boolean {
        // Provisional relative threshold; final threshold must be calibrated against real coil data.
        val margin = maxOf(5, (noise.coerceAtLeast(0) * 0.20).toInt())
        return signal > noise + margin && stability >= 70
    }

    private fun updateSignalAlarm(signal: Int, noise: Int, stability: Int) {
        if (!scanActive || !isElevatedStableSignal(signal, noise, stability)) return
        val now = System.currentTimeMillis()
        if (now - lastAlarmAtMs < 850L) return
        lastAlarmAtMs = now
        try {
            // ToneGenerator has no setVolume() method on Android; use a fixed safe level.
            val tone = alarmToneGenerator ?: ToneGenerator(AudioManager.STREAM_ALARM, 75)
                .also { alarmToneGenerator = it }
            tone.startTone(ToneGenerator.TONE_PROP_BEEP, 130)
        } catch (_: Exception) {
            // Audio is optional; the live graph remains available without it.
        }
    }

    private fun updateStatus() {
        if (!::statusText.isInitialized) return
        statusText.text = "● $connectionStatus   |   ESP32-S3   |   BLE ${if (notificationsReady) "DATA READY" else "UART NOT READY"}"
        statusText.setTextColor(
            if (connectionStatus == "CONNECTED") green else muted
        )
    }

    // REUSABLE TITANIUM COMPONENTS
    private fun label(
        value: String,
        size: Float,
        color: Int,
        bold: Boolean = false
    ): TextView = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
        includeFontPadding = true
    }

    private fun pageTitle(title: String, subtitle: String) {
        val anchor = label(title, 20f, platinum, true)
        val key = when {
            title.contains("DETECTOR COMMAND") || title.contains("مرکزي") -> "HOME"
            title.contains("SCAN HISTORY") || title.contains("تاریخچه") -> "HISTORY"
            title.contains("ADVANCED SCAN") || title.contains("سکین") -> "SCAN"
            title.contains("AI ANALYSIS") -> "AI"
            title.contains("3D GROUND") -> "GROUND"
            title.contains("MINERAL") -> "MINERALS"
            title.contains("SYSTEM SETTINGS") -> "SETTINGS"
            else -> "SECTION_${sectionAnchors.size}"
        }
        sectionAnchors[key] = anchor
        content.addView(anchor)
        content.addView(
            label(subtitle, 11f, muted).apply {
                setPadding(0, dp(4), 0, dp(15))
            }
        )
    }

    private fun panel(
        title: String,
        subtitle: String = "",
        body: LinearLayout.() -> Unit
    ) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(13), dp(14), dp(14))
            background = rounded(surfaceColor, 14, lineColor)
        }
        val accentRule = View(this).apply {
            background = rounded(electricCyan, 2, electricCyan)
        }
        box.addView(accentRule, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(2)
        ).apply { bottomMargin = dp(9) })
        box.addView(label(title, 12f, electricCyan, true))
        if (subtitle.isNotBlank()) {
            box.addView(
                label(subtitle, 10f, muted).apply {
                    setPadding(0, dp(4), 0, dp(10))
                }
            )
        } else {
            box.addView(View(this).apply {
                layoutParams = LinearLayout.LayoutParams(1, dp(8))
            })
        }
        box.body()
        content.addView(
            box,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, dp(11)) }
        )
    }

    private fun metricRow(
        parent: LinearLayout,
        firstTitle: String,
        firstValue: String,
        firstNote: String,
        secondTitle: String,
        secondValue: String,
        secondNote: String
    ) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(metricCard(firstTitle, firstValue, firstNote),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { setMargins(dp(3), dp(3), dp(4), dp(3)) })
        row.addView(metricCard(secondTitle, secondValue, secondNote),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { setMargins(dp(4), dp(3), dp(3), dp(3)) })
        parent.addView(row)
    }

    private fun metricCard(title: String, value: String, note: String): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(11), dp(8), dp(10))
            background = rounded(surfaceAlt, 10, steelBlue)
            addView(label(title, 9f, muted, true))
            addView(label(value, 20f, platinum, true).apply {
                setPadding(0, dp(5), 0, dp(2))
            })
            addView(label(note, 9f, muted))
        }
    }

    private fun actionButton(
        parent: LinearLayout,
        text: String,
        primary: Boolean = false,
        action: () -> Unit
    ) {
        val button = Button(this).apply {
            this.text = text
            textSize = 10f
            isAllCaps = false
            minHeight = 0
            minimumHeight = 0
            setPadding(dp(5), 0, dp(5), 0)
            setTextColor(if (primary) bgColor else platinum)
            background = rounded(
                if (primary) electricCyan else surfaceAlt,
                10,
                if (primary) electricCyan else steelBlue
            )
            setOnClickListener { action() }
        }
        parent.addView(
            button,
            LinearLayout.LayoutParams(0, dp(47), 1f).apply {
                setMargins(dp(3), dp(4), dp(3), dp(4))
            }
        )
    }

    private fun fullButton(text: String, action: () -> Unit) {
        val button = Button(this).apply {
            this.text = text
            textSize = 12f
            isAllCaps = false
            setTextColor(bgColor)
            background = rounded(electricCyan, 11, electricCyan)
            setOnClickListener { action() }
        }
        content.addView(
            button,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(49)
            ).apply { setMargins(0, dp(2), 0, dp(10)) }
        )
    }

    private fun infoText(parent: LinearLayout, text: String) {
        parent.addView(
            label(text, 11f, platinum).apply {
                setLineSpacing(dp(3).toFloat(), 1f)
            }
        )
    }

    private fun telemetryText(parent: LinearLayout): TextView {
        val view = label(telemetrySummary(), 11f, platinum).apply {
            setLineSpacing(dp(3).toFloat(), 1f)
        }
        telemetryViews.add(view)
        parent.addView(view)
        return view
    }

    private fun telemetrySummary(): String =
        "Signal: $sensorSignal\nNoise: $sensorNoise\nStability: $sensorStability\nBattery: $sensorBattery\nPackets: $receivedPackets"

    private fun refreshTelemetryViews() {
        val summary = telemetrySummary()
        telemetryViews.forEach { it.text = summary }
    }

    private fun rounded(color: Int, radius: Int, stroke: Int): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            setStroke(dp(1), stroke)
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    // 1. HOME DASHBOARD
    private fun homePage() {
        pageTitle(
            tr("DETECTOR COMMAND CENTER", "د کشف وسیلې مرکزي مرکز"),
            tr("Professional mineral detection platform", "د منرالونو د کشف مسلکي سیستم")
        )

        panel(
            tr("SYSTEM OVERVIEW", "د سیستم عمومي حالت"),
            "CONTROLLER / HARDWARE STATUS"
        ) {
            addView(label("ESP32-S3  •  PI DETECTION", 15f, platinum, true))
            addView(
                label("CONNECTION  $connectionStatus", 11f,
                    if (connectionStatus == "CONNECTED") green else champagne, true)
                    .apply { setPadding(0, dp(8), 0, dp(4)) }
            )
            addView(label("DEVICE  $connectedDeviceName", 10f, muted))
            addView(label("BATTERY  $sensorBattery   |   SENSOR  ${if (receivedPackets > 0) "ACTIVE" else "WAITING"}", 9f, muted)
                .apply { setPadding(0, dp(6), 0, 0) })
        }

        panel(
            tr("LIVE SYSTEM MONITOR", "د سیستم ژوندی څار"),
            "REAL SENSOR TELEMETRY"
        ) {
            telemetryText(this)
            addView(label("LIVE RADAR FIELD", 9f, electricCyan, true)
                .apply { setPadding(0, dp(10), 0, dp(5)) })
            addView(RadarDisplay(this@MainActivity), LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(170)
            ))
            addView(label("Radar is a visual standby display. No target is shown without validated sensor data.",
                9f, muted).apply { setPadding(0, dp(6), 0, 0) })
        }

        panel(
            tr("TARGET INTELLIGENCE", "د هدف تحلیل"),
            "AI CLASSIFICATION / TARGET METRICS"
        ) {
            metricRow(this, "METAL TYPE", "--", "Not identified",
                "DEPTH", "--", "Not measured")
            metricRow(this, "TARGET SIZE", "--", "Not measured",
                "AI MODEL", "OFFLINE", "Not installed")
        }

        panel(
            tr("3D GROUND VISUALIZATION", "د ځمکې درې بعدي لید"),
            "GROUND MAPPING PREVIEW"
        ) {
            val preview = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(23), dp(12), dp(23))
                background = rounded(bgColor, 11, steelBlue)
            }
            preview.addView(label("3D", 34f, titanium, true))
            preview.addView(label("GROUND SCAN", 12f, platinum, true)
                .apply { setPadding(0, dp(5), 0, dp(4)) })
            preview.addView(label("Awaiting real scan measurements", 10f, muted))
            addView(preview, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(142)
            ))
            addView(label("3D visualization is a preview until real scan data is available.",
                9f, muted).apply { setPadding(0, dp(7), 0, 0) })
        }

        panel(
            tr("DETECTOR CONTROL CENTER", "د کشف وسیلې کنټرول"),
            "PI MODE / LOCAL SENSITIVITY SETTING"
        ) {
            addView(label("DETECTION MODE     PI", 12f, platinum, true))
            addView(label("SENSITIVITY     $sensitivity / 100", 11f, champagne, true)
                .apply { setPadding(0, dp(9), 0, dp(3)) })
            val row = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            actionButton(row, "− DECREASE") {
                sensitivity = (sensitivity - 5).coerceAtLeast(0)
                renderPage()
            }
            actionButton(row, "+ INCREASE", true) {
                sensitivity = (sensitivity + 5).coerceAtMost(100)
                renderPage()
            }
            addView(row)
            addView(label("Sensitivity is currently an app-side setting; firmware command support is pending.",
                9f, muted))
        }

        panel(tr("QUICK OPERATIONS", "چټک عملیات"), "DETECTOR WORKSPACE") {
            val row = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            actionButton(row, "SEARCH ESP32", true) { startBleScan() }
            actionButton(row, "START DETECTION") { startDetection() }
            addView(row)
            val row2 = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            actionButton(row2, "STOP & SAVE") { stopDetection(saveRecord = true) }
            actionButton(row2, "STOP SEARCH") {
                stopBleScan()
                renderPage()
            }
            addView(row2)
            val row3 = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            actionButton(row3, "DISCONNECT") { disconnectDevice() }
            actionButton(row3, "LANGUAGE / ژبه") {
                pashto = !pashto
                renderPage()
            }
            addView(row3)
        }

        panel(tr("SCAN HISTORY", "د سکین تاریخچه")) {
            val recent = historyDb.getRecords()
            infoText(this, "Saved scans: ${recent.size}\nLatest saved session: ${recent.firstOrNull()?.time ?: "None yet"}")
        }

        panel(tr("SYSTEM INFORMATION", "د سیستم معلومات")) {
            infoText(this,
                "Application: AFGHAN GOLD AI DETECTOR\nController target: ESP32-S3\nDetection architecture: PI\nWireless transport: Bluetooth LE\nAI model: Not installed")
        }
    }

    // BLUETOOTH PERMISSIONS
    private fun hasBlePermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            requestPermissions(
                arrayOf(
                    Manifest.permission.BLUETOOTH_SCAN,
                    Manifest.permission.BLUETOOTH_CONNECT
                ), 1001
            )
        } else {
            requestPermissions(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION), 1001
            )
        }
    }

    // START BLE SCAN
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
            if (isScanning) return
            bleScanner = adapter.bluetoothLeScanner
            if (bleScanner == null) {
                toast("BLE scanner unavailable")
                return
            }
            foundDevices.clear()
            scanError = ""
            bleScanner?.startScan(scanCallback)
            isScanning = true
            toast("Searching for BLE devices")
            renderPage()
        } catch (e: Exception) {
            isScanning = false
            scanError = e.message ?: "BLE scan failed"
            toast(scanError)
            renderPage()
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopBleScan() {
        try {
            if (isScanning) bleScanner?.stopScan(scanCallback)
        } catch (_: Exception) {
        }
        isScanning = false
    }

    private fun safeAddress(device: BluetoothDevice): String {
        return try {
            device.address ?: ""
        } catch (_: SecurityException) {
            ""
        }
    }

    private fun safeName(device: BluetoothDevice): String {
        return try {
            device.name ?: "Unnamed BLE device"
        } catch (_: SecurityException) {
            "BLE device"
        }
    }

    // CONNECT TO ESP32 OR OTHER BLE DEVICE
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
            connectedDeviceName = safeName(device)
            connectionStatus = "CONNECTING"
            scanError = ""
            renderPage()
            bluetoothGatt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                device.connectGatt(this, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
            } else {
                device.connectGatt(this, false, gattCallback)
            }
            if (bluetoothGatt == null) {
                connectionStatus = "DISCONNECTED"
                scanError = "Could not start BLE connection"
                renderPage()
            }
        } catch (e: Exception) {
            connectionStatus = "DISCONNECTED"
            scanError = e.message ?: "Connection failed"
            renderPage()
        }
    }

    @SuppressLint("MissingPermission")
    private fun disconnectDevice() {
        stopDetection(saveRecord = true)
        try {
            bluetoothGatt?.disconnect()
        } catch (_: Exception) { }
        try { bluetoothGatt?.close() } catch (_: Exception) { }
        bluetoothGatt = null
        rxCharacteristic = null
        txCharacteristic = null
        notificationsReady = false
        connectionStatus = "DISCONNECTED"
        connectedDeviceName = "Not connected"
        updateStatus()
        renderPage()
    }

    @SuppressLint("MissingPermission")
    private fun sendBleCommand(command: String): Boolean {
        if (connectionStatus != "CONNECTED" || !notificationsReady) {
            toast("Connect to ESP32 and wait for sensor stream readiness")
            return false
        }
        val gatt = bluetoothGatt ?: return false
        val characteristic = rxCharacteristic ?: return false
        val payload = (command + "\n").toByteArray(Charsets.UTF_8)
        return try {
            val writeType = if (
                characteristic.properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0
            ) {
                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            } else if (
                characteristic.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0
            ) {
                BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            } else {
                return false
            }
            if (Build.VERSION.SDK_INT >= 33) {
                gatt.writeCharacteristic(characteristic, payload, writeType) ==
                    BluetoothGatt.GATT_SUCCESS
            } else {
                @Suppress("DEPRECATION")
                characteristic.writeType = writeType
                @Suppress("DEPRECATION")
                characteristic.value = payload
                @Suppress("DEPRECATION")
                gatt.writeCharacteristic(characteristic)
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun startDetection() {
        if (scanActive) return
        receivedPackets = 0
        signalSamples.clear()
        signalIsElevated = false
        spectrumGraph?.setLiveSamples(emptyList(), false)
        refreshTelemetryViews()
        if (sendBleCommand("{\"cmd\":\"start\"}")) {
            scanActive = true
            toast("Detection started")
            renderPage()
        } else {
            toast("Could not send START command")
        }
    }

    private fun stopDetection(saveRecord: Boolean) {
        if (!scanActive) return
        sendBleCommand("{\"cmd\":\"stop\"}")
        scanActive = false
        if (saveRecord && receivedPackets > 0) {
            historyDb.addRecord(
                sensorSignal, sensorNoise, sensorStability, receivedPackets, sensorBattery
            )
        }
        renderPage()
    }

    // 2. SCAN PAGE
    private fun scanPage() {
        pageTitle(
            tr("ADVANCED SCAN CENTER", "پرمختللی سکین مرکز"),
            tr("BLE connection and detector status", "د بلوتوث اتصال او د کشف وسیلې حالت")
        )
        panel(tr("CONNECTION STATUS", "د اتصال حالت")) {
            infoText(this,
                "Status: $connectionStatus\nDevice: $connectedDeviceName\nBLE scanning: $isScanning")
        }
        panel(tr("DETECTOR HARDWARE", "د کشف هارډویر")) {
            infoText(this,
                "Controller: ESP32-S3\nProtocol: Nordic UART BLE\nDetection mode: PI\nSensor notifications: ${if (notificationsReady) "ENABLED" else "NOT READY"}")
        }
        val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actionButton(controls, "START SEARCH", true) { startBleScan() }
        actionButton(controls, "STOP SEARCH") {
            stopBleScan()
            renderPage()
        }
        content.addView(controls)

        val detectControls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actionButton(detectControls, "START DETECTION", true) { startDetection() }
        actionButton(detectControls, "STOP & SAVE") { stopDetection(saveRecord = true) }
        content.addView(detectControls)
        fullButton("DISCONNECT DEVICE") { disconnectDevice() }

        panel(tr("DISCOVERED DEVICES", "پیدا شوي وسایل"),
            "Devices found: ${foundDevices.size}") {
            if (foundDevices.isEmpty()) {
                infoText(this, if (isScanning) {
                    "Searching for BLE devices… Stop search to refresh the discovered-device list."
                } else {
                    "No devices found yet. Turn on the ESP32 and start searching."
                })
            } else {
                foundDevices.toList().forEach { device ->
                    val name = safeName(device)
                    val address = safeAddress(device)
                    addView(label("$name\n$address", 11f, platinum)
                        .apply { setPadding(0, dp(7), 0, dp(5)) })
                    val connect = Button(this@MainActivity).apply {
                        text = "CONNECT"
                        textSize = 10f
                        isAllCaps = false
                        setTextColor(bgColor)
                        background = rounded(champagne, 9, champagne)
                        setOnClickListener { connectToDevice(device) }
                    }
                    addView(connect, LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(43)
                    ))
                }
            }
        }

        panel(tr("LIVE SENSOR MONITOR", "د سنسر ژوندی څار")) {
            telemetryText(this)
            infoText(this, "Detection: ${if (scanActive) "RUNNING" else "STOPPED"}")
        }

        if (scanError.isNotBlank()) {
            panel(tr("SYSTEM MESSAGE", "د سیستم پیغام")) {
                addView(label(scanError, 11f, red))
            }
        }

        panel(tr("DETECTION STATUS", "د کشف حالت")) {
            infoText(this,
                "BLE UART notifications and JSON sensor parsing are implemented in this app. Actual readings still require matching ESP32 firmware and connected detector electronics.")
        }
    }

    // DEVICE CONNECTION PAGE
    private fun devicePage() {
        pageTitle("ESP32-S3 DEVICE CONNECTION", "BLUETOOTH LOW ENERGY / NORDIC UART")
        panel("CONNECTION OVERVIEW", "LIVE BLUETOOTH STATUS") {
            infoText(this,
                "Status: $connectionStatus\nDevice: $connectedDeviceName\nNotifications: ${if (notificationsReady) "READY" else "NOT READY"}\nScanning: $isScanning")
            val row = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.HORIZONTAL }
            actionButton(row, "SEARCH ESP32", true) { startBleScan() }
            actionButton(row, "STOP SEARCH") { stopBleScan(); renderPage() }
            addView(row)
            val disconnectRow = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.HORIZONTAL }
            actionButton(disconnectRow, "DISCONNECT DEVICE") { disconnectDevice() }
            addView(disconnectRow)
        }
        panel("DISCOVERED BLE DEVICES", "FOUND: ${foundDevices.size}") {
            if (foundDevices.isEmpty()) {
                infoText(this, if (isScanning) "Searching… Keep this page open while ESP32 is advertising." else "No devices found. Turn on the ESP32-S3 and press SEARCH ESP32.")
            } else {
                foundDevices.toList().forEach { device ->
                    addView(label("${safeName(device)}\n${safeAddress(device)}", 11f, platinum)
                        .apply { setPadding(0, dp(8), 0, dp(5)) })
                    val connect = Button(this@MainActivity).apply {
                        text = if (connectionStatus == "CONNECTED" && connectedDeviceName == safeName(device)) "CONNECTED" else "CONNECT"
                        textSize = 10f
                        isAllCaps = false
                        setTextColor(bgColor)
                        background = rounded(champagne, 9, champagne)
                        setOnClickListener { connectToDevice(device) }
                    }
                    addView(connect, LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(43)
                    ).apply { bottomMargin = dp(8) })
                }
            }
        }
        panel("NORDIC UART PROTOCOL", "ESP32-S3 BLE SERVICE") {
            infoText(this,
                "Service: 6E400001-B5A3-F393-E0A9-E50E24DCCA9E\nApp → ESP32 write: 6E400002-B5A3-F393-E0A9-E50E24DCCA9E\nESP32 → App notify: 6E400003-B5A3-F393-E0A9-E50E24DCCA9E")
        }
        if (scanError.isNotBlank()) {
            panel("CONNECTION MESSAGE") { addView(label(scanError, 11f, red)) }
        }
    }

    // CALIBRATION PAGE — interface and prerequisites only; no false calibration is applied.
    private fun calibrationPage() {
        pageTitle("COIL CALIBRATION", "BASELINE / SENSOR PREPARATION")
        panel("CALIBRATION STATUS", "CURRENT STATE") {
            addView(label("NOT CALIBRATED", 17f, champagne, true))
            infoText(this,
                "Signal: $sensorSignal\nNoise: $sensorNoise\nStability: $sensorStability\nConnection: $connectionStatus")
        }
        panel("BEFORE CALIBRATION", "REQUIRED CONDITIONS") {
            infoText(this,
                "1. Connect the ESP32-S3 detector.\n2. Keep the coil away from metal objects.\n3. Keep the coil still on a stable surface.\n4. Wait for valid sensor readings.\n5. A measured baseline and firmware calibration command are required before applying correction.")
        }
        panel("CALIBRATION CONTROL", "SAFE STATUS CHECK") {
            infoText(this,
                "This screen does not yet change sensor offsets or claim a completed calibration. A real calibration routine must be implemented in the ESP32 firmware first.")
            val checkRow = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.HORIZONTAL }
            actionButton(checkRow, "CHECK SENSOR READINESS", true) {
                val ready = connectionStatus == "CONNECTED" && notificationsReady && sensorSignalValue != null
                toast(if (ready) "Sensor data is available. Calibration routine is not implemented yet." else "Connect ESP32-S3 and wait for live sensor readings first.")
            }
            addView(checkRow)
        }
    }

    // 3. AI ANALYSIS PAGE
    private fun aiPage() {
        pageTitle("AI ANALYSIS CENTER", tr("Target intelligence", "د هدف هوښیار تحلیل"))
        panel("AI ENGINE STATUS", "MODEL AND SENSOR INPUT") {
            infoText(this,
                "AI model: Not installed\nTraining: Pending\nSensor input: Not available\nAnalysis: Inactive")
        }
        panel(tr("TARGET CLASSIFICATION", "د هدف پېژندنه")) {
            infoText(this,
                "Gold: --\nSilver: --\nCopper: --\nIron: --\nOther minerals: --")
        }
        panel(tr("AI CONFIDENCE", "د AI باور کچه")) {
            infoText(this, "Confidence: Not available\nPrediction: Waiting for validated sensor data and a trained model.")
        }
        panel(tr("IMPORTANT NOTICE", "مهم خبرتیا")) {
            infoText(this,
                "This is an interface only. It does not currently identify gold or other metals.")
        }
    }

    // 4. 3D GROUND PAGE
    private fun groundPage() {
        pageTitle(
            "3D GROUND SCAN",
            tr("Subsurface visualization workspace", "د ځمکې لاندې د معلوماتو لید")
        )
        panel("GROUND MODEL", "3D SCAN VISUALIZATION") {
            val preview = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(15), dp(35), dp(15), dp(35))
                background = rounded(bgColor, 12, steelBlue)
            }
            preview.addView(label("3D", 42f, titanium, true))
            preview.addView(label("SUBSURFACE MODEL", 12f, platinum, true)
                .apply { setPadding(0, dp(6), 0, dp(5)) })
            preview.addView(label("No scan grid available", 10f, muted))
            addView(preview, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(190)
            ))
        }
        panel("SCAN PARAMETERS") {
            infoText(this,
                "Grid: Not configured\nScan points: 0\nDepth map: Unavailable\nTarget coordinates: Unavailable")
        }
        panel("DATA REQUIREMENT") {
            infoText(this,
                "A real 3D ground map requires measured scan points, calibrated sensor readings and a defined scan grid. No depth or target position is currently estimated.")
        }
    }

    // 5. MINERALS PAGE
    private fun mineralsPage() {
        pageTitle(
            tr("MINERAL DATABASE", "د منرالونو معلومات"),
            tr("Reference information library", "د منرالونو د پېژندنې معلومات")
        )
        val minerals = listOf(
            "GOLD  /  Au" to "Precious metal",
            "SILVER  /  Ag" to "Precious metal",
            "COPPER  /  Cu" to "Conductive metal",
            "IRON  /  Fe" to "Magnetic metal",
            "ALUMINUM  /  Al" to "Lightweight metal",
            "QUARTZ  /  SiO2" to "Common mineral",
            "MAGNETITE  /  Fe3O4" to "Magnetic mineral",
            "PYRITE  /  FeS2" to "Iron sulfide",
            "CALCITE  /  CaCO3" to "Carbonate mineral"
        )
        minerals.forEach { mineral ->
            panel(mineral.first) {
                addView(label(mineral.second, 11f, muted))
            }
        }
    }

    // 6. HISTORY PAGE
    private fun historyPage() {
        val records = historyDb.getRecords()
        pageTitle(
            tr("SCAN HISTORY", "د سکین تاریخچه"),
            tr("Saved detector sessions", "د کشف وسیلې خوندي شوې ناستې")
        )
        panel(tr("RECORD SUMMARY", "د ثبتونو لنډیز")) {
            metricRow(this, "TOTAL SCANS", records.size.toString(), "Saved sessions",
                "LATEST PACKETS", records.firstOrNull()?.packets?.toString() ?: "0", "Last session")
        }
        if (records.isEmpty()) {
            panel(tr("RECENT ACTIVITY", "وروستي فعالیتونه")) {
                infoText(this, "No saved scans yet. Start detection and press STOP & SAVE after receiving sensor data.")
            }
        } else {
            records.forEach { item ->
                panel("SCAN  #${item.id}", item.time) {
                    infoText(this,
                        "Signal: ${item.signal}\nNoise: ${item.noise}\nStability: ${item.stability}\nBattery: ${item.battery}\nPackets: ${item.packets}")
                }
            }
        }
    }

    // 7. SETTINGS PAGE
    private fun settingsPage() {
        pageTitle(
            tr("SYSTEM SETTINGS", "د سیستم تنظیمات"),
            tr("Application preferences", "د اپلیکیشن تنظیمات")
        )
        panel(tr("LANGUAGE", "ژبه")) {
            addView(label(
                if (pashto) "Current language: Pashto" else "Current language: English",
                11f, platinum
            ))
            val languageRow = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            actionButton(languageRow, "ENGLISH / پښتو", true) {
                pashto = !pashto
                renderPage()
            }
            addView(languageRow)
        }
        panel(tr("DETECTOR CONFIGURATION", "د کشف وسیلې تنظیمات")) {
            infoText(this,
                "Controller target: ESP32-S3\nDetection mode: PI\nSensitivity: $sensitivity / 100\nBLE start/stop commands: Implemented")
        }
        panel(tr("APPLICATION INFORMATION", "د اپلیکیشن معلومات")) {
            infoText(this,
                "AFGHAN GOLD AI DETECTOR\nUI: Titanium Premium\nPlatform: Native Android / Kotlin\nWireless: Bluetooth LE")
        }
        fullButton(tr("DISCONNECT BLUETOOTH", "بلوتوث قطع کړه")) {
            disconnectDevice()
        }
    }

    /** Draws only the recent, real signal samples received from the ESP32-S3. */
    private inner class DigitalSpectrumView(context: Context) : View(context) {
        private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = lineColor
            strokeWidth = dp(1).toFloat()
        }
        private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = muted
            textSize = dp(9).toFloat()
            typeface = Typeface.DEFAULT_BOLD
        }
        private var samples: List<Int> = emptyList()
        private var elevated = false

        fun setLiveSamples(values: List<Int>, alert: Boolean) {
            samples = values.takeLast(24)
            elevated = alert
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            canvas.drawColor(bgColor)
            val left = dp(8).toFloat()
            val right = width - dp(8).toFloat()
            val top = dp(15).toFloat()
            val bottom = height - dp(19).toFloat()
            for (i in 0..3) {
                val y = top + (bottom - top) * i / 3f
                canvas.drawLine(left, y, right, y, gridPaint)
            }
            if (samples.isEmpty()) {
                textPaint.textAlign = Paint.Align.CENTER
                canvas.drawText("WAITING FOR LIVE SENSOR DATA", width / 2f,
                    height / 2f + dp(3), textPaint)
                return
            }
            val maxValue = samples.maxOrNull()?.coerceAtLeast(1) ?: 1
            val gap = dp(3).toFloat()
            val count = samples.size
            val barWidth = ((right - left) - gap * (count - 1)) / count
            barPaint.color = if (elevated) red else electricCyan
            samples.forEachIndexed { index, value ->
                val ratio = (value.toFloat() / maxValue).coerceIn(0.03f, 1f)
                val barHeight = (bottom - top) * ratio
                val x = left + index * (barWidth + gap)
                val y = bottom - barHeight
                canvas.drawRoundRect(x, y, x + barWidth, bottom,
                    dp(2).toFloat(), dp(2).toFloat(), barPaint)
            }
            textPaint.textAlign = Paint.Align.LEFT
            canvas.drawText("SIGNAL HISTORY  •  ${samples.size} SAMPLES", left,
                height - dp(4).toFloat(), textPaint)
            textPaint.textAlign = Paint.Align.RIGHT
            canvas.drawText(if (elevated) "ELEVATED" else "LIVE", right,
                height - dp(4).toFloat(), textPaint)
        }
    }

    /**
     * Decorative radar grid only. It intentionally draws no target or sweep;
     * real target visualization must wait for calibrated sensor samples.
     */
    private inner class RadarDisplay(context: Context) : View(context) {
        private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dp(1).toFloat()
            color = electricCyan
            alpha = 115
        }
        private val axisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dp(1).toFloat()
            color = titanium
            alpha = 65
        }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = titanium
            textSize = dp(10).toFloat()
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val cy = height / 2f
            val radius = minOf(width, height) * 0.39f
            canvas.drawColor(bgColor)
            for (factor in floatArrayOf(1f, 0.72f, 0.44f, 0.16f)) {
                canvas.drawCircle(cx, cy, radius * factor, gridPaint)
            }
            canvas.drawLine(cx - radius, cy, cx + radius, cy, axisPaint)
            canvas.drawLine(cx, cy - radius, cx, cy + radius, axisPaint)
            canvas.drawLine(cx - radius * 0.7f, cy - radius * 0.7f,
                cx + radius * 0.7f, cy + radius * 0.7f, axisPaint)
            canvas.drawLine(cx - radius * 0.7f, cy + radius * 0.7f,
                cx + radius * 0.7f, cy - radius * 0.7f, axisPaint)
            canvas.drawText("WAITING FOR LIVE DATA", cx, cy + radius + dp(18), textPaint)
        }
    }

    private data class ScanRecord(
        val id: Long, val time: String, val signal: String, val noise: String,
        val stability: String, val packets: Int, val battery: String
    )

    private class ScanHistoryDb(context: Context) :
        SQLiteOpenHelper(context, "gold_detector_history.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE scan_history (id INTEGER PRIMARY KEY AUTOINCREMENT, time TEXT NOT NULL, signal TEXT, noise TEXT, stability TEXT, packets INTEGER, battery TEXT)")
        }
        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            // Version 1 schema; future migrations should be added here.
        }
        fun addRecord(signal: String, noise: String, stability: String, packets: Int, battery: String) {
            val values = ContentValues().apply {
                put("time", SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date()))
                put("signal", signal); put("noise", noise); put("stability", stability)
                put("packets", packets); put("battery", battery)
            }
            writableDatabase.insert("scan_history", null, values)
        }
        fun getRecords(): List<ScanRecord> {
            val result = mutableListOf<ScanRecord>()
            readableDatabase.rawQuery(
                "SELECT id,time,signal,noise,stability,packets,battery FROM scan_history ORDER BY id DESC LIMIT 50", null
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    result.add(ScanRecord(
                        cursor.getLong(0), cursor.getString(1), cursor.getString(2),
                        cursor.getString(3), cursor.getString(4), cursor.getInt(5),
                        cursor.getString(6)
                    ))
                }
            }
            return result
        }
    }

}
