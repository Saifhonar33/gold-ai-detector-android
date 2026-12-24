package com.gold.aidetector

import android.Manifest
import android.app.Activity
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.*
import java.util.UUID

class MainActivity : Activity() {

    private val bg = Color.rgb(7, 12, 22)
    private val panel = Color.rgb(17, 26, 42)
    private val panel2 = Color.rgb(23, 35, 53)
    private val gold = Color.rgb(239, 184, 67)
    private val green = Color.rgb(55, 210, 135)
    private val muted = Color.rgb(145, 160, 181)
    private val white = Color.WHITE

    private lateinit var root: LinearLayout
    private lateinit var content: LinearLayout
    private lateinit var statusText: TextView

    private var currentPage = "Dashboard"
    private var pashto = false
    private var scanning = false
    private var connected = false
    private var gatt: BluetoothGatt? = null

    private val devices = mutableListOf<BluetoothDevice>()
    private val handler = Handler(Looper.getMainLooper())

    private val bluetoothManager by lazy {
        getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    }

    private val bluetoothAdapter by lazy {
        bluetoothManager.adapter
    }

    private val scanner by lazy {
        bluetoothAdapter?.bluetoothLeScanner
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(type: Int, result: ScanResult) {
            val device = result.device

            runOnUiThread {
                if (devices.none { it.address == device.address }) {
                    devices.add(device)
                    if (currentPage == "Scan") renderPage()
                }
            }
        }

        override fun onScanFailed(errorCode: Int) {
            runOnUiThread {
                scanning = false
                renderPage()
                toast("Bluetooth scan failed: $errorCode")
            }
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(
            bluetoothGatt: BluetoothGatt,
            status: Int,
            newState: Int
        ) {
            runOnUiThread {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    connected = true
                    gatt = bluetoothGatt
                    statusText.text = "DEVICE CONNECTED"
                    statusText.setTextColor(green)
                    toast("Device connected")
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    connected = false
                    gatt = null
                    statusText.text = "NOT CONNECTED"
                    statusText.setTextColor(muted)
                    toast("Device disconnected")
                }

                if (currentPage == "Scan") renderPage()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildApp()
    }

    override fun onDestroy() {
        stopBleScan()
        gatt?.close()
        gatt = null
        super.onDestroy()
    }

    private fun buildApp() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20.dp(), 18.dp(), 20.dp(), 14.dp())
            background = shape(panel, 0)
        }

