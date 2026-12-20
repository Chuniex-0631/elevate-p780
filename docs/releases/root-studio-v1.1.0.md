# Root Studio 1.1.0 — In-App Root Terminal

Root Studio pivots from managing third-party root apps to using its own temporary root safely inside the app.

- New `RootTerminalActivity`: authenticated interactive root shell over rootd `SHELL`.
- Live terminal output, command input, clear, copy output, reconnect, exit.
- Quick commands: id, getenforce, uname, boot_id, processes, storage, temp directory.
- Removed RootGrantsActivity, exported RootBroker binding, SuCompatServer, temporary `/system/xbin/su` deployment and all su/libsu product code.
- RootBrokerService is internal-only foreground session notifier with `onBind()` returning null; manifest service exported=false.
- Verified on P780: terminal connects as uid=0 root kernel domain; `id` displays root identity; quick diagnostic commands return; reboot restores Enforcing and removes temporary session.

APK: `P780-RootStudio-1.1.0.apk` (2,364,153 bytes)  
SHA-256: `5fb07a898cac12bf40ab2a9ad8394ae0ed614be16452e5ba3f0b9753b51e6557`  
Status: source/test build prepared; GitHub Release not yet created.
