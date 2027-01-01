"""Holds the pictures phone-world.sh saw on the display against F3-176's limits: 2% over 20 ms, none over 33.4 ms.

Usage: phone_world.py <pictures> <log of the round>
"""
import re
import sys

pictures = set()
for line in open(sys.argv[1], encoding="utf-8", errors="replace"):
    times = line.split()
    if len(times) == 3 and all(t.isdigit() for t in times) and 0 < int(times[1]) < 2 ** 63 - 1:
        pictures.add(int(times[1]))
window = re.search(r"window walk (\d+) (\d+)", open(sys.argv[2], encoding="utf-8", errors="replace").read())
begin, end = int(window[1]), int(window[2])
seen = sorted(t for t in pictures if begin <= t <= end)
gaps = [(b - a) / 1e6 for a, b in zip(seen, seen[1:])]
if len(gaps) < (end - begin) / 1e9 * 30:
    sys.exit(f"  display: only {len(gaps)} pictures seen, too few to judge")
late, long = sum(g > 20 for g in gaps), [(g, b) for g, b in zip(gaps, seen[1:]) if g > 34]
print(f"  display: {len(gaps)} pictures, over 20 ms {late} ({late * 100 / len(gaps):.2f}%), "
      f"over 33.4 ms {len(long)} {[f'{g:.0f} ms at {(b - begin) / 1e9:.1f} s' for g, b in long[:12]]}")
