"""Check native built-in presentation metadata without translating protocol identifiers."""
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "src/com/fensoft/c4"
STRING = r'"(?:\\.|[^"\\])*"'


def strings(text):
    return [json.loads(value) for value in re.findall(STRING, text)]


def presentation_keys():
    required = set()
    for path in SRC.glob("*.java"):
        if path.name.startswith("Voice"):
            continue
        text = path.read_text(encoding="utf-8")
        for match in re.finditer(r'I18n\.t\(\s*(?:[A-Za-z_$][\w.$]*,\s*)?(' + STRING + r')', text):
            required.add(json.loads(match[1]))
    text = (SRC / "DashboardLayout.java").read_text(encoding="utf-8")
    for match in re.finditer(r'\bt\(([^\n]+)', text):
        required.update(strings(match[1])[1:3])
    text = (SRC / "C4Widgets.java").read_text(encoding="utf-8")
    for match in re.finditer(r'\b[bn]\(("[^"\n]*"\s*,\s*' + STRING + ')', text):
        required.add(strings(match[1])[1])
    for match in re.finditer(r'\.(?:binary|choice)\(([^;\n]+?)\)', text):
        values = strings(match[1])
        required.update(values[1:] if match[1].lstrip().startswith('"') else values)
    required.update(("Actif", "Inactif", "ALERTE", "Normal", "Local", "LO", "HI", "Ouverte", "Bouclée"))
    text = (SRC / "PortablePanels.java").read_text(encoding="utf-8")
    labels = text.split("static String label(", 1)[1].split("static String unit(", 1)[0]
    required.update(re.findall(r'return\s+"([^"\n]+)"\s*;', labels))
    required.update("Valeur " + str(i) for i in range(1, 7))
    required.update("Alerte " + str(i) for i in range(1, 5))
    required.update(strings(text.split("static String description(", 1)[1].split("static void configure(", 1)[0]))
    for name in ("DashboardEditor.java", "DashboardBackgrounds.java"):
        text = (SRC / name).read_text(encoding="utf-8")
        for match in re.finditer(r'\b(?:[A-Z_]*NAMES)\s*=\s*(?:new String\[\])?\s*\{([^}]+)\}', text):
            required.update(strings(match[1]))
    text = (SRC / "SettingsPanel.java").read_text(encoding="utf-8")
    block = text.split("CATEGORIES=", 1)[1].split("};", 1)[0]
    for match in re.finditer(r'\{([^}]+)\}', block):
        required.add(strings(match[1])[1])
    text = (SRC / "DashboardThemes.java").read_text(encoding="utf-8")
    for match in re.finditer(r'\bp\(([^\n]+)', text):
        required.update(strings(match[1])[1:3])
    return required - {"", "—"}


if __name__ == "__main__":
    required = presentation_keys()
    for code in ("en", "fr", "de", "es", "it"):
        catalogue = json.loads((ROOT / "assets/i18n" / (code + ".json")).read_text(encoding="utf-8"))
        missing = sorted(required - catalogue.keys())
        assert not missing, (code, "missing native built-in labels", missing)
    english = json.loads((ROOT / "assets/i18n/en.json").read_text(encoding="utf-8"))
    for source, expected in {"Contact": "Ignition", "Régime moteur": "Engine speed", "Régulateur": "Cruise control", "Marche": "On", "Arrêt": "Off", "Coffre": "Boot", "Rapport": "Gear", "Bouclée": "Buckled", "Lunette chauffante": "Heated rear window"}.items():
        assert english[source] == expected, (source, "automotive terminology regression")
    print(f"PASS {len(required)} native built-in metadata and literal lookup keys in five languages")
