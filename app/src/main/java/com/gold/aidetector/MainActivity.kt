
package com.gold.aidetector

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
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

class MainActivity : Activity() {

    // COLORS
    private val bgColor = Color.rgb(9, 14, 25)
    private val cardColor = Color.rgb(19, 28, 43)
    private val goldColor = Color.rgb(232, 183, 65)
    private val greenColor = Color.rgb(49, 205, 132)
    private val whiteColor = Color.WHITE
    private val mutedColor = Color.rgb(157, 171, 190)

    // MAIN UI
    private lateinit var root: LinearLayout
    private lateinit var content: LinearLayout
    private lateinit var statusText: TextView
    private lateinit var nav: LinearLayout

    private var currentPage = "Home"
    private var pashto = false

    // BLUETOOTH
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

    private val foundDevices = mutableListOf<BluetoothDevice>()

    // SENSOR DATA PLACEHOLDERS
    private var sensorSignal = "--"
    private var sensorNoise = "--"
    private var sensorStability = "--"
    private var receivedPackets = 0

    private var sensitivity = 50

    // BLE SCAN CALLBACK
    private val scanCallback = object : ScanCallback() {

        override fun onScanResult(
            callbackType: Int,
            result: ScanResult
        ) {
            runOnUiThread {
                try {
                    val device = result.device
                    val address = device.address

                    val exists = foundDevices.any {
                        try {
                            it.address == address
                        } catch (_: Exception) {
                            false
                        }
                    }

                    if (!exists) {
                        foundDevices.add(device)
                    }

                    if (currentPage == "Scan") {
                        renderPage()
                    }
                } catch (_: Exception) {
                    scanError = "Could not read BLE device"
                }
            }
        }

        override fun onScanFailed(errorCode: Int) {
            runOnUiThread {
                isScanning = false
                scanError = "BLE scan failed: $errorCode"
                if (currentPage == "Scan") renderPage()
            }
        }
    }

    // BLE GATT CALLBACK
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

                    toast("ESP32 BLE connected")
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

