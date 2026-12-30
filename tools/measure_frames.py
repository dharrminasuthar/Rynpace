"""Compare two app-specific Android gfxinfo framestats dumps without network access."""
import argparse
import csv
import math
from pathlib import Path
import statistics


def samples(text):
    """Return one frame per rendered surface. Skip flagged and unfinished frames."""
    values = []
    skipped = 0
    # Headers and column positions vary by API level. Window titles are never emitted.
    for block in text.split("---PROFILEDATA---")[1::2]:
        lines = [s.strip() for s in block.splitlines() if s.strip()]
        if not lines:
            continue
        reader = csv.DictReader(lines)
        if not {"Flags", "IntendedVsync", "FrameCompleted"}.issubset(reader.fieldnames or ()):
            raise ValueError("Missing gfxinfo frame timing columns")
        for row in reader:
            try:
                start = int(row["IntendedVsync"])
                end = int(row["FrameCompleted"])
                deadline = int(row.get("FrameDeadline") or 0)
                if int(row["Flags"]) or not 0 < start < end < 2**63 - 1:
                    skipped += 1
                    continue
            except (ValueError, TypeError):
                skipped += 1
                continue
            missed = end > deadline if start < deadline < 2**63 - 1 else None
            values.append(((end - start) / 1_000_000, missed))
    if not values:
        raise ValueError("No completed frames. Check the package, hardware rendering and capture window.")
    return values, skipped


def summarize(text):
    data, skipped = samples(text)
    durations = sorted(ms for ms, _ in data)
    deadlines = [late for _, late in data if late is not None]
    return {
        "frames": len(data),
        "skipped": skipped,
        "median_ms": round(statistics.median(durations), 2),
        "p95_ms": round(durations[math.ceil(len(durations) * 0.95) - 1], 2),
        "deadlines": len(deadlines),
        "late": sum(deadlines) if deadlines else None,
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("baseline", type=Path)
    parser.add_argument("candidate", type=Path)
    args = parser.parse_args()
    print("Run         Frames  Skipped  Median ms  P95 ms  Completed after deadline")
    for run, path in vars(args).items():
        try:
            row = summarize(path.read_text(encoding="utf-8"))
        except (OSError, ValueError) as error:
            parser.error(str(error))
        late = "unavailable" if row["late"] is None else f'{row["late"]}/{row["deadlines"]}'
        print(f'{run:10} {row["frames"]:7} {row["skipped"]:8} {row["median_ms"]:10.2f} {row["p95_ms"]:7.2f}  {late}')
    print("Render timing only. Check frame timelines and recomposition counts separately.")


if __name__ == "__main__":
    main()
