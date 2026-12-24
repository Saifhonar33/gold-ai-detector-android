
private fun homePage() {
    heading(
        tr("AFGHAN GOLD CONTROL CENTER", "د افغان ګولډ کنټرول مرکز"),
        tr("Professional PI Mineral Detection System",
            "د PI منرالونو مسلکي کشف سیستم")
    )

    // 01 - SYSTEM STATUS
    val system = card()
    addText(system, "01  •  SYSTEM STATUS", 13f, gold, true)
    gap(system, 12)

    val statusRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    val statusBox = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
    }

    addText(
        statusBox,
        if (connected) "CONNECTED" else "STANDBY",
        21f,
        if (connected) green else gold,
        true
    )
    addText(
        statusBox,
        if (scanning) "BLE SCANNING ACTIVE"
        else "ESP32-S3 DETECTOR",
        10f,
        muted
    )

    statusRow.addView(
        statusBox,
        LinearLayout.LayoutParams(0, -2, 1f)
    )

    val batteryBox = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
    }
    addText(batteryBox, "BATTERY", 10f, muted, true)
    addText(batteryBox, "-- %", 20f, gold, true)
    statusRow.addView(batteryBox)

    system.addView(statusRow)
    gap(system, 12)
    addText(system, "Controller: ESP32-S3", 11f, white)
    addText(system, "Communication: Bluetooth LE", 11f, muted)
    addText(system, "Sensor health: Awaiting hardware", 11f, muted)
    content.addView(system)
    gap(content, 12)

    // 02 - LIVE MONITOR
    val monitor = card()
    addText(monitor, "02  •  LIVE SIGNAL MONITOR", 13f, gold, true)
    gap(monitor, 12)

    monitor.addView(
        SignalGraph(this),
        LinearLayout.LayoutParams(-1, 145.dp())
    )

    gap(monitor, 10)
    addText(monitor, "SIGNAL STRENGTH       --", 11f, white, true)
    addText(monitor, "NOISE LEVEL              --", 11f, muted)
    addText(monitor, "SIGNAL STABILITY       --", 11f, muted)
    gap(monitor, 6)
    addText(
        monitor,
        "DEMO WAVEFORM • LIVE SENSOR DATA PENDING",
        9f,
        gold
    )
    content.addView(monitor)
    gap(content, 12)

    // 03 - TARGET INTELLIGENCE
    val target = card()
    addText(target, "03  •  TARGET INTELLIGENCE", 13f, gold, true)
    gap(target, 12)

    val row1 = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
    }
    metric(row1, "METAL TYPE", "--", "Awaiting analysis")
    metric(row1, "DEPTH", "--", "Not calibrated")
    target.addView(row1)
    gap(target, 8)

    val row2 = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
    }
    metric(row2, "TARGET SIZE", "--", "No measurement")
    metric(row2, "AI CONFIDENCE", "--", "Model pending")
    target.addView(row2)
    gap(target, 10)

    addText(
        target,
        "AI identification requires real sensor readings and a trained model.",
        10f,
        muted
    )
    content.addView(target)
    gap(content, 12)

    // 04 - 3D GROUND SCAN
    val ground = card()
    addText(ground, "04  •  3D GROUND VISUALIZATION", 13f, gold, true)
    gap(ground, 12)

    ground.addView(
        GroundView(this),
        LinearLayout.LayoutParams(-1, 210.dp())
    )

    gap(ground, 8)
    addText(
        ground,
        "ILLUSTRATIVE 3D VIEW • REAL SCAN DATA PENDING",
        9f,
        muted
    )
    content.addView(ground)
    gap(content, 12)

    // 05 - DETECTOR CONTROL CENTER
    val controls = card()
    addText(controls, "05  •  DETECTOR CONTROL CENTER", 13f, gold, true)
    gap(controls, 12)

    button(controls, "START SCAN", gold) {
        requestBlePermission()
    }
    gap(controls, 8)

    button(controls, "STOP SCAN", red) {
        stopScan()
        toast("Scan stopped")
    }
    gap(controls, 12)

    addText(controls, "DETECTOR MODE", 11f, muted, true)
    gap(controls, 5)
    addText(controls, "PI PULSE INDUCTION • PLANNED", 13f, white, true)
    gap(controls, 12)

    val sensitivityLabel = TextView(this).apply {
        text = "SENSITIVITY: 65%"
        textSize = 12f
        setTextColor(gold)
        typeface = Typeface.DEFAULT_BOLD
    }
    controls.addView(sensitivityLabel)

    val sensitivityBar = SeekBar(this).apply {
        max = 100
        progress = 65
        isEnabled = true
        setOnSeekBarChangeListener(object :
            SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(
                seekBar: SeekBar?,
                progress: Int,
                fromUser: Boolean
            ) {
                sensitivityLabel.text = "SENSITIVITY: $progress%"
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                toast("Sensitivity is a UI setting; hardware control pending")
            }
        })
    }
    controls.addView(sensitivityBar)

    gap(controls, 8)
    button(controls, "CALIBRATION", panel2) {
        toast("Calibration requires connected sensor hardware")
    }

    content.addView(controls)
    gap(content, 12)

    // 06 - SCAN HISTORY
    val records = card()
    addText(records, "06  •  SCAN HISTORY & REPORTS", 13f, gold, true)
    gap(records, 10)

    if (history.isEmpty()) {
        addText(records, "NO SCAN RECORDS", 14f, white, true)
        gap(records, 5)
        addText(
            records,
            "Real detector measurements will appear here.",
            11f,
            muted
        )
    } else {
        history.takeLast(3).asReversed().forEach {
            addText(records, "•  $it", 12f, white)
            gap(records, 7)
        }
    }

    button(records, "OPEN FULL HISTORY", panel2) {
        page = "History"
        render()
    }

    content.addView(records)
    gap(content, 12)

    // 07 - SYSTEM INFORMATION
    val info = card()
    addText(info, "07  •  SYSTEM INFORMATION", 13f, gold, true)
    gap(info, 8)
    addText(info, "Application: AFGHAN GOLD AI DETECTOR", 11f, white)
    addText(info, "Controller: ESP32-S3 DevKitC", 11f, muted)
    addText(info, "Detection: PI architecture (planned)", 11f, muted)
    addText(info, "Coil: External search coil (planned)", 11f, muted)
    addText(info, "AI engine: Not installed yet", 11f, muted)
    content.addView(info)
}
