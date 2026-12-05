#!/usr/bin/env python3
"""Print a Markdown coverage table from JaCoCo XML reports (used for the GitHub Actions job summary)."""
import sys
import xml.etree.ElementTree as ET
from pathlib import Path


def pct(counter):
    if counter is None:
        return "-"
    covered, missed = int(counter.get("covered")), int(counter.get("missed"))
    total = covered + missed
    return f"{100 * covered / total:.1f}% ({covered}/{total})" if total else "-"


print("### Test coverage (JaCoCo)\n")
print("| Report | Instructions | Branches | Lines |")
print("|---|---|---|---|")
for path in sorted(Path(".").glob(sys.argv[1] if len(sys.argv) > 1 else "**/build/reports/jacoco/**/*.xml")):
    root = ET.parse(path).getroot()
    counters = {c.get("type"): c for c in root.findall("counter")}
    name = path.parts[0] if len(path.parts) > 4 else root.get("name", str(path))
    print(f"| {name} | {pct(counters.get('INSTRUCTION'))} | {pct(counters.get('BRANCH'))} | {pct(counters.get('LINE'))} |")
