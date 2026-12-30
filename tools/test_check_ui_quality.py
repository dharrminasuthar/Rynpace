import codecs
import pathlib
import sys
import tempfile
import unittest

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import check_ui_quality


class CheckUiQualityTest(unittest.TestCase):
    def test_flags_3d_marketing_and_personal_name_and_passes_clean_tree(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = pathlib.Path(tmp)
            xml_dir = root / "app/src/main/res/values"
            xml_dir.mkdir(parents=True)
            (xml_dir / "strings.xml").write_text(
                '<resources><string name="bad">682 3D Exercises</string>'
                '<string name="ok">TalktoFit 3D Exercises</string></resources>',
                encoding="utf-8",
            )
            dbg_dir = root / "app/src/debug"
            dbg_dir.mkdir(parents=True)
            sample_blocked = codecs.decode("Fhgune Ubhfrubyq", "rot_13")
            (dbg_dir / "Preview.kt").write_text(f'val h = "{sample_blocked}"\n', encoding="utf-8")

            errs = check_ui_quality.collect_violations(root)
            self.assertTrue(any("682 3D Exercises" in e for e in errs))
            self.assertFalse(any("TalktoFit 3D Exercises" in e for e in errs))
            self.assertTrue(any("personal name/handle" in e for e in errs))

            (xml_dir / "strings.xml").write_text(
                '<resources><string name="clean">682 Exercises</string></resources>',
                encoding="utf-8",
            )
            (dbg_dir / "Preview.kt").write_text('val h = "Oakwood Household"\n', encoding="utf-8")
            self.assertEqual([], check_ui_quality.collect_violations(root))

    def test_live_repository_passes_ui_quality_gate(self) -> None:
        self.assertEqual([], check_ui_quality.collect_violations())


if __name__ == "__main__":
    unittest.main()
