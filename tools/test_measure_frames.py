import unittest

from measure_frames import summarize


class FrameReportTest(unittest.TestCase):
    def test_old_format_has_no_deadline(self):
        data = """---PROFILEDATA---
Flags,IntendedVsync,Vsync,FrameCompleted,
0,1000000,1000000,9000000,
1,2000000,2000000,5000000,
0,3000000,3000000,9223372036854775807,
---PROFILEDATA---"""
        self.assertEqual(summarize(data), dict(frames=1, skipped=2, median_ms=8.0,
                                               p95_ms=8.0, deadlines=0, late=None))

    def test_reordered_columns_and_multiple_surfaces(self):
        data = """---PROFILEDATA---
FrameCompleted,Flags,IntendedVsync,FrameDeadline
21000000,0,1000000,17000000
bad,0,4000,9000
---PROFILEDATA---
Window: synthetic
---PROFILEDATA---
Flags,IntendedVsync,FrameCompleted,FrameDeadline
0,30000000,40000000,40000000
---PROFILEDATA---"""
        self.assertEqual(summarize(data), dict(frames=2, skipped=1, median_ms=15.0,
                                               p95_ms=20.0, deadlines=2, late=1))

    def test_missing_or_empty_results_do_not_report_a_pass(self):
        for data in ("", "---PROFILEDATA---\nVsync\n1\n---PROFILEDATA---",
                     "---PROFILEDATA---\nFlags,IntendedVsync,FrameCompleted\n0,8,5\n---PROFILEDATA---"):
            with self.assertRaises(ValueError):
                summarize(data)


if __name__ == "__main__":
    unittest.main()
