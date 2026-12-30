package com.gold.aidetector

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.*
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : Activity() {
    companion object {
        private val SERVICE = UUID.fromString("6E400001-B5A3-F393-E0A9-E50E24DCCA9E")
        private val RX = UUID.fromString("6E400002-B5A3-F393-E0A9-E50E24DCCA9E")
        private val TX = UUID.fromString("6E400003-B5A3-F393-E0A9-E50E24DCCA9E")
        private val CCCD = UUID.fromString("00002902-0000-1000-8000-00805F9B34FB")
        private const val REQ_BT = 701
    }

    private val bg = Color.rgb(13,16,19)
    private val panel = Color.rgb(27,32,37)
    private val panel2 = Color.rgb(36,42,48)
    private val white = Color.rgb(229,233,236)
    private val cyan = Color.rgb(83,190,210)
    private val gold = Color.rgb(190,166,125)
    private val muted = Color.rgb(145,155,163)
    private val green = Color.rgb(105,177,139)
    private val red = Color.rgb(202,112,105)

    private lateinit var root: LinearLayout
    private lateinit var body: LinearLayout
    private var pashto = false
    private var page = "DASHBOARD"
    private var gatt: BluetoothGatt? = null
    private var scanner: BluetoothLeScanner? = null
    private var scanning = false
    private var connected = false
    private var notificationsReady = false
    private var rx: BluetoothGattCharacteristic? = null
    private var tx: BluetoothGattCharacteristic? = null
    private var scanActive = false
    private var signal = -1
    private var noise = -1
    private var stability = -1
    private var battery = -1
    private var packets = 0
    private var error = ""
    private val buffer = StringBuilder()
    private val samples = ArrayDeque<Int>()
    private val devices = LinkedHashMap<String, BluetoothDevice>()
    private var graph: SignalGraph? = null
    private var signalLabel: TextView? = null
    private var statusLabel: TextView? = null
    private var alarm: ToneGenerator? = null
    private var lastBeep = 0L
    private val dbDelegate = lazy { HistoryDb(this) }
    private val db by dbDelegate
    private val btManager by lazy { getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager }
    private val btAdapter: BluetoothAdapter? get() = btManager.adapter

    private fun t(en: String, ps: String) = if (pashto) ps else en
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        render()
    }

    private fun shape(color: Int, stroke: Int = Color.TRANSPARENT): GradientDrawable = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(13).toFloat(); setStroke(dp(1), stroke)
    }

    private fun text(value: String, size: Float = 13f, color: Int = white, bold: Boolean = false): TextView = TextView(this).apply {
        text = value; textSize = size; setTextColor(color); if (bold) typeface = Typeface.DEFAULT_BOLD
        setPadding(dp(2), dp(3), dp(2), dp(3)); textDirection = if (pashto) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
        gravity = if (pashto) Gravity.RIGHT else Gravity.LEFT
    }

    private fun button(value: String, primary: Boolean = false, action: () -> Unit): Button = Button(this).apply {
        text = value; textSize = 11f; isAllCaps = false; minHeight = dp(44); setPadding(dp(8),0,dp(8),0)
        setTextColor(if (primary) bg else white); background = shape(if (primary) cyan else panel2, if (primary) cyan else cyan)
        setOnClickListener { action() }
    }

    private fun render() {
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(bg); layoutDirection = if (pashto) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR }
        val header = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18),dp(13),dp(18),dp(10)) }
        header.addView(text("AFGHAN GOLD",21f,white,true))
        header.addView(text("AI DETECTOR  /  TITANIUM PREMIUM",10f,cyan,true))
        statusLabel = text(if (connected) t("CONNECTED • ESP32-S3","وصل • ESP32-S3") else t("DISCONNECTED • ESP32-S3","نه دی وصل • ESP32-S3"),10f,if (connected) green else muted)
        header.addView(statusLabel)
        root.addView(header)
        val scroll = ScrollView(this).apply { isFillViewport = true }
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(15),dp(10),dp(15),dp(25)); layoutDirection = if (pashto) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR }
        scroll.addView(body); root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f)); setContentView(root)
        if (page == "DASHBOARD") dashboard() else {
            add(button(t("← BACK TO DASHBOARD","← ډشبورډ ته ستنېدل"),true) { page="DASHBOARD"; render() })
            when(page) {
                "DETECTOR" -> detectorPage()
                "SCAN" -> scanPage()
                "AI" -> aiPage()
                "GROUND" -> groundPage()
                "MINERALS" -> mineralsPage()
                "HISTORY" -> historyPage()
                "SETTINGS" -> settingsPage()
                "DEVICE" -> devicePage()
                "CALIBRATION" -> calibrationPage()
            }
        }
        statusLabel?.text = if (connected) t("CONNECTED • ESP32-S3 • ${if (notificationsReady) "DATA READY" else "SETTING UP UART"}","وصل • ESP32-S3 • ${if (notificationsReady) "معلومات چمتو دي" else "UART چمتو کېږي"}") else t("DISCONNECTED • ESP32-S3","نه دی وصل • ESP32-S3")
    }

    private fun add(v: View, height: Int = -2) { body.addView(v,LinearLayout.LayoutParams(-1,height).apply { bottomMargin=dp(9) }) }
    private fun card(title: String, subtitle: String = "", block: LinearLayout.() -> Unit) {
        val box=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(14),dp(12),dp(14),dp(14)); background=shape(panel,Color.rgb(65,74,81)) }
        box.addView(text(title,12f,cyan,true)); if(subtitle.isNotBlank()) box.addView(text(subtitle,10f,muted))
        box.block(); add(box)
    }
    private fun dashboard() {
        card(t("LIVE SIGNAL GRAPH","ژوندی سیګنال ګراف"),t("REAL ESP32-S3 SENSOR DATA ONLY","یوازې د ESP32-S3 حقیقي سنسر معلومات")) {
            graph=SignalGraph(this@MainActivity).also { it.setSamples(samples.toList()) }
            addView(graph,LinearLayout.LayoutParams(-1,dp(145)))
            signalLabel=text(signalText(),10f,muted); addView(signalLabel)
        }
        card(t("DETECTOR MODULES","د کشف وسیلې برخې"),t("NINE SYSTEM MODULES","د سیستم نهه برخې")) {
            val items=listOf(
                Triple("DETECTOR", "DETECTOR", "کشف"), Triple("LIVE SCAN","SCAN","ژوندی سکین"), Triple("AI ANALYSIS","AI","AI تحلیل"),
                Triple("3D GROUND","GROUND","۳D ځمکه"), Triple("MINERALS","MINERALS","منرالونه"), Triple("HISTORY","HISTORY","تاریخچه"),
                Triple("SETTINGS","SETTINGS","تنظیمات"), Triple("DEVICE CONNECT","DEVICE","وسیله نښلول"), Triple("CALIBRATION","CALIBRATION","کالیبراسیون")
            )
            items.chunked(3).forEach { rowItems ->
                val row=LinearLayout(this@MainActivity).apply { orientation=LinearLayout.HORIZONTAL }
                rowItems.forEach { (en,key,ps) ->
                    val b=button(if(pashto) ps else en) { page=key; render() }
                    row.addView(b,LinearLayout.LayoutParams(0,dp(57),1f).apply { setMargins(dp(3),dp(3),dp(3),dp(3)) })
                }; addView(row)
            }
        }
        card(t("LIVE INTELLIGENCE CENTER","د ژوندۍ هوښیارۍ مرکز"),t("LIVE TELEMETRY • DEVICE STATUS","ژوندی معلومات • د وسیلې حالت")) {
            addView(text("SIGNAL: ${display(signal)}     NOISE: ${display(noise)}",12f,white,true))
            addView(text("STABILITY: ${display(stability)}     BATTERY: ${if(battery>=0) "$battery%" else "--"}",12f,white))
            addView(text("PACKETS RECEIVED: $packets",10f,muted))
            addView(text(t("No gold identification is claimed. Readings require real sensor data and field calibration.","د سرو زرو تشخیص نه ادعا کېږي. لوستنې حقیقي سنسر معلوماتو او ساحوي کالیبراسیون ته اړتیا لري."),10f,gold))
        }
    }
    private fun display(v:Int)=if(v<0) "--" else v.toString()
    private fun signalText()=if(signal<0) t("WAITING FOR SENSOR DATA","د سنسر معلوماتو ته انتظار") else t("LIVE SIGNAL: $signal • NOISE: $noise • STABILITY: $stability","ژوندی سیګنال: $signal • شور: $noise • ثبات: $stability")
    private fun title(en:String,ps:String,subEn:String,subPs:String) { add(text(t(en,ps),21f,white,true)); add(text(t(subEn,subPs),10f,muted)) }
    private fun metric(en:String,ps:String,value:String) { card(t(en,ps)) { addView(text(value,24f,white,true)) } }

    private fun detectorPage() {
        title("DETECTOR CONTROL","د کشف کنټرول","START OR STOP LIVE SENSOR STREAM","د سنسر ژوندی جریان پیل یا ودروئ")
        card(t("SCAN CONTROL","د سکین کنټرول")) {
            addView(button(t("START SCAN","سکین پیل"),true) { sendCommand("start"); scanActive=true; toast(t("Scan requested","د سکین غوښتنه ولېږل شوه")) })
            addView(button(t("STOP SCAN","سکین بندول")) { sendCommand("stop"); scanActive=false })
        }
        telemetryCard()
    }
    private fun scanPage() {
        title("ADVANCED LIVE SCAN","پرمختللی ژوندی سکین","REAL-TIME SENSOR STREAM","د سنسر ژوندی معلومات")
        card(t("SIGNAL GRAPH","د سیګنال ګراف")) { graph=SignalGraph(this@MainActivity).also { it.setSamples(samples.toList()) }; addView(graph,LinearLayout.LayoutParams(-1,dp(190))); addView(text(signalText(),11f,muted)) }
        add(button(t("START SCAN","سکین پیل"),true) { sendCommand("start"); scanActive=true })
        add(button(t("STOP SCAN","سکین بندول")) { sendCommand("stop"); scanActive=false })
        telemetryCard()
    }
    private fun telemetryCard() { card(t("SENSOR TELEMETRY","د سنسر معلومات")) { addView(text("Signal: ${display(signal)}\nNoise: ${display(noise)}\nStability: ${display(stability)}\nBattery: ${if(battery>=0) "$battery%" else "--"}\nPackets: $packets",13f,white)) } }
    private fun aiPage() { title("AI ANALYSIS","د AI تحلیل","ANALYSIS FRAMEWORK • NOT A TRAINED CLASSIFIER","د تحلیل چوکاټ • روزل شوی تشخیصګر نه دی"); telemetryCard(); card(t("ANALYSIS STATUS","د تحلیل حالت")) { addView(text(t("No validated AI model is installed. This page displays measured signal values only; it cannot confirm gold or other minerals.","تایید شوی AI ماډل نه دی نصب شوی. دا پاڼه یوازې د سیګنال اندازه شوي ارزښتونه ښيي؛ سره زر یا نور منرالونه نه شي تاییدولای."),12f,gold)) } }
    private fun groundPage() { title("3D GROUND VIEW","د ځمکې ۳D لید","VISUALIZATION PREVIEW • NO DEPTH MEASUREMENT","د لید نمونه • د ژوروالي اندازه نشته"); card(t("GROUND GRID PREVIEW","د ځمکې د شبکې نمونه")) { val v=GroundGrid(this@MainActivity); addView(v,LinearLayout.LayoutParams(-1,dp(230))); addView(text(t("A real 3D ground map requires a calibrated position/depth sensor array.","د ځمکې حقیقي ۳D نقشه د موقعیت او ژوروالي کالیبره سنسرونو ته اړتیا لري."),10f,muted)) } }
    private fun mineralsPage() { title("MINERAL REFERENCE","د منرالونو پېژندپاڼه","REFERENCE INFORMATION ONLY","یوازې د معلوماتو لپاره"); card(t("IMPORTANT","مهم")) { addView(text(t("The detector currently has no validated mineral-identification model. Signal strength alone cannot identify gold.","اوسنی کشف‌کوونکی د منرالونو د پېژندلو تایید شوی ماډل نه لري. یوازې د سیګنال قوت سره زر نه شي پېژندلای."),12f,gold)) } }
    private fun historyPage() { title("SCAN HISTORY","د سکین تاریخچه","SAVED SENSOR SESSIONS","ثبت شوې د سنسر ناستې"); card(t("RECENT RECORDS","وروستي ثبتونه")) { val records=db.readAll(); if(records.isEmpty()) addView(text(t("No saved scans yet.","تر اوسه سکین نه دی ثبت شوی."),12f,muted)) else records.forEach { addView(text(it,11f,white)) } } }
    private fun settingsPage() { title("SYSTEM SETTINGS","د سیستم تنظیمات","LANGUAGE AND APP OPTIONS","ژبه او د اپلیکیشن اختیارونه"); card(t("LANGUAGE","ژبه")) { addView(button(if(pashto) "English" else "پښتو",true) { pashto=!pashto; render() }); addView(text(t("Current language: English","اوسنۍ ژبه: پښتو"),11f,muted)) } }
    private fun devicePage() { title("DEVICE CONNECT","وسیله نښلول","ESP32-S3 • BLUETOOTH LOW ENERGY UART","ESP32-S3 • بلوتوث LE UART"); add(button(t("SCAN FOR DEVICES","د وسیلو لټون"),true) { startScan() }); add(button(t("DISCONNECT","اړیکه پرې کول")) { disconnect() }); card(t("AVAILABLE DEVICES","شته وسیلې")) { if(devices.isEmpty()) addView(text(t("No devices found yet.","تر اوسه وسیله نه ده موندل شوې."),11f,muted)); devices.values.forEach { d -> addView(button("${safeName(d)}  •  ${safeAddress(d)}") { connect(d) }) } }; if(error.isNotBlank()) add(text(error,10f,red)) }
    private fun calibrationPage() { title("CALIBRATION","کالیبراسیون","CALIBRATION CONTROLS ARE NOT YET IMPLEMENTED","د کالیبراسیون کنټرولونه لا نه دي فعال شوي"); telemetryCard(); card(t("STATUS","حالت")) { addView(text(t("Calibration is a planned interface only. No calibration command is sent to the ESP32 firmware.","کالیبراسیون اوس یوازې د انټرفېس په بڼه دی. ESP32 فرمویئر ته د کالیبراسیون قومانده نه لېږل کېږي."),12f,gold)) } }

    private fun hasPermissions(): Boolean {
        val needed=if(Build.VERSION.SDK_INT>=31) arrayOf(Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_CONNECT) else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        val missing=needed.filter { checkSelfPermission(it)!=PackageManager.PERMISSION_GRANTED }
        if(missing.isNotEmpty()) { requestPermissions(missing.toTypedArray(),REQ_BT); return false }; return true
    }
    @SuppressLint("MissingPermission") private fun startScan() {
        if(!hasPermissions()) return
        val adapter=btAdapter ?: run { error="Bluetooth unavailable"; render(); return }
        if(!adapter.isEnabled) { error=t("Please enable Bluetooth","بلوتوث فعال کړئ"); render(); return }
        scanner=adapter.bluetoothLeScanner; devices.clear(); scanning=true; error=""
        try { scanner?.startScan(scanCallback); render(); handler.postDelayed({ stopScan() },12000) } catch(e:Exception) { scanning=false; error=e.message ?: "BLE scan failed"; render() }
    }
    private val handler=android.os.Handler(android.os.Looper.getMainLooper())
    private val scanCallback=object: ScanCallback() {
        override fun onScanResult(callbackType:Int,result:ScanResult) { runOnUiThread { try { devices[result.device.address]=result.device; if(page=="DEVICE") render() } catch(_:Exception){} } }
        override fun onScanFailed(code:Int) { runOnUiThread { scanning=false; error="BLE scan failed: $code"; render() } }
    }
    @SuppressLint("MissingPermission") private fun stopScan() { if(!scanning) return; try { scanner?.stopScan(scanCallback) } catch(_:Exception){}; scanning=false }
    @SuppressLint("MissingPermission") private fun connect(device:BluetoothDevice) {
        if(!hasPermissions()) return
        stopScan(); try { gatt?.close(); gatt=device.connectGatt(this,false,gattCallback, BluetoothDevice.TRANSPORT_LE); error="" } catch(e:Exception) { error=e.message ?: "Connection failed"; render() }
    }
    private val gattCallback=object:BluetoothGattCallback() {
        override fun onConnectionStateChange(g:BluetoothGatt,status:Int,newState:Int) { runOnUiThread {
            if(status==BluetoothGatt.GATT_SUCCESS && newState==BluetoothProfile.STATE_CONNECTED) { gatt=g; connected=true; try { g.discoverServices() } catch(e:Exception){ error=e.message ?: "Service discovery failed" } }
            else { connected=false; notificationsReady=false; rx=null; tx=null; if(gatt==g) gatt=null; try{g.close()}catch(_:Exception){} }
            render()
        } }
        override fun onServicesDiscovered(g:BluetoothGatt,status:Int) {
            if(status!=BluetoothGatt.GATT_SUCCESS) { runOnUiThread { error="Service discovery failed: $status"; render() }; return }
            val service=g.getService(SERVICE); val write=service?.getCharacteristic(RX); val notify=service?.getCharacteristic(TX)
            if(write==null || notify==null) { runOnUiThread { error="Nordic UART UUIDs not found. Check ESP32 firmware."; render() }; return }
            rx=write; tx=notify
            try {
                g.setCharacteristicNotification(notify,true); val desc=notify.getDescriptor(CCCD) ?: throw IllegalStateException("CCCD missing")
                if(Build.VERSION.SDK_INT>=33) { val result=g.writeDescriptor(desc,BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE); if(result!=BluetoothStatusCodes.SUCCESS) throw IllegalStateException("CCCD write failed: $result") }
                else { @Suppress("DEPRECATION") desc.value=BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE; @Suppress("DEPRECATION") g.writeDescriptor(desc) }
            } catch(e:Exception) { runOnUiThread { error=e.message ?: "Notification setup failed"; render() } }
        }
        override fun onDescriptorWrite(g:BluetoothGatt,descriptor:BluetoothGattDescriptor,status:Int) { runOnUiThread { notificationsReady=status==BluetoothGatt.GATT_SUCCESS; if(!notificationsReady) error="Notification setup failed: $status"; render() } }
        @Deprecated("Deprecated callback retained for Android compatibility") override fun onCharacteristicChanged(g:BluetoothGatt,c:BluetoothGattCharacteristic) { if(c.uuid==TX) receive(c.value ?: byteArrayOf()) }
        override fun onCharacteristicChanged(g:BluetoothGatt,c:BluetoothGattCharacteristic,value:ByteArray) { if(c.uuid==TX) receive(value) }
    }
    private fun receive(bytes:ByteArray) { synchronized(buffer) { buffer.append(bytes.toString(Charsets.UTF_8)); while(true) { val i=buffer.indexOf("\n"); if(i<0) break; val line=buffer.substring(0,i).trim(); buffer.delete(0,i+1); if(line.isNotEmpty()) parsePacket(line) }; if(buffer.length>8192) buffer.setLength(0) } }
    private fun parsePacket(line:String) { try { val j=JSONObject(line); if(j.optString("type")!="sensor") return; val s=j.optInt("signal",-1); val n=j.optInt("noise",-1); val st=j.optInt("stability",-1); val b=j.optInt("battery",-1); if(s<0||n<0||st<0) return
        runOnUiThread { signal=s; noise=n; stability=st; if(b in 0..100) battery=b; packets++; samples.addLast(s); while(samples.size>48) samples.removeFirst(); graph?.setSamples(samples.toList()); signalLabel?.text=signalText(); if(page=="DASHBOARD") render(); if(scanActive && s>n+maxOf(5,(n*.2).toInt()) && st>=70) beep(); if(scanActive) db.save(s,n,st,battery) }
    } catch(_:Exception) { /* Invalid packets are ignored. */ } }
    @SuppressLint("MissingPermission") private fun sendCommand(cmd:String) { if(!connected || !notificationsReady) { toast(t("Connect the ESP32-S3 first","لومړی ESP32-S3 وصل کړئ")); return }; val c=rx ?: return; val bytes="{\"cmd\":\"$cmd\"}\n".toByteArray(); try { if(Build.VERSION.SDK_INT>=33) { val r=gatt?.writeCharacteristic(c,bytes,BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT); if(r!=BluetoothStatusCodes.SUCCESS) error="Command write failed: $r" } else { @Suppress("DEPRECATION") c.value=bytes; @Suppress("DEPRECATION") c.writeType=BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT; @Suppress("DEPRECATION") if(gatt?.writeCharacteristic(c)!=true) error="Command write failed" } } catch(e:Exception) { error=e.message ?: "BLE write failed" } }
    @SuppressLint("MissingPermission") private fun disconnect() { try { gatt?.disconnect(); gatt?.close() } catch(_:Exception){}; gatt=null; connected=false; notificationsReady=false; render() }
    private fun beep() { val now=System.currentTimeMillis(); if(now-lastBeep<900) return; lastBeep=now; try { (alarm ?: ToneGenerator(AudioManager.STREAM_ALARM,65).also { alarm=it }).startTone(ToneGenerator.TONE_PROP_BEEP,120) } catch(_:Exception){} }
    private fun safeName(d:BluetoothDevice)=try { d.name ?: "BLE device" } catch(_:Exception){ "BLE device" }
    private fun safeAddress(d:BluetoothDevice)=try { d.address } catch(_:Exception){ "Unknown" }
    private fun toast(s:String) { Toast.makeText(this,s,Toast.LENGTH_SHORT).show() }
    override fun onRequestPermissionsResult(requestCode:Int,permissions:Array<out String>,grantResults:IntArray) { super.onRequestPermissionsResult(requestCode,permissions,grantResults); if(requestCode==REQ_BT) { if(grantResults.isNotEmpty() && grantResults.all { it==PackageManager.PERMISSION_GRANTED }) toast(t("Permission granted. Scan again.","اجازه ورکړل شوه؛ بیا لټون وکړئ")) else { error=t("Bluetooth permission denied","د بلوتوث اجازه رد شوه"); render() } } }
    @Deprecated("Deprecated") override fun onBackPressed() { if(page!="DASHBOARD") { page="DASHBOARD"; render() } else super.onBackPressed() }
    override fun onDestroy() { stopScan(); try { gatt?.disconnect(); gatt?.close() } catch(_:Exception){}; try { alarm?.release() } catch(_:Exception){}; if(dbDelegate.isInitialized()) db.close(); super.onDestroy() }

    private inner class SignalGraph(ctx:Context):View(ctx) {
        private val line=Paint(3).apply { color=cyan; strokeWidth=dp(2).toFloat(); style=Paint.Style.STROKE }
        private val grid=Paint(1).apply { color=Color.rgb(55,65,72); strokeWidth=1f }
        private var values:List<Int> = emptyList()
        fun setSamples(v:List<Int>) { values=v; invalidate() }
        override fun onDraw(c:Canvas) { super.onDraw(c); val w=width.toFloat(); val h=height.toFloat(); for(i in 1..4) c.drawLine(0f,h*i/5,w,h*i/5,grid); if(values.size<2) return; val min=(values.minOrNull() ?: 0).toFloat(); val max=(values.maxOrNull() ?: 100).toFloat().let { if(it==min) it+1 else it }; val p=Path(); values.forEachIndexed { i,v -> val x=i.toFloat()/(values.size-1)*w; val y=h-((v-min)/(max-min))*(h-dp(12))-dp(6); if(i==0)p.moveTo(x,y) else p.lineTo(x,y) }; c.drawPath(p,line) }
    }
    private inner class GroundGrid(ctx:Context):View(ctx) {
        private val p=Paint(1).apply { color=Color.rgb(65,115,128); strokeWidth=dp(1).toFloat(); style=Paint.Style.STROKE }
        override fun onDraw(c:Canvas) { super.onDraw(c); val w=width.toFloat(); val h=height.toFloat(); for(i in 0..8) { val y=h*i/8; c.drawLine(0f,y,w,y,p) }; for(i in 0..8) { val x=w*i/8; c.drawLine(x,0f,x,h,p) } }
    }
    private class HistoryDb(ctx:Context):SQLiteOpenHelper(ctx,"gold_detector_history.db",null,1) {
        override fun onCreate(db:SQLiteDatabase) { db.execSQL("CREATE TABLE scans(id INTEGER PRIMARY KEY AUTOINCREMENT, time TEXT, signal INTEGER, noise INTEGER, stability INTEGER, battery INTEGER)") }
        override fun onUpgrade(db:SQLiteDatabase,oldVersion:Int,newVersion:Int) {}
        fun save(s:Int,n:Int,st:Int,b:Int) { val v=android.content.ContentValues().apply { put("time",SimpleDateFormat("yyyy-MM-dd HH:mm:ss",Locale.US).format(Date())); put("signal",s); put("noise",n); put("stability",st); put("battery",b) }; writableDatabase.insert("scans",null,v) }
        fun readAll():List<String> { val out=mutableListOf<String>(); readableDatabase.rawQuery("SELECT time,signal,noise,stability,battery FROM scans ORDER BY id DESC LIMIT 50",null).use { c -> while(c.moveToNext()) out.add("${c.getString(0)}  •  S:${c.getInt(1)} N:${c.getInt(2)} ST:${c.getInt(3)} BAT:${c.getInt(4)}") }; return out }
    }
}
