"""Install the signed APK on a disposable emulator and check the three real Android pages."""
import argparse
from pathlib import Path
import re
import subprocess
import time
import xml.etree.ElementTree as ET

PACKAGE = "top.dcmqht.elevate.standard"


def smoke(serial, apk):
    def adb(*args, timeout=45):
        result = subprocess.run(["adb", "-s", serial, *map(str, args)], check=True,
                                stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=timeout)
        return result.stdout.decode("utf-8", errors="replace").strip()

    def find(text=None, view_class=None, timeout=50):
        deadline = time.monotonic() + timeout
        while time.monotonic() < deadline:
            try:
                raw = adb("exec-out", "uiautomator", "dump", "/dev/tty", timeout=12)
                first = raw.find("<hierarchy")
                last = raw.rfind("</hierarchy>")
                if first >= 0 and last >= first:
                    tree = ET.fromstring(raw[first:last + len("</hierarchy>")])
                    for item in tree.iter("node"):
                        if item.get("package") != PACKAGE:
                            continue
                        if text is not None and item.get("text") != text:
                            continue
                        if view_class is not None and item.get("class") != view_class:
                            continue
                        return item
            except (ET.ParseError, subprocess.TimeoutExpired, subprocess.CalledProcessError):
                pass
            time.sleep(0.4)
        raise AssertionError(f"View missing: {text!r}, {view_class!r}")

    def tap(node):
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds", "")))
        adb("shell", "input", "tap", (x1 + x2) // 2, (y1 + y2) // 2)

    if adb("shell", "getprop", "ro.kernel.qemu") != "1":
        raise RuntimeError("This installation test requires a disposable Android emulator")
    adb("install", "-r", apk)
    adb("shell", "am", "start", "-W", "-n", PACKAGE + "/.MainActivity")
    find("本机信息")
    tap(find("存储", "android.widget.Button"))
    find("应用可用")
    tap(find("应用", "android.widget.Button"))
    tap(find(view_class="android.widget.EditText"))
    adb("shell", "input", "text", PACKAGE)
    tap(find(PACKAGE, "android.widget.TextView"))
    find("系统应用信息与存储")
    print("Signed APK installed and started: device, storage, package search and system details verified.")


if __name__ == "__main__":
    args = argparse.ArgumentParser(description=__doc__)
    args.add_argument("--serial", required=True)
    args.add_argument("apk", type=Path)
    opts = args.parse_args()
    smoke(opts.serial, opts.apk.resolve())
