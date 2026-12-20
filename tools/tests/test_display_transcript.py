"""Run the isolated, Android-independent display tests."""
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import xml.etree.ElementTree as ET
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

    def test_terminal_resize_contract(self):
        manifest = ET.parse(ROOT/'root-studio/AndroidManifest.xml')
        ns = '{http://schemas.android.com/apk/res/android}'
        activity, = [a for a in manifest.findall('application/activity')
                     if a.get(ns+'name') == '.RootTerminalActivity']
        self.assertEqual(activity.get(ns+'windowSoftInputMode'), 'adjustResize')
        source = (JAVA/'RootTerminalActivity.java').read_text(encoding='utf8')
        for guard in ['IME_FLAG_NO_PERSONALIZED_LEARNING', 'IME_FLAG_NO_EXTRACT_UI',
                      'FLAG_SECURE', 'IMPORTANT_FOR_AUTOFILL_NO', 'scroll.addOnLayoutChangeListener',
                      'display.shouldFollow(', 'new LinearLayout.LayoutParams(-1, 0, 1f)']:
            self.assertIn(guard, source)
        self.assertEqual(re.findall(r'root.addView\(([^,]+),', source),
                         ['sessionBar()', 'scroll', 'entry'])
        for view in ('entry', 'status', 'scroll'):
            self.assertNotIn(view + '.setVisibility(', source)

    def test_terminal_minimal_surface(self):
        source = (JAVA/'RootTerminalActivity.java').read_text(encoding='utf8')
        for removed in ('HorizontalScrollView', 'chipRow', 'String[][] quick', 'submit(q[',
                        'panelLimit(', 'header()'):
            self.assertNotIn(removed, source)
        self.assertEqual(re.findall(r'menu.getMenu\(\).add\("([^"]+)"', source),
                         ['复制全部输出', '清屏', '重连', '请求退出'])
        for view in ('input', 'output', 'prompt'):
            self.assertIn(view + '.setTextSize(display.textSp)', source)
        self.assertIn('button.setContentDescription(label)', source)
        self.assertIn('退出终端不会恢复系统权限', source)
        for action in ('清屏', '确认复制', '请求退出'):
            self.assertIn('.setPositiveButton("' + action + '"', source)
        self.assertEqual(source.count('.setNegativeButton("取消", null)'), 3)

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

    def test_theme_contrast_and_system_mode(self):
        self.run_java('StudioPaletteTest', 'DisplayPreferences.java', 'StudioPalette.java')

    def test_private_settings_entry(self):
        manifest = ET.parse(ROOT/'root-studio/AndroidManifest.xml')
        ns = '{http://schemas.android.com/apk/res/android}'
        entries = [a for a in manifest.findall('application/activity')
                   if a.get(ns+'name') == '.StudioSettingsActivity']
        self.assertEqual(len(entries), 1)
        self.assertEqual(entries[0].get(ns+'exported'), 'false')
        home = (JAVA/'MainActivity.java').read_text(encoding='utf8')
        self.assertIn('StudioSettingsActivity.class', home)
        display = (JAVA/'StudioDisplay.java').read_text(encoding='utf8')
        self.assertIn('getSharedPreferences("studio_display", Context.MODE_PRIVATE)', display)
        self.assertIn('if (!expected.canReplace(store.getAll())) return false;', display)

    def test_local_diagnostics_have_no_export_path(self):
        for name in ('StudioSettingsActivity.java', 'StudioDisplay.java', 'DiagnosticSummary.java'):
            source = (JAVA/name).read_text(encoding='utf8')
            for forbidden in ('root_token', 'p780_wireless', 'p780_auto', 'ClipboardManager',
                              'java.net.', 'java.io.', 'android.util.Log', 'ACTION_SEND', 'getSystemService('):
                self.assertNotIn(forbidden, source, name)
        screen = (JAVA/'StudioSettingsActivity.java').read_text(encoding='utf8')
        self.assertEqual(screen.count('StudioDisplay.save('), 1)
        self.assertIn('DiagnosticSummary.preview(code, Build.VERSION.SDK_INT, StudioDisplay.read(this))', screen)

    def test_draft_survives_recreation_without_rebasing(self):
        screen = (JAVA/'StudioSettingsActivity.java').read_text(encoding='utf8')
        for guard in ['remember(state, "baseline", baseline)', 'remember(state, "draft", draft())',
                      'baseline = restore(state, "baseline", saved)', 'draft = restore(state, "draft", saved)',
                      'StudioDisplay.save(this, baseline, draft())']:
            self.assertIn(guard, screen)

    def test_home_history_excludes_connection_detail(self):
        home = (JAVA/'MainActivity.java').read_text(encoding='utf8')
        render = home.split('private void render()')[1].split('private void onPrimary')[0]
        self.assertEqual(re.findall(r'addLog\((.*?)\);', render), ['h'])
        flow = (JAVA/'WirelessFlow.java').read_text(encoding='utf8')
        self.assertNotRegex(flow, r'(?:setContentText|setState)\([^;]*\bhost\b')

    def test_settings_layout_and_dirty_state(self):
        self.run_java('SettingsLayoutTest', 'SettingsLayout.java', 'DisplayPreferences.java')

    def test_single_navigation_and_history(self):
        home = (JAVA/'MainActivity.java').read_text(encoding='utf8')
        self.assertEqual(home.count('StudioSettingsActivity.class'), 1)
        self.assertEqual(home.count('openRootTerminal();'), 1)
        self.assertNotIn('testRoot()', home)
        self.assertIn('historyExpanded ? View.VISIBLE : View.GONE', home)
        self.assertNotIn('putString("logs"', home)

    def test_settings_save_and_exit(self):
        screen = (JAVA/'StudioSettingsActivity.java').read_text(encoding='utf8')
        self.assertIn('save.setEnabled(changed)', screen)
        self.assertIn('back.setOnClickListener(v -> onBackPressed())', screen)
        self.assertIn('放弃未保存的修改', screen)
        self.assertIn('follow.setOnCheckedChangeListener', screen)
        self.assertNotIn('取消修改', screen)
        self.assertIn('page.addView(bar', screen)
        self.assertIn('page.addView(scroll', screen)

    def test_android11_deferred_bars(self):
        code = (JAVA/'StudioDisplay.java').read_text(encoding='utf8')
        self.assertLess(code.index('window.getDecorView().post('), code.index('window.getInsetsController()'))
