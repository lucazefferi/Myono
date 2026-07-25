#!/usr/bin/env python3
"""Generates the .FIT files used by the import tests.

Why synthetic files rather than a real export? The repository is public, and a
genuine activity file carries a GPS track — where someone runs, and therefore
where they live. A device's file also contains manufacturer-specific messages
that are undocumented, so scrubbing it could never be *proven* complete. Files
built from nothing contain nothing to leak, and as a bonus they are byte-for-byte
reproducible, which keeps the tests deterministic.

The encoder below writes the subset of the FIT format the tests need: a file
header, one definition message per message type, the data messages, and the
trailing CRC. Real files are far richer; the parser is expected to cope with both,
and the "unknown message" fixture exists to prove it ignores what it does not
recognise.

Run from the repository root:

    python3 src/test/resources/fixtures/generate_fixtures.py

Reference: FIT Protocol, https://developer.garmin.com/fit/protocol/
"""

import math
import struct
from pathlib import Path

OUTPUT_DIR = Path(__file__).parent

# FIT counts seconds from 1989-12-31 00:00:00 UTC, not from the Unix epoch.
FIT_EPOCH_OFFSET = 631065600

# Base type identifiers from the FIT specification.
UINT8, UINT16, UINT32, SINT32, ENUM = 0x02, 0x84, 0x86, 0x85, 0x00

# Global message numbers.
MESG_FILE_ID, MESG_RECORD, MESG_SESSION = 0, 20, 18

# Value written when a field has no reading; the SDK maps it back to null.
INVALID_UINT8, INVALID_UINT16, INVALID_UINT32 = 0xFF, 0xFFFF, 0xFFFFFFFF


def crc16(data: bytes) -> int:
    """The CRC-16 variant defined by the FIT protocol (nibble table algorithm)."""
    table = [0x0000, 0xCC01, 0xD801, 0x1400, 0xF001, 0x3C00, 0x2800, 0xE401,
             0xA001, 0x6C00, 0x7800, 0xB401, 0x5000, 0x9C01, 0x8801, 0x4400]
    crc = 0
    for byte in data:
        for nibble in (byte & 0x0F, (byte >> 4) & 0x0F):
            tmp = table[crc & 0xF]
            crc = (crc >> 4) & 0x0FFF
            crc = crc ^ tmp ^ table[nibble]
    return crc


def definition_message(local_id: int, global_num: int, fields: list[tuple[int, int, int]]) -> bytes:
    """Declares the layout of the data messages that follow.

    FIT is self-describing: each definition says which fields appear, in which
    order and with which types, and later data messages carry only the values.

    :param fields: (field number, size in bytes, base type) tuples
    """
    header = struct.pack("<BBBHB", 0x40 | local_id, 0, 0, global_num, len(fields))
    body = b"".join(struct.pack("<BBB", num, size, base) for num, size, base in fields)
    return header + body


def data_message(local_id: int, payload: bytes) -> bytes:
    return struct.pack("<B", local_id) + payload


def build_file(messages: bytes) -> bytes:
    """Wraps message bytes in a FIT header and appends the file CRC."""
    header = struct.pack("<BBHI4s", 14, 0x10, 2184, len(messages), b".FIT")
    header += struct.pack("<H", crc16(header))
    body = header + messages
    return body + struct.pack("<H", crc16(body))


def fit_timestamp(unix_seconds: int) -> int:
    return unix_seconds - FIT_EPOCH_OFFSET


