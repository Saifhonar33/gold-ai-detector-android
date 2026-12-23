package com.gold.aidetector

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.os.Handler
import android.os.Looper
import kotlin.random.Random

class MainActivity : Activity() {

    private val bg = Color.rgb(7, 15, 17)
    private val panel = Color.rgb(17, 29, 31)
    private val panel2 = Color.rgb(23, 39, 40)
    private val gold = Color.rgb(242, 190, 75)
    private val mint = Color.rgb(72, 220, 167)
    private val muted = Color.rgb(151, 170, 169)

    private lateinit var root: LinearLayout
    private lateinit var content: LinearLayout

    private var current = "Home"
    private var scanning = false
    private val handler = Handler(Looper.getMainLooper())
    private var scanValue = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        showPage("Home")
    }

    private fun dp(v: Int): Int =
        (v * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radius: Int = 18): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }

    private fun text(
        value: String,
        size: Float,
        color: Int = Color.WHITE,
        bold: Boolean = false
    ): TextView =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER_VERTICAL
        }

    private fun column() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
    }

    private fun row() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun addSpace(parent: LinearLayout, height: Int = 12) {
        parent.addView(View(this), LinearLayout.LayoutParams(1, dp(height)))
    }

    private fun card(
        parent: LinearLayout,
        padding: Int = 16
    ): LinearLayout {
        val c = column().apply {
            background = rounded(panel)
            setPadding(dp(padding), dp(padding), dp(padding), dp(padding))
        }

        parent.addView(
            c,
            LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(12)
            }
        )
        return c
    }

    private fun label(
        parent: LinearLayout,
        value: String,
        size: Float = 14f,
        color: Int = muted,
        bold: Boolean = false
    ) {
        parent.addView(text(value, size, color, bold))
    }

    private fun button(
        parent: LinearLayout,
        title: String,
        color: Int = gold,
        action: () -> Unit
    ) {
        val b = Button(this).apply {
            text = title
            textSize = 14f
            isAllCaps = false
            setTextColor(
                if (color == gold) Color.rgb(20, 24, 20)
                else Color.WHITE
            )
            background = rounded(color, 14)
            setOnClickListener { action() }
        }

        parent.addView(
            b,
            LinearLayout.LayoutParams(-1, dp(50)).apply {
                topMargin = dp(8)
            }
        )
    }

    private fun showPage(page: String) {
        current = page

        root = column().apply {
            setBackgroundColor(bg)
        }

        val header = row().apply {
            setPadding(dp(20), dp(16), dp(20), dp(12))
        }

        val brand = column()
        label(brand, "GOLD AI DETECTOR", 17f, gold, true)
        label(brand, "SMART DETECTION SYSTEM", 10f, muted)

        header.addView(
            brand,
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        val demo = text("DEMO", 11f, mint, true).apply {
            background = rounded(panel2, 20)
            setPadding(dp(12), dp(7), dp(12), dp(7))
        }

        header.addView(demo)
        root.addView(header)

        val scroll = ScrollView(this)

        content = column().apply {
            setPadding(dp(18), dp(8), dp(18), dp(12))
        }

        scroll.addView(content)

        root.addView(
            scroll,
            LinearLayout.LayoutParams(-1, 0, 1f)
        )

        when (page) {
            "Home" -> home()
            "Scan" -> scan()
            "AI Analysis" -> analysis()
            "Ground" -> ground()
            "History" -> history()
            "Learn" -> learn()
            "Settings" -> settings()
        }

        root.addView(bottomNav())
        setContentView(root)
    }

    private fun home() {
        label(content, "Welcome back", 13f, muted)
        label(content, "Explore what lies beneath.", 24f, Color.WHITE, true)

        addSpace(content, 14)

        val hero = card(content, 20)
        label(hero, "FIELD STATUS", 11f, mint, true)
        addSpace(hero, 8)
        label(hero, "Detector ready", 22f, Color.WHITE, true)

        label(
            hero,
            "Demo simulation is active. Connect compatible hardware for real readings.",
            13f,
            muted
        )

        button(hero, "Start a scan") {
            showPage("Scan")
        }

        val stats = card(content)
        label(stats, "SYSTEM OVERVIEW", 12f, muted, true)
        addSpace(stats, 10)
        label(stats, "Coil status       Not connected", 14f)
        label(stats, "Detection mode    All metals", 14f)
        label(stats, "Battery            Not available", 14f)

        val quick = card(content)
        label(quick, "QUICK ACCESS", 12f, muted, true)

        button(quick, "AI Analysis", panel2) {
            showPage("AI Analysis")
        }

        button(quick, "Ground Analysis", panel2) {
            showPage("Ground")
        }

        button(quick, "Learning Center", panel2) {
            showPage("Learn")
        }

        label(
            content,
            "Note: This version is a software demo and does not detect gold by itself.",
            12f,
            muted
        )
    }

    private fun scan() {
        label(content, "LIVE SCAN", 12f, mint, true)
        label(content, "Ground scanning", 24f, Color.WHITE, true)

        addSpace(content, 12)

        val c = card(content, 20)

        label(c, "SIGNAL STRENGTH", 12f, muted, true)
        addSpace(c, 8)

        label(
            c,
            if (scanning) "$scanValue%" else "--",
            42f,
            gold,
            true
        )

        label(
            c,
            if (scanning) "Simulated signal • Demo only"
            else "Ready to begin",
            13f,
            muted
        )

        button(c, if (scanning) "Stop scan" else "Start demo scan") {
            scanning = !scanning

            if (scanning) {
                runScanTick()
            }

            showPage("Scan")
        }

        val info = card(content)

        label(info, "SCAN PARAMETERS", 12f, muted, true)
        label(info, "Mode: All metals", 14f)
        label(info, "Sensitivity: 7 / 10", 14f)
        label(info, "Ground balance: Auto", 14f)
        label(info, "Coil: Not connected", 14f)

        label(
            content,
            "Readings are randomly simulated for interface testing. They are not measurements from the ground.",
            12f,
            muted
        )
    }

    private fun runScanTick() {
        if (!scanning) return

        scanValue = Random.nextInt(8, 96)

        handler.postDelayed({
            if (scanning && current == "Scan") {
                showPage("Scan")
                runScanTick()
            }
        }, 1200)
    }

    private fun analysis() {
        label(content, "AI ANALYSIS", 12f, mint, true)
        label(content, "Signal interpretation", 24f, Color.WHITE, true)

        val c = card(content)

        label(c, "NO SCAN DATA", 18f, gold, true)

        label(
            c,
            "Start a demo scan to create sample signal data. AI analysis in this version is an educational placeholder.",
            14f,
            muted
        )

        button(c, "Open scanner") {
            showPage("Scan")
        }

        val c2 = card(content)

        label(c2, "ANALYSIS MODULES", 12f, muted, true)
        label(c2, "• Signal pattern overview", 14f)
        label(c2, "• Target classification concept", 14f)
        label(c2, "• Noise and ground response", 14f)
    }

    private fun ground() {
        label(content, "GROUND ANALYSIS", 12f, mint, true)
        label(content, "Soil information", 24f, Color.WHITE, true)

        val c = card(content)

        label(c, "GROUND BALANCE", 12f, muted, true)
        label(c, "Automatic • Demo", 21f, gold, true)

        label(
            c,
            "Real ground balancing requires readings from a compatible detector coil and sensor circuit.",
            13f,
            muted
        )

        button(c, "Run demo balance") {
            Toast.makeText(
                this,
                "Demo balance complete — no sensor connected",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun history() {
        label(content, "SCAN HISTORY", 12f, mint, true)
        label(content, "Recent activity", 24f, Color.WHITE, true)

        val c = card(content)

        label(c, "No saved scans yet", 18f, gold, true)

        label(
            c,
            "Your saved scan sessions will appear here when history storage is added.",
            13f,
            muted
        )
    }

    private fun learn() {
        label(content, "LEARNING CENTER", 12f, mint, true)
        label(content, "Learn the basics", 24f, Color.WHITE, true)

        listCard(
            "How metal detectors work",
            "A detector electronics circuit senses changes in an electromagnetic field."
        )

        listCard(
            "Pulse Induction (PI)",
            "PI detectors transmit short magnetic pulses and listen for the response."
        )

        listCard(
            "Coils and sensitivity",
            "Coil geometry, winding, shielding and settings affect detector performance."
        )

        listCard(
            "Ground balance",
            "Ground balance helps reduce responses caused by mineralized soil."
        )

        listCard(
            "Safety and accuracy",
            "Always verify targets with a real detector and suitable field tests."
        )
    }

    private fun listCard(title: String, body: String) {
        val c = card(content)

        label(c, title, 16f, gold, true)
        addSpace(c, 5)
        label(c, body, 13f, muted)
    }

    private fun settings() {
        label(content, "SETTINGS", 12f, mint, true)
        label(content, "Application preferences", 24f, Color.WHITE, true)

        val c = card(content)

        label(c, "DETECTION MODE", 12f, muted, true)
        label(c, "All metals (demo)", 16f)

        addSpace(c, 10)

        label(c, "SENSITIVITY", 12f, muted, true)
        label(c, "7 / 10 (demo)", 16f)

        addSpace(c, 10)

        label(c, "HARDWARE CONNECTION", 12f, muted, true)
        label(c, "Not connected", 16f, gold, true)

        val about = card(content)

        label(about, "ABOUT THIS APP", 12f, muted, true)
        label(about, "GOLD AI DETECTOR • Version 1.0.0", 14f)

        label(
            about,
            "This app currently provides an offline interface demo. It does not claim to identify or locate real gold.",
            13f,
            muted
        )
    }

    private fun bottomNav(): View {
        val items = listOf(
            "Home",
            "Scan",
            "AI Analysis",
            "History",
            "Settings"
        )

        val bar = row().apply {
            background = rounded(panel)
            setPadding(dp(4), dp(7), dp(4), dp(7))
        }

        items.forEach { item ->

            val t = text(
                item,
                10f,
                if (current == item) gold else muted,
                current == item
            ).apply {
                gravity = Gravity.CENTER
                setPadding(dp(2), dp(10), dp(2), dp(10))
                setOnClickListener {
                    showPage(item)
                }
            }

            bar.addView(
                t,
                LinearLayout.LayoutParams(0, -2, 1f)
            )
        }

        return bar.apply {
            setPadding(dp(6), dp(4), dp(6), dp(8))
        }
    }
}
