import unittest
from unittest.mock import patch
from xml.etree import ElementTree as ET

from check_android_release import ANDROID, APP, check_rule_trees
from check_apk import check_upgrade, rule_paths, signer_certificates, xmltree


class PackagedPolicyTest(unittest.TestCase):
    def setUp(self):
        self.manifest = xmltree(f"""
  E: manifest (line=1)
    A: package="{APP}" (Raw: "{APP}")
    A: http://schemas.android.com/apk/res/android:versionCode(0x0101021b)=11
      E: application (line=3)
        A: http://schemas.android.com/apk/res/android:fullBackupContent(0x010104eb)=@0x7f130000
        A: http://schemas.android.com/apk/res/android:dataExtractionRules(0x0101063e)=@0x7f130002
          E: service (line=4)
            A: http://schemas.android.com/apk/res/android:foregroundServiceType(0x01010599)=0x00000001
""")
        self.app = self.manifest.find("application")
        self.resources = """
    resource 0x7f130000 xml/backup_rules
      () (file) res/Qq.xml type=XML
    resource 0x7f130002 xml/data_extraction_rules
      () (file) res/4j.xml type=XML
"""

    def test_obfuscated_resource_paths_follow_actual_manifest_references(self):
        self.assertEqual(rule_paths(self.app, self.resources), ["res/Qq.xml", "res/4j.xml"])
        self.assertEqual(self.app.get(ANDROID + "fullBackupContent"), "@xml/backup_rules")
        self.assertEqual(self.app.find("service").get(ANDROID + "foregroundServiceType"), "dataSync")

    def test_rejects_other_policy_or_qualifier_overrides(self):
        for bad in (self.resources.replace("backup_rules", "unrelated"),
                    self.resources + "      (v31) (file) res/extra.xml type=XML"):
            with self.assertRaises(ValueError):
                rule_paths(ET.fromstring(ET.tostring(self.app)), bad)

    def test_every_domain_required_for_both_transports_and_legacy(self):
        legacy = ET.Element("full-backup-content")
        rules = ET.Element("data-extraction-rules")
        cloud = ET.SubElement(rules, "cloud-backup")
        transfer = ET.SubElement(rules, "device-transfer")
        for node in (legacy, cloud, transfer):
            for domain in ("root", "file", "database", "sharedpref", "external", "device_root",
                           "device_file", "device_database", "device_sharedpref"):
                ET.SubElement(node, "exclude", domain=domain, path=".")
        check_rule_trees(legacy, rules)
        for node in (legacy, cloud, transfer):
            node[0].set("path", "partial")
            with self.assertRaises(SystemExit):
                check_rule_trees(legacy, rules)
            node[0].set("path", ".")
            node[1].tag = "include"
            with self.assertRaises(SystemExit):
                check_rule_trees(legacy, rules)
            node[1].tag = "exclude"
        ET.SubElement(rules, "cloud-backup")
        with self.assertRaises(SystemExit):
            check_rule_trees(legacy, rules)

    @patch("check_apk.run")
    def test_signer_formats_and_absent_certificate(self, command):
        digest = "ab" * 32
        for prefix in ("Signer #1", "V2 Signer:", "V3.1 Signer:"):
            command.return_value = f"{prefix} certificate SHA-256 digest: {digest}\n"
            self.assertEqual({digest}, signer_certificates("candidate.apk"))
        command.return_value = f"Signer #1 public key SHA-256 digest: {digest}\n"
        with self.assertRaisesRegex(ValueError, "No verified signing certificate"):
            signer_certificates("candidate.apk")

    def test_upgrade_requires_original_identity_higher_version_and_same_signers(self):
        old = ET.Element("manifest", {"package": APP, ANDROID + "versionCode": "10"})
        check_upgrade(old, self.manifest, {"test"}, {"test"})
        for original, current in [({"test"}, {"other"}), (set(), set())]:
            with self.assertRaisesRegex(ValueError, "Signing"):
                check_upgrade(old, self.manifest, original, current)
        for key, value in (("package", "other"), (ANDROID + "versionCode", "11"),
                           (ANDROID + "versionCodeMajor", "1")):
            baseline = ET.fromstring(ET.tostring(old))
            baseline.set(key, value)
            with self.assertRaises(ValueError):
                check_upgrade(baseline, self.manifest, {"test"}, {"test"})


if __name__ == "__main__":
    unittest.main()
