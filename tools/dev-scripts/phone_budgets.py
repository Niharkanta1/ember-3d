"""Holds what phone-budgets.sh and phone-fps.sh collected against F3-117's and F3-131's limits.

With a second argument it is one run, which need not reach a goal. Reads the demo's results from the standard input
and the display's times from the file named first.
"""
import os
import re
import sys

ONE = len(sys.argv) > 2
LEVELS = 1 if ONE else 3
MEDIAN = 16.8   # milliseconds
LONG = 20.0
LATE = float(os.environ.get("EMBER_LATE", "1"))   # per cent of the pictures

pictures = set()
with open(sys.argv[1], encoding="utf-8", errors="replace") as file:
    for line in file:
        times = line.split()
        if len(times) == 3 and all(t.isdigit() for t in times) and 0 < int(times[1]) < 2 ** 63 - 1:
            pictures.add(int(times[1]))
pictures = sorted(pictures)

windows, lines = {}, []
told = sys.stdin.read().splitlines()
if ONE and "done" in told and not any("median" in line for line in told):   # a run that measures nothing
    print("\n".join(told))
    sys.exit(0)
for line in told:
    window = re.match(r"window (\S+) (\d+) (\d+)", line)
    if window:
        windows[window[1]] = int(window[2]), int(window[3])
    elif "median" in line:
        lines.append(line)

if ONE:
    LEVELS = max(1, len(lines))   # a long run says one for each minute
good = len(lines) == LEVELS
for line in lines:
    begin, end = windows[line.split(":")[0]]
    times = [t for t in pictures if begin <= t <= end]
    gaps = sorted((b - a) / 1e6 for a, b in zip(times, times[1:]))
    if len(gaps) < (end - begin) / 1e9 * 30:
        print(f"MISSED  {line}\n        display: only {len(gaps)} pictures seen, too few to judge")
        good = False
        continue
    late = sum(g > LONG for g in gaps)
    median = gaps[len(gaps) // 2]
    held = median <= MEDIAN and late * 100 / len(gaps) <= LATE and (ONE or "played to its goal" in line)
    good &= held
    print(f"{'ok    ' if held else 'MISSED'}  {line}\n        display: median {median:.1f} ms, "
          f"{late} of {len(gaps)} pictures ({late * 100 / len(gaps):.2f}%) took over {LONG:.0f} ms, "
          f"longest {gaps[-1]:.1f} ms")
if ONE and "done" not in told:
    print("MISSED  the run did not come to its end")
    good = False
if len(lines) != LEVELS:
    print(f"MISSED  only {len(lines)} of {LEVELS} levels")
sys.exit(0 if good else 1)
