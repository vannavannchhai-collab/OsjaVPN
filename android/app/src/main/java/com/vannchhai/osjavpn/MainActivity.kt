package com.vannchhai.osjavpn

import android.animation.Animator
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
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
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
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
    private var blockAds = true
    private var connectedSeconds = 0

    private lateinit var contentContainer: FrameLayout
    private val navViews = mutableListOf<TextView>()
    private val activeAnimators = mutableListOf<Animator>()
    private val persistentAnimators = mutableListOf<Animator>()
    private lateinit var timerText: TextView
    private lateinit var downTxt: TextView
    private lateinit var upTxt: TextView
    private var lastRxBytes: Long = 0L
    private var lastTxBytes: Long = 0L
    private var totalRxBytes: Long = 0L
    private var totalTxBytes: Long = 0L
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
                    lastRxBytes = rx
                    lastTxBytes = tx
                    hasBaselineBytes = true
                }
                val dRx = if (rx >= lastRxBytes) rx - lastRxBytes else 0L
                val dTx = if (tx >= lastTxBytes) tx - lastTxBytes else 0L
                lastRxBytes = rx
                lastTxBytes = tx
                if (dRx > 0L || dTx > 0L) {
                    totalRxBytes += dRx
                    totalTxBytes += dTx
                    saveTrafficStats()
                }
                val downMbps = dRx * 8.0 / 1_000_000.0
                val upMbps = dTx * 8.0 / 1_000_000.0
                if (::timerText.isInitialized) {
                    timerText.text = "⏱  ${formatDuration(connectedSeconds)}"
                    popView(timerText, 1.07f, 220L)
                }
                if (::downTxt.isInitialized) {
                    downTxt.text = String.format("⬇  %.2f Mbps\nទាញយក • %s", downMbps, formatBytes(totalRxBytes))
                }
                if (::upTxt.isInitialized) {
                    upTxt.text = String.format("⬆  %.2f Mbps\nបង្ហោះ • %s", upMbps, formatBytes(totalTxBytes))
                }
                handler.postDelayed(this, 1000)
            } else {
                resetTotalData()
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
        if (OsjaVpnService.isRunning) {
            loadTrafficStats()
        } else {
            resetTotalData()
        }
        buildRootUI()
        renderTab()
        pingSelectedServer()
    }

    override fun onResume() {
        super.onResume()
        if (OsjaVpnService.isRunning) {
            handler.removeCallbacks(timerRunnable)
            handler.post(timerRunnable)
        } else {
            resetTotalData()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(timerRunnable)
        clearTabAnimators()
        persistentAnimators.forEach { it.cancel() }
        persistentAnimators.clear()
    }

    private fun loadTrafficStats() {
        val prefs = getSharedPreferences("osjavpn", MODE_PRIVATE)
        totalRxBytes = prefs.getLong("total_rx_bytes", 0L).coerceAtLeast(0L)
        totalTxBytes = prefs.getLong("total_tx_bytes", 0L).coerceAtLeast(0L)
    }

    private fun saveTrafficStats() {
        getSharedPreferences("osjavpn", MODE_PRIVATE).edit()
            .putLong("total_rx_bytes", totalRxBytes)
            .putLong("total_tx_bytes", totalTxBytes)
            .apply()
    }

    private fun resetTotalData() {
        totalRxBytes = 0L
        totalTxBytes = 0L
        hasBaselineBytes = false
        saveTrafficStats()
    }

    private fun clearTabAnimators() {
        activeAnimators.forEach { it.cancel() }
        activeAnimators.clear()
    }

    private fun track(anim: Animator, persistent: Boolean = false): Animator {
        if (persistent) persistentAnimators.add(anim) else activeAnimators.add(anim)
        anim.start()
        return anim
    }

    private fun popView(view: View, scale: Float = 1.12f, durationMs: Long = 260L) {
        view.animate().cancel()
        view.scaleX = scale
        view.scaleY = scale
        view.animate()
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(durationMs)
            .setInterpolator(OvershootInterpolator(2.0f))
            .start()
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
        track(ObjectAnimator.ofFloat(bgView, "scaleX", 1.0f, 1.06f).apply {
            duration = 14000L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            interpolator = AccelerateDecelerateInterpolator()
        }, persistent = true)
        track(ObjectAnimator.ofFloat(bgView, "scaleY", 1.0f, 1.06f).apply {
            duration = 14000L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            interpolator = AccelerateDecelerateInterpolator()
        }, persistent = true)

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
            setOnClickListener {
                popView(it, 0.85f, 240L)
                showAddDialog()
            }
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
        track(ObjectAnimator.ofFloat(title, "translationY", -dpf(3f), dpf(3f)).apply {
            duration = 2600L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            interpolator = AccelerateDecelerateInterpolator()
        }, persistent = true)

        val bellBtn = TextView(this).apply {
            text = "📊"
            textSize = 17f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = glassCard(20f, Color.parseColor("#33FFFFFF"), "#CC0F1C38")
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
            setOnClickListener {
                popView(it, 0.85f, 240L)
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
                    popView(it, 1.14f, 280L)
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
                tv.animate().scaleX(1.04f).scaleY(1.04f).setDuration(220L).setInterpolator(OvershootInterpolator()).start()
            } else {
                tv.background = null
                tv.setTextColor(Color.parseColor("#CCFFFFFF"))
                tv.animate().scaleX(1.0f).scaleY(1.0f).setDuration(180L).start()
            }
        }
    }

    private fun renderTab() {
        clearTabAnimators()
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
        val accentColorHex = if (connected) "#00E676" else "#00E5FF"
        val statusBadge = TextView(this).apply {
            text = if (connected) (if (blockAds) "● PROTECTED • ADBLOCK ON" else "● PROTECTED • XRAY TUN") else "● READY TO CONNECT"
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor(accentColorHex))
            background = glassCard(20f, Color.parseColor(if (connected) "#6600E676" else "#5500E5FF"), "#CC0A152B")
            setPadding(dp(16), dp(6), dp(16), dp(6))
            translationY = -dpf(14f)
            alpha = 0f
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(18) }
        }
        col.addView(statusBadge)
        statusBadge.animate().translationY(0f).alpha(1f).setDuration(420L).setInterpolator(OvershootInterpolator()).start()
        track(ObjectAnimator.ofFloat(statusBadge, "alpha", 1f, 0.72f).apply {
            duration = 1400L
            startDelay = 450L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
        })

        val frameSize = dp(212)
        val powerFrame = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(frameSize, frameSize).apply {
                bottomMargin = dp(12)
            }
            scaleX = 0.82f
            scaleY = 0.82f
            alpha = 0f
        }
        powerFrame.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(520L).setInterpolator(OvershootInterpolator(1.6f)).start()

        val rippleRing = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.TRANSPARENT)
                setStroke(dp(3), Color.parseColor(accentColorHex))
            }
            val s = dp(156)
            layoutParams = FrameLayout.LayoutParams(s, s, Gravity.CENTER)
        }
        powerFrame.addView(rippleRing)
        val rippleSet = AnimatorSet().apply {
            playTogether(
                ObjectAnimator.ofFloat(rippleRing, "scaleX", 1.0f, 1.46f).apply {
                    duration = 2100L; repeatCount = ValueAnimator.INFINITE; interpolator = DecelerateInterpolator()
                },
                ObjectAnimator.ofFloat(rippleRing, "scaleY", 1.0f, 1.46f).apply {
                    duration = 2100L; repeatCount = ValueAnimator.INFINITE; interpolator = DecelerateInterpolator()
                },
                ObjectAnimator.ofFloat(rippleRing, "alpha", 0.72f, 0.0f).apply {
                    duration = 2100L; repeatCount = ValueAnimator.INFINITE; interpolator = DecelerateInterpolator()
                }
            )
        }
        track(rippleSet)

        val orbitRing = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                gradientType = GradientDrawable.SWEEP_GRADIENT
                colors = intArrayOf(
                    Color.TRANSPARENT,
                    Color.parseColor(accentColorHex),
                    Color.parseColor("#2979FF"),
                    Color.TRANSPARENT
                )
            }
            val s = dp(170)
            layoutParams = FrameLayout.LayoutParams(s, s, Gravity.CENTER)
            alpha = 0.75f
        }
        powerFrame.addView(orbitRing)
        track(ObjectAnimator.ofFloat(orbitRing, "rotation", 0f, 360f).apply {
            duration = if (connected) 3600L else 6500L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
        })

        val dashRing = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.TRANSPARENT)
                setStroke(dp(2), Color.parseColor(if (connected) "#9900E676" else "#8800E5FF"), dpf(8f), dpf(10f))
            }
            val s = dp(186)
            layoutParams = FrameLayout.LayoutParams(s, s, Gravity.CENTER)
        }
        powerFrame.addView(dashRing)
        track(ObjectAnimator.ofFloat(dashRing, "rotation", 360f, 0f).apply {
            duration = 12000L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
        })

        val powerBtn = Button(this).apply {
            text = if (connected) "⏻\nបានភ្ជាប់" else "⏻\nភ្ជាប់ VPN"
            textSize = 16f
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor(if (connected) "#EC0A3E2A" else "#EC091D44"))
                setStroke(dp(5), Color.parseColor(accentColorHex))
            }
            val size = dp(150)
            layoutParams = FrameLayout.LayoutParams(size, size, Gravity.CENTER)
            setOnClickListener {
                popView(it, 0.88f, 260L)
                toggleVpn()
            }
        }
        powerFrame.addView(powerBtn)
        track(ObjectAnimator.ofFloat(powerBtn, "scaleX", 0.97f, 1.03f).apply {
            duration = 1800L; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE
            interpolator = AccelerateDecelerateInterpolator()
        })
        track(ObjectAnimator.ofFloat(powerBtn, "scaleY", 0.97f, 1.03f).apply {
            duration = 1800L; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE
            interpolator = AccelerateDecelerateInterpolator()
        })
        col.addView(powerFrame)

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
            translationY = dpf(28f)
            alpha = 0f
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
            setOnClickListener {
                popView(it, 0.96f, 200L)
                currentTab = 1
                renderTab()
            }
        }
        val serverInfo = TextView(this).apply {
            text = if (active != null) {
                "🌐  ${active.name}\n      ${active.protocol} • Xray Tunnel"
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
            setOnClickListener {
                popView(it, 0.85f, 240L)
                pingSelectedServer()
            }
        }
        serverRow.addView(serverInfo)
        serverRow.addView(pingPill)
        col.addView(serverRow)
        serverRow.animate().translationY(0f).alpha(1f).setStartDelay(100L).setDuration(420L).setInterpolator(DecelerateInterpolator()).start()

        val speedCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = glassCard(22f)
            setPadding(dp(10), dp(14), dp(10), dp(14))
            translationY = dpf(38f)
            alpha = 0f
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        }
        downTxt = TextView(this).apply {
            text = "⬇  0.00 Mbps\nទាញយក • ${formatBytes(totalRxBytes)}"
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
            text = "⬆  0.00 Mbps\nបង្ហោះ • ${formatBytes(totalTxBytes)}"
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
        speedCard.animate().translationY(0f).alpha(1f).setStartDelay(170L).setDuration(420L).setInterpolator(DecelerateInterpolator()).start()

        track(ObjectAnimator.ofFloat(downTxt, "translationY", -dpf(2f), dpf(3.5f)).apply {
            duration = 1200L; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE
            interpolator = AccelerateDecelerateInterpolator()
        })
        track(ObjectAnimator.ofFloat(upTxt, "translationY", dpf(2f), -dpf(3.5f)).apply {
            duration = 1200L; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE
            interpolator = AccelerateDecelerateInterpolator()
        })

        timerText = TextView(this).apply {
            text = "⏱  ${formatDuration(connectedSeconds)}"
            textSize = 15.5f
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            background = glassCard(24f, Color.parseColor(if (connected) "#7700E676" else "#38FFFFFF"))
            setPadding(dp(26), dp(10), dp(26), dp(10))
            gravity = Gravity.CENTER
            translationY = dpf(44f)
            alpha = 0f
        }
        col.addView(timerText)
        timerText.animate().translationY(0f).alpha(1f).setStartDelay(240L).setDuration(420L).setInterpolator(OvershootInterpolator()).start()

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
            translationY = -dpf(14f)
            alpha = 0f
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
            setOnClickListener {
                popView(it, 0.90f, 220L)
                syncFromGitHubRaw()
            }
        }
        val pasteBtn = Button(this).apply {
            text = "Clipboard"
            textSize = 12f
            setTextColor(Color.WHITE)
            background = glassCard(16f, Color.parseColor("#33FFFFFF"), "#CC152442")
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) }
            setOnClickListener {
                popView(it, 0.90f, 220L)
                importFromClipboard()
            }
        }
        val pingBtn = Button(this).apply {
            text = "Ping"
            textSize = 12f
            setTextColor(Color.parseColor("#00E5FF"))
            background = glassCard(16f, Color.parseColor("#5500E5FF"), "#CC152442")
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.8f)
            setOnClickListener {
                popView(it, 0.90f, 220L)
                pingAllServers()
            }
        }
        btnRow.addView(syncBtn)
        btnRow.addView(pasteBtn)
        btnRow.addView(pingBtn)
        col.addView(btnRow)
        btnRow.animate().translationY(0f).alpha(1f).setDuration(350L).setInterpolator(DecelerateInterpolator()).start()

        configs.forEachIndexed { idx, cfg ->
            val isSelected = cfg.id == (selectedId ?: configs.firstOrNull()?.id)
            val pingLabel = cfg.pingMs?.let { if (it > 0) " • ${it} ms" else " • Timeout" } ?: ""
            val card = TextView(this).apply {
                text = "${if (isSelected) "✓ " else ""}${cfg.name}\n${cfg.protocol} • Xray Tunnel$pingLabel"
                textSize = 14f
                setTextColor(Color.WHITE)
                background = glassCard(18f, Color.parseColor(if (isSelected) "#00E5FF" else "#33FFFFFF"), if (isSelected) "#CC112A4A" else "#CC0B162C")
                setPadding(dp(16), dp(14), dp(16), dp(14))
                translationX = dpf(55f)
                alpha = 0f
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(10) }
                setOnClickListener {
                    popView(it, 0.94f, 180L)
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
            card.animate()
                .translationX(0f)
                .alpha(1f)
                .setStartDelay((idx.coerceAtMost(8) * 60L))
                .setDuration(420L)
                .setInterpolator(OvershootInterpolator(1.1f))
                .start()

            if (isSelected) {
                track(ObjectAnimator.ofFloat(card, "alpha", 1f, 0.80f).apply {
                    duration = 1600L
                    startDelay = 500L
                    repeatCount = ValueAnimator.INFINITE
                    repeatMode = ValueAnimator.REVERSE
                })
            }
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
                "ទាញយកសរុប: ${formatBytes(totalRxBytes)}\n" +
                "បង្ហោះសរុប: ${formatBytes(totalTxBytes)}\n" +
                "ចំនួនម៉ាស៊ីនមេសរុប: ${configs.size}"
            textSize = 15f
            setTextColor(Color.WHITE)
            background = glassCard(20f)
            setPadding(dp(18), dp(18), dp(18), dp(18))
            scaleX = 0.88f
            scaleY = 0.88f
            alpha = 0f
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(16) }
        }
        contentContainer.addView(info)
        info.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(420L).setInterpolator(OvershootInterpolator(1.2f)).start()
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
            translationY = dpf(24f)
            alpha = 0f
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(4); bottomMargin = dp(16) }
            setOnClickListener {
                popView(it, 0.92f, 220L)
                syncFromGitHubRaw()
            }
        }
        val adCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = glassCard(20f, Color.parseColor(if (blockAds) "#6600E676" else "#33FFFFFF"))
            setPadding(dp(18), dp(14), dp(18), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(14) }
        }
        val adLabel = TextView(this).apply {
            text = "🛡️ បិទពាណិជ្ជកម្ម (Block Ads)\nAdGuard DNS + Xray Blackhole"
            textSize = 13.5f
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val adSwitch = Switch(this).apply {
            isChecked = blockAds
            setOnCheckedChangeListener { _, checked ->
                blockAds = checked
                getSharedPreferences("osjavpn", MODE_PRIVATE).edit()
                    .putBoolean("block_ads", checked)
                    .apply()
                popView(adCard, 1.03f, 220L)
                Toast.makeText(
                    this@MainActivity,
                    if (checked) "Block Ads: ON (ភ្ជាប់ឡើងវិញដើម្បីអនុវត្ត)" else "Block Ads: OFF",
                    Toast.LENGTH_SHORT
                ).show()
                renderTab()
            }
        }
        adCard.addView(adLabel)
        adCard.addView(adSwitch)
        col.addView(adCard)
        adCard.animate().translationY(0f).alpha(1f).setDuration(360L).start()

        val info = TextView(this).apply {
            text = "OsjaVPN v1.0.0\n\n• Core: Xray-core (libXray TUN)\n• Block Ads: ${if (blockAds) "ON (AdGuard DNS)" else "OFF"}\n• DNS: ${if (blockAds) "94.140.14.14 / 94.140.15.15" else "1.1.1.1 / 8.8.8.8"}\n• MTU: 1400\n• Protocols: VLESS, VMess, Trojan, SS"
            textSize = 14f
            setTextColor(Color.WHITE)
            background = glassCard(20f)
            setPadding(dp(18), dp(18), dp(18), dp(18))
            translationY = dpf(36f)
            alpha = 0f
        }
        col.addView(saveUrlBtn)
        col.addView(info)
        contentContainer.addView(col)
        saveUrlBtn.animate().translationY(0f).alpha(1f).setDuration(380L).setInterpolator(DecelerateInterpolator()).start()
        info.animate().translationY(0f).alpha(1f).setStartDelay(90L).setDuration(420L).setInterpolator(OvershootInterpolator()).start()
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
            resetTotalData()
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
            putExtra("BLOCK_ADS", blockAds)
        }
        startService(intent)
        OsjaVpnService.connectedAtMs = android.os.SystemClock.elapsedRealtime()
        OsjaVpnService.isRunning = true
        connectedSeconds = 0
        resetTotalData()
        val initBytes = readTunnelBytes()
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
        blockAds = prefs.getBoolean("block_ads", true)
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
