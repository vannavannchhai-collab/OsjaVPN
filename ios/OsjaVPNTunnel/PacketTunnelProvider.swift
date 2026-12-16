import Foundation
import NetworkExtension
import LibXray

class PacketTunnelProvider: NEPacketTunnelProvider {
    private let sharedDefaults = UserDefaults(suiteName: "group.com.vannchhai.osjavpn")

    private func tlog(_ msg: String) {
        var list = sharedDefaults?.stringArray(forKey: "tunnel_logs") ?? []
        list.insert("[Tunnel] \(msg)", at: 0)
        if list.count > 20 { list = Array(list.prefix(20)) }
        sharedDefaults?.set(list, forKey: "tunnel_logs")
        sharedDefaults?.synchronize()
    }

    override init() {
        setenv("GOGC", "20", 1)
        setenv("GOMEMLIMIT", "24MiB", 1)
        super.init()
    }

    override func startTunnel(options: [String : NSObject]?, completionHandler: @escaping (Error?) -> Void) {
        sharedDefaults?.removeObject(forKey: "tunnel_logs")
        tlog("startTunnel")
        let proto = self.protocolConfiguration as? NETunnelProviderProtocol
        let xrayJsonTemplate = proto?.providerConfiguration?["xrayJson"] as? String ?? ""

        let settings = NEPacketTunnelNetworkSettings(tunnelRemoteAddress: "127.0.0.1")
        let ipv4 = NEIPv4Settings(addresses: ["10.131.0.2"], subnetMasks: ["255.255.255.252"])
        ipv4.includedRoutes = [NEIPv4Route.default()]
        settings.ipv4Settings = ipv4
        settings.dnsSettings = NEDNSSettings(servers: ["1.1.1.1", "8.8.8.8"])
        settings.mtu = 1500

        setTunnelNetworkSettings(settings) { [weak self] error in
            if let error {
                completionHandler(error)
                return
            }
            guard let self else {
                completionHandler(nil)
                return
            }

            let tunFd = self.resolveTunFd()
            self.tlog("tunFd=\(tunFd)")
            if tunFd < 0 {
                completionHandler(NSError(domain: "OsjaVPN", code: -2, userInfo: [NSLocalizedDescriptionKey: "Cannot find utun file descriptor"]))
                return
            }
            let finalXrayJson = xrayJsonTemplate.replacingOccurrences(of: "__TUN_FD__", with: "\(tunFd)")

            let invokeReq: [String: Any] = [
                "apiVersion": 3,
                "method": "runXray",
                "payload": [
                    "xrayJson": finalXrayJson
                ]
            ]

            if let reqData = try? JSONSerialization.data(withJSONObject: invokeReq),
               let reqStr = String(data: reqData, encoding: .utf8) {
                let resStr = LibXrayInvoke(reqStr)
                self.tlog("LibXrayInvoke: \(resStr)")
                if let resData = resStr.data(using: .utf8),
                   let resJson = try? JSONSerialization.jsonObject(with: resData) as? [String: Any],
                   let success = resJson["success"] as? Bool, !success {
                    let msg = (resJson["error"] as? String) ?? "Failed to start Xray core"
                    completionHandler(NSError(domain: "OsjaVPN", code: -1, userInfo: [NSLocalizedDescriptionKey: msg]))
                    return
                }
            }

            completionHandler(nil)
        }
    }

    override func stopTunnel(with reason: NEProviderStopReason, completionHandler: @escaping () -> Void) {
        let stopReq = "{\"apiVersion\":3,\"method\":\"stopXray\"}"
        _ = LibXrayInvoke(stopReq)
        completionHandler()
    }

    private func resolveTunFd() -> Int32 {
        // Scan for utun file descriptor using POSIX getsockopt (crash-free on iOS 16+)
        for fd: Int32 in 3..<4096 {
            var ifName = [CChar](repeating: 0, count: 32)
            var len = socklen_t(ifName.count)
            // SYSPROTO_CONTROL = 2, UTUN_OPT_IFNAME = 2
            if getsockopt(fd, 2, 2, &ifName, &len) == 0 {
                let name = String(cString: ifName)
                if name.hasPrefix("utun") {
                    return fd
                }
            }
        }
        return -1
    }
}
