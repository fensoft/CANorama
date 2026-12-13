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
        if path.name.startswith("Voice") and path.name != "VoiceSettings.java":
            continue
        text = path.read_text(encoding="utf-8")
        if path.name == "I18n.java":
            for match in re.finditer(r'\bt\(\s*(' + STRING + r')', text):
                required.add(json.loads(match[1]))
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
    preset = json.loads((ROOT / "assets/dashboard-presets/vehicle-dashboard.json").read_text(encoding="utf-8"))
    required.update(page["title"] for page in preset["pages"])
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
    text = (SRC / "SettingsRoutes.java").read_text(encoding="utf-8")
    routes = []
    for match in re.finditer(r'^\s*(add|family|leaf)\(([^\n]+)', text, re.MULTILINE):
        values = strings(match[2])
        # add: id, parent (possibly null), family, title, icon, aliases;
        # family: id, title, icon; leaf: id, parent, title, aliases.
        title = values[-3] if match[1] == "add" else values[1 if match[1] == "family" else 2]
        routes.append(values[0])
        required.add(title)
    expected_routes = {"overview", "vehicle_group", "display_group", "commands_group", "connections_group", "data_group", "system_group", "vehicle", "favorites", "appearance", "dashboard", "overlays", "associations", "voice", "voice_preferences", "plugins", "can", "sync", "sync_status", "sources", "esp_info", "backup_save", "backup_restore", "exports", "updates", "android_updates", "esp_firmware", "permissions", "applications", "diagnostics", "about"}
    assert expected_routes <= set(routes) and len(routes) == len(set(routes)), "settings route title coverage"
    # These ternary labels are intentionally not captured by the literal-call scan.
    required.update(("Action activée", "Action désactivée"))
    # Display-only reference metadata and dynamic plugin-state keys are assembled
    # outside literal I18n.t calls; keep their five-language coverage explicit.
    required.update(("Véhicule %s", "Architecture %s", "Bus %s",
                     "%s : définitions concurrentes exclues",
                     "%s : deux variantes exclues car ambiguës.",
                     "DBC confort embarquée précédente",
                     "Les transports ISO-TP restent bruts dans la DBC.",
                     "Vérification du plugin…", "Plugin en cours d’exécution",
                     "Plugin installé · arrêté", "Plugin retiré de la passerelle",
                     "Suppression en attente de connexion", "État du plugin indisponible",
                     "Plugin suspendu", "Retirer de la passerelle", "Réessayer la suppression"))
    text = (SRC / "DashboardThemes.java").read_text(encoding="utf-8")
    for match in re.finditer(r'\bp\(([^\n]+)', text):
        required.update(strings(match[1])[1:3])
    text = (SRC / "DashboardWidgets.java").read_text(encoding="utf-8")
    for match in re.finditer(r'new Style\(([^\n]+)', text):
        required.update(strings(match[1])[1:3])
    return required - {"", "—"}


if __name__ == "__main__":
    required = presentation_keys()
    for code in ("en", "fr", "de", "es", "it"):
        catalogue = json.loads((ROOT / "assets/i18n" / (code + ".json")).read_text(encoding="utf-8"))
        missing = sorted(required - catalogue.keys())
        assert not missing, (code, "missing native built-in labels", missing)
    english = json.loads((ROOT / "assets/i18n/en.json").read_text(encoding="utf-8"))
    for path in SRC.glob("*.java"):
        text = path.read_text(encoding="utf-8")
        for match in re.finditer(r'\.(?:setText|setTitle|setMessage|setHint|setError|setContentDescription)\(\s*(' + STRING + r')', text):
            value = json.loads(match[1])
            assert value not in english or english[value] == value, (path.name, "untranslated UI literal", value)
    for source, expected in {"Contact": "Ignition", "Régime moteur": "Engine speed", "Régulateur": "Cruise control", "Marche": "On", "Arrêt": "Off", "Coffre": "Boot", "Rapport": "Gear", "Bouclée": "Buckled", "Lunette chauffante": "Heated rear window"}.items():
        assert english[source] == expected, (source, "automotive terminology regression")
    print(f"PASS {len(required)} native built-in metadata and literal lookup keys in five languages")
