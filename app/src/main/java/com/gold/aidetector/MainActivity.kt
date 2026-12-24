
package com.gold.aidetector

import android.Manifest
import android.app.Activity
import android.os.Bundle
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.*
import android.content.Context
import android.content.pm.PackageManager
import android.bluetooth.*
import android.bluetooth.le.*
import java.util.UUID

class MainActivity : Activity() {

    // COLORS
    private val bg = Color.rgb(8, 13, 24)
    private val panel = Color.rgb(18, 27, 43)
    private val gold = Color.rgb(238, 185, 65)
    private val green = Color.rgb(48, 210, 135)
    private val white = Color.WHITE
    private val muted = Color.rgb(155, 169, 190)
    private val red = Color.rgb(235, 75, 75)

    // BLUETOOTH UUID - ESP32 firmware must use the same UUIDs
    private val SERVICE_UUID =
        UUID.fromString("12345678-1234-1234-1234-1234567890AB")

    private val CHARACTERISTIC_UUID =
        UUID.fromString("12345678-1234-1234-1234-1234567890AC")

    private val CCCD_UUID =
        UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    private val bluetoothManager by lazy {
        getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    }

    private val bluetoothAdapter by lazy {
        bluetoothManager.adapter
    }

    private var bleScanner: BluetoothLeScanner? = null
    private var connectedGatt: BluetoothGatt? = null
    private var dataCharacteristic: BluetoothGattCharacteristic? = null

    private val foundDevices = mutableListOf<BluetoothDevice>()

    private var isScanning = false
    private var isConnected = false
    private var isConnecting = false

    private var deviceStatus = "NOT CONNECTED"
    private var sensorData = "WAITING FOR SENSOR DATA"
    private var currentSignal = "--"

    private val scanHandler = Handler(Looper.getMainLooper())

    private lateinit var root: LinearLayout
    private lateinit var content: LinearLayout

    private var pashto = false
    private var currentPage = "Home"

    private val BLE_PERMISSION_CODE = 1001

    // LANGUAGE
    private fun tr(en: String, ps: String): String {
        return if (pashto) ps else en
    }

