"""Capture startup, Photos or Videos flings, Search, or a disposable Trash operation."""

import argparse
import collections
import json
import math
import pathlib
import re
import statistics
import subprocess
import time
import xml.etree.ElementTree as ET


CONFIG = """
buffers { size_kb: 32768 fill_policy: RING_BUFFER }
data_sources { config { name: "android.surfaceflinger.frametimeline" } }
data_sources { config { name: "linux.ftrace" ftrace_config { atrace_apps: "PACKAGE_NAME" } } }
duration_ms: DURATION
"""
PACKAGE = "com.lumina.gallery"
REMOTE = "/data/misc/perfetto-traces/lumina-photos.perfetto-trace"


def capture(adb, prefix, scenario, package, query, fixture):
    def call(*args, stdin=None):
        return subprocess.run([adb, *args], input=stdin, encoding="utf-8", capture_output=True, check=True).stdout

    def tap_node(*, text=None, node_class=None):
        for _ in range(3):
            dump = call("shell", "uiautomator", "dump", "/data/local/tmp/lumina-benchmark.xml")
            if "dumped" not in dump.lower():
                continue
            root = ET.fromstring(call("exec-out", "cat", "/data/local/tmp/lumina-benchmark.xml"))
            for node in root.iter("node"):
                if ((text is None or text in (node.get("text"), node.get("content-desc"))) and
                        (node_class is None or node.get("class") == node_class)):
                    left, top, right, bottom = map(int, re.findall(r"\d+", node.get("bounds", "")))
                    call("shell", "input", "tap", str((left + right) // 2), str((top + bottom) // 2))
                    return
        raise RuntimeError(f"Could not find {text or node_class} in Lumina. Check that the phone is unlocked.")

    if not fixture:
        call("shell", "am", "force-stop", package)
    if scenario != "startup" and not fixture:
        call("shell", "am", "start", "-W", "-n", f"{package}/com.lumina.gallery.MainActivity")
        time.sleep(4)
    if scenario == "videos":
        tap_node(text="Videos")
        time.sleep(1)
    elif scenario == "search":
        tap_node(text="Search")
        tap_node(node_class="android.widget.EditText")
        time.sleep(2)
    display_before = call("shell", "dumpsys", "display")
    dimensions = re.findall(r"(\d+)x(\d+)", call("shell", "wm", "size"))[-1]
    width, height = map(int, dimensions)
    x, top, bottom = width // 2, height * 32 // 100, height * 77 // 100
    duration = 100 if fixture else 32 if scenario == "trash" else 14 if scenario in ("startup", "search") else 26
    config = CONFIG.replace("PACKAGE_NAME", package).replace("DURATION", str(duration * 1000))
    call("shell", "perfetto", "--background-wait", "--txt", "-c", "-", "-o", REMOTE, stdin=config)
    start = time.monotonic()
    # Timestamp on the phone's boot clock, independently of USB or wireless latency.
    script = f"""
stamp() {{ read -r uptime rest < /proc/uptime; echo "$1 $uptime"; }}
for pass in 1 2 3; do
  stamp scroll_start
  input swipe {x} {bottom} {x} {top} 650 &
  swipe=$!
  sleep 0.28
  dumpsys display | grep -m 1 'DisplayDeviceInfo.*Built-in Screen' | cut -c 1-940
  wait "$swipe"
  stamp scroll_end
  sleep 0.35
  stamp fling_start
  input swipe {x} {bottom} {x} {top} 110
  stamp fling_release
  sleep 0.75
  stamp fling_end
  input swipe {x} {top} {x} {bottom} 180
  sleep 0.65
done
"""
    result = ""
    device_tests = None
    if scenario in ("photos", "videos"):
        result = call("shell", "sh", "-s", stdin=script)
    elif scenario == "startup":
        result = call("shell", "am", "start", "-W", "-n", f"{package}/com.lumina.gallery.MainActivity")
        prefix.with_suffix(".launch.txt").write_text(result, encoding="utf-8")
    elif scenario == "search":
        call("shell", "input", "text", query.replace(" ", "%s"))
    elif fixture:
        helper = pathlib.Path(__file__).resolve().parent.parent / "test-device.ps1"
        device_tests = subprocess.run(
            ["powershell.exe", "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", str(helper), "-IncludeUi", "-AdbPath", adb],
            encoding="utf-8", errors="replace", capture_output=True,
        )
        prefix.with_suffix(".device-tests.txt").write_text(device_tests.stdout + device_tests.stderr, encoding="utf-8")
    else:
        print("Recording now. Move one disposable test item to Trash and approve Android's prompt.", flush=True)
    prefix.with_suffix(".scenario.txt").write_text(f"{scenario}\n{package}", encoding="utf-8")
    prefix.with_suffix(".windows.txt").write_text(result, encoding="utf-8")
    summary = [line.strip()[:940] for line in display_before.splitlines() if 'DisplayDeviceInfo{"Built-in Screen"' in line]
    prefix.with_suffix(".display.txt").write_text("\n".join(summary), encoding="utf-8")
    time.sleep(max(0, duration + 1 - (time.monotonic() - start)))
    call("pull", REMOTE, str(prefix.with_suffix(".perfetto-trace")))
    call("shell", "rm", "-f", REMOTE)
    call("shell", "rm", "-f", "/data/local/tmp/lumina-benchmark.xml")
    if device_tests is not None and device_tests.returncode:
        raise SystemExit(f"QA test failed. See {prefix.with_suffix('.device-tests.txt')}.")


def summarize(prefix, trace_processor):
    from perfetto.trace_processor import TraceProcessor, TraceProcessorConfig

    phases = collections.defaultdict(list)
    timestamps = {}
    display = []
    scenario_file = prefix.with_suffix(".scenario.txt")
    scenario, package = scenario_file.read_text(encoding="utf-8").splitlines() if scenario_file.exists() else ("photos", PACKAGE)
    if not re.fullmatch(r"[A-Za-z0-9_.]+", package):
        raise ValueError("Invalid Android package name")
    for line in prefix.with_suffix(".windows.txt").read_text(encoding="utf-8").splitlines():
        match = re.fullmatch(r"(\w+) ([\d.]+)", line)
        if match:
            event, value = match.groups()
            timestamps[event] = int(float(value) * 1e9)
            if event == "scroll_end":
                phases["scroll"].append((timestamps["scroll_start"] + 150_000_000, timestamps[event] - 25_000_000))
            if event == "fling_end":
                phases["fling"].append((timestamps["fling_release"], timestamps[event]))
        else:
            mode = re.search(r"modeId (\d+), renderFrameRate ([\d.]+)", line)
            if mode:
                active_mode, render_rate = mode.groups()
                fps = re.search(r"\{id=" + active_mode + r", [^}]*\bfps=([\d.]+)", line)
                display.append({
                    "physical_mode_id": int(active_mode),
                    "physical_hz": float(fps[1]) if fps else None,
                    "display_render_hz": float(render_rate),
                })

    config = TraceProcessorConfig(bin_path=str(trace_processor.resolve())) if trace_processor else None
    with TraceProcessor(trace=str(prefix.with_suffix(".perfetto-trace")), config=config) as trace:
        milestones = list(trace.query("""
            SELECT name, dur / 1e6 AS ms FROM slice
            WHERE name IN ('Lumina:startup grid', 'Lumina:search results', 'Lumina:trash to grid')
              AND dur > 0 ORDER BY ts
        """))
        # Use expected and actual app deadlines, independent of physical display mode.
        frames = list(trace.query(f"""
            SELECT a.ts, e.ts AS expected_start, a.ts + a.dur - e.ts - e.dur AS overrun,
                   a.jank_type, a.present_type
            FROM actual_frame_timeline_slice a
            JOIN expected_frame_timeline_slice e
              ON a.upid=e.upid AND a.surface_frame_token=e.surface_frame_token
            WHERE a.dur>0 AND e.dur>0 AND a.surface_frame_token>0
              AND a.layer_name LIKE '%{package}/com.lumina.gallery.MainActivity%'
            GROUP BY a.surface_frame_token, a.upid, a.layer_name
            ORDER BY a.ts
        """))

    result = {"scenario": scenario, "display_samples": display}
    marker = {"startup": "Lumina:startup grid", "search": "Lumina:search results", "trash": "Lumina:trash to grid"}.get(scenario)
    if marker:
        durations = [round(row.ms, 3) for row in milestones if row.name == marker]
        result["last_result_latency_ms"] = durations[-1] if durations else None
        if scenario == "startup":
            launch = prefix.with_suffix(".launch.txt").read_text(encoding="utf-8")
            result["android_am_total_time_ms"] = int(match[1]) if (match := re.search(r"TotalTime:\s*(\d+)", launch)) else None
    for phase, windows in phases.items():
        samples = [[frame for frame in frames if start <= frame.ts < end] for start, end in windows]
        selected = [frame for sample in samples for frame in sample]
        overruns = sorted(frame.overrun / 1e6 for frame in selected)
        intervals = []
        for sample in samples:
            scheduled = sorted({frame.expected_start for frame in sample})
            intervals.extend((end - start) / 1e6 for start, end in zip(scheduled, scheduled[1:]))
        result[phase] = {
            "frames": len(selected),
            "median_scheduled_frame_interval_ms": round(statistics.median(intervals), 3) if intervals else None,
            "p95_overrun_ms": round(overruns[math.ceil(len(overruns) * .95) - 1], 3) if overruns else None,
            "missed_deadline_pct": round(100 * sum(frame.overrun > 0 for frame in selected) / len(selected), 2) if selected else None,
            "jank_types": dict(collections.Counter(frame.jank_type for frame in selected)),
            "presentation": dict(collections.Counter(frame.present_type for frame in selected)),
        }
    print(json.dumps(result, indent=2))
    if marker and result["last_result_latency_ms"] is None:
        raise SystemExit("No completed Lumina marker. Verify the workload and ensure the build exposes app tracing.")
    if not marker and not all(result.get(phase, {}).get("frames") for phase in ("scroll", "fling")):
        raise SystemExit("No matched app frames in a measured phase. Check that Photos is visible and the trace is complete.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("prefix", type=pathlib.Path, help="Output path prefix, such as tmp/photos-before")
    parser.add_argument("--adb", default="adb")
    parser.add_argument("--summarize", action="store_true", help="Analyze an existing capture instead of using the phone")
    parser.add_argument("--trace-processor", type=pathlib.Path, help="Use a local trace processor executable")
    parser.add_argument("--scenario", choices=("photos", "videos", "startup", "search", "trash"), default="photos")
    parser.add_argument("--package", choices=(PACKAGE, PACKAGE + ".qa"), default=PACKAGE)
    parser.add_argument("--query", default="Camera", help="Search benchmark query containing letters, numbers, spaces, periods, or hyphens")
    parser.add_argument("--fixture", action="store_true", help="Use the Windows QA suite's generated media for the Trash scenario")
    arguments = parser.parse_args()
    arguments.prefix.parent.mkdir(parents=True, exist_ok=True)
    if arguments.summarize:
        summarize(arguments.prefix, arguments.trace_processor)
    else:
        if arguments.fixture and (arguments.scenario != "trash" or arguments.package != PACKAGE + ".qa"):
            parser.error("--fixture requires --scenario trash --package com.lumina.gallery.qa")
        if arguments.scenario == "search" and not re.fullmatch(r"[A-Za-z0-9 .-]+", arguments.query):
            parser.error("Use letters, numbers, spaces, periods, or hyphens in --query")
        capture(arguments.adb, arguments.prefix, arguments.scenario, arguments.package, arguments.query, arguments.fixture)
