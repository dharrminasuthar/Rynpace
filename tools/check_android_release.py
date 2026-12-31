"""Verify both packaged Android manifests after assembly. No production signing required."""
from pathlib import Path
from xml.etree import ElementTree as ET
import sys

ROOT = Path(__file__).resolve().parents[1] / "app"
APP = "app.rynpace.fitness"
ANDROID = "{http://schemas.android.com/apk/res/android}"
# Review docs/privacy-and-release.md before accepting a new merged permission.
PERMISSIONS = {"android.permission." + name for name in """
    INTERNET CAMERA ACTIVITY_RECOGNITION POST_NOTIFICATIONS VIBRATE
    RECEIVE_BOOT_COMPLETED FOREGROUND_SERVICE FOREGROUND_SERVICE_DATA_SYNC
    health.READ_STEPS health.WRITE_STEPS health.READ_SLEEP health.READ_HEART_RATE
    health.READ_RESTING_HEART_RATE health.READ_WEIGHT health.WRITE_WEIGHT
    ACCESS_NETWORK_STATE
""".split()} | {APP + ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"}
COMPONENTS = {
    "app.rynpace.github.MainActivity": ("activity", "true"),
    "app.rynpace.github.ViewPermissionUsageActivity": ("activity-alias", "true"),
    "app.rynpace.github.data.platform.CoreMetricReminderReceiver": ("receiver", "false"),
    "app.rynpace.github.data.platform.CoreMetricBootReceiver": ("receiver", "false"),
    "app.rynpace.github.data.ai.CoreMetricBridgeService": ("service", "false"),
    "app.rynpace.github.widget.CoreMetricWidgetProvider": ("receiver", "true"),
    "androidx.core.content.FileProvider": ("provider", "false"),
}


def has_intent(component, action, category=None):
    for intent in component.findall("intent-filter"):
        actions = {x.get(ANDROID + "name") for x in intent.findall("action")}
        categories = {x.get(ANDROID + "name") for x in intent.findall("category")}
        if action in actions and (category is None or category in categories):
            return True
    return False


def check_manifest(path):
    check_manifest_root(ET.parse(path).getroot(), path)


def check_manifest_root(root, path, *, beta=False, community=False):
    if beta and community:
        sys.exit("Cannot pass both beta and community")
    expected = APP + ".beta" if beta else (APP + ".community" if community else APP)
    if root.get("package") != expected:
        sys.exit(f"{path} changed installed package")
    sdk = root.find("uses-sdk")
    if sdk is None or sdk.get(ANDROID + "minSdkVersion") != "29":
        sys.exit(f"{path} must require Android 10 (API 29)")
    permissions = {x.get(ANDROID + "name") for x in root if x.tag.startswith("uses-permission")}
    required = {entry.replace(APP + ".", expected + ".") for entry in PERMISSIONS}
    if permissions != required:
        sys.exit(f"{path} permissions differ from disclosure inventory {permissions ^ required}")
    app = root.find("application")
    if app is None:
        sys.exit(f"{path} has no application")
    for attr, value in (("allowBackup", "false"), ("dataExtractionRules", "@xml/data_extraction_rules"),
                        ("fullBackupContent", "@xml/backup_rules")):
        if app.get(ANDROID + attr) != value:
            sys.exit(f"{path} changed {attr}")
    by_name = {x.get(ANDROID + "name"): x for x in app}
    for name, (kind, exported) in COMPONENTS.items():
        item = by_name.get(name)
        if item is None or item.tag != kind or item.get(ANDROID + "exported") != exported:
            sys.exit(f"{path} missing or changed {name}")
    if not has_intent(by_name["app.rynpace.github.MainActivity"], "android.intent.action.MAIN",
                      "android.intent.category.LAUNCHER"):
        sys.exit(f"{path} missing launcher intent")
    alias = by_name["app.rynpace.github.ViewPermissionUsageActivity"]
    if (alias.get(ANDROID + "targetActivity") != "app.rynpace.github.MainActivity"
            or alias.get(ANDROID + "permission") != "android.permission.START_VIEW_PERMISSION_USAGE"):
        sys.exit(f"{path} changed health rationale target or permission")
    if not has_intent(alias, "android.intent.action.VIEW_PERMISSION_USAGE",
                      "android.intent.category.HEALTH_PERMISSIONS"):
        sys.exit(f"{path} missing Android 14+ health permission usage filter")
    if not has_intent(by_name["app.rynpace.github.MainActivity"], "androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE"):
        sys.exit(f"{path} missing Health Connect rationale filter")
    queries = {package.get(ANDROID + "name") for package in root.findall("queries/package")}
    if "com.google.android.apps.healthdata" not in queries:
        sys.exit(f"{path} missing standalone Health Connect package query")
    bridge = by_name["app.rynpace.github.data.ai.CoreMetricBridgeService"]
    if bridge.get(ANDROID + "foregroundServiceType") != "dataSync":
        sys.exit(f"{path} bridge service type differs from the disclosure worksheet")
    provider = by_name["androidx.core.content.FileProvider"]
    if provider.get(ANDROID + "authorities") != expected + ".fileprovider":
        sys.exit(f"{path} changed file sharing authority")
    print(f"{path} requires API 29 and matches {len(COMPONENTS)} component identities and {len(permissions)} permissions")


def check_rules():
    xml = ROOT / "src/main/res/xml"
    check_rule_trees(ET.parse(xml / "backup_rules.xml").getroot(),
                     ET.parse(xml / "data_extraction_rules.xml").getroot())


def check_rule_trees(legacy, rules):
    if legacy.tag != "full-backup-content" or rules.tag != "data-extraction-rules":
        sys.exit("Unexpected backup rule format")
    if sorted(x.tag for x in rules) != ["cloud-backup", "device-transfer"]:
        sys.exit("Expected cloud and device-transfer policies exactly once")
    domains = set("root file database sharedpref external device_root device_file device_database device_sharedpref".split())
    for policy in (legacy, *rules):
        if len(policy) != len(domains) or any(x.tag != "exclude" for x in policy):
            sys.exit("Missing exclusion policy or unexpected include")
        excluded = {x.get("domain") for x in policy.findall("exclude") if x.get("path") == "."}
        if excluded != domains:
            sys.exit(f"{policy.tag} domain mismatch {excluded ^ domains}")


if __name__ == "__main__":
    check_rules()
    for variant in ("debug", "release"):
        path = ROOT / "build/intermediates/packaged_manifests" / variant
        check_manifest(path / f"process{variant.title()}ManifestForPackage/AndroidManifest.xml")
