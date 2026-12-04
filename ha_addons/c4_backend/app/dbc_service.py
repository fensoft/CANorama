"""Bounded classic CAN DBC editing. Unknown imported attributes survive edits."""
import copy
import math
import re

import cantools
from cantools.database.can import Database, Message as CanMessage, Signal as CanSignal
from cantools.database.conversion import BaseConversion

from .dbc_models import Definition, Message, Signal


class DbcError(ValueError):
    pass


def load_dbc(text):
    if len(text.encode('utf-8')) > 1024 * 1024:
        raise DbcError('DBC exceeds 1 MiB')
    # Validate geometry BEFORE cantools constructs bit codecs or expands mux ranges.
    messages = re.findall(r'\bBO_\s+\d+\s+[^\s:;]+\s*:\s*(\d+)', text)
    if len(messages) > 1000 or any(len(n) > 2 or int(n) > 8 for n in messages):
        raise DbcError('DBC limited to 1000 classic CAN messages of 0–8 bytes')
    signals = re.findall(r'\bSG_\s+\w+[^:;]*?:\s*(\d+)\s*\|\s*(\d+)', text)
    if len(signals) > 64000 or any(len(a) > 2 or len(b) > 2 or int(a) > 63 or not 1 <= int(b) <= 64 for a, b in signals):
        raise DbcError('Invalid or excessive signal geometry')
    selectors = 0
    # Nested mux codecs multiply branch counts exponentially in cantools. Reject
    # before construction, including SG_MUL_VAL_ links of plain M selectors.
    mux_names = set()
    for block in re.split(r'\bBO_\s+', text)[1:]:
        identity = re.match(r'(\d+)', block)
        if identity:
            for name, marker in re.findall(r'\bSG_\s+(\w+)\s+(M|m\d+M)\s*:', block):
                if marker != 'M':
                    raise DbcError('Nested multiplexing is not supported by this editor')
                mux_names.add((str(int(identity[1])), name))
    for identity, child in re.findall(r'\bSG_MUL_VAL_\s+(\d+)\s+(\w+)\s+\w+\s+[^;]+;', text):
        if (str(int(identity)), child) in mux_names:
            raise DbcError('Nested multiplexing is not supported by this editor')
    for ranges in re.findall(r'\bSG_MUL_VAL_\s+\d+\s+\w+\s+\w+\s+([^;]+);', text):
        for a, b in re.findall(r'(\d+)\s*-\s*(\d+)', ranges):
            if len(a) > 10 or len(b) > 10 or int(b) < int(a):
                raise DbcError('Invalid multiplex range')
            selectors += int(b) - int(a) + 1
            if selectors > 4096:
                raise DbcError('Multiplex ranges exceed 4096 selectors')
    try:
        db = cantools.database.load_string(text, database_format='dbc', strict=True, sort_signals=None)
        if any(m.is_fd or m.length > 8 for m in db.messages):
            raise DbcError('CAN FD is not supported')
        return db
    except Exception as error:
        if isinstance(error, DbcError):
            raise
        raise DbcError('Invalid DBC: ' + str(error)[:300]) from error


def definition_from(db, title, bus, source='', notes=None):
    messages = []
    notes = notes or {}
    for m in db.messages:
        signals = []
        for s in m.signals:
            note = notes.get((m.name, s.name), {})
            signals.append(Signal(name=s.name, original_name=s.name, start=s.start, length=s.length,
                byte_order=s.byte_order, is_signed=s.is_signed, scale=float(s.scale), offset=float(s.offset),
                minimum=float(s.minimum) if s.minimum is not None else None,
                maximum=float(s.maximum) if s.maximum is not None else None,
                unit=s.unit or '', comment=s.comment or '',
                choices={str(k): str(v) for k, v in (s.choices or {}).items()}, is_float=s.is_float,
                is_multiplexer=s.is_multiplexer, multiplexer_signal=s.multiplexer_signal,
                multiplexer_ids=s.multiplexer_ids, **note))
        messages.append(Message(name=m.name, original_name=m.name, frame_id=m.frame_id,
            extended=m.is_extended_frame, length=m.length, cycle_time=m.cycle_time,
            comment=m.comment or '', signals=signals))
    return Definition(title=title, bus=bus, source=source, messages=messages)


def import_dbc(text, title, bus, source=''):
    try:
        db = load_dbc(text) if text.strip() else Database()
        definition = definition_from(db, title, bus, source)
        return definition, db.as_dbc_string(sort_signals=None)
    except ValueError as error:
        raise DbcError(str(error)[:400]) from error


def build_dbc(definition, baseline=''):
    try:
        # Revalidate even models modified directly in Python.
        definition = Definition.model_validate(definition.model_dump())
        db = load_dbc(baseline) if baseline.strip() else Database()
        originals = {m.name: m for m in db.messages}
        used_messages = set()
        notes, messages = {}, []
        for item in definition.messages:
            if item.original_name and item.original_name in used_messages:
                raise DbcError('Original message used more than once')
            used_messages.add(item.original_name)
            old = originals.get(item.original_name)
            signals = []
            old_signals = {s.name: s for s in old.signals} if old else {}
            used_signals = set()
            for value in item.signals:
                if value.original_name and value.original_name in used_signals:
                    raise DbcError('Original signal used more than once')
                used_signals.add(value.original_name)
                signal = copy.deepcopy(old_signals[value.original_name]) if value.original_name in old_signals else CanSignal(value.name, value.start, value.length)
                for attr in ('name', 'start', 'length', 'byte_order', 'is_signed', 'minimum', 'maximum', 'is_multiplexer', 'multiplexer_signal', 'multiplexer_ids'):
                    setattr(signal, attr, getattr(value, attr))
                signal.unit, signal.comment = value.unit or None, value.comment or None
                signal.conversion = BaseConversion.factory(scale=value.scale, offset=value.offset,
                    choices={int(k): v for k, v in value.choices.items()} or None, is_float=value.is_float)
                signals.append(signal)
                notes[(item.name, value.name)] = {'confidence': value.confidence, 'source': value.source}
            message = copy.deepcopy(old) if old else CanMessage(item.frame_id, item.name, item.length, [], is_extended_frame=item.extended)
            message.name, message.frame_id = item.name, item.frame_id
            message.is_extended_frame, message.length = item.extended, item.length
            message.comment, message.cycle_time = item.comment or None, item.cycle_time
            message.signals[:] = signals
            message.refresh(strict=True)
            messages.append(message)
        db.messages[:] = messages
        db.refresh()
        canonical = db.as_dbc_string(sort_signals=None)
        # The returned baseline names must match the canonical document.
        result = definition_from(db, definition.title, definition.bus, definition.source, notes)
        result.confidence = definition.confidence
        return result, canonical, db
    except Exception as error:
        if isinstance(error, DbcError):
            raise
        raise DbcError('Invalid message or signal: ' + str(error)[:300]) from error


def decode_frame(message, data):
    values = message.decode(data, decode_choices=False, allow_truncated=False, allow_excess=False)
    choices = message.decode(data, decode_choices=True, allow_truncated=False, allow_excess=False)
    labels = {key: str(value) for key, value in choices.items() if not isinstance(value, (int, float))}
    for key, value in values.items():
        if isinstance(value, float) and not math.isfinite(value):
            values[key] = None
        elif isinstance(value, int) and abs(value) > 9007199254740991:
            values[key] = str(value)
    return values, labels
