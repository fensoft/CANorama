import pytest

DBC = '''VERSION ""
NS_ :
BS_:
BU_: ECU
BO_ 416 Status: 8 ECU
 SG_ Speed : 0|16@1+ (0.1,0) [0|6553.5] "km/h" ECU
 SG_ Signed : 23|12@0- (1,-2) [-2050|2045] "" ECU
'''


def test_roundtrip_edit_and_motorola_decode():
    from app.dbc_service import import_dbc, build_dbc, decode_frame
    definition, text = import_dbc(DBC, 'Essai', 'Confort', 'reference')
    assert definition.messages[0].signals[1].byte_order == 'big_endian'
    definition.messages[0].signals[0].name = 'Vitesse'
    definition.messages[0].signals[0].scale = 0.2
    definition2, canonical, database = build_dbc(definition, text)
    assert 'Vitesse' in canonical
    message = database.messages[0]
    data = message.encode({'Vitesse': 100, 'Signed': -12})
    values, labels = decode_frame(message, data)
    assert values == {'Vitesse': 100, 'Signed': -12}
    assert definition2.messages[0].signals[0].original_name == 'Vitesse'


def test_rejects_allocation_bombs_before_parser():
    from app.dbc_service import import_dbc, DbcError
    for text in [DBC.replace('Status: 8', 'Status: 999999999'),
                 DBC.replace('0|16', '0|999999999'),
                 DBC + '\nSG_MUL_VAL_ 416 Speed Signed 0-4294967295;']:
        with pytest.raises(DbcError):
            import_dbc(text, 'x', 'bus', '')


def test_mux_inactive_values_absent_and_extended_distinct():
    from app.dbc_service import import_dbc, build_dbc, decode_frame
    dbc = '''VERSION ""
NS_ :
BS_:
BU_: ECU
BO_ 123 Mux: 2 ECU
 SG_ Mode M : 0|4@1+ (1,0) [0|15] "" ECU
 SG_ A m1 : 8|8@1+ (1,0) [0|255] "" ECU
 SG_ B m2 : 8|8@1+ (1,0) [0|255] "" ECU
BO_ 2147483771 Extended: 1 ECU
 SG_ Flag : 0|8@1+ (1,0) [0|255] "" ECU
VAL_ 123 A 7 "SEPT";
'''
    definition, text = import_dbc(dbc, 'mux', 'bus', '')
    _, _, db = build_dbc(definition, text)
    values, labels = decode_frame(db.messages[0], bytes([1, 7]))
    assert values == {'Mode': 1, 'A': 7}
    assert labels['A'] == 'SEPT'
    assert db.messages[1].is_extended_frame


def test_preserves_imported_attributes_and_notes_on_rename():
    from app.dbc_service import import_dbc, build_dbc
    dbc = DBC + '\nBA_DEF_ BO_ "GenMsgCycleTime" INT 0 65535;\nBA_ "GenMsgCycleTime" BO_ 416 100;\n'
    definition, text = import_dbc(dbc, 'x', 'bus', '')
    definition.messages[0].name = 'NewName'
    definition.messages[0].signals[0].confidence = 'corroborated'
    updated, canonical, db = build_dbc(definition, text)
    assert db.messages[0].cycle_time == 100
    assert updated.messages[0].signals[0].confidence == 'corroborated'
    assert 'GenMsgCycleTime' in canonical


def test_rejects_missing_nonselector_and_out_of_range_mux_ids():
    from app.dbc_service import import_dbc, build_dbc, DbcError
    definition, text = import_dbc(DBC, 'x', 'bus', '')
    signal = definition.messages[0].signals[1]
    for selector, ids in [('Missing', [1]), ('Speed', [1])]:
        signal.multiplexer_signal, signal.multiplexer_ids = selector, ids
        with pytest.raises(DbcError):
            build_dbc(definition, text)
    mode = definition.messages[0].signals[0]
    mode.is_multiplexer = True
    signal.multiplexer_signal, signal.multiplexer_ids = 'Speed', [65536]
    with pytest.raises(DbcError):
        build_dbc(definition, text)


@pytest.mark.parametrize('marker,frame', [('m0M', '123'), ('M', '123'), ('M', '0123')])
def test_nested_mux_rejected_before_constructing_codecs(monkeypatch, marker, frame):
    import app.dbc_service as service
    def forbidden(*args, **kwargs):
        pytest.fail('Nested multiplexing must be rejected before constructing codecs')
    monkeypatch.setattr(service.cantools.database, 'load_string', forbidden)
    text = f'''VERSION ""
NS_ :
BS_:
BU_: ECU
BO_ 123 Nested: 8 ECU
 SG_ Root M : 0|10@1+ (1,0) [0|1023] "" ECU
 SG_ Mid {marker} : 10|10@1+ (1,0) [0|1023] "" ECU
 SG_ Leaf m0 : 20|8@1+ (1,0) [0|255] "" ECU
SG_MUL_VAL_ {frame} Mid Root 0-1023;
SG_MUL_VAL_ {frame} Leaf Mid 0-1023;
'''
    with pytest.raises(service.DbcError, match='Nested'):
        service.import_dbc(text, 'x', 'bus')


def test_large_integer_stays_exact_and_nonfinite_float_is_null():
    from app.dbc_service import import_dbc, build_dbc, decode_frame
    text = '''VERSION ""
NS_ :
BS_:
BU_: ECU
BO_ 1 Counter: 8 ECU
 SG_ Value : 0|64@1+ (1,0) [0|18446744073709551615] "" ECU
BO_ 2 Float: 4 ECU
 SG_ Value : 0|32@1+ (1,0) [0|100] "" ECU
SIG_VALTYPE_ 2 Value : 1;
'''
    definition, baseline = import_dbc(text, 'x', 'bus')
    _, _, database = build_dbc(definition, baseline)
    assert decode_frame(database.messages[0], b'\xff' * 8)[0]['Value'] == '18446744073709551615'
    assert decode_frame(database.messages[1], bytes.fromhex('0000807F'))[0]['Value'] is None
