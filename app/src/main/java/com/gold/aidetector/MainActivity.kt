
package com.gold.aidetector

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.Executors

class MainActivity : Activity() {

    companion object {
        private val SERVICE =
            UUID.fromString("6E400001-B5A3-F393-E0A9-E50E24DCCA9E")

        private val RX =
            UUID.fromString("6E400002-B5A3-F393-E0A9-E50E24DCCA9E")

        private val TX =
            UUID.fromString("6E400003-B5A3-F393-E0A9-E50E24DCCA9E")

        private val CCCD =
            UUID.fromString("00002902-0000-1000-8000-00805F9B34FB")

        private const val REQ_BT = 701
    }

    private data class Module(
        val key: String,
        val en: String,
        val ps: String
    )

    private data class Record(
        val time: String,
        val s: Int,
        val n: Int,
        val st: Int,
        val b: Int
    )

    private val modules = listOf(
        Module("DETECTOR", "Detector", "کشف‌کوونکی"),
        Module("SCAN", "Live Scan", "ژوندی سکین"),
        Module("AI", "AI Analysis", "AI تحلیل"),
        Module("GROUND", "3D Ground", "۳D ځمکه"),
        Module("MINERALS", "Minerals", "منرالونه"),
        Module("HISTORY", "History", "تاریخچه"),
        Module("SETTINGS", "Settings", "تنظیمات"),
        Module("DEVICE", "Device Connect", "وسیله نښلول"),
        Module("CALIBRATION", "Calibration", "کالیبراسیون")
    )

    // Titanium Premium colors

    private val bg = Color.rgb(14, 16, 18)
    private val panel = Color.rgb(29, 33, 37)
    private val edge = Color.rgb(66, 73, 80)
    private val white = Color.rgb(231, 233, 234)
    private val muted = Color.rgb(148, 156, 163)
    private val cyan = Color.rgb(52, 214, 232)
    private val gold = Color.rgb(201, 177, 128)
    private val green = Color.rgb(108, 184, 143)
    private val red = Color.rgb(214, 112, 104)

    private var pashto = false
    private var sound = true
    private var page = "DASHBOARD"

    private lateinit var body: LinearLayout
    private var scroll: ScrollView? = null

    private val live = mutableListOf<() -> Unit>()

    // Bluetooth

    private var gatt: BluetoothGatt? = null
    private var scanner: BluetoothLeScanner? = null
    private var rx: BluetoothGattCharacteristic? = null

    private var scanning = false
    private var connected = false
    private var ready = false
    private var discovering = false
    private var scanActive = false

    private var signal = -1
    private var noise = -1
    private var stability = -1
    private var battery = -1

    private var packets = 0
    private var lastPacket = 0L
    private var lastBeep = 0L
    private var lastSaved = 0L

    private var pendingCommand: String? = null

    private var error: Pair<String, String>? = null

    private var alarm: ToneGenerator? = null

    private var history: List<Record>? = null

    private val buffer = StringBuilder()

    private val samples = ArrayDeque<Int>()
    private val noiseSamples = ArrayDeque<Int>()

    private val devices =
        LinkedHashMap<String, BluetoothDevice>()

    private val ui = Handler(Looper.getMainLooper())

    private val io = Executors.newSingleThreadExecutor()

    private val dbDelegate =
        lazy { HistoryDb(applicationContext) }

    private val db by dbDelegate

    private val prefs by lazy {
        getSharedPreferences("titanium", Context.MODE_PRIVATE)
    }

    private val btAdapter: BluetoothAdapter?
        get() = (
            getSystemService(Context.BLUETOOTH_SERVICE)
                as BluetoothManager
            ).adapter

    private fun t(en: String, ps: String): String {
        return if (pashto) ps else en
    }

    private fun dp(v: Int): Int {
        return (v * resources.displayMetrics.density).toInt()
    }

    private fun num(v: Int): String {
        return if (v < 0) "--" else v.toString()
    }

    private fun percent(v: Int): String {
        return if (v < 0) "--" else "$v%"
    }

    private fun fresh(): Boolean {
        return lastPacket > 0 &&
            SystemClock.elapsedRealtime() - lastPacket < 3000
    }

    private val ticker = object : Runnable {
        override fun run() {
            refresh()
            ui.postDelayed(this, 1000)
        }
    }

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        pashto = prefs.getBoolean("pashto", false)
        sound = prefs.getBoolean("sound", true)

        window.statusBarColor = bg
        window.navigationBarColor = bg
        window.decorView.systemUiVisibility = 0

