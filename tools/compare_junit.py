"""Compare Gradle JUnit XML inventories before and after changes to the test runner."""
from collections import Counter
from pathlib import Path
import argparse
import xml.etree.ElementTree as ET


def inventory(directory):
    cases = Counter()
    files = sorted(Path(directory).glob("TEST-*.xml"))
    for report in files:
        suite = ET.parse(report).getroot()
        rows = suite.findall("testcase")
        if suite.tag != "testsuite" or int(suite.attrib["tests"]) != len(rows):
            raise ValueError(f"Truncated or unrecognized report in {report.name}")
        if any(int(suite.get(key, 0)) for key in ("failures", "errors", "skipped")):
            raise ValueError(f"Failed, erroneous or skipped tests in {report.name}")
        for row in rows:
            if any(row.find(key) is not None for key in ("error", "failure", "skipped")):
                raise ValueError(f"Unsuccessful test in {report.name}")
            cases[row.attrib["classname"], row.attrib["name"]] += 1
    if not cases:
        raise ValueError(f"No test cases in {directory}")
    return cases


def compare(baseline, candidate, exact=False):
    lost = baseline - candidate
    added = candidate - baseline
    if lost or (exact and added):
        raise ValueError(f"Test inventory changed. Missing {dict(lost)}, additional {dict(added)}")
    return sum(added.values())


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("baseline", type=Path)
    cli.add_argument("candidate", type=Path)
    cli.add_argument("--exact", action="store_true", help="Fail on additions too")
    args = cli.parse_args()
    try:
        before, after = inventory(args.baseline), inventory(args.candidate)
        new = compare(before, after, args.exact)
    except (KeyError, OSError, ET.ParseError, ValueError) as error:
        cli.error(str(error))
    print(f"{sum(before.values())} retained, {new} added, {sum(after.values())} passed")
