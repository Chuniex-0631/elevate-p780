# Changelog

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
