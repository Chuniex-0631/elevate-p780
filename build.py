"""Build the standalone Android app with platform 35, Build Tools 35.0.0 and a JDK."""
import argparse
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import xml.etree.ElementTree as ET
import zipfile

ROOT = Path(__file__).resolve().parent
SRC = ROOT / "src/main"
ANDROID = "{http://schemas.android.com/apk/res/android}"


def execute(*args):
    subprocess.run([str(arg) for arg in args], check=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--sdk", default=os.getenv("ANDROID_HOME") or os.getenv("ANDROID_SDK_ROOT"),
                        help="Android SDK directory")
    parser.add_argument("--ks", type=Path, help="PKCS12 or Java keystore for a signed build")
    parser.add_argument("--ks-alias", default="elevate-standard-preview")
    parser.add_argument("--ks-pass-file", type=Path, help="Private file containing the store password")
    parser.add_argument("--key-pass-file", type=Path, help="If different from the store password")
    parser.add_argument("--output", type=Path, help="Final APK file, written after the build succeeds")
    opts = parser.parse_args()
    if not opts.sdk:
        parser.error("Set ANDROID_HOME or pass --sdk")
    if bool(opts.ks) != bool(opts.ks_pass_file) or (opts.key_pass_file and not opts.ks):
        parser.error("Signing requires --ks and --ks-pass-file")
    suffix = ".exe" if os.name == "nt" else ""
    sdk = Path(opts.sdk).resolve()
    tools = sdk / "build-tools/35.0.0"
    api = sdk / "platforms/android-35/android.jar"
    java_home = os.getenv("JAVA_HOME")
    javac = Path(java_home) / "bin" / ("javac" + suffix) if java_home else shutil.which("javac")
    java = Path(java_home) / "bin" / ("java" + suffix) if java_home else shutil.which("java")
    if not java or not javac:
        parser.error("A JDK is required")
    manifest = SRC / "AndroidManifest.xml"
    name = ET.parse(manifest).getroot().get(ANDROID + "versionName")
    label = f"Elevate-Standard-{name}" + ("" if opts.ks else "-unsigned")
    target = (opts.output or ROOT / "build" / (label + ".apk")).resolve()
    target.parent.mkdir(parents=True, exist_ok=True)
    aapt = tools / ("aapt2" + suffix)
    align = tools / ("zipalign" + suffix)
    signer = [java, "-jar", tools / "lib/apksigner.jar"]

    with tempfile.TemporaryDirectory(dir=target.parent) as temporary:
        work = Path(temporary)
        for folder in ("gen", "classes", "dex"):
            (work / folder).mkdir()
        execute(aapt, "compile", "--dir", SRC / "res", "-o", work / "res.zip")
        execute(aapt, "link", "-I", api, "--manifest", manifest, "--java", work / "gen",
                "-o", work / "base.apk", work / "res.zip")
        sources = sorted((SRC / "java").rglob("*.java")) + sorted((work / "gen").rglob("*.java"))
        execute(javac, "--release", "8", "-encoding", "UTF-8", "-classpath", api,
                "-d", work / "classes", *sources)
        with zipfile.ZipFile(work / "classes.jar", "w") as archive:
            for item in sorted((work / "classes").rglob("*.class")):
                archive.write(item, item.relative_to(work / "classes").as_posix())
        execute(java, "-cp", tools / "lib/d8.jar", "com.android.tools.r8.D8",
                "--release", "--min-api", "28", "--lib", api,
                "--output", work / "dex", work / "classes.jar")
        with zipfile.ZipFile(work / "base.apk", "a", zipfile.ZIP_DEFLATED) as apk:
            apk.write(work / "dex/classes.dex", "classes.dex")
        aligned = work / "aligned.apk"
        execute(align, "-f", "4", work / "base.apk", aligned)
        if opts.ks:
            result = work / "signed.apk"
            key_pass = ["--key-pass", "file:" + str(opts.key_pass_file.resolve())] if opts.key_pass_file else []
            execute(*signer, "sign", "--ks", opts.ks, "--ks-key-alias", opts.ks_alias,
                    "--ks-pass", "file:" + str(opts.ks_pass_file.resolve()),
                    *key_pass,
                    "--v4-signing-enabled", "false", "--out", result, aligned)
            execute(*signer, "verify", "--verbose", result)
        else:
            result = aligned
        execute(align, "-c", "4", result)
        os.replace(result, target)
    print(target)


if __name__ == "__main__":
    main()
