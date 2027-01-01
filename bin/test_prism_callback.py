"""Cross-check two representations of the same offline Prism sample.

Parcel prefix from doudar/grupetto@c055321428d7095622c9e9e678214ab940b282ba
(TreadData.java and TreadDataTest.kt). No Android calls, captured data or
production reader. Agreement does not establish calibration or physical state.
"""
import struct
import unittest

from test_prism_replay import check_example_frame, example

DESCRIPTOR = "com.onepeloton.affernetservice.ITreadCallback"


def check_prefix(data):
    """Validate through packetData only. Return just the packet time."""
    offset = 0

    def take(size):
        nonlocal offset
        end = offset + ((size + 3) & ~3)
        if size < 0 or end > len(data):
            raise ValueError("Incomplete parcel prefix")
        start, offset = offset, end
        return memoryview(data)[start:start + size]

    def number(size=4):
        return int.from_bytes(take(size), "little", signed=True)

    def skip(layout):
        # Android Parcel uses aligned UTF-16 strings and length-prefixed arrays.
        # Skip device metadata without decoding or returning any of it.
        for kind in layout:
            if kind in ("S", "A"):
                count = number()
                if count == -1:
                    continue
                if count < 0:
                    raise ValueError("Invalid length")
                take((count + 1) * 2 if kind == "S" else count * 4)
            else:
                take({"I": 4, "L": 8}[kind])

    take(8)  # Android 10 parcel header
    token = (DESCRIPTOR + "\0").encode("utf-16-le")
    if number() != len(DESCRIPTOR) or take(len(token)) != token or number() != 1:
        raise ValueError("Unexpected callback or absent body")
    packet_time = number(8)
    skip("SSSSIASISLIIIII")
    current_and_targets = tuple(number() for _ in range(4))
    skip("IILLSSSIAL")
    raw_key = number()
    skip("IIIIIIIII")
    if number() != 256:
        raise ValueError("No supported nested packet")
    frame = take(256)
    check_example_frame(frame)
    if current_and_targets != tuple(frame[92:96]) or raw_key != frame[134]:
        raise ValueError("Parcel and nested packet disagree")
    return packet_time


def check_sequence(parcels):
    previous = None
    count = 0
    for parcel in parcels:
        timestamp = check_prefix(parcel)
        if timestamp < 0 or (previous is not None and timestamp <= previous):
            raise ValueError("Packet time did not advance")
        previous = timestamp
        count += 1
    if count < 2:
        raise ValueError("No comparison available")
    return count


def synthetic(timestamp, fields=(65, 30, 70, 35, 1)):
    token = (DESCRIPTOR + "\0").encode("utf-16-le")
    header = struct.pack("<iii", 0, 0, len(DESCRIPTOR)) + token + bytes(-len(token) % 4)
    speed, grade, target_speed, target_grade, key = fields
    return (header + struct.pack("<iq", 1, timestamp)
            + struct.pack("<9iq5i", *([-1] * 4), 0, 0, -1, 0, -1, 0, *([0] * 5))
            + struct.pack("<4i", speed, grade, target_speed, target_grade)
            + struct.pack("<iiqq5iq", 0, 0, 0, 0, -1, -1, -1, 0, 0, 0)
            + struct.pack("<i9ii", key, *([0] * 9), 256) + example(65, 30, 1))


class PrismCallbackTest(unittest.TestCase):
    def test_identical_readings_require_advancing_packet_times(self):
        first, second = synthetic(100), synthetic(200)
        self.assertEqual(check_sequence([first, second]), 2)
        for sequence in ([], [first], [first, first], [second, first]):
            with self.assertRaises(ValueError):
                check_sequence(sequence)

    def test_disagreement_in_any_of_five_fields_is_rejected(self):
        for index in range(5):
            fields = [65, 30, 70, 35, 1]
            fields[index] -= 1
            with self.assertRaisesRegex(ValueError, "disagree"):
                check_prefix(synthetic(100, fields))

    def test_truncation_bad_header_and_bad_checksum(self):
        sample = synthetic(100)
        for end in range(len(sample)):
            with self.assertRaises(ValueError):
                check_prefix(sample[:end])
        for index in (12, -1):
            corrupt = bytearray(sample)
            corrupt[index] ^= 1
            with self.assertRaises(ValueError):
                check_prefix(corrupt)
