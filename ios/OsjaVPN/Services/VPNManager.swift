import Foundation
import Network
import NetworkExtension
import SwiftUI

@MainActor
class VPNManager: ObservableObject {
    @Published var configs: [VPNConfig] = []
    @Published var selectedConfigID: UUID?
    @Published var isConnected: Bool = false
    @Published var isConnecting: Bool = false
    @Published var statusText: String = "ភ្ជាប់ VPN"
    @Published var connectedSeconds: Int = 0
    @Published var downloadMbps: Double = 0.0
    @Published var uploadMbps: Double = 0.0
    @Published var lastError: String?
    @Published var logs: [String] = []

    private let storageKey = "osjavpn_configs_v1"
    private let selectedKey = "osjavpn_selected_v1"
    private var timer: Timer?

    var selectedConfig: VPNConfig? {
        configs.first(where: { $0.id == selectedConfigID }) ?? configs.first
    }

    init() {
        loadConfigs()
        observeVPNStatus()
    }

    func log(_ msg: String) {
        let df = DateFormatter()
        df.dateFormat = "HH:mm:ss"
        logs.insert("[\(df.string(from: Date()))] \(msg)", at: 0)
        if logs.count > 50 { logs.removeLast() }
    }

    func loadConfigs() {
        if let data = UserDefaults.standard.data(forKey: storageKey),
           let decoded = try? JSONDecoder().decode([VPNConfig].self, from: data) {
            configs = decoded
        }
        if let idStr = UserDefaults.standard.string(forKey: selectedKey),
           let uuid = UUID(uuidString: idStr) {
            selectedConfigID = uuid
        } else {
            selectedConfigID = configs.first?.id
        }
    }

    func saveConfigs() {
        if let data = try? JSONEncoder().encode(configs) {
            UserDefaults.standard.set(data, forKey: storageKey)
        }
        if let selectedConfigID {
            UserDefaults.standard.set(selectedConfigID.uuidString, forKey: selectedKey)
        }
    }

    func importFromText(_ text: String) -> Int {
        let lines = text.components(separatedBy: .newlines)
        var added = 0
        for line in lines {
            if let cfg = VPNConfig.parse(uri: line) {
                if !configs.contains(where: { $0.rawURI == cfg.rawURI }) {
                    configs.append(cfg)
                    if selectedConfigID == nil {
                        selectedConfigID = cfg.id
                    }
                    added += 1
                }
            }
        }
        if added > 0 {
            saveConfigs()
            log("Imported \(added) server(s)")
        }
        return added
    }

    func importSubscription(urlString: String) async -> Int {
        guard let url = URL(string: urlString.trimmingCharacters(in: .whitespacesAndNewlines)) else {
            lastError = "Invalid Subscription URL"
            return 0
        }
        do {
            let (data, _) = try await URLSession.shared.data(from: url)
            guard let raw = String(data: data, encoding: .utf8) else { return 0 }
            if let decodedData = Data(base64Encoded: raw.trimmingCharacters(in: .whitespacesAndNewlines)),
               let decodedText = String(data: decodedData, encoding: .utf8) {
                return importFromText(decodedText)
            }
            return importFromText(raw)
        } catch {
            lastError = error.localizedDescription
            log("Sub error: \(error.localizedDescription)")
            return 0
        }
    }

    func deleteConfig(_ config: VPNConfig) {
        configs.removeAll { $0.id == config.id }
        if selectedConfigID == config.id {
            selectedConfigID = configs.first?.id
        }
        saveConfigs()
    }

    func pingAll() {
        log("Pinging \(configs.count) server(s)...")
        for index in configs.indices {
            let config = configs[index]
            measureTCPPing(host: config.server, port: config.port) { [weak self] ms in
                Task { @MainActor in
                    guard let self, let idx = self.configs.firstIndex(where: { $0.id == config.id }) else { return }
                    self.configs[idx].pingMs = ms
                }
            }
        }
    }