        render()
        ui.post(ticker)
    }

    // --------------------------------------------------
    // UI BUILDING BLOCKS
    // --------------------------------------------------

    private fun box(
        color: Int,
        stroke: Int = edge
    ) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(8).toFloat()
        setStroke(dp(1), stroke)
    }

    private fun label(
        value: String,
        size: Float = 13f,
        color: Int = white,
        bold: Boolean = false
    ) = TextView(this).apply {

        text = value
        textSize = size
        setTextColor(color)

        if (bold) {
            typeface = Typeface.create(
                "sans-serif-medium",
                Typeface.NORMAL
            )
        }

        setPadding(0, dp(3), 0, dp(3))

        textDirection =
            if (pashto) {
                View.TEXT_DIRECTION_RTL
            } else {
                View.TEXT_DIRECTION_LTR
            }

        gravity = Gravity.START
    }

    private fun bound(
        size: Float = 13f,
        color: Int = white,
        value: () -> String
    ) = label(value(), size, color).also { v ->

        live.add {
            v.text = value()
        }
    }

    private fun button(
        value: String,
        primary: Boolean = false,
        action: () -> Unit
    ) = Button(this).apply {

        text = value
        textSize = 13f
        isAllCaps = false
        minHeight = dp(48)

        setTextColor(
            if (primary) bg else white
        )

        background = box(
            if (primary) gold else panel,
            if (primary) gold else edge
        )

        stateListAnimator = null

        setOnClickListener {
            action()
        }
    }

    private fun column() =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

    private fun row() =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

    private fun add(
        v: View,
        height: Int = -2,
        parent: ViewGroup = body
    ) {
        parent.addView(
            v,
            LinearLayout.LayoutParams(-1, height).apply {
                bottomMargin = dp(10)
            }
        )
    }

    private fun card(
        title: String,
        accent: Int = muted,
        block: LinearLayout.() -> Unit
    ) {

        val c = column().apply {
            setPadding(
                dp(14),
                dp(10),
                dp(14),
                dp(12)
            )

            background = box(panel)
        }

        c.addView(
            label(title, 12f, accent, true)
        )

        c.block()

        add(c)
    }

    private fun note(
        en: String,
        ps: String
    ) {
        card(t("Important", "مهم"), gold) {
            addView(
                label(t(en, ps), 13f, gold)
            )
        }
    }

    private fun tiles(
        items: List<Pair<String, () -> String>>
    ) {

        items.chunked(2).forEach { pair ->

            val r = row()

            pair.forEach { (name, value) ->

                val c = column().apply {
                    setPadding(
                        dp(12),
                        dp(8),
                        dp(12),
                        dp(8)
                    )

                    background = box(panel)
                }

                c.addView(
                    label(name, 11f, muted)
                )

                c.addView(
                    bound(19f, cyan, value)
                )

                r.addView(
                    c,
                    LinearLayout.LayoutParams(
                        0,
                        -1,
                        1f
                    ).apply {
                        setMargins(dp(3), 0, dp(3), 0)
                    }
                )
            }

            add(r)
        }
    }

    private fun telemetry() {

        tiles(
            listOf<Pair<String, () -> String>>(

                t("Signal", "سیګنال") to {
                    num(signal)
                },

                t("Noise", "شور") to {
                    num(noise)
                },

                t("Stability", "ثبات") to {
                    num(stability)
                },

                t("Battery", "بېټرۍ") to {
                    percent(battery)
                },

                t("Packets received", "ترلاسه شوې کڅوړې") to {
                    packets.toString()
                },

                t("ESP32-S3", "ESP32-S3") to {
                    if (!connected) {
                        t("Offline", "نه دی وصل")
                    } else if (ready) {
                        t("Ready", "چمتو")
                    } else {
                        t("Setting up", "چمتو کېږي")
                    }
                },

                t("Scan state", "د سکین حالت") to {
                    if (scanActive) {
                        t("Running", "روان")
                    } else {
                        t("Stopped", "ولاړ")
                    }
                },

                t("Data", "معلومات") to {
                    if (fresh()) {
                        t("Live", "ژوندي")
                    } else {
                        t("Waiting", "انتظار")
                    }
                }
            )
        )
    }

    private fun graph(
        values: () -> List<Int>,
        height: Int
    ) {

        val g = SignalGraph(values)

        live.add {
            g.invalidate()
        }

        card(
            t("Live signal graph", "ژوندی سیګنال ګراف"),
            cyan
        ) {

            addView(
                g,
                LinearLayout.LayoutParams(
                    -1,
                    dp(height)
                )
            )

            addView(
                bound(11f, muted) {
                    if (fresh()) {
                        t(
                            "Live ESP32-S3 samples",
                            "د ESP32-S3 ژوندۍ نمونې"
                        )
                    } else {
                        t(
                            "Waiting for sensor data",
                            "د سنسر معلوماتو ته انتظار"
                        )
                    }
                }
            )
        }
    }

    private fun scanControls() {

        add(
            button(
                t("Start scan", "سکین پیل کړئ"),
                true
            ) {
                send("start")
            }
        )

        add(
            button(
                t("Stop scan", "سکین ودروئ")
            ) {
                send("stop")
            }
        )
    }

    // --------------------------------------------------
    // SCREENS
    // --------------------------------------------------

    private fun open(target: String) {

        page = target

        if (target == "HISTORY") {
            loadHistory()
        }

        render()
    }

    @Suppress("DEPRECATION")
    private fun render() {

        val oldY =
            if (scroll?.tag == page) {
                scroll?.scrollY ?: 0
            } else {
                0
            }

        live.clear()

        val direction =
            if (pashto) {
                View.LAYOUT_DIRECTION_RTL
            } else {
                View.LAYOUT_DIRECTION_LTR
            }

        val root = column().apply {
            setBackgroundColor(bg)
            layoutDirection = direction
        }

        root.setOnApplyWindowInsetsListener { v, i ->

            v.setPadding(
                i.systemWindowInsetLeft,
                i.systemWindowInsetTop,
                i.systemWindowInsetRight,
                i.systemWindowInsetBottom
            )

            i
        }

        val header = column().apply {
            setPadding(
                dp(18),
                dp(12),
                dp(18),
                dp(8)
            )
        }

        header.addView(
            label(
                t("AFGHAN GOLD", "افغان سره زر"),
                23f,
                gold,
                true
            )
        )

        header.addView(
            label(
                t(
                    "AI DETECTOR  |  TITANIUM PREMIUM",
                    "AI کشف‌کوونکی  |  ټایټانیوم پریمیم"
                ),
                11f,
                muted
            )
        )

        val status = bound(12f) {

            val link =
                if (!connected) {
                    t(
                        "ESP32-S3 disconnected",
                        "ESP32-S3 نه دی وصل"
                    )
                } else if (ready) {
                    t(
                        "ESP32-S3 connected",
                        "ESP32-S3 وصل دی"
                    )
                } else {
                    t(
                        "Setting up connection",
                        "اړیکه چمتو کېږي"
                    )
                }

            "● $link    ▮ ${t("Battery", "بېټرۍ")} ${percent(battery)}"
        }

        live.add {
            status.setTextColor(
                if (ready) green else muted
            )
        }

        header.addView(status)

        root.addView(header)

        body = column().apply {
            setPadding(
                dp(14),
                dp(6),
                dp(14),
                dp(24)
            )
        }

        val s = ScrollView(this).apply {
            tag = page
            addView(body)
        }

        scroll = s

        root.addView(
            s,
            LinearLayout.LayoutParams(
                -1,
                0,
                1f
            )
        )

        if (page != "DASHBOARD") {

            add(
                button(
                    t(
                        "← Back to Dashboard",
                        "→ ډشبورډ ته ستنېدل"
                    )
                ) {
                    open("DASHBOARD")
                }
            )

            modules.firstOrNull {
                it.key == page
            }?.let { m ->

                val r = row().apply {
                    gravity = Gravity.CENTER_VERTICAL
                }

                r.addView(
                    Icon(m.key),
                    LinearLayout.LayoutParams(
                        dp(40),
                        dp(40)
                    ).apply {
                        marginEnd = dp(12)
                    }
                )

                r.addView(
                    label(
                        t(m.en, m.ps),
                        22f,
                        white,
                        true
                    )
                )

                add(r)
            }
        }

        error?.let {
            add(
                label(
                    t(it.first, it.second),
                    13f,
                    red
                )
            )
        }

        when (page) {

            "DASHBOARD" -> dashboard()

            "DETECTOR" -> detectorPage()

            "SCAN" -> {
                graph({ samples.toList() }, 260)
                scanControls()
                telemetry()
            }

            "AI" -> aiPage()

            "GROUND" -> groundPage()

            "MINERALS" -> mineralsPage()

            "HISTORY" -> historyPage()

            "SETTINGS" -> settingsPage()

            "DEVICE" -> devicePage()

            "CALIBRATION" -> calibrationPage()
        }

        live.forEach {
            it()
        }

        setContentView(root)

        root.requestApplyInsets()

        s.post {
            s.scrollTo(0, oldY)
        }
    }

    private fun refresh() {

        live.forEach {
            it()
        }
    }

    private fun dashboard() {

        graph({ samples.toList() }, 180)

        modules.chunked(3).forEach { group ->

            val r = row()

            group.forEach { m ->

                val tile = column().apply {

                    gravity = Gravity.CENTER

                    background = box(panel)

                    setPadding(
                        dp(4),
                        dp(10),
                        dp(4),
                        dp(8)
                    )

                    isClickable = true
                    isFocusable = true

                    contentDescription =
                        t(m.en, m.ps)

                    setOnClickListener {
                        open(m.key)
                    }
                }

                tile.addView(
                    Icon(m.key),
                    LinearLayout.LayoutParams(
                        dp(34),
                        dp(34)
                    )
                )

                tile.addView(
                    label(
                        t(m.en, m.ps),
                        12f
                    ).apply {
                        gravity = Gravity.CENTER
                    }
                )

                r.addView(
                    tile,
                    LinearLayout.LayoutParams(
                        0,
                        -1,
                        1f
                    ).apply {
                        setMargins(dp(3), 0, dp(3), 0)
                    }
                )
            }

            add(r)
        }

        add(
            label(
                t(
                    "Live Intelligence Center",
                    "د ژوندیو معلوماتو مرکز"
                ),
                17f,
                white,
                true
            )
        )

        telemetry()
    }

    private fun detectorPage() {

        card(
            t("Scan control", "د سکین کنټرول"),
            gold
        ) {

            addView(
                bound(28f) {
                    if (scanActive) {
                        t("Scanning", "سکین روان دی")
                    } else {
                        t("Standby", "چمتو حالت")
                    }
                }
            )

            addView(
                label(
                    t(
                        "A tone sounds when the signal rises clearly above noise and stability is at least 70.",
                        "کله چې سیګنال له شور څخه ښکاره لوړ شي او ثبات لږ تر لږه ۷۰ وي، غږ اورېدل کېږي."
                    ),
                    12f,
                    muted
                )
            )
        }

        scanControls()
        telemetry()
    }

    private fun aiPage() {

        note(
            "No validated AI model is installed. These are simple statistics and cannot identify gold or any mineral.",
            "هېڅ تایید شوی AI ماډل نه دی نصب شوی. دا ساده احصایې دي او سره زر یا بل منرال نه شي پېژندلای."
        )

        tiles(
            listOf<Pair<String, () -> String>>(

                t("Signal minus noise", "سیګنال منفي شور") to {
                    if (signal < 0 || noise < 0) {
                        "--"
                    } else {
                        (signal - noise).toString()
                    }
                },

                t("Average signal", "د سیګنال اوسط") to {
                    if (samples.isEmpty()) {
                        "--"
                    } else {
                        samples.average().toInt().toString()
                    }
                },

                t("Lowest sample", "ټیټه نمونه") to {
                    num(samples.minOrNull() ?: -1)
                },

                t("Highest sample", "لوړه نمونه") to {
                    num(samples.maxOrNull() ?: -1)
                }
            )
        )

        graph({ samples.toList() }, 160)
    }

    private fun groundPage() {

        card(
            t("Ground grid preview", "د ځمکې د شبکې نمونه"),
            green
        ) {

            addView(
                GroundGrid(),
                LinearLayout.LayoutParams(
                    -1,
                    dp(250)
                )
            )
        }

        note(
            "Illustration only. No depth or position is measured. A real 3D map needs calibrated position and depth sensors.",
            "دا یوازې انځور دی. ژوروالی او موقعیت نه اندازه کېږي. حقیقي ۳D نقشه د موقعیت او ژوروالي کالیبره سنسرونو ته اړتیا لري."
        )
    }

    private fun mineralsPage() {

        note(
            "Reference information only. The detector does not identify minerals.",
            "یوازې د معلوماتو لپاره. کشف‌کوونکی منرالونه نه پېژني."
        )

        card(t("Gold", "سره زر"), gold) {

            addView(
                label(
                    t(
                        "Soft and malleable. Yellow streak. Density about 19.3 g/cm³ when pure.",
                        "نرم او د څټک وړ. ژېړه کرښه. د خالص کثافت شاوخوا 19.3 g/cm³."
                    )
                )
            )
        }

        card(t("Pyrite", "پایرایټ"), gold) {

            addView(
                label(
                    t(
                        "Often mistaken for gold. Hard and brittle. Greenish-black streak. Density about 5.0 g/cm³.",
                        "ډېر ځله سره زر ګڼل کېږي. سخت او ماتېدونکی. شین ته مایل توره کرښه. کثافت شاوخوا 5.0 g/cm³."
                    )
                )
            )
        }

        card(t("Chalcopyrite", "چالکوپایرایټ"), gold) {

            addView(
                label(
                    t(
                        "Brassy copper mineral. Greenish-black streak. Density about 4.2 g/cm³.",
                        "د مسو ژېړ ځلېدونکی منرال. شین ته مایل توره کرښه. کثافت شاوخوا 4.2 g/cm³."
                    )
                )
            )
        }

        card(t("Mica", "ابرک"), gold) {

            addView(
                label(
                    t(
                        "Shiny thin flakes that split apart easily. Much lighter than gold.",
                        "ځلېدونکې نرۍ پاڼې چې په اسانۍ جلا کېږي. له سرو زرو ډېر سپک."
                    )
                )
            )
        }
    }

    private fun historyPage() {

        val records = history

        if (records == null) {

            add(
                label(
                    t(
                        "Loading records",
                        "ثبتونه پورته کېږي"
                    ),
                    13f,
                    muted
                )
            )

        } else if (records.isEmpty()) {

            add(
                label(
                    t(
                        "No saved readings yet. Start a scan to record data.",
                        "تر اوسه معلومات نه دي ثبت شوي. د ثبت لپاره سکین پیل کړئ."
                    ),
                    13f,
                    muted
                )
            )

        } else {

            card(
                t("Saved signal", "ثبت شوی سیګنال"),
                cyan
            ) {

                addView(
                    SignalGraph {
                        records.asReversed().map { it.s }
                    },
                    LinearLayout.LayoutParams(
                        -1,
                        dp(140)
                    )
                )
            }

            add(
                label(
                    t(
                        "The graph and list show the latest 50 saved readings.",
                        "ګراف او لړلیک وروستۍ ۵۰ ثبت شوې لوستنې ښيي."
                    ),
                    12f,
                    muted
                )
            )

            records.forEach { r ->

                card(r.time) {

                    addView(
                        label(
                            "${t("Signal", "سیګنال")}: ${r.s}   " +
                                "${t("Noise", "شور")}: ${r.n}\n" +
                                "${t("Stability", "ثبات")}: ${r.st}   " +
                                "${t("Battery", "بېټرۍ")}: ${percent(r.b)}"
                        )
                    )
                }
            }
        }
    }

    private fun settingsPage() {

        card(t("Language", "ژبه")) {

            addView(
                button(
                    if (pashto) {
                        "انګلیسي ته بدلول"
                    } else {
                        "Switch to Pashto"
                    },
                    true
                ) {

                    pashto = !pashto

                    prefs.edit()
                        .putBoolean("pashto", pashto)
                        .apply()

                    render()
                }
            )
        }

        card(t("Sound alert", "غږیز خبرتیا")) {

            addView(
                button(
                    if (sound) {
                        t("Sound is on", "غږ فعال دی")
                    } else {
                        t("Sound is off", "غږ بند دی")
                    }
                ) {

                    sound = !sound

                    prefs.edit()
                        .putBoolean("sound", sound)
                        .apply()

                    render()
                }
            )
        }
    }

    private fun devicePage() {

        add(
            button(
                if (scanning) {
                    t("Searching", "لټون روان دی")
                } else {
                    t("Scan for devices", "وسیلې ولټوئ")
                },
                true
            ) {
                startScan()
            }
        )

        add(
            button(
                t("Disconnect", "اړیکه پرې کړئ")
            ) {
                disconnect()
            }
        )

        card(
            t("Available devices", "شته وسیلې"),
            cyan
        ) {

            if (devices.isEmpty()) {

                addView(
                    label(
                        t(
                            "No devices found yet.",
                            "تر اوسه وسیله نه ده موندل شوې."
                        ),
                        13f,
                        muted
                    )
                )
            }

            devices.values.forEach { d ->

                add(
                    button(
                        "${safeName(d)}\n${d.address}"
                    ) {
                        connect(d)
                    },
                    parent = this
                )
            }
        }

        card(t("Service UUID", "د خدمت UUID")) {

            addView(
                label(
                    SERVICE.toString().uppercase(Locale.US),
                    12f,
                    muted
                ).apply {
                    textDirection = View.TEXT_DIRECTION_LTR
                }
            )
        }
    }

    private fun calibrationPage() {

        note(
            "Observation only. No calibration command is sent and the ESP32-S3 is not changed.",
            "یوازې کتنه ده. د کالیبراسیون قومانده نه لېږل کېږي او ESP32-S3 نه بدلېږي."
        )

        tiles(
            listOf<Pair<String, () -> String>>(

                t("Noise now", "اوسنی شور") to {
                    num(noise)
                },

                t("Average noise", "د شور اوسط") to {
                    if (noiseSamples.isEmpty()) {
                        "--"
                    } else {
                        noiseSamples.average().toInt().toString()
                    }
                }
            )
        )

        add(
            button(
                t(
                    "Reset noise observation",
                    "د شور کتنه له سره پیل کړئ"
                )
            ) {
                noiseSamples.clear()
                refresh()
            }
        )

        telemetry()
    }

    // --------------------------------------------------
    // BLUETOOTH PERMISSIONS
    // --------------------------------------------------

    private fun hasPermissions(): Boolean {

        val needed =
            if (Build.VERSION.SDK_INT >= 31) {

                arrayOf(
                    Manifest.permission.BLUETOOTH_SCAN,
                    Manifest.permission.BLUETOOTH_CONNECT
                )

            } else {

                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION
                )
            }

        val missing = needed.filter {
            checkSelfPermission(it) !=
                PackageManager.PERMISSION_GRANTED
        }

        if (missing.isNotEmpty()) {

            requestPermissions(
                missing.toTypedArray(),
                REQ_BT
            )
        }

        return missing.isEmpty()
    }

    private val stopTask = Runnable {

        stopScan()

        if (page == "DEVICE") {
            render()
        }
    }

    @SuppressLint("MissingPermission")
    private fun startScan() {

        if (!hasPermissions()) return

        try {

            val adapter = btAdapter
                ?: return fail(
                    "Bluetooth is unavailable",
                    "بلوتوث شتون نه لري"
                )

            if (!adapter.isEnabled) {
                return fail(
                    "Please enable Bluetooth",
                    "بلوتوث فعال کړئ"
                )
            }

            stopScan()

            val s = adapter.bluetoothLeScanner
                ?: return fail(
                    "Bluetooth scanner is unavailable",
                    "د بلوتوث لټون شتون نه لري"
                )

            scanner = s

            devices.clear()
            error = null

            s.startScan(scanCallback)

            scanning = true

            ui.postDelayed(stopTask, 12000)

            render()

        } catch (e: Exception) {

            scanning = false

            fail(
                "Bluetooth scan failed",
                "د بلوتوث لټون ناکام شو"
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopScan() {

        ui.removeCallbacks(stopTask)

        if (!scanning) return

        try {
            scanner?.stopScan(scanCallback)
        } catch (_: Exception) {
        }

        scanning = false
    }

    private val scanCallback =
        object : ScanCallback() {

            override fun onScanResult(
                callbackType: Int,
                result: ScanResult
            ) {

                runOnUiThread {

                    val isNew =
                        devices.put(
                            result.device.address,
                            result.device
                        ) == null

                    if (isNew && page == "DEVICE") {
                        render()
                    }
                }
            }

            override fun onScanFailed(errorCode: Int) {

                runOnUiThread {

                    scanning = false

                    fail(
                        "Bluetooth scan failed: $errorCode",
                        "د بلوتوث لټون ناکام شو: $errorCode"
                    )
                }
            }
        }

    // --------------------------------------------------
    // BLUETOOTH CONNECTION
    // --------------------------------------------------

    private fun resetLink() {

        connected = false
        ready = false
        discovering = false
        scanActive = false

        rx = null
        pendingCommand = null

        signal = -1
        noise = -1
        stability = -1
        battery = -1

        lastPacket = 0
        lastSaved = 0

        samples.clear()
        noiseSamples.clear()

        buffer.setLength(0)
    }

    @SuppressLint("MissingPermission")
    private fun closeGatt() {

        val old = gatt

        gatt = null

        try {
            old?.disconnect()
        } catch (_: Exception) {
        }

        try {
            old?.close()
        } catch (_: Exception) {
        }

        resetLink()
    }

    private fun disconnect() {

        closeGatt()
        render()
    }

    @SuppressLint("MissingPermission")
    private fun connect(device: BluetoothDevice) {

        if (!hasPermissions()) return

        stopScan()
        closeGatt()

        error = null

        try {

            gatt = device.connectGatt(
                this,
                false,
                gattCallback,
                BluetoothDevice.TRANSPORT_LE
            )

            render()

        } catch (e: Exception) {

            fail(
                "Connection failed",
                "اړیکه ناکامه شوه"
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun discover(g: BluetoothGatt) {

        if (g !== gatt || discovering) return

        discovering = true

        try {

            val started = g.discoverServices()

            if (!started) {

                discovering = false

                fail(
                    "Service discovery could not start",
                    "د خدمتونو موندنه پیل نه شوه"
                )
            }

        } catch (e: Exception) {

            discovering = false

            fail(
                "Service discovery failed",
                "د خدمتونو موندنه ناکامه شوه"
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun subscribe(g: BluetoothGatt) {

        try {

            val service = g.getService(SERVICE)

            val write =
                service?.getCharacteristic(RX)

            val notify =
                service?.getCharacteristic(TX)

            if (write == null || notify == null) {

                return fail(
                    "Nordic UART UUIDs not found. Check ESP32 firmware.",
                    "د Nordic UART UUID ونه موندل شول. د ESP32 فرمویئر وګورئ."
                )
            }

            rx = write

            val notificationEnabled =
                g.setCharacteristicNotification(
                    notify,
                    true
                )

            if (!notificationEnabled) {

                return fail(
                    "Could not enable notifications",
                    "خبرتیاوې فعالې نه شوې"
                )
            }

            val desc = notify.getDescriptor(CCCD)
                ?: return fail(
                    "Notification descriptor not found",
                    "د خبرتیا Descriptor ونه موندل شو"
                )

            if (Build.VERSION.SDK_INT >= 33) {

                val result = g.writeDescriptor(
                    desc,
                    BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                )

                if (result != BluetoothStatusCodes.SUCCESS) {

                    fail(
                        "Notification setup failed",
                        "د خبرتیاوو تنظیم ناکام شو"
                    )
                }

            } else {

                @Suppress("DEPRECATION")
                desc.value =
                    BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE

                @Suppress("DEPRECATION")
                val started = g.writeDescriptor(desc)

                if (!started) {

                    fail(
                        "Notification setup failed",
                        "د خبرتیاوو تنظیم ناکام شو"
                    )
                }
            }

        } catch (e: Exception) {

            fail(
                "Notification setup failed",
                "د خبرتیاوو تنظیم ناکام شو"
            )
        }
    }

    private val gattCallback =
        object : BluetoothGattCallback() {

            @SuppressLint("MissingPermission")
            override fun onConnectionStateChange(
                g: BluetoothGatt,
                status: Int,
                newState: Int
            ) {

                runOnUiThread {

                    if (g !== gatt) return@runOnUiThread

                    if (
                        status == BluetoothGatt.GATT_SUCCESS &&
                        newState == BluetoothProfile.STATE_CONNECTED
                    ) {

                        connected = true
                        ready = false
                        discovering = false

                        try {

                            val requested = g.requestMtu(185)

                            if (!requested) {
                                discover(g)
                            }

                        } catch (e: Exception) {

                            discover(g)
                        }

                        render()

                    } else if (
                        newState == BluetoothProfile.STATE_DISCONNECTED ||
                        status != BluetoothGatt.GATT_SUCCESS
                    ) {

                        closeGatt()

                        if (status != BluetoothGatt.GATT_SUCCESS) {

                            error =
                                "Connection lost: $status" to
                                    "اړیکه پرې شوه: $status"
                        }

                        render()
                    }
                }
            }

            override fun onMtuChanged(
                g: BluetoothGatt,
                mtu: Int,
                status: Int
            ) {

                runOnUiThread {

                    if (g !== gatt) return@runOnUiThread

                    discover(g)
                }
            }

            override fun onServicesDiscovered(
                g: BluetoothGatt,
                status: Int
            ) {

                runOnUiThread {

                    if (g !== gatt) return@runOnUiThread

                    if (status == BluetoothGatt.GATT_SUCCESS) {

                        subscribe(g)

                    } else {

                        fail(
                            "Service discovery failed: $status",
                            "د خدمتونو موندنه ناکامه شوه: $status"
                        )
                    }
                }
            }

            override fun onDescriptorWrite(
                g: BluetoothGatt,
                descriptor: BluetoothGattDescriptor,
                status: Int
            ) {

                runOnUiThread {

                    if (g !== gatt) return@runOnUiThread

                    ready =
                        status == BluetoothGatt.GATT_SUCCESS

                    if (!ready) {

                        error =
                            "Notification setup failed: $status" to
                                "د خبرتیاوو تنظیم ناکام شو: $status"

                    } else {

                        error = null
                    }

                    render()
                }
            }

            override fun onCharacteristicWrite(
                g: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                status: Int
            ) {

                runOnUiThread {

                    if (g !== gatt) return@runOnUiThread

                    if (characteristic.uuid != RX) {
                        return@runOnUiThread
                    }

                    val command = pendingCommand

                    pendingCommand = null

                    if (status == BluetoothGatt.GATT_SUCCESS) {

                        when (command) {

                            "start" -> {
                                scanActive = true
                            }

                            "stop" -> {
                                scanActive = false
                            }
                        }

                        error = null

                    } else {

                        error =
                            "Command write failed: $status" to
                                "د قوماندې لیکل ناکام شول: $status"
                    }

                    refresh()
                }
            }

            @Deprecated("Used below Android 13")
            @Suppress("DEPRECATION")
            override fun onCharacteristicChanged(
                g: BluetoothGatt,
                c: BluetoothGattCharacteristic
            ) {

                if (c.uuid == TX) {
                    post(g, c.value ?: byteArrayOf())
                }
            }

            override fun onCharacteristicChanged(
                g: BluetoothGatt,
                c: BluetoothGattCharacteristic,
                value: ByteArray
            ) {

                if (c.uuid == TX) {
                    post(g, value)
                }
            }

            private fun post(
                g: BluetoothGatt,
                value: ByteArray
            ) {

                val copy = value.clone()

                runOnUiThread {

                    if (g === gatt) {
                        receive(copy)
                    }
                }
            }
        }

    // --------------------------------------------------
    // SENSOR DATA
    // --------------------------------------------------

    private fun receive(bytes: ByteArray) {

        buffer.append(
            String(bytes, Charsets.UTF_8)
        )

        while (true) {

            val end = buffer.indexOf("}")

            if (end < 0) break

            val start = buffer.lastIndexOf("{", end)

            if (start >= 0) {

                parsePacket(
                    buffer.substring(start, end + 1)
                )
            }

            buffer.delete(0, end + 1)
        }

        if (buffer.length > 8192) {
            buffer.setLength(0)
        }
    }

    private fun parsePacket(packet: String) {

        try {

            val j = JSONObject(packet)

            if (j.optString("type") != "sensor") {
                return
            }

            val s = j.optInt("signal", -1)
            val n = j.optInt("noise", -1)
            val st = j.optInt("stability", -1)
            val b = j.optInt("battery", -1)

            if (s < 0 || n < 0 || st < 0) {
                return
            }

            signal = s
            noise = n
            stability = st

            if (b in 0..100) {
                battery = b
            }

            packets++

            lastPacket =
                SystemClock.elapsedRealtime()

            samples.addLast(s)

            while (samples.size > 96) {
                samples.removeFirst()
            }

            noiseSamples.addLast(n)

            while (noiseSamples.size > 96) {
                noiseSamples.removeFirst()
            }

            if (scanActive) {

                if (
                    s > n + maxOf(5, (n * 0.2).toInt()) &&
                    st >= 70
                ) {
                    beep()
                }

                val now =
                    SystemClock.elapsedRealtime()

                if (now - lastSaved >= 1000) {

                    lastSaved = now

                    val savedBattery = battery

                    io.execute {

                        try {
                            db.save(
                                s,
                                n,
                                st,
                                savedBattery
                            )
                        } catch (_: Exception) {
                            // Database errors are ignored safely.
                        }
                    }
                }
            }

            refresh()

        } catch (_: Exception) {
            // Invalid packets are ignored.
        }
    }

    // --------------------------------------------------
    // SEND COMMANDS
    // --------------------------------------------------

    @SuppressLint("MissingPermission")
    private fun send(cmd: String): Boolean {

        val g = gatt
        val c = rx

        if (!ready || g == null || c == null) {

            Toast.makeText(
                this,
                t(
                    "Connect the ESP32-S3 first",
                    "لومړی ESP32-S3 وصل کړئ"
                ),
                Toast.LENGTH_SHORT
            ).show()

            return false
        }

        if (pendingCommand != null) {

            Toast.makeText(
                this,
                t(
                    "Please wait",
                    "لږ انتظار وکړئ"
                ),
                Toast.LENGTH_SHORT
            ).show()

            return false
        }

        val bytes =
            "{\"cmd\":\"$cmd\"}\n".toByteArray()

        return try {

            pendingCommand = cmd

            val accepted =
                if (Build.VERSION.SDK_INT >= 33) {

                    g.writeCharacteristic(
                        c,
                        bytes,
                        BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                    ) == BluetoothStatusCodes.SUCCESS

                } else {

                    @Suppress("DEPRECATION")
                    c.value = bytes

                    @Suppress("DEPRECATION")
                    c.writeType =
                        BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT

                    @Suppress("DEPRECATION")
                    g.writeCharacteristic(c)
                }

            if (!accepted) {

                pendingCommand = null

                fail(
                    "Command was not accepted",
                    "قومانده ونه منل شوه"
                )
            }

            accepted

        } catch (e: Exception) {

            pendingCommand = null

            fail(
                "Command sending failed",
                "د قوماندې لېږل ناکام شول"
            )

            false
        }
    }

    // --------------------------------------------------
    // SOUND ALERT
    // --------------------------------------------------

    private fun beep() {

        val now =
            SystemClock.elapsedRealtime()

        if (!sound || now - lastBeep < 900) {
            return
        }

        lastBeep = now

        try {

            (
                alarm ?: ToneGenerator(
                    AudioManager.STREAM_ALARM,
                    65
                ).also {
                    alarm = it
                }
            ).startTone(
                ToneGenerator.TONE_PROP_BEEP,
                120
            )

        } catch (_: Exception) {
        }
    }

    // --------------------------------------------------
    // HELPERS
    // --------------------------------------------------

    @SuppressLint("MissingPermission")
    private fun safeName(
        d: BluetoothDevice
    ): String {

        return try {
            d.name
        } catch (_: Exception) {
            null
        } ?: t("BLE device", "BLE وسیله")
    }

    private fun fail(
        en: String,
        ps: String
    ) {

        error = en to ps
        render()
    }

    // --------------------------------------------------
    // HISTORY
    // --------------------------------------------------

    private fun loadHistory() {

        history = null

        io.execute {

            val result =
                try {
                    db.readAll()
                } catch (_: Exception) {
                    null
                }

            runOnUiThread {

                if (isDestroyed) {
                    return@runOnUiThread
                }

                history = result ?: emptyList()

                if (result == null) {

                    error =
                        "History could not be read" to
                            "تاریخچه ونه لوستل شوه"
                }

                if (page == "HISTORY") {
                    render()
                }
            }
        }
    }

    // --------------------------------------------------
    // PERMISSION RESULT
    // --------------------------------------------------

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

        if (requestCode != REQ_BT) return

        if (
            grantResults.isNotEmpty() &&
            grantResults.all {
                it == PackageManager.PERMISSION_GRANTED
            }
        ) {

            AlertDialog.Builder(this)
                .setMessage(
                    t(
                        "Permission granted. Scan again.",
                        "اجازه ورکړل شوه. بیا لټون وکړئ."
                    )
                )
                .setPositiveButton(
                    t("OK", "سمه ده"),
                    null
                )
                .show()
                .window
                ?.decorView
                ?.layoutDirection =
                    if (pashto) {
                        View.LAYOUT_DIRECTION_RTL
                    } else {
                        View.LAYOUT_DIRECTION_LTR
                    }

        } else {

            fail(
                "Bluetooth permission denied",
                "د بلوتوث اجازه رد شوه"
            )
        }
    }

    // --------------------------------------------------
    // BACK NAVIGATION
    // --------------------------------------------------

    @Suppress("DEPRECATION")
    @Deprecated("Deprecated in Android")
    override fun onBackPressed() {

        if (page != "DASHBOARD") {
            open("DASHBOARD")
        } else {
            super.onBackPressed()
        }
    }

    // --------------------------------------------------
    // DESTROY
    // --------------------------------------------------

    override fun onDestroy() {

        ui.removeCallbacksAndMessages(null)

        stopScan()

        closeGatt()

        try {
            alarm?.release()
        } catch (_: Exception) {
        }

        if (dbDelegate.isInitialized()) {

            io.execute {
                try {
                    db.close()
                } catch (_: Exception) {
                }
            }
        }

        io.shutdown()

        super.onDestroy()
    }

    // --------------------------------------------------
    // CUSTOM DRAWING
    // --------------------------------------------------

    private fun pen(
        c: Int,
        widthPx: Float
    ) = Paint(Paint.ANTI_ALIAS_FLAG).apply {

        color = c
        strokeWidth = widthPx
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private inner class SignalGraph(
        private val values: () -> List<Int>
    ) : View(this@MainActivity) {

        private val line =
            pen(cyan, dp(2).toFloat())

        private val grid =
            pen(edge, 1f)

        private val words =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = muted
                textSize = dp(10).toFloat()
            }

        override fun onDraw(canvas: Canvas) {

            super.onDraw(canvas)

            val data = values()

            val left = dp(34).toFloat()
            val top = dp(8).toFloat()

            val w = width - left - dp(6)
            val h = height - top * 2

            val top5 = maxOf(
                10,
                data.maxOrNull() ?: 100
            )

            for (i in 0..4) {

                val y = top + h * i / 4

                canvas.drawLine(
                    left,
                    y,
                    left + w,
                    y,
                    grid
                )

                if (data.isNotEmpty()) {

                    canvas.drawText(
                        (top5 * (4 - i) / 4).toString(),
                        0f,
                        y + dp(3),
                        words
                    )
                }
            }

            for (i in 0..8) {

                canvas.drawLine(
                    left + w * i / 8,
                    top,
                    left + w * i / 8,
                    top + h,
                    grid
                )
            }

            if (data.isEmpty()) return

            val path = Path()

            var x = left
            var y = top

            data.forEachIndexed { i, v ->

                x =
                    left + w * i /
                        maxOf(1, data.size - 1)

                y =
                    top + h - h * v / top5

                if (i == 0) {
                    path.moveTo(x, y)
                } else {
                    path.lineTo(x, y)
                }
            }

            canvas.drawPath(path, line)

            canvas.drawCircle(
                x,
                y,
                dp(3).toFloat(),
                line
            )
        }
    }

    private inner class GroundGrid :
        View(this@MainActivity) {

        private val p =
            pen(green, dp(1).toFloat())

        override fun onDraw(canvas: Canvas) {

            super.onDraw(canvas)

            val w = width.toFloat()
            val h = height.toFloat()

            for (i in 0..8) {

                canvas.drawLine(
                    w * (.25f + i * .0625f),
                    h * .2f,
                    w * i / 8,
                    h * .9f,
                    p
                )

                val f =
                    (i / 8f) * (i / 8f)

                val inset =
                    w * .25f * (1 - f)

                val y =
                    h * (.2f + .7f * f)

                canvas.drawLine(
                    inset,
                    y,
                    w - inset,
                    y,
                    p
                )
            }
        }
    }

    private inner class Icon(
        private val key: String
    ) : View(this@MainActivity) {

        private val p = pen(
            if (key == "SCAN" || key == "DEVICE") {
                cyan
            } else {
                gold
            },
            1.6f
        )

        override fun onDraw(c: Canvas) {

            super.onDraw(c)

            c.scale(
                width / 24f,
                height / 24f
            )

            fun line(
                a: Float,
                b: Float,
                x: Float,
                y: Float
            ) {
                c.drawLine(a, b, x, y, p)
            }

            fun ring(
                x: Float,
                y: Float,
                r: Float
            ) {
                c.drawCircle(x, y, r, p)
            }

            fun poly(vararg v: Float) {

                for (i in 0 until v.size - 2 step 2) {

                    line(
                        v[i],
                        v[i + 1],
                        v[i + 2],
                        v[i + 3]
                    )
                }
            }

            when (key) {

                "DETECTOR" -> {

                    c.drawOval(
                        RectF(3f, 15f, 17f, 22f),
                        p
                    )

                    line(10f, 16f, 18f, 3f)
                    line(18f, 3f, 22f, 3f)
                }

                "SCAN" -> {

                    poly(
                        2f, 12f,
                        6f, 12f,
                        9f, 4f,
                        14f, 20f,
                        17f, 12f,
                        22f, 12f
                    )
                }

                "AI" -> {

                    poly(
                        7f, 7f,
                        17f, 7f,
                        17f, 17f,
                        7f, 17f,
                        7f, 7f
                    )

                    ring(12f, 12f, 2f)

                    for (v in listOf(9f, 15f)) {

                        line(v, 3f, v, 7f)
                        line(v, 17f, v, 21f)
                        line(3f, v, 7f, v)
                        line(17f, v, 21f, v)
                    }
                }

                "GROUND" -> {

                    poly(
                        12f, 3f,
                        21f, 8f,
                        12f, 13f,
                        3f, 8f,
                        12f, 3f
                    )

                    poly(
                        3f, 13f,
                        12f, 18f,
                        21f, 13f
                    )

                    poly(
                        3f, 17f,
                        12f, 22f,
                        21f, 17f
                    )
                }

                "MINERALS" -> {

                    poly(
                        7f, 4f,
                        17f, 4f,
                        22f, 10f,
                        12f, 21f,
                        2f, 10f,
                        7f, 4f
                    )

                    poly(
                        2f, 10f,
                        22f, 10f
                    )

                    poly(
                        7f, 4f,
                        12f, 21f,
                        17f, 4f
                    )
                }

                "HISTORY" -> {

                    ring(12f, 12f, 9f)

                    poly(
                        12f, 6f,
                        12f, 12f,
                        16f, 14f
                    )
                }

                "SETTINGS" -> {

                    for (
                        (i, x) in
                        listOf(8f, 16f, 10f).withIndex()
                    ) {

                        val y = 5f + i * 7

                        line(3f, y, 21f, y)
                        ring(x, y, 2.3f)
                    }
                }

                "DEVICE" -> {

                    poly(
                        6f, 7f,
                        18f, 17f,
                        12f, 22f,
                        12f, 2f,
                        18f, 7f,
                        6f, 17f
                    )
                }

                else -> {

                    ring(12f, 12f, 7f)
                    ring(12f, 12f, 2f)

                    line(12f, 1f, 12f, 7f)
                    line(12f, 17f, 12f, 23f)
                    line(1f, 12f, 7f, 12f)
                    line(17f, 12f, 23f, 12f)
                }
            }
        }
    }

    // --------------------------------------------------
    // SQLITE DATABASE
    // --------------------------------------------------

    private class HistoryDb(
        ctx: Context
    ) : SQLiteOpenHelper(
        ctx,
        "gold_detector_history.db",
        null,
        1
    ) {

        override fun onCreate(db: SQLiteDatabase) {

            db.execSQL(
                """
                CREATE TABLE scans(
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    time TEXT,
                    signal INTEGER,
                    noise INTEGER,
                    stability INTEGER,
                    battery INTEGER
                )
                """.trimIndent()
            )
        }

        override fun onUpgrade(
            db: SQLiteDatabase,
            oldVersion: Int,
            newVersion: Int
        ) {
        }

        fun save(
            s: Int,
            n: Int,
            st: Int,
            b: Int
        ) {

            val v = ContentValues().apply {

                put(
                    "time",
                    SimpleDateFormat(
                        "yyyy-MM-dd HH:mm:ss",
                        Locale.US
                    ).format(Date())
                )

                put("signal", s)
                put("noise", n)
                put("stability", st)
                put("battery", b)
            }

            writableDatabase.insert(
                "scans",
                null,
                v
            )
        }

        fun readAll(): List<Record> {

            val out = mutableListOf<Record>()

            readableDatabase.rawQuery(
                """
                SELECT time, signal, noise, stability, battery
                FROM scans
                ORDER BY id DESC
                LIMIT 50
                """.trimIndent(),
                null
            ).use { c ->

                while (c.moveToNext()) {

                    out.add(
                        Record(
                            c.getString(0),
                            c.getInt(1),
                            c.getInt(2),
                            c.getInt(3),
                            c.getInt(4)
                        )
                    )
                }
            }

            return out
        }
    }
}
