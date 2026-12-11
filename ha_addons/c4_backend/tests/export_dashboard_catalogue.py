"""Regenerate the packaged catalogue from Android (run from backend directory)."""
import hashlib
import json
from pathlib import Path
import re


def catalogue():
    root = Path(__file__).resolve().parents[3]
    source = root / 'android/app/src/com/fensoft/c4/DashboardLayout.java'
    raw = source.read_bytes()
    text = raw.decode('utf-8')
    pattern = r't\("([^"]+)","([^"]+)","([^"]+)","([^"]*)","([^"]*)","([^"]*)",([\d.-]+),([\d.-]+),(\d+),(\d+)\)'
    widgets = [dict(zip(('id', 'name', 'group', 'renderer', 'key', 'unit', 'min', 'max', 'w', 'h'),
                        (*m[:6], float(m[6]), float(m[7]), int(m[8]), int(m[9]))))
               for m in re.findall(pattern, text)]
    overlays = re.findall(r'"([^"]+)"', re.search(r'OVERLAYS=\{([^}]+)\}', text)[1])
    assert widgets and overlays
    directory = source.parent
    editor = (directory / 'DashboardEditor.java').read_text(encoding='utf-8')
    def array(name):
        return re.findall(r'"([^"]*)"', re.search(r'\b' + name + r'=(?:new String\[\])?\{([^}]+)\}', editor)[1])
    portable = (directory / 'PortablePanels.java').read_text(encoding='utf-8')
    panels = {m[0]: m[1:] for row in re.findall(r'\{([^{}]+)\}', re.search(r'MODELS\s*=\s*\{(.*?)\};', portable, re.S)[1])
              if (m := re.findall(r'"([^"]+)"', row))}
    physical = (directory / 'C4Widgets.java').read_text(encoding='utf-8')
    panels.update({name: re.findall(r'\b[bn]\("([^"]+)"', body)
                   for name, body in re.findall(r'type\("([^"]+)",(.*?)\);', physical)})
    for widget in widgets:
        if widget['id'] in panels:
            widget['input_keys'] = panels[widget['id']]
    return {'format': 'CANorama.dashboard', 'versions': [1, 2, 3], 'columns': 8, 'rows': 5,
            'max_pages': 64, 'source': str(source.relative_to(root)).replace('\\', '/'),
            'source_sha256': hashlib.sha256(raw).hexdigest(), 'widgets': widgets, 'overlays': overlays,
            'triggers': array('TRIGGERS'), 'positions': array('POSITIONS'),
            'runtime_sources': array('SOURCE_KEYS') + ['local.' + k for k in array('LOCAL_KEYS')] + ['android.' + k for k in array('ANDROID_KEYS')],
            'constraint_sources_sha256': {name: hashlib.sha256((directory / name).read_bytes()).hexdigest()
                for name in ('DashboardBackup.java', 'DashboardEditor.java', 'VehicleModelSources.java',
                             'OverlayConditions.java', 'PortablePanels.java', 'C4Widgets.java', 'DashboardPages.java')},
            'source_format': {'key': 'dbc', 'dbc': '<SHA-256 of exact DBC text loaded on Android>',
                              'bus': 'Confort or Chargeur CD', 'signal': '<decimal DBC BO_ id>:<signal name>',
                              'factor': 1, 'offset': 0, 'unit': 'auto'},
            'guidance': ['Use generic instruments with explicit DBC sources for portable proposals.',
                         'DBC signal values already include DBC scale/offset; do not apply them twice.',
                         'Panel inputs and runtime sources depend on Android; catalogue defaults are not complete panel recipes.',
                         'An extended BO_ ID includes the DBC 0x80000000 flag in Android signal keys.',
                         'Validation does not prove visual rendering or vehicle semantics.']}


if __name__ == '__main__':
    target = Path(__file__).resolve().parents[1] / 'app/dashboard_catalog.json'
    target.write_text(json.dumps(catalogue(), ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
