"""Strict, in-memory import of classic CAN capture files."""

import csv
import io
import math
import re
from decimal import Decimal, DecimalException
from statistics import median


MAX_BYTES = 8 * 1024 * 1024
MAX_RECORDS = 100_000
MAX_SIGNATURES = 4096
MAX_CHANNELS = 32
_HEADER = ['session', 'horodatage_ms', 'bus', 'type', 'donnees']
_NUMBER = re.compile(r'[+-]?(?:[0-9]+(?:\.[0-9]*)?|\.[0-9]+)')
_COMPACT = re.compile(r'([0-9A-Fa-f]{1,8})#([0-9A-Fa-f]*)')
_DISPLAY = re.compile(r'([0-9A-Fa-f]{1,8})\s+\[([0-9]+)\](?:\s+(.*))?')
_ANDROID = re.compile(r'0[xX]([0-9A-Fa-f]{1,8})\s*·\s*([0-9]+)\s*·\s*(.*)')


class DumpError(ValueError):
    """The entire capture is invalid; no partial import is available."""


def parse_dump(text: str, format_hint='auto', default_bus=None) -> dict:
    """Parse all records or raise DumpError with a physical source line number.

    Indices count records (including markers), starting at zero. Statistics are
    grouped by channel and CAN identity; timing never crosses session boundaries.
    Byte masks compare each observed byte with its first observed value, so a
    short DLC does not invent changes in bytes that were not transmitted.
    """
    if not isinstance(text, str):
        raise DumpError('line 1: expected text')
    try:
        size = len(text.encode('utf-8'))
    except UnicodeEncodeError as exc:
        raise DumpError('line 1: invalid Unicode text') from exc
    if size > MAX_BYTES:
        raise DumpError('line 1: dump exceeds 8 MiB')
    if format_hint not in ('auto', 'android_csv', 'candump'):
        raise DumpError('line 1: unsupported dump format')
    text = text.removeprefix('\ufeff')
    first = next((line.strip() for line in text.splitlines() if line.strip()), '')
    if not first:
        raise DumpError('line 1: dump contains no records')
    if format_hint == 'auto':
        format_hint = 'android_csv' if first == ','.join(_HEADER) else 'candump'
    result = dict(format=format_hint, frames=[], markers=[], channels=[],
                  stats=[], warnings=[])
    channels = set()
    groups = {}
    records = (_android_records(text) if format_hint == 'android_csv'
               else _candump_records(text, default_bus))
    for line, record in records:
        index = len(result['frames']) + len(result['markers'])
        if index >= MAX_RECORDS:
            _fail(line, 'dump exceeds 100000 records')
        bus = record['bus']
        if not bus or not bus.strip() or any(ord(c) < 32 for c in bus):
            _fail(line, 'missing or invalid channel')
        if bus not in channels:
            if len(channels) >= MAX_CHANNELS:
                _fail(line, 'dump exceeds 32 channels')
            channels.add(bus)
            result['channels'].append(bus)
        record['index'] = index
        if 'can_id' not in record:
            result['markers'].append(record)
            continue
        result['frames'].append(record)
        key = (bus, record['can_id'], record['extended'])
        if key not in groups:
            if len(groups) >= MAX_SIGNATURES:
                _fail(line, 'dump exceeds 4096 signatures')
            groups[key] = []
        groups[key].append(record)
    if not result['frames'] and not result['markers']:
        raise DumpError('line 1: dump contains no records')
    result['stats'] = [_stats(frames) for frames in groups.values()]
    return result


def _fail(line, reason):
    raise DumpError(f'line {line}: {reason}')


def _time(value, line, seconds=False):
    if not _NUMBER.fullmatch(value):
        _fail(line, 'invalid timestamp')
    try:
        number = Decimal(value) * (1000 if seconds else 1)
        value = float(number)
    except (DecimalException, ValueError, OverflowError):
        _fail(line, 'timestamp must be finite')
    if not math.isfinite(value):
        _fail(line, 'timestamp must be finite')
    return value


def _identity(identifier, line, android=False):
    if not android and len(identifier) not in (1, 2, 3, 8):
        _fail(line, 'CAN identifier must have at most 3 or exactly 8 hex digits')
    value = int(identifier, 16)
    extended = len(identifier) == 8 or (android and value > 0x7FF)
    if value > (0x1FFFFFFF if extended else 0x7FF):
        _fail(line, 'CAN identifier outside classic CAN range')
    return value, extended


