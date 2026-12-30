from pathlib import Path
from tempfile import TemporaryDirectory
from unittest import TestCase
from compare_tracking import compare, rows
from capture_tracking import trials, APP, SCENARIOS


class TimingTest(TestCase):
    def test_guide_and_repeated_beta_capture(self):
        def sample(scenario, package):
            self.assertEqual(APP + ".beta", package)
            return dict(frames=6, skipped=1, median_ms=9.5, p95_ms=12, late=None), "retained"
        lines = list(trials("candidate", 3, 5, package=APP + ".beta", take=sample))
        self.assertEqual(20, len(lines))
        self.assertEqual(5, sum("guide" in s for s in lines))
        with TemporaryDirectory() as root:
            path = Path(root) / "test.md"
            path.write_text("\n".join(lines))
            data = rows(path, "candidate")
            self.assertEqual(len(SCENARIOS), len(list(compare(data, data))))
            self.assertIn("deadline unavailable", next(compare(data, data)))
            path.write_text(lines[0] + "\n" + lines[0])
            with self.assertRaises(ValueError):
                rows(path, "candidate")

    def test_unmatched_pairs_and_lost_focus(self):
        base = {("meal", 1): (9, "retained", "0/4")}
        with self.assertRaises(ValueError):
            list(compare(base, {}))
        delta = next(compare(base, {("meal", 1): (12, "changed", "2/4")}))
        self.assertIn("+3.00 ms", delta)
        self.assertIn("review UI observations", delta)
