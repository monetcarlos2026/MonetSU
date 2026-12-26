<p align="center">
  <img src="manager/src/main/res/drawable-nodpi/ic_launcher.png" alt="MonetSU app icon" width="120" height="120">
</p>

<h1 align="center">MonetSU</h1>

<p align="center"><a href="README.md">简体中文</a> | English</p>

<p align="center">
  <strong>Android ADB / Root authorization manager with wireless debugging, computer ADB and Root startup, app authorization, ADB plugins, app freezing, companion tools, automation and terminal utilities</strong>
</p>

<p align="center">
  <a href="https://github.com/monetcarlos2026/MonetSU"><img src="docs/badges/github.svg" alt="GitHub · monetcarlos2026/MonetSU"></a>
  <a href="LICENSE"><img src="docs/badges/license.svg" alt="License · Apache-2.0"></a>
  <a href="https://github.com/monetcarlos2026/MonetSU/releases"><img src="https://raw.githubusercontent.com/monetcarlos2026/MonetSU/badge-data/downloads.svg" alt="Total GitHub release asset downloads"></a>
</p>

<p align="center">
  <a href="#compatibility"><img src="docs/badges/platform.svg" alt="Platform · Android"></a>
  <a href="#compatibility"><img src="docs/badges/android.svg" alt="Minimum supported Android version: Android 12 (API 31)"></a>
  <a href="#compatibility"><img src="docs/badges/api-level.svg" alt="Android API level 31 and later"></a>
  <a href="#compatibility"><img src="docs/badges/shizuku-api.svg" alt="Shizuku API 13.6 compatible"></a>
</p>

<p align="center">
  <a href="https://github.com/monetcarlos2026/MonetSU/releases"><img src="docs/badges/download-github.svg" alt="GitHub Releases"></a>
  <a href="https://gitee.com/monetcarlos/monetsu/releases"><img src="docs/badges/download-gitee.svg" alt="Gitee Releases"></a>
</p>

## Overview

