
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

    // TITANIUM PREMIUM DESIGN SYSTEM
    private val bgColor = Color.rgb(13, 16, 19)
    private val surfaceColor = Color.rgb(27, 32, 37)
    private val surfaceAlt = Color.rgb(36, 42, 48)
    private val platinum = Color.rgb(229, 233, 236)
    private val titanium = Color.rgb(169, 178, 185)
    private val champagne = Color.rgb(190, 166, 125)
    private val muted = Color.rgb(145, 155, 163)
    private val lineColor = Color.rgb(65, 74, 81)
    private val green = Color.rgb(105, 177, 139)
    private val red = Color.rgb(202, 112, 105)

    private lateinit var root: LinearLayout
    private lateinit var content: LinearLayout
    private lateinit var statusText: TextView

    private var currentPage = "Home"
    private var pashto = false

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

    private val foundDevices = mutableListOf<BluetoothDevice>()

    // REAL SENSOR DATA IS NOT AVAILABLE YET
    private var sensorSignal = "--"
    private var sensorNoise = "--"
    private var sensorStability = "--"
    private var receivedPackets = 0
    private var sensitivity = 50

    private val pages = listOf(
        "Home",
        "Scan",
        "AI",
        "3D Ground",
        "Minerals",
        "History",
        "Settings"
    )

    // BLE SCAN CALLBACK
    private val scanCallback = object : ScanCallback() {

        override fun onScanResult(
            callbackType: Int,
            result: ScanResult
        ) {
            runOnUiThread {
                try {
                    val address = result.device.address

                    if (foundDevices.none {
                            safeAddress(it) == address
                        }
                    ) {
                        foundDevices.add(result.device)
                    }

                    if (currentPage == "Scan") {
                        renderPage()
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

                if (currentPage == "Scan") {
                    renderPage()
                }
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

                if (
                    status == BluetoothGatt.GATT_SUCCESS &&
                    newState == BluetoothProfile.STATE_CONNECTED
                ) {
                    bluetoothGatt = gatt
                    connectionStatus = "CONNECTED"

                    try {
                        gatt.discoverServices()
                    } catch (_: SecurityException) {
                        scanError =
                            "Bluetooth connect permission required"
                    }

                    toast("BLE device connected")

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
                renderPage()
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
                    scanError =
                        "Service discovery failed: $status"
                }

                if (currentPage == "Scan") {
                    renderPage()
                }
            }
        }
    }

    // ACTIVITY CREATE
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

    // PERMISSION RESULT HANDLING
    @Deprecated("Deprecated in Android API")
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(
            requestCode,
            permissions,
            grantResults
        )

        if (requestCode == 1001) {

            val granted =
                grantResults.isNotEmpty() &&
                grantResults.all {
                    it == PackageManager.PERMISSION_GRANTED
                }

            if (granted) {
                toast("Bluetooth permission granted")
                startBleScan()
            } else {
                toast("Bluetooth permission denied")
                scanError = "Bluetooth permission is required"
                renderPage()
            }
        }
    }

    // ACTIVITY DESTROY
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
            setPadding(
                dp(18),
                dp(15),
                dp(18),
                dp(10)
            )
        }

        header.addView(
            label("AFGHAN GOLD", 21f, platinum, true)
        )

        header.addView(
            label(
                "AI DETECTOR  /  TITANIUM PREMIUM",
                10f,
                champagne,
                true
            ).apply {
                setPadding(0, dp(3), 0, dp(8))
            }
        )

        statusText = label(
            "",
            11f,
            if (connectionStatus == "CONNECTED") green else muted
        )

        header.addView(statusText)
        root.addView(header)

        // NAVIGATION
        val navScroll = HorizontalScrollViewCompat(this)

        val navRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(
                dp(10),
                dp(5),
                dp(10),
                dp(9)
            )
        }

        pages.forEach { page ->

            val title = when (page) {
                "Home" -> tr("HOME", "کور")
                "Scan" -> tr("SCAN", "سکین")
                "AI" -> "AI"
                "3D Ground" -> "3D GROUND"
                "Minerals" -> tr("MINERALS", "منرالونه")
                "History" -> tr("HISTORY", "تاریخچه")
                else -> tr("SETTINGS", "تنظیمات")
            }

            val selected = currentPage == page

            val button = Button(this).apply {
                text = title
                textSize = 10f
                isAllCaps = false
                minHeight = 0
                minimumHeight = 0

                setPadding(
                    dp(9),
                    0,
                    dp(9),
                    0
                )

                setTextColor(
                    if (selected) bgColor else titanium
                )

                background = rounded(
                    if (selected) champagne else surfaceColor,
                    9,
                    if (selected) champagne else lineColor
                )

                setOnClickListener {
                    currentPage = page
                    renderPage()
                }
            }

            navRow.addView(
                button,
                LinearLayout.LayoutParams(
                    dp(88),
                    dp(42)
                ).apply {
                    setMargins(
                        dp(3),
                        0,
                        dp(3),
                        0
                    )
                }
            )
        }

        navScroll.addView(navRow)
        root.addView(navScroll)

        // CONTENT SCROLL
        val scroll = ScrollView(this).apply {
            isFillViewport = true
        }

        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                dp(15),
                dp(13),
                dp(15),
                dp(24)
            )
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
            "3D Ground" -> groundPage()
            "Minerals" -> mineralsPage()
            "History" -> historyPage()
            "Settings" -> settingsPage()
        }
    }

    private fun updateStatus() {

        if (!::statusText.isInitialized) return

        statusText.text =
            "● $connectionStatus   |   ESP32-S3   |   Bluetooth LE"

        statusText.setTextColor(
            if (connectionStatus == "CONNECTED") green else muted
        )
    }

    // REUSABLE UI COMPONENTS
    private fun label(
        value: String,
        size: Float,
        color: Int,
        bold: Boolean = false
    ): TextView {

        return TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)

            if (bold) {
                typeface = Typeface.DEFAULT_BOLD
            }

            includeFontPadding = true
        }
    }

    private fun pageTitle(
        title: String,
        subtitle: String
    ) {
        content.addView(
            label(title, 20f, platinum, true)
        )

        content.addView(
            label(subtitle, 11f, muted).apply {
                setPadding(
                    0,
                    dp(4),
                    0,
                    dp(15)
                )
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

            setPadding(
                dp(14),
                dp(13),
                dp(14),
                dp(14)
            )

            background = rounded(
                surfaceColor,
                14,
                lineColor
            )
        }

        box.addView(
            label(title, 12f, champagne, true)
        )

        if (subtitle.isNotBlank()) {

            box.addView(
                label(subtitle, 10f, muted).apply {
                    setPadding(
                        0,
                        dp(4),
                        0,
                        dp(10)
                    )
                }
            )

        } else {

            box.addView(
                View(this).apply {
                    layoutParams =
                        LinearLayout.LayoutParams(
                            1,
                            dp(8)
                        )
                }
            )
        }

        box.body()

        content.addView(
            box,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(
                    0,
                    0,
                    0,
                    dp(11)
                )
            }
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

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        row.addView(
            metricCard(
                firstTitle,
                firstValue,
                firstNote
            ),
            LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f
            ).apply {
                setMargins(
                    dp(3),
                    dp(3),
                    dp(4),
                    dp(3)
                )
            }
        )

        row.addView(
            metricCard(
                secondTitle,
                secondValue,
                secondNote
            ),
            LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f
            ).apply {
                setMargins(
                    dp(4),
                    dp(3),
                    dp(3),
                    dp(3)
                )
            }
        )

        parent.addView(row)
    }

    private fun metricCard(
        title: String,
        value: String,
        note: String
    ): LinearLayout {

        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL

            setPadding(
                dp(10),
                dp(11),
                dp(8),
                dp(10)
            )

            background = rounded(
                surfaceAlt,
                10,
                lineColor
            )

            addView(
                label(title, 9f, muted, true)
            )

            addView(
                label(value, 20f, platinum, true).apply {
                    setPadding(
                        0,
                        dp(5),
                        0,
                        dp(2)
                    )
                }
            )

            addView(
                label(note, 9f, muted)
            )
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

            setPadding(
                dp(5),
                0,
                dp(5),
                0
            )

            setTextColor(
                if (primary) bgColor else platinum
            )

            background = rounded(
                if (primary) champagne else surfaceAlt,
                10,
                if (primary) champagne else lineColor
            )

            setOnClickListener {
                action()
            }
        }

        parent.addView(
            button,
            LinearLayout.LayoutParams(
                0,
                dp(47),
                1f
            ).apply {
                setMargins(
                    dp(3),
                    dp(4),
                    dp(3),
                    dp(4)
                )
            }
        )
    }

    private fun fullButton(
        text: String,
        action: () -> Unit
    ) {

        val button = Button(this).apply {
            this.text = text
            textSize = 12f
            isAllCaps = false
            setTextColor(bgColor)

            background = rounded(
                champagne,
                11,
                champagne
            )

            setOnClickListener {
                action()
            }
        }

        content.addView(
            button,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(49)
            ).apply {
                setMargins(
                    0,
                    dp(2),
                    0,
                    dp(10)
                )
            }
        )
    }

    private fun infoText(
        parent: LinearLayout,
        text: String
    ) {

        parent.addView(
            label(text, 11f, platinum).apply {
                setLineSpacing(
                    dp(3).toFloat(),
                    1f
                )
            }
        )
    }

    private fun rounded(
        color: Int,
        radius: Int,
        stroke: Int
    ): GradientDrawable {

        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            setStroke(dp(1), stroke)
        }
    }

    private fun dp(value: Int): Int {
        return (
            value * resources.displayMetrics.density
        ).toInt()
    }

    private fun toast(message: String) {
        Toast.makeText(
            this,
            message,
            Toast.LENGTH_SHORT
        ).show()
    }

    // 1. HOME DASHBOARD
    private fun homePage() {

        pageTitle(
            tr(
                "DETECTOR COMMAND CENTER",
                "د کشف وسیلې مرکزي مرکز"
            ),
            tr(
                "Professional mineral detection platform",
                "د منرالونو د کشف مسلکي سیستم"
            )
        )

        panel(
            tr("SYSTEM OVERVIEW", "د سیستم عمومي حالت"),
            "CONTROLLER / HARDWARE STATUS"
        ) {

            addView(
                label(
                    "ESP32-S3  •  PI DETECTION",
                    15f,
                    platinum,
                    true
                )
            )

            addView(
                label(
                    "CONNECTION  $connectionStatus",
                    11f,
                    if (connectionStatus == "CONNECTED") green
                    else champagne,
                    true
                ).apply {
                    setPadding(
                        0,
                        dp(8),
                        0,
                        dp(4)
                    )
                }
            )

            addView(
                label(
                    "DEVICE  $connectedDeviceName",
                    10f,
                    muted
                )
            )

            addView(
                label(
                    "BATTERY  --   |   SENSOR  WAITING FOR HARDWARE",
                    9f,
                    muted
                ).apply {
                    setPadding(
                        0,
                        dp(6),
                        0,
                        0
                    )
                }
            )
        }

        panel(
            tr("LIVE SYSTEM MONITOR", "د سیستم ژوندی څار"),
            "REAL SENSOR TELEMETRY"
        ) {

            metricRow(
                this,
                "SIGNAL",
                sensorSignal,
                "No sensor data",
                "NOISE",
                sensorNoise,
                "Not measured"
            )

            metricRow(
                this,
                "STABILITY",
                sensorStability,
                "Not measured",
                "PACKETS",
                receivedPackets.toString(),
                "BLE data packets"
            )

            addView(
                label(
                    "SIGNAL GRAPH",
                    9f,
                    champagne,
                    true
                ).apply {
                    setPadding(
                        0,
                        dp(9),
                        0,
                        dp(5)
                    )
                }
            )

            addView(
                label(
                    "Live waveform will appear after sensor streaming is implemented.",
                    10f,
                    muted
                )
            )
        }

        panel(
            tr("TARGET INTELLIGENCE", "د هدف تحلیل"),
            "AI CLASSIFICATION / TARGET METRICS"
        ) {

            metricRow(
                this,
                "METAL TYPE",
                "--",
                "Not identified",
                "DEPTH",
                "--",
                "Not measured"
            )

            metricRow(
                this,
                "TARGET SIZE",
                "--",
                "Not measured",
                "AI MODEL",
                "OFFLINE",
                "Not installed"
            )
        }

        panel(
            tr(
                "3D GROUND VISUALIZATION",
                "د ځمکې درې بعدي لید"
            ),
            "GROUND MAPPING PREVIEW"
        ) {

            // FIXED: USE ACTIVITY CONTEXT
            val preview = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER

                setPadding(
                    dp(12),
                    dp(23),
                    dp(12),
                    dp(23)
                )

                background = rounded(
                    bgColor,
                    11,
                    lineColor
                )
            }

            preview.addView(
                label("3D", 34f, titanium, true)
            )

            preview.addView(
                label(
                    "GROUND SCAN",
                    12f,
                    platinum,
                    true
                ).apply {
                    setPadding(
                        0,
                        dp(5),
                        0,
                        dp(4)
                    )
                }
            )

            preview.addView(
                label(
                    "Awaiting real scan measurements",
                    10f,
                    muted
                )
            )

            addView(
                preview,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(142)
                )
            )

            addView(
                label(
                    "3D visualization is a preview until real scan data is available.",
                    9f,
                    muted
                ).apply {
                    setPadding(
                        0,
                        dp(7),
                        0,
                        0
                    )
                }
            )
        }

        panel(
            tr(
                "DETECTOR CONTROL CENTER",
                "د کشف وسیلې کنټرول"
            ),
            "PI MODE / LOCAL SENSITIVITY SETTING"
        ) {

            addView(
                label(
                    "DETECTION MODE     PI",
                    12f,
                    platinum,
                    true
                )
            )

            addView(
                label(
                    "SENSITIVITY     $sensitivity / 100",
                    11f,
                    champagne,
                    true
                ).apply {
                    setPadding(
                        0,
                        dp(9),
                        0,
                        dp(3)
                    )
                }
            )

            val row = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
            }

            actionButton(row, "− DECREASE") {
                sensitivity =
                    (sensitivity - 5).coerceAtLeast(0)
                renderPage()
            }

            actionButton(row, "+ INCREASE", true) {
                sensitivity =
                    (sensitivity + 5).coerceAtMost(100)
                renderPage()
            }

            addView(row)

            addView(
                label(
                    "This setting is local to the app; ESP32 control is not implemented yet.",
                    9f,
                    muted
                )
            )
        }

        panel(
            tr("QUICK OPERATIONS", "چټک عملیات"),
            "DETECTOR WORKSPACE"
        ) {

            val row = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
            }

            actionButton(row, "OPEN SCAN", true) {
                currentPage = "Scan"
                renderPage()
            }

            actionButton(row, "AI ANALYSIS") {
                currentPage = "AI"
                renderPage()
            }

            addView(row)

            val row2 = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
            }

            actionButton(row2, "3D GROUND") {
                currentPage = "3D Ground"
                renderPage()
            }

            actionButton(row2, "HISTORY") {
                currentPage = "History"
                renderPage()
            }

            addView(row2)
        }

        panel(
            tr("SCAN HISTORY", "د سکین تاریخچه")
        ) {
            infoText(
                this,
                "Saved scans: 0\nNo scan reports are stored yet."
            )
        }

        panel(
            tr("SYSTEM INFORMATION", "د سیستم معلومات")
        ) {
            infoText(
                this,
                "Application: AFGHAN GOLD AI DETECTOR\n" +
                    "Controller target: ESP32-S3\n" +
                    "Detection architecture: PI\n" +
                    "Wireless transport: Bluetooth LE\n" +
                    "AI model: Not installed"
            )
        }
    }

    // BLUETOOTH PERMISSIONS
    private fun hasBlePermissions(): Boolean {

        return if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        ) {

            checkSelfPermission(
                Manifest.permission.BLUETOOTH_SCAN
            ) == PackageManager.PERMISSION_GRANTED &&

            checkSelfPermission(
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED

        } else {

            checkSelfPermission(
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun requestBlePermissions() {

        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        ) {

            requestPermissions(
                arrayOf(
                    Manifest.permission.BLUETOOTH_SCAN,
                    Manifest.permission.BLUETOOTH_CONNECT
                ),
                1001
            )

        } else {

            requestPermissions(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION
                ),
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
            scanError = e.message ?: "BLE scan failed"

            toast(scanError)
            renderPage()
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

    private fun safeAddress(
        device: BluetoothDevice
    ): String {

        return try {
            device.address ?: ""
        } catch (_: SecurityException) {
            ""
        }
    }

    private fun safeName(
        device: BluetoothDevice
    ): String {

        return try {
            device.name ?: "Unnamed BLE device"
        } catch (_: SecurityException) {
            "BLE device"
        }
    }

    // CONNECT TO ESP32 OR OTHER BLE DEVICE
    @SuppressLint("MissingPermission")
    private fun connectToDevice(
        device: BluetoothDevice
    ) {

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

            bluetoothGatt =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {

                    device.connectGatt(
                        this,
                        false,
                        gattCallback,
                        BluetoothDevice.TRANSPORT_LE
                    )

                } else {

                    device.connectGatt(
                        this,
                        false,
                        gattCallback
                    )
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

        try {

            bluetoothGatt?.disconnect()

        } catch (_: Exception) {

            connectionStatus = "DISCONNECTED"
            connectedDeviceName = "Not connected"

            renderPage()
        }
    }

    // 2. SCAN PAGE
    private fun scanPage() {

        pageTitle(
            tr(
                "ADVANCED SCAN CENTER",
                "پرمختللی سکین مرکز"
            ),
            tr(
                "BLE connection and detector status",
                "د بلوتوث اتصال او د کشف وسیلې حالت"
            )
        )

        panel(
            tr("CONNECTION STATUS", "د اتصال حالت")
        ) {

            infoText(
                this,
                "Status: $connectionStatus\n" +
                    "Device: $connectedDeviceName\n" +
                    "BLE scanning: $isScanning"
            )
        }

        panel(
            tr("DETECTOR HARDWARE", "د کشف هارډویر")
        ) {

            infoText(
                this,
                "Controller: ESP32-S3\n" +
                    "Protocol: Bluetooth LE\n" +
                    "Detection mode: PI\n" +
                    "Sensor stream: Not implemented"
            )
        }

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        actionButton(
            controls,
            "START SEARCH",
            true
        ) {
            startBleScan()
        }

        actionButton(
            controls,
            "STOP SEARCH"
        ) {
            stopBleScan()
            renderPage()
        }

        content.addView(controls)

        fullButton("DISCONNECT DEVICE") {
            disconnectDevice()
        }

        panel(
            tr("DISCOVERED DEVICES", "پیدا شوي وسایل"),
            "Devices found: ${foundDevices.size}"
        ) {

            if (foundDevices.isEmpty()) {

                infoText(
                    this,
                    "No devices found. Turn on the ESP32 and start searching."
                )

            } else {

                foundDevices.toList().forEach { device ->

                    val name = safeName(device)
                    val address = safeAddress(device)

                    addView(
                        label(
                            "$name\n$address",
                            11f,
                            platinum
                        ).apply {
                            setPadding(
                                0,
                                dp(7),
                                0,
                                dp(5)
                            )
                        }
                    )

                    val connect =
                        Button(this@MainActivity).apply {

                            text = "CONNECT"
                            textSize = 10f
                            isAllCaps = false
                            setTextColor(bgColor)

                            background = rounded(
                                champagne,
                                9,
                                champagne
                            )

                            setOnClickListener {
                                connectToDevice(device)
                            }
                        }

                    addView(
                        connect,
                        LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            dp(43)
                        )
                    )
                }
            }
        }

        panel(
            tr(
                "LIVE SENSOR MONITOR",
                "د سنسر ژوندی څار"
            )
        ) {

            infoText(
                this,
                "Signal: $sensorSignal\n" +
                    "Noise: $sensorNoise\n" +
                    "Stability: $sensorStability\n" +
                    "Received packets: $receivedPackets"
            )
        }

        if (scanError.isNotBlank()) {

            panel(
                tr("SYSTEM MESSAGE", "د سیستم پیغام")
            ) {

                addView(
                    label(
                        scanError,
                        11f,
                        red
                    )
                )
            }
        }

        panel(
            tr("DETECTION STATUS", "د کشف حالت")
        ) {

            infoText(
                this,
                "BLE scanning and connection are available. " +
                    "Actual detector readings require ESP32 firmware, " +
                    "GATT characteristics and sensor data parsing."
            )
        }
    }

    // 3. AI ANALYSIS PAGE
    private fun aiPage() {

        pageTitle(
            "AI ANALYSIS CENTER",
            tr(
                "Target intelligence",
                "د هدف هوښیار تحلیل"
            )
        )

        panel(
            "AI ENGINE STATUS",
            "MODEL AND SENSOR INPUT"
        ) {

            infoText(
                this,
                "AI model: Not installed\n" +
                    "Training: Pending\n" +
                    "Sensor input: Not available\n" +
                    "Analysis: Inactive"
            )
        }

        panel(
            tr(
                "TARGET CLASSIFICATION",
                "د هدف پېژندنه"
            )
        ) {

            infoText(
                this,
                "Gold: --\n" +
                    "Silver: --\n" +
                    "Copper: --\n" +
                    "Iron: --\n" +
                    "Other minerals: --"
            )
        }

        panel(
            tr(
                "AI CONFIDENCE",
                "د AI باور کچه"
            )
        ) {

            infoText(
                this,
                "Confidence: Not available\n" +
                    "Prediction: Waiting for validated sensor data and a trained model."
            )
        }

        panel(
            tr(
                "IMPORTANT NOTICE",
                "مهم خبرتیا"
            )
        ) {

            infoText(
                this,
                "This is an interface only. " +
                    "It does not currently identify gold or other metals."
            )
        }
    }

    // 4. 3D GROUND PAGE
    private fun groundPage() {

        pageTitle(
            "3D GROUND SCAN",
            tr(
                "Subsurface visualization workspace",
                "د ځمکې لاندې د معلوماتو لید"
            )
        )

        panel(
            "GROUND MODEL",
            "3D SCAN VISUALIZATION"
        ) {

            // FIXED: USE ACTIVITY CONTEXT
            val preview = LinearLayout(this@MainActivity).apply {

                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER

                setPadding(
                    dp(15),
                    dp(35),
                    dp(15),
                    dp(35)
                )

                background = rounded(
                    bgColor,
                    12,
                    lineColor
                )
            }

            preview.addView(
                label(
                    "3D",
                    42f,
                    titanium,
                    true
                )
            )

            preview.addView(
                label(
                    "SUBSURFACE MODEL",
                    12f,
                    platinum,
                    true
                ).apply {
                    setPadding(
                        0,
                        dp(6),
                        0,
                        dp(5)
                    )
                }
            )

            preview.addView(
                label(
                    "No scan grid available",
                    10f,
                    muted
                )
            )

            addView(
                preview,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(190)
                )
            )
        }

        panel("SCAN PARAMETERS") {

            infoText(
                this,
                "Grid: Not configured\n" +
                    "Scan points: 0\n" +
                    "Depth map: Unavailable\n" +
                    "Target coordinates: Unavailable"
            )
        }

        panel("DATA REQUIREMENT") {

            infoText(
                this,
                "A real 3D ground map requires measured scan points, " +
                    "calibrated sensor readings and a defined scan grid. " +
                    "No depth or target position is currently estimated."
            )
        }
    }

    // 5. MINERALS PAGE
    private fun mineralsPage() {

        pageTitle(
            tr(
                "MINERAL DATABASE",
                "د منرالونو معلومات"
            ),
            tr(
                "Reference information library",
                "د منرالونو د پېژندنې معلومات"
            )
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

                addView(
                    label(
                        mineral.second,
                        11f,
                        muted
                    )
                )
            }
        }
    }

    // 6. HISTORY PAGE
    private fun historyPage() {

        pageTitle(
            tr(
                "SCAN HISTORY",
                "د سکین تاریخچه"
            ),
            tr(
                "Previous scans and reports",
                "پخواني سکینونه او راپورونه"
            )
        )

        panel(
            tr(
                "RECORD SUMMARY",
                "د ثبتونو لنډیز"
            )
        ) {

            metricRow(
                this,
                "TOTAL SCANS",
                "0",
                "Saved records",
                "REPORTS",
                "0",
                "Available reports"
            )
        }

        panel(
            tr(
                "RECENT ACTIVITY",
                "وروستي فعالیتونه"
            )
        ) {

            infoText(
                this,
                "No scan records yet. " +
                    "Persistent scan storage will be added after sensor data integration."
            )
        }
    }

    // 7. SETTINGS PAGE
    private fun settingsPage() {

        pageTitle(
            tr(
                "SYSTEM SETTINGS",
                "د سیستم تنظیمات"
            ),
            tr(
                "Application preferences",
                "د اپلیکیشن تنظیمات"
            )
        )

        panel(
            tr(
                "LANGUAGE",
                "ژبه"
            )
        ) {

            addView(
                label(
                    if (pashto) {
                        "Current language: Pashto"
                    } else {
                        "Current language: English"
                    },
                    11f,
                    platinum
                )
            )

            val languageRow =
                LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                }

            actionButton(
                languageRow,
                "ENGLISH / پښتو",
                true
            ) {

                pashto = !pashto
                renderPage()
            }

            addView(languageRow)
        }

        panel(
            tr(
                "DETECTOR CONFIGURATION",
                "د کشف وسیلې تنظیمات"
            )
        ) {

            infoText(
                this,
                "Controller target: ESP32-S3\n" +
                    "Detection mode: PI\n" +
                    "Sensitivity: $sensitivity / 100\n" +
                    "Hardware command link: Not implemented"
            )
        }

        panel(
            tr(
                "APPLICATION INFORMATION",
                "د اپلیکیشن معلومات"
            )
        ) {

            infoText(
                this,
                "AFGHAN GOLD AI DETECTOR\n" +
                    "UI: Titanium Premium\n" +
                    "Platform: Native Android / Kotlin\n" +
                    "Wireless: Bluetooth LE"
            )
        }

        fullButton(
            tr(
                "DISCONNECT BLUETOOTH",
                "بلوتوث قطع کړه"
            )
        ) {
            disconnectDevice()
        }
    }

    // HORIZONTAL SCROLL VIEW
    private class HorizontalScrollViewCompat(
        context: Context
    ) : android.widget.HorizontalScrollView(context) {

        init {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
        }
    }
}
