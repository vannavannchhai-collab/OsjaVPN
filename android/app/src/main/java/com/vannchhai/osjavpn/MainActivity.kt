package com.vannchhai.osjavpn

import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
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
    private lateinit var timerText: TextView
    private lateinit var downTxt: TextView
    private lateinit var upTxt: TextView
    private var lastRxBytes: Long = 0L
    private var lastTxBytes: Long = 0L
    private val handler = Handler(Looper.getMainLooper())
    private val timerRunnable = object : Runnable {
        override fun run() {
            if (OsjaVpnService.isRunning) {
                connectedSeconds++
                val (rx, tx) = readTunnelBytes()
                val dRx = if (rx >= lastRxBytes) rx - lastRxBytes else 0L
                val dTx = if (tx >= lastTxBytes) tx - lastTxBytes else 0L
                lastRxBytes = rx
                lastTxBytes = tx
                val downMbps = dRx * 8.0 / 1_000_000.0
                val upMbps = dTx * 8.0 / 1_000_000.0
                if (::timerText.isInitialized) {
                    timerText.text = "⏱  ${formatDuration(connectedSeconds)}"
                }
                if (::downTxt.isInitialized) {
                    downTxt.text = String.format("⬇  %.2f Mbps\n     ទាញយក", downMbps)
                }
                if (::upTxt.isInitialized) {
                    upTxt.text = String.format("⬆  %.2f Mbps\n     បង្ហោះ", upMbps)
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
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun dpf(value: Float): Float = value * resources.displayMetrics.density

    private fun glassCard(radiusDp: Float = 22f, border: Int = Color.parseColor("#38FFFFFF")): GradientDrawable {
        return GradientDrawable().apply {
            cornerRadius = dpf(radiusDp)
            setColor(Color.parseColor("#CC0F1C38"))
            setStroke(dp(1).coerceAtLeast(1), border)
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
                    Color.parseColor("#99071026"),
                    Color.parseColor("#11071026"),
                    Color.parseColor("#CC071026")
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
            setPadding(dp(16), dp(12), dp(16), dp(10))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val menuBtn = TextView(this).apply {
            text = "☰"
            textSize = 24f
            setTextColor(Color.WHITE)
            setPadding(16, 8, 16, 8)
            setOnClickListener { showAddDialog() }
        }
        val brandCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val title = TextView(this).apply {
            text = "OsjaVPN"
            textSize = 26f
            setTextColor(Color.parseColor("#00D9FF"))
            setTypeface(null, android.graphics.Typeface.BOLD_ITALIC)
            gravity = Gravity.CENTER
        }
        val subtitle = TextView(this).apply {
            text = "លឿន • សុវត្ថិភាព • គ្មានដែនកំណត់"
            textSize = 12f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        brandCol.addView(title)
        brandCol.addView(subtitle)

        val bellBtn = TextView(this).apply {
            text = "🔔"
            textSize = 20f
            setTextColor(Color.WHITE)
            setPadding(16, 8, 16, 8)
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
            background = glassCard(24f)
            setPadding(16, 20, 16, 20)
        }
        val tabs = listOf("ទំព័រដើម", "ម៉ាស៊ីនមេ", "ស្ថិតិ", "ការកំណត់")
        tabs.forEachIndexed { idx, label ->
            val btn = TextView(this).apply {
                text = label
                textSize = 12f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setTypeface(null, android.graphics.Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener {
                    currentTab = idx
                    renderTab()
                }
            }
            bottomNav.addView(btn)
        }
        mainCol.addView(bottomNav)

        root.addView(mainCol)
        setContentView(root)
    }

    private fun renderTab() {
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
            setPadding(0, 32, 0, 24)
        }

        val spacerTop = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(1, 0, 1f)
        }
        col.addView(spacerTop)

        val connected = OsjaVpnService.isRunning
        val powerBtn = Button(this).apply {
            text = if (connected) "បានភ្ជាប់" else "ភ្ជាប់ VPN"
            textSize = 15f
            setTextColor(Color.WHITE)
            setTypeface(null, android.graphics.Typeface.BOLD)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor(if (connected) "#CC0D4F2E" else "#CC0B2352"))
                setStroke(dp(5), Color.parseColor(if (connected) "#00E676" else "#00D9FF"))
            }
            val size = dp(148)
            layoutParams = LinearLayout.LayoutParams(size, size).apply {
                bottomMargin = dp(16)
            }
            setOnClickListener { toggleVpn() }
        }
        col.addView(powerBtn)

        val spacerMid = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(1, 0, 1f)
        }
        col.addView(spacerMid)

        val active = configs.firstOrNull { it.id == selectedId } ?: configs.firstOrNull()
        val serverCard = TextView(this).apply {
            text = if (active != null) {
                "🌐  ${active.name}\n      ${active.protocol} • ${active.host}:${active.port}"
            } else {
                "🌐  Singapore\n      Premium Server (Tap to add)"
            }
            textSize = 15f
            setTextColor(Color.WHITE)
            background = glassCard()
            setPadding(44, 30, 44, 30)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 24 }
            setOnClickListener {
                currentTab = 1
                renderTab()
            }
        }
        col.addView(serverCard)

        val speedCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = glassCard()
            setPadding(24, 28, 24, 28)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 24 }
        }
        downTxt = TextView(this).apply {
            text = "⬇  0.00 Mbps\n     ទាញយក"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        upTxt = TextView(this).apply {
            text = "⬆  0.00 Mbps\n     បង្ហោះ"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        speedCard.addView(downTxt)
        speedCard.addView(upTxt)
        col.addView(speedCard)

        timerText = TextView(this).apply {
            text = "⏱  ${formatDuration(connectedSeconds)}"
            textSize = 16f
            setTextColor(Color.WHITE)
            setTypeface(null, android.graphics.Typeface.BOLD)
            background = glassCard()
            setPadding(56, 22, 56, 22)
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
            setPadding(0, 24, 0, 24)
        }

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 20 }
        }
        val syncBtn = Button(this).apply {
            text = "Update Raw"
            textSize = 12f
            setTextColor(Color.BLACK)
            setBackgroundColor(Color.parseColor("#00D9FF"))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) }
            setOnClickListener { syncFromGitHubRaw() }
        }
        val pasteBtn = Button(this).apply {
            text = "Clipboard"
            textSize = 12f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#1A2B4C"))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) }
            setOnClickListener { importFromClipboard() }
        }
        val pingBtn = Button(this).apply {
            text = "Ping"
            textSize = 12f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#1A2B4C"))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { pingAllServers() }
        }
        btnRow.addView(syncBtn)
        btnRow.addView(pasteBtn)
        btnRow.addView(pingBtn)
        col.addView(btnRow)

        configs.forEach { cfg ->
            val isSelected = cfg.id == (selectedId ?: configs.firstOrNull()?.id)
            val pingLabel = cfg.pingMs?.let { if (it > 0) " • ${it}ms" else " • Timeout" } ?: ""
            val card = TextView(this).apply {
                text = "${if (isSelected) "✓ " else ""}${cfg.name}\n${cfg.protocol} • ${cfg.host}:${cfg.port}$pingLabel"
                textSize = 14f
                setTextColor(Color.WHITE)
                background = glassCard(14f, if (isSelected) Color.parseColor("#00D9FF") else Color.parseColor("#38FFFFFF"))
                setPadding(36, 26, 36, 26)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 16 }
                setOnClickListener {
                    selectedId = cfg.id
                    saveConfigs()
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
            text = "ស្ថានភាព: ${if (OsjaVpnService.isRunning) "បានភ្ជាប់ (Xray-core)" else "មិនទាន់ភ្ជាប់"}\n" +
                "រយៈពេល: ${formatDuration(connectedSeconds)}\n" +
                "ម៉ាស៊ីនមេ: ${active?.name ?: "None"}\n" +
                "ចំនួនម៉ាស៊ីនមេសរុប: ${configs.size}"
            textSize = 15f
            setTextColor(Color.WHITE)
            background = glassCard()
            setPadding(40, 40, 40, 40)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 32 }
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
            setBackgroundColor(Color.parseColor("#00D9FF"))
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
            background = glassCard()
            setPadding(dp(16), dp(16), dp(16), dp(16))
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
        OsjaVpnService.isRunning = true
        connectedSeconds = 0
        val initBytes = readTunnelBytes()
        lastRxBytes = initBytes.first
        lastTxBytes = initBytes.second
        handler.postDelayed(timerRunnable, 1000)
        renderTab()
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
        Toast.makeText(this, "កំពុងទាញយកពី GitHub Raw...", Toast.LENGTH_SHORT).show()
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
        }
        return added
    }

    private fun pingAllServers() {
        configs.forEach { cfg ->
            thread {
                val start = System.currentTimeMillis()
                val ms = try {
                    Socket().use { socket ->
                        socket.connect(InetSocketAddress(cfg.host, cfg.port), 3000)
                    }
                    (System.currentTimeMillis() - start).toInt().coerceAtLeast(1)
                } catch (_: Exception) {
                    -1
                }
                cfg.pingMs = ms
                runOnUiThread { if (currentTab == 1) renderTab() }
            }
        }
    }

    private fun readTunnelBytes(): Pair<Long, Long> {
        try {
            val lines = java.io.File("/proc/net/dev").readLines()
            for (line in lines) {
                val trimmed = line.trim()
                if (trimmed.startsWith("tun0:")) {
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
