import math
from typing import Annotated, Literal

from pydantic import BaseModel, ConfigDict, Field, model_validator


DeviceId = Annotated[str, Field(pattern=r"^[A-Za-z0-9_-]{1,64}$")]
LocalId = Annotated[int, Field(gt=0, le=9223372036854775807)]
Timestamp = Annotated[int, Field(ge=0, le=253402300799999)]
NonNegative = Annotated[float, Field(ge=0, le=1_000_000_000, allow_inf_nan=False)]


class StrictModel(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True, allow_inf_nan=False)


class Record(StrictModel):
    device_id: DeviceId
    id: LocalId
    started: Timestamp
    ended: Timestamp
    # Existing Android version sends simulated data without a source field.
    source: Literal["simulation", "vehicle"] = "simulation"

    @model_validator(mode="after")
    def chronological(self):
        if self.ended < self.started:
            raise ValueError("ended must be greater than or equal to started")
        return self


class Trip(Record):
    distance_km: NonNegative
    fuel_litres: NonNegative
    complete: bool


class FrameStats(StrictModel):
    bus: Annotated[str, Field(min_length=1, max_length=48)]
    can_id: Annotated[int, Field(ge=0, le=0x1FFFFFFF)]
    extended: bool = False
    dlc: Annotated[int, Field(ge=0, le=8)]
    count: Annotated[int, Field(gt=0, le=9223372036854775807)]
    period_ms: NonNegative | None = None
    samples: Annotated[list[str], Field(max_length=16)] = Field(default_factory=list)

    @model_validator(mode="after")
    def valid_can(self):
        if not self.extended and self.can_id > 0x7FF:
            raise ValueError("standard CAN identifier exceeds 11 bits")
        for sample in self.samples:
            if len(sample) != self.dlc * 2 or any(c not in "0123456789abcdefABCDEF" for c in sample):
                raise ValueError("samples must contain exactly dlc hexadecimal bytes")
        return self


class CanEntry(StrictModel):
    time: Timestamp
    bus: Annotated[str, Field(min_length=1, max_length=48)]
    kind: Literal["frame", "marker"]
    body: Annotated[str, Field(max_length=2000)]


class Capture(Record):
    session_id: LocalId | None = None
    upload_id: LocalId | None = None
    chunk_index: Annotated[int, Field(ge=0, le=399)] | None = None
    chunk_count: Annotated[int, Field(ge=1, le=400)] | None = None
    raw_consent: bool = False
    frames: Annotated[list[FrameStats], Field(max_length=10000)]
    raw_entries: Annotated[list[CanEntry], Field(max_length=10000)] = Field(default_factory=list)

    @model_validator(mode="after")
    def consent(self):
        parts = (self.upload_id, self.chunk_index, self.chunk_count)
        if any(value is not None for value in parts):
            if any(value is None for value in parts) or self.session_id is None:
                raise ValueError('Upload metadata must be complete')
            if self.chunk_index >= self.chunk_count or self.upload_id > self.id or len(self.raw_entries) > 250:
                raise ValueError('Invalid upload chunk')
        if not self.raw_consent and (self.raw_entries or any(frame.samples for frame in self.frames)):
            raise ValueError("payload samples require explicit raw_consent")
        if not self.frames and not self.raw_entries:
            raise ValueError("capture must contain frames or raw entries")
        return self


class Annotation(StrictModel):
    text: Annotated[str, Field(min_length=1, max_length=2000)]
    confidence: Literal["observation", "candidate", "confirmed"] = "observation"


def trip_summary(trip: dict) -> dict:
    seconds = (trip["ended"] - trip["started"]) / 1000
    valid = trip["complete"] and trip["distance_km"] > 0 and seconds > 0
    speed = trip["distance_km"] * 3600 / seconds if valid else None
    consumption = trip["fuel_litres"] * 100 / trip["distance_km"] if valid else None
    return {**trip, "duration_seconds": seconds,
            "average_speed_kmh": speed if speed is not None and math.isfinite(speed) else None,
            "consumption_l_per_100km": consumption if consumption is not None and math.isfinite(consumption) else None}
