# Changelog

## 1.1.0 — 2026-12-20

- Product direction changed to an in-app root workbench instead of a third-party root manager.
- Added `RootTerminalActivity`: authenticated, full-duplex interactive root shell with live output.
- Added command input, run-on-IME, clear, copy output, reconnect, exit and root diagnostic quick buttons.
- Home primary action now opens Root Terminal; notification text updated.
- Removed RootGrantsActivity, SuCompatServer, su assets and automatic `/system/xbin/su` deployment.
- RootBrokerService is internal-only foreground notification support (`onBind()` returns null, manifest exported=false, no intent filter).
- Version 1.1.0 (versionCode 11); rebuilt signed APK.

## 1.0.0 — 2026-12-20

- First independent Root Studio release for P780; removes Shizuku runtime dependency.
- Automatic NSD pairing service discovery with notification inline pairing-code reply.
- Automatic ADB connect-port discovery.
- Own TLS 1.3 / STLS / CNXN / shell client and bundled P780 exploit/rootd staging.
- Per-install local RSA ADB key and self-signed client certificate.
- In-app RootBroker authorization by Binder UID/package/signature, foreground keepalive, revoke.
- Single-page onboarding, status timeline, quick root validation, stale-session and duplicate-trigger guards.
- Notification lifecycle cleanup; active-session notification is dismissible instead of ongoing.
- Custom launcher icon and rebuilt release APK.
