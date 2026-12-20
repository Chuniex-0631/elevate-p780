"""Offline regression checks. Android assertions inspect source, not a device."""
from pathlib import Path
import importlib.util
import io
import re
import tempfile
import unittest
from unittest.mock import patch
import xml.etree.ElementTree as ET
import zipfile

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / 'root-studio/java/com/p780/wirelessprobe'
ANDROID = '{http://schemas.android.com/apk/res/android}'
spec = importlib.util.spec_from_file_location('gsi_download', ROOT / 'tools/gsi/gsi_download.py')
gsi = importlib.util.module_from_spec(spec)
spec.loader.exec_module(gsi)


class SafetyTests(unittest.TestCase):
    def test_components(self):
        app = ET.parse(ROOT / 'root-studio/AndroidManifest.xml').find('application')
        self.assertEqual(app.get(ANDROID+'allowBackup'), 'false')
        self.assertEqual(app.get(ANDROID+'fullBackupContent'), 'false')
        launcher = app.find("activity")
        self.assertEqual(launcher.get(ANDROID+'name'), '.MainActivity')
        self.assertEqual(launcher.get(ANDROID+'exported'), 'true')
        for component in app:
            if component is not launcher:
                self.assertEqual(component.get(ANDROID+'exported'), 'false')
        self.assertEqual({e.get(ANDROID+'name') for e in app.findall('receiver')},
                         {'.AdbReceiver', '.PairReplyReceiver'})

    def test_no_external_broker(self):
        service = (JAVA/'RootBrokerService.java').read_text(encoding='utf8')
        self.assertRegex(service, r'onBind\(Intent intent\)\s*\{[^}]*return null;\s*\}')
        self.assertNotIn('sInstance', service)
        self.assertFalse(list((ROOT/'root-studio').rglob('IRootBroker.aidl')))
        for source in JAVA.glob('*.java'):
            self.assertNotRegex(source.read_text(encoding='utf8'),
                                r'IRootBroker|RootGrantStore|GrantIdentity|RootBrokerProtocol')

    def test_sensitive_log_regressions(self):
        for source in JAVA.glob('*.java'):
            code = source.read_text(encoding='utf8')
            for call in re.findall(r'\b(?:Log\.[a-z]+|log)\([^;]*?\);', code):
                self.assertNotRegex(call, r'(?i)\b(tok|token|result|output|host|port|detail|password)\b|SHELL_RESULT|getMessage\(',
                                    source.name)

    def test_screen_and_copy_privacy(self):
        terminal = (JAVA/'RootTerminalActivity.java').read_text(encoding='utf8')
        self.assertIn('FLAG_SECURE', terminal)
        self.assertIn('IME_FLAG_NO_PERSONALIZED_LEARNING', terminal)
        self.assertEqual(terminal.count('setPrimaryClip('), 1)
        self.assertIn('setPositiveButton', terminal.split('setPrimaryClip(')[0])
        self.assertNotIn('setTextIsSelectable(true)', terminal)

    def test_no_disk_polling_in_render(self):
        activity = (JAVA/'MainActivity.java').read_text(encoding='utf8')
        self.assertEqual(activity.count('WirelessFlow.resetIfStale(this)'), 1)
        self.assertNotIn('resetIfStale', activity.split('private void render()')[1])

    def test_no_pair_code_storage(self):
        flow = (JAVA/'WirelessFlow.java').read_text(encoding='utf8')
        self.assertNotIn('save(c,"pair_code"', flow)
        self.assertIn('remove("pair_code")', flow)

    def test_tag_validation_only(self):
        workflow = (ROOT/'.github/workflows/repository-release.yml').read_text(encoding='utf8')
        for forbidden in ('contents: write', 'gh release', '.apk'):
            self.assertNotIn(forbidden, workflow)


class ArchiveTests(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.dest = Path(folder.name)/'archive.zip'
        self.dest.write_bytes(b'old')

    def transfer(self, data, length):
        response = io.BytesIO(data)
        response.headers = {'Content-Length': str(length)}
        with patch.object(gsi, 'urlopen', return_value=response):
            gsi.download('mock', self.dest)

    def test_rejects_truncation(self):
        with self.assertRaises(ValueError):
            self.transfer(b'x', 10)
        self.assertEqual(self.dest.read_bytes(), b'old')
        self.assertEqual(list(self.dest.parent.iterdir()), [self.dest])

    def test_rejects_invalid_archive(self):
        with self.assertRaises(zipfile.BadZipFile):
            self.transfer(b'x', 1)
        self.assertEqual(self.dest.read_bytes(), b'old')

    def test_accepts_complete_archive(self):
        stream = io.BytesIO()
        with zipfile.ZipFile(stream, 'w') as archive:
            archive.writestr('file', b'data')
        data = stream.getvalue()
        self.transfer(data, len(data))
        self.assertEqual(self.dest.read_bytes(), data)
