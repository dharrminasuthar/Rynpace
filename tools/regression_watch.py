"""Run Gradle once and retain bounded, sanitized progress even on a stalled worker."""
from collections import Counter
import json
import os
from pathlib import Path
import re
import shutil
import signal
import subprocess
import sys
import tempfile
import time
import xml.etree.ElementTree as ET


def write(path, data):
    temp = path.with_suffix(".tmp")
    temp.write_text(data, encoding="utf-8")
    temp.replace(path)


def thread_summary(dump):
    # Drop names, arguments, paths, object addresses, monitors and all free text.
    stacks = Counter()
    for block in dump.split("\n\n"):
        state = re.search(r"java\.lang\.Thread\.State: ([A-Z_]+)", block)
        if state:
            frames = re.findall(r"^\s*at (?:[\w.@-]+/)?([\w.$]+)\(", block, re.M)
            stacks[(state[1], *frames[:10])] += 1
    return [{"count": n, "state": key[0], "frames": key[1:]} for key, n in stacks.items()]


def workers(daemon):
    if not daemon:
        return
    for path in Path("/proc").glob("[0-9]*"):
        try:
            if not re.search(rf"^PPid:\s+{daemon}$", (path / "status").read_text(), re.M):
                continue
            args = (path / "cmdline").read_bytes().rstrip(b"\0").split(b"\0")
            if len(args) >= 2 and args[-2] == b"worker.org.gradle.process.internal.worker.GradleWorkerMain":
                match = re.fullmatch(rb"'?Gradle Test Executor (\d+)'?", args[-1])
                if match:
                    yield match[1].decode(), path.name
        except OSError:
            continue  # A worker can exit between enumeration and inspection.


def resources():
    usage = shutil.disk_usage(".")
    stats = {"free_disk_bytes": usage.free, "total_disk_bytes": usage.total}
    for name, pattern in [
        ("/proc/meminfo", r"^(MemTotal|MemAvailable|SwapFree):\s+(\d+)"),
        ("/sys/fs/cgroup/memory.events", r"^(high|max|oom|oom_kill) (\d+)"),
        ("/proc/pressure/memory", r"^(some|full) avg10=([\d.]+)"),
    ]:
        try:
            stats[name] = dict(re.findall(pattern, Path(name).read_text(), re.M))
        except OSError:
            pass
    return stats


class Progress:
    def __init__(self, directory):
        self.directory = directory
        self.daemon = None
        self.expected = None
        self.phases = {}
        self.active = {}
        self.last = {}
        self.counts = Counter()
        self.report = ET.Element("testsuites", name="Completed cases only")
        self.classes = {}

    def event(self, line):
        stamp, event, key, *fields = line.split()
        if event == "daemon":
            self.daemon = int(key)
        elif event == "begin":
            self.phases[key] = int(stamp)
        elif event == "end":
            if key == "testDebugUnitTest":
                self.expected = int(fields[0])
            print(f"timing {key}={int(stamp) - self.phases.pop(key)}ms")
        else:
            name = fields[0]
            self.last[key] = name
            if event == "start":
                self.classes[key] = ET.SubElement(self.report, "testsuite", name=name,
                    tests="0", failures="0", skipped="0", errors="0")
                self.active[key] = int(stamp)
                print(f"worker {key} started {name}")
            elif event == "case":
                self.active[key] = int(stamp)
                result, duration = fields[1:]
                self.counts[result] += 1
                suite = self.classes[key]
                ordinal = str(int(suite.get("tests")) + 1)
                suite.set("tests", ordinal)
                case = ET.SubElement(suite, "testcase", classname=name, name="case-" + ordinal,
                                     time=str(int(duration) / 1000))
                if result != "SUCCESS":
                    tag = "skipped" if result == "SKIPPED" else "failure"
                    attr = "skipped" if result == "SKIPPED" else "failures"
                    suite.set(attr, str(int(suite.get(attr)) + 1))
                    ET.SubElement(case, tag)
            elif event == "finish":
                self.active.pop(key, None)
                total, failed, skipped, ms = fields[1:]
                print(f"worker {key} finished {name} {ms}ms tests={total} failed={failed} skipped={skipped}")

    def summary(self):
        now = int(time.time() * 1000)
        return {"completed": sum(self.counts.values()), "results": dict(self.counts),
                "phase_ms": {k: now - t for k, t in self.phases.items()},
                "last_class": self.last,
                "active_idle_ms": {k: now - t for k, t in self.active.items()}}

    def snapshot(self, reason):
        data = {**self.summary(), **resources(), "reason": reason, "workers": {}}
        path = self.directory / (reason + ".json")
        # Preserve the last known state even if the VM cannot service an attach request.
        write(path, json.dumps(data, indent=2))
        for key, pid in workers(self.daemon):
            try:
                dump = subprocess.run(["jcmd", pid, "Thread.print"], capture_output=True,
                                      timeout=5, check=True).stdout.decode(errors="replace")
                data["workers"][key] = thread_summary(dump) or "no thread states"
            except (OSError, subprocess.SubprocessError):
                data["workers"][key] = "attach unavailable"
            write(path, json.dumps(data, indent=2))
        print(f"saved {reason} snapshot for {len(data['workers'])} worker(s)", flush=True)

    def refresh(self, stream):
        changed = False
        while True:
            pos = stream.tell()
            line = stream.readline()
            if not line.endswith("\n"):
                stream.seek(pos)
                break
            self.event(line)
            changed = True
        if changed:
            write(self.directory / "partial.xml", ET.tostring(self.report, encoding="unicode"))
            sys.stdout.flush()


