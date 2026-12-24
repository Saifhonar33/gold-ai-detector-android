
package com.gold.aidetector

import android.Manifest
import android.app.Activity
import android.bluetooth.*
import android.bluetooth.le.*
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

class MainActivity : Activity() {

    private val bg = Color.rgb(7, 12, 22)
    private val panel = Color.rgb(17, 26, 42)
    private val panel2 = Color.rgb(25, 38, 57)
    private val gold = Color.rgb(239, 184, 67)
    private val green = Color.rgb(55, 210, 135)
    private val red = Color.rgb(220, 75, 75)
    private val muted = Color.rgb(145, 160, 181)
    private val white = Color.WHITE

    private lateinit var root: LinearLayout
    private lateinit var content: LinearLayout
    private lateinit var statusText: TextView
    private lateinit var nav: LinearLayout

    private var page = "Home"
    private var pashto = false
    private var scanning = false
    private var connected = false
    private var gatt: BluetoothGatt? = null

    private val devices = mutableListOf<BluetoothDevice>()
    private val history = mutableListOf<String>()
    private val handler = Handler(Looper.getMainLooper())

    private val manager by lazy {
        getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    }

    private val adapter by lazy { manager.adapter }
    private val scanner by lazy { adapter?.bluetoothLeScanner }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(type: Int, result: ScanResult) {
            val device = result.device
            try {
                runOnUiThread {
                    if (devices.none { it.address == device.address }) {
                        devices.add(device)
                        if (page == "Scan") render()
                    }
                }
            } catch (_: Exception) {}
        }

