#!/usr/bin/env python3
"""Read-only OrbisCam timing audit. Requires ffprobe. Never prints location or media."""
import argparse
import csv
import json
import math
from pathlib import Path
import statistics
import subprocess


def audit(folder):
    meta = json.loads((folder / "session_meta.json").read_text())
    video = json.loads(subprocess.check_output([
        "ffprobe", "-v", "error", "-show_entries",
        "stream=codec_type,width,height,duration,nb_frames:packet=pts_time,stream_index",
        "-of", "json", str(folder / "video.mp4")
    ]))
    streams = video["streams"]
    index = next(i for i, s in enumerate(streams) if s["codec_type"] == "video")
    pts = sorted(round(float(p["pts_time"])*1e6) for p in video["packets"] if p["stream_index"] == index)
    print(folder.name, streams, "camera clock", meta.get("camera_clock"))
    errors = []
    if not pts:
        errors.append("empty video")
    for key in ("accel", "gyro", "frame_timestamps", "video_pts"):
        if not (folder / (key+".csv")).exists():
            errors.append("missing "+key)
    for path in sorted(folder.glob("*.csv")):
        with path.open() as f:
            rows = list(csv.DictReader(f))
        encoded = path.stem == "video_pts"
        stamps = [int(r["timestamp_us" if encoded else "timestamp_ns"]) for r in rows]
        if encoded:
            stamps.sort()
            if len(pts) != len(stamps) or any(abs(a-b)>1 for a,b in zip(pts, stamps)):
                errors.append("MP4 timeline mismatch")
        if path.stem == "frame_timestamps":
            print("  modes", {k: sorted({r[k] for r in rows}) for k in ("ois_mode","eis_mode","focal_mm")})
            if not rows or len(rows) != meta.get("camera_result_count"):
                errors.append("Camera2 count mismatch")
        if path.stem in ("accel", "gyro", "accel_raw", "gyro_raw", "mag", "rotation", "game_rotation", "pressure"):
            if not rows or any(not v or not math.isfinite(float(v)) for r in rows for v in r.values()):
                errors.append("missing or nonfinite "+path.stem)
            elif any(abs((int(r["timestamp_ns"])-meta["start_elapsed_realtime_ns"])/1e9-float(r["elapsed_s"]))>.0001 for r in rows):
                errors.append("elapsed time mismatch "+path.stem)
        gaps = [(b-a)/(1e3 if encoded else 1e6) for a,b in zip(stamps, stamps[1:])]
        if not gaps:
            print(path.stem, len(rows), "samples")
            continue
        if min(gaps)<=0:
            errors.append("non-increasing "+path.stem)
        rate = len(gaps)*1000/sum(gaps) if sum(gaps)>0 else 0
        cutoff = 2.5*statistics.median(gaps)
        print(f"{path.stem:18} {len(rows):6} {rate:6.1f} Hz  max {max(gaps):7.2f} ms  gaps >2.5x median {sum(d>cutoff for d in gaps)}")
    print("Issues:", errors)
    return bool(errors)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("folders", type=Path, nargs="+")
    failed = False
    for folder in parser.parse_args().folders:
        try:
            failed |= audit(folder)
        except (OSError, ValueError, KeyError, TypeError, StopIteration, subprocess.CalledProcessError) as exc:
            print(folder.name, "Unreadable session or missing ffprobe:", type(exc).__name__)
            failed = True
    raise SystemExit(int(failed))
