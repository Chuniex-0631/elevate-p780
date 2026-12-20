"""Offline regression checks. Android assertions inspect source, not a device."""
from pathlib import Path
import importlib.util
import io
import shutil
import subprocess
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
        exported = {el.get(ANDROID+'name') for el in app if el.get(ANDROID+'exported') != 'false'}
        self.assertEqual(exported, {'.MainActivity', '.RootBrokerService'})

    def test_identity_checks(self):
        store = (JAVA/'RootGrantStore.java').read_text(encoding='utf8')
        lookup = store.split('public static Record describeCaller')[1].split('static boolean matches')[0]
        self.assertNotIn('get(c, uid)', lookup)
        for guard in ['packages.length != 1', 'signers.length != 1', 'applicationInfo.uid != uid']:
            self.assertIn(guard, lookup)
        self.assertIn('GrantIdentity.matches(', store)
        self.assertIn('shown.updatedAt != latest.updatedAt', store)
        broker = (JAVA/'RootBrokerService.java').read_text(encoding='utf8')
        self.assertEqual(broker.count('RootGrantStore.check('), 3)
        self.assertNotIn('RootGrantStore.get(', broker)

    @unittest.skipUnless(shutil.which('javac') and shutil.which('java'), 'requires JDK')
    def test_identity_policy(self):
        with tempfile.TemporaryDirectory() as output:
            subprocess.run(['javac', '-d', output, JAVA/'GrantIdentity.java',
                            ROOT/'tools/tests/GrantIdentityTest.java'], check=True)
            subprocess.run(['java', '-ea', '-cp', output,
                            'com.p780.wirelessprobe.GrantIdentityTest'], check=True)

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