        override fun onScanFailed(errorCode: Int) {
            runOnUiThread {
                scanning = false
                render()
                toast("Scan failed: $errorCode")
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
                if (status == BluetoothGatt.GATT_SUCCESS &&
                    newState == BluetoothProfile.STATE_CONNECTED
                ) {
                    connected = true
                    gatt = bluetoothGatt
                    statusText.text = "● CONNECTED"
                    statusText.setTextColor(green)
                    toast("Device connected")
                } else {
                    connected = false
                    gatt = null
                    statusText.text = "● NOT CONNECTED"
                    statusText.setTextColor(muted)
                    toast("Device disconnected")
                    bluetoothGatt.close()
                }
                if (page == "Scan" || page == "Home") render()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildApp()
    }

    override fun onDestroy() {
        stopScan()
        try {
            gatt?.disconnect()
            gatt?.close()
        } catch (_: Exception) {}
        super.onDestroy()
    }

    private fun tr(en: String, ps: String): String {
        return if (pashto) ps else en
    }

    private fun buildApp() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18.dp(), 16.dp(), 18.dp(), 13.dp())
            background = shape(panel, 0)
        }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val brand = TextView(this).apply {
            text = "AFGHAN GOLD"
            textSize = 19f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(gold)
        }

        val subtitle = TextView(this).apply {
            text = "  AI DETECTOR"
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(white)
        }

        top.addView(brand)
        top.addView(subtitle)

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
                render()
            }
        }

        top.addView(language)
        header.addView(top)

        statusText = TextView(this).apply {
            text = if (connected) "● CONNECTED" else "● NOT CONNECTED"
            textSize = 10f
            letterSpacing = 1.1f
            setTextColor(if (connected) green else muted)
            setPadding(0, 9.dp(), 0, 0)
        }

        header.addView(statusText)
        root.addView(header)

        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(15.dp(), 16.dp(), 15.dp(), 20.dp())
        }

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(content)
        }

        root.addView(
            scroll,
            LinearLayout.LayoutParams(0, 0, 1f)
        )

        nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(3.dp(), 8.dp(), 3.dp(), 8.dp())
            background = shape(panel, 0)
        }

        root.addView(nav)
        setContentView(root)
        render()
    }

    private val pages = listOf(
        "Home", "Scan", "AI", "Map",
        "Minerals", "History", "Settings"
    )

    private fun render() {
        if (!::content.isInitialized) return

        content.removeAllViews()
        nav.removeAllViews()

        when (page) {
            "Home" -> homePage()
            "Scan" -> scanPage()
            "AI" -> aiPage()
            "Map" -> mapPage()
            "Minerals" -> mineralsPage()
            "History" -> historyPage()
            "Settings" -> settingsPage()
        }

        buildNavigation()
    }

    private fun buildNavigation() {
        val names = listOf(
            tr("Home", "کور"),
            tr("Scan", "سکین"),
            "AI",
            tr("Map", "نقشه"),
            tr("Minerals", "منرالونه"),
            tr("History", "تاریخچه"),
            tr("Settings", "تنظیمات")
        )

        val symbols = listOf("⌂", "◎", "✦", "◇", "◆", "◷", "⚙")

        pages.forEachIndexed { index, key ->
            val item = TextView(this).apply {
                text = "${symbols[index]}\n${names[index]}"
                gravity = Gravity.CENTER
                textSize = 9f
                setTextColor(if (page == key) gold else muted)
                setPadding(1.dp(), 5.dp(), 1.dp(), 5.dp())
                setOnClickListener {
                    page = key
                    render()
                }
            }

            nav.addView(
                item,
                LinearLayout.LayoutParams(0, -2, 1f)
            )
        }
    }

    private fun heading(title: String, subtitle: String = "") {
        addText(content, title, 22f, white, true)
        if (subtitle.isNotEmpty()) {
            addText(content, subtitle, 11f, muted)
        }
        gap(content, 15)
    }

    private fun homePage() {
        heading(
            tr("DETECTOR DASHBOARD", "د کشف ډشبورډ"),
            tr("Advanced mineral detection system",
                "د منرالونو د کشف پرمختللی سیستم")
        )

        val hero = card()
        addText(hero, "SYSTEM STATUS", 11f, muted, true)
        gap(hero, 8)
        addText(
            hero,
            if (connected) "CONNECTED" else "STANDBY",
            27f,
            if (connected) green else gold,
            true
        )
        addText(
            hero,
            if (connected) "Bluetooth device connected"
            else "Waiting for ESP32-S3 detector",
            12f,
            muted
        )
        content.addView(hero)
        gap(content, 12)

        val row1 = LinearLayout(this)
        row1.orientation = LinearLayout.HORIZONTAL
        metric(row1, "SIGNAL", "--", "No live data")
        metric(row1, "DEPTH", "--", "Not calibrated")
        content.addView(row1)
        gap(content, 10)

        val row2 = LinearLayout(this)
        row2.orientation = LinearLayout.HORIZONTAL
        metric(row2, "TARGET", "--", "No target")
        metric(row2, "AI SCORE", "--", "No model")
        content.addView(row2)
        gap(content, 15)

        val graph = card()
        addText(graph, "SIGNAL MONITOR", 13f, gold, true)
        gap(graph, 10)
        graph.addView(
            SignalGraph(this),
            LinearLayout.LayoutParams(-1, 145.dp())
        )
        gap(graph, 8)
        addText(graph, "DEMO WAVEFORM • NOT LIVE SENSOR DATA", 9f, muted)
        content.addView(graph)
        gap(content, 14)

        button(content, "OPEN LIVE SCAN", gold) {
            page = "Scan"
            render()
        }

        gap(content, 8)
        button(content, "OPEN AI ANALYSIS", panel2) {
            page = "AI"
            render()
        }
    }

    private fun metric(
        row: LinearLayout,
        title: String,
        value: String,
        note: String
    ) {
        val box = card()
        addText(box, title, 10f, muted, true)
        gap(box, 7)
        addText(box, value, 23f, gold, true)
        gap(box, 4)
        addText(box, note, 9f, muted)

        val params = LinearLayout.LayoutParams(0, -2, 1f)
        params.marginEnd = 5.dp()
        row.addView(box, params)
    }

    private fun scanPage() {
        heading(
            tr("LIVE DEVICE SCANNER", "د وسیلې ژوندی سکین"),
            "Bluetooth Low Energy • ESP32-S3"
        )

        val status = card()
        addText(status, "HARDWARE CONNECTION", 12f, gold, true)
        gap(status, 8)
        addText(
            status,
            if (connected) "DEVICE CONNECTED"
            else "NO DETECTOR CONNECTED",
            17f,
            if (connected) green else white,
            true
        )
        gap(status, 5)
        addText(
            status,
            "BLE connection is ready for future detector integration.",
            11f,
            muted
        )
        content.addView(status)
        gap(content, 12)

        button(
            content,
            if (scanning) "STOP BLUETOOTH SCAN"
            else "START BLUETOOTH SCAN",
            if (scanning) red else gold
        ) {
            if (scanning) stopScan() else requestBlePermission()
        }

        gap(content, 8)
        button(content, "CLEAR DEVICE LIST", panel2) {
            devices.clear()
            render()
        }

        gap(content, 15)
        addText(content, "AVAILABLE BLE DEVICES", 13f, white, true)
        gap(content, 8)

        if (devices.isEmpty()) {
            val empty = card()
            addText(empty, "NO DEVICES FOUND", 15f, muted, true)
            gap(empty, 5)
            addText(
                empty,
                "Start Bluetooth scan to discover nearby BLE devices.",
                11f,
                muted
            )
            content.addView(empty)
        } else {
            devices.forEach { device ->
                val item = card()
                val name = try {
                    device.name ?: "Unknown BLE device"
                } catch (_: SecurityException) {
                    "BLE device"
                }

                addText(item, name, 14f, white, true)
                gap(item, 5)

                val address = try {
                    device.address
                } catch (_: SecurityException) {
                    "Address unavailable"
                }

                addText(item, address, 10f, muted)
                gap(item, 8)

                button(item, "CONNECT", panel2) {
                    connectDevice(device)
                }

                content.addView(item)
                gap(content, 8)
            }
        }
    }

    private fun requestBlePermission() {
        if (Build.VERSION.SDK_INT >= 31) {
            val required = arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT
            )

            val missing = required.filter {
                checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
            }

            if (missing.isNotEmpty()) {
                requestPermissions(missing.toTypedArray(), 1001)
            } else {
                startScan()
            }
        } else {
            val permission = Manifest.permission.ACCESS_FINE_LOCATION

            if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(permission), 1001)
            } else {
                startScan()
            }
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)

        if (requestCode == 1001) {
            if (grantResults.isNotEmpty() &&
                grantResults.all { it == PackageManager.PERMISSION_GRANTED }
            ) {
                startScan()
            } else {
                toast("Bluetooth permission denied")
            }
        }
    }

    private fun startScan() {
        try {
            if (adapter == null) {
                toast("Bluetooth not supported")
                return
            }

            if (adapter?.isEnabled != true) {
                toast("Please turn on Bluetooth")
                return
            }

            if (scanner == null) {
                toast("BLE scanner unavailable")
                return
            }

            devices.clear()
            scanner?.startScan(scanCallback)
            scanning = true
            render()

            handler.removeCallbacksAndMessages(null)
            handler.postDelayed({
                stopScan()
            }, 15000)

        } catch (_: SecurityException) {
            toast("Bluetooth permission required")
        } catch (_: Exception) {
            toast("Unable to start scan")
        }
    }

    private fun stopScan() {
        try {
            scanner?.stopScan(scanCallback)
        } catch (_: Exception) {}

        handler.removeCallbacksAndMessages(null)
        scanning = false

        if (::content.isInitialized && page == "Scan") render()
    }

    private fun connectDevice(device: BluetoothDevice) {
        try {
            stopScan()
            gatt?.close()
            gatt = device.connectGatt(
                this,
                false,
                gattCallback,
                BluetoothDevice.TRANSPORT_LE
            )
            toast("Connecting to device...")
        } catch (_: SecurityException) {
            toast("Bluetooth permission required")
        } catch (_: Exception) {
            toast("Connection failed")
        }
    }

    private fun aiPage() {
        heading(
            tr("AI MINERAL ANALYSIS", "د منرالونو هوښیار تحلیل"),
            "Signal intelligence and classification"
        )

        val status = card()
        addText(status, "AI ENGINE STATUS", 12f, gold, true)
        gap(status, 10)
        addText(status, "MODEL NOT INSTALLED", 19f, white, true)
        gap(status, 7)
        addText(
            status,
            "Real AI analysis requires sensor measurements and a trained model.",
            12f,
            muted
        )
        content.addView(status)
        gap(content, 12)

        val modules = card()
        addText(modules, "ANALYSIS MODULES", 13f, gold, true)
        gap(modules, 12)

        listOf(
            "Signal classification",
            "Metal response analysis",
            "Mineral identification",
            "Depth estimation",
            "Noise reduction",
            "Confidence evaluation"
        ).forEach {
            addText(modules, "◇  $it", 13f, white)
            gap(modules, 10)
        }

        content.addView(modules)
        gap(content, 12)

        button(content, "RUN DEMO STATUS CHECK", panel2) {
            toast("No sensor data available for analysis")
        }

        gap(content, 10)
        val note = card()
        addText(
            note,
            "DEMO MODE: This app does not currently identify real gold.",
            11f,
            gold
        )
        content.addView(note)
    }

    private fun mapPage() {
        heading(
            tr("3D GROUND MAP", "د ځمکې درې بعدي نقشه"),
            "Ground visualization interface"
        )

        val map = card()
        addText(map, "GROUND SCAN VIEW", 13f, gold, true)
        gap(map, 10)

        map.addView(
            GroundView(this),
            LinearLayout.LayoutParams(-1, 220.dp())
        )

        gap(map, 10)
        addText(map, "ILLUSTRATIVE DEMO MAP", 10f, muted)
        content.addView(map)
        gap(content, 12)

        val info = card()
        addText(info, "MAP INFORMATION", 13f, gold, true)
        gap(info, 8)
        addText(
            info,
            "A real underground map requires calibrated sensor readings and position data.",
            12f,
            muted
        )
        content.addView(info)
    }

    private fun mineralsPage() {
        heading(
            tr("MINERAL LIBRARY", "د منرالونو کتابتون"),
            "Mineral reference database"
        )

        val minerals = listOf(
            Triple("GOLD", "Au", "Precious metal"),
            Triple("SILVER", "Ag", "Precious metal"),
            Triple("COPPER", "Cu", "Conductive metal"),
            Triple("IRON", "Fe", "Magnetic metal"),
            Triple("ALUMINUM", "Al", "Lightweight metal"),
            Triple("QUARTZ", "SiO2", "Common mineral"),
            Triple("PYRITE", "FeS2", "Iron sulfide")
        )

        minerals.forEach { mineral ->
            val item = card()
            addText(item, mineral.first, 16f, gold, true)
            gap(item, 5)
            addText(item, "Chemical formula: ${mineral.second}", 12f, white)
            gap(item, 3)
            addText(item, mineral.third, 11f, muted)
            content.addView(item)
            gap(content, 8)
        }

        val note = card()
        addText(
            note,
            "Reference information only. Sensor confirmation is required for identification.",
            11f,
            muted
        )
        content.addView(note)
    }

    private fun historyPage() {
        heading(
            tr("SCAN HISTORY", "د سکین تاریخچه"),
            "Measurement records"
        )

        if (history.isEmpty()) {
            val empty = card()
            addText(empty, "NO RECORDS YET", 16f, gold, true)
            gap(empty, 8)
            addText(
                empty,
                "Future detector measurements will be saved here.",
                12f,
                muted
            )
            content.addView(empty)
        } else {
            history.forEach {
                val item = card()
                addText(item, it, 13f, white)
                content.addView(item)
                gap(content, 8)
            }
        }

        gap(content, 12)
        button(content, "CLEAR HISTORY", panel2) {
            history.clear()
            render()
        }
    }

    private fun settingsPage() {
        heading(
            tr("SYSTEM SETTINGS", "د سیستم تنظیمات"),
            "Application and hardware configuration"
        )

        val bluetooth = card()
        addText(bluetooth, "BLUETOOTH CONNECTION", 13f, gold, true)
        gap(bluetooth, 8)
        addText(
            bluetooth,
            if (connected) "CONNECTED" else "DISCONNECTED",
            14f,
            if (connected) green else muted
        )
        gap(bluetooth, 8)

        button(bluetooth, "DISCONNECT DEVICE", panel2) {
            try {
                gatt?.disconnect()
                gatt?.close()
                gatt = null
                connected = false
                render()
                toast("Disconnected")
            } catch (_: Exception) {
                toast("Disconnect failed")
            }
        }

        content.addView(bluetooth)
        gap(content, 12)

        val config = card()
        addText(config, "HARDWARE CONFIGURATION", 13f, gold, true)
        gap(config, 10)
        addText(config, "Controller: ESP32-S3", 12f, white)
        addText(config, "Detector mode: PI (planned)", 12f, white)
        addText(config, "Communication: Bluetooth LE", 12f, white)
        addText(config, "Sensor: External coil (planned)", 12f, white)
        content.addView(config)
        gap(content, 12)

        val about = card()
        addText(about, "APPLICATION INFORMATION", 13f, gold, true)
        gap(about, 8)
        addText(about, "AFGHAN GOLD AI DETECTOR", 14f, white, true)
        addText(about, "Version 1.0.0", 11f, muted)
        addText(about, "Android Native Kotlin", 11f, muted)
        content.addView(about)
    }

    private fun card(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(14.dp(), 14.dp(), 14.dp(), 14.dp())
            background = shape(panel, 15)
        }
    }

    private fun addText(
        parent: LinearLayout,
        value: String,
        size: Float,
        color: Int,
        bold: Boolean = false
    ) {
        val view = TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }
        parent.addView(view)
    }

    private fun gap(parent: LinearLayout, height: Int) {
        parent.addView(
            View(this),
            LinearLayout.LayoutParams(1, height.dp())
        )
    }

    private fun button(
        parent: LinearLayout,
        label: String,
        color: Int,
        action: () -> Unit
    ) {
        val view = TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(if (color == gold) bg else white)
            setPadding(12.dp(), 15.dp(), 12.dp(), 15.dp())
            background = shape(color, 11)
            setOnClickListener { action() }
        }

        parent.addView(
            view,
            LinearLayout.LayoutParams(-1, -2)
        )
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
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(239, 184, 67)
            strokeWidth = 3f
            style = Paint.Style.STROKE
        }

        private val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(43, 58, 78)
            strokeWidth = 1f
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)

            val w = width.toFloat()
            val h = height.toFloat()

            for (i in 1..4) {
                canvas.drawLine(0f, h * i / 5f, w, h * i / 5f, grid)
            }

            for (i in 1..5) {
                canvas.drawLine(w * i / 6f, 0f, w * i / 6f, h, grid)
            }

            val points = floatArrayOf(
                0.00f, 0.52f, 0.08f, 0.48f,
                0.15f, 0.55f, 0.22f, 0.45f,
                0.30f, 0.50f, 0.38f, 0.25f,
                0.44f, 0.72f, 0.52f, 0.43f,
                0.60f, 0.52f, 0.68f, 0.48f,
                0.76f, 0.58f, 0.84f, 0.40f,
                0.92f, 0.53f, 1.00f, 0.48f
            )

            val path = Path()
            for (i in points.indices step 2) {
                val x = points[i] * w
                val y = points[i + 1] * h
                if (i == 0) path.moveTo(x, y)
                else path.lineTo(x, y)
            }

            canvas.drawPath(path, paint)
        }
    }

    private class GroundView(context: Context) : View(context) {
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(75, 110, 135)
            strokeWidth = 1.5f
            style = Paint.Style.STROKE
        }

        private val target = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(239, 184, 67)
            style = Paint.Style.FILL
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)

            val w = width.toFloat()
            val h = height.toFloat()

            for (i in 1..8) {
                val y = h * i / 9f
                canvas.drawLine(0f, y, w, y, line)
            }

            for (i in 1..10) {
                val x = w * i / 11f
                canvas.drawLine(x, 0f, x, h, line)
            }

            canvas.drawCircle(w * 0.55f, h * 0.58f, 10f, target)
            canvas.drawCircle(w * 0.55f, h * 0.58f, 25f, line)
            canvas.drawCircle(w * 0.55f, h * 0.58f, 43f, line)
        }
    }
}
