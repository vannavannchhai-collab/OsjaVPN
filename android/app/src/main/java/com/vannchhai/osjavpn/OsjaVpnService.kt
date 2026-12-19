package com.vannchhai.osjavpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import libXray.LibXray
import org.json.JSONObject
import kotlin.concurrent.thread

class OsjaVpnService : VpnService() {
    private var vpnInterface: ParcelFileDescriptor? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopVpn()
            return START_NOT_STICKY
        }

        val serverName = intent?.getStringExtra("SERVER_NAME") ?: "OsjaVPN"
        val rawUri = intent?.getStringExtra("RAW_URI") ?: ""
        val blockAds = intent?.getBooleanExtra("BLOCK_ADS", true) ?: true
        startForegroundNotification(serverName)

        val builder = Builder()
            .setSession(serverName)
            .addAddress("10.0.0.2", 24)
            .addDnsServer(if (blockAds) "94.140.14.14" else "1.1.1.1")
            .addDnsServer(if (blockAds) "94.140.15.15" else "8.8.8.8")
            .addRoute("0.0.0.0", 0)
            .setMtu(1400)

        try {
            builder.addDisallowedApplication(packageName)
        } catch (_: Exception) {}

        vpnInterface = builder.establish()
        val fd = vpnInterface?.fd ?: -1

        if (fd >= 0) {
            val cfg = VpnConfig.parse(rawUri)
            if (cfg != null) {
                val xrayJson = cfg.toXrayJson(fd, blockAds = blockAds)
                thread {
                    try {
                        val req = JSONObject().apply {
                            put("apiVersion", 3)
                            put("method", "runXray")
                            put("payload", JSONObject().apply {
                                put("xrayJson", xrayJson)
                            })
                        }
                        LibXray.invoke(req.toString())
                    } catch (_: Exception) {}
                }
            }
        }

        connectedAtMs = android.os.SystemClock.elapsedRealtime()
        isRunning = true
        return START_STICKY
    }

    private fun stopVpn() {
        isRunning = false
        connectedAtMs = 0L
        getSharedPreferences("osjavpn", MODE_PRIVATE).edit()
            .putLong("total_rx_bytes", 0L)
            .putLong("total_tx_bytes", 0L)
            .apply()
        try {
            LibXray.invoke("{\"apiVersion\":3,\"method\":\"stopXray\"}")
        } catch (_: Exception) {}
        try {
            vpnInterface?.close()
        } catch (_: Exception) {}
        vpnInterface = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun startForegroundNotification(serverName: String) {
        val channelId = "osjavpn_tunnel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "OsjaVPN Connection",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, channelId)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        val notification = builder
            .setContentTitle("OsjaVPN Connected (Xray)")
            .setContentText("Active: $serverName")
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .build()
        startForeground(101, notification)
    }

    override fun onDestroy() {
        stopVpn()
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.vannchhai.osjavpn.STOP"
        @Volatile
        var isRunning = false
        @Volatile
        var connectedAtMs: Long = 0L
    }
}