MonetSU is an extensively customized Android authorization manager based on [Shizuku](https://github.com/RikkaApps/Shizuku), with its full source code maintained in an independent GitHub repository. It provides its own authorization interfaces, Shizuku API 13.6 compatibility, and privileged APIs for developers. Its Android package name is `com.monetcarlos.monetsu`.

Once the MonetSU service is started through wireless debugging, computer ADB, or an existing Root environment, authorized third-party apps can use system APIs available to the service's execution identity without obtaining Root themselves. MonetSU supports Android 12 (API 31) and later. Android 17 or later is recommended.

## Core Features and Improvements

### App Authorization and Developer Interfaces

- **Per-app authorization.** Choose Always allow, Allow this time only, or Deny for each request. Filter apps, inspect their authorization status, revoke multiple authorizations, and view recent connections and permission requests in the authorization diagnostics.
- **Client integration.** Apps can use the MonetSU API to check and request permissions, listen for authorization results, and bind user services. Once the service is running, it can deliver a Binder to clients that declare a compatible provider; the clients can then use the service after receiving authorization.
- **Shizuku compatibility plugin.** An optional bundled plugin supports some clients that depend on Shizuku's package name. Install or uninstall it from Settings, with warnings about conflicts with the original Shizuku app.
- **Dhizuku compatibility plugin.** An optional bundled plugin supports some clients that depend on Dhizuku interfaces, with installation, uninstallation, and conflict warnings.
- **Identity verification.** Protect sensitive operations such as app authorization and service controls using fingerprints, supported face authentication, or the device's screen-lock credentials. Screen-lock credentials can be preferred; normal access to the app remains available.

### Service Startup, Recovery and Privilege Reduction

- **Multiple startup methods.** Start through computer ADB, wireless debugging, Root, or an already authorized local TCP connection. Wireless debugging supports automatic port discovery, manual connection-port entry, and automatic startup after the Android pairing code is confirmed.
- **Offline startup without Wi-Fi.** After a successful authorized wireless-debugging startup, prepare offline startup for the current boot session so the service can be stopped and restarted after Wi-Fi is disconnected.
- **ADB TCP mode.** Supports fixed and randomly selected ports, discovery of already authorized local ports, and optional persistent TCP configuration using Root. Existing ADB authorization is required, and this mode is disabled by default. Non-TLS listeners may be accessible over the local network; use them only on trusted networks.
- **Startup after reboot.** Choose from boot broadcasts, Root, wireless debugging, offline-startup preparation, or an authorized TCP connection that remains available. Supported methods depend on the device's system and existing authorization.
- **Automatic recovery and process monitoring.** Perform a limited number of recovery attempts after unexpected service failures or stalls, with service-stop notifications, persistent status notifications, and status refresh on resume. Manual stops and system restrictions are respected.
- **Startup and background settings.** Optionally enable USB debugging at startup when the necessary permission has been granted, request exemption from battery optimization, follow manufacturer-specific autostart guidance, and keep the screen on during startup. Several major device brands are recognized, with manual guidance when the manufacturer's settings entry is unavailable.
- **Huawei compatibility startup.** Intended primarily for Huawei devices that still support Android apps and ADB (not native-only HarmonyOS). It connects only to local ADB services already authorized for MonetSU and does not bypass system security restrictions.
- **Root privilege reduction.** Enable privilege reduction to run the service under the Shell identity after starting it with existing Root access.

### App Management and Extended Tools

- **App firewall.** Provides additional controls for secure device management.
- **App permission manager.** Manage individual or multiple app permissions.
- **Freeze and restore without Root.** With the ADB service running, filter user apps, system apps, and frozen apps, then freeze or restore them individually or in batches. Freezing requires additional confirmation.
- **Independent ADB activation.** Start the independent ADB services of supported apps by package name from MonetSU, and inspect their status or stop them from the authorization screen.
- **Terminal and system logs.** Built-in Shell tools, rish and runtime-file export, live logs, startup diagnostics, keyword search, source and severity filters, recordings, snapshots, export, sharing, and crash logs.
- **ADB plugin management.** Import ZIP packages, inspect scripts and their output, start or stop plugins, and uninstall them. Choose Safe, Custom, or Full access for module permissions, configure Action confirmations, and optionally let manually started modules continue briefly in the background. No WebUI Shell bridge or automatic tasks are provided.
- **Wi-Fi hotspot sharing.** Check Wi-Fi and hotspot concurrency support, Wi-Fi connectivity, and hotspot status, and open Android's hotspot settings. The actual upstream network is selected by Android.
- **Super tools.** Open the installed Super Monet app from the home screen.
- **Automation intents.** Control the MonetSU service through Tasker, MacroDroid, or ADB.
- **Accessibility manager.** Search accessibility services and inspect their status. Enable or disable them through authorized ADB or Root when allowed by system policy, and configure monitoring and recovery after reboot for already authorized services.
- **Device owner management.** Check device owner status and follow removal guidance, with support for the Dhizuku compatibility plugin.

### Interface and Project Structure

- **Liquid Glass interactions.** Uses Super Monet's liquid glass components with redesigned startup guidance and authorization screens. Supports HDR glass highlights and HDR option backgrounds on Android 14 or later with an HDR-capable display.
- **Personalization.** Customize bottom navigation items, choose light mode, dark mode, or the system theme, and optionally hide MonetSU from recent apps.
- **Settings search and consistent interactions.** Find settings by name or description. Search fields and list press feedback follow a consistent visual style. Dialog titles and bottom action buttons remain fixed while the content scrolls independently.
- **Multilingual interface.** Supports 12 interface languages, with automatic system-language selection or manual switching, and right-to-left layouts for Arabic and Uyghur.
- **Modular architecture.** The manager, server and client API are organized into separate modules. The project is primarily written in Kotlin and Java, with C++, C, AIDL, CMake and Shell components. Startup includes connection retries, recovery strategies, and diagnostic records.

## Usage

1. Install and open MonetSU, then choose a startup method. For computer startup, copy the current device's command from the computer startup screen, enable USB debugging, and run the command on an authorized computer. The installation path may change after an update, so copy the command again after upgrading.
2. To start through wireless debugging, allow notifications and, on Android 17 and later, local network access. Enable Wireless debugging in Android Developer options, select pairing with a pairing code, and enter the code in the MonetSU notification. After pairing, the service can start automatically or you can return home and tap Start.

   When offline startup is enabled, one successful wireless-debugging startup prepares offline startup for the current boot session. After stopping the service and disconnecting Wi-Fi, tap Offline startup on the home screen to restart it. A reboot or MonetSU update may invalidate the preparation; repeat an authorized startup as required by your device. An already authorized TCP connection is an optional alternative.
3. Request access from an app that needs the service, then verify its name and package name before granting authorization. Authorization allows the app to use the service's ADB or Root privileges. Revoking authorization stops the affected app and its remote services, so save your work first.
4. Configure startup after reboot, automatic recovery, and process monitoring in Settings. Wireless preparation requires existing pairing and Wi-Fi after the first unlock. Root and authorized TCP startup require the corresponding authorization or an available connection. Automatic recovery and process monitoring are enabled by default. Manually stopping the service pauses automatic recovery for the current boot session; starting it manually allows recovery again. Use the battery optimization exemption and manufacturer's autostart guidance to manage background restrictions.
5. Super tools opens the installed Super Monet app. If it is not installed, MonetSU requests to open the [Gitee releases page](https://gitee.com/monetcarlos/super-monet-catalog/releases) in the browser so you can choose a version to download.
6. Terminal tools exports `rish` and `rish_monetsu.dex` to a selected folder without overwriting existing files of the same name.
7. Wi-Fi hotspot sharing checks device concurrency support and opens Android's hotspot settings. Android chooses the upstream network. To avoid mobile data charges, turn off mobile data for all SIM cards before enabling the hotspot, and turn off the hotspot if Wi-Fi disconnects.

## Logs

System Logs provides Live, Record, and Saved views. It displays only MonetSU application logs, service logs, and startup and recovery diagnostics. Search by keyword, filter by source or severity (information, warning, or error), refresh, save snapshots, export, share, or clear logs. Choose a retention period of 1, 3, or 7 days. Recording runs only while the page is visible and stops after at most 5 minutes or when the capacity limit is reached. Local snapshots are stored in the app's private directory. Previously recorded logs remain available even when the service is disconnected. The live runtime logs setting can disable the associated recording, while Crash logs lets you view, export, share, or clear the latest app crash report.

## Compatibility

MonetSU preserves the Binder interfaces, serialized types, parameter keys, and client provider conventions needed by Shizuku clients, while maintaining its own authorization records and management tools. Original permission names declared in client manifests are used to identify clients, but accessing the service still requires authorization in MonetSU.

Super Monet 2.2.23 and later, together with MonetSU 27.0.2 or later, can connect to MonetSU and Shizuku simultaneously and request authorization from each separately. For other clients that only expose a Shizuku interface, running just one service is recommended. Clients may continue to display the original service name. Clients that enforce upstream signature checks or system runtime permissions may still be restricted.

The home screen shows the Android version, the service's execution identity, and the compatible Shizuku API version. Available interface languages are Simplified Chinese, Traditional Chinese, Tibetan (བོད་སྐད།), English, Turkish (Türkçe), Arabic (العربية), Indonesian (Bahasa Indonesia), Russian (Русский), Japanese (日本語), Korean (한국어), Uyghur (ئۇيغۇرچە), and Hindi (हिन्दी). The app can also follow the system language.

## Build

Use JDK 21, Android SDK 36 and 37, Build Tools 36.0.0, NDK 29.0.14206865, and CMake 3.31.6. Set `ANDROID_HOME` or the local `sdk.dir`, then run the following command from the repository root.

```sh
./gradlew :manager:assembleRelease
```

The unsigned APK is located in `manager/build/outputs/apk/release/`. Sign it locally with the Android SDK's apksigner. For a debug build, run `./gradlew :manager:assembleDebug` separately. Both build types share the rish generation path, so build them separately.

To bundle the Shizuku compatibility plugin in a release, provide the environment variables `MONETSU_SIGNING_STORE`, `MONETSU_SIGNING_PASSWORD`, and `MONETSU_SIGNING_ALIAS` (default: `monetcarlos`) before building. The app and plugins must use the same signing certificate.

## Sources and Licensing

MonetSU is maintained by MonetCarlos, and its source code is published in the [official MonetSU GitHub repository](https://github.com/monetcarlos2026/MonetSU). When redistributing source code or APKs, retain the attribution and source information in [NOTICE](NOTICE) relevant to the distributed material, in accordance with the applicable licenses.

This project is independently modified from [RikkaApps/Shizuku](https://github.com/RikkaApps/Shizuku/tree/b844bc491f1790c72328e1a8e5b2349f8978f0ea) and includes an adapted version of [Shizuku-API](https://github.com/RikkaApps/Shizuku-API/tree/a27f6e4151ba7b39965ca47edb2bf0aeed7102e5). The interface components come from Super Monet 2.2.22 and include adapted [AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass) code. See [NOTICE](NOTICE), the [Apache 2.0 license](LICENSE), and the [MIT license for the API](api/LICENSE).

### Use of the MonetSU Name

Under [Section 6 of the Apache-2.0 license](LICENSE), using the MonetSU project name as a third-party app brand requires separate permission from MonetCarlos.

- Without permission, third-party apps and derivative versions must not use `MonetSU`, `MonetSU+`, `MonetSU Plus`, `MonetSU Pro`, or other confusingly similar names as their branding, package names, application IDs, or parts of custom permission names.
- Reasonable references to MonetSU are permitted to identify the source, retain [NOTICE](NOTICE) attribution, or describe compatibility (for example, "Based on MonetSU" or "Compatible with MonetSU"). Clients may reference permissions defined by MonetSU in accordance with its published interface conventions.

### Derivative Versions and Original Author Attribution

- Forks, modified versions, merged versions, and repackaged builds must retain the original author name **MonetCarlos** and the [original MonetSU repository](https://github.com/monetcarlos2026/MonetSU). Retain both in the project's README and applicable distribution credits, together with the relevant [NOTICE](NOTICE) contents. Downstream projects may also credit their own maintainers and repositories.
- The first numeric segment of a derivative version must not exceed the limit published by the official MonetSU repository. For example, in `46.26.1227`, the major version is `46`, the segment before the first dot. The current limit is **46**: `46.x.x` complies with this rule, while `47.x.x` exceeds it. This is enforced by the [build-time version check](gradle/version-policy.gradle).

When contributing to this repository or using AI tools to merge, modify, or package the project, follow [AGENTS.md](AGENTS.md). See [LICENSE](LICENSE) and the [API license](api/LICENSE) for the source code licensing terms.
