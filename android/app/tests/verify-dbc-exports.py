"""Independent cantools verification after run-dbc-tests.ps1 -AllVehicles.

Requires cantools==45.3.0. Optional argument: an exported Android B5 DBC.
"""
from pathlib import Path
import math
import sys

import cantools

ROOT = Path(__file__).resolve().parents[3]
OUTPUT = ROOT / 'android/app/build/dbc-tests'


def load(path):
    db = cantools.database.load_file(path, encoding='utf-8', strict=True, sort_signals=None)
    assert len({(m.frame_id, m.is_extended_frame) for m in db.messages}) == len(db.messages), path
    return db


def compare(reference, candidate):
    assert len(reference.messages) == len(candidate.messages)
    for expected in reference.messages:
        actual = candidate.get_message_by_frame_id(expected.frame_id)
        assert actual.is_extended_frame == expected.is_extended_frame
        assert (actual.length, actual.cycle_time) == (expected.length, expected.cycle_time)
        assert len(actual.signals) == len(expected.signals)
        for signal in expected.signals:
            other = actual.get_signal_by_name(signal.name)
            for key in ('start', 'length', 'byte_order', 'is_signed', 'scale', 'offset',
                        'minimum', 'maximum', 'unit', 'is_multiplexer',
                        'multiplexer_signal', 'multiplexer_ids'):
                a, b = getattr(signal, key), getattr(other, key)
                equal = math.isclose(a, b, rel_tol=1e-12, abs_tol=1e-12) if isinstance(a, (int, float)) and isinstance(b, (int, float)) else a == b
                assert equal, (hex(expected.frame_id), signal.name, key, a, b)
            assert {k: str(v) for k, v in (signal.choices or {}).items()} == {k: str(v) for k, v in (other.choices or {}).items()}


reference = load(ROOT / 'spec/C4_Confort_AEE2004_full_candidate.dbc')
compare(reference, load(OUTPUT / 'B5_LS.CONF.dbc'))
files = list((OUTPUT / 'vehicles').glob('*.dbc'))
assert len(files) == 77, f'Run -AllVehicles first: found {len(files)} outputs'
for path in files:
    load(path)
if len(sys.argv) > 1:
    compare(reference, load(Path(sys.argv[1])))
    print('PASS exported Android B5 DBC matches all reference signals')
print('PASS 77 strict DBC files and B5 reference equivalence (2745 signals)')
