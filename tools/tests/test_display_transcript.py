"""Run the isolated, Android-independent display tests."""
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / 'root-studio/java/com/p780/wirelessprobe'


class DisplayTests(unittest.TestCase):
    def run_java(self, name, *sources):
        if not shutil.which('java'):
            self.skipTest('Java is unavailable')
        if shutil.which('javac'):
            compiler = ['javac']
        elif 'jdk.compiler@' in subprocess.run(
                ['java', '--list-modules'], capture_output=True, text=True).stdout:
            compiler = ['java', '-m', 'jdk.compiler/com.sun.tools.javac.Main']
        else:
            self.skipTest('Java compiler unavailable')
        with tempfile.TemporaryDirectory() as output:
            subprocess.run([*compiler, '-encoding', 'UTF-8', '-d', output,
                            *[JAVA/source for source in sources], ROOT/'tools/tests'/(name+'.java')],
                           timeout=45, check=True)
            subprocess.run(['java', '-cp', output, 'com.p780.wirelessprobe.' + name],
                           timeout=15, check=True)

    def test_text_buffer(self):
        self.run_java('DisplayTranscriptTest', 'DisplayTranscript.java', 'DisplayPolicy.java')

    def test_settings_and_local_preview(self):
        self.run_java('StudioPreferencesTest', 'DisplayPreferences.java', 'DiagnosticSummary.java')

    def test_view_cleanup(self):
        source = (JAVA/'RootTerminalActivity.java').read_text(encoding='utf8')
        for guard in ['transcript.dispose()', 'page != transcript', 'id != displayId',
                      'main.removeCallbacksAndMessages(null)', 'scroll.removeCallbacks(followBottom)']:
            self.assertIn(guard, source)
        self.assertNotIn('new String(buf,0,n', source)

    def test_state_listener_lifecycle(self):
        source = (JAVA/'MainActivity.java').read_text(encoding='utf8')
        self.assertIn('.registerOnSharedPreferenceChangeListener(stateListener)', source)
        self.assertIn('.unregisterOnSharedPreferenceChangeListener(stateListener)', source)
        self.assertNotIn('postDelayed(this,650)', source)
        self.assertNotIn('WirelessFlow.setState(', source.split('private void render()')[1].split('private void onPrimary')[0])

    def test_reboot_cleanup_uses_session_store(self):
        source = (JAVA/'WirelessFlow.java').read_text(encoding='utf8')
        cleanup = source.split('static void resetIfStale')[1].split('static void saveAndPair')[0]
        self.assertRegex(cleanup, r'getSharedPreferences\("p780_wireless", Context.MODE_PRIVATE\)\s*\.edit\(\)\.remove\("root_token"\)')
