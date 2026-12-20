"""Keep product navigation separate from historical material."""
import re
import subprocess
import unittest
from pathlib import Path
from urllib.parse import unquote

ROOT = Path(__file__).resolve().parents[2]


class ProductDocs(unittest.TestCase):
    def test_index_covers_tracked_documents_once(self):
        names = subprocess.check_output(['git', 'ls-files', '-z'], cwd=ROOT).decode().split('\0')
        expected = [n for n in names if n.endswith('.md') and n != 'docs/index.md']
        index = (ROOT / 'docs/index.md').read_text(encoding='utf8')
        paths = re.findall(r'^\| \[.*?\]\(\.\./(.*?)\) \|', index, re.M)
        self.assertCountEqual(expected, [unquote(path) for path in paths])
        self.assertLess(index.index('## P780 Root Studio'), index.index('## 研究报告'))

    def test_product_notes_and_log_agree(self):
        log = (ROOT / 'root-studio/CHANGELOG.md').read_text(encoding='utf8')
        version = re.search(r'^## (\d+\.\d+\.\d+)\b', log, re.M).group(1)
        tag = 'root-studio-v' + version
        self.assertTrue((ROOT / 'docs/releases' / (tag + '.md')).is_file())
        for doc in ('docs/STATUS.md', 'docs/RELEASING.md', 'release/README.md'):
            self.assertIn(tag, (ROOT / doc).read_text(encoding='utf8'), doc)

    def test_archived_snapshots_are_linked(self):
        archive = (ROOT / 'archive/README.md').read_text(encoding='utf8')
        for stem in ('README', 'ARCHITECTURE', 'NEXT_STEPS', 'STATUS', 'RELEASING'):
            path = 'docs/archive/' + stem + '-20261220.md'
            self.assertIn(path, archive)
            self.assertTrue((ROOT / path).is_file())
