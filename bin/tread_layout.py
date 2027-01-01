"""Inspect a foreground Just Run hierarchy in memory. Report structure, never values."""
import re
import sys
import xml.etree.ElementTree as ET

UNITS = {
    "speed": r"mph|miles per hour|kph|km/h|kilometers per hour",
    "incline": r"%|percent",
    "distance": r"mi|miles?|km|kilometers?",
}
NUMBER = r"[0-9]+(?:[.,][0-9]+)?"
QUALIFIER = re.compile(r"\b(?:avg|average|peak|max|maximum|best|target|goal|preset|recommended|lap|split|previous|estimate|estimated|range)\b")
LABEL = re.compile(r"\b(?:speed|incline|distance)\b")


def display_text(raw):
    text = " ".join(raw.lower().split())
    grade = re.fullmatch(rf"current incline [(]%[)] ({NUMBER})(?: ?%,?| ,)?", text)
    if grade:
        return f"current incline {grade[1]}%"
    if re.fullmatch(rf"current speed {NUMBER} (?:mph|km/h),", text):
        return text[:-1]
    return text


def inspect_layout(data):
    xml, end, _ = data.partition(b"</hierarchy>")
    if not end or b"<!" in xml:
        raise ValueError("No usable hierarchy")
    try:
        root = ET.fromstring(xml + end)
    except ET.ParseError:
        raise ValueError("Invalid hierarchy") from None
    nodes = list(root.iter("node"))
    if not nodes or any(n.get("package") != "com.peloton.activity" or
                        n.get("password") != "false" for n in nodes):
        raise ValueError("Unexpected screen")
    parents = {child: n for n in nodes for child in n}
    texts = {}
    for n in nodes:
        parts = [display_text(n.get(k, "")) for k in ("text", "content-desc")]
        texts[n] = " ".join(dict.fromkeys(filter(None, parts)))
        # A numeric TextView may also have an explicit spoken value. Require
        # agreement and keep only the description when both are present.
        if re.fullmatch(NUMBER, parts[0]):
            for field in ("speed", "incline"):
                spoken = re.fullmatch(rf"current {field}[: ]+({NUMBER}) *(?:{UNITS[field]})", parts[1])
                if spoken and spoken.group(1) == parts[0]:
                    texts[n] = parts[1]
    labels = {word for t in texts.values() for word in LABEL.findall(t)}
    if not {"speed", "incline"} <= labels:
        raise ValueError("Workout labels unavailable")

    # Inspect each label alone or alongside its direct siblings. Never infer
    # a value by screen position, or pair across different metric containers.
    found = {key: [] for key in UNITS}
    for node in nodes:
        label = LABEL.search(texts[node])
        if not label:
            continue
        key = label.group()
        parent = parents.get(node)
        siblings = list(parent) if parent is not None else [node]
        context = " ".join(texts[n] for n in siblings)
        if QUALIFIER.search(context) or QUALIFIER.search(texts.get(parent, "")):
            continue
        units = UNITS[key]
        pattern = (rf"(?:current )?{key}(?:[: ]+{NUMBER} *(?:{units})"
                   rf"| (?:\((?:{units})\)|{units})[: ]+{NUMBER})")
        for source, text in (("inline", texts[node]), ("grouped", context)):
            match = re.fullmatch(pattern, " ".join(text.split()))
            if match:
                found[key].append(source)
                break
    return {key: ("absent" if key not in labels else "unpaired" if not matches else matches[0] if len(matches) == 1
                  else "ambiguous") for key, matches in found.items()}


if __name__ == "__main__":
    try:
        result = inspect_layout(sys.stdin.buffer.read())
    except ValueError as exc:
        sys.exit(str(exc))
    for field, status in result.items():
        print(field, status)
