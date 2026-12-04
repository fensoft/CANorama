"""Import real Android exports and candump without losing CAN identity."""

import pytest

from app import can_dumps


HEADER = 'session,horodatage_ms,bus,type,donnees\n'


def test_android_frames_markers_sessions_and_mask():
    result = can_dumps.parse_dump(HEADER +
        's1,100,Confort,frame,0x1A0 · 2 · 00 10\n'
        's1,110,Confort,marker,"Appui, bouton"\n'
        's1,120,Confort,frame,0x1A0 · 2 · 01 30\n'
        's2,1000,Confort,frame,0x1A0 · 2 · 02 10\n'
        's2,1040,Confort,frame,0x1A0 · 2 · 00 10\n'
        's2,1040,Chargeur CD,frame,0x1A0 · 0 · \n')
    assert result['format'] == 'android_csv'
    assert result['channels'] == ['Confort', 'Chargeur CD']
    assert result['frames'][0] == dict(index=0, time_ms=100, bus='Confort',
        can_id=416, extended=False, dlc=2, data='0010', session='s1')
    assert result['markers'] == [dict(index=1, time_ms=110, bus='Confort',
        text='Appui, bouton', session='s1')]
    assert result['stats'][0] == dict(bus='Confort', can_id=416, extended=False,
        count=4, dlcs=[2], first_ms=100, last_ms=1040, period_ms=30,
        change_mask=[3, 32])
    assert result['warnings'] == []


def test_candump_compact_and_display_keep_extended_channel_and_null_time():
    result = can_dumps.parse_dump('(1.25) can0 123#01aB\n'
        '(1.27) can0 00000123#02AB\n'
        'can1 123 [2] 03 AB\ncan0 123 [0]\n')
    assert result['format'] == 'candump'
    assert result['channels'] == ['can0', 'can1']
    assert [(f['can_id'], f['extended'], f['time_ms'], f['data'])
        for f in result['frames']] == [(291, False, 1250, '01AB'),
        (291, True, 1270, '02AB'), (291, False, None, '03AB'),
        (291, False, None, '')]
    assert len(result['stats']) == 3


def test_default_bus_only_for_unambiguous_channel_less_frames():
    result = can_dumps.parse_dump('123 [1] FF', default_bus='Confort')
    assert result['frames'][0]['bus'] == 'Confort'
    with pytest.raises(can_dumps.DumpError, match='line 1'):
        can_dumps.parse_dump('123 [1] FF')


@pytest.mark.parametrize('bad', [
    '(1) can0 123##101', '(1) can0 123#R8',
    'can0 123 [1] remote request', 'can0 800#00',
    'can0 20000000#00', 'can0 123#0', 'can0 123 [2] 00',
    'can0 123 [9] 00 00 00 00 00 00 00 00 00',
    '(nan) can0 123#00', '(1e999) can0 123#00',
    'not a CAN record', 'can0 123#00 extra',
])
def test_rejects_entire_input_with_line_number(bad):
    with pytest.raises(can_dumps.DumpError, match='line 2'):
        can_dumps.parse_dump('can0 123#00\n' + bad)


@pytest.mark.parametrize('record', [
    's,1,b,frame,0x123 · 2 · 00',
    's,nan,b,frame,0x123 · 1 · 00',
    's,1,b,unknown,ignored', 's,1,b,frame,0x80000000 · 0 · ',
    's,1,b,frame,0x123 · 1 · GG', 's,1,,frame,0x123 · 0 · ',
    's,1,b,frame,0x123 · 1 · 0001', 's,1,b,marker,x,extra',
])
def test_android_rejects_invalid_record(record):
    with pytest.raises(can_dumps.DumpError, match='line 2'):
        can_dumps.parse_dump(HEADER + record)


def test_period_ignores_zero_negative_and_cross_session_deltas():
    result = can_dumps.parse_dump(HEADER +
        'a,100,x,frame,0x123 · 1 · 00\n'
        'b,1000,x,frame,0x123 · 1 · 01\n'
        'a,120,x,frame,0x123 · 1 · 02\n'
        'a,120,x,frame,0x123 · 1 · 04\n'
        'a,110,x,frame,0x123 · 1 · 08\n'
        'b,1040,x,frame,0x123 · 1 · 10\n')
    assert result['stats'][0]['period_ms'] == 30
    assert result['stats'][0]['change_mask'] == [31]


def test_no_records_and_unknown_format_are_explicit_errors():
    for text, hint in [('', 'auto'), ('\n', 'auto'), (HEADER, 'auto'),
                       ('can0 123#00', 'bogus')]:
        with pytest.raises(can_dumps.DumpError):
            can_dumps.parse_dump(text, hint)


def test_limits_count_markers_channels_and_signatures():
    with pytest.raises(can_dumps.DumpError):
        can_dumps.parse_dump('x' * (8 * 1024 * 1024 + 1))
    with pytest.raises(can_dumps.DumpError, match='line 100001'):
        can_dumps.parse_dump('can0 123#\n' * 100001)
    with pytest.raises(can_dumps.DumpError, match='line 34'):
        can_dumps.parse_dump(HEADER + ''.join(
            f's,1,b{i},marker,event\n' for i in range(33)))
    with pytest.raises(can_dumps.DumpError, match='line 4097'):
        can_dumps.parse_dump(''.join(f'can0 {i:08X}#\n' for i in range(4097)))


@pytest.mark.parametrize('bad', [
    'can0 123 [' + '9' * 5000 + '] 00',
    HEADER + 's,1,b,frame,0x123 · ' + '9' * 5000 + ' · 00',
    '(' + '9' * 1000001 + ') can0 123#00',
])
def test_adversarial_numeric_fields_remain_dump_errors(bad):
    with pytest.raises(can_dumps.DumpError, match='line [12]'):
        can_dumps.parse_dump(bad)


def test_csv_multiline_marker_keeps_text_and_reports_physical_error_line():
    text = HEADER + 's,1,b,marker,"first\nsecond"\n'
    parsed = can_dumps.parse_dump(text)
    assert parsed['markers'][0]['text'] == 'first\nsecond'
    with pytest.raises(can_dumps.DumpError, match='line 4'):
        can_dumps.parse_dump(text + 's,2,b,frame,invalid')
    with pytest.raises(can_dumps.DumpError, match='line 2'):
        can_dumps.parse_dump(HEADER + 's,1,b,marker,"unfinished')


def test_display_timestamp_and_variable_dlcs_have_observed_byte_mask():
    parsed = can_dumps.parse_dump('(1.001) can0 123 [1] 01\n'
        '(1.011) can0 123 [2] 03 FF\n'
        '(1.031) can0 123 [2] 01 FE\n')
    assert parsed['stats'] == [dict(bus='can0', can_id=291, extended=False,
        count=3, dlcs=[1, 2], first_ms=1001, last_ms=1031,
        period_ms=15, change_mask=[2, 1])]


def test_utf8_size_limit_counts_bytes_and_bom_is_accepted():
    with pytest.raises(can_dumps.DumpError, match='8 MiB'):
        can_dumps.parse_dump('é' * (4 * 1024 * 1024 + 1))
    assert can_dumps.parse_dump('\ufeffcan0 123#00')['frames'][0]['data'] == '00'
