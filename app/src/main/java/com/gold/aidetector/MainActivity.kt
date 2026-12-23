package com.gold.aidetector

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.*

class MainActivity : Activity() {

    private val bg = Color.rgb(7, 12, 17)
    private val panel = Color.rgb(19, 28, 37)
    private val gold = Color.rgb(239, 190, 75)
    private val green = Color.rgb(54, 220, 157)
    private val muted = Color.rgb(155, 171, 185)

    private var pashto = false
    private var page = "home"
    private lateinit var root: LinearLayout
    private lateinit var content: LinearLayout

    private fun tr(en: String, ps: String): String =
        if (pashto) ps else en

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        showPage()
    }

    private fun dp(v: Int) =
        (v * resources.displayMetrics.density).toInt()

    private fun shape(color: Int, radius: Int = 18) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }

    private fun text(
        value: String,
        size: Float,
        color: Int = Color.WHITE,
        bold: Boolean = false
    ) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(null, Typeface.BOLD)
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun column() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
    }

    private fun addLabel(
        parent: LinearLayout,
        value: String,
        size: Float = 14f,
        color: Int = Color.WHITE,
        bold: Boolean = false
    ) {
        parent.addView(text(value, size, color, bold))
    }

    private fun space(parent: LinearLayout, h: Int = 12) {
        parent.addView(View(this),
            LinearLayout.LayoutParams(1, dp(h)))
    }

    private fun card(parent: LinearLayout): LinearLayout {
        val c = column().apply {
            background = shape(panel)
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        parent.addView(c,
            LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(13)
            })
        return c
    }

    private fun actionButton(
        parent: LinearLayout,
        title: String,
        action: () -> Unit
    ) {
        val b = Button(this).apply {
            text = title
            isAllCaps = false
            textSize = 14f
            setTextColor(Color.rgb(20, 25, 28))
            background = shape(gold, 14)
            setOnClickListener { action() }
        }
        parent.addView(b,
            LinearLayout.LayoutParams(-1, dp(49)).apply {
                topMargin = dp(8)
            })
    }

    private fun showPage() {
        root = column().apply { setBackgroundColor(bg) }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(17), dp(18), dp(17))
        }

        val brand = column()
        addLabel(brand, "GOLD AI DETECTOR", 19f, gold, true)
        addLabel(brand, "INTELLIGENT MINERAL SYSTEM", 9f, muted)

        header.addView(brand,
            LinearLayout.LayoutParams(0, -2, 1f))

        val language = Button(this).apply {
            text = if (pashto) "English" else "پښتو"
            isAllCaps = false
            setTextColor(gold)
            background = shape(panel)
            setOnClickListener {
                pashto = !pashto
                showPage()
            }
        }
        header.addView(language)
        root.addView(header)

        val scroll = ScrollView(this)
        content = column().apply {
            setPadding(dp(17), dp(12), dp(17), dp(15))
        }
        scroll.addView(content)
        root.addView(scroll,
            LinearLayout.LayoutParams(-1, 0, 1f))

        when (page) {
            "home" -> home()
            "scan" -> scan()
            "minerals" -> minerals()
            "analysis" -> analysis()
            "history" -> history()
            "settings" -> settings()
        }

        root.addView(bottomNavigation())
        setContentView(root)
    }

    private fun home() {
        addLabel(content,
            tr("INTELLIGENT DETECTION PLATFORM",
                "د هوښیار کشف سیسټم"),
            11f, green, true)

        space(content, 7)

        addLabel(content,
            tr("Explore the underground.",
                "د ځمکې لاندې نړۍ وڅېړه"),
            25f, Color.WHITE, true)

        space(content, 15)

        val hero = card(content)
        addLabel(hero, "✦  GOLD AI SYSTEM", 12f, gold, true)
        space(hero, 10)
        addLabel(hero,
            tr("Advanced Mineral Intelligence",
                "د منرالونو پرمختللی هوښیار سیستم"),
            20f, Color.WHITE, true)

        space(hero, 7)
        addLabel(hero,
            tr("AI analysis platform • Hardware connection ready for future development",
                "د AI تحلیل سیستم • د راتلونکي هارډویر اتصال ته چمتو جوړښت"),
            13f, muted)

        space(hero, 12)
        actionButton(hero,
            tr("OPEN LIVE SCAN", "ژوندی سکین پیل کړه")) {
            page = "scan"
            showPage()
        }

        val status = card(content)
        addLabel(status,
            tr("SYSTEM STATUS", "د سیستم حالت"),
            12f, gold, true)
        space(status, 10)

        addLabel(status,
            tr("● Software: Active", "● سافټویر: فعال"),
            14f, green)
        addLabel(status,
            tr("● ESP32: Not connected", "● ESP32: نه دی نښلول شوی"),
            14f, muted)
        addLabel(status,
            tr("● Coil: Not connected", "● کویل: نه دی نښلول شوی"),
            14f, muted)
        addLabel(status,
            tr("● AI model: Development stage",
                "● د AI ماډل: د جوړېدو په پړاو کې"),
            14f, muted)

        val features = card(content)
        addLabel(features,
            tr("INTELLIGENCE MODULES", "هوښیارې برخې"),
            12f, gold, true)
        space(features, 8)

        addLabel(features, "◈  AI Mineral Identification", 14f)
        addLabel(features, "◈  Ground Intelligence", 14f)
        addLabel(features, "◈  Depth & Size Estimation", 14f)
        addLabel(features, "◈  3D Underground Mapping", 14f)
        addLabel(features, "◈  Signal Intelligence", 14f)

        val note = card(content)
        addLabel(note,
            tr("IMPORTANT NOTICE", "مهمه یادونه"),
            12f, gold, true)
        addLabel(note,
            tr("This is a software development version. Real mineral detection requires compatible hardware and tested sensor data.",
                "دا د سافټویر د جوړولو نسخه ده. د منرالونو حقیقي کشف مناسبو هارډویر او ازمویل شویو سنسر معلوماتو ته اړتیا لري."),
            12f, muted)
    }

    private fun scan() {
        addLabel(content, "LIVE SCAN  /  ژوندی سکین",
            13f, green, true)
        space(content, 8)
        addLabel(content,
            tr("Signal monitoring", "د سیګنال څارنه"),
            24f, Color.WHITE, true)

        val c = card(content)
        addLabel(c,
            tr("SIGNAL STRENGTH", "د سیګنال قوت"),
            12f, gold, true)
        space(c, 12)

        addLabel(c, "DEMO SIGNAL", 27f, green, true)
        addLabel(c,
            tr("No real sensor data", "حقیقي سنسر معلومات نشته"),
            12f, muted)

        space(c, 14)
        val bar = View(this).apply {
            background = shape(green, 8)
        }
        c.addView(bar,
            LinearLayout.LayoutParams(-1, dp(9)))

        space(c, 12)
        addLabel(c,
            tr("Signal graph will display real readings after hardware integration.",
                "ګراف به د هارډویر له نښلولو وروسته حقیقي معلومات ښکاره کړي."),
            12f, muted)

        val info = card(content)
        addLabel(info, "SCAN PARAMETERS", 12f, gold, true)
        addLabel(info, "Mode: PI / Pulse Induction", 14f)
        addLabel(info, "Controller: ESP32-S3", 14f)
        addLabel(info, "Coil: Pending connection", 14f)
    }

    private fun minerals() {
        addLabel(content,
            tr("MINERAL INTELLIGENCE", "د منرالونو هوښیار تحلیل"),
            13f, green, true)
        space(content, 8)
        addLabel(content,
            tr("Mineral Library", "د منرالونو کتابتون"),
            24f, Color.WHITE, true)

        val items = listOf(
            "Gold / سره زر",
            "Silver / سپین زر",
            "Copper / مس",
            "Iron / اوسپنه",
            "Aluminium / المونیم",
            "Quartz / کوارتز",
            "Magnetite / مقناطیسي ډبره",
            "Pyrite / پایرایټ",
            "Calcite / کلسایټ",
            "Other Minerals / نور منرالونه"
        )

        for (item in items) {
            val c = card(content)
            addLabel(c, "◈  $item", 15f, gold, true)
            addLabel(c,
                tr("Identification module: Planned",
                    "د پېژندنې برخه: پلان شوې"),
                12f, muted)
        }

        addLabel(content,
            tr("Mineral identification requires validated sensor measurements and a trained AI model.",
                "د منرالونو پېژندنه ازمویل شویو سنسر معلوماتو او روزل شوي AI ماډل ته اړتیا لري."),
            12f, muted)
    }

    private fun analysis() {
        addLabel(content, "AI ANALYSIS", 13f, green, true)
        space(content, 8)
        addLabel(content,
            tr("Intelligent interpretation",
                "هوښیار تحلیل"),
            24f, Color.WHITE, true)

        val modules = listOf(
            "Target Classification",
            "Signal Pattern Analysis",
            "Ground Mineral Analysis",
            "Depth Estimation",
            "Size Estimation",
            "3D Ground Mapping"
        )

        for (item in modules) {
            val c = card(content)
            addLabel(c, "◈  $item", 15f, gold, true)
            addLabel(c,
                tr("Under development",
                    "د جوړېدو په حال کې"),
                12f, muted)
        }
    }

    private fun history() {
        addLabel(content, "SCAN HISTORY", 13f, green, true)
        space(content, 8)
        addLabel(content,
            tr("Saved sessions", "خوندي شوي سکینونه"),
            24f, Color.WHITE, true)

        val c = card(content)
        addLabel(c,
            tr("No saved scans yet",
                "تر اوسه سکینونه نه دي خوندي شوي"),
            17f, gold, true)
        addLabel(c,
            tr("Scan storage will be added in a future version.",
                "د سکینونو د خوندي کولو برخه به په راتلونکې نسخه کې اضافه شي."),
            13f, muted)
    }

    private fun settings() {
        addLabel(content, "SYSTEM SETTINGS", 13f, green, true)
        space(content, 8)
        addLabel(content,
            tr("Preferences", "تنظیمات"),
            24f, Color.WHITE, true)

        val c = card(content)
        addLabel(c, "LANGUAGE / ژبه", 14f, gold, true)
        addLabel(c,
            tr("English selected", "پښتو ټاکل شوې"),
            14f, muted)

        actionButton(c,
            tr("Switch language", "ژبه بدله کړه")) {
            pashto = !pashto
            showPage()
        }

        val about = card(content)
        addLabel(about, "GOLD AI DETECTOR", 17f, gold, true)
        addLabel(about, "Version 2.0 Development", 13f)
        addLabel(about,
            "ESP32-S3 • PI • AI Mineral Intelligence",
            12f, muted)
    }

    private fun bottomNavigation(): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = shape(panel)
            setPadding(dp(3), dp(7), dp(3), dp(7))
        }

        val items = listOf(
            Triple("home", "Home", "کور"),
            Triple("scan", "Scan", "سکین"),
            Triple("minerals", "Minerals", "منرالونه"),
            Triple("analysis", "AI", "AI"),
            Triple("history", "History", "تاریخچه"),
            Triple("settings", "Settings", "تنظیمات")
        )

        for ((key, en, ps) in items) {
            val label = text(
                if (pashto) ps else en,
                10f,
                if (page == key) gold else muted,
                page == key
            ).apply {
                gravity = Gravity.CENTER
                setPadding(dp(2), dp(12), dp(2), dp(12))
                setOnClickListener {
                    page = key
                    showPage()
                }
            }

            bar.addView(label,
                LinearLayout.LayoutParams(0, -2, 1f))
        }
        return bar
    }
}
