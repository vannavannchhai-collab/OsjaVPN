import Foundation
import NetworkExtension
import LibXray

class PacketTunnelProvider: NEPacketTunnelProvider {
    override func startTunnel(options: [String : NSObject]?, completionHandler: @escaping (Error?) -> Void) {
        let proto = self.protocolConfiguration as? NETunnelProviderProtocol
        let xrayJsonTemplate = proto?.providerConfiguration?["xrayJson"] as? String ?? ""

        let settings = NEPacketTunnelNetworkSettings(tunnelRemoteAddress: "127.0.0.1")
        let ipv4 = NEIPv4Settings(addresses: ["10.0.0.2"], subnetMasks: ["255.255.255.0"])
        ipv4.includedRoutes = [NEIPv4Route.default()]
        settings.ipv4Settings = ipv4
        settings.dnsSettings = NEDNSSettings(servers: ["1.1.1.1", "8.8.8.8"])
        settings.mtu = 1400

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
        if let fd = self.packetFlow.value(forKeyPath: "socket.fileDescriptor") as? Int32, fd >= 0 {
            return fd
        }
        // Fallback scan for utun file descriptor
        var ctlInfo = ctl_info()
        withUnsafeMutablePointer(to: &ctlInfo.ctl_name) {
            $0.withMemoryRebound(to: CChar.self, capacity: 96) { ptr in
                strcpy(ptr, "com.apple.net.utun_control")
            }
        }
        for fd in 0..<1024 {
            var addr = sockaddr_ctl()
            var len = socklen_t(MemoryLayout<sockaddr_ctl>.size)
            let ret = withUnsafeMutablePointer(to: &addr) {
                $0.withMemoryRebound(to: sockaddr.self, capacity: 1) {
                    getpeername(Int32(fd), $0, &len)
                }
            }
            if ret == 0 && addr.sc_family == AF_SYSTEM {
                return Int32(fd)
            }
        }
        return -1
    }
}
