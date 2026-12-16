# OsjaVPN (Real Xray-core VPN for iOS & Android)

Cross-platform VLESS (TLS/Reality/WS/gRPC), VMess, Trojan, and Shadowsocks VPN client powered by **XTLS/libXray** (`Xray-core` native TUN) on both **iOS (`NetworkExtension`)** and **Android (`VpnService`)**.

## Automated Build (GitHub Actions)
Every push to `main` compiles `libXray.aar` (Android) and `LibXray.xcframework` (iOS) from `XTLS/libXray`, builds `OsjaVPN.apk` and `OsjaVPN-unsigned.ipa`, and publishes them to GitHub Releases.