def monitor(command, directory, budget, idle=180, heartbeat=60):
    progress = Progress(directory)
    events = directory / "events.log"
    deadline = time.monotonic() + budget
    next_summary = time.monotonic() + heartbeat
    captured = False
    with events.open("x+", encoding="utf-8") as stream:
        env = dict(os.environ, RYNPACE_REGRESSION_EVENTS=str(events.resolve()))
        proc = subprocess.Popen(command, env=env, start_new_session=True)
        try:
            while True:
                code = proc.poll()
                progress.refresh(stream)
                now = time.monotonic()
                if code is not None:
                    print("final", progress.summary(), flush=True)
                    if not code and (not progress.expected or progress.active or
                                     progress.expected != progress.counts["SUCCESS"]):
                        print("Missing, skipped or incomplete regression results.", flush=True)
                        code = 1
                    if code:
                        progress.snapshot("failure")
                    return code
                if now >= deadline:
                    progress.snapshot("deadline")
                    print("Regression time budget exhausted. Stopping Gradle.", flush=True)
                    return 124
                if now >= next_summary:
                    print("progress", progress.summary(), flush=True)
                    next_summary = now + heartbeat
                if not captured and any(v >= idle * 1000 for v in progress.summary()["active_idle_ms"].values()):
                    progress.snapshot("slow-worker")
                    captured = True
                time.sleep(0.5)
        finally:
            if proc.poll() is None:
                os.killpg(proc.pid, signal.SIGTERM)
                try:
                    proc.wait(timeout=10)
                except subprocess.TimeoutExpired:
                    os.killpg(proc.pid, signal.SIGKILL)
                    proc.wait()


if __name__ == "__main__":
    # Budget includes checkout, cache restoration and SDK setup. Leave time for upload.
    started = int(os.environ.get("RYNPACE_JOB_START", time.time()))
    setup = int(os.environ.get("RYNPACE_SETUP_SECONDS", "0"))
    if "RYNPACE_DIAGNOSTICS" in os.environ:
        directory = Path(os.environ["RYNPACE_DIAGNOSTICS"])
        directory.mkdir(mode=0o700)
    else:
        directory = Path(tempfile.mkdtemp(prefix="regression-"))
    gradle = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle"))
    robolectric = Path(os.environ.get("ROBOLECTRIC_JARS", Path.home() / ".m2/repository/org/robolectric"))
    prep = {"checkout_cache_sdk_seconds": setup, "cache_hit": os.environ.get("RYNPACE_CACHE_HIT") == "true",
            "gradle_modules_present": (gradle / "caches/modules-2/files-2.1").is_dir(),
            "robolectric_jars_present": any(robolectric.rglob("*.jar"))}
    print("dependency preparation", prep, flush=True)
    print(f"Diagnostics in {directory}", flush=True)
    write(directory / "setup.json", json.dumps(prep))
    # A timeout here is a hosted runner constraint. Leave local runs unbounded.
    budget = float("inf")
    if "RYNPACE_JOB_START" in os.environ:
        budget = max(0, min(28 * 60, 29 * 60 - (time.time() - started)))
    sys.exit(monitor(sys.argv[1:], directory, budget))