    private func measureTCPPing(host: String, port: Int, completion: @escaping (Int) -> Void) {
        let start = Date()
        let nwHost = NWEndpoint.Host(host)
        guard let nwPort = NWEndpoint.Port(rawValue: UInt16(clamping: port)) else {
            completion(-1)
            return
        }
        let conn = NWConnection(host: nwHost, port: nwPort, using: .tcp)
        conn.stateUpdateHandler = { state in
            switch state {
            case .ready:
                let ms = Int(Date().timeIntervalSince(start) * 1000)
                conn.cancel()
                completion(max(1, ms))
            case .failed, .cancelled:
                conn.cancel()
                completion(-1)
            default:
                break
            }
        }
        conn.start(queue: .global(qos: .utility))
        DispatchQueue.global().asyncAfter(deadline: .now() + 4.0) {
            if conn.state != .ready {
                conn.cancel()
            }
        }
    }

    func toggleConnection() {
        guard let config = selectedConfig else {
            lastError = "សូមបន្ថែមម៉ាស៊ីនមេជាមុនសិន"
            return
        }
        lastError = nil

        if isConnected || isConnecting {
            disconnect()
        } else {
            connect(config: config)
        }
    }

    private func connect(config: VPNConfig) {
        isConnecting = true
        statusText = "កំពុងភ្ជាប់..."
        log("Connecting to \(config.name) (\(config.server):\(config.port))")

        let xrayJson = config.toXrayJson()

        NETunnelProviderManager.loadAllFromPreferences { [weak self] managers, error in
            Task { @MainActor in
                guard let self else { return }
                if let error {
                    self.isConnecting = false
                    self.statusText = "ភ្ជាប់ VPN"
                    self.lastError = "NetworkExtension: \(error.localizedDescription)"
                    self.log("Error: \(error.localizedDescription)")
                    return
                }

                let manager = managers?.first ?? NETunnelProviderManager()
                let proto = NETunnelProviderProtocol()
                proto.providerBundleIdentifier = "com.vannchhai.osjavpn.tunnel"
                proto.serverAddress = "\(config.server):\(config.port)"
                proto.providerConfiguration = [
                    "rawURI": config.rawURI,
                    "xrayJson": xrayJson
                ]

                manager.protocolConfiguration = proto
                manager.localizedDescription = "OsjaVPN (\(config.name))"
                manager.isEnabled = true

                manager.saveToPreferences { saveError in
                    Task { @MainActor in
                        if let saveError {
                            self.isConnecting = false
                            self.statusText = "ភ្ជាប់ VPN"
                            self.lastError = saveError.localizedDescription
                            return
                        }
                        manager.loadFromPreferences { _ in
                            do {
                                try manager.connection.startVPNTunnel()
                            } catch {
                                Task { @MainActor in
                                    self.isConnecting = false
                                    self.statusText = "ភ្ជាប់ VPN"
                                    self.lastError = error.localizedDescription
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private func disconnect() {
        NETunnelProviderManager.loadAllFromPreferences { managers, _ in
            managers?.forEach { $0.connection.stopVPNTunnel() }
        }
        isConnected = false
        isConnecting = false
        statusText = "ភ្ជាប់ VPN"
        downloadMbps = 0.0
        uploadMbps = 0.0
        stopTimer()
        log("Disconnected")
    }

    private func observeVPNStatus() {
        NotificationCenter.default.addObserver(
            forName: .NEVPNStatusDidChange,
            object: nil,
            queue: .main
        ) { [weak self] notification in
            guard let conn = notification.object as? NEVPNConnection else { return }
            Task { @MainActor in
                guard let self else { return }
                switch conn.status {
                case .connected:
                    self.isConnected = true
                    self.isConnecting = false
                    self.statusText = "បានភ្ជាប់"
                    self.startTimer()
                    self.log("Xray-core Tunnel Connected")
                case .connecting, .reasserting:
                    self.isConnected = false
                    self.isConnecting = true
                    self.statusText = "កំពុងភ្ជាប់..."
                case .disconnecting:
                    self.statusText = "កំពុងផ្តាច់..."
                case .disconnected, .invalid:
                    self.isConnected = false
                    self.isConnecting = false
                    self.statusText = "ភ្ជាប់ VPN"
                    self.downloadMbps = 0.0
                    self.uploadMbps = 0.0
                    self.stopTimer()
                @unknown default:
                    break
                }
            }
        }
    }

    private func startTimer() {
        timer?.invalidate()
        connectedSeconds = 0
        timer = Timer.scheduledTimer(withTimeInterval: 1.0, repeats: true) { [weak self] _ in
            Task { @MainActor in
                self?.connectedSeconds += 1
            }
        }
    }

    private func stopTimer() {
        timer?.invalidate()
        timer = nil
        connectedSeconds = 0
    }
}
