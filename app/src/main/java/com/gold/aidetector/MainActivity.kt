package com.gold.aidetector

import android.bluetooth.BluetoothDevice
import android.app.Activity
import android.os.Bundle
package com.gold.aidetector

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.*
import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.content.Intent
import java.util.UUID
class MainActivity : Activity() {

    private val bg = Color.rgb(8, 13, 24)
    private val panel = Color.rgb(18, 27, 43)
    private val gold = Color.rgb(238, 185, 65)
    private val green = Color.rgb(48, 210, 135)
    private val white = Color.WHITE
    private val muted = Color.rgb(155, 169, 190)
private val bluetoothManager by lazy {
    getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
}

private val bluetoothAdapter by lazy {
    bluetoothManager.adapter
}

private var bleScanner: BluetoothLeScanner? = null

private val foundDevices = mutableListOf<BluetoothDevice>()

private var isScanning = false
    private val scanHandler = Handler(Looper.getMainLooper())

private val scanCallback = object : ScanCallback() {
    override fun onScanResult(
        callbackType: Int,
        result: ScanResult
    ) {
        val device = result.device

        if (foundDevices.none { it.address == device.address }) {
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
        }
    }
}
    private lateinit var root: LinearLayout
    private lateinit var content: LinearLayout
    private var pashto = false
    private var currentPage = "AI"

    private fun tr(en: String, ps: String) = if (pashto) ps else en

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showApp()
    }

    private fun dp(v: Int): Int =
        (v * resources.displayMetrics.density).toInt()

    private fun background(color: Int, radius: Int = 16): GradientDrawable {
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
            if (bold) setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER_VERTICAL
        }
    }

    private fun showApp() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(14))
        }

        val brand = text("GOLD AI DETECTOR", 21f, gold, true)
        header.addView(brand)

        val subtitle = text(
            tr("ADVANCED MINERAL INTELLIGENCE", "د منرالونو پرمختللی هوښیار سیستم"),
            10f, muted, true
        )
        header.addView(subtitle)

        val language = Button(this).apply {
            text = if (pashto) "English" else "پښتو"
            setTextColor(gold)
            setBackgroundColor(Color.TRANSPARENT)
            setOnClickListener {
                pashto = !pashto
                showApp()
            }
        }
        header.addView(language)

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
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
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
            val label = if (pashto) ps else en
            val button = TextView(this).apply {
                text = label
                textSize = 10f
                gravity = Gravity.CENTER
                setTextColor(if (currentPage == en) gold else muted)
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

    private fun addTitle(title: String, subtitle: String) {
        content.addView(text(title, 23f, gold, true))
        content.addView(text(subtitle, 12f, muted))
        space(16)
    }

    private fun space(height: Int) {
        content.addView(View(this), LinearLayout.LayoutParams(1, dp(height)))
    }

    private fun card(title: String, description: String) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = background(panel, 16)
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

    private fun spaceIn(box: LinearLayout, height: Int) {
        box.addView(View(this), LinearLayout.LayoutParams(1, dp(height)))
    }

    private fun metric(title: String, value: String, note: String) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(13), dp(13), dp(13), dp(13))
            background = background(panel, 14)
        }

        box.addView(text(title, 12f, muted))
        box.addView(text(value, 21f, gold, true))
        box.addView(text(note, 10f, muted))

        val params = LinearLayout.LayoutParams(
            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
        )
        params.setMargins(dp(4), dp(4), dp(4), dp(4))
        content.addView(box, params)
    }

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

    private fun homePage() {
        addTitle(
            tr("COMMAND CENTER", "اصلي کنټرول"),
            tr("Detector system overview", "د کشف‌کوونکي عمومي وضعیت")
        )

        card(
            tr("SYSTEM STATUS", "د سیستم وضعیت"),
            tr("APP READY  •  HARDWARE NOT CONNECTED",
                "اپلیکیشن چمتو دی • هارډویر لا نه دی نښلول شوی")
        )

        card(
            tr("AI INTELLIGENCE", "مصنوعي ځیرکتیا"),
            tr("Analysis interface prepared. Real sensor data is required.",
                "د تحلیل برخه چمتو ده؛ واقعي سنسر معلوماتو ته اړتیا لري.")
        )

        card(
            tr("DETECTOR PLATFORM", "د کشف‌کوونکي سیستم"),
            "ESP32-S3  |  PI Technology  |  Search Coil"
        )

        card(
            tr("QUICK ACCESS", "چټک لاسرسی"),
            tr("Open Scan for signal interface or AI for analysis.",
                "د سیګنال لپاره Scan او د تحلیل لپاره AI خلاص کړئ.")
        )
    }

   private val BLE_PERMISSION_CODE = 1001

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
            requestPermissions(
                missing.toTypedArray(),
                BLE_PERMISSION_CODE
            )
            return
        }
    }

    if (bluetoothAdapter == null) {
        Toast.makeText(this, "Bluetooth not supported", Toast.LENGTH_LONG).show()
        return
    }

    if (!bluetoothAdapter.isEnabled) {
        Toast.makeText(this, "Please turn on Bluetooth", Toast.LENGTH_LONG).show()
        return
    }

    bleScanner = bluetoothAdapter.bluetoothLeScanner

    if (bleScanner == null) {
        Toast.makeText(this, "BLE scanner unavailable", Toast.LENGTH_LONG).show()
        return
    }

    foundDevices.clear()
    isScanning = true

    try {
        bleScanner?.stopScan(scanCallback)

        Toast.makeText(
            this,
            "Searching for BLE devices...",
            Toast.LENGTH_SHORT
        ).show()

        scanHandler.postDelayed({
            stopBleScan()
        }, 10000)

    } catch (e: SecurityException) {
        isScanning = false
        Toast.makeText(this, "Bluetooth permission required", Toast.LENGTH_LONG).show()
    }
}

