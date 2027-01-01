"""Retired commands must fail before reading settings or invoking device tools."""
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest


class RetiredCheckTest(unittest.TestCase):
    def test_no_device_access(self):
        with tempfile.TemporaryDirectory() as tmp:
            base = Path(tmp)
            (base / "bin").mkdir()
            tool = base / "bin/tread-prism-check"
            shutil.copy(Path(__file__).with_name(tool.name), tool)
            (base / ".env").write_text("exit 42\n")
            result = subprocess.run([tool], cwd=base, env={"PATH": str(base / "bin")},
                                    capture_output=True, text=True, timeout=3)
            self.assertEqual(result.returncode, 1)
            self.assertIn("retired", result.stderr)
            self.assertEqual(result.stdout, "")


if __name__ == "__main__":
    unittest.main()
