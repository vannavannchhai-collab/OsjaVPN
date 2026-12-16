package com.vannchhai.osjavpn

import android.net.Uri
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class VpnConfig(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val protocol: String,
    val host: String,
    val port: Int,
    val uuidOrPassword: String = "",
    val network: String = "tcp",
    val security: String = "none",
    val sni: String = "",
    val wsPath: String = "/",
    val flow: String = "",
    val pbk: String = "",
    val sid: String = "",
    val fp: String = "chrome",
    val rawUri: String,
    var pingMs: Int? = null
) {
    fun toXrayJson(tunFd: Int, dnsServer: String = "1.1.1.1"): String {
        val streamSettings = JSONObject().apply {
            put("network", network)
            if (security == "tls") {
                put("security", "tls")
                put("tlsSettings", JSONObject().apply {
                    put("serverName", sni.ifEmpty { host })
                    put("allowInsecure", false)
                    put("fingerprint", fp)
                })
            } else if (security == "reality") {
                put("security", "reality")
                put("realitySettings", JSONObject().apply {
                    put("serverName", sni.ifEmpty { host })
                    put("fingerprint", fp)
                    put("publicKey", pbk)
                    put("shortId", sid)
                })
            }
            if (network == "ws") {
                put("wsSettings", JSONObject().apply {
                    put("path", wsPath)
                    put("headers", JSONObject().apply { put("Host", sni.ifEmpty { host }) })
                })
            } else if (network == "grpc") {
                put("grpcSettings", JSONObject().apply {
                    put("serviceName", wsPath.trim('/'))
                })
            }
        }

        val outbound = JSONObject().apply {
            put("tag", "proxy")
            when (protocol) {
                "VLESS" -> {
                    put("protocol", "vless")
                    val user = JSONObject().apply {
                        put("id", uuidOrPassword)
                        put("encryption", "none")
                        if (flow.isNotEmpty()) put("flow", flow)
                    }
                    put("settings", JSONObject().apply {
                        put("vnext", JSONArray().put(JSONObject().apply {
                            put("address", host)
                            put("port", port)
                            put("users", JSONArray().put(user))
                        }))
                    })
                }
                "VMess" -> {
                    put("protocol", "vmess")
                    put("settings", JSONObject().apply {
                        put("vnext", JSONArray().put(JSONObject().apply {
                            put("address", host)
                            put("port", port)
                            put("users", JSONArray().put(JSONObject().apply {
                                put("id", uuidOrPassword)
                                put("alterId", 0)
                                put("security", "auto")
                            }))
                        }))
                    })
                }
                "Trojan" -> {
                    put("protocol", "trojan")
                    put("settings", JSONObject().apply {
                        put("servers", JSONArray().put(JSONObject().apply {
                            put("address", host)
                            put("port", port)
                            put("password", uuidOrPassword)
                        }))
                    })
                }
                else -> {
                    put("protocol", "shadowsocks")
                    put("settings", JSONObject().apply {
                        put("servers", JSONArray().put(JSONObject().apply {
                            put("address", host)
                            put("port", port)
                            put("method", "aes-256-gcm")
                            put("password", uuidOrPassword)
                        }))
                    })
                }
            }
            put("streamSettings", streamSettings)
        }

        val root = JSONObject().apply {
            put("env", JSONObject().apply {
                put("xray.tun.fd", tunFd.toString())
            })
            put("log", JSONObject().apply { put("loglevel", "warning") })
            put("dns", JSONObject().apply {
                put("servers", JSONArray().put(dnsServer).put("8.8.8.8"))
            })
            put("inbounds", JSONArray().put(JSONObject().apply {
                put("tag", "tun")
                put("protocol", "tun")
                put("settings", JSONObject().apply {
                    put("name", "tun0")
                    put("MTU", 1400)
                })
                put("sniffing", JSONObject().apply {
                    put("enabled", true)
                    put("destOverride", JSONArray().put("http").put("tls").put("quic"))
                })
            }))
            put("outbounds", JSONArray()
                .put(outbound)
                .put(JSONObject().apply { put("tag", "direct"); put("protocol", "freedom") })
                .put(JSONObject().apply { put("tag", "block"); put("protocol", "blackhole") })
            )
            put("routing", JSONObject().apply {
                put("domainStrategy", "AsIs")
                put("rules", JSONArray().put(JSONObject().apply {
                    put("type", "field")
                    put("ip", JSONArray().put("geoip:private"))
                    put("outboundTag", "direct")
                }))
            })
        }
        return root.toString()
    }

    companion object {
        fun parse(uriString: String): VpnConfig? {
            val trimmed = uriString.trim()
            if (trimmed.isEmpty()) return null

            return try {
                when {
                    trimmed.startsWith("vless://") || trimmed.startsWith("trojan://") -> {
                        val isVless = trimmed.startsWith("vless://")
                        val uri = Uri.parse(trimmed)
                        val host = uri.host ?: return null
                        val port = if (uri.port > 0) uri.port else 443
                        val name = uri.fragment?.takeIf { it.isNotBlank() } ?: "$host:$port"
                        val sni = uri.getQueryParameter("sni") ?: uri.getQueryParameter("host") ?: host
                        VpnConfig(
                            name = name,
                            protocol = if (isVless) "VLESS" else "Trojan",
                            host = host,
                            port = port,
                            uuidOrPassword = uri.userInfo ?: "",
                            network = uri.getQueryParameter("type") ?: "tcp",
                            security = uri.getQueryParameter("security") ?: "none",
                            sni = sni,
                            wsPath = uri.getQueryParameter("path") ?: "/",
                            flow = uri.getQueryParameter("flow") ?: "",
                            pbk = uri.getQueryParameter("pbk") ?: "",
                            sid = uri.getQueryParameter("sid") ?: "",
                            fp = uri.getQueryParameter("fp") ?: "chrome",
                            rawUri = trimmed
                        )
                    }
                    trimmed.startsWith("vmess://") -> {
                        val b64 = trimmed.removePrefix("vmess://")
                        val jsonStr = String(Base64.decode(b64, Base64.DEFAULT))
                        val json = JSONObject(jsonStr)
                        val host = json.optString("add")
                        if (host.isEmpty()) return null
                        val port = json.optString("port", "443").toIntOrNull() ?: 443
                        val name = json.optString("ps").ifEmpty { host }
                        VpnConfig(
                            name = name,
                            protocol = "VMess",
                            host = host,
                            port = port,
                            uuidOrPassword = json.optString("id"),
                            network = json.optString("net", "ws"),
                            security = json.optString("tls", "none"),
                            sni = json.optString("sni", json.optString("host", host)),
                            wsPath = json.optString("path", "/"),
                            rawUri = trimmed
                        )
                    }
                    trimmed.startsWith("ss://") -> {
                        val uri = Uri.parse(trimmed)
                        val host = uri.host ?: return null
                        val port = if (uri.port > 0) uri.port else 8388
                        val name = uri.fragment?.takeIf { it.isNotBlank() } ?: host
                        VpnConfig(
                            name = name,
                            protocol = "SS",
                            host = host,
                            port = port,
                            uuidOrPassword = uri.userInfo ?: "",
                            rawUri = trimmed
                        )
                    }
                    else -> null
                }
            } catch (_: Exception) {
                null
            }
        }
    }
}
