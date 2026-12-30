from collections import Counter
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

from compare_junit import compare, inventory


class TestInventory(unittest.TestCase):
    def test_empty_incomplete_failed_and_skipped_are_not_success(self):
        with TemporaryDirectory() as folder:
            with self.assertRaises(ValueError):
                inventory(folder)
            path = Path(folder) / "TEST-demo.xml"
            for row in ("", "<skipped/>", "<failure/>", "<error/>"):
                case = f'<testcase classname="One" name="a">{row}</testcase>' if row else ""
                path.write_text(f'<testsuite tests="1">{case}</testsuite>')
                with self.assertRaises(ValueError):
                    inventory(folder)

    def test_same_total_cannot_hide_loss_or_duplicate(self):
        a, b = ("A", "case"), ("B", "case")
        with self.assertRaises(ValueError):
            compare(Counter([a, a]), Counter([a, b]))
        self.assertEqual(1, compare(Counter([a]), Counter([a, b])))
        with self.assertRaises(ValueError):
            compare(Counter([a]), Counter([a, b]), exact=True)
