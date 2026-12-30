"""Compare matched capture_tracking reports, without collecting sensitive traces."""
import argparse
from pathlib import Path
from statistics import median
import math
from capture_tracking import SCENARIOS


def rows(path, expected):
    data = {}
    for line in path.read_text().splitlines():
        if not line.startswith("|") or line.startswith(("| Build", "|---")):
            continue
        fields = [s.strip() for s in line.strip("|").split("|")]
        if len(fields) != 9 or fields[0] != expected or fields[1] not in SCENARIOS:
            raise ValueError("Invalid or mixed scenario report")
        key = fields[1], int(fields[2])
        p95 = float(fields[6])
        if key in data or key[1] < 1 or int(fields[3]) <= 0 or not math.isfinite(p95) or p95 <= 0:
            raise ValueError("Duplicate or incomplete trial")
        data[key] = p95, fields[8], fields[7]
    if not data:
        raise ValueError("Empty timing report")
    return data


def compare(base, next_build):
    if base.keys() != next_build.keys() or not base:
        raise ValueError("Match trial numbers and scenarios on both builds")
    for name in SCENARIOS:
        keys = [key for key in base if key[0] == name]
        if not keys:
            continue
        before, after = [median(data[k][0] for k in keys) for data in (base, next_build)]
        alerts = []
        if len(keys) < 5:
            alerts.append("fewer than five pairs")
        if any(d[k][1] != "retained" for d in (base, next_build) for k in keys):
            alerts.append("review UI observations")
        if any(d[k][2] == "unavailable" for d in (base, next_build) for k in keys):
            alerts.append("deadline unavailable")
        yield (f"{name} · {len(keys)} pairs · median p95 {before:.2f} → {after:.2f} ms "
               f"({after-before:+.2f} ms)" + ''.join(" · " + note for note in alerts))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("baseline", type=Path)
    parser.add_argument("candidate", type=Path)
    args = parser.parse_args()
    try:
        for line in compare(rows(args.baseline, "baseline"), rows(args.candidate, "candidate")):
            print(line)
    except (ValueError, OSError) as error:
        parser.error(str(error))
