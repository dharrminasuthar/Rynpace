"""Inspect the installed manifest and backup XML in a built APK using Android SDK tools."""
import argparse
from pathlib import Path
import re
import subprocess
from xml.etree import ElementTree as ET

from check_android_release import ANDROID, APP, check_manifest_root, check_rule_trees


def run(*command):
    try:
        return subprocess.run(command, text=True, capture_output=True, check=True, timeout=90).stdout
    except (OSError, subprocess.SubprocessError) as exc:
        raise ValueError(f"{command[0]} failed. Check the SDK tools, Java and input APK.") from exc


def xmltree(dump):
    """Recreate the element and attribute subset needed from aapt2 dump xmltree."""
    stack = []
    root = None
    for line in dump.splitlines():
        item = line.lstrip()
        indent = len(line) - len(item)
        if item.startswith("E: "):
            elem = ET.Element(item.split()[1])
            while stack and indent <= stack[-1][0]:
                stack.pop()
            if stack:
                stack[-1][1].append(elem)
            elif root is None:
                root = elem
            else:
                raise ValueError("More than one XML root in APK resource")
            stack.append((indent, elem))
        elif item.startswith("A: ") and stack:
            key, sep, value = item[3:].partition("=")
            if not sep:
                raise ValueError("Invalid resource attribute")
            key = key.split("(")[0].replace("http://schemas.android.com/apk/res/android:", ANDROID)
            value = value.split(" (Raw:")[0].strip('"')
            if key == ANDROID + "foregroundServiceType" and value in ("0x00000001", "1"):
                value = "dataSync"
            stack[-1][1].set(key, value)
    if root is None:
        raise ValueError("Missing XML tree in APK")
    return root


def rule_paths(app, resources):
    # R8 can shorten resource filenames. Follow the IDs used by this manifest.
    names = {"fullBackupContent": "backup_rules", "dataExtractionRules": "data_extraction_rules"}
    paths = []
    for attr, name in names.items():
        reference = app.get(ANDROID + attr, "")
        if not re.fullmatch(r"@0x[0-9a-fA-F]+", reference):
            raise ValueError(f"Missing {attr} XML reference")
        header = f"resource {reference[1:]} xml/{name}"
        entries = resources.splitlines()
        start = next((i for i, x in enumerate(entries) if x.strip() == header), None)
        if start is None:
            raise ValueError(f"Unexpected {attr} resource")
        configs = []
        for line in entries[start + 1:]:
            if line.strip().startswith("resource "):
                break
            if line.lstrip().startswith("("):
                configs.append(line.strip())
        if len(configs) != 1:
            raise ValueError(f"Expected one default XML policy for {name}. Review all variants.")
        match = re.fullmatch(r"\(\) \(file\) (res/[^ ]+\.xml) type=XML", configs[0])
        if not match:
            raise ValueError(f"Unrecognized XML configuration for {name}")
        paths.append(match[1])
        app.set(ANDROID + attr, "@xml/" + name)
    return paths


def inspect(apk, *, beta=False, community=False):
    def tree(path):
        return xmltree(run("aapt2", "dump", "xmltree", "--file", path, str(apk)))

    manifest = tree("AndroidManifest.xml")
    app = manifest.find("application")
    if app is None:
        raise ValueError("Missing APK application")
    paths = rule_paths(app, run("aapt2", "dump", "resources", str(apk)))
    check_rule_trees(*(tree(path) for path in paths))
    check_manifest_root(manifest, apk.name, beta=beta, community=community)
    print("All nine backup domains excluded in legacy, cloud and device-transfer rules.")
    return manifest


def signer_certificates(apk):
    report = run("apksigner", "verify", "--print-certs", str(apk))
    certs = set(re.findall(r"^(?:V\d+(?:\.\d+)? )?Signer(?: #\d+)?:? certificate SHA-256 digest: ([0-9a-fA-F]{64})$",
                           report, re.MULTILINE))
    if not certs:
        raise ValueError("No verified signing certificate reported")
    return certs


def version(manifest):
    return (int(manifest.get(ANDROID + "versionCodeMajor", "0"), 0) << 32) + int(
        manifest.get(ANDROID + "versionCode", ""), 0)


def check_upgrade(old, new, old_certs, new_certs):
    if old.get("package") != APP or new.get("package") != APP:
        raise ValueError("Installed application ID mismatch")
    if not old_certs or old_certs != new_certs:
        raise ValueError("Signing certificates differ. Review any intentional signing lineage separately.")
    if version(new) <= version(old):
        raise ValueError("Candidate version code must increase for the upgrade trial")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("--baseline", type=Path, help="Also compare two signed APKs for an upgrade trial")
    parser.add_argument("--beta", action="store_true", help="Require the separate Beta package and authorities")
    parser.add_argument("--community", action="store_true", help="Require the separate Community package and authorities")
    args = parser.parse_args()
    try:
        new = inspect(args.apk, beta=args.beta, community=args.community)
        if args.baseline:
            old = xmltree(run("aapt2", "dump", "xmltree", "--file", "AndroidManifest.xml", str(args.baseline)))
            check_upgrade(old, new, signer_certificates(args.baseline), signer_certificates(args.apk))
            print("Same package and current signers, higher version code. Still verify the upgrade on a phone.")
    except ValueError as error:
        parser.error(str(error))


if __name__ == "__main__":
    main()
