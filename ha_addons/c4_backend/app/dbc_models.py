import math
from typing import Annotated, Literal

from pydantic import BaseModel, ConfigDict, Field, model_validator

Name = Annotated[str, Field(pattern=r'^[A-Za-z_][A-Za-z_0-9]{0,127}$')]
Text = Annotated[str, Field(max_length=4000)]
Confidence = Literal['unknown', 'candidate', 'corroborated', 'confirmed']


class Strict(BaseModel):
    model_config = ConfigDict(extra='forbid', strict=True, allow_inf_nan=False)


class Signal(Strict):
    name: Name
    original_name: Name | None = None
    start: int = Field(ge=0, le=63)
    length: int = Field(ge=1, le=64)
    byte_order: Literal['little_endian', 'big_endian'] = 'little_endian'
    is_signed: bool = False
    scale: float = 1.0
    offset: float = 0.0
    minimum: float | None = None
    maximum: float | None = None
    unit: Annotated[str, Field(max_length=128)] = ''
    comment: Text = ''
    choices: dict[str, Annotated[str, Field(max_length=256)]] = Field(default_factory=dict, max_length=1024)
    is_float: bool = False
    is_multiplexer: bool = False
    multiplexer_signal: Name | None = None
    multiplexer_ids: list[Annotated[int, Field(ge=0, le=4294967295)]] | None = Field(default=None, max_length=1024)
    confidence: Confidence = 'unknown'
    source: Text = ''

    @model_validator(mode='after')
    def valid(self):
        if self.scale == 0:
            raise ValueError('Signal scale must not be zero')
        if self.minimum is not None and self.maximum is not None and self.minimum > self.maximum:
            raise ValueError('Signal minimum exceeds maximum')
        if self.is_float and (self.length not in (32, 64) or self.is_multiplexer):
            raise ValueError('Float signals require 32 or 64 bits and cannot select multiplexing')
        if self.is_multiplexer and self.multiplexer_signal:
            raise ValueError('Nested multiplexing is not supported by this editor')
        for key in self.choices:
            if len(key) > 21 or not key.lstrip('-').isdigit():
                raise ValueError('Choice keys must be decimal integers')
            raw = int(key)
            low = -(1 << (self.length - 1)) if self.is_signed else 0
            high = (1 << (self.length - int(self.is_signed))) - 1
            if not low <= raw <= high:
                raise ValueError('Choice does not fit signal width')
        if bool(self.multiplexer_signal) != bool(self.multiplexer_ids):
            raise ValueError('Multiplexed signals require a selector and IDs')
        return self


class Message(Strict):
    name: Name
    original_name: Name | None = None
    frame_id: int = Field(ge=0, le=0x1fffffff)
    extended: bool = False
    length: int = Field(ge=0, le=8)
    cycle_time: int | None = Field(default=None, ge=0, le=2147483647)
    comment: Text = ''
    signals: list[Signal] = Field(default_factory=list, max_length=512)

    @model_validator(mode='after')
    def valid(self):
        if not self.extended and self.frame_id > 0x7ff:
            raise ValueError('Standard CAN IDs must be <= 0x7FF')
        if len({s.name for s in self.signals}) != len(self.signals):
            raise ValueError('Duplicate signal name')
        selectors = {s.name: s for s in self.signals if s.is_multiplexer}
        if len(selectors) > 1:
            raise ValueError('A message may contain one multiplex selector')
        for signal in self.signals:
            if signal.multiplexer_signal:
                selector = selectors.get(signal.multiplexer_signal)
                if selector is None or selector.is_signed or selector.is_float:
                    raise ValueError('Multiplex selector must exist and be an unsigned integer selector')
                if any(value >= (1 << selector.length) for value in signal.multiplexer_ids):
                    raise ValueError('Multiplex ID exceeds selector width')
        if sum(len(s.multiplexer_ids or []) for s in self.signals) > 4096:
            raise ValueError('Multiplex selectors exceed 4096 entries')
        return self


class Definition(Strict):
    title: Annotated[str, Field(min_length=1, max_length=128)]
    bus: Annotated[str, Field(min_length=1, max_length=64)]
    source: Text = ''
    confidence: Confidence = 'unknown'
    messages: list[Message] = Field(default_factory=list, max_length=1000)

    @model_validator(mode='after')
    def valid(self):
        if len({m.name for m in self.messages}) != len(self.messages):
            raise ValueError('Duplicate message name')
        if len({(m.frame_id, m.extended) for m in self.messages}) != len(self.messages):
            raise ValueError('Duplicate CAN identifier and frame format')
        if sum(len(m.signals) for m in self.messages) > 64000:
            raise ValueError('DBC exceeds 64000 signals')
        return self
