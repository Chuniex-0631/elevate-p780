"""Verify the Standard release's APK, signer, exported entry point and permission set."""
import argparse
import hashlib
import os
from pathlib import Path
import re
import subprocess
import xml.etree.ElementTree as ET
import zipfile

ROOT = Path(__file__).resolve().parent
ANDROID = "{http://schemas.android.com/apk/res/android}"
SIGNER = "e5377eb9d78450a537f7d989d042b0c194a50a4a4492d086274fe226262ebdde"
PERMISSIONS = {"android.permission.QUERY_ALL_PACKAGES", "android.permission.PACKAGE_USAGE_STATS",
               "android.permission.REQUEST_DELETE_PACKAGES"}


def output(*args):
    return subprocess.check_output([str(arg) for arg in args], text=True, encoding="utf-8")


def require(condition, message):
    if not condition:
        raise ValueError(message)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--sdk", default=os.getenv("ANDROID_HOME") or os.getenv("ANDROID_SDK_ROOT"))
    args = parser.parse_args()
    if not args.sdk:
        parser.error("Set ANDROID_HOME or pass --sdk")
    manifest = ET.parse(ROOT / "src/main/AndroidManifest.xml").getroot()
    name = manifest.get(ANDROID + "versionName")
    code = manifest.get(ANDROID + "versionCode")
    package = manifest.get("package")
    apk = ROOT / "release" / f"Elevate-Standard-{name}.apk"
    sums = (apk.parent / "SHA256SUMS").read_text(encoding="ascii").strip()
    digest = hashlib.sha256(apk.read_bytes()).hexdigest()
    require(sums == f"{digest}  {apk.name}", "APK checksum mismatch")
    tools = Path(args.sdk) / "build-tools/35.0.0"
    ext = ".exe" if os.name == "nt" else ""
    java = (Path(os.environ["JAVA_HOME"]) / "bin" / ("java" + ext)
            if "JAVA_HOME" in os.environ else "java")
    signature = output(java, "-jar", tools / "lib/apksigner.jar", "verify", "--verbose", "--print-certs", apk)
    require(re.findall(r"Signer #\d+ certificate SHA-256 digest: ([0-9a-f]+)", signature) == [SIGNER],
            "Unexpected signing certificate")
    subprocess.run([str(tools / ("zipalign" + ext)), "-c", "4", str(apk)], check=True)
    aapt = tools / ("aapt2" + ext)
    badging = output(aapt, "dump", "badging", apk)
    require(f"package: name='{package}' versionCode='{code}' versionName='{name}'" in badging,
            "Package or version mismatch")
    require(re.search(r"^(?:minSdkVersion|sdkVersion):'28'$", badging, re.M)
            and "targetSdkVersion:'35'" in badging, "Unexpected Android range")
    require("application-debuggable" not in badging, "APK is debuggable")
    require(set(re.findall(r"^uses-permission(?:-sdk-\d+)?: name='([^']+)'", badging, re.M))
            == PERMISSIONS, "Unexpected permission set")
    require(f"launchable-activity: name='{package}.MainActivity'" in badging, "Unexpected launcher")
    xml = output(aapt, "dump", "xmltree", apk, "--file", "AndroidManifest.xml")
    components = re.findall(r"^\s*E: (activity-alias|activity|service|provider|receiver|instrumentation)\b", xml, re.M)
    require(components == ["activity"], f"Unexpected components: {components}")
    with zipfile.ZipFile(apk) as archive:
        require(archive.testzip() is None, "Corrupt entry")
        for item in archive.namelist():
            require(item in {"AndroidManifest.xml", "resources.arsc", "classes.dex"}
                    or item.startswith(("res/", "META-INF/")), f"Unexpected APK entry: {item}")
    print(f"{apk.name}\n{package} · {name} ({code}) · API 28+ / target 35\nAPK SHA-256 {digest}\nSigner SHA-256 {SIGNER}")


if __name__ == "__main__":
    main()
