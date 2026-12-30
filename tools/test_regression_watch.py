"""Regression monitor contract. These fixtures run without an SDK or network."""
import contextlib
import io
import json
from pathlib import Path
import sys
import tempfile
import unittest
import xml.etree.ElementTree as ET

import regression_watch as watch


class RegressionWatchTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        self.log = io.StringIO()
        self.prefix = ("100 begin testDebugUnitTest\n110 start 1 sample.Slow\n"
                       "120 case 1 sample.Slow SUCCESS 10\n")
        self.complete = self.prefix + "130 finish 1 sample.Slow 1 0 0 20\n140 end testDebugUnitTest 1\n"

    def simulate(self, events, end=""):
        code = ("import os, time\nfrom pathlib import Path\n"
                f"Path(os.environ['RYNPACE_REGRESSION_EVENTS']).write_text({events!r})\n" + end)
        with contextlib.redirect_stdout(self.log):
            return watch.monitor([sys.executable, "-c", code], self.root, budget=2, idle=0, heartbeat=0.2)

    def test_timeout_preserves_completed_case_and_each_worker(self):
        events = self.prefix + ("140 start 2 sample.Fast\n150 case 2 sample.Fast SUCCESS 5\n"
                                "160 finish 2 sample.Fast 1 0 0 20\n")
        self.assertEqual(124, self.simulate(events, "time.sleep(60)"))
        self.assertIn("progress", self.log.getvalue())
        for name in ("slow-worker", "deadline"):
            data = json.loads((self.root / (name + ".json")).read_text())
            self.assertEqual({"1": "sample.Slow", "2": "sample.Fast"}, data["last_class"])
            self.assertEqual(["1"], list(data["active_idle_ms"]))
            self.assertEqual(2, data["completed"])
            self.assertGreater(data["total_disk_bytes"], 0)
        report = ET.parse(self.root / "partial.xml")
        self.assertEqual(2, len(report.findall(".//testcase")))

    def test_success_prints_class_and_totals(self):
        self.assertEqual(0, self.simulate(self.complete))
        self.assertIn("finished sample.Slow 20ms tests=1 failed=0 skipped=0", self.log.getvalue())
        self.assertIn("timing testDebugUnitTest=40ms", self.log.getvalue())
        self.assertFalse((self.root / "deadline.json").exists())

    def test_failed_and_skipped_cases_do_not_turn_green(self):
        events = (self.prefix + "125 case 1 sample.Slow FAILURE 5\n"
                  "130 case 1 sample.Slow SKIPPED 0\n140 finish 1 sample.Slow 3 1 1 30\n"
                  "145 end testDebugUnitTest 3\n")
        self.assertEqual(7, self.simulate(events, "raise SystemExit(7)"))
        suite = ET.parse(self.root / "partial.xml").find("testsuite")
        for attr, tag in [("failures", "failure"), ("skipped", "skipped")]:
            self.assertEqual("1", suite.get(attr))
            self.assertIsNotNone(suite.find("testcase/" + tag))

    def test_partial_stream_cannot_pass_even_if_command_exits_zero(self):
        self.assertEqual(1, self.simulate(self.prefix + "130 fin"))

    def test_thread_data_excludes_user_text_and_paths(self):
        dump = ('"private journal" #29 nid=0xaa\n   java.lang.Thread.State: TIMED_WAITING (sleeping)\n'
                '\tat java.base@21/java.lang.Thread.sleep(Thread.java:505)\n'
                '\tat com.example.ExampleTest.waitHere(/private/input:32)\n'
                '\t- locked <0x0102>\nkey=private')
        self.assertEqual([{"count": 2, "state": "TIMED_WAITING",
                           "frames": ("java.lang.Thread.sleep", "com.example.ExampleTest.waitHere")}],
                         watch.thread_summary(dump + "\n\n" + dump))


if __name__ == "__main__":
    unittest.main()
