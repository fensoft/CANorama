"""Package the built Windows host and its web assets; Python standard library only."""
from pathlib import Path
import zipfile

root = Path(__file__).resolve().parent
exe = root / 'build-native/can-bridge.exe'
if not exe.is_file():
    raise SystemExit('Build first: powershell -File esp/build-windows.ps1')
destination = root / 'dist/RT3-CAN-Windows.zip'
destination.parent.mkdir(exist_ok=True)
launcher = '@echo off\r\ncd /d "%~dp0"\r\nbin\\can-bridge.exe --data "%~dp0can-data" --web-root "%~dp0web"\r\npause\r\n'
readme = '''RT3 CAN - Windows

Extract the entire archive and run Start.cmd (Demarrer.cmd is a compatible alias).
Web: http://localhost:8888/
Android TCP: this computer's IP address, port 29500.
Android settings: CAN ESP / Windows connection -> TCP -> Connect.
Allow the program in Windows Firewall for local-network access if necessary.

Raw CAN works without a DBC. Enable Simulation in the web interface to generate
traffic. Android uploads its gzip DBC to an empty server on first connection;
the web interface can also import an existing .dbc.gz archive.
Saved packets and DBC live in can-data, created beside Start.cmd.
The web interface supports English, French, German, Spanish and Italian.
Language follows the browser by default; its selector remembers a local choice.
Only simulated CAN is enabled. No real CAN interface or driver is used.
KEY mask 0..15 is simulated on Windows. Close the console or use Ctrl+C to stop.

bin/can-bridge.exe --help lists configurable ports, data directory and ring size.
See GUIDE.md and PROTOCOL.md for architecture and the ESP version.
'''
with zipfile.ZipFile(destination, 'w', zipfile.ZIP_DEFLATED) as archive:
    archive.write(exe, 'bin/can-bridge.exe')
    for name in ('index.html', 'style.css', 'app.js', 'dbc.js', 'i18n.js'):
        archive.write(root / 'web' / name, 'web/' + name)
    for name, target in (('README.md', 'GUIDE.md'), ('PROTOCOL.md', 'PROTOCOL.md'),
                         ('third_party/cjson/LICENSE', 'licenses/cJSON-LICENSE'),
                         ('third_party/miniz/LICENSE', 'licenses/miniz-LICENSE')):
        archive.write(root / name, target)
    archive.writestr('Demarrer.cmd', launcher)
    archive.writestr('Start.cmd', launcher)
    archive.writestr('README.txt', readme)
print(destination)
