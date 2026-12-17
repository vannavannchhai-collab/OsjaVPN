import Foundation

enum VPNProtocol: String, Codable, CaseIterable {
    case vless = "VLESS"
    case vmess = "VMess"
    case trojan = "Trojan"
    case shadowsocks = "SS"
}

struct VPNConfig: Identifiable, Codable, Equatable {
    var id: UUID = UUID()
    var name: String
    var protocolType: VPNProtocol
    var server: String
    var port: Int
    var uuidOrPassword: String
    var network: String
    var security: String
    var sni: String
    var wsPath: String
    var flow: String
    var pbk: String
    var sid: String
    var fp: String
    var rawURI: String
    var pingMs: Int?

    static func parse(uri: String) -> VPNConfig? {
        let trimmed = uri.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return nil }

        if trimmed.hasPrefix("vless://") || trimmed.hasPrefix("trojan://") {
            let isVless = trimmed.hasPrefix("vless://")
            guard let components = URLComponents(string: trimmed),
                  let host = components.host else { return nil }
            let port = components.port ?? 443
            let user = components.user ?? ""
            let q = Dictionary(
                uniqueKeysWithValues: (components.queryItems ?? []).compactMap { item in
                    item.value.map { (item.name, $0) }
                }
            )
            let remark = components.fragment?.removingPercentEncoding ?? "\(host):\(port)"
            return VPNConfig(
                name: remark.isEmpty ? host : remark,
                protocolType: isVless ? .vless : .trojan,
                server: host,
                port: port,
                uuidOrPassword: user,
                network: q["type"] ?? "tcp",
                security: q["security"] ?? "none",
                sni: [q["sni"], q["host"]].compactMap({ $0 }).first(where: { !$0.isEmpty }) ?? host,
                wsPath: (q["path"]?.isEmpty == false ? q["path"]! : "/"),
                flow: q["flow"] ?? "",
                pbk: q["pbk"] ?? "",
                sid: q["sid"] ?? "",
                fp: q["fp"] ?? "chrome",
                rawURI: trimmed,
                pingMs: nil
            )
        } else if trimmed.hasPrefix("vmess://") {
            let b64 = String(trimmed.dropFirst("vmess://".count))
            if let data = Data(base64Encoded: b64),
               let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
               let add = json["add"] as? String {
                let portInt = Int("\(json["port"] ?? 443)") ?? 443
                let ps = (json["ps"] as? String) ?? add
                return VPNConfig(
                    name: ps,
                    protocolType: .vmess,
                    server: add,
                    port: portInt,
                    uuidOrPassword: (json["id"] as? String) ?? "",
                    network: (json["net"] as? String) ?? "ws",
                    security: (json["tls"] as? String) ?? "none",
                    sni: (json["sni"] as? String) ?? (json["host"] as? String) ?? add,
                    wsPath: (json["path"] as? String) ?? "/",
                    flow: "",
                    pbk: "",
                    sid: "",
                    fp: "chrome",
                    rawURI: trimmed,
                    pingMs: nil
                )
            }
        } else if trimmed.hasPrefix("ss://") {
            guard let components = URLComponents(string: trimmed),
                  let host = components.host else { return nil }
            let port = components.port ?? 8388
            let remark = components.fragment?.removingPercentEncoding ?? host
            return VPNConfig(
                name: remark,
                protocolType: .shadowsocks,
                server: host,
                port: port,
                uuidOrPassword: components.user ?? "",
                network: "tcp",
                security: "none",
                sni: host,
                wsPath: "/",
                flow: "",
                pbk: "",
                sid: "",
                fp: "chrome",
                rawURI: trimmed,
                pingMs: nil
            )
        }
        return nil
    }

    func toXrayJson(dnsServer: String = "1.1.1.1", blockAds: Bool = true) -> String {
        var streamSettings: [String: Any] = ["network": network]
        if security == "tls" {
            streamSettings["security"] = "tls"
            streamSettings["tlsSettings"] = [
                "serverName": sni,
                "allowInsecure": false,
                "fingerprint": fp
            ]
        } else if security == "reality" {
            streamSettings["security"] = "reality"
            streamSettings["realitySettings"] = [
                "serverName": sni,
                "fingerprint": fp,
                "publicKey": pbk,
                "shortId": sid
            ]
        }

        if network == "ws" {
            streamSettings["wsSettings"] = [
                "path": wsPath,
                "headers": ["Host": sni]
            ]
        } else if network == "grpc" {
            streamSettings["grpcSettings"] = ["serviceName": wsPath.trimmingCharacters(in: CharacterSet(charactersIn: "/"))]
        }

        let useLocalRelay = (protocolType == .vless && (security.isEmpty || security == "none"))
        let targetAddr = useLocalRelay ? "127.0.0.1" : server
        let targetPort = useLocalRelay ? 10810 : port

        let outbound: [String: Any]
        switch protocolType {
        case .vless:
            var user: [String: Any] = ["id": uuidOrPassword, "encryption": "none"]
            if !flow.isEmpty { user["flow"] = flow }
            outbound = [
                "tag": "proxy",
                "protocol": "vless",
                "settings": ["vnext": [["address": targetAddr, "port": targetPort, "users": [user]]]],
                "streamSettings": streamSettings
            ]
        case .vmess:
            outbound = [
                "tag": "proxy",
                "protocol": "vmess",
                "settings": ["vnext": [["address": server, "port": port, "users": [["id": uuidOrPassword, "alterId": 0, "security": "auto"]]]]],
                "streamSettings": streamSettings
            ]
        case .trojan:
            outbound = [
                "tag": "proxy",
                "protocol": "trojan",
                "settings": ["servers": [["address": server, "port": port, "password": uuidOrPassword]]],
                "streamSettings": streamSettings
            ]
        case .shadowsocks:
            outbound = [
                "tag": "proxy",
                "protocol": "shadowsocks",
                "settings": ["servers": [["address": server, "port": port, "method": "aes-256-gcm", "password": uuidOrPassword]]],
                "streamSettings": streamSettings
            ]
        }

        var inbounds: [[String: Any]] = [[
            "tag": "tun",
            "protocol": "tun",
            "settings": ["name": "utun", "MTU": 1500],
            "sniffing": ["enabled": true, "destOverride": ["http", "tls", "quic"]]
        ]]
        var rules: [[String: Any]] = [
            ["type": "field", "ip": ["10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16", "127.0.0.0/8", "169.254.0.0/16", "::1/128", "fc00::/7", "fe80::/10"], "outboundTag": "direct"]
        ]
        if useLocalRelay {
            inbounds.append([
                "tag": "vless-relay-in",
                "listen": "127.0.0.1",
                "port": 10810,
                "protocol": "dokodemo-door",
                "settings": [
                    "address": server,
                    "port": port,
                    "network": "tcp,udp"
                ]
            ])
            rules.insert([
                "type": "field",
                "inboundTag": ["vless-relay-in"],
                "outboundTag": "direct"
            ], at: 0)
        }

        if blockAds {
            let adDomains: [String] = [
                "domain:doubleclick.net",
                "domain:googlesyndication.com",
                "domain:googleadservices.com",
                "domain:adservice.google.com",
                "domain:pagead2.googlesyndication.com",
                "domain:ads.google.com",
                "domain:ads.youtube.com",
                "domain:adnxs.com",
                "domain:advertising.com",
                "domain:taboola.com",
                "domain:outbrain.com",
                "domain:popads.net",
                "domain:popcash.net",
                "domain:propellerads.com",
                "domain:adcolony.com",
                "domain:applovin.com",
                "domain:unityads.unity3d.com",
                "domain:vungle.com",
                "domain:ironsrc.com",
                "domain:chartboost.com",
                "domain:inmobi.com",
                "domain:criteo.com",
                "domain:scorecardresearch.com",
                "domain:quantserve.com",
                "domain:an.facebook.com",
                "domain:ads.tiktok.com",
                "domain:analytics.tiktok.com"
            ]
            rules.append([
                "type": "field",
                "domain": adDomains,
                "outboundTag": "block"
            ])
        }

        let root: [String: Any] = [
            "env": ["xray.tun.fd": "__TUN_FD__"],
            "log": ["loglevel": "warning"],
            "policy": ["levels": ["0": ["bufferSize": 64, "connIdle": 60]]],
            "dns": ["servers": blockAds ? ["94.140.14.14", "94.140.15.15"] : [dnsServer, "8.8.8.8"]],
            "inbounds": inbounds,
            "outbounds": [
                outbound,
                ["tag": "direct", "protocol": "freedom"],
                ["tag": "block", "protocol": "blackhole"]
            ],
            "routing": [
                "domainStrategy": "AsIs",
                "rules": rules
            ]
        ]

        guard let data = try? JSONSerialization.data(withJSONObject: root),
              let str = String(data: data, encoding: .utf8) else {
            return "{}"
        }
        return str
    }
}
