"""Guard the shipped single-controller CDC profile, without physical CAN I/O."""
import hashlib
import json
from pathlib import Path
import re
import unittest


ASSETS = Path(__file__).resolve().parents[1] / "assets"
# Captured before the single-bus migration, after recursively removing bus fields.
NON_BUS_SHA256 = "b82fac7ffcfaded77ead1f66d8207aba31f6d6d33c826c44545307189f20872f"


def load_jsonc(path):
    # Match strings first so comment delimiters inside JSON strings stay intact.
    tokens = r'"(?:\\.|[^"\\])*"|//[^\r\n]*|/\*[\s\S]*?\*/'
    text = re.sub(tokens, lambda m: " " if m[0].startswith("/") else m[0],
                  path.read_text(encoding="utf-8"))

    def unique_object(pairs):
        result = {}
        for key, value in pairs:
            if key in result:
                raise ValueError(f"Duplicate JSON key: {key}")
            result[key] = value
        return result

    def reject_constant(value):
        raise ValueError(f"Non-JSON number: {value}")

    return json.loads(text, object_pairs_hook=unique_object,
                      parse_constant=reject_constant)


def without_bus(value):
    if isinstance(value, dict):
        return {key: without_bus(item) for key, item in value.items() if key != "bus"}
    if isinstance(value, list):
        return [without_bus(item) for item in value]
    return value


class CDCEmuSingleBusTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.profile = load_jsonc(ASSETS / "plugins/CDCEmu.jsonc")

    def test_all_input_and_transmit_routes_use_the_physical_controller(self):
        routes = list(self.profile["inputs"].items()) + [
            (frame["key"], frame) for frame in self.profile["transmit"]]
        self.assertEqual(len(routes), 8)
        for name, route in routes:
            with self.subTest(route=name):
                self.assertIs(type(route["bus"]), int)
                self.assertEqual(route["bus"], 0)

    def test_non_bus_profile_contract_is_unchanged(self):
        canonical = json.dumps(without_bus(self.profile), sort_keys=True,
                               separators=(",", ":"), ensure_ascii=False)
        self.assertEqual(hashlib.sha256(canonical.encode("utf-8")).hexdigest(),
                         NON_BUS_SHA256)

    def test_radio_input_still_matches_six_byte_0x131_command(self):
        radio = self.profile["inputs"]["radio"]
        self.assertEqual(radio["id"], 0x131)
        self.assertIs(radio["extended"], False)
        self.assertEqual(self.profile["conditions"]["radio_enabled"],
                         {"input": "radio", "byte": 0, "mask": 128, "eq": 128})
        # Input profiles have no DLC field: verify the existing DBC contract,
        # without adding a length filter or changing the decoder.
        dbc = (ASSETS / "dbc/comfort-embedded.dbc").read_text(encoding="utf-8")
        frame = re.search(r"^BO_ 305 AUDIO_SOURCE_COMMAND: (\d+) RAD\s*$", dbc, re.M)
        self.assertIsNotNone(frame)
        self.assertEqual(int(frame[1]), 6)

    def test_catalog_keeps_the_existing_install_identity(self):
        catalog = load_jsonc(ASSETS / "plugins/index.json")
        entries = [p for p in catalog["plugins"] if p["asset"] == "plugins/CDCEmu.jsonc"]
        self.assertEqual(entries, [{"id": "default", "type": "esp",
                                    "asset": "plugins/CDCEmu.jsonc"}])


if __name__ == "__main__":
    unittest.main()
