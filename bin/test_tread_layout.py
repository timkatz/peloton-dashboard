"""Synthetic fixtures only. No Android device or workout data required."""
import unittest
from xml.etree import ElementTree as ET
from tread_layout import inspect_layout


def screen(*cards):
    root = ET.Element("hierarchy")
    attrs = {"package": "com.peloton.activity", "password": "false"}
    for fields in cards:
        card = ET.SubElement(root, "node", attrs)
        for text in fields:
            ET.SubElement(card, "node", attrs, text=text)
    return ET.tostring(root)


class LayoutTest(unittest.TestCase):
    def test_compose_descriptions_with_terminal_comma(self):
        root = ET.fromstring(screen(["4.0"], ["3,5"]))
        root[0][0].set("content-desc", "current speed 4.0 mph,")
        root[1][0].set("content-desc", "current incline (%) 3,5 %,")
        self.assertEqual(inspect_layout(ET.tostring(root)), {
            "speed": "inline", "incline": "inline", "distance": "absent"})
        root[0][0].set("content-desc", "current speed 4.0 mph, average 3.5 mph,")
        root[1][0].set("content-desc", "current incline (%) 3,0 %,")
        self.assertEqual(inspect_layout(ET.tostring(root)), {
            "speed": "unpaired", "incline": "unpaired", "distance": "absent"})

    def test_units_in_labels_without_distance(self):
        result = inspect_layout(screen(["Speed (mph)", "5.1"], ["Incline", "%", "1.0"]))
        self.assertEqual(result, {"speed": "grouped", "incline": "grouped", "distance": "absent"})
        result = inspect_layout(screen(["Speed (mi)", "5.1"], ["Incline (mph) 1"]))
        self.assertEqual(result["speed"], "unpaired")
        self.assertEqual(result["incline"], "unpaired")

    def test_only_reports_structure(self):
        data = screen(["Private name"], ["Speed", "3.0", "mph"],
                      ["Incline 1.5%"], ["Distance", "0.31 mi"])
        self.assertEqual(inspect_layout(data), {
            "speed": "grouped", "incline": "inline", "distance": "grouped"})

    def test_no_cross_card_or_implicit_units(self):
        result = inspect_layout(screen(["speed"], ["4 mph"], ["incline", "3"],
                                       ["distance", "1:20 mi"]))
        self.assertEqual(set(result.values()), {"unpaired"})

    def test_no_target_or_summary(self):
        result = inspect_layout(screen(["Target speed 4 mph"], ["Avg", "Incline 5%"],
                                       ["Lap distance 1.00 mi"]))
        self.assertEqual(set(result.values()), {"unpaired"})

    def test_spoken_speed_and_estimate(self):
        root = ET.fromstring(screen(["4.2"], ["incline 2 percent"], ["Distance estimate 0.31 mi"]))
        speed = root[0][0]
        for unit in ("kilometers per hour", "miles per hour"):
            speed.set("content-desc", "Current Speed: 4.2 " + unit)
            result = inspect_layout(ET.tostring(root))
            self.assertEqual(result["speed"], "inline")
            self.assertEqual(result["distance"], "unpaired")
        speed.set("text", "3.0")
        self.assertEqual(inspect_layout(ET.tostring(root))["speed"], "unpaired")

    def test_duplicate_and_locale(self):
        result = inspect_layout(screen(["speed 3 mph"], ["speed 4 mph"],
                                       ["incline", "0 %"], ["Distance: 0,4 km"]))
        self.assertEqual(result, {
            "speed": "ambiguous", "incline": "grouped", "distance": "inline"})

    def test_reject_other_screens(self):
        xml = screen(["speed 3 mph"], ["incline 0%"], ["distance 1 mi"])
        for data in (b"", b"<broken></hierarchy>", screen(["speed"]),
                     xml.replace(b"false", b"true", 1),
                     xml.replace(b"com.peloton.activity", b"other", 1)):
            with self.assertRaises(ValueError):
                inspect_layout(data)


if __name__ == "__main__":
    unittest.main()
