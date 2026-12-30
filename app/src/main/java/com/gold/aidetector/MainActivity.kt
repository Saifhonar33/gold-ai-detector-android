package com.gold.aidetector

/*
 * ESP32-S3 BLE PROTOCOL (Nordic UART compatible)
 * Service          6E400001-B5A3-F393-E0A9-E50E24DCCA9E  (must be in the advertisement)
 * Android -> ESP32 6E400002-B5A3-F393-E0A9-E50E24DCCA9E  (write)
 * ESP32 -> Android 6E400003-B5A3-F393-E0A9-E50E24DCCA9E  (notify)
 * Framing: UTF-8 JSON, one object per line, ending in '\n' (max 1024 bytes).
 * Sensor:  {"type":"sensor","signal":N,"noise":N,"stability":N,"battery":N}\n
 *          signal, noise: integers 0..65535; stability, battery: integers 0..100
 * Commands: {"cmd":"start"}\n   {"cmd":"stop"}\n
 * Send sensor packets at least every 2 s; readings older than 5 s are hidden.
 */

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.*
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.location.LocationManager
import android.os.*
import android.view.*
import android.widget.*
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.*

@SuppressLint("MissingPermission")
class MainActivity : Activity() {

    private data class Reading(val signal: Int, val noise: Int, val stability: Int, val battery: Int, val at: Long)
    private enum class Page { HOME, SCAN, ANALYSIS, GROUND, MINERALS, HISTORY, SETTINGS }
    private enum class Link { OFF, SCANNING, CONNECTING, READY }

    private val serviceId = UUID.fromString("6E400001-B5A3-F393-E0A9-E50E24DCCA9E")
    private val rxId = UUID.fromString("6E400002-B5A3-F393-E0A9-E50E24DCCA9E")
    private val txId = UUID.fromString("6E400003-B5A3-F393-E0A9-E50E24DCCA9E")
    private val cccdId = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    private val graphite = Color.rgb(24, 26, 29)
    private val titanium = Color.rgb(48, 52, 58)
    private val platinum = Color.rgb(232, 233, 235)
    private val muted = Color.rgb(160, 165, 172)
    private val gold = Color.rgb(201, 176, 122)

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var prefs: SharedPreferences
    private lateinit var db: Db
    private lateinit var content: LinearLayout
    private lateinit var scroll: ScrollView

    private var page = Page.HOME
    private var pashto = false
    private var demo = false
    private var link = Link.OFF
    private var message: Pair<String, String>? = null
    private var live: Reading? = null
    private var simulated: Reading? = null
    private var packets = 0
    private var rejected = 0
    private var onTick: (() -> Unit)? = null

    private var gatt: BluetoothGatt? = null
    private var rx: BluetoothGattCharacteristic? = null
    private var scanner: BluetoothLeScanner? = null
    private val devices = LinkedHashMap<String, BluetoothDevice>()
    private val buffer = ByteArrayOutputStream()
    private var overflow = false

    private val adapter: BluetoothAdapter?
        get() = (getSystemService(BLUETOOTH_SERVICE) as BluetoothManager).adapter

    private fun t(en: String, ps: String) = if (pashto) ps else en

    // ---------- Lifecycle ----------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("settings", MODE_PRIVATE)
        pashto = prefs.getBoolean("pashto", false)
        demo = prefs.getBoolean("demo", false)
        page = Page.values()[savedInstanceState?.getInt("page") ?: 0]
        db = Db(this)

