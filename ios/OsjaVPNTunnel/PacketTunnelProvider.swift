import Darwin
import Foundation
import NetworkExtension
import LibXray

class PacketTunnelProvider: NEPacketTunnelProvider {
    private let sharedDefaults = UserDefaults(suiteName: "group.com.vannchhai.osjavpn")
    private var activeTunIfName: String?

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
        sharedDefaults?.removeObject(forKey: "tun_if_name")
        tlog("startTunnel")
        let proto = self.protocolConfiguration as? NETunnelProviderProtocol
        let xrayJsonTemplate = proto?.providerConfiguration?["xrayJson"] as? String ?? ""

        let settings = NEPacketTunnelNetworkSettings(tunnelRemoteAddress: "127.0.0.1")
        let ipv4 = NEIPv4Settings(addresses: ["10.131.0.2"], subnetMasks: ["255.255.255.252"])
        ipv4.includedRoutes = [NEIPv4Route.default()]
        settings.ipv4Settings = ipv4
        let dnsList = (proto?.providerConfiguration?["dnsServers"] as? [String]) ?? ["1.1.1.1", "8.8.8.8"]
        settings.dnsSettings = NEDNSSettings(servers: dnsList)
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

            let resolved = self.resolveTunFd()
            let tunFd = resolved.fd
            self.activeTunIfName = resolved.ifName
            if let ifName = resolved.ifName {
                self.sharedDefaults?.set(ifName, forKey: "tun_if_name")
                self.sharedDefaults?.synchronize()
            }
            self.tlog("tunFd=\(tunFd) if=\(resolved.ifName ?? "none")")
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
        sharedDefaults?.removeObject(forKey: "tun_if_name")
        activeTunIfName = nil
        completionHandler()
    }

    override func handleAppMessage(_ messageData: Data, completionHandler: ((Data?) -> Void)?) {
        let msg = String(data: messageData, encoding: .utf8) ?? ""
        if msg == "stats" {
            let stats = readInterfaceBytes(targetIf: activeTunIfName)
            let payload: [String: Any] = [
                "rx": stats.rx,
                "tx": stats.tx,
                "ifName": activeTunIfName ?? ""
            ]
            let data = try? JSONSerialization.data(withJSONObject: payload)
            completionHandler?(data)
            return
        }
        completionHandler?(nil)
    }

    private func readInterfaceBytes(targetIf: String?) -> (rx: UInt64, tx: UInt64) {
        var ifaddr: UnsafeMutablePointer<ifaddrs>?
        guard getifaddrs(&ifaddr) == 0, let firstAddr = ifaddr else { return (0, 0) }
        defer { freeifaddrs(ifaddr) }
        var rx: UInt64 = 0
        var tx: UInt64 = 0
        var ptr: UnsafeMutablePointer<ifaddrs>? = firstAddr
        while let cur = ptr {
            let addr = cur.pointee
            if let namePtr = addr.ifa_name,
               let sa = addr.ifa_addr,
               sa.pointee.sa_family == UInt8(AF_LINK),
               let dataPtr = addr.ifa_data {
                let name = String(cString: namePtr)
                let match = targetIf != nil ? (name == targetIf) : name.hasPrefix("utun")
                if match {
                    let networkData = dataPtr.assumingMemoryBound(to: if_data.self).pointee
                    rx &+= UInt64(networkData.ifi_ibytes)
                    tx &+= UInt64(networkData.ifi_obytes)
                }
            }
            ptr = cur.pointee.ifa_next
        }
        return (rx, tx)
    }

    private func resolveTunFd() -> (fd: Int32, ifName: String?) {
        for fd: Int32 in 3..<4096 {
            var ifName = [CChar](repeating: 0, count: 32)
            var len = socklen_t(ifName.count)
            if getsockopt(fd, 2, 2, &ifName, &len) == 0 {
                let name = String(cString: ifName)
                if name.hasPrefix("utun") {
                    return (fd, name)
                }
            }
        }
        return (-1, nil)
    }
}
