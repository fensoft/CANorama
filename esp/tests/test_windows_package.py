"""Verify the actual portable archive builder with disposable packaging inputs."""
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import unittest
import zipfile

ROOT = Path(__file__).resolve().parents[1]


class WindowsPackage(unittest.TestCase):
    def test_locale_bundle_and_both_launchers_are_in_portable_archive(self):
        with tempfile.TemporaryDirectory(prefix='can-package-i18n-') as tmp:
            fixture = Path(tmp)
            (fixture / 'build-native').mkdir()
            (fixture / 'build-native/can-bridge.exe').write_bytes(b'fixture executable')
            for name in ['package-windows.py', 'README.md', 'PROTOCOL.md',
                         'web/index.html', 'web/app.js', 'web/dbc.js',
                         'web/style.css', 'web/i18n.js',
                         'third_party/cjson/LICENSE', 'third_party/miniz/LICENSE']:
                target = fixture / name
                target.parent.mkdir(parents=True, exist_ok=True)
                shutil.copyfile(ROOT / name, target)
            subprocess.run([sys.executable, str(fixture / 'package-windows.py')],
                           check=True, capture_output=True, text=True)
            with zipfile.ZipFile(fixture / 'dist/RT3-CAN-Windows.zip') as archive:
                self.assertEqual(archive.read('web/i18n.js'), (ROOT / 'web/i18n.js').read_bytes())
                self.assertIn(b'/i18n.js', archive.read('web/index.html'))
                self.assertEqual(archive.read('Start.cmd'), archive.read('Demarrer.cmd'))
                self.assertIn(b'English, French, German, Spanish and Italian', archive.read('README.txt'))


if __name__ == '__main__':
    unittest.main(verbosity=2)