        content = column().apply { setPadding(dp(16), dp(16), dp(16), dp(24)) }
        scroll = ScrollView(this).apply {
            setBackgroundColor(graphite)
            addView(content)
            setOnApplyWindowInsetsListener { v, insets ->
                if (Build.VERSION.SDK_INT >= 30) {
                    val b = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                    v.setPadding(b.left, b.top, b.right, b.bottom)
                } else {
                    @Suppress("DEPRECATION")
                    v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                        insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
                }
                insets
            }
        }
        setContentView(scroll)
        registerReceiver(bluetoothState, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED))
        render()
    }

    override fun onStart() {
        super.onStart()
        handler.post(ticker)
    }

    override fun onStop() {
        handler.removeCallbacks(ticker)
        if (link == Link.SCANNING) stopScan()
        super.onStop()
    }

    override fun onDestroy() {
        stopScan()
        closeGatt()
        handler.removeCallbacksAndMessages(null)
        unregisterReceiver(bluetoothState)
        db.close()
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("page", page.ordinal)
        super.onSaveInstanceState(outState)
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (page != Page.HOME) open(Page.HOME) else super.onBackPressed()
    }

    private val ticker = object : Runnable {
        override fun run() {
            if (demo) {
                simulated = Reading((1100..1400).random(), (20..50).random(), (90..99).random(), 82,
                    SystemClock.elapsedRealtime())
            }
            onTick?.invoke()
            handler.postDelayed(this, 1000)
        }
    }

    private val bluetoothState = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1) == BluetoothAdapter.STATE_TURNING_OFF) {
                stopScan()
                fail("Bluetooth was turned off", "بلوتوث بند شو")
            }
        }
    }

    private fun current(): Reading? {
        if (demo) return simulated
        val r = live ?: return null
        return if (link == Link.READY && SystemClock.elapsedRealtime() - r.at < 5000) r else null
    }

    // ---------- BLE ----------

    private fun permissions() =
        if (Build.VERSION.SDK_INT >= 31)
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

    private fun startScan() {
        if (demo || link != Link.OFF) return
        val missing = permissions().filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) {
            requestPermissions(permissions(), 1)
            return
        }
        try {
            val a = adapter ?: return fail("Bluetooth is not available", "بلوتوث شتون نه لري")
            if (!a.isEnabled) {
                startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                return fail("Turn on Bluetooth, then scan again", "بلوتوث چالان کړئ، بیا لټون وکړئ")
            }
            if (Build.VERSION.SDK_INT < 31 && !locationOn())
                return fail("Turn on Location to scan", "د لټون لپاره موقعیت چالان کړئ")
            val s = a.bluetoothLeScanner ?: return fail("Scanner is not available", "لټونګر شتون نه لري")
            devices.clear()
            val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid(serviceId)).build()
            val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
            s.startScan(listOf(filter), settings, scanCallback)
            scanner = s
            link = Link.SCANNING
            message = null
            handler.postDelayed(scanTimeout, 10000)
            render()
        } catch (e: SecurityException) {
            fail("Bluetooth permission denied", "د بلوتوث اجازه رد شوه")
        }
    }

    private fun locationOn(): Boolean {
        val m = getSystemService(LOCATION_SERVICE) as LocationManager
        return if (Build.VERSION.SDK_INT >= 28) m.isLocationEnabled
        else m.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
            m.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
    }

    private val scanTimeout = Runnable {
        stopScan()
        if (devices.isEmpty()) message = "No compatible device found" to "مناسبه وسیله ونه موندل شوه"
        render()
    }

    private fun stopScan() {
        handler.removeCallbacks(scanTimeout)
        try {
            scanner?.stopScan(scanCallback)
        } catch (e: SecurityException) {
            message = "Bluetooth permission denied" to "د بلوتوث اجازه رد شوه"
        } catch (e: IllegalStateException) {
            // The adapter is already off.
        }
        scanner = null
        if (link == Link.SCANNING) link = Link.OFF
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            handler.post {
                if (link == Link.SCANNING && devices.put(result.device.address, result.device) == null) render()
            }
        }

        override fun onScanFailed(errorCode: Int) {
            handler.post {
                stopScan()
                message = "Scan failed ($errorCode)" to "لټون ناکام شو ($errorCode)"
                render()
            }
        }
    }

    override fun onRequestPermissionsResult(code: Int, names: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, names, results)
        if (code != 1) return
        if (results.isNotEmpty() && results.all { it == PackageManager.PERMISSION_GRANTED }) startScan()
        else fail("Permission denied. Allow it in Android app settings.",
            "اجازه رد شوه. د اندرویډ د اپ په تنظیماتو کې یې ورکړئ.")
    }

    private val timeout = Runnable { fail("Connection timed out", "د نښلولو وخت پای ته ورسېد") }

    private fun connect(device: BluetoothDevice) {
        stopScan()
        closeGatt()
        link = Link.CONNECTING
        message = null
        packets = 0
        rejected = 0
        try {
            gatt = device.connectGatt(this, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
            if (gatt == null) return fail("Connection failed", "نښلول ناکام شول")
            handler.postDelayed(timeout, 15000)
            render()
        } catch (e: SecurityException) {
            fail("Bluetooth permission denied", "د بلوتوث اجازه رد شوه")
        }
    }

    private fun closeGatt() {
        handler.removeCallbacks(timeout)
        try {
            gatt?.disconnect()
            gatt?.close()
        } catch (e: SecurityException) {
            message = "Bluetooth permission denied" to "د بلوتوث اجازه رد شوه"
        }
        gatt = null
        rx = null
        live = null
        buffer.reset()
        overflow = false
        link = Link.OFF
    }

    private fun fail(en: String, ps: String) {
        closeGatt()
        message = en to ps
        render()
    }

    /** Runs a GATT callback on the main thread and ignores stale connections. */
    private fun onGatt(g: BluetoothGatt, action: () -> Unit) {
        handler.post {
            if (g === gatt) {
                try {
                    action()
                } catch (e: SecurityException) {
                    fail("Bluetooth permission denied", "د بلوتوث اجازه رد شوه")
                }
            }
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) = onGatt(g) {
            if (status != BluetoothGatt.GATT_SUCCESS || newState == BluetoothProfile.STATE_DISCONNECTED) {
                fail("Disconnected (status $status)", "اړیکه پرې شوه (حالت $status)")
            } else if (newState == BluetoothProfile.STATE_CONNECTED) {
                if (!g.requestMtu(247)) g.discoverServices()
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) = onGatt(g) {
            if (!g.discoverServices()) fail("Service discovery failed", "د خدمت موندنه ناکامه شوه")
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) = onGatt(g) { enableNotify(g, status) }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) = onGatt(g) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                fail("Could not enable notifications", "خبرتیاوې فعالې نه شوې")
            } else {
                handler.removeCallbacks(timeout)
                link = Link.READY
                send("start")
                render()
            }
        }

        @Deprecated("Deprecated in Java")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < 33) {
                val copy = c.value?.clone() ?: return
                onGatt(g) { receive(copy) }
            }
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            val copy = value.clone()
            onGatt(g) { receive(copy) }
        }
    }

    @Suppress("DEPRECATION")
    private fun enableNotify(g: BluetoothGatt, status: Int) {
        val service = g.getService(serviceId)
        val tx = service?.getCharacteristic(txId)
        rx = service?.getCharacteristic(rxId)
        val d = tx?.getDescriptor(cccdId)
        if (status != BluetoothGatt.GATT_SUCCESS || tx == null || rx == null || d == null)
            return fail("Required UART service not found", "اړین UART خدمت ونه موندل شو")
        val started = g.setCharacteristicNotification(tx, true) && if (Build.VERSION.SDK_INT >= 33) {
            g.writeDescriptor(d, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) == BluetoothStatusCodes.SUCCESS
        } else {
            d.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            g.writeDescriptor(d)
        }
        if (!started) fail("Could not enable notifications", "خبرتیاوې فعالې نه شوې")
    }

    @Suppress("DEPRECATION")
    private fun send(command: String) {
        val g = gatt ?: return
        val c = rx ?: return
        val bytes = "{\"cmd\":\"$command\"}\n".toByteArray()
        val type = if (c.properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0)
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        else BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        try {
            val ok = if (Build.VERSION.SDK_INT >= 33) {
                g.writeCharacteristic(c, bytes, type) == BluetoothStatusCodes.SUCCESS
            } else {
                c.writeType = type
                c.value = bytes
                g.writeCharacteristic(c)
            }
            message = if (ok) null else "Command not sent, try again" to "امر ونه لېږل شو، بیا هڅه وکړئ"
        } catch (e: SecurityException) {
            fail("Bluetooth permission denied", "د بلوتوث اجازه رد شوه")
        }
    }

    // ---------- Parsing ----------

    private fun receive(bytes: ByteArray) {
        for (b in bytes) {
            if (b == '\n'.code.toByte()) {
                if (overflow) rejected++ else parse(buffer.toString("UTF-8"))
                buffer.reset()
                overflow = false
            } else if (buffer.size() < 1024) buffer.write(b.toInt())
            else overflow = true
        }
    }

    private fun parse(line: String) {
        if (line.isBlank()) return
        try {
            val j = JSONObject(line)
            require(j.getString("type") == "sensor")
            fun value(key: String, max: Int): Int {
                val n = j.get(key)
                require(n is Number && n.toDouble() % 1 == 0.0 && n.toDouble() in 0.0..max.toDouble())
                return n.toInt()
            }
            live = Reading(value("signal", 65535), value("noise", 65535), value("stability", 100),
                value("battery", 100), SystemClock.elapsedRealtime())
            packets++
        } catch (e: Exception) {
            rejected++
        }
    }

    // ---------- UI helpers ----------

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    private fun box(color: Int, stroke: Int = Color.TRANSPARENT) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(10).toFloat()
        setStroke(dp(1), stroke)
    }

    private fun label(value: String, size: Float = 16f, color: Int = platinum) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        setPadding(dp(4), dp(6), dp(4), dp(6))
    }

    private fun add(v: View, parent: LinearLayout = content) {
        parent.addView(v, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
    }

    private fun button(value: String, action: () -> Unit) = label(value).apply {
        textAlignment = View.TEXT_ALIGNMENT_CENTER
        gravity = Gravity.CENTER
        minHeight = dp(52)
        background = box(titanium, gold)
        isFocusable = true
        setOnClickListener { action() }
    }

    private fun panel(value: String) = label(value).apply {
        background = box(titanium)
        setPadding(dp(16), dp(14), dp(16), dp(14))
        setLineSpacing(0f, 1.25f)
    }

    private fun confirm(question: String, action: () -> Unit) {
        val dialog = AlertDialog.Builder(this)
            .setMessage(question)
            .setPositiveButton(t("Delete", "ړنګول")) { _, _ -> action() }
            .setNegativeButton(t("Cancel", "لغوه"), null)
            .show()
        dialog.window?.decorView?.layoutDirection = scroll.layoutDirection
    }

    private fun title(p: Page) = when (p) {
        Page.HOME -> t("AFGHAN GOLD AI DETECTOR", "د افغان سرو زرو AI کشفونکی")
        Page.SCAN -> t("Scan", "سکین")
        Page.ANALYSIS -> t("AI Analysis", "AI تحلیل")
        Page.GROUND -> t("3D Ground", "درې بعدي ځمکه")
        Page.MINERALS -> t("Minerals", "منرالونه")
        Page.HISTORY -> t("History", "تاریخچه")
        Page.SETTINGS -> t("Settings", "تنظیمات")
    }

    private fun readingText(): String {
        val r = current()
        val values = if (r == null) {
            if (link == Link.READY) t("Waiting for sensor data…", "د سینسر معلوماتو ته انتظار…")
            else t("Disconnected. No data.", "اړیکه نشته. معلومات نشته.")
        } else {
            t("Signal", "سیګنال") + ": ${r.signal}\n" + t("Noise", "شور") + ": ${r.noise}\n" +
                t("Stability", "ثبات") + ": ${r.stability}%\n" + t("Battery", "بېټرۍ") + ": ${r.battery}%"
        }
        return if (demo) values + "\n" + t("SIMULATED VALUES", "جوړ شوي (غیر واقعي) ارقام")
        else values + "\n" + t("Valid packets", "سمې کڅوړې") + ": $packets\n" +
            t("Rejected packets", "رد شوې کڅوړې") + ": $rejected"
    }

    private fun statusText() = if (demo) t("● DEMO MODE", "● د نندارې حالت") else
        t("LIVE: ", "ژوندی: ") + when (link) {
            Link.OFF -> t("Disconnected", "اړیکه نشته")
            Link.SCANNING -> t("Scanning…", "لټون روان دی…")
            Link.CONNECTING -> t("Connecting…", "نښلېږي…")
            Link.READY -> t("Connected", "نښلېدلی")
        }

    // ---------- Pages ----------

    private fun open(p: Page) {
        page = p
        render()
        scroll.scrollTo(0, 0)
    }

    private fun render() {
        scroll.layoutDirection = if (pashto) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        content.removeAllViews()
        onTick = null
        if (page != Page.HOME) add(button(t("Home", "کور")) { open(Page.HOME) })
        add(label(title(page), 22f, gold))
        add(label(statusText(), 14f, if (demo) gold else muted))
        message?.let { add(panel(t(it.first, it.second))) }
        when (page) {
            Page.HOME -> home()
            Page.SCAN -> scanPage()
            Page.ANALYSIS -> analysisPage()
            Page.GROUND -> {
                add(GroundView(this).apply { minimumHeight = dp(220) })
                add(panel(t("Illustrative grid only. No depth or underground data is measured.",
                    "دا یوازې بېلګه ییز جال دی. ژوروالی او تر ځمکې لاندې معلومات نه اندازه کېږي.")))
            }
            Page.MINERALS -> add(panel(t(
                "Mineral identification is not available. It needs suitable sensors and a validated model. This app does not detect gold.",
                "د منرالونو پېژندنه شتون نه لري. دا مناسب سینسرونو او تایید شوي ماډل ته اړتیا لري. دا اپ سره زر نه کشفوي.")))
            Page.HISTORY -> historyPage()
            Page.SETTINGS -> settingsPage()
        }
    }

    private fun home() {
        val icons = listOf("◎", "∿", "▦", "◆", "☰", "⚙")
        Page.values().drop(1).chunked(2).forEachIndexed { i, pair ->
            val row = LinearLayout(this)
            pair.forEachIndexed { k, p ->
                val card = button("${icons[i * 2 + k]}\n${title(p)}") { open(p) }
                card.minHeight = dp(110)
                row.addView(card, LinearLayout.LayoutParams(0, -1, 1f).apply { setMargins(dp(5), 0, dp(5), 0) })
            }
            add(row)
        }
    }

    private fun scanPage() {
        if (!demo) {
            if (link == Link.OFF) add(button(t("Search for devices", "وسیلې ولټوئ")) { startScan() })
            if (link == Link.SCANNING) {
                add(button(t("Stop search", "لټون ودروئ")) { stopScan(); render() })
            }
            if (link == Link.CONNECTING || link == Link.READY) {
                add(button(t("Disconnect", "اړیکه پرې کړئ")) { closeGatt(); message = null; render() })
            }
            if (link == Link.READY) {
                add(button(t("Start sensor", "سینسر پیل کړئ")) { send("start"); render() })
                add(button(t("Stop sensor", "سینسر ودروئ")) { send("stop"); render() })
            }
            if (link == Link.OFF || link == Link.SCANNING) devices.values.forEach { d ->
                val name = try { d.name } catch (e: SecurityException) { null }
                add(button("${name ?: t("Unnamed device", "بې نومه وسیله")}\n${d.address}") { connect(d) })
            }
        }
        val readings = panel(readingText())
        add(readings)
        onTick = { readings.text = readingText() }
        add(button(t("Save record", "ریکارډ خوندي کړئ")) {
            val r = current()
            val text = if (r == null) t("No current reading to save", "د خوندي کولو لپاره تازه معلومات نشته")
            else if (db.save(r, demo)) t("Saved", "خوندي شو")
            else t("Save failed", "خوندي کول ناکام شول")
            Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
        })
    }

    private fun analysisPage() {
        fun summary(): String {
            val r = current() ?: return t("No current data to analyze.", "د تحلیل لپاره تازه معلومات نشته.")
            val ratio = if (r.noise == 0) "—" else String.format(Locale.US, "%.1f", r.signal.toDouble() / r.noise)
            return t("Signal to noise ratio", "د سیګنال او شور نسبت") + ": $ratio\n" +
                t("Stability", "ثبات") + ": ${r.stability}%" +
                if (demo) "\n" + t("Based on simulated values", "د جوړ شویو ارقامو پر بنسټ") else ""
        }
        val result = panel(summary())
        add(result)
        onTick = { result.text = summary() }
        add(panel(t("Simple arithmetic only. No trained AI model is installed.",
            "یوازې ساده حساب دی. روزل شوی AI ماډل نه دی نصب شوی.")))
    }

    private fun historyPage() {
        val rows = db.all()
        if (rows.isEmpty()) return add(panel(t("No saved records", "خوندي شوي ریکارډونه نشته")))
        add(button(t("Clear all history", "ټوله تاریخچه پاکه کړئ")) {
            confirm(t("Delete all records?", "ټول ریکارډونه ړنګ شي؟")) { db.delete(null); render() }
        })
        val format = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        rows.forEach { (id, time, r, wasDemo) ->
            val mode = if (wasDemo) t("DEMO (simulated)", "ننداره (غیر واقعي)") else t("LIVE", "ژوندی")
            add(panel("${format.format(Date(time))}\n$mode\n" +
                t("Signal", "سیګنال") + ": ${r.signal}   " + t("Noise", "شور") + ": ${r.noise}\n" +
                t("Stability", "ثبات") + ": ${r.stability}%   " + t("Battery", "بېټرۍ") + ": ${r.battery}%"))
            add(button(t("Delete record", "ریکارډ ړنګ کړئ")) {
                confirm(t("Delete this record?", "دا ریکارډ ړنګ شي؟")) { db.delete(id); render() }
            })
        }
    }

    private fun settingsPage() {
        add(label(t("Language", "ژبه"), color = muted))
        add(button("English") { setLanguage(false) })
        add(button("پښتو") { setLanguage(true) })
        add(label(t("Operating mode", "د کار حالت"), color = muted))
        add(button(if (demo) t("Switch to Live Mode", "ژوندي حالت ته واوړئ")
        else t("Switch to Demo Mode", "د نندارې حالت ته واوړئ")) {
            stopScan()
            closeGatt()
            demo = !demo
            simulated = null
            message = null
            devices.clear()
            prefs.edit().putBoolean("demo", demo).apply()
            render()
        })
    }

    private fun setLanguage(value: Boolean) {
        pashto = value
        prefs.edit().putBoolean("pashto", value).apply()
        render()
    }

    private inner class GroundView(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = muted
            strokeWidth = dp(1).toFloat()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            for (i in 0..8) {
                val f = i / 8f
                canvas.drawLine(w * (0.25f + 0.5f * f), h * 0.15f, w * f, h * 0.9f, paint)
                val y = h * (0.15f + 0.75f * f * f)
                val inset = w * 0.25f * (1 - f * f)
                canvas.drawLine(inset, y, w - inset, y, paint)
            }
        }
    }

    // ---------- Storage ----------

    private data class Record(val id: Long, val time: Long, val reading: Reading, val demo: Boolean)

    private class Db(context: Context) : SQLiteOpenHelper(context, "history.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE scans(id INTEGER PRIMARY KEY AUTOINCREMENT, time INTEGER, " +
                "signal INTEGER, noise INTEGER, stability INTEGER, battery INTEGER, demo INTEGER)")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

        fun save(r: Reading, demo: Boolean): Boolean {
            val v = ContentValues().apply {
                put("time", System.currentTimeMillis())
                put("signal", r.signal)
                put("noise", r.noise)
                put("stability", r.stability)
                put("battery", r.battery)
                put("demo", if (demo) 1 else 0)
            }
            return writableDatabase.insert("scans", null, v) != -1L
        }

        /** Newest 200 records, to keep the page responsive. */
        fun all(): List<Record> =
            readableDatabase.query("scans", null, null, null, null, null, "id DESC", "200").use { c ->
                val list = mutableListOf<Record>()
                while (c.moveToNext()) {
                    list.add(Record(c.getLong(0), c.getLong(1),
                        Reading(c.getInt(2), c.getInt(3), c.getInt(4), c.getInt(5), 0L), c.getInt(6) == 1))
                }
                list
            }

        fun delete(id: Long?) {
            writableDatabase.delete("scans", id?.let { "id=?" }, id?.let { arrayOf(it.toString()) })
        }
    }
}
