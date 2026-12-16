import SwiftUI

enum OsjaTab: Int {
    case home, servers, stats, settings
}

struct ContentView: View {
    @EnvironmentObject var vpn: VPNManager
    @State private var selectedTab: OsjaTab = .home
    @State private var showImportSheet = false
    @State private var importText = ""
    @State private var subURL = ""
    @State private var isImportingSub = false
    @State private var dnsServer = "1.1.1.1"
    @State private var autoReconnect = true

    private let accentCyan = Color(red: 0.0, green: 0.85, blue: 1.0)
    private let cardGlass = Color(red: 0.06, green: 0.11, blue: 0.22).opacity(0.80)

    var body: some View {
        GeometryReader { geo in
            let isCompact = geo.size.height < 720
            ZStack {
                Image("HomeBackground")
                    .resizable()
                    .scaledToFill()
                    .frame(width: geo.size.width, height: geo.size.height + geo.safeAreaInsets.top + geo.safeAreaInsets.bottom)
                    .clipped()
                    .ignoresSafeArea()

            LinearGradient(
                colors: [
                    Color(red: 0.02, green: 0.05, blue: 0.14).opacity(0.65),
                    Color.clear,
                    Color(red: 0.02, green: 0.05, blue: 0.14).opacity(0.85)
                ],
                startPoint: .top,
                endPoint: .bottom
            )
            .ignoresSafeArea()

            VStack(spacing: 0) {
                topHeader
                Group {
                    switch selectedTab {
                    case .home:
                        homeTabView
                    case .servers:
                        serversTabView
                    case .stats:
                        statsTabView
                    case .settings:
                        settingsTabView
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                bottomTabBar
            }
            .padding(.horizontal, 16)
            }
            .frame(width: geo.size.width, height: geo.size.height)
        }
        .sheet(isPresented: $showImportSheet) {
            importSheet
        }
    }

    private var topHeader: some View {
        VStack(spacing: 4) {
            HStack {
                Button {
                    showImportSheet = true
                } label: {
                    Image(systemName: "line.3.horizontal")
                        .font(.title2.bold())
                        .foregroundColor(.white)
                        .frame(width: 40, height: 40)
                }

                Spacer()

                VStack(spacing: 2) {
                    ZStack {
                        Image(systemName: "shield.fill")
                            .font(.system(size: 38))
                            .foregroundStyle(
                                LinearGradient(colors: [accentCyan, .blue], startPoint: .top, endPoint: .bottom)
                            )
                        Image(systemName: "lock.fill")
                            .font(.system(size: 16, weight: .bold))
                            .foregroundColor(.white)
                    }
                    HStack(spacing: 0) {
                        Text("Osja")
                            .foregroundColor(.white)
                        Text("VPN")
                            .foregroundColor(accentCyan)
                    }
                    .font(.system(size: 26, weight: .heavy, design: .rounded))
                    .italic()
                }

                Spacer()

                Button {
                    selectedTab = .stats
                } label: {
                    ZStack(alignment: .topTrailing) {
                        Image(systemName: "bell")
                            .font(.title2)
                            .foregroundColor(.white)
                            .frame(width: 40, height: 40)
                        Circle()
                            .fill(Color.red)
                            .frame(width: 9, height: 9)
                            .offset(x: -6, y: 6)
                    }
                }
            }

            Text("លឿន • សុវត្ថិភាព • គ្មានដែនកំណត់")
                .font(.system(size: 13, weight: .semibold))
                .foregroundColor(.white.opacity(0.92))
        }
        .padding(.top, 8)
    }

    private var homeTabView: some View {
        VStack(spacing: 14) {
            Spacer()

            Button {
                vpn.toggleConnection()
            } label: {
                ZStack {
                    Circle()
                        .stroke(
                            vpn.isConnected ? Color.green.opacity(0.75) : accentCyan.opacity(0.85),
                            lineWidth: 6
                        )
                        .frame(width: UIScreen.main.bounds.height < 720 ? 128 : 158, height: UIScreen.main.bounds.height < 720 ? 128 : 158)
                        .shadow(color: vpn.isConnected ? .green.opacity(0.7) : accentCyan.opacity(0.8), radius: 20)

                    Circle()
                        .fill(
                            RadialGradient(
                                colors: [
                                    (vpn.isConnected ? Color.green : Color.blue).opacity(0.55),
                                    Color(red: 0.04, green: 0.12, blue: 0.28).opacity(0.92)
                                ],
                                center: .center,
                                startRadius: 10,
                                endRadius: 75
                            )
                        )
                        .frame(width: UIScreen.main.bounds.height < 720 ? 116 : 144, height: UIScreen.main.bounds.height < 720 ? 116 : 144)

                    VStack(spacing: 6) {
                        Image(systemName: "power")
                            .font(.system(size: 46, weight: .bold))
                            .foregroundColor(.white)
                        Text(vpn.statusText)
                            .font(.system(size: 15, weight: .bold))
                            .foregroundColor(.white)
                    }
                }
            }

            if let err = vpn.lastError {
                Text(err)
                    .font(.caption)
                    .foregroundColor(.yellow)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 6)
                    .background(Color.black.opacity(0.6))
                    .cornerRadius(10)
            }

            Spacer()

            Button {
                selectedTab = .servers
            } label: {
                HStack(spacing: 12) {
                    Circle()
                        .fill(accentCyan.opacity(0.2))
                        .frame(width: 40, height: 40)
                        .overlay(
                            Image(systemName: "globe.asia.australia.fill")
                                .foregroundColor(accentCyan)
                        )
                    VStack(alignment: .leading, spacing: 2) {
                        Text(vpn.selectedConfig?.name ?? "Singapore")
                            .font(.headline)
                            .foregroundColor(.white)
                            .lineLimit(1)
                        Text(vpn.selectedConfig != nil ? "\(vpn.selectedConfig!.protocolType.rawValue) • \(vpn.selectedConfig!.server)" : "Premium Server • Tap to add")
                            .font(.caption)
                            .foregroundColor(.white.opacity(0.75))
                            .lineLimit(1)
                    }
                    Spacer()
                    if let ping = vpn.selectedConfig?.pingMs {
                        Button {
                            vpn.pingSelected()
                        } label: {
                            Text(ping > 0 ? "\(ping) ms" : "Timeout")
                                .font(.caption.bold())
                                .foregroundColor(ping > 0 ? (ping < 180 ? .green : .yellow) : .red)
                                .padding(.horizontal, 10)
                                .padding(.vertical, 5)
                                .background(Color.black.opacity(0.45))
                                .cornerRadius(12)
                        }
                    } else {
                        Button {
                            vpn.pingSelected()
                        } label: {
                            Text(vpn.isPingingSelected ? "..." : "Ping")
                                .font(.caption.bold())
                                .foregroundColor(accentCyan)
                                .padding(.horizontal, 10)
                                .padding(.vertical, 5)
                                .background(Color.black.opacity(0.45))
                                .cornerRadius(12)
                        }
                    }
                    Image(systemName: "chevron.right")
                        .foregroundColor(accentCyan)
                        .font(.headline)
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 12)
                .background(cardGlass)
                .cornerRadius(24)
                .overlay(RoundedRectangle(cornerRadius: 24).stroke(Color.white.opacity(0.22), lineWidth: 1))
            }

            HStack(spacing: 0) {
                HStack(spacing: 10) {
                    Image(systemName: "arrow.down")
                        .font(.title3.bold())
                        .foregroundColor(accentCyan)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(String(format: "%.2f Mbps", vpn.downloadMbps))
                            .font(.subheadline.bold())
                            .foregroundColor(.white)
                        Text("ទាញយក • \(vpn.formatBytes(vpn.totalRxBytes))")
                            .font(.caption2)
                            .foregroundColor(.white.opacity(0.85))
                    }
                }
                .frame(maxWidth: .infinity)

                Rectangle()
                    .fill(Color.white.opacity(0.25))
                    .frame(width: 1, height: 34)

                HStack(spacing: 10) {
                    Image(systemName: "arrow.up")
                        .font(.title3.bold())
                        .foregroundColor(.green)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(String(format: "%.2f Mbps", vpn.uploadMbps))
                            .font(.subheadline.bold())
                            .foregroundColor(.white)
                        Text("បង្ហោះ • \(vpn.formatBytes(vpn.totalTxBytes))")
                            .font(.caption2)
                            .foregroundColor(.white.opacity(0.85))
                    }
                }
                .frame(maxWidth: .infinity)
            }
            .padding(.vertical, 12)
            .background(cardGlass)
            .cornerRadius(24)
            .overlay(RoundedRectangle(cornerRadius: 24).stroke(Color.white.opacity(0.22), lineWidth: 1))

            HStack(spacing: 10) {
                Image(systemName: "clock")
                    .foregroundColor(.white)
                Text(formatDuration(vpn.connectedSeconds))
                    .font(.headline.monospacedDigit())
                    .foregroundColor(.white)
            }
            .padding(.horizontal, 28)
            .padding(.vertical, 10)
            .background(cardGlass)
            .cornerRadius(22)
            .overlay(RoundedRectangle(cornerRadius: 22).stroke(Color.white.opacity(0.22), lineWidth: 1))
            .padding(.bottom, 10)
        }
    }

    private var serversTabView: some View {
        VStack(spacing: 12) {
            HStack {
                Text("ម៉ាស៊ីនមេ (\(vpn.configs.count))")
                    .font(.headline)
                    .foregroundColor(.white)
                Spacer()
                Button("Ping") { vpn.pingAll() }
                    .font(.caption.bold())
                    .padding(.horizontal, 12)
                    .padding(.vertical, 6)
                    .background(cardGlass)
                    .foregroundColor(accentCyan)
                    .cornerRadius(12)
                Button("+ បន្ថែម") { showImportSheet = true }
                    .font(.caption.bold())
                    .padding(.horizontal, 12)
                    .padding(.vertical, 6)
                    .background(accentCyan)
                    .foregroundColor(.black)
                    .cornerRadius(12)
            }
            .padding(.top, 12)

            HStack(spacing: 10) {
                Button {
                    Task { _ = await vpn.syncFromGitHubRaw() }
                } label: {
                    HStack(spacing: 6) {
                        if vpn.isSyncingRaw {
                            ProgressView().tint(accentCyan)
                        } else {
                            Image(systemName: "arrow.triangle.2.circlepath")
                        }
                        Text("អាប់ដេត GitHub Raw")
                    }
                    .font(.caption.bold())
                    .foregroundColor(.black)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 10)
                    .background(accentCyan)
                    .cornerRadius(14)
                }
                .disabled(vpn.isSyncingRaw)

                Button {
                    if let clip = UIPasteboard.general.string {
                        _ = vpn.importFromText(clip)
                    }
                } label: {
                    Label("Clipboard", systemImage: "doc.on.clipboard")
                        .font(.caption.bold())
                        .foregroundColor(accentCyan)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 10)
                        .background(cardGlass)
                        .cornerRadius(14)
                }
            }

            ScrollView {
                VStack(spacing: 10) {
                    ForEach(vpn.configs) { cfg in
                        HStack {
                            VStack(alignment: .leading, spacing: 3) {
                                Text(cfg.name)
                                    .font(.subheadline.bold())
                                    .foregroundColor(.white)
                                    .lineLimit(1)
                                Text("\(cfg.protocolType.rawValue) • \(cfg.server):\(cfg.port)")
                                    .font(.caption2)
                                    .foregroundColor(.white.opacity(0.75))
                            }
                            Spacer()
                            if let ping = cfg.pingMs {
                                Text(ping > 0 ? "\(ping)ms" : "Timeout")
                                    .font(.caption2.bold())
                                    .foregroundColor(ping > 0 && ping < 200 ? .green : .orange)
                            }
                            if vpn.selectedConfigID == cfg.id {
                                Image(systemName: "checkmark.circle.fill")
                                    .foregroundColor(accentCyan)
                            }
                        }
                        .padding(12)
                        .background(vpn.selectedConfigID == cfg.id ? accentCyan.opacity(0.22) : cardGlass)
                        .cornerRadius(14)
                        .overlay(RoundedRectangle(cornerRadius: 14).stroke(vpn.selectedConfigID == cfg.id ? accentCyan : Color.white.opacity(0.15), lineWidth: 1))
                        .onTapGesture {
                            vpn.selectedConfigID = cfg.id
                            vpn.saveConfigs()
                            selectedTab = .home
                        }
                        .contextMenu {
                            Button(role: .destructive) { vpn.deleteConfig(cfg) } label: {
                                Label("លុប", systemImage: "trash")
                            }
                        }
                    }
                }
            }
        }
        .padding(.bottom, 8)
    }

    private var statsTabView: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("ស្ថិតិ និងកំណត់ហេតុ")
                .font(.headline)
                .foregroundColor(.white)
                .padding(.top, 12)

            VStack(alignment: .leading, spacing: 6) {
                Text("ស្ថានភាព: \(vpn.statusText)")
                Text("រយៈពេល: \(formatDuration(vpn.connectedSeconds))")
                Text("ម៉ាស៊ីនមេ: \(vpn.selectedConfig?.name ?? "None")")
            }
            .font(.subheadline)
            .foregroundColor(.white)
            .padding()
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(cardGlass)
            .cornerRadius(16)

            ScrollView {
                VStack(alignment: .leading, spacing: 6) {
                    ForEach(vpn.logs, id: \.self) { entry in
                        Text(entry)
                            .font(.caption.monospaced())
                            .foregroundColor(.white.opacity(0.85))
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding()
            }
            .background(cardGlass)
            .cornerRadius(16)
        }
        .padding(.bottom, 8)
    }

    private var settingsTabView: some View {
        VStack(alignment: .leading, spacing: 14) {
            Text("ការកំណត់")
                .font(.headline)
                .foregroundColor(.white)
                .padding(.top, 12)

            VStack(spacing: 14) {
                Toggle("ភ្ជាប់ឡើងវិញដោយស្វ័យប្រវត្តិ", isOn: $autoReconnect)
                    .tint(accentCyan)
                    .foregroundColor(.white)

                HStack {
                    Text("DNS Server")
                        .foregroundColor(.white)
                    Spacer()
                    TextField("1.1.1.1", text: $dnsServer)
                        .multilineTextAlignment(.trailing)
                        .foregroundColor(accentCyan)
                }

                HStack {
                    Text("Core Engine")
                        .foregroundColor(.white)
                    Spacer()
                    Text("Xray-core (libXray)")
                        .foregroundColor(accentCyan)
                }

                HStack {
                    Text("កំណែកម្មវិធី")
                        .foregroundColor(.white)
                    Spacer()
                    Text("OsjaVPN v1.0.0")
                        .foregroundColor(.white.opacity(0.7))
                }
            }
            .padding()
            .background(cardGlass)
            .cornerRadius(16)

            Spacer()
        }
    }

    private var bottomTabBar: some View {
        HStack {
            tabItem(.home, icon: "house.fill", label: "ទំព័រដើម")
            tabItem(.servers, icon: "globe", label: "ម៉ាស៊ីនមេ")
            tabItem(.stats, icon: "chart.bar.fill", label: "ស្ថិតិ")
            tabItem(.settings, icon: "gearshape.fill", label: "ការកំណត់")
        }
        .padding(.vertical, 10)
        .padding(.horizontal, 10)
        .background(Color(red: 0.04, green: 0.09, blue: 0.20).opacity(0.92))
        .cornerRadius(26)
        .overlay(RoundedRectangle(cornerRadius: 26).stroke(Color.white.opacity(0.2), lineWidth: 1))
        .padding(.bottom, 8)
    }

    private func tabItem(_ tab: OsjaTab, icon: String, label: String) -> some View {
        let active = selectedTab == tab
        return Button {
            selectedTab = tab
        } label: {
            VStack(spacing: 4) {
                Image(systemName: icon)
                    .font(.system(size: 18, weight: .semibold))
                Text(label)
                    .font(.system(size: 11, weight: .semibold))
                if active {
                    Capsule()
                        .fill(accentCyan)
                        .frame(width: 28, height: 3)
                } else {
                    Spacer().frame(height: 3)
                }
            }
            .foregroundColor(active ? accentCyan : .white.opacity(0.75))
            .frame(maxWidth: .infinity)
        }
    }

    private var importSheet: some View {
        NavigationStack {
            Form {
                Section("Subscription URL") {
                    TextField("https://example.com/sub", text: $subURL)
                        .autocapitalization(.none)
                        .disableAutocorrection(true)
                    Button {
                        isImportingSub = true
                        Task {
                            _ = await vpn.importSubscription(urlString: subURL)
                            isImportingSub = false
                            showImportSheet = false
                        }
                    } label: {
                        if isImportingSub { ProgressView() } else { Text("នាំចូល Subscription") }
                    }
                    .disabled(subURL.isEmpty || isImportingSub)
                }

                Section("បិទភ្ជាប់ VLESS / VMess / Trojan URI") {
                    TextEditor(text: $importText)
                        .frame(minHeight: 110)
                    Button("បន្ថែមម៉ាស៊ីនមេ") {
                        _ = vpn.importFromText(importText)
                        importText = ""
                        showImportSheet = false
                    }
                    .disabled(importText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
            }
            .navigationTitle("បន្ថែមម៉ាស៊ីនមេ")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("បិទ") { showImportSheet = false }
                }
            }
        }
    }

    private func formatDuration(_ total: Int) -> String {
        let h = total / 3600
        let m = (total % 3600) / 60
        let s = total % 60
        return String(format: "%02d:%02d:%02d", h, m, s)
    }
}
