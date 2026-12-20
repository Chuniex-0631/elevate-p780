# SU compatibility layer (experimental, based on Root Studio temporary root)

This branch replaces the frozen KernelSU LKM product direction with a session-only
`su` compatibility layer over Root Studio's already verified temporary root.

## Verified on P780

- `Runtime.exec(new String[]{"su","-c","id"})` from an ordinary app UID 10221.
- First request is refused (`rc=126`) until approved in Root Studio Root grants.
- After approval: `uid=0(root) gid=0(root) groups=0(root) context=u:r:kernel:s0`, exit 0.
- Revoke immediately denies subsequent calls (exit 126).
- `su -c id` and interactive `printf 'id\ncd /data/local/tmp\npwd\nexit\n' | su`.
- Interactive shell keeps state across lines (`pwd` is `/data/local/tmp` after `cd`).
- Root Studio automatically stages and installs the temporary su during normal root activation.
- Reboot removes `/system/xbin/su` and restores SELinux Enforcing.

## Design

- Root Studio `SuCompatServer` listens on abstract local socket `@p780-su`.
- Caller identity comes from Android LocalSocket peer credentials (kernel UID/PID),
  never from client-supplied identity. `RootGrantStore` resolves package and signer.
- The su client contains no root token or credential. It only talks to Root Studio.
- Rootd keeps its authenticated socket and runs approved commands as uid0.
- Rootd `SHELL` spawns `/system/bin/sh -i` with the authenticated socket as
  stdin/stdout/stderr; rootd accepts each connection in a forked handler, and the
  Java gateway handles each su session in its own thread.
- `/system/xbin/su` is exposed by binding a tmpfs mirror over `/system` with original
  top-level directories bind-mounted. Changes are memory-only and reboot restores them.
- RootBroker AIDL authorization remains available and shares the UID/signature grant
  store with su.

## Known limits

- One-shot `su -c` and basic interactive pipe sessions only.
- No PTY yet (experimental /dev/ptmx relay was reverted after it hung on P780).
- stdout/stderr are merged over one socket; no separate stderr or full signal/job control.
- libsu compatibility is not yet tested.
- Source/assets in this directory are integration work-in-progress; the public
  `root-studio-v1.0.0` Release remains the last stable published APK.
