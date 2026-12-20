# Third-party notices

P780 Root Studio integrates or uses at build time the following components.

- **RikkaApps / Shizuku** — pairing native compatibility library `libs/libadb.so`, extracted from official Shizuku v13.6.0 (arm64-v8a), reference source at <https://github.com/RikkaApps/Shizuku>. Apache License 2.0; see <https://www.apache.org/licenses/LICENSE-2.0>. No Shizuku application or service is required at runtime.
- **LSPosed HiddenApiBypass 6.1** — `libs/hiddenapibypass-6.1.aar`, `libs/classes.jar`, Maven Central `org.lsposed.hiddenapibypass:hiddenapibypass:6.1`; Apache License 2.0; <https://github.com/LSPosed/AndroidHiddenApiBypass>.
- **Bouncy Castle Java 1.80** — `bcprov-jdk18on`, `bcpkix-jdk18on`, `bcutil-jdk18on`; used locally to generate per-install ADB RSA keys and X.509 client certificates. MIT-style Bouncy Castle licence; <https://www.bouncycastle.org/licence.html>.
- **GhostLock54 P780** — native userspace exploit source under `native/ghostlock54-p780-src/`, derived from the user's P780 research and OPPO GhostLock54 v17.3 upstream credits; distributed for research on the owner's device.
- **P780 KernelSU LKM research** — no KernelSU kernel code or binary module is bundled. See `../../docs/root-studio/LKM_RESEARCH.md`.

The extracted native `libadb.so` is included only for reproducible compatibility
research and should be rebuilt from reviewed upstream sources for a formal
store-distributed binary.