private fun stopBleScan() {
    if (!isScanning) return

    try {
        bleScanner?.stopScan
        (scanCallback)
    } catch (_: SecurityException) {
    }

    isScanning = false
}

private fun scanPage() {
    addTitle(
        tr("LIVE SCAN", "ژوندی سکن"),
        tr("ESP32-S3 Bluetooth connection", "د ESP32-S3 بلوتوث اتصال")
    )

    card(
        tr("DETECTOR CONNECTION", "د کشف‌کوونکي اتصال"),
        tr("BLE READY • NOT CONNECTED",
            "BLE چمتو دی • لا نه دی نښلول شوی")
    )

    val startButton = Button(this).apply {
        text = tr("START BLE SCAN", "د بلوتوث لټون پیل کړه")
        setOnClickListener {
            startBleScan()
        }
    }
    content.addView(startButton)

    val stopButton = Button(this).apply {
        text = tr("STOP SCAN", "لټون بند کړه")
        setOnClickListener {
            stopBleScan()
            Toast.makeText(
                this@MainActivity,
                "Scan stopped",
                Toast.LENGTH_SHORT
            ).show()
        }
    }
    content.addView(stopButton)

    space(12)

    card(
        tr("FOUND DEVICES", "پیدا شوي وسایل"),
        if (foundDevices.isEmpty())
            tr("No devices found yet.", "تر اوسه کوم وسیله نه ده پیدا شوې.")
        else
            tr("Devices found: ", "پیدا شوي وسایل: ") + foundDevices.size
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
        tr("IMPORTANT", "مهم"),
        tr("BLE scanning only. Real detector data is not connected yet.",
            "یوازې د BLE لټون دی؛ د کشف‌کوونکي واقعي معلومات لا نه دي نښلول شوي.")
    )
}

    private fun aiPage() {
        addTitle(
            tr("AI ANALYSIS CENTER", "د مصنوعي ځیرکتیا د تحلیل مرکز"),
            tr("Intelligent mineral and target analysis",
                "د منرالونو او هدفونو هوښیار تحلیل")
        )

        card(
            tr("AI ENGINE STATUS", "د AI انجن وضعیت"),
            tr("INTERFACE READY • MODEL NOT CONNECTED",
                "انټرفېس چمتو دی • AI ماډل لا نه دی نښلول شوی")
        )

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        content.addView(row)

        val m1 = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = background(panel)
            addView(text("01", 11f, muted))
            addView(text(tr("Signal", "سیګنال"), 13f, white, true))
            addView(text(tr("Pending", "انتظار"), 11f, gold))
        }
        val m2 = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = background(panel)
            addView(text("02", 11f, muted))
            addView(text(tr("Mineral", "منرال"), 13f, white, true))
            addView(text(tr("Pending", "انتظار"), 11f, gold))
        }

        row.addView(m1, LinearLayout.LayoutParams(0, dp(95), 1f))
        row.addView(m2, LinearLayout.LayoutParams(0, dp(95), 1f))
        space(12)

        card(
            tr("01  SIGNAL PATTERN ANALYSIS", "۰۱  د سیګنال بڼې تحلیل"),
            tr("Future analysis of pulse response, signal decay and waveform characteristics.",
                "په راتلونکي کې د پلس ځواب، د سیګنال کمېدو او څپې بڼه تحلیلوي.")
        )

        card(
            tr("02  PRECIOUS METAL CLASSIFICATION", "۰۲  د قیمتي فلزاتو پېژندنه"),
            tr("Gold, silver and other metal classification using validated sensor data.",
                "د ازمویل شوو سنسر معلوماتو له لارې د سرو زرو، سپینو زرو او نورو فلزاتو پېژندنه.")
        )

        card(
            tr("03  GROUND MINERAL ANALYSIS", "۰۳  د ځمکې د منرالونو تحلیل"),
            tr("Future evaluation of soil response and mineral interference.",
                "د خاورې د غبرګون او د منرالونو د مداخلې راتلونکی تحلیل.")
        )

        card(
            tr("04  DEPTH & SIZE ESTIMATION", "۰۴  د ژوروالي او اندازې اټکل"),
            tr("Requires coil calibration, real measurements and verified test targets.",
                "د کویل کالیبراسیون، واقعي اندازه‌ګیري او ازمویل شوو هدفونو ته اړتیا لري.")
        )

        card(
            tr("05  3D GROUND MAPPING", "۰۵  د ځمکې درې‌بعدي نقشه"),
            tr("Planned mapping from multiple calibrated scan measurements.",
                "د څو کالیبره شوو سکنونو له معلوماتو څخه راتلونکې نقشه.")
        )

        card(
            tr("ANALYSIS RESULT", "د تحلیل پایله"),
            tr("WAITING FOR REAL SENSOR DATA. No mineral has been detected.",
                "د واقعي سنسر معلوماتو ته انتظار. تر اوسه هېڅ منرال نه دی کشف شوی.")
        )

        val note = text(
            tr("AI analysis will become active after hardware integration and model validation.",
                "د هارډویر له اتصال او د AI ماډل له ازموینې وروسته به تحلیل فعال شي."),
            12f, green
        )
        content.addView(note)
    }

    private fun mineralsPage() {
        addTitle(
            tr("MINERAL LIBRARY", "د منرالونو کتابتون"),
            tr("Target categories for future analysis",
                "د راتلونکي تحلیل لپاره د هدفونو ډولونه")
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
                tr("Classification data will be added after testing.",
                    "د پېژندنې معلومات به له ازموینې وروسته ورزیات شي.")
            )
        }
    }

    private fun historyPage() {
        addTitle(
            tr("SCAN HISTORY", "د سکن تاریخچه"),
            tr("Previous analysis records", "د پخوانیو تحلیلونو ریکارډونه")
        )

        card(
            tr("NO SCAN RECORDS", "د سکن ریکارډ نشته"),
            tr("History will appear after real scans are performed.",
                "د واقعي سکنونو له ترسره کېدو وروسته به تاریخچه ښکاره شي.")
        )
    }

    private fun settingsPage() {
        addTitle(
            tr("SYSTEM SETTINGS", "د سیستم تنظیمات"),
            tr("Application configuration", "د اپلیکیشن تنظیمات")
        )

        card(
            tr("LANGUAGE", "ژبه"),
            tr("Current language: ", "اوسنۍ ژبه: ") +
                if (pashto) "پښتو" else "English"
        )

        val languageButton = Button(this).apply {
            text = tr("Switch to Pashto", "English ته واوړئ")
            setOnClickListener {
                pashto = !pashto
                showApp()
            }
        }
        content.addView(languageButton)

        card(
            tr("HARDWARE PLATFORM", "د هارډویر سیستم"),
            "ESP32-S3 DevKitC • PI Detector • DD / Search Coil"
        )

        card(
            tr("APPLICATION VERSION", "د اپلیکیشن نسخه"),
            "GOLD AI DETECTOR 1.0"
        )

        card(
            tr("ABOUT", "په اړه"),
            tr("This application is being developed for a future real mineral detector.",
                "دا اپلیکیشن د راتلونکي واقعي منرال کشف‌کوونکي لپاره جوړېږي.")
        )
    }
}
