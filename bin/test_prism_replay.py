"""Offline compatibility check for the synthetic AfferFree examples/tread.bin layout.

Reference: doudar/AfferFree@c1a44475b7da1d7d71a008ea595074c30102c9e0,
TreadStatus.java and docs/CLIENT.md. No hardware access or Android integration.
The example's units and key labels apply to this simulation only.
"""
import unittest
import json
import subprocess

from test_simulate_tread import COMMAND, replay


def check_example_frame(frame):
    if (len(frame) != 256 or frame[:4] != bytes.fromhex("c0eeffc0")
            or frame[250:254] != bytes.fromhex("efbeadde")
            or sum(frame[:250]) != int.from_bytes(frame[254:], "big")):
        raise ValueError("Bad example frame")
    if frame[87] != 1 or frame[92] > 125 or frame[93] > 125:
        raise ValueError("Outside the example's unit or range")


def example_event(ms, frame):
    """Translate a checksummed example into one Stride simulator event."""
    check_example_frame(frame)
    # The two following bytes contain requested values. Never substitute them.
    mph, grade = frame[92] / 10, frame[93] / 10
    key = {0: "out", 1: "in"}.get(frame[134], "unknown")
    return f"{ms} sample {mph} {grade} - {key}\n"


def example(speed, grade, key):
    # Minimal synthetic input with deliberately different targets and no IDs.
    frame = bytearray(256)
    frame[:4] = bytes.fromhex("c0eeffc0")
    frame[87] = 1
    frame[92:96] = bytes([speed, grade, 70, 35])
    frame[134] = key
    frame[250:254] = bytes.fromhex("efbeadde")
    frame[254:] = sum(frame[:250]).to_bytes(2, "big")
    return frame


class PrismReplayTest(unittest.TestCase):
    def test_built_in_binary_replay(self):
        packet = example(65, 30, 1)
        result = subprocess.run([COMMAND, "--prism"], input=packet + example(0, 0, 0),
                                check=True, capture_output=True)
        _, first, second = [json.loads(line) for line in result.stdout.splitlines()]
        self.assertEqual(first["readings"], {"partial": True, "mph": 6.5, "grade": 3})
        self.assertEqual(first["syntheticKey"], "unknown")
        self.assertEqual(second["readings"]["mph"], 0)
        short = subprocess.run([COMMAND, "--prism"], input=packet[:-1], capture_output=True)
        self.assertEqual(short.returncode, 2)
        self.assertNotIn(b'"mph"', short.stdout)

    def test_current_fields_and_independent_example_key(self):
        events = "".join(example_event(i * 100, example(*sample)) for i, sample in
                         enumerate([(65, 30, 1), (0, 0, 0), (0, 0, 255)], 1))
        frames = replay("0 begin\n" + events + "6000 tick\n")
        self.assertEqual(frames[1]["readings"], {"partial": True, "mph": 6.5, "grade": 3})
        self.assertEqual(frames[2]["readings"], {"partial": True, "mph": 0, "grade": 0})
        self.assertEqual(frames[3]["readings"], frames[2]["readings"])
        self.assertEqual([f["syntheticKey"] for f in frames[1:]], ["in", "out", "unknown", "unknown"])
        self.assertEqual(frames[-1]["readings"], {})

    def test_reject_damage_unknown_units_and_invalid_values(self):
        original = example(65, 30, 1)
        corrupt = original.copy()
        corrupt[92] += 1
        other_unit = original.copy()
        other_unit[87] = 2
        other_unit[254:] = sum(other_unit[:250]).to_bytes(2, "big")
        for bad in (original[:-1], corrupt, original + b"x", other_unit,
                    example(255, 30, 1), example(65, 255, 1)):
            with self.assertRaises(ValueError):
                example_event(100, bad)