    // ACTIVITY
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showApp()
    }

    override fun onDestroy() {
        stopBleScan()
        try {
            connectedGatt?.close()
        } catch (_: Exception) {
        }
        connectedGatt = null
        super.onDestroy()
    }

    // DESIGN HELPERS
    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    private fun background(
        color: Int,
        radius: Int = 16
    ): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }
    }

    private fun text(
        value: String,
        size: Float = 15f,
        color: Int = white,
        bold: Boolean = false
    ): TextView {
        return TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            gravity = Gravity.CENTER_VERTICAL
            if (bold) setTypeface(null, Typeface.BOLD)
        }
    }

    private fun space(height: Int) {
        content.addView(
            View(this),
            LinearLayout.LayoutParams(1, dp(height))
        )
    }

    private fun spaceIn(box: LinearLayout, height: Int) {
        box.addView(
            View(this),
            LinearLayout.LayoutParams(1, dp(height))
        )
    }

    private fun card(title: String, description: String) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = this@MainActivity.background(panel)
        }

        box.addView(text(title, 16f, gold, true))
        spaceIn(box, 7)
        box.addView(text(description, 13f, muted))

        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )

        params.bottomMargin = dp(12)
        content.addView(box, params)
    }

    private fun addTitle(title: String, subtitle: String) {
        content.addView(text(title, 23f, gold, true))
        content.addView(text(subtitle, 12f, muted))
        space(16)
    }

    private fun addButton(
        label: String,
        action: () -> Unit
    ) {
        val button = Button(this).apply {
            text = label
            setOnClickListener { action() }
        }

        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(50)
        )
        params.bottomMargin = dp(10)
        content.addView(button, params)
    }

    // MAIN INTERFACE
    private fun showApp() {

        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(14))
        }

        header.addView(text("GOLD AI DETECTOR", 21f, gold, true))

        header.addView(
            text(
                tr(
                    "ADVANCED MINERAL INTELLIGENCE",
                    "د منرالونو پرمختللی هوښیار سیستم"
                ),
                10f,
                muted,
                true
            )
        )

        val languageButton = Button(this).apply {
            text = if (pashto) "English" else "پښتو"
            setTextColor(gold)
            setBackgroundColor(Color.TRANSPARENT)
            setOnClickListener {
                pashto = !pashto
                showApp()
            }
        }

        header.addView(languageButton)
        root.addView(header)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
        }

        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(24))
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

        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(4), dp(8), dp(4), dp(8))
            setBackgroundColor(Color.rgb(13, 21, 35))
        }

        val pages = listOf(
            "Home" to "کور",
            "Scan" to "سکن",
            "Minerals" to "منرالونه",
            "AI" to "مصنوعي ځیرکتیا",
            "History" to "تاریخچه",
            "Settings" to "تنظیمات"
        )

        for ((en, ps) in pages) {

            val button = TextView(this).apply {
                text = if (pashto) ps else en
                textSize = 10f
                gravity = Gravity.CENTER
                setTextColor(
                    if (currentPage == en) gold else muted
                )
                setPadding(dp(2), dp(12), dp(2), dp(12))

                setOnClickListener {
                    currentPage = en
                    showApp()
                }
            }

            nav.addView(
                button,
                LinearLayout.LayoutParams(0, dp(52), 1f)
            )
        }

        root.addView(nav)
        setContentView(root)
        renderPage()
    }

    // PAGE ROUTER
    private fun renderPage() {
        content.removeAllViews()

        when (currentPage) {
            "Home" -> homePage()
            "Scan" -> scanPage()
            "Minerals" -> mineralsPage()
            "AI" -> aiPage()
            "History" -> historyPage()
            "Settings" -> settingsPage()
        }
    }

    // HOME
    private fun homePage() {

        addTitle(
            tr("COMMAND CENTER", "اصلي کنټرول"),
            tr("Detector system overview", "د کشف‌کوونکي عمومي وضعیت")
        )

        card(
            tr("SYSTEM STATUS", "د سیستم وضعیت"),
            if (isConnected)
                "ESP32-S3 CONNECTED"
            else
                tr(
                    "APP READY • HARDWARE NOT CONNECTED",
                    "اپلیکیشن چمتو دی • هارډویر نه دی نښلول شوی"
                )
        )

        card(
            tr("DETECTOR PLATFORM", "د کشف‌کوونکي سیستم"),
            "ESP32-S3 | PI TECHNOLOGY | SEARCH COIL"
        )

        card(
            tr("AI INTELLIGENCE", "مصنوعي ځیرکتیا"),
            tr(
                "Analysis interface prepared. Real sensor data required.",
                "د تحلیل برخه چمتو ده؛ واقعي سنسر معلوماتو ته اړتیا لري."
            )
        )

        card(
            tr("QUICK ACCESS", "چټک لاسرسی"),
            tr(
                "Use Scan to connect the detector.",
                "د کشف‌کوونکي د اتصال لپاره Scan وکاروئ."
            )
        )
    }

    // PERMISSIONS
    private fun hasBlePermissions(): Boolean {

        return if (Build.VERSION.SDK_INT >= 31) {

            checkSelfPermission(
                Manifest.permission.BLUETOOTH_SCAN
            ) == PackageManager.PERMISSION_GRANTED &&
            checkSelfPermission(
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED

        } else if (Build.VERSION.SDK_INT >= 23) {

            checkSelfPermission(
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED

        } else {
            true
        }
    }

    private fun requestBlePermissions() {

        if (Build.VERSION.SDK_INT >= 31) {

            requestPermissions(
                arrayOf(
                    Manifest.permission.BLUETOOTH_SCAN,
                    Manifest.permission.BLUETOOTH_CONNECT
                ),
                BLE_PERMISSION_CODE
            )

        } else if (Build.VERSION.SDK_INT >= 23) {

            requestPermissions(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION
                ),
                BLE_PERMISSION_CODE
            )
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

        if (requestCode == BLE_PERMISSION_CODE) {

            if (grantResults.isNotEmpty() &&
                grantResults.all {
                    it == PackageManager.PERMISSION_GRANTED
                }
            ) {
                startBleScan()
            } else {
                Toast.makeText(
                    this,
                    "Bluetooth permission denied",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    // BLE SCANNING
    private val scanCallback = object : ScanCallback() {

        override fun onScanResult(
            callbackType: Int,
            result: ScanResult
        ) {

            val device = result.device

            if (foundDevices.none {
                    it.address == device.address
                }
            ) {

                foundDevices.add(device)

                runOnUiThread {
                    if (currentPage == "Scan") {
                        renderPage()
                    }
                }
            }
        }

        override fun onScanFailed(errorCode: Int) {

            isScanning = false

            runOnUiThread {
                Toast.makeText(
                    this@MainActivity,
                    "BLE scan failed: $errorCode",
                    Toast.LENGTH_LONG
                ).show()

                renderPage()
            }
        }
    }

    private fun startBleScan() {

        if (!hasBlePermissions()) {
            requestBlePermissions()
            return
        }

        try {

            if (bluetoothAdapter == null) {
                Toast.makeText(
                    this,
                    "Bluetooth not supported",
                    Toast.LENGTH_LONG
                ).show()
                return
            }

            if (!bluetoothAdapter.isEnabled) {
                Toast.makeText(
                    this,
                    "Please turn on Bluetooth",
                    Toast.LENGTH_LONG
                ).show()
                return
            }

            stopBleScan()

            bleScanner = bluetoothAdapter.bluetoothLeScanner

            if (bleScanner == null) {
                Toast.makeText(
                    this,
                    "BLE scanner unavailable",
                    Toast.LENGTH_LONG
                ).show()
                return
            }

            foundDevices.clear()
            isScanning = true
            renderPage()

            bleScanner?.startScan(scanCallback)

            Toast.makeText(
                this,
                "Searching for BLE devices...",
                Toast.LENGTH_SHORT
            ).show()

            scanHandler.postDelayed({
                stopBleScan()
                if (currentPage == "Scan") renderPage()
            }, 12000)

        } catch (e: SecurityException) {

            isScanning = false

            Toast.makeText(
                this,
                "Bluetooth permission required",
                Toast.LENGTH_LONG
            ).show()

        } catch (e: Exception) {

            isScanning = false

            Toast.makeText(
                this,
                "BLE error: ${e.message}",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun stopBleScan() {

        scanHandler.removeCallbacksAndMessages(null)

        if (!isScanning) return

        try {
            bleScanner?.stopScan(scanCallback)
        } catch (_: Exception) {
        }

        isScanning = false
    }

    // GATT CONNECTION
    private val gattCallback = object : BluetoothGattCallback() {

        override fun onConnectionStateChange(
            gatt: BluetoothGatt,
            status: Int,
            newState: Int
        ) {

            if (status == BluetoothGatt.GATT_SUCCESS &&
                newState == BluetoothProfile.STATE_CONNECTED
            ) {

                connectedGatt = gatt
                isConnected = true
                isConnecting = false
                deviceStatus = "CONNECTED - DISCOVERING SERVICES"

                runOnUiThread {
                    Toast.makeText(
                        this@MainActivity,
                        "ESP32 connected",
                        Toast.LENGTH_SHORT
                    ).show()

                    if (currentPage == "Scan") renderPage()
                }

                try {
                    gatt.discoverServices()
                } catch (_: SecurityException) {
                }

            } else {

                isConnected = false
                isConnecting = false
                deviceStatus = "DISCONNECTED"
                dataCharacteristic = null

                try {
                    gatt.close()
                } catch (_: Exception) {
                }

                if (connectedGatt == gatt) {
                    connectedGatt = null
                }

                runOnUiThread {
                    Toast.makeText(
                        this@MainActivity,
                        "BLE disconnected",
                        Toast.LENGTH_SHORT
                    ).show()

                    if (currentPage == "Scan") renderPage()
                }
            }
        }

        override fun onServicesDiscovered(
            gatt: BluetoothGatt,
            status: Int
        ) {

            if (status != BluetoothGatt.GATT_SUCCESS) {
                deviceStatus = "SERVICE DISCOVERY FAILED"
                return
            }

            val service = gatt.getService(SERVICE_UUID)

            if (service == null) {
                deviceStatus = "DETECTOR SERVICE NOT FOUND"
                runOnUiThread { renderPage() }
                return
            }

            val characteristic =
                service.getCharacteristic(CHARACTERISTIC_UUID)

            if (characteristic == null) {
                deviceStatus = "DATA CHARACTERISTIC NOT FOUND"
                runOnUiThread { renderPage() }
                return
            }

            dataCharacteristic = characteristic

            try {

                val notificationEnabled =
                    gatt.setCharacteristicNotification(
                        characteristic,
                        true
                    )

                val descriptor =
                    characteristic.getDescriptor(CCCD_UUID)

                if (notificationEnabled && descriptor != null) {

                    descriptor.value =
                        BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE

                    gatt.writeDescriptor(descriptor)

                    deviceStatus = "CONNECTED - DATA READY"

                } else {
                    deviceStatus = "CONNECTED - NOTIFICATION UNAVAILABLE"
                }

            } catch (_: Exception) {
                deviceStatus = "CONNECTED - CONFIGURATION ERROR"
            }

            runOnUiThread {
                if (currentPage == "Scan") renderPage()
            }
        }

        @Deprecated("Deprecated in Android API")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {

            if (characteristic.uuid == CHARACTERISTIC_UUID) {

                val value = characteristic.value
                val received = String(value, Charsets.UTF_8)

                runOnUiThread {
                    sensorData = received
                    currentSignal = received

                    if (currentPage == "Scan" ||
                        currentPage == "AI"
                    ) {
                        renderPage()
                    }
                }
            }
        }
    }

    private fun connectToDevice(device: BluetoothDevice) {

        if (!hasBlePermissions()) {
            requestBlePermissions()
            return
        }

        try {

            stopBleScan()

            connectedGatt?.disconnect()
            connectedGatt?.close()
            connectedGatt = null

            isConnected = false
            isConnecting = true
            deviceStatus = "CONNECTING"

            renderPage()

            connectedGatt = device.connectGatt(
                this,
                false,
                gattCallback,
                BluetoothDevice.TRANSPORT_LE
            )

            if (connectedGatt == null) {
                isConnecting = false
                deviceStatus = "CONNECTION FAILED"
                renderPage()
            }

        } catch (e: SecurityException) {

            isConnecting = false
            deviceStatus = "PERMISSION ERROR"

            Toast.makeText(
                this,
                "Bluetooth permission required",
                Toast.LENGTH_LONG
            ).show()

        } catch (e: Exception) {

            isConnecting = false
            deviceStatus = "CONNECTION ERROR"
            renderPage()
        }
    }

    private fun disconnectDevice() {

        try {
            connectedGatt?.disconnect()
        } catch (_: Exception) {
        }

        isConnected = false
        isConnecting = false
        deviceStatus = "DISCONNECTED"
        sensorData = "WAITING FOR SENSOR DATA"
        currentSignal = "--"

        renderPage()
    }

    // SCAN PAGE
    private fun scanPage() {

        addTitle(
            tr("LIVE SCAN", "ژوندی سکن"),
            tr(
                "ESP32-S3 Bluetooth connection",
                "د ESP32-S3 بلوتوث اتصال"
            )
        )

        val status = when {
            isConnected -> "CONNECTED"
            isConnecting -> "CONNECTING..."
            else -> "NOT CONNECTED"
        }

        card(
            tr("DETECTOR CONNECTION", "د کشف‌کوونکي اتصال"),
            "$status\n$deviceStatus"
        )

        addButton(
            tr("START BLE SCAN", "د بلوتوث لټون پیل کړه")
        ) {
            startBleScan()
        }

        addButton(
            tr("STOP SCAN", "لټون بند کړه")
        ) {
            stopBleScan()
            renderPage()
        }

        if (isConnected || isConnecting) {

            addButton(
                tr("DISCONNECT DEVICE", "وسیله جلا کړه")
            ) {
                disconnectDevice()
            }
        }

        space(10)

        card(
            tr("FOUND DEVICES", "پیدا شوي وسایل"),
            if (foundDevices.isEmpty()) {
                tr(
                    "No devices found yet.",
                    "تر اوسه کومه وسیله نه ده پیدا شوې."
                )
            } else {
                tr("Devices found: ", "پیدا شوي وسایل: ") +
                    foundDevices.size
            }
        )

        for (device in foundDevices) {

            val name = try {
                device.name ?: "Unknown BLE Device"
            } catch (_: Exception) {
                "BLE Device"
            }

            val deviceCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(12))
                background = background(panel)
            }

            deviceCard.addView(text(name, 15f, gold, true))
            deviceCard.addView(text(device.address, 11f, muted))

            val button = Button(this).apply {
                text = tr("CONNECT", "وصل کړه")
                setOnClickListener {
                    connectToDevice(device)
                }
            }

            deviceCard.addView(button)

            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            params.bottomMargin = dp(10)

            content.addView(deviceCard, params)
        }

        card(
            tr("LIVE SENSOR DATA", "ژوندي سنسر معلومات"),
            sensorData
        )

        card(
            tr("IMPORTANT", "مهم"),
            tr(
                "BLE connection is prepared. ESP32 firmware must use the same UUIDs and data format.",
                "د BLE اتصال چمتو شوی؛ د ESP32 پروګرام باید همدا UUID او د معلوماتو بڼه وکاروي."
            )
        )
    }

    // AI PAGE
    private fun aiPage() {

        addTitle(
            tr("AI ANALYSIS CENTER", "د AI تحلیل مرکز"),
            tr(
                "Mineral and target analysis",
                "د منرالونو او هدفونو تحلیل"
            )
        )

        card(
            tr("AI ENGINE STATUS", "د AI انجن وضعیت"),
            tr(
                "INTERFACE READY • MODEL NOT CONNECTED",
                "انټرفېس چمتو دی • AI ماډل نه دی نښلول شوی"
            )
        )

        card(
            tr("SENSOR INPUT", "د سنسر معلومات"),
            if (isConnected) sensorData
            else tr(
                "Waiting for hardware connection",
                "د هارډویر اتصال ته انتظار"
            )
        )

        card(
            tr("SIGNAL PATTERN ANALYSIS", "د سیګنال تحلیل"),
            tr(
                "Signal analysis will require calibrated sensor measurements.",
                "د سیګنال تحلیل لپاره کالیبره شوي سنسر معلومات اړین دي."
            )
        )

        card(
            tr("PRECIOUS METAL CLASSIFICATION", "د قیمتي فلزاتو پېژندنه"),
            tr(
                "Gold and other metals require a validated analysis model.",
                "د سرو زرو او نورو فلزاتو لپاره ازمویل شوی تحلیل ماډل اړین دی."
            )
        )

        card(
            tr("GROUND MINERAL ANALYSIS", "د ځمکې منرالونو تحلیل"),
            tr(
                "Soil response analysis is planned.",
                "د خاورې د غبرګون تحلیل پلان شوی دی."
            )
        )

        card(
            tr("DEPTH & SIZE ESTIMATION", "د ژوروالي او اندازې اټکل"),
            tr(
                "Requires coil calibration and real measurements.",
                "د کویل کالیبراسیون او واقعي اندازه‌ګیرۍ ته اړتیا لري."
            )
        )

        card(
            tr("ANALYSIS RESULT", "د تحلیل پایله"),
            tr(
                "NO VERIFIED DETECTION. Waiting for real sensor data.",
                "تایید شوی کشف نشته؛ واقعي سنسر معلوماتو ته انتظار."
            )
        )
    }

    // MINERALS PAGE
    private fun mineralsPage() {

        addTitle(
            tr("MINERAL LIBRARY", "د منرالونو کتابتون"),
            tr(
                "Target categories",
                "د هدفونو ډولونه"
            )
        )

        val minerals = listOf(
            "Gold" to "سره زر",
            "Silver" to "سپین زر",
            "Copper" to "مس",
            "Iron" to "اوسپنه",
            "Aluminium" to "المونیم",
            "Quartz" to "کوارتز",
            "Magnetite" to "مګنیټایټ",
            "Pyrite" to "پایرایټ",
            "Calcite" to "کلسایټ",
            "Other Minerals" to "نور منرالونه"
        )

        for ((en, ps) in minerals) {

            card(
                if (pashto) ps else en,
                tr(
                    "Classification requires validated test data.",
                    "د پېژندنې لپاره ازمویل شوو معلوماتو ته اړتیا ده."
                )
            )
        }
    }

    // HISTORY PAGE
    private fun historyPage() {

        addTitle(
            tr("SCAN HISTORY", "د سکن تاریخچه"),
            tr(
                "Previous analysis records",
                "د پخوانیو تحلیلونو ریکارډونه"
            )
        )

        card(
            tr("NO SCAN RECORDS", "د سکن ریکارډ نشته"),
            tr(
                "History storage will be implemented with real scan records.",
                "د واقعي سکنونو له ثبت سره به تاریخچه فعاله شي."
            )
        )
    }

    // SETTINGS PAGE
    private fun settingsPage() {

        addTitle(
            tr("SYSTEM SETTINGS", "د سیستم تنظیمات"),
            tr(
                "Application configuration",
                "د اپلیکیشن تنظیمات"
            )
        )

        card(
            tr("LANGUAGE", "ژبه"),
            if (pashto) "پښتو" else "English"
        )

        addButton(
            tr("CHANGE LANGUAGE", "ژبه بدله کړه")
        ) {
            pashto = !pashto
            showApp()
        }

        card(
            tr("HARDWARE PLATFORM", "د هارډویر سیستم"),
            "ESP32-S3 DevKitC\nPI Detector\nSearch Coil"
        )

        card(
            tr("BLUETOOTH MODE", "د بلوتوث ډول"),
            "Bluetooth Low Energy (BLE)"
        )

        card(
            tr("APPLICATION VERSION", "د اپلیکیشن نسخه"),
            "GOLD AI DETECTOR 2.0"
        )

        card(
            tr("ABOUT", "په اړه"),
            tr(
                "Developed for a future real mineral detector.",
                "د راتلونکي واقعي منرال کشف‌کوونکي لپاره جوړ شوی."
            )
        )
    }
}
