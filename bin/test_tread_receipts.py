"""Exercise the post-workout receipt counter with a fake tablet and local awk."""
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest


class ReceiptsTest(unittest.TestCase):
    def check(self, minutes="20", fail=False):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            (root / "bin").mkdir()
            cmd = root / "bin/tread-receipts"
            shutil.copy(Path(__file__).with_name(cmd.name), cmd)
            (root / ".env").write_text("TREAD_ADB=demo\n")
            adb = root / "platform-tools/adb"
            adb.parent.mkdir()
            adb.write_text("""#!/bin/sh
set -eu
test "$1 $2 $3" = "-s demo shell"
shift 3
case "$*" in
  "getprop ro.product.model") echo PLTN-TTR01 ;;
  "pm list packages -U dev.local.workoutdash") echo 'package:dev.local.workoutdash uid:11000' ;;
  "pidof dev.local.workoutdash") echo 1377 ;;
  "owner=1377; seconds="*) /bin/sh -c "$1" ;;
  *) exit 1 ;;
esac
""")
            adb.chmod(0o700)
            (root / "date").write_text("#!/bin/sh\necho 1800000000\n")
            (root / "date").chmod(0o700)
            (root / "logcat").write_text("""#!/bin/sh
test "$*" = "-b main --pid=1377 -d -v epoch -s MachineStats:I *:S" || exit 1
test "$FAIL" = "False" || exit 1
echo '1799999990.320  1377  1378 I MachineStats: received Tread metrics map'
echo '1799999990.320  1377  1378 I MachineStats: accepted current speed and incline during recording'
echo '1799999990.320  1377  1378 I MachineStats: private-text'
echo '1799999980.222  1377  1378 I MachineStats: listener registered'
echo '1799990000.000  1377  1378 I MachineStats: listener refused'
echo '1799999999.444  1377  1378 I Other: unreadable callback'
""")
            (root / "logcat").chmod(0o700)
            return subprocess.run([cmd, minutes], cwd=root, timeout=5, capture_output=True, text=True,
                                  env={"ANDROID_HOME": tmp, "FAIL": str(fail), "PATH": tmp + ":" + os.environ["PATH"]})

    def test_only_scoped_counts(self):
        result = self.check()
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn("requests=0 registrations=1 maps=1 recordingPairs=1 unreadable=0 connectionErrors=0", result.stdout)
        self.assertNotIn("private", result.stdout + result.stderr)

    def test_denial_and_invalid_window(self):
        for result in [self.check(fail=True), self.check("31"), self.check("0"), self.check("abc")]:
            self.assertNotEqual(result.returncode, 0)
            self.assertNotIn("maps=", result.stdout)


if __name__ == "__main__":
    unittest.main()