        val top = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            orientation = LinearLayout.HORIZONTAL
        }

        val brand = TextView(this).apply {
            text = "AFGHAN  GOLD"
            textSize = 19f
            setTextColor(gold)
            typeface = Typeface.DEFAULT_BOLD
        }

        val version = TextView(this).apply {
            text = "  AI DETECTOR"
            textSize = 11f
            setTextColor(white)
            typeface = Typeface.DEFAULT_BOLD
        }

        top.addView(brand)
        top.addView(version)

        val spacer = View(this)
        top.addView(spacer, LinearLayout.LayoutParams(0, 1, 1f))

        val language = TextView(this).apply {
            text = if (pashto) "EN" else "پښتو"
            textSize = 13f
            setTextColor(gold)
            setPadding(12.dp(), 8.dp(), 12.dp(), 8.dp())
            background = shape(panel2, 10)
            setOnClickListener {
                pashto = !pashto
                renderPage()
            }
        }

        top.addView(language)
        header.addView(top)

        statusText = TextView(this).apply {
            text = "NOT CONNECTED"
            textSize = 10f
            letterSpacing = 1.2f
            setTextColor(muted)
            setPadding(0, 10.dp(), 0, 0)
        }

        header.addView(statusText)

        root.addView(
            header,
            LinearLayout.LayoutParams(-1, -2)
        )

        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16.dp(), 16.dp(), 16.dp(), 16.dp())
        }

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(content)
        }

        root.addView(
            scroll,
            LinearLayout.LayoutParams(0, 0, 1f)
        )

        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(4.dp(), 9.dp(), 4.dp(), 9.dp())
            background = shape(panel, 0)
        }

        val pages = listOf(
            "Dashboard",
            "Scan",
            "AI",
            "Minerals",
            "History",
            "Settings"
        )

        pages.forEach { page ->
            val item = TextView(this).apply {
                text = when (page) {
                    "Dashboard" -> "⌂\nHome"
                    "Scan" -> "◎\nScan"
                    "AI" -> "✦\nAI"
                    "Minerals" -> "◇\nMinerals"
                    "History" -> "◷\nHistory"
                    else -> "⚙\nSettings"
                }
                gravity = Gravity.CENTER
                textSize = 10f
                setTextColor(if (page == currentPage) gold else muted)
                setPadding(2.dp(), 5.dp(), 2.dp(), 5.dp())
                setOnClickListener {
                    currentPage = page
                    renderPage()
                    updateNavigation(nav, pages)
                }
            }

            nav.addView(
                item,
                LinearLayout.LayoutParams(0, -2, 1f)
            )
        }

        root.addView(nav)
        setContentView(root)

        renderPage()
    }

    private fun updateNavigation(
        nav: LinearLayout,
        pages: List<String>
    ) {
        for (i in 0 until nav.childCount) {
            val item = nav.getChildAt(i) as TextView
            item.setTextColor(
                if (pages[i] == currentPage) gold else muted
            )
        }
    }

    private fun renderPage() {
        content.removeAllViews()

        when (currentPage) {
            "Dashboard" -> dashboardPage()
            "Scan" -> scanPage()
            "AI" -> aiPage()
            "Minerals" -> mineralsPage()
            "History" -> historyPage()
            "Settings" -> settingsPage()
        }
    }

    private fun heading(title: String, subtitle: String = "") {
        text(title, 23f, white, true)
        if (subtitle.isNotEmpty()) {
            text(subtitle, 12f, muted)
        }
        space(16)
    }

    private fun dashboardPage() {
        heading(
            if (pashto) "اصلي ډشبورډ" else "DETECTOR DASHBOARD",
            if (pashto) "د کشف سیسټم عمومي حالت" else
                "Advanced mineral detection interface"
        )

        val hero = card()
        hero.addView(text("SYSTEM STATUS", 11f, muted, true))
        hero.addView(spaceView(8))

        val state = TextView(this).apply {
            text = if (connected) "CONNECTED" else "STANDBY"
            textSize = 25f
            setTextColor(if (connected) green else gold)
            typeface = Typeface.DEFAULT_BOLD
        }

        hero.addView(state)
        hero.addView(spaceView(5))
        hero.addView(
            text(
                if (connected) "ESP32 connection established"
                else "Waiting for detector hardware",
                12f,
                muted
            )
        )

        content.addView(hero)
        space(12)

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        metricCard(row, "SIGNAL", "--", "No sensor data")
        metricCard(row, "DEPTH", "--", "Not calibrated")

        content.addView(row)
        space(12)

        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        metricCard(row2, "TARGET", "--", "No target")
        metricCard(row2, "ACCURACY", "--", "No AI model")

        content.addView(row2)
        space(16)

        val graphCard = card()
        graphCard.addView(text("SIGNAL MONITOR", 13f, gold, true))
        graphCard.addView(spaceView(12))

        graphCard.addView(
            SignalGraph(this),
            LinearLayout.LayoutParams(-1, 150.dp())
        )

        graphCard.addView(spaceView(8))
        graphCard.addView(
            text("DEMO DISPLAY • NO LIVE SENSOR DATA", 10f, muted)
        )

        content.addView(graphCard)
        space(16)

        actionButton(
            if (pashto) "د سکین پاڼې ته لاړ شه" else "OPEN DETECTOR SCAN",
            gold
        ) {
            currentPage = "Scan"
            renderPage()
        }

        space(10)

        actionButton("AI MINERAL ANALYSIS", panel2) {
            currentPage = "AI"
            renderPage()
        }
    }

    private fun metricCard(
        row: LinearLayout,
        title: String,
        value: String,
        note: String
    ) {
        val box = card()
        box.addView(text(title, 10f, muted, true))
        box.addView(spaceView(8))
        box.addView(text(value, 24f, gold, true))
        box.addView(spaceView(4))
        box.addView(text(note, 10f, muted))

        row.addView(
            box,
            LinearLayout.LayoutParams(0, -2, 1f).apply {
                marginEnd = 6.dp()
            }
        )
    }

    private fun scanPage() {
        heading(
            if (pashto) "د وسیلې سکین" else "DEVICE SCANNER",
            "Bluetooth Low Energy • ESP32-S3"
        )

        val connectionCard = card()
        connectionCard.addView(text("HARDWARE CONNECTION", 12f, gold, true))
        connectionCard.addView(spaceView(8))
        connectionCard.addView(
            text(
                if (connected) "ESP32 DEVICE CONNECTED"
                else "NO DETECTOR CONNECTED",
                17f,
                if (connected) green else white,
                true
            )
        )
        connectionCard.addView(spaceView(5))
        connectionCard.addView(
            text(
                "BLE connection is for future ESP32 hardware integration.",
                11f,
                muted
            )
        )

        content.addView(connectionCard)
        space(14)

        actionButton(
            if (scanning) "STOP BLUETOOTH SCAN"
            else "START BLUETOOTH SCAN",
            if (scanning) Color.rgb(150, 55, 55) else gold
        ) {
            if (scanning) stopBleScan() else requestBlePermissions()
        }

        space(10)

        actionButton("CLEAR DEVICE LIST", panel2) {
            devices.clear()
            renderPage()
        }

        space(16)
        text("AVAILABLE BLE DEVICES", 13f, white, true)
        space(8)

        if (devices.isEmpty()) {
            val empty = card()
            empty.addView(text("No devices found yet.", 14f, muted))
            empty.addView(spaceView(5))
            empty.addView(
                text(
                    "Turn on Bluetooth and start scanning.",
                    11f,
                    muted
                )
            )
            content.addView(empty)
        } else {
            devices.forEach { device ->
                val item = card()

                val name = try {
                    device.name ?: "Unknown BLE Device"
                } catch (_: SecurityException) {
                    "BLE Device"
                }

                item.addView(text(name, 14f, white, true))
                item.addView(spaceView(5))

                val address = try {
                    device.address
                } catch (_: SecurityException) {
                    "Address unavailable"
                }

                item.addView(text(address, 10f, muted))
                item.addView(spaceView(9))

                actionButton("CONNECT TO DEVICE", panel2) {
                    connectDevice(device)
                }

                content.addView(item)
                space(8)
            }
        }
    }

    private fun requestBlePermissions() {
        if (Build.VERSION.SDK_INT >= 31) {
            val permissions = arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT
            )

            val missing = permissions.filter {
                checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
            }

            if (missing.isNotEmpty()) {
                requestPermissions(missing.toTypedArray(), 1001)
            } else {
                startBleScan()
            }
        } else {
            val permission = Manifest.permission.ACCESS_FINE_LOCATION

            if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(permission), 1001)
            } else {
                startBleScan()
            }
        }
    }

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
            if (grantResults.isNotEmpty() &&
                grantResults.all { it == PackageManager.PERMISSION_GRANTED }
            ) {
                startBleScan()
            } else {
                toast("Bluetooth permission is required.")
            }
        }
    }

    private fun startBleScan() {
        try {
            if (bluetoothAdapter == null) {
                toast("Bluetooth is not supported.")
                return
            }

            if (bluetoothAdapter?.isEnabled != true) {
                toast("Please turn on Bluetooth.")
                return
            }

            devices.clear()
            scanner?.startScan(scanCallback)
            scanning = true
            renderPage()

            handler.postDelayed({
                stopBleScan()
            }, 15000)

        } catch (_: SecurityException) {
            toast("Bluetooth permission denied.")
        } catch (_: Exception) {
            toast("Unable to start Bluetooth scan.")
        }
    }

    private fun stopBleScan() {
        try {
            scanner?.stopScan(scanCallback)
        } catch (_: Exception) {
        }

        scanning = false

        if (::content.isInitialized && currentPage == "Scan") {
            renderPage()
        }
    }

    private fun connectDevice(device: BluetoothDevice) {
        try {
            stopBleScan()
            gatt?.close()
            gatt = device.connectGatt(
                this,
                false,
                gattCallback
            )
            toast("Connecting...")
        } catch (_: SecurityException) {
            toast("Bluetooth permission required.")
        } catch (_: Exception) {
            toast("Connection failed.")
        }
    }

    private fun aiPage() {
        heading(
            "AI MINERAL ANALYSIS",
            "Intelligent signal interpretation interface"
        )

        val box = card()
        box.addView(text("AI ENGINE STATUS", 12f, gold, true))
        box.addView(spaceView(12))
        box.addView(text("MODEL NOT INSTALLED", 20f, white, true))
        box.addView(spaceView(8))
        box.addView(
            text(
                "The AI engine will require real detector signals, " +
                    "calibration data and a trained model.",
                12f,
                muted
            )
        )

        content.addView(box)
        space(12)

        val info = card()
        info.addView(text("ANALYSIS MODULES", 13f, gold, true))
        info.addView(spaceView(12))

        val modules = listOf(
            "Signal classification",
            "Metal response analysis",
            "Mineral identification",
            "Target depth estimation",
            "Noise reduction",
            "Confidence evaluation"
        )

        modules.forEach {
            info.addView(text("◇  $it", 13f, white))
            info.addView(spaceView(10))
        }

        content.addView(info)
        space(12)

        val note = card()
        note.addView(
            text(
                "IMPORTANT: No real AI analysis is available until " +
                    "the detector hardware and validated AI model are connected.",
                11f,
                muted
            )
        )
        content.addView(note)
    }

    private fun mineralsPage() {
        heading(
            "MINERAL DATABASE",
            "Reference information • Identification guide"
        )

        val minerals = listOf(
            Triple("GOLD", "Au", "Precious metal"),
            Triple("SILVER", "Ag", "Precious metal"),
            Triple("COPPER", "Cu", "Conductive metal"),
            Triple("IRON", "Fe", "Magnetic metal"),
            Triple("ALUMINUM", "Al", "Lightweight metal"),
            Triple("QUARTZ", "SiO₂", "Common mineral")
        )

        minerals.forEach { mineral ->
            val item = card()
            item.addView(text(mineral.first, 16f, gold, true))
            item.addView(spaceView(5))
            item.addView(text("Chemical symbol: ${mineral.second}", 12f, white))
            item.addView(spaceView(3))
            item.addView(text(mineral.third, 11f, muted))
            content.addView(item)
            space(8)
        }

        val note = card()
        note.addView(
            text(
                "This database is an educational reference. " +
                    "The app cannot identify these minerals without real sensor data.",
                11f,
                muted
            )
        )
        content.addView(note)
    }

    private fun historyPage() {
        heading(
            "DETECTION HISTORY",
            "Saved scan records"
        )

        val empty = card()
        empty.addView(text("NO SCAN RECORDS", 16f, gold, true))
        empty.addView(spaceView(8))
        empty.addView(
            text(
                "Your future detector measurements and analysis records " +
                    "will appear here after hardware integration.",
                12f,
                muted
            )
        )

        content.addView(empty)
    }

    private fun settingsPage() {
        heading(
            "SYSTEM SETTINGS",
            "Application configuration"
        )

        val connection = card()
        connection.addView(text("BLUETOOTH", 13f, gold, true))
        connection.addView(spaceView(8))
        connection.addView(
            text(
                if (connected) "Connected" else "Not connected",
                14f,
                if (connected) green else muted
            )
        )

        actionButton("DISCONNECT DEVICE", panel2) {
            try {
                gatt?.disconnect()
                gatt?.close()
                gatt = null
                connected = false
                statusText.text = "NOT CONNECTED"
                statusText.setTextColor(muted)
                renderPage()
            } catch (_: Exception) {
                toast("Unable to disconnect.")
            }
        }

        content.addView(connection)
        space(12)

        val app = card()
        app.addView(text("APPLICATION INFORMATION", 13f, gold, true))
        app.addView(spaceView(10))
        app.addView(text("AFGHAN GOLD AI DETECTOR", 14f, white, true))
        app.addView(text("Version 1.0.0", 11f, muted))
        app.addView(spaceView(8))
        app.addView(text("Platform: Android", 11f, muted))
        app.addView(text("Hardware target: ESP32-S3", 11f, muted))
        app.addView(text("Communication: Bluetooth LE", 11f, muted))
        content.addView(app)
    }

    private fun card(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(15.dp(), 15.dp(), 15.dp(), 15.dp())
            background = shape(panel, 16)
        }
    }

    private fun text(
        value: String,
        size: Float,
        color: Int,
        bold: Boolean = false
    ): TextView {
        return TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }
    }

    private fun actionButton(
        label: String,
        color: Int,
        action: () -> Unit
    ) {
        val button = TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(if (color == gold) bg else white)
            setPadding(14.dp(), 15.dp(), 14.dp(), 15.dp())
            background = shape(color, 12)
            setOnClickListener { action() }
        }

        content.addView(
            button,
            LinearLayout.LayoutParams(-1, -2)
        )
    }

    private fun space(dp: Int) {
        content.addView(spaceView(dp))
    }

    private fun spaceView(dp: Int): View {
        return View(this).apply {
            layoutParams = LinearLayout.LayoutParams(1, dp.dp())
        }
    }

    private fun shape(color: Int, radius: Int): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius.dp().toFloat()
        }
    }

    private fun Int.dp(): Int {
        return (this * resources.displayMetrics.density).toInt()
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private class SignalGraph(context: Context) : View(context) {

        private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(239, 184, 67)
            strokeWidth = 3f
            style = Paint.Style.STROKE
        }

        private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(43, 58, 78)
            strokeWidth = 1f
        }

        private val path = Path()

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)

            val w = width.toFloat()
            val h = height.toFloat()

            for (i in 1..4) {
                val y = h * i / 5f
                canvas.drawLine(0f, y, w, y, gridPaint)
            }

            for (i in 1..5) {
                val x = w * i / 6f
                canvas.drawLine(x, 0f, x, h, gridPaint)
            }

            path.reset()

            val points = floatArrayOf(
                0.00f, 0.52f,
                0.08f, 0.48f,
                0.15f, 0.55f,
                0.22f, 0.45f,
                0.30f, 0.50f,
                0.38f, 0.25f,
                0.44f, 0.72f,
                0.52f, 0.43f,
                0.60f, 0.52f,
                0.68f, 0.48f,
                0.76f, 0.58f,
                0.84f, 0.40f,
                0.92f, 0.53f,
                1.00f, 0.48f
            )

            for (i in points.indices step 2) {
                val x = points[i] * w
                val y = points[i + 1] * h

                if (i == 0) path.moveTo(x, y)
                else path.lineTo(x, y)
            }

            canvas.drawPath(path, linePaint)
        }
    }
}
