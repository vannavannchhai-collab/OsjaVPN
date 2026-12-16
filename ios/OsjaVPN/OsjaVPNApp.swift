import SwiftUI

@main
struct OsjaVPNApp: App {
    @StateObject private var vpnManager = VPNManager()

    var body: some Scene {
        WindowGroup {
            ContentView()
                .environmentObject(vpnManager)
                .preferredColorScheme(.dark)
        }
    }
}
