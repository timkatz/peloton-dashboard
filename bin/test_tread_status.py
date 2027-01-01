"""Synthetic Android service records. No device needed."""
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest
from tread_status import describe, metadata

SERVICE = "* ServiceRecord{abc u0 com.onepeloton.workoutservices.app/.metrics.MetricsService}"
WAITING = ["* IntentBindRecord{a}", "binder=null", "requested=false received=false hasBound=false",
           "* Client AppBindRecord{b ProcessRecord{c dev.local.workoutdash/u0}}"]
READY = ["* IntentBindRecord{d}", "binder=android.os.BinderProxy",
         "requested=true received=true hasBound=true",
         "* Client AppBindRecord{e ProcessRecord{f com.onepeloton.systempluginui/u0}}"]


class ServiceTest(unittest.TestCase):
    def test_watch_follows_only_stride_and_never_activates_a_publisher(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            tools = root / "bin"
            tools.mkdir()
            for name in ("tread-probe", "tread_status.py", "just_run_status.py"):
                shutil.copy(Path(__file__).with_name(name), tools / name)
            (root / ".env").write_text("TREAD_ADB=demo\n")
            adb = root / "platform-tools" / "adb"
            adb.parent.mkdir()
            adb.write_text("""#!/bin/sh
set -eu
test "$1 $2 $3" = "-s demo shell"
shift 3
case "$*" in
  "getprop ro.product.model") echo PLTN-TTR01 ;;
  "pm list packages --show-versioncode com.onepeloton.workoutservices.app")
    echo "package:com.onepeloton.workoutservices.app versionCode:$BUILD" ;;
  "dumpsys activity services com.onepeloton.workoutservices.app")
    cat report
    if [ -e next-report ]; then mv next-report report; fi ;;
  "dumpsys activity service dev.local.workoutdash/.JustRunService stride-counts "*)
    echo checked >> checks
    if [ -e samples ]; then
      n=$(head -n 1 samples)
      tail -n +2 samples > remaining
      mv remaining samples
      echo "StrideReader windows=true viewIds=true announcements=true reader=on workoutWindow=true scans=1 readable=1 bothLabels=1 displayPairs=1 directMaps=$n directPairs=$n speedDiffers=0 inclineDiffers=0 keyFields=0"
    else
      echo "StrideReader windows=true viewIds=true announcements=true reader=off"
    fi ;;
  *) echo unexpected >> refused; exit 1 ;;
esac
""")
            adb.chmod(0o700)

            def run(seconds="1", build="1041598", timeout=8):
                result = subprocess.run([tools / "tread-probe", "--watch", seconds],
                                        env={"PATH": os.environ["PATH"], "ANDROID_HOME": tmp, "BUILD": build},
                                        cwd=root, capture_output=True, text=True, timeout=timeout)
                self.assertFalse((root / "refused").exists())
                self.assertNotIn("private", result.stdout + result.stderr)
                return result

            report = root / "report"
            lines = [SERVICE, "app=ProcessRecord{private}"]
            report.write_text("\n".join(lines + WAITING + READY))
            result = run()
            self.assertEqual(result.returncode, 0, result.stderr)
            self.assertIn("Delivery unverified", result.stdout)
            self.assertFalse((root / "checks").exists())
            report.write_text("\n".join(lines + READY[:-1] + WAITING[-1:]))
            for bad in ("0", "1201", "-1", "1+1"):
                self.assertEqual(run(bad).returncode, 2)
            self.assertNotEqual(run(build="999").returncode, 0)
            self.assertFalse((root / "checks").exists())
            result = run()
            self.assertEqual(result.returncode, 0, result.stderr)
            self.assertIn("stride=binder-present", result.stdout)
            self.assertIn("No active reader interval", result.stdout)
            self.assertEqual((root / "checks").read_text(), "checked\n")

            # Exercise the whole command with a late connection. Keep the
            # existing pairs and the repeated snapshot out of new delivery.
            (root / "next-report").write_text(report.read_text())
            report.write_text("\n".join([SERVICE, "app=null"] + WAITING))
            (root / "samples").write_text("8\n10\n10\n13\n")
            result = run(seconds="6", timeout=35)
            self.assertEqual(result.returncode, 0, result.stderr)
            self.assertIn("process=absent stride=waiting", result.stdout)
            self.assertIn("process=present stride=binder-present", result.stdout)
            self.assertIn("Intervals with new direct pairs: 2/3", result.stdout)
            self.assertIn("directMaps=5 directPairs=5", result.stdout)
            self.assertIn("keyFields=0", result.stdout)

    def test_sources_stays_passive_and_discloses_only_status(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            tools = root / "bin"
            tools.mkdir()
            for filename in ["tread-probe", "tread_status.py"]:
                shutil.copy(Path(__file__).with_name(filename), tools / filename)
            (root / ".env").write_text("TREAD_ADB=synthetic-device\n")
            adb = root / "platform-tools" / "adb"
            adb.parent.mkdir()
            adb.write_text("""#!/bin/sh
set -eu
test "$1 $2 $3" = "-s synthetic-device shell"
shift 3
case "$*" in
  "getprop ro.product.model") echo PLTN-TTR01 ;;
  "pm list packages --show-versioncode com.onepeloton.workoutservices.app")
    echo 'package:com.onepeloton.workoutservices.app versionCode:1041598' ;;
  "dumpsys activity services com.onepeloton.workoutservices.app")
    echo '* ServiceRecord{private com.onepeloton.workoutservices.app/.metrics.MetricsService}'
    echo 'app=null' ;;
  "dumpsys sensorservice | awk "*)
    echo 'No Sensors on the device' ;;
  "dumpsys bluetooth_manager | awk "*)
    echo 'Server Map'
    echo '  Entries: 0' ;;
  *) echo unexpected >> refused; exit 1 ;;
esac
""")
            adb.chmod(0o700)
            result = subprocess.run([tools / "tread-probe", "--sources"], cwd=root,
                                    env={"PATH": os.environ["PATH"], "ANDROID_HOME": tmp},
                                    capture_output=True, text=True, timeout=10)
            self.assertFalse((root / "refused").exists())
            self.assertEqual(result.returncode, 0, result.stderr)
            self.assertEqual(result.stdout.splitlines(), [
                "workout-services=1041598", "process=absent clients=unconfirmed",
                "android-sensors=none", "local-gatt-servers=0"])

    def test_source_inventory(self):
        packages = ["package:com.onepeloton.workoutservices.app versionCode:1041598",
                    "package:com.onepeloton.workoutservices.app.other versionCode:999"]
        self.assertEqual(metadata("version", packages), "workout-services=1041598")
        self.assertEqual(metadata("sensors", [" No Sensors on the device"]), "android-sensors=none")
        self.assertEqual(metadata("sensors", ["Sensor List:"]), "android-sensors=list-reported")
        for n in [0, 2]:
            self.assertEqual(metadata("gatt", ["Server Map", f"  Entries: {n}"]), f"local-gatt-servers={n}")

    def test_unrecognized_source_reports_hide_private_data(self):
        for kind in ("version", "sensors", "gatt"):
            for lines in ([], ["permission denied"], ["private device name", "Entries: 0"],
                          ["Server Map", "Entries: 0", "Server Map", "Entries: 2"]):
                self.assertEqual(metadata(kind, lines).partition("=")[2], "unknown")

    def test_pending_is_not_null_reply(self):
        self.assertEqual(describe([SERVICE, "app=null"] + WAITING), "process=absent stride=waiting")
        for flags, outcome in [("true received=false", "binding"), ("true received=true", "null-reply")]:
            pending = WAITING.copy()
            pending[2] = "requested=" + flags
            self.assertEqual(describe([SERVICE, "app=ProcessRecord"] + pending),
                             "process=present stride=" + outcome)

    def test_separate_binders_and_unrelated_service(self):
        lines = [SERVICE, "app=ProcessRecord"] + WAITING + READY + ["* ServiceRecord{abc u0 other/.MetricsService}", "app=null"]
        self.assertEqual(describe(lines), "process=present stride=waiting plugin=binder-present")
        self.assertEqual(describe(["* ServiceRecord{abc u0 other/.MetricsService}"] + READY), "service=not-listed")

    def test_unknown_and_redaction(self):
        self.assertEqual(describe([SERVICE, "other"]), "process=unknown clients=unconfirmed")
        self.assertEqual(describe([SERVICE, "app=null", WAITING[0]] + WAITING[2:]),
                         "process=absent stride=unknown")
        self.assertEqual(describe(["* ServiceRecord{abc u0 unrelated/.metrics.MetricsService}"] + READY),
                         "service=not-listed")
        self.assertEqual(describe([SERVICE, "app=null"] + WAITING[:-1] +
                                  ["AppBindRecord{private.example}"]), "process=absent other=waiting")


if __name__ == "__main__":
    unittest.main()
