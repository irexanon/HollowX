# HollowX

> **Reclaim your digital sovereignty.** HollowX is an advanced privacy defense suite for Android that isolates untrusted applications, spoofs hardware and network fingerprints, and shields your personal identity from tracker networks and telemetry surveillance.

---

## Overview

In modern mobile ecosystems, invasive apps collect device serials, hardware identifiers, network traces, and physical location coordinates to build permanent tracking profiles across your digital life. **HollowX** acts as an impenetrable privacy filter between untrusted third-party apps and your device. It feeds controlled, spoofed, or isolated data to invasive apps while keeping your true hardware footprint, location, and network activity completely hidden—without breaking app functionality.

---

## Core Capabilities

### 🛡️ Per-App Identity & Native Spoofing
Take total control over how third-party applications identify your smartphone:
- **Independent Model & Device ID Controls:** Spoof Device IDs (Android ID/SSAID, IMEI, MEID, IMSI, ICCID, serial number, MAC address, Widevine ID, and Advertising ID) on their own without altering your phone model—or mask your device model independently.
- **Hardware & System Property Parity:** Alter the visible device model, manufacturer, build fingerprint, and hardware board across Java APIs and native C++17 hooks (`libhollow_core.so`), including POSIX `TZ` and property virtualization.
- **Network Fingerprint Protection:** Spoof Wi-Fi MAC addresses, Bluetooth identifiers, carrier operator tags, and battery/SIM state consistently across APIs.

### 🌍 Region Spoof & Encrypted Proxy Routing
Align your digital region and shield network traffic against geo-blocking and ISP surveillance:
- **Region Spoof & 1-Tap VPN Sync:** Match carrier, SIM MCC/MNC, timezone, WebView `Accept-Language`, and locale to your active VPN exit country—or toggle Region Spoof independently inside any app's configuration.
- **Servers Hub & Transparent Xray Routing:** Full-screen server manager with **Fastest (Top 10)** view, country-grouped directory, real-time delay probing, and detached Xray root daemon supporting VLESS, VMess, Trojan, and Shadowsocks.
- **Per-App Split Routing & Leak Audit:** Route traffic from selected apps through encrypted proxies with **Local IP & DNS Audit**, **Routing Rules** export, and encrypted remote DNS resolution.

### 📍 Precision GPS Spoofer & Pre-Launch Guard
Protect your physical whereabouts against location harvesting:
- **App-Specific Geolocation & Live Map Picker:** Assign unique mock coordinates to individual apps using a live multi-source Map Tile Picker with Nominatim city search while keeping system navigation intact.
- **Natural GPS Drift & 32-Region Presets:** Simulate realistic movement drift around pinned coordinates and apply curated region presets cleanly.
- **Fail-Closed Pre-Launch Guard:** Automatically block guarded app launches if your VPN or exit IP state fails verification, preventing accidental leaks.

### 🎭 App Stealth & Disguise
Keep sensitive and high-priority apps invisible from unauthorized inspection:
- **9-Surface `HideScope` Control:** Granular per-app hiding across Launcher & Drawer, App Suggestions, System Search, App Shortcuts, Shortcut Pickers, Widgets, Notifications, Open With Chooser, and Share Sheet.
- **System-Wide Icon Overlays:** `FabricatedOverlay` / `OverlayManager` integration camouflages disguised apps across Settings, Share Sheet, Recents, and Notification Shade—even in unhooked processes.
- **Realistic Icon Disguises & Private Space:** Camouflage apps as everyday utilities or custom PNG icons across Main, Work, Cloned, and Private Space profiles, with secret dialer (`*#*#CODE#*#*`) and Quick Settings triggers.

### 🔍 Activity Logs, Diagnostics & Backup
Gain complete transparency and portability:
- **Live Interception Timeline:** Real-time logging across identity hooks, GPS, clipboard, root/VPN checks, App Hider, and Pre-Launch Guard blocks with one-tap search and filtering.
- **Zero-PII Hook Health Diagnostics:** Verify active hook coverage and runtime health with automated PII redaction before exporting reports.
- **ZIP Backup & Hardened Self-Updater:** Portable configuration backup/restore plus an in-app updater with SHA-256 verification and strict signing-certificate pinning.

---

## Why Choose HollowX?

| Challenge | Traditional Approach | HollowX Solution |
| :--- | :--- | :--- |
| **Tracker Fingerprinting** | Denying app permissions often causes apps to crash or refuse to open. | Supplies believable randomized identifiers independently for model and IDs so apps run normally without real telemetry. |
| **Physical Tracking** | Disabling GPS disables location for all apps, including genuine navigation. | Granular per-app location spoofing with live map picking and natural drift feeds mock coordinates only to target apps. |
| **Device Inspection** | Hidden apps can often still be found in recent apps or package lists. | Stealth engine conceals apps behind utility disguises, icon overlays, and custom dialer launch triggers. |
| **Network Snooping** | System-wide VPNs route all traffic, slowing down games and streaming apps. | Per-app split routing, region sync, and Pre-Launch Guard protect high-risk apps without blocking daily traffic. |

---

## Design & Experience

HollowX is crafted with a minimalist **AMOLED matte-black Material 3 interface** powered by `Plus Jakarta Sans` & `JetBrains Mono` typography:
- **Focused Dashboard:** Clean 2×2 status tiles and a monochrome shield hero banner deliver instant clarity without visual noise.
- **Progressive Per-App Controls:** Clean, distraction-free switches with Save & Relaunch and live GitHub-synced release highlights.
- **Responsive Navigation:** Adaptive layout scaling, 48dp accessible touch targets, and smooth edge-to-edge transitions.

---

## Product Philosophy

- **Zero Data Collection:** HollowX operates entirely on your device. No analytics, no diagnostic telemetry, no external tracking servers.
- **Non-Destructive Defense:** Rather than breaking app logic with hard crashes, HollowX feeds synthetic data that satisfies app queries safely.
- **User Autonomy:** You maintain full authority over every individual permission, toggle, and identity parameter.

---

*HollowX — Ultimate Privacy & Identity Shield for Android.*
