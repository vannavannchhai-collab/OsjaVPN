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
    @State private var pulse = false

    private let accentCyan = Color(red: 0.0, green: 0.90, blue: 1.0)
    private let accentMint = Color(red: 0.0, green: 0.90, blue: 0.55)
    private let cardGlass = Color(red: 0.05, green: 0.10, blue: 0.22).opacity(0.84)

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
                        Color(red: 0.02, green: 0.05, blue: 0.14).opacity(0.76),
                        Color(red: 0.02, green: 0.06, blue: 0.16).opacity(0.28),
                        Color(red: 0.02, green: 0.05, blue: 0.14).opacity(0.92)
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
                            homeTabView(isCompact: isCompact)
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
        .onAppear {
            withAnimation(.easeInOut(duration: 1.8).repeatForever(autoreverses: true)) {
                pulse = true
            }
        }
        .sheet(isPresented: $showImportSheet) {
            importSheet
        }
    }

    private var topHeader: some View {
        VStack(spacing: 6) {
            HStack {
                Button {
                    showImportSheet = true
                } label: {
                    Image(systemName: "plus")
                        .font(.system(size: 18, weight: .bold))
                        .foregroundColor(.white)
                        .frame(width: 40, height: 40)
                        .background(cardGlass)
                        .clipShape(Circle())
                        .overlay(Circle().stroke(Color.white.opacity(0.18), lineWidth: 1))
                }

                Spacer()

                VStack(spacing: 2) {
                    HStack(spacing: 8) {
                        ZStack {
                            Circle()
                                .fill(LinearGradient(colors: [accentCyan.opacity(0.3), .blue.opacity(0.3)], startPoint: .topLeading, endPoint: .bottomTrailing))
                                .frame(width: 34, height: 34)
                            Image(systemName: "shield.lefthalf.filled")
                                .font(.system(size: 18, weight: .bold))
                                .foregroundStyle(LinearGradient(colors: [accentCyan, .white], startPoint: .top, endPoint: .bottom))
                        }
                        HStack(spacing: 0) {
                            Text("Osja")
                                .foregroundColor(.white)
                            Text("VPN")
                                .foregroundColor(accentCyan)
                        }
                        .font(.system(size: 25, weight: .heavy, design: .rounded))
                        .italic()
                    }

                    Text("បង្កើតដោយ|@idgafidgaf3")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundColor(.white.opacity(0.88))
                }

                Spacer()

                Button {
                    selectedTab = .stats
                } label: {
                    ZStack(alignment: .topTrailing) {
                        Image(systemName: "waveform.path.ecg")
                            .font(.system(size: 17, weight: .bold))
                            .foregroundColor(.white)
                            .frame(width: 40, height: 40)
                            .background(cardGlass)
                            .clipShape(Circle())
                            .overlay(Circle().stroke(Color.white.opacity(0.18), lineWidth: 1))
                        Circle()
                            .fill(vpn.isConnected ? accentMint : Color.orange)
                            .frame(width: 9, height: 9)
                            .offset(x: -2, y: 2)
                    }
                }
            }
        }
        .padding(.top, 8)
    }

    private func homeTabView(isCompact: Bool) -> some View {
        let outerSize: CGFloat = isCompact ? 136 : 168
        let innerSize: CGFloat = isCompact ? 114 : 140
        let ringColor: Color = vpn.isConnected ? accentMint : (vpn.isConnecting ? .orange : accentCyan)

        return VStack(spacing: isCompact ? 10 : 14) {
            Spacer()

            HStack(spacing: 6) {
                Circle()
                    .fill(ringColor)
                    .frame(width: 8, height: 8)
                Text(vpn.isConnected ? "PROTECTED • XRAY TUN" : (vpn.isConnecting ? "CONNECTING..." : "READY TO CONNECT"))
                    .font(.system(size: 11, weight: .bold, design: .rounded))
                    .tracking(0.8)
                    .foregroundColor(.white.opacity(0.92))
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 6)
            .background(cardGlass)
            .clipShape(Capsule())
            .overlay(Capsule().stroke(ringColor.opacity(0.45), lineWidth: 1))

            Button {
                vpn.toggleConnection()
            } label: {
                ZStack {
                    Circle()
                        .stroke(ringColor.opacity(pulse ? 0.42 : 0.16), lineWidth: 10)
                        .frame(width: outerSize + (pulse ? 14 : 4), height: outerSize + (pulse ? 14 : 4))

                    Circle()
                        .stroke(
                            LinearGradient(colors: [ringColor, .blue.opacity(0.7)], startPoint: .topLeading, endPoint: .bottomTrailing),
                            lineWidth: 4.5
                        )
                        .frame(width: outerSize, height: outerSize)
                        .shadow(color: ringColor.opacity(0.65), radius: 22)

                    Circle()
                        .fill(
                            RadialGradient(
                                colors: [
                                    (vpn.isConnected ? accentMint : Color.blue).opacity(0.45),
                                    Color(red: 0.04, green: 0.10, blue: 0.24).opacity(0.95)
                                ],
                                center: .center,
                                startRadius: 8,
                                endRadius: 78
                            )
                        )
                        .frame(width: innerSize, height: innerSize)
                        .overlay(Circle().stroke(Color.white.opacity(0.22), lineWidth: 1))

                    VStack(spacing: 6) {
                        Image(systemName: "power")
                            .font(.system(size: isCompact ? 38 : 44, weight: .bold))
                            .foregroundColor(.white)
                        Text(vpn.statusText)
                            .font(.system(size: 14, weight: .bold))
                            .foregroundColor(.white)
                    }
                }
            }

            if let err = vpn.lastError {
                Text(err)
                    .font(.caption)
                    .foregroundColor(.yellow)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 7)
                    .background(Color.black.opacity(0.68))
                    .cornerRadius(12)
                    .overlay(RoundedRectangle(cornerRadius: 12).stroke(Color.yellow.opacity(0.35), lineWidth: 1))
            }

            Spacer()

            Button {
                selectedTab = .servers
            } label: {
                HStack(spacing: 12) {
                    ZStack {
                        Circle()
                            .fill(LinearGradient(colors: [accentCyan.opacity(0.28), .blue.opacity(0.28)], startPoint: .top, endPoint: .bottom))
                            .frame(width: 42, height: 42)
                        Image(systemName: "globe.asia.australia.fill")
                            .font(.system(size: 19))
                            .foregroundColor(accentCyan)
                    }
                    VStack(alignment: .leading, spacing: 3) {
                        Text(vpn.selectedConfig?.name ?? "ជ្រើសរើសម៉ាស៊ីនមេ")
                            .font(.system(size: 15, weight: .bold))
                            .foregroundColor(.white)
                            .lineLimit(1)
                        Text(vpn.selectedConfig != nil ? "\(vpn.selectedConfig!.protocolType.rawValue) • \(vpn.selectedConfig!.server)" : "ចុចដើម្បីបន្ថែម ឬអាប់ដេតម៉ាស៊ីនមេ")
                            .font(.caption)
                            .foregroundColor(.white.opacity(0.75))
                            .lineLimit(1)
                    }
                    Spacer()
                    Button {
                        vpn.pingSelected()
                    } label: {
                        HStack(spacing: 5) {
                            if let ping = vpn.selectedConfig?.pingMs {
                                Circle()
                                    .fill(ping > 0 ? (ping < 180 ? accentMint : .yellow) : .red)
                                    .frame(width: 7, height: 7)
                                Text(ping > 0 ? "\(ping) ms" : "Timeout")
                                    .foregroundColor(ping > 0 ? (ping < 180 ? accentMint : .yellow) : .red)
                            } else {
                                Text(vpn.isPingingSelected ? "..." : "Ping")
                                    .foregroundColor(accentCyan)
                            }
                        }
                        .font(.caption.bold())
                        .padding(.horizontal, 10)
                        .padding(.vertical, 6)
                        .background(Color.black.opacity(0.45))
                        .clipShape(Capsule())
                        .overlay(Capsule().stroke(Color.white.opacity(0.14), lineWidth: 1))
                    }
                    Image(systemName: "chevron.right")
                        .foregroundColor(.white.opacity(0.65))
                        .font(.subheadline.bold())
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 12)
                .background(cardGlass)
                .cornerRadius(22)
                .overlay(RoundedRectangle(cornerRadius: 22).stroke(vpn.isConnected ? accentMint.opacity(0.45) : Color.white.opacity(0.20), lineWidth: 1))
            }

            HStack(spacing: 0) {
                HStack(spacing: 10) {
                    ZStack {
                        Circle()
                            .fill(accentCyan.opacity(0.18))
                            .frame(width: 34, height: 34)
                        Image(systemName: "arrow.down")
                            .font(.system(size: 14, weight: .bold))
                            .foregroundColor(accentCyan)
                    }
                    VStack(alignment: .leading, spacing: 2) {
                        Text(String(format: "%.2f Mbps", vpn.downloadMbps))
                            .font(.system(size: 15, weight: .bold, design: .rounded))
                            .monospacedDigit()
                            .foregroundColor(.white)
                        Text("ទាញយក • \(vpn.formatBytes(vpn.totalRxBytes))")
                            .font(.caption2)
                            .foregroundColor(.white.opacity(0.8))
                    }
                }
                .frame(maxWidth: .infinity)

                Rectangle()
                    .fill(Color.white.opacity(0.18))
                    .frame(width: 1, height: 36)

                HStack(spacing: 10) {
                    ZStack {
                        Circle()
                            .fill(accentMint.opacity(0.18))
                            .frame(width: 34, height: 34)
                        Image(systemName: "arrow.up")
                            .font(.system(size: 14, weight: .bold))
                            .foregroundColor(accentMint)
                    }
                    VStack(alignment: .leading, spacing: 2) {
                        Text(String(format: "%.2f Mbps", vpn.uploadMbps))
                            .font(.system(size: 15, weight: .bold, design: .rounded))
                            .monospacedDigit()
                            .foregroundColor(.white)
                        Text("បង្ហោះ • \(vpn.formatBytes(vpn.totalTxBytes))")
                            .font(.caption2)
                            .foregroundColor(.white.opacity(0.8))
                    }
                }
                .frame(maxWidth: .infinity)
            }
            .padding(.vertical, 12)
            .padding(.horizontal, 8)
            .background(cardGlass)
            .cornerRadius(22)
            .overlay(RoundedRectangle(cornerRadius: 22).stroke(Color.white.opacity(0.20), lineWidth: 1))

            HStack(spacing: 8) {
                Image(systemName: vpn.isConnected ? "clock.fill" : "clock")
                    .foregroundColor(vpn.isConnected ? accentMint : .white.opacity(0.8))
                Text(formatDuration(vpn.connectedSeconds))
                    .font(.system(size: 16, weight: .bold, design: .monospaced))
                    .foregroundColor(.white)
            }
            .padding(.horizontal, 26)
            .padding(.vertical, 9)
            .background(cardGlass)
            .clipShape(Capsule())
            .overlay(Capsule().stroke(vpn.isConnected ? accentMint.opacity(0.45) : Color.white.opacity(0.20), lineWidth: 1))
            .padding(.bottom, 8)
        }
    }

    private var serversTabView: some View {
        VStack(spacing: 12) {
            HStack {
                Text("ម៉ាស៊ីនមេ (\(vpn.configs.count))")
                    .font(.title3.bold())
                    .foregroundColor(.white)
                Spacer()
                Button("Ping ទាំងអស់") { vpn.pingAll() }
                    .font(.caption.bold())
                    .padding(.horizontal, 12)
                    .padding(.vertical, 7)
                    .background(cardGlass)
                    .foregroundColor(accentCyan)
                    .clipShape(Capsule())
                    .overlay(Capsule().stroke(accentCyan.opacity(0.4), lineWidth: 1))
                Button("+ បន្ថែម") { showImportSheet = true }
                    .font(.caption.bold())
                    .padding(.horizontal, 12)
                    .padding(.vertical, 7)
                    .background(accentCyan)
                    .foregroundColor(.black)
                    .clipShape(Capsule())
            }
            .padding(.top, 12)

            HStack(spacing: 10) {
                Button {
                    Task { _ = await vpn.syncFromGitHubRaw() }
                } label: {
                    HStack(spacing: 6) {
                        if vpn.isSyncingRaw {
                            ProgressView().tint(.black)
                        } else {
                            Image(systemName: "arrow.triangle.2.circlepath")
                        }
                        Text("អាប់ដេតម៉ាស៊ីនមេ")
                    }
                    .font(.caption.bold())
                    .foregroundColor(.black)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 11)
                    .background(LinearGradient(colors: [accentCyan, accentMint], startPoint: .leading, endPoint: .trailing))
                    .cornerRadius(16)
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
                        .padding(.vertical, 11)
                        .background(cardGlass)
                        .cornerRadius(16)
                        .overlay(RoundedRectangle(cornerRadius: 16).stroke(Color.white.opacity(0.18), lineWidth: 1))
                }
            }

            ScrollView {
                VStack(spacing: 10) {
                    ForEach(vpn.configs) { cfg in
                        let selected = vpn.selectedConfigID == cfg.id
                        HStack(spacing: 12) {
                            Circle()
                                .fill(selected ? accentCyan.opacity(0.25) : Color.white.opacity(0.08))
                                .frame(width: 38, height: 38)
                                .overlay(
                                    Image(systemName: selected ? "checkmark.shield.fill" : "server.rack")
                                        .foregroundColor(selected ? accentCyan : .white.opacity(0.75))
                                )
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
                                Text(ping > 0 ? "\(ping) ms" : "Timeout")
                                    .font(.caption2.bold())
                                    .foregroundColor(ping > 0 ? (ping < 180 ? accentMint : .yellow) : .red)
                                    .padding(.horizontal, 9)
                                    .padding(.vertical, 4)
                                    .background(Color.black.opacity(0.45))
                                    .clipShape(Capsule())
                            }
                        }
                        .padding(13)
                        .background(selected ? Color(red: 0.04, green: 0.14, blue: 0.28).opacity(0.92) : cardGlass)
                        .cornerRadius(18)
                        .overlay(RoundedRectangle(cornerRadius: 18).stroke(selected ? accentCyan : Color.white.opacity(0.16), lineWidth: selected ? 1.5 : 1))
                        .onTapGesture {
                            vpn.selectedConfigID = cfg.id
                            vpn.saveConfigs()
                            vpn.pingSelected()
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
                .font(.title3.bold())
                .foregroundColor(.white)
                .padding(.top, 12)

            VStack(alignment: .leading, spacing: 8) {
                HStack {
                    Text("ស្ថានភាព:")
                        .foregroundColor(.white.opacity(0.75))
                    Spacer()
                    Text(vpn.statusText)
                        .bold()
                        .foregroundColor(vpn.isConnected ? accentMint : .white)
                }
                HStack {
                    Text("រយៈពេល:")
                        .foregroundColor(.white.opacity(0.75))
                    Spacer()
                    Text(formatDuration(vpn.connectedSeconds))
                        .monospacedDigit()
                        .bold()
                }
                HStack {
                    Text("ម៉ាស៊ីនមេ:")
                        .foregroundColor(.white.opacity(0.75))
                    Spacer()
                    Text(vpn.selectedConfig?.name ?? "None")
                        .lineLimit(1)
                }
                HStack {
                    Text("ទាញយក / បង្ហោះ:")
                        .foregroundColor(.white.opacity(0.75))
                    Spacer()
                    Text("\(vpn.formatBytes(vpn.totalRxBytes)) / \(vpn.formatBytes(vpn.totalTxBytes))")
                        .foregroundColor(accentCyan)
                }
            }
            .font(.subheadline)
            .foregroundColor(.white)
            .padding(16)
            .background(cardGlass)
            .cornerRadius(20)
            .overlay(RoundedRectangle(cornerRadius: 20).stroke(Color.white.opacity(0.18), lineWidth: 1))

            ScrollView {
                VStack(alignment: .leading, spacing: 6) {
                    ForEach(vpn.logs, id: \.self) { entry in
                        Text(entry)
                            .font(.caption.monospaced())
                            .foregroundColor(.white.opacity(0.85))
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(14)
            }
            .background(cardGlass)
            .cornerRadius(20)
            .overlay(RoundedRectangle(cornerRadius: 20).stroke(Color.white.opacity(0.18), lineWidth: 1))
        }
        .padding(.bottom, 8)
    }

    private var settingsTabView: some View {
        VStack(alignment: .leading, spacing: 14) {
            Text("ការកំណត់")
                .font(.title3.bold())
                .foregroundColor(.white)
                .padding(.top, 12)

            VStack(spacing: 14) {
                Toggle("ភ្ជាប់ឡើងវិញដោយស្វ័យប្រវត្តិ", isOn: $autoReconnect)
                    .tint(accentCyan)
                    .foregroundColor(.white)

                Divider().background(Color.white.opacity(0.15))

                HStack {
                    Text("DNS Server")
                        .foregroundColor(.white)
                    Spacer()
                    TextField("1.1.1.1", text: $dnsServer)
                        .multilineTextAlignment(.trailing)
                        .foregroundColor(accentCyan)
                }

                Divider().background(Color.white.opacity(0.15))

                HStack {
                    Text("Core Engine")
                        .foregroundColor(.white)
                    Spacer()
                    Text("Xray-core (libXray)")
                        .foregroundColor(accentMint)
                }

                Divider().background(Color.white.opacity(0.15))

                HStack {
                    Text("កំណែកម្មវិធី")
                        .foregroundColor(.white)
                    Spacer()
                    Text("OsjaVPN v1.0.0")
                        .foregroundColor(.white.opacity(0.75))
                }
            }
            .padding(16)
            .background(cardGlass)
            .cornerRadius(20)
            .overlay(RoundedRectangle(cornerRadius: 20).stroke(Color.white.opacity(0.18), lineWidth: 1))

            Spacer()
        }
    }

    private var bottomTabBar: some View {
        HStack(spacing: 6) {
            tabItem(.home, icon: "house.fill", label: "ទំព័រដើម")
            tabItem(.servers, icon: "globe", label: "ម៉ាស៊ីនមេ")
            tabItem(.stats, icon: "chart.bar.fill", label: "ស្ថិតិ")
            tabItem(.settings, icon: "gearshape.fill", label: "ការកំណត់")
        }
        .padding(.vertical, 8)
        .padding(.horizontal, 8)
        .background(Color(red: 0.04, green: 0.09, blue: 0.20).opacity(0.94))
        .cornerRadius(28)
        .overlay(RoundedRectangle(cornerRadius: 28).stroke(Color.white.opacity(0.22), lineWidth: 1))
        .padding(.bottom, 8)
    }

    private func tabItem(_ tab: OsjaTab, icon: String, label: String) -> some View {
        let active = selectedTab == tab
        return Button {
            selectedTab = tab
        } label: {
            VStack(spacing: 4) {
                Image(systemName: icon)
                    .font(.system(size: 17, weight: .semibold))
                Text(label)
                    .font(.system(size: 11, weight: .semibold))
            }
            .foregroundColor(active ? .black : .white.opacity(0.78))
            .frame(maxWidth: .infinity)
            .padding(.vertical, 7)
            .background(active ? AnyShapeStyle(LinearGradient(colors: [accentCyan, accentMint], startPoint: .leading, endPoint: .trailing)) : AnyShapeStyle(Color.clear))
            .cornerRadius(20)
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