def _payload(payload, dlc, line, compact=False):
    if dlc > 8:
        _fail(line, 'CAN FD is unsupported; DLC must be 0..8')
    if compact:
        if len(payload) % 2 or not re.fullmatch(r'[0-9a-fA-F]*', payload):
            _fail(line, 'invalid hexadecimal payload')
        data = payload
    else:
        tokens = payload.split()
        if any(not re.fullmatch(r'[0-9a-fA-F]{2}', token) for token in tokens):
            _fail(line, 'invalid hexadecimal byte or unsupported RTR frame')
        data = ''.join(tokens)
    if len(data) != dlc * 2:
        _fail(line, 'DLC does not match payload length')
    return data.upper()


def _dlc(digits, line):
    digits = digits.lstrip('0') or '0'
    if len(digits) > 1 or digits > '8':
        _fail(line, 'CAN FD is unsupported; DLC must be 0..8')
    return int(digits)


def _android_records(text):
    reader = csv.reader(io.StringIO(text, newline=''), strict=True)
    header_seen = False
    while True:
        line = reader.line_num + 1
        try:
            row = next(reader)
        except StopIteration:
            return
        except csv.Error as exc:
            _fail(line, f'invalid CSV: {exc}')
        if not row:
            continue
        if not header_seen:
            if row != _HEADER:
                _fail(line, 'expected Android CSV header')
            header_seen = True
            continue
        if len(row) != 5:
            _fail(line, 'expected five Android CSV columns')
        session, time, bus, kind, body = row
        record = dict(time_ms=_time(time, line), bus=bus, session=session or None)
        if kind == 'marker':
            record['text'] = body
        elif kind == 'frame':
            match = _ANDROID.fullmatch(body.strip())
            if not match:
                _fail(line, 'invalid Android frame; CAN FD/RTR unsupported')
            identifier, dlc, payload = match.groups()
            can_id, extended = _identity(identifier, line, android=True)
            dlc = _dlc(dlc, line)
            record.update(can_id=can_id, extended=extended, dlc=dlc,
                          data=_payload(payload, dlc, line))
        else:
            _fail(line, 'unsupported Android record type')
        yield line, record


def _candump_records(text, default_bus):
    for line, raw in enumerate(text.splitlines(), 1):
        raw = raw.strip()
        if not raw:
            continue
        time = None
        if raw.startswith('('):
            match = re.match(r'\(([^)]+)\)\s+(.+)', raw)
            if not match:
                _fail(line, 'invalid candump timestamp')
            time = _time(match[1], line, seconds=True)
            raw = match[2]
        # A leading identifier followed by # or [DLC] is channel-less. Only an
        # explicitly supplied default makes that representation unambiguous.
        if re.match(r'[0-9A-Fa-f]+(?:#|\s+\[)', raw):
            bus = default_bus
            if not isinstance(bus, str) or not bus:
                _fail(line, 'channel missing; provide default_bus')
            frame = raw
        else:
            parts = raw.split(None, 1)
            if len(parts) != 2:
                _fail(line, 'invalid candump record')
            bus, frame = parts
        if '##' in frame:
            _fail(line, 'CAN FD is unsupported')
        if re.search(r'#R|remote\s+request', frame, re.IGNORECASE):
            _fail(line, 'RTR frames are unsupported')
        match = _COMPACT.fullmatch(frame)
        if match:
            identifier, payload = match.groups()
            dlc = len(payload) // 2
            data = _payload(payload, dlc, line, compact=True)
        else:
            match = _DISPLAY.fullmatch(frame)
            if not match:
                _fail(line, 'invalid classic candump record')
            identifier, dlc, payload = match.groups()
            dlc = _dlc(dlc, line)
            data = _payload(payload or '', dlc, line)
        can_id, extended = _identity(identifier, line)
        yield line, dict(time_ms=time, bus=bus, session=None,
                         can_id=can_id, extended=extended, dlc=dlc, data=data)


def _stats(frames):
    first = frames[0]
    times = [f['time_ms'] for f in frames if f['time_ms'] is not None]
    previous = {}
    deltas = []
    baseline = []
    mask = []
    for frame in frames:
        time, session = frame['time_ms'], frame['session']
        last = previous.get(session)
        if time is not None and last is not None and time > last:
            deltas.append(time - last)
        previous[session] = time
        for i, byte in enumerate(bytes.fromhex(frame['data'])):
            if i == len(baseline):
                baseline.append(byte)
                mask.append(0)
            mask[i] |= byte ^ baseline[i]
    return dict(bus=first['bus'], can_id=first['can_id'],
                extended=first['extended'], count=len(frames),
                dlcs=sorted({f['dlc'] for f in frames}),
                first_ms=times[0] if times else None,
                last_ms=times[-1] if times else None,
                period_ms=median(deltas) if deltas else None, change_mask=mask)
