import subprocess
import unittest
from unittest.mock import patch

from capture_tracking import APP, adb, capture, report_row


class CaptureTrackingTest(unittest.TestCase):
    def setUp(self):
        self.pid = "1234"
        self.report = (f"** Graphics info for pid 1234 [{APP}] **\nWindow: PRIVATE_LABEL\n"
                       "---PROFILEDATA---\nFlags,IntendedVsync,FrameCompleted,FrameDeadline\n"
                       "0,1000000,10000000,8000000\n---PROFILEDATA---")
        self.calls = []
        self.inputs = iter(["", "", "y"])

    def fake_run(self, *args):
        self.calls.append(args)
        if args == ("get-state",):
            return "device"
        if args[:2] == ("shell", "getprop"):
            return "0"
        if args == ("shell", "pidof", "-s", APP):
            return self.pid
        if args[:-1] == ("shell", "dumpsys", "gfxinfo", APP):
            if args[-1] == "reset":
                return ""
            if args[-1] == "framestats":
                return self.report
        self.fail(f"Unexpected command {args}")

    def run_capture(self):
        return capture("timer", self.fake_run, lambda _: next(self.inputs))

    def test_only_aggregate_numbers_and_user_observation_leave_the_capture(self):
        result = report_row("baseline", "timer", 3, *self.run_capture())
        self.assertEqual(result, "| baseline | timer | 3 | 1 | 0 | 9.00 | 9.00 | 1/1 | retained |")
        self.assertLess(self.calls.index(("shell", "dumpsys", "gfxinfo", APP, "reset")),
                        self.calls.index(("shell", "dumpsys", "gfxinfo", APP, "framestats")))

    def test_unobserved_and_old_android_deadlines_are_unknown(self):
        self.inputs = iter(["", "", ""])
        self.report = self.report.replace(",FrameDeadline", "").replace(",8000000", "")
        self.assertIn("unavailable | unchecked", report_row("candidate", "meal", 2, *self.run_capture()))

    def test_changed_focus_is_reported(self):
        self.inputs = iter(["", "", "n"])
        self.assertEqual(self.run_capture()[1], "changed")

    def test_wrong_package_and_empty_frames_are_inconclusive(self):
        for value in [self.report.replace(APP, "other"), f"[{APP}]"]:
            self.inputs = iter(["", ""])
            self.report = value
            with self.assertRaises(ValueError):
                self.run_capture()

    def test_emulator_and_restarted_app_are_rejected(self):
        with self.assertRaisesRegex(ValueError, "physical"):
            capture("meal", lambda *args: "device" if args[0] == "get-state" else "1")
        def restart_on_finish(_):
            if self.calls[-1][-1] == "reset":
                self.pid = "9999"
        with self.assertRaisesRegex(ValueError, "restarted"):
            capture("steps", self.fake_run, restart_on_finish)

    @patch("capture_tracking.subprocess.run")
    def test_adb_failure_does_not_echo_device_identity(self, run):
        run.return_value = subprocess.CompletedProcess(["adb"], 1, stderr="PRIVATE_SERIAL")
        with self.assertRaises(ValueError) as error:
            adb("get-state")
        self.assertNotIn("PRIVATE_SERIAL", str(error.exception))


if __name__ == "__main__":
    unittest.main()
