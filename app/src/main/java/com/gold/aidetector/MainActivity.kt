
package com.gold.aidetector

import android.Manifest
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*

class MainActivity : Activity() {

    private val bg = Color.rgb(8, 13, 24)
    private val panel = Color.rgb(18, 27, 43)
    private val gold = Color.rgb(238, 185, 65)
    private val green = Color.rgb(48, 210, 135)
    private val white = Color.WHITE
    private val muted = Color.rgb(155, 169, 190)

    private lateinit var root: LinearLayout
    private lateinit var content: LinearLayout

    private var currentPage = "Home"
    private var pashto = false
    private var sensitivity = 50
    private var isScanning = false

    private val foundDevices = mutableListOf<BluetoothDevice>()

    private val bluetoothManager by lazy {
        getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    }

    private val bluetoothAdapter: BluetoothAdapter?
        get() = bluetoothManager.adapter

    private var bleScanner: BluetoothLeScanner? = null

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device

            if (foundDevices.none { it.address == device.address }) {
                foundDevices.add(device)

                runOnUiThread {
                    if (currentPage == "Scan") renderPage()
                }
            }
        }

        override fun onScanFailed(errorCode: Int) {
            isScanning = false
            runOnUiThread {
                toast("BLE scan failed: $errorCode")
            }
        }
    }

    private fun tr(en: String, ps: String): String {
        return if (pashto) ps else en
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showApp()
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun makeBackground(color: Int, radius: Int = 16): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }
    }

    private fun makeText(
        value: String,
        size: Float = 14f,
        color: Int = white,
        bold: Boolean = false
    ): TextView {
        return TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER_VERTICAL
        }
    }

    private fun space(height: Int) {
        content.addView(
            View(this),
            LinearLayout.LayoutParams(1, dp(height))
        )
    }

    private fun gap(parent: LinearLayout, height: Int = 8) {
        parent.addView(
            View(this),
            LinearLayout.LayoutParams(1, dp(height))
        )
    }

    private fun addTitle(title: String, subtitle: String) {
        content.addView(makeText(title, 23f, gold, true))
        content.addView(makeText(subtitle, 12f, muted))
        space(14)
    }

    private fun card(title: String, description: String) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(14), dp(15), dp(14))
            background = makeBackground(panel)
        }

        box.addView(makeText(title, 15f, gold, true))
        gap(box, 7)
        box.addView(makeText(description, 13f, muted))

        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        params.bottomMargin = dp(11)
        content.addView(box, params)
    }

    private fun addButton(
        parent: LinearLayout,
        label: String,
        action: () -> Unit
    ) {
        val button = Button(this).apply {
            text = label
            setTextColor(Color.BLACK)
            setBackgroundColor(gold)
            textSize = 12f
            setOnClickListener { action() }
        }

        parent.addView(
            button,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(48)
            )
        )
    }

    private fun showApp() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(15), dp(18), dp(10))
        }

        header.addView(makeText("افغان  •  GOLD AI DETECTOR", 20f, gold, true))
        header.addView(
            makeText(
                tr("ADVANCED MINERAL INTELLIGENCE",
                    "د منرالونو پرمختللی هوښیار سیستم"),
                10f, muted, true
            )
        )

        val languageButton = Button(this).apply {
            text = if (pashto) "English" else "پښتو"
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
            setPadding(dp(15), dp(10), dp(15), dp(22))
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
            setBackgroundColor(Color.rgb(13, 21, 35))
        }

        val pages = listOf(
            "Home" to "کور",
            "Scan" to "سکن",
            "AI" to "AI",
            "Minerals" to "منرالونه",
            "History" to "تاریخچه",
            "Settings" to "تنظیمات"
        )

        for ((en, ps) in pages) {
            val item = TextView(this).apply {
                text = if (pashto) ps else en
                textSize = 10f
                gravity = Gravity.CENTER
                setTextColor(if (currentPage == en) gold else muted)
                setPadding(dp(2), dp(14), dp(2), dp(14))
                setOnClickListener {
                    currentPage = en
                    showApp()
                }
            }

            nav.addView(
                item,
                LinearLayout.LayoutParams(0, dp(52), 1f)
            )
        }

        root.addView(nav)
        setContentView(root)
        renderPage()
    }

    private fun renderPage() {
        content.removeAllViews()

        when (currentPage) {
            "Home" -> homePage()
            "Scan" -> scanPage()
            "AI" -> aiPage()
            "Minerals" -> mineralsPage()
            "History" -> historyPage()
            "Settings" -> settingsPage()
        }
    }

    // HOME: FULL DASHBOARD

    private fun homePage() {
        addTitle(
            tr("COMMAND CENTER", "اصلي کنټرول"),
            tr("Complete detector system dashboard",
                "د کشف‌کوونکي بشپړ کنټرول")
        )

        card(
            tr("01 • SYSTEM STATUS", "۰۱ • د سیستم وضعیت"),
            tr(
                "APP READY  |  ESP32-S3: NOT CONNECTED  |  SENSOR: PENDING",
                "اپ چمتو دی | ESP32-S3 نه دی نښلول شوی | سنسر انتظار"
            )
        )

        card(
            tr("02 • LIVE SYSTEM MONITOR", "۰۲ • ژوندی سیستم څار"),
            tr(
                "Signal: Waiting for hardware data\nNoise: --\nStability: --\nLive waveform: Demonstration only",
                "سیګنال: د هارډویر معلوماتو ته انتظار\nشور: --\nثبات: --\nسیګنال ګراف: یوازې نمونه"
            )
        )

        content.addView(
            SignalGraph(this),
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(125)
            )
        )
        space(12)

        card(
            tr("03 • TARGET INTELLIGENCE", "۰۳ • د هدف تحلیل"),
            tr(
                "Metal type: Unknown\nDepth: Not available\nTarget size: Not available\nAI confidence: Not available",
                "د فلز ډول: نامعلوم\nژوروالی: نشته\nد هدف اندازه: نشته\nد AI باور: نشته"
            )
        )

        card(
            tr("04 • 3D GROUND VIEW", "۰۴ • د ځمکې درې بعدي لید"),
            tr(
                "Ground visualization preview\nReal underground mapping requires calibrated sensor measurements.",
                "د ځمکې د لید نمونه\nواقعي نقشه د کالیبره شوو سنسر معلوماتو ته اړتیا لري."
            )
        )

        card(
            tr("05 • DETECTOR CONTROL CENTER", "۰۵ • د کشف‌کوونکي کنټرول"),
            tr(
                "Detection mode: PI\nController: ESP32-S3\nSearch coil: Pending hardware connection",
                "د کشف حالت: PI\nکنټرولر: ESP32-S3\nکویل: د هارډویر اتصال ته انتظار"
            )
        )

        val sensitivityCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = makeBackground(panel)
        }

        sensitivityCard.addView(
            makeText(
                tr("SENSITIVITY: $sensitivity%",
                    "حساسیت: $sensitivity%"),
                14f, gold, true
            )
        )

        gap(sensitivityCard)

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val minus = Button(this).apply {
            text = "−"
            setOnClickListener {
                sensitivity = (sensitivity - 5).coerceAtLeast(0)
                renderPage()
            }
        }

        val plus = Button(this).apply {
            text = "+"
            setOnClickListener {
                sensitivity = (sensitivity + 5).coerceAtMost(100)
                renderPage()
            }
        }

        controls.addView(minus, LinearLayout.LayoutParams(0, dp(48), 1f))
        controls.addView(plus, LinearLayout.LayoutParams(0, dp(48), 1f))
        sensitivityCard.addView(controls)

        content.addView(sensitivityCard)
        space(10)

        val start = Button(this).apply {
            text = tr("START BLE DEVICE SEARCH", "د وسیلې لټون پیل کړه")
            setOnClickListener {
                currentPage = "Scan"
                showApp()
                startBleScan()
            }
        }
        content.addView(start)

        val stop = Button(this).apply {
            text = tr("STOP SEARCH", "لټون بند کړه")
            setOnClickListener { stopBleScan() }
        }
        content.addView(stop)

        card(
            tr("06 • SCAN HISTORY & REPORTS", "۰۶ • د سکن تاریخچه او راپورونه"),
            tr(
                "Scan records will be available after real detector measurements.",
                "د واقعي سکن معلوماتو له ترلاسه کېدو وروسته به ریکارډونه موجود وي."
            )
        )

        addButton(content, tr("OPEN HISTORY", "تاریخچه خلاصه کړه")) {
            currentPage = "History"
            showApp()
        }

        space(10)

        card(
            tr("07 • SYSTEM INFORMATION", "۰۷ • د سیستم معلومات"),
            "GOLD AI DETECTOR\nESP32-S3 DevKitC\nPulse Induction (PI)\nSearch Coil: Planned\nBluetooth: BLE"
        )

        card(
            tr("IMPORTANT • DEVELOPMENT STATUS", "مهم • د جوړولو وضعیت"),
            tr(
                "This is the application interface. Real metal detection, depth estimation and AI classification are not active until hardware, calibration and a validated AI model are integrated.",
                "دا د اپلیکیشن انټرفېس دی. د فلز واقعي کشف، ژوروالی او AI پېژندنه د هارډویر، کالیبراسیون او ازمویل شوي AI ماډل تر اتصال مخکې فعال نه دي."
            )
        )
    }

    // BLE SCAN

    private fun startBleScan() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val permissions = arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT
            )

            val missing = permissions.filter {
                checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
            }

            if (missing.isNotEmpty()) {
                requestPermissions(missing.toTypedArray(), 1001)
                toast("Allow Bluetooth permissions, then tap scan again.")
                return
            }
        }

        val adapter = bluetoothAdapter

        if (adapter == null) {
            toast("Bluetooth is not supported.")
            return
        }

        try {
            if (!adapter.isEnabled) {
                toast("Please turn on Bluetooth.")
                return
            }

            bleScanner = adapter.bluetoothLeScanner

            if (bleScanner == null) {
                toast("BLE scanner unavailable.")
                return
            }

            foundDevices.clear()
            bleScanner?.startScan(scanCallback)
            isScanning = true
            toast("Searching for BLE devices...")

        } catch (e: SecurityException) {
            toast("Bluetooth permission required.")
        } catch (e: Exception) {
            toast("Scan error: ${e.message}")
        }
    }

    private fun stopBleScan() {
        try {
            if (isScanning) {
                bleScanner?.stopScan(scanCallback)
            }
        } catch (_: Exception) {
        }

        isScanning = false
        toast("Scan stopped.")
    }

    private fun scanPage() {
        addTitle(
            tr("LIVE DEVICE SCAN", "د وسیلو ژوندی لټون"),
            tr("Bluetooth Low Energy connection",
                "د بلوتوث BLE اتصال")
        )

        card(
            tr("CONNECTION STATUS", "د اتصال وضعیت"),
            if (isScanning) "SCANNING..." else "READY"
        )

        addButton(content, tr("START BLE SCAN", "لټون پیل کړه")) {
            startBleScan()
        }

        addButton(content, tr("STOP SCAN", "لټون بند کړه")) {
            stopBleScan()
        }

        space(12)

        card(
            tr("FOUND DEVICES", "پیدا شوي وسایل"),
            "Devices found: ${foundDevices.size}"
        )

        for (device in foundDevices) {
            val name = try {
                device.name ?: "Unknown BLE Device"
            } catch (_: SecurityException) {
                "BLE Device"
            }

            card(name, device.address)
        }

        card(
            tr("HARDWARE NOTE", "د هارډویر یادونه"),
            tr(
                "BLE search finds nearby Bluetooth devices. It does not yet receive detector sensor measurements.",
                "BLE نږدې بلوتوث وسایل پیدا کوي؛ د کشف‌کوونکي سنسر معلومات لا نه ترلاسه کوي."
            )
        )
    }

    // AI PAGE

    private fun aiPage() {
        addTitle(
            tr("AI ANALYSIS CENTER", "د AI تحلیل مرکز"),
            tr("Mineral intelligence interface", "د منرالونو هوښیار تحلیل")
        )

        card(
            tr("AI ENGINE STATUS", "د AI انجن وضعیت"),
            tr("INTERFACE READY • AI MODEL NOT INSTALLED",
                "انټرفېس چمتو دی • AI ماډل لا نه دی نصب")
        )

        card(
            tr("SIGNAL ANALYSIS", "د سیګنال تحلیل"),
            tr("Pulse response, signal decay and waveform analysis planned.",
                "د پلس ځواب، د سیګنال کمېدل او د څپې تحلیل پلان شوی.")
        )

        card(
            tr("METAL CLASSIFICATION", "د فلز پېژندنه"),
            tr("Gold, silver, copper, iron and other metals.",
                "سره زر، سپین زر، مس، اوسپنه او نور فلزات.")
        )

        card(
            tr("GROUND MINERAL ANALYSIS", "د ځمکې د منرالونو تحلیل"),
            tr("Soil response and mineral interference analysis planned.",
                "د خاورې غبرګون او د منرالونو د مداخلې تحلیل پلان شوی.")
        )

        card(
            tr("DEPTH & TARGET SIZE", "ژوروالی او د هدف اندازه"),
            tr("Requires real measurements and coil calibration.",
                "واقعي اندازه‌ګیري او د کویل کالیبراسیون ته اړتیا لري.")
        )

        card(
            tr("AI RESULT", "د AI پایله"),
            tr("WAITING FOR REAL SENSOR DATA. No gold has been detected.",
                "د واقعي سنسر معلوماتو ته انتظار. سره زر نه دي کشف شوي.")
        )
    }

    // MINERAL LIBRARY

    private fun mineralsPage() {
        addTitle(
            tr("MINERAL LIBRARY", "د منرالونو کتابتون"),
            tr("Target reference categories", "د هدفونو ډولونه")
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
            "Calcite" to "کلسایټ"
        )

        for ((en, ps) in minerals) {
            card(
                if (pashto) ps else en,
                tr("Reference category. Detection model pending.",
                    "د منرال پېژندنې نمونه؛ د کشف ماډل ته انتظار.")
            )
        }
    }

    // HISTORY

    private fun historyPage() {
        addTitle(
            tr("SCAN HISTORY", "د سکن تاریخچه"),
            tr("Previous scan records", "د پخوانیو سکنونو ریکارډونه")
        )

        card(
            tr("NO REAL SCAN RECORDS", "واقعي ریکارډ نشته"),
            tr("Records will appear after hardware measurements are available.",
                "د هارډویر له اندازه‌ګیرۍ وروسته به ریکارډونه ښکاره شي.")
        )
    }

    // SETTINGS

    private fun settingsPage() {
        addTitle(
            tr("SYSTEM SETTINGS", "د سیستم تنظیمات"),
            tr("Application configuration", "د اپلیکیشن تنظیمات")
        )

        card(
            tr("LANGUAGE", "ژبه"),
            if (pashto) "پښتو" else "English"
        )

        addButton(content, tr("CHANGE LANGUAGE", "ژبه بدله کړه")) {
            pashto = !pashto
            showApp()
        }

        card(
            tr("HARDWARE PLATFORM", "د هارډویر سیستم"),
            "ESP32-S3 DevKitC\nPI Detector\nSearch Coil\nBluetooth Low Energy"
        )

        card(
            tr("APPLICATION VERSION", "د اپلیکیشن نسخه"),
            "GOLD AI DETECTOR 1.1"
        )

        card(
            tr("ABOUT", "په اړه"),
            tr("Designed for a future real mineral detector.",
                "د راتلونکي واقعي منرال کشف‌کوونکي لپاره جوړ شوی.")
        )
    }

    // SIGNAL GRAPH PREVIEW

    private inner class SignalGraph(context: Context) : View(context) {

        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)

            canvas.drawColor(Color.rgb(12, 22, 36))

            paint.color = Color.rgb(55, 75, 95)
            paint.strokeWidth = dp(1).toFloat()

            for (i in 1..4) {
                val y = height * i / 5f
                canvas.drawLine(0f, y, width.toFloat(), y, paint)
            }

            val path = Path()
            path.moveTo(0f, height * 0.55f)
            path.lineTo(width * 0.15f, height * 0.55f)
            path.lineTo(width * 0.20f, height * 0.30f)
            path.lineTo(width * 0.25f, height * 0.70f)
            path.lineTo(width * 0.30f, height * 0.50f)
            path.lineTo(width * 0.48f, height * 0.55f)
            path.lineTo(width * 0.55f, height * 0.40f)
            path.lineTo(width * 0.60f, height * 0.62f)
            path.lineTo(width * 0.66f, height * 0.54f)
            path.lineTo(width.toFloat(), height * 0.55f)

            paint.color = gold
            paint.strokeWidth = dp(2).toFloat()
            paint.style = Paint.Style.STROKE
            canvas.drawPath(path, paint)
            paint.style = Paint.Style.FILL

            paint.color = muted
            paint.textSize = dp(10).toFloat()
            canvas.drawText(
                "DEMO WAVEFORM • NO SENSOR DATA",
                dp(10).toFloat(),
                dp(18).toFloat(),
                paint
            )
        }
    }
}
