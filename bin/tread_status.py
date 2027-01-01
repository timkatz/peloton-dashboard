"""Summarize passive Tread source metadata. Never echo Android dumps."""
import re
import sys

SERVICE = re.compile(r"/(?:com\.onepeloton\.workoutservices)?\.metrics\.MetricsService\b")
CLIENTS = {"dev.local.workoutdash": "stride", "com.onepeloton.systempluginui": "plugin"}


def metadata(kind, lines):
    # Only recognize the reviewed Android 10 format. Missing, denied or
    # ambiguous reports must not look like a verified empty inventory.
    lines = [line.strip() for line in lines if line.strip()]
    if kind == "version":
        versions = [m[1] for line in lines if (m := re.fullmatch(
            r"package:com\.onepeloton\.workoutservices\.app\s+versionCode:(\d+)", line))]
        return "workout-services=" + (versions[0] if len(versions) == 1 else "unknown")
    if kind == "sensors":
        if len(lines) == 1 and lines[0].lower() == "no sensors on the device":
            return "android-sensors=none"
        if any(s.lower().startswith("sensor list:") for s in lines):
            return "android-sensors=list-reported"
        return "android-sensors=unknown"
    if kind == "gatt":
        if len(lines) == 2 and lines[0] == "Server Map":
            match = re.fullmatch(r"Entries:\s*(\d+)", lines[1])
            if match:
                return "local-gatt-servers=" + match[1]
        return "local-gatt-servers=unknown"
    raise ValueError("Unknown source")


def describe(lines):
    # Android may keep a ServiceRecord with no process or onBind call.
    # Each intent has its own binder. Do not attribute another app's binder
    # to Stride just because both clients reference the same component.
    found = inside = False
    process = "unknown"
    bindings = []
    binding = None
    for line in lines:
        if "* ServiceRecord{" in line:
            inside = "com.onepeloton.workoutservices.app/" in line and bool(SERVICE.search(line))
            binding = None
            found |= inside
        if not inside:
            continue
        text = line.strip()
        if text.startswith("app="):
            process = "absent" if text == "app=null" else "present"
        elif "IntentBindRecord{" in text:
            binding = {"clients": set()}
            bindings.append(binding)
        elif binding is not None:
            if text.startswith("binder="):
                binding["binder"] = text != "binder=null"
            elif text.startswith("requested="):
                for key, value in re.findall(r"(requested|received|hasBound)=(true|false)", text):
                    binding[key] = value == "true"
            elif "AppBindRecord{" in text:
                name = next((alias for pkg, alias in CLIENTS.items()
                             if re.search(r"\b" + re.escape(pkg) + r"(?=[:/ }]|$)", text)), "other")
                binding["clients"].add(name)

    def state(b):
        if b.get("received") and b.get("binder") is False:
            return "null-reply"
        if b.get("received") and b.get("binder") and process == "present":
            return "binder-present"
        if b.get("requested") is False and b.get("received") is False and b.get("binder") is False:
            return "waiting"
        if b.get("requested") and b.get("received") is False:
            return "binding"
        return "unknown"

    if not found:
        return "service=not-listed"
    parts = ["process=" + process]
    for who in ("stride", "plugin", "other"):
        states = {state(b) for b in bindings if who in b["clients"]}
        if states:
            parts.append(who + "=" + ",".join(sorted(states)))
    return " ".join(parts) if len(parts) > 1 else parts[0] + " clients=unconfirmed"


if __name__ == "__main__":
    print(metadata(sys.argv[1], sys.stdin) if len(sys.argv) > 1 else describe(sys.stdin))