def build_activity(
    start_unix: int,
    sport: int,
    duration_s: int,
    distance_m: float,
    avg_hr: int,
    max_hr: int,
    with_power: bool,
    with_unknown_message: bool = False,
) -> bytes:
    """Builds a complete, valid activity file with one sample per second."""
    messages = b""

    # --- file_id: marks this as an activity file -----------------------------
    messages += definition_message(0, MESG_FILE_ID, [
        (0, 1, ENUM),      # type: 4 = activity
        (1, 2, UINT16),    # manufacturer
        (4, 4, UINT32),    # time_created
    ])
    messages += data_message(0, struct.pack("<BHI", 4, 255, fit_timestamp(start_unix)))

    # --- record: the per-second telemetry ------------------------------------
    record_fields = [
        (253, 4, UINT32),  # timestamp
        (3, 1, UINT8),     # heart_rate
        (5, 4, UINT32),    # distance, in centimetres
        (73, 4, UINT32),   # enhanced_speed, in mm/s
        (78, 4, UINT32),   # enhanced_altitude, (metres + 500) * 5
        (4, 1, UINT8),     # cadence
    ]
    if with_power:
        record_fields.append((7, 2, UINT16))  # power, in watts

    messages += definition_message(1, MESG_RECORD, record_fields)

    for second in range(duration_s):
        progress = second / max(duration_s - 1, 1)
        # A gentle warm-up then a steady effort, so charts and averages look plausible.
        heart_rate = int(avg_hr + (max_hr - avg_hr) * math.sin(progress * math.pi))
        speed_ms = distance_m / duration_s
        distance_cm = int(speed_ms * second * 100)
        altitude_raw = int((100 + 10 * math.sin(progress * 4 * math.pi) + 500) * 5)

        values = [fit_timestamp(start_unix + second), heart_rate, distance_cm,
                  int(speed_ms * 1000), altitude_raw, 172]
        fmt = "<IBIIIB"
        if with_power:
            values.append(250)
            fmt += "H"
        messages += data_message(1, struct.pack(fmt, *values))

    # --- an unrecognised message type ----------------------------------------
    # Real devices emit proprietary messages the SDK has no profile for. Including
    # one here proves the parser skips them instead of failing the import.
    if with_unknown_message:
        messages += definition_message(3, 0xFF00, [(0, 2, UINT16)])
        messages += data_message(3, struct.pack("<H", 1234))

    # --- session: the summary the importer reads ------------------------------
    messages += definition_message(2, MESG_SESSION, [
        (253, 4, UINT32),  # timestamp
        (2, 4, UINT32),    # start_time
        (5, 1, ENUM),      # sport
        (7, 4, UINT32),    # total_elapsed_time, in milliseconds
        (8, 4, UINT32),    # total_timer_time, in milliseconds
        (9, 4, UINT32),    # total_distance, in centimetres
        (11, 2, UINT16),   # total_calories
        (16, 1, UINT8),    # avg_heart_rate
        (17, 1, UINT8),    # max_heart_rate
        (18, 1, UINT8),    # avg_cadence
        (20, 2, UINT16),   # avg_power
        (21, 2, UINT16),   # max_power
        (22, 2, UINT16),   # total_ascent
    ])
    messages += data_message(2, struct.pack(
        "<IIBIIIHBBBHHH",
        fit_timestamp(start_unix + duration_s),
        fit_timestamp(start_unix),
        sport,
        duration_s * 1000,
        duration_s * 1000,
        int(distance_m * 100),
        int(distance_m * 0.06),
        avg_hr,
        max_hr,
        172,
        250 if with_power else INVALID_UINT16,
        310 if with_power else INVALID_UINT16,
        24,
    ))

    return build_file(messages)


def main() -> None:
    # A fixed start time keeps the fixtures byte-identical between runs.
    start = 1_735_729_200  # 2025-01-01 11:00:00 UTC

    # Running: 30 minutes, 6 km, with power and an unknown message type.
    (OUTPUT_DIR / "running.fit").write_bytes(build_activity(
        start_unix=start, sport=1, duration_s=1800, distance_m=6000.0,
        avg_hr=155, max_hr=178, with_power=True, with_unknown_message=True))

    # Cycling: 45 minutes, 20 km, no power meter — the common case of a device
    # that simply does not record a metric.
    (OUTPUT_DIR / "cycling-no-power.fit").write_bytes(build_activity(
        start_unix=start + 86_400, sport=2, duration_s=2700, distance_m=20000.0,
        avg_hr=138, max_hr=160, with_power=False))

    # Corrupt: a valid header followed by truncated data, which is what a file
    # interrupted mid-download looks like.
    healthy = build_activity(
        start_unix=start + 172_800, sport=1, duration_s=600, distance_m=2000.0,
        avg_hr=150, max_hr=165, with_power=False)
    (OUTPUT_DIR / "corrupt.fit").write_bytes(healthy[: len(healthy) // 2])

    for path in sorted(OUTPUT_DIR.glob("*.fit")):
        print(f"{path.name}: {path.stat().st_size} bytes")


if __name__ == "__main__":
    main()
