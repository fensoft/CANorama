"""Validate complete, format-safe native presentation catalogues without Android."""
import json
import re
from pathlib import Path

root = Path(__file__).resolve().parents[1]
catalogues = {
    code: json.loads((root / "assets" / "i18n" / (code + ".json")).read_text(encoding="utf-8"))
    for code in ("en", "fr", "de", "es", "it")
}
keys = set(catalogues["en"])
assert len(keys) >= 900, "The full native UI, not just language controls, must be translated"
placeholder = re.compile(r"%(?:\d+\$)?[-#+0,(]*\d*(?:\.\d+)?[a-zA-Z%]")
for language, catalogue in catalogues.items():
    assert set(catalogue) == keys, f"{language}: missing/extra translation keys"
    for source, value in catalogue.items():
        assert value.strip(), (language, source, "empty translation")
        assert sorted(placeholder.findall(source)) == sorted(placeholder.findall(value)), (language, source, "format placeholders")
        for edge in (r"^\s*", r"\s*$"):
            assert re.search(edge, source).group() == re.search(edge, value).group(), (language, source, "edge whitespace")
        assert source.count("\n") == value.count("\n"), (language, source, "line breaks")
assert catalogues["en"]["Annuler"] == "Cancel"
assert catalogues["de"]["Annuler"] == "Abbrechen"
assert catalogues["es"]["Annuler"] == "Cancelar"
assert catalogues["it"]["Annuler"] == "Annulla"
print(f"PASS {len(keys)} native presentation keys in five languages, placeholders and whitespace")