                updateStatus()
                if (currentPage == "Scan") renderPage()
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bgColor
        window.navigationBarColor = bgColor
        renderPage()
    }

    override fun onDestroy() {
        stopBleScan()

        try {
            bluetoothGatt?.disconnect()
            bluetoothGatt?.close()
        } catch (_: Exception) {
        }

        bluetoothGatt = null
        super.onDestroy()
    }

    // TRANSLATION
    private fun tr(en: String, ps: String): String {
        return if (pashto) ps else en
    }

    // MAIN PAGE RENDERER
    private fun renderPage() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bgColor)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(12))
        }

        val appTitle = TextView(this).apply {
            text = "AFGHAN GOLD AI DETECTOR"
            textSize = 19f
            setTextColor(goldColor)
            typeface = Typeface.DEFAULT_BOLD
        }

        statusText = TextView(this).apply {
            textSize = 12f
            setTextColor(greenColor)
            setPadding(0, dp(7), 0, 0)
        }

        header.addView(appTitle)
        header.addView(statusText)
        root.addView(header)

        nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(5), dp(5), dp(5), dp(5))
        }

        val navScroll = ScrollView(this)
        val navHolder = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val pages = listOf(
            "Home", "Scan", "AI", "Minerals", "History", "Settings"
        )

        pages.forEach { page ->
            val button = Button(this).apply {
                text = when (page) {
                    "Home" -> tr("HOME", "کور")
                    "Scan" -> tr("SCAN", "سکین")
                    "AI" -> "AI"
                    "Minerals" -> tr("MINERALS", "منرالونه")
                    "History" -> tr("HISTORY", "تاریخچه")
                    else -> tr("SETTINGS", "تنظیمات")
                }
                textSize = 10f
                isAllCaps = false
                setTextColor(if (currentPage == page) goldColor else whiteColor)
                setBackgroundColor(cardColor)
                setOnClickListener {
                    currentPage = page
                    renderPage()
                }
            }

            navHolder.addView(
                button,
                LinearLayout.LayoutParams(
                    dp(88), dp(48)
                ).apply {
                    setMargins(dp(3), 0, dp(3), 0)
                }
            )
        }

        navScroll.addView(navHolder)
        root.addView(navScroll)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
        }

        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(12), dp(15), dp(25))
        }

        scroll.addView(content)
        root.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        setContentView(root)
        updateStatus()

        when (currentPage) {
            "Home" -> homePage()
            "Scan" -> scanPage()
            "AI" -> aiPage()
            "Minerals" -> mineralsPage()
            "History" -> historyPage()
            "Settings" -> settingsPage()
        }
    }

    private fun updateStatus() {
        if (!::statusText.isInitialized) return

        statusText.text =
            "● $connectionStatus   |   ESP32-S3   |   BLE"
    }

    // COMMON UI FUNCTIONS
    private fun addTitle(title: String, subtitle: String) {
        val heading = TextView(this).apply {
            text = title
            textSize = 21f
            setTextColor(goldColor)
            typeface = Typeface.DEFAULT_BOLD
        }

        val sub = TextView(this).apply {
            text = subtitle
            textSize = 12f
            setTextColor(mutedColor)
            setPadding(0, dp(5), 0, dp(12))
        }

        content.addView(heading)
        content.addView(sub)
    }

    private fun card(title: String, body: String) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(14), dp(15), dp(14))
            background = rounded(cardColor, 14)
        }

        val heading = TextView(this).apply {
            text = title
            textSize = 14f
            setTextColor(goldColor)
            typeface = Typeface.DEFAULT_BOLD
        }

        val text = TextView(this).apply {
            this.text = body
            textSize = 13f
            setTextColor(whiteColor)
            setLineSpacing(dp(4).toFloat(), 1f)
            setPadding(0, dp(8), 0, 0)
        }

        box.addView(heading)
        box.addView(text)

        content.addView(
            box,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, dp(12))
            }
        )
    }

    private fun addButton(
        parent: LinearLayout,
        label: String,
        action: () -> Unit
    ) {
        val button = Button(this).apply {
            text = label
            textSize = 13f
            isAllCaps = false
            setTextColor(bgColor)
            background = rounded(goldColor, 12)
            setOnClickListener { action() }
        }

        parent.addView(
            button,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(50)
            ).apply {
                setMargins(0, 0, 0, dp(9))
            }
        )
    }

    private fun rounded(color: Int, radius: Int): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    // HOME PAGE
    private fun homePage() {
        addTitle(
            tr("DETECTOR COMMAND CENTER", "د کشف وسیلې مرکزي مرکز"),
            tr("Professional mineral detection platform",
                "د منرالونو د کشف مسلکي سیستم")
        )

        card(
            tr("SYSTEM STATUS", "د سیستم حالت"),
            "Controller: ESP32-S3\nConnection: $connectionStatus\nBattery: --%\nSensor health: Waiting for hardware"
        )

        card(
            tr("LIVE SIGNAL MONITOR", "د سیګنال ژوندی څار"),
            "SIGNAL: $sensorSignal\nNOISE: $sensorNoise\nSTABILITY: $sensorStability\n\nSignal graph: Waiting for real sensor data"
        )

        card(
            tr("TARGET INTELLIGENCE", "د هدف تحلیل"),
            "Metal type: --\nDepth: --\nTarget size: --\nAI confidence: --\n\nNo real target measurement available."
        )

        card(
            tr("3D GROUND VISUALIZATION", "د ځمکې درې بعدي لید"),
            "GROUND VIEW\n\nSurface: Ground level\nUnderground: Visualization pending\nTarget position: Not available\n\nIllustrative view only."
        )

        card(
            tr("DETECTOR CONTROL CENTER", "د وسیلې کنټرول"),
            "Detection mode: PI\nSensitivity: $sensitivity%\nController: ESP32-S3"
        )

        addButton(content, tr("INCREASE SENSITIVITY +", "حساسیت زیات کړه +")) {
            sensitivity = (sensitivity + 5).coerceAtMost(100)
            renderPage()
        }

        addButton(content, tr("DECREASE SENSITIVITY -", "حساسیت کم کړه -")) {
            sensitivity = (sensitivity - 5).coerceAtLeast(0)
            renderPage()
        }

        addButton(content, tr("OPEN SCAN CENTER", "د سکین برخه خلاصه کړه")) {
            currentPage = "Scan"
            renderPage()
        }

        card(
            tr("SCAN HISTORY", "د سکین تاریخچه"),
            "Stored scans: 0\nReports: No saved reports"
        )

        card(
            tr("SYSTEM INFORMATION", "د سیستم معلومات"),
            "Application: AFGHAN GOLD AI DETECTOR\nController: ESP32-S3\nDetection technology: PI\nWireless: Bluetooth LE\nAI model: Not installed"
        )
    }

    // BLUETOOTH PERMISSIONS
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
            scanError = e.message ?: "Scan failed"
            toast(scanError)
            renderPage()
        }
    }

    // STOP BLE SCAN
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

    // CONNECT TO DEVICE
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

    // DISCONNECT
    @SuppressLint("MissingPermission")
    private fun disconnectDevice() {
        try {
            bluetoothGatt?.disconnect()
        } catch (_: Exception) {
            connectionStatus = "DISCONNECTED"
            renderPage()
        }
    }

    // SCAN PAGE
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

        addButton(content, tr("START DEVICE SEARCH", "د وسیلې لټون پیل کړه")) {
            startBleScan()
        }

        addButton(content, tr("STOP SEARCH", "لټون بند کړه")) {
            stopBleScan()
            renderPage()
        }

        addButton(content, tr("DISCONNECT DEVICE", "وسیله قطع کړه")) {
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
            card(tr("SYSTEM MESSAGE", "د سیستم پیغام"), scanError)
        }

        card(
            tr("DETECTION STATUS", "د کشف حالت"),
            tr(
                "Waiting for real sensor measurements. Gold detection is not active yet.",
                "د حقیقي سنسر معلوماتو ته انتظار. د سرو زرو کشف لا فعال نه دی."
            )
        )
    }

    // AI PAGE
    private fun aiPage() {
        addTitle(
            "AI ANALYSIS CENTER",
            tr("Intelligent target analysis",
                "د هدف هوښیار تحلیل")
        )

        card(
            "AI ENGINE STATUS",
            "AI model: Not installed\nModel training: Pending\nSensor input: Not available\nAnalysis status: DEMO"
        )

        card(
            tr("TARGET CLASSIFICATION", "د هدف پېژندنه"),
            "Gold: --\nSilver: --\nCopper: --\nIron: --\nOther minerals: --"
        )

        card(
            tr("AI CONFIDENCE", "د AI باور کچه"),
            "Confidence: Not available\nPrediction: Waiting for real sensor data"
        )

        card(
            tr("IMPORTANT NOTICE", "مهم خبرتیا"),
            tr(
                "This screen is a user interface demonstration. It does not identify real gold.",
                "دا صفحه د اپلیکیشن د بڼې نمونه ده. حقیقي سره زر نه شي پېژندلای."
            )
        )
    }

    // MINERALS PAGE
    private fun mineralsPage() {
        addTitle(
            tr("MINERAL DATABASE", "د منرالونو معلومات"),
            tr("Reference information library",
                "د منرالونو د پېژندنې معلومات")
        )

        val minerals = listOf(
            "GOLD" to "Au | Precious metal | High density",
            "SILVER" to "Ag | Precious metal | High conductivity",
            "COPPER" to "Cu | Conductive metal",
            "IRON" to "Fe | Magnetic metal",
            "ALUMINUM" to "Al | Lightweight metal",
            "QUARTZ" to "SiO2 | Common mineral",
            "MAGNETITE" to "Fe3O4 | Magnetic mineral",
            "PYRITE" to "FeS2 | Iron sulfide",
            "CALCITE" to "CaCO3 | Carbonate mineral"
        )

        minerals.forEach { mineral ->
            card(mineral.first, mineral.second)
        }
    }

    // HISTORY PAGE
    private fun historyPage() {
        addTitle(
            tr("SCAN HISTORY", "د سکین تاریخچه"),
            tr("Previous scans and reports",
                "پخواني سکینونه او راپورونه")
        )

        card(
            tr("RECORDS", "ثبت شوي معلومات"),
            "Total scans: 0\nSaved targets: 0\nReports: 0"
        )

        card(
            tr("RECENT ACTIVITY", "وروستي فعالیتونه"),
            tr(
                "No scan records yet. Real records will be available after sensor integration.",
                "تر اوسه سکین نه دی ثبت شوی. د سنسر له نښلولو وروسته به معلومات ثبتېږي."
            )
        )
    }

    // SETTINGS PAGE
    private fun settingsPage() {
        addTitle(
            tr("SYSTEM SETTINGS", "د سیستم تنظیمات"),
            tr("Configure application preferences",
                "د اپلیکیشن تنظیمات")
        )

        card(
            tr("LANGUAGE", "ژبه"),
            if (pashto) "Current language: Pashto" else "Current language: English"
        )

        addButton(content, "English / پښتو") {
            pashto = !pashto
            renderPage()
        }

        card(
            tr("DETECTOR CONFIGURATION", "د کشف وسیلې تنظیمات"),
            "Controller: ESP32-S3\nMode: PI\nSensitivity: $sensitivity%"
        )

        card(
            tr("APPLICATION INFORMATION", "د اپلیکیشن معلومات"),
            "AFGHAN GOLD AI DETECTOR\nVersion: 1.0.0\nPlatform: Android\nWireless: Bluetooth LE"
        )

        addButton(content, tr("DISCONNECT BLUETOOTH", "بلوتوث قطع کړه")) {
            disconnectDevice()
        }
    }
}
