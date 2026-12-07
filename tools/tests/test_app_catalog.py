"""Offline checks for the installed-app model and public Android UI."""
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest

SRC = Path(__file__).resolve().parents[2] / "app/elevate/app/src"
PACKAGE = Path("java/top/dcmqht/p780ipsec")


class AppCatalogTests(unittest.TestCase):
    @unittest.skipUnless(shutil.which("javac") and shutil.which("java"), "requires a JDK")
    def test_search_filter_and_sort(self):
        with tempfile.TemporaryDirectory() as output:
            subprocess.run(["javac", "-encoding", "UTF-8", "-d", output,
                            SRC / "main" / PACKAGE / "AppCatalog.java",
                            SRC / "test" / PACKAGE / "AppCatalogTest.java"], check=True)
            subprocess.run(["java", "-cp", output, "top.dcmqht.p780ipsec.AppCatalogTest"], check=True)

    @unittest.skipUnless(shutil.which("javac"), "requires a JDK")
    def test_public_views_compile_with_installed_android_platform(self):
        sdk = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
        if not sdk:
            self.skipTest("requires an installed Android SDK")
        platforms = {}
        for jar in (Path(sdk) / "platforms").glob("android-*/android.jar"):
            level = jar.parent.name.removeprefix("android-")
            if level.isdecimal() and int(level) >= 30:
                platforms[int(level)] = jar
        if not platforms:
            self.skipTest("requires Android platform 30 or later")
        sources = SRC / "main" / PACKAGE
        with tempfile.TemporaryDirectory() as output:
            subprocess.run(["javac", "-encoding", "UTF-8", "-classpath", platforms[min(platforms)],
                            "-d", output, sources / "AppCatalog.java", sources / "ElevateUi.java",
                            sources / "InstalledAppsPage.java"], check=True)
