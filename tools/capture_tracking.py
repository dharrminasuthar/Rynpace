"""Guide a physical phone through a single tracking trial. Only print aggregate timings."""
import argparse
import subprocess
import sys

from measure_frames import summarize

APP = "app.rynpace.fitness"
SCENARIOS = {
    "guide": ("Open the bench press 3D guide. Pause and reset the camera.",
              "Play for ten seconds, rotate once, pause and reset. Check playback and focus."),
    "timer": ("Focus a weight in a later exercise with the rest timer running.",
              "Watch ten ticks, then pause and resume. Check the weight and list position."),
    "steps": ("Open Today with step tracking on and select a day.",
              "Walk and scroll during a step update. Check the day and any active editor."),
    "meal": ("Edit a portion in a long meal on an earlier day.",
             "Change its quantity. Check the day, meal, editing focus and visible row."),
}


def adb(*args):
    try:
        result = subprocess.run(["adb", *args], capture_output=True, timeout=20,
                                encoding="utf-8", errors="replace")
    except (OSError, subprocess.TimeoutExpired):
        raise ValueError("Check Android platform tools and the USB connection.") from None
    if result.returncode:
        raise ValueError("ADB failed. Check phone authorization and select one device with ANDROID_SERIAL.")
    return result.stdout.strip()


def prompt(message):
    print(message, file=sys.stderr, flush=True)
    answer = input().strip().lower()
    if answer == "q":
        raise KeyboardInterrupt
    return answer


def capture(scenario, run=adb, ask=prompt, package=APP):
    if package not in (APP, APP + ".beta"):
        raise ValueError("Select Rynpace or Rynpace Beta.")
    if run("get-state") != "device":
        raise ValueError("Connect an authorized test phone.")
    if any(run("shell", "getprop", prop) == "1" for prop in ("ro.kernel.qemu", "ro.boot.qemu")):
        raise ValueError("Use a physical phone for timing measurements.")
    graphics = ("shell", "dumpsys", "gfxinfo", package)
    setup, action = SCENARIOS[scenario]
    ask(setup + " Press Enter to start or q to stop.")
    before = run("shell", "pidof", "-s", package)
    if not before.isdigit():
        raise ValueError("Open Rynpace on the test phone and retry.")
    run(*graphics, "reset")
    ask(action + " Press Enter as soon as you finish.")
    report = run(*graphics, "framestats")
    if before != run("shell", "pidof", "-s", package) or f"[{package}]" not in report:
        raise ValueError("The app restarted or no matching graphics report was returned. Retry the trial.")
    stats = summarize(report)
    answers = {"y": "retained", "n": "changed", "": "unchecked"}
    answer = ask("Did the expected position, selection and focus survive? y / n / Enter if unverified")
    if answer not in answers:
        raise ValueError("Expected y, n or Enter. No observation recorded.")
    return stats, answers[answer]


def report_row(build, scenario, trial, stats, observed):
    late = "unavailable" if stats["late"] is None else f'{stats["late"]}/{stats["deadlines"]}'
    return (f'| {build} | {scenario} | {trial} | {stats["frames"]} | {stats["skipped"]} | '
            f'{stats["median_ms"]:.2f} | {stats["p95_ms"]:.2f} | {late} | {observed} |')


def trials(build, first, repeat, scenario=None, package=APP, take=capture):
    if not (1 <= repeat <= 30 and first >= 1):
        raise ValueError("Choose 1 to 30 repetitions and a positive trial number.")
    for trial in range(first, first + repeat):
        for name in ([scenario] if scenario else SCENARIOS):
            stats, observed = take(name, package=package)
            yield report_row(build, name, trial, stats, observed)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("build", choices=("baseline", "candidate"))
    parser.add_argument("trial", type=int)
    parser.add_argument("--scenario", choices=SCENARIOS, help="Run only one scenario")
    parser.add_argument("--repeat", type=int, default=1, help="Repeat each selected scenario")
    parser.add_argument("--beta", action="store_true", help="Measure only the Beta package")
    args = parser.parse_args()
    if args.trial < 1:
        parser.error("Use a positive trial number.")
    print("| Build | Scenario | Trial | Frames | Skipped | Median ms | p95 ms | Past deadline | UI state |")
    print("|---|---|---:|---:|---:|---:|---:|---|---|")
    try:
        for row in trials(args.build, args.trial, args.repeat, args.scenario, APP + ".beta" if args.beta else APP):
            print(row, flush=True)
    except ValueError as error:
        parser.error(f"Trial incomplete. {error}")
    except (KeyboardInterrupt, EOFError):
        sys.exit("Trial stopped. Only completed rows are shown.")


if __name__ == "__main__":
    main()
