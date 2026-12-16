package com.vannchhai.osjavpn

import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.TrafficStats
import android.net.VpnService
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private val configs = mutableListOf<VpnConfig>()
    private var selectedId: String? = null
    private var githubRawUrl: String = "https://raw.githubusercontent.com/vannavannchhai-collab/OsjaVPN/main/servers.txt"
    private var currentTab = 0
    private var connectedSeconds = 0

    private lateinit var contentContainer: FrameLayout
    private val navViews = mutableListOf<TextView>()
    private lateinit var timerText: TextView
    private lateinit var downTxt: TextView
    private lateinit var upTxt: TextView
    private var lastRxBytes: Long = 0L
    private var lastTxBytes: Long = 0L
    private var initialRxBytes: Long = 0L
    private var initialTxBytes: Long = 0L
    private var hasBaselineBytes: Boolean = false
    private val handler = Handler(Looper.getMainLooper())
    private val timerRunnable = object : Runnable {
        override fun run() {
            if (OsjaVpnService.isRunning) {
                connectedSeconds = if (OsjaVpnService.connectedAtMs > 0L) {
                    ((android.os.SystemClock.elapsedRealtime() - OsjaVpnService.connectedAtMs) / 1000L).toInt().coerceAtLeast(0)
                } else {
                    connectedSeconds + 1
                }
                val (rx, tx) = readTunnelBytes()
                if (!hasBaselineBytes) {
                    initialRxBytes = rx
                    initialTxBytes = tx
                    lastRxBytes = rx
                    lastTxBytes = tx
                    hasBaselineBytes = true
                }
                val dRx = if (rx >= lastRxBytes) rx - lastRxBytes else 0L
                val dTx = if (tx >= lastTxBytes) tx - lastTxBytes else 0L
                lastRxBytes = rx
                lastTxBytes = tx
                val totalRx = (rx - initialRxBytes).coerceAtLeast(0L)
                val totalTx = (tx - initialTxBytes).coerceAtLeast(0L)
                val downMbps = dRx * 8.0 / 1_000_000.0
                val upMbps = dTx * 8.0 / 1_000_000.0
                if (::timerText.isInitialized) {
                    timerText.text = "⏱  ${formatDuration(connectedSeconds)}"
                }
                if (::downTxt.isInitialized) {
                    downTxt.text = String.format("⬇  %.2f Mbps\nទាញយក • %s", downMbps, formatBytes(totalRx))
                }
                if (::upTxt.isInitialized) {
                    upTxt.text = String.format("⬆  %.2f Mbps\nបង្ហោះ • %s", upMbps, formatBytes(totalTx))
                }
                handler.postDelayed(this, 1000)
            }
        }
    }

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            startVpnService()
        } else {
            Toast.makeText(this, "VPN permission denied", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadSavedConfigs()
        buildRootUI()
        renderTab()
        pingSelectedServer()
    }

    override fun onResume() {
        super.onResume()
        if (OsjaVpnService.isRunning) {
            handler.removeCallbacks(timerRunnable)
            handler.post(timerRunnable)
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun dpf(value: Float): Float = value * resources.displayMetrics.density

    private fun glassCard(radiusDp: Float = 22f, border: Int = Color.parseColor("#33FFFFFF"), bgHex: String = "#D40B162C"): GradientDrawable {
        return GradientDrawable().apply {
            cornerRadius = dpf(radiusDp)
            setColor(Color.parseColor(bgHex))
            setStroke(dp(1).coerceAtLeast(1), border)
        }
    }

    private fun pillGradient(startHex: String = "#00E5FF", endHex: String = "#00E676", radiusDp: Float = 18f): GradientDrawable {
        return GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(Color.parseColor(startHex), Color.parseColor(endHex))
        ).apply {
            cornerRadius = dpf(radiusDp)
        }
    }

    private fun buildRootUI() {
        val root = FrameLayout(this)

        val bgView = ImageView(this).apply {
            setImageResource(R.drawable.home_bg)
            scaleType = ImageView.ScaleType.CENTER_CROP
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        root.addView(bgView)

        val overlay = View(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    Color.parseColor("#C2050D1E"),
                    Color.parseColor("#44050D1E"),
                    Color.parseColor("#EA050D1E")
                )
            )
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        root.addView(overlay)

        val mainCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setPadding(dp(16), dp(10), dp(16), dp(10))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(4))
        }
        val menuBtn = TextView(this).apply {
            text = "+"
            textSize = 22f
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = glassCard(20f, Color.parseColor("#33FFFFFF"), "#CC0F1C38")
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
            setOnClickListener { showAddDialog() }
        }
        val brandCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val title = TextView(this).apply {
            text = "🛡️ OsjaVPN"
            textSize = 24f
            setTextColor(Color.parseColor("#00E5FF"))
            setTypeface(null, Typeface.BOLD_ITALIC)
            gravity = Gravity.CENTER
        }
        val subtitle = TextView(this).apply {
            text = "បង្កើតដោយ|@idgafidgaf3"
            textSize = 11.5f
            setTextColor(Color.parseColor("#E0FFFFFF"))
            gravity = Gravity.CENTER
        }
        brandCol.addView(title)
        brandCol.addView(subtitle)

        val bellBtn = TextView(this).apply {
            text = "📊"
            textSize = 17f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = glassCard(20f, Color.parseColor("#33FFFFFF"), "#CC0F1C38")
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
            setOnClickListener {
                currentTab = 2
                renderTab()
            }
        }
        topBar.addView(menuBtn)
        topBar.addView(brandCol)
        topBar.addView(bellBtn)
        mainCol.addView(topBar)

        contentContainer = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        mainCol.addView(contentContainer)

        val bottomNav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = glassCard(28f, Color.parseColor("#38FFFFFF"), "#EE0A152B")
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        val tabs = listOf("🏠 ទំព័រដើម", "🌐 ម៉ាស៊ីនមេ", "📊 ស្ថិតិ", "⚙️ ការកំណត់")
        navViews.clear()
        tabs.forEachIndexed { idx, label ->
            val btn = TextView(this).apply {
                text = label
                textSize = 11.5f
                gravity = Gravity.CENTER
                setPadding(dp(4), dp(10), dp(4), dp(10))
                setTypeface(null, Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener {
                    currentTab = idx
                    renderTab()
                }
            }
            navViews.add(btn)
            bottomNav.addView(btn)
        }
        mainCol.addView(bottomNav)

        root.addView(mainCol)
        setContentView(root)
    }

    private fun updateBottomNavHighlight() {
        navViews.forEachIndexed { idx, tv ->
            if (idx == currentTab) {
                tv.background = pillGradient("#00E5FF", "#00E676", 20f)
                tv.setTextColor(Color.BLACK)
            } else {
                tv.background = null
                tv.setTextColor(Color.parseColor("#CCFFFFFF"))
            }
        }
    }

    private fun renderTab() {
        updateBottomNavHighlight()
        contentContainer.removeAllViews()
        when (currentTab) {
            0 -> renderHomeTab()
            1 -> renderServersTab()
            2 -> renderStatsTab()
            else -> renderSettingsTab()
        }
    }

    private fun renderHomeTab() {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(14), 0, dp(12))
        }

        val spacerTop = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(1, 0, 1f)
        }
        col.addView(spacerTop)

        val connected = OsjaVpnService.isRunning
        val statusBadge = TextView(this).apply {
            text = if (connected) "● PROTECTED • XRAY TUN" else "● READY TO CONNECT"
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor(if (connected) "#00E676" else "#00E5FF"))
            background = glassCard(20f, Color.parseColor(if (connected) "#6600E676" else "#5500E5FF"), "#CC0A152B")
            setPadding(dp(16), dp(6), dp(16), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(16) }
        }
        col.addView(statusBadge)

        val powerBtn = Button(this).apply {
            text = if (connected) "⏻\nបានភ្ជាប់" else "⏻\nភ្ជាប់ VPN"
            textSize = 16f
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor(if (connected) "#DC0A3E2A" else "#DC091D44"))
                setStroke(dp(5), Color.parseColor(if (connected) "#00E676" else "#00E5FF"))
            }
            val size = dp(156)
            layoutParams = LinearLayout.LayoutParams(size, size).apply {
                bottomMargin = dp(14)
            }
            setOnClickListener { toggleVpn() }
        }
        col.addView(powerBtn)

        val spacerMid = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(1, 0, 1f)
        }
        col.addView(spacerMid)

        val active = configs.firstOrNull { it.id == selectedId } ?: configs.firstOrNull()
        val serverRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = glassCard(22f, Color.parseColor(if (connected) "#7700E676" else "#38FFFFFF"))
            setPadding(dp(16), dp(14), dp(14), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
            setOnClickListener {
                currentTab = 1
                renderTab()
            }
        }
        val serverInfo = TextView(this).apply {
            text = if (active != null) {
                "🌐  ${active.name}\n      ${active.protocol} • ${active.host}:${active.port}"
            } else {
                "🌐  ជ្រើសរើសម៉ាស៊ីនមេ\n      ចុចដើម្បីបន្ថែម ឬអាប់ដេត"
            }
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val pingPill = TextView(this).apply {
            val ms = active?.pingMs
            text = when {
                ms == null -> "Ping"
                ms > 0 -> "${ms} ms"
                else -> "Timeout"
            }
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(when {
                ms == null -> Color.parseColor("#00E5FF")
                ms in 1..179 -> Color.parseColor("#00E676")
                ms >= 180 -> Color.parseColor("#FFD54F")
                else -> Color.parseColor("#FF5252")
            })
            background = glassCard(16f, Color.parseColor("#2AFFFFFF"), "#99000000")
            setPadding(dp(12), dp(6), dp(12), dp(6))
            setOnClickListener { pingSelectedServer() }
        }
        serverRow.addView(serverInfo)
        serverRow.addView(pingPill)
        col.addView(serverRow)

        val speedCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = glassCard(22f)
            setPadding(dp(10), dp(14), dp(10), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        }
        downTxt = TextView(this).apply {
            text = "⬇  0.00 Mbps\nទាញយក • 0 KB"
            textSize = 13.5f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#E0F7FA"))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val divider = View(this).apply {
            setBackgroundColor(Color.parseColor("#2EFFFFFF"))
            layoutParams = LinearLayout.LayoutParams(dp(1), dp(36))
        }
        upTxt = TextView(this).apply {
            text = "⬆  0.00 Mbps\nបង្ហោះ • 0 KB"
            textSize = 13.5f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#E8F5E9"))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        speedCard.addView(downTxt)
        speedCard.addView(divider)
        speedCard.addView(upTxt)
        col.addView(speedCard)

        timerText = TextView(this).apply {
            text = "⏱  ${formatDuration(connectedSeconds)}"
            textSize = 15.5f
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            background = glassCard(24f, Color.parseColor(if (connected) "#7700E676" else "#38FFFFFF"))
            setPadding(dp(26), dp(10), dp(26), dp(10))
            gravity = Gravity.CENTER
        }
        col.addView(timerText)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            addView(col)
        }
        contentContainer.addView(scroll)
    }

    private fun renderServersTab() {
        val scroll = ScrollView(this)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(12), 0, dp(12))
        }

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        }
        val syncBtn = Button(this).apply {
            text = "អាប់ដេតម៉ាស៊ីនមេ"
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.BLACK)
            background = pillGradient("#00E5FF", "#00E676", 16f)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f).apply { rightMargin = dp(6) }
            setOnClickListener { syncFromGitHubRaw() }
        }
        val pasteBtn = Button(this).apply {
            text = "Clipboard"
            textSize = 12f
            setTextColor(Color.WHITE)
            background = glassCard(16f, Color.parseColor("#33FFFFFF"), "#CC152442")
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) }
            setOnClickListener { importFromClipboard() }
        }
        val pingBtn = Button(this).apply {
            text = "Ping"
            textSize = 12f
            setTextColor(Color.parseColor("#00E5FF"))
            background = glassCard(16f, Color.parseColor("#5500E5FF"), "#CC152442")
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.8f)
            setOnClickListener { pingAllServers() }
        }
        btnRow.addView(syncBtn)
        btnRow.addView(pasteBtn)
        btnRow.addView(pingBtn)
        col.addView(btnRow)

        configs.forEach { cfg ->
            val isSelected = cfg.id == (selectedId ?: configs.firstOrNull()?.id)
            val pingLabel = cfg.pingMs?.let { if (it > 0) " • ${it} ms" else " • Timeout" } ?: ""
            val card = TextView(this).apply {
                text = "${if (isSelected) "✓ " else ""}${cfg.name}\n${cfg.protocol} • ${cfg.host}:${cfg.port}$pingLabel"
                textSize = 14f
                setTextColor(Color.WHITE)
                background = glassCard(18f, Color.parseColor(if (isSelected) "#00E5FF" else "#33FFFFFF"), if (isSelected) "#CC112A4A" else "#CC0B162C")
                setPadding(dp(16), dp(14), dp(16), dp(14))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(10) }
                setOnClickListener {
                    selectedId = cfg.id
                    saveConfigs()
                    pingSelectedServer()
                    currentTab = 0
                    renderTab()
                }
                setOnLongClickListener {
                    configs.removeAll { it.id == cfg.id }
                    if (selectedId == cfg.id) selectedId = configs.firstOrNull()?.id
                    saveConfigs()
                    renderTab()
                    true
                }
            }
            col.addView(card)
        }

        scroll.addView(col)
        contentContainer.addView(scroll)
    }

    private fun renderStatsTab() {
        val active = configs.firstOrNull { it.id == selectedId } ?: configs.firstOrNull()
        val info = TextView(this).apply {
            text = "ស្ថានភាព: ${if (OsjaVpnService.isRunning) "បានភ្ជាប់ (Xray-core)" else "មិនទាន់ភ្ជាប់"}\n\n" +
                "រយៈពេល: ${formatDuration(connectedSeconds)}\n" +
                "ម៉ាស៊ីនមេ: ${active?.name ?: "None"}\n" +
                "Ping: ${active?.pingMs?.let { if (it > 0) "${it} ms" else "Timeout" } ?: "-"}\n" +
                "ចំនួនម៉ាស៊ីនមេសរុប: ${configs.size}"
            textSize = 15f
            setTextColor(Color.WHITE)
            background = glassCard(20f)
            setPadding(dp(18), dp(18), dp(18), dp(18))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(16) }
        }
        contentContainer.addView(info)
    }

    private fun renderSettingsTab() {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(16), 0, dp(16))
        }
        val saveUrlBtn = Button(this).apply {
            text = "អាប់ដេត Config (Server Update)"
            setTextColor(Color.BLACK)
            setTypeface(null, Typeface.BOLD)
            background = pillGradient("#00E5FF", "#00E676", 18f)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(4); bottomMargin = dp(16) }
            setOnClickListener {
                syncFromGitHubRaw()
            }
        }
        val info = TextView(this).apply {
            text = "OsjaVPN v1.0.0\n\n• Core: Xray-core (libXray TUN)\n• DNS: 1.1.1.1 / 8.8.8.8\n• MTU: 1400\n• Protocols: VLESS, VMess, Trojan, SS"
            textSize = 14f
            setTextColor(Color.WHITE)
            background = glassCard(20f)
            setPadding(dp(18), dp(18), dp(18), dp(18))
        }
        col.addView(saveUrlBtn)
        col.addView(info)
        contentContainer.addView(col)
    }

    private fun toggleVpn() {
        if (OsjaVpnService.isRunning) {
            val stopIntent = Intent(this, OsjaVpnService::class.java).apply {
                action = OsjaVpnService.ACTION_STOP
            }
            startService(stopIntent)
            OsjaVpnService.isRunning = false
            connectedSeconds = 0
            handler.removeCallbacks(timerRunnable)
            renderTab()
            return
        }
        if (configs.isEmpty()) {
            Toast.makeText(this, "សូមបន្ថែមម៉ាស៊ីនមេជាមុនសិន", Toast.LENGTH_SHORT).show()
            return
        }
        val intent = VpnService.prepare(this)
        if (intent != null) {
            vpnPermissionLauncher.launch(intent)
        } else {
            startVpnService()
        }
    }

    private fun startVpnService() {
        val cfg = configs.firstOrNull { it.id == selectedId } ?: configs.firstOrNull() ?: return
        val intent = Intent(this, OsjaVpnService::class.java).apply {
            putExtra("SERVER_NAME", cfg.name)
            putExtra("RAW_URI", cfg.rawUri)
        }
        startService(intent)
        OsjaVpnService.connectedAtMs = android.os.SystemClock.elapsedRealtime()
        OsjaVpnService.isRunning = true
        connectedSeconds = 0
        val initBytes = readTunnelBytes()
        initialRxBytes = initBytes.first
        initialTxBytes = initBytes.second
        lastRxBytes = initBytes.first
        lastTxBytes = initBytes.second
        hasBaselineBytes = true
        handler.removeCallbacks(timerRunnable)
        handler.postDelayed(timerRunnable, 1000)
        renderTab()
        handler.postDelayed({ pingSelectedServer() }, 1500)
    }

    private fun showAddDialog() {
        val input = EditText(this).apply {
            hint = "vless://... or vmess://..."
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
        }
        AlertDialog.Builder(this)
            .setTitle("បន្ថែមម៉ាស៊ីនមេ")
            .setView(input)
            .setPositiveButton("បន្ថែម") { _, _ ->
                val count = importLines(input.text.toString())
                Toast.makeText(this, "Added $count config(s)", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("បោះបង់", null)
            .show()
    }

    private fun importFromClipboard() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = cm.primaryClip?.getItemAt(0)?.text?.toString() ?: ""
        val count = importLines(text)
        Toast.makeText(this, "Imported $count config(s)", Toast.LENGTH_SHORT).show()
    }

    private fun syncFromGitHubRaw() {
        val urlStr = githubRawUrl.trim()
        if (urlStr.isEmpty()) {
            Toast.makeText(this, "សូមបញ្ចូល GitHub Raw URL", Toast.LENGTH_SHORT).show()
            return
        }
        Toast.makeText(this, "កំពុងទាញយកម៉ាស៊ីនមេ...", Toast.LENGTH_SHORT).show()
        thread {
            try {
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10000
                    readTimeout = 10000
                    useCaches = false
                }
                val raw = conn.inputStream.bufferedReader().use { it.readText() }.trim()
                val textToParse = try {
                    val decoded = android.util.Base64.decode(raw, android.util.Base64.DEFAULT)
                    val s = String(decoded)
                    if (s.contains("vless://") || s.contains("vmess://") || s.contains("trojan://")) s else raw
                } catch (_: Exception) {
                    raw
                }
                val parsed = mutableListOf<VpnConfig>()
                textToParse.lines().forEach { line ->
                    val clean = line.trim()
                    if (clean.isNotEmpty() && !clean.startsWith("#")) {
                        val cfg = VpnConfig.parse(clean)
                        if (cfg != null && parsed.none { it.rawUri == cfg.rawUri }) {
                            parsed.add(cfg)
                        }
                    }
                }
                runOnUiThread {
                    if (parsed.isNotEmpty()) {
                        configs.clear()
                        configs.addAll(parsed)
                        if (selectedId == null || configs.none { it.id == selectedId }) {
                            selectedId = configs.firstOrNull()?.id
                        }
                        saveConfigs()
                        renderTab()
                        pingSelectedServer()
                    }
                    Toast.makeText(this, "អាប់ដេតបាន ${parsed.size} server(s)", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun importLines(text: String): Int {
        var added = 0
        text.lines().forEach { line ->
            val cfg = VpnConfig.parse(line)
            if (cfg != null && configs.none { it.rawUri == cfg.rawUri }) {
                configs.add(cfg)
                if (selectedId == null) selectedId = cfg.id
                added++
            }
        }
        if (added > 0) {
            saveConfigs()
            renderTab()
            pingSelectedServer()
        }
        return added
    }

    private fun measurePingForConfig(cfg: VpnConfig, isActiveConnected: Boolean): Int {
        val start = System.currentTimeMillis()
        if (isActiveConnected) {
            return try {
                val conn = (URL("https://cp.cloudflare.com/generate_204").openConnection() as HttpURLConnection).apply {
                    requestMethod = "HEAD"
                    connectTimeout = 4000
                    readTimeout = 4000
                    useCaches = false
                }
                val code = conn.responseCode
                conn.disconnect()
                if (code in 200..399) (System.currentTimeMillis() - start).toInt().coerceAtLeast(1) else -1
            } catch (_: Exception) {
                -1
            }
        }
        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(cfg.host, cfg.port), 3000)
            }
            (System.currentTimeMillis() - start).toInt().coerceAtLeast(1)
        } catch (_: Exception) {
            -1
        }
    }

    private fun pingSelectedServer() {
        val active = configs.firstOrNull { it.id == selectedId } ?: configs.firstOrNull() ?: return
        val isActiveConnected = OsjaVpnService.isRunning
        thread {
            val ms = measurePingForConfig(active, isActiveConnected)
            active.pingMs = ms
            runOnUiThread { if (currentTab == 0 || currentTab == 1) renderTab() }
        }
    }

    private fun pingAllServers() {
        val activeId = selectedId ?: configs.firstOrNull()?.id
        configs.forEach { cfg ->
            thread {
                val ms = measurePingForConfig(cfg, OsjaVpnService.isRunning && cfg.id == activeId)
                cfg.pingMs = ms
                runOnUiThread { if (currentTab == 0 || currentTab == 1) renderTab() }
            }
        }
    }

    private fun formatBytes(bytes: Long): String {
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format("%.0f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format("%.2f MB", mb)
        return String.format("%.2f GB", mb / 1024.0)
    }

    private fun readTunnelBytes(): Pair<Long, Long> {
        try {
            val lines = java.io.File("/proc/net/dev").readLines()
            for (line in lines) {
                val trimmed = line.trim()
                if (trimmed.startsWith("tun")) {
                    val parts = trimmed.substringAfter(":").trim().split(Regex("\\s+"))
                    if (parts.size >= 9) {
                        val rx = parts[0].toLongOrNull() ?: 0L
                        val tx = parts[8].toLongOrNull() ?: 0L
                        return Pair(rx, tx)
                    }
                }
            }
        } catch (_: Exception) {}
        val rx = TrafficStats.getTotalRxBytes().coerceAtLeast(0L)
        val tx = TrafficStats.getTotalTxBytes().coerceAtLeast(0L)
        return Pair(rx, tx)
    }

    private fun formatDuration(total: Int): String {
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return String.format("%02d:%02d:%02d", h, m, s)
    }

    private fun saveConfigs() {
        val arr = JSONArray()
        configs.forEach { cfg ->
            arr.put(JSONObject().apply {
                put("id", cfg.id)
                put("name", cfg.name)
                put("protocol", cfg.protocol)
                put("host", cfg.host)
                put("port", cfg.port)
                put("rawUri", cfg.rawUri)
            })
        }
        getSharedPreferences("osjavpn", MODE_PRIVATE).edit()
            .putString("configs", arr.toString())
            .putString("selected", selectedId)
            .apply()
    }

    private fun loadSavedConfigs() {
        val prefs = getSharedPreferences("osjavpn", MODE_PRIVATE)
        selectedId = prefs.getString("selected", null)
        githubRawUrl = prefs.getString("github_raw_url", githubRawUrl) ?: githubRawUrl
        val raw = prefs.getString("configs", null) ?: return
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val rawUri = obj.getString("rawUri")
                val parsed = VpnConfig.parse(rawUri)
                if (parsed != null) {
                    configs.add(parsed.copy(id = obj.getString("id")))
                }
            }
        } catch (_: Exception) {}
    }
}
