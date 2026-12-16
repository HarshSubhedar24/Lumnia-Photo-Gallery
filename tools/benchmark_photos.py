"""Capture or summarize a repeatable Lumina Photos scroll on a connected Android phone."""

import argparse
import collections
import json
import math
import pathlib
import re
import statistics
import subprocess
import time


CONFIG = """
buffers { size_kb: 32768 fill_policy: RING_BUFFER }
data_sources { config { name: "android.surfaceflinger.frametimeline" } }
duration_ms: 26000
"""
PACKAGE = "com.lumina.gallery"
REMOTE = "/data/misc/perfetto-traces/lumina-photos.perfetto-trace"


def capture(adb, prefix):
    def call(*args, stdin=None):
        return subprocess.run([adb, *args], input=stdin, encoding="utf-8", capture_output=True, check=True).stdout

    call("shell", "am", "force-stop", PACKAGE)
    call("shell", "am", "start", "-W", "-n", f"{PACKAGE}/.MainActivity")
    time.sleep(4)
    display_before = call("shell", "dumpsys", "display")
    dimensions = re.findall(r"(\d+)x(\d+)", call("shell", "wm", "size"))[-1]
    width, height = map(int, dimensions)
    x, top, bottom = width // 2, height * 32 // 100, height * 77 // 100
    call("shell", "perfetto", "--background-wait", "--txt", "-c", "-", "-o", REMOTE, stdin=CONFIG)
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
    result = call("shell", "sh", "-s", stdin=script)
    prefix.with_suffix(".windows.txt").write_text(result, encoding="utf-8")
    summary = [line.strip()[:940] for line in display_before.splitlines() if 'DisplayDeviceInfo{"Built-in Screen"' in line]
    prefix.with_suffix(".display.txt").write_text("\n".join(summary), encoding="utf-8")
    time.sleep(max(0, 27 - (time.monotonic() - start)))
    call("pull", REMOTE, str(prefix.with_suffix(".perfetto-trace")))
    call("shell", "rm", "-f", REMOTE)


def summarize(prefix, trace_processor):
    from perfetto.trace_processor import TraceProcessor, TraceProcessorConfig

    phases = collections.defaultdict(list)
    timestamps = {}
    display = []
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
        # Use expected and actual app deadlines, independent of physical display mode.
        frames = list(trace.query(f"""
            SELECT a.ts, e.ts AS expected_start, a.ts + a.dur - e.ts - e.dur AS overrun,
                   a.jank_type, a.present_type
            FROM actual_frame_timeline_slice a
            JOIN expected_frame_timeline_slice e
              ON a.upid=e.upid AND a.surface_frame_token=e.surface_frame_token
            WHERE a.dur>0 AND e.dur>0 AND a.surface_frame_token>0
              AND a.layer_name LIKE '%{PACKAGE}/{PACKAGE}.MainActivity%'
            GROUP BY a.surface_frame_token, a.upid, a.layer_name
            ORDER BY a.ts
        """))

    result = {"display_samples": display}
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
    if not all(result.get(phase, {}).get("frames") for phase in ("scroll", "fling")):
        raise SystemExit("No matched app frames in a measured phase. Check that Photos is visible and the trace is complete.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("prefix", type=pathlib.Path, help="Output path prefix, such as tmp/photos-before")
    parser.add_argument("--adb", default="adb")
    parser.add_argument("--summarize", action="store_true", help="Analyze an existing capture instead of using the phone")
    parser.add_argument("--trace-processor", type=pathlib.Path, help="Use a local trace processor executable")
    arguments = parser.parse_args()
    arguments.prefix.parent.mkdir(parents=True, exist_ok=True)
    if arguments.summarize:
        summarize(arguments.prefix, arguments.trace_processor)
    else:
        capture(arguments.adb, arguments.prefix)
