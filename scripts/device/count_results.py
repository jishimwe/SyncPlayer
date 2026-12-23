"""Sums JUnit XML files into one line and names the failures. Exits 1 if anything failed or nothing ran."""

import sys
import xml.etree.ElementTree as ElementTree

ran = skipped = 0
failures = []
for path in sys.argv[1:]:
    for case in ElementTree.parse(path).iter("testcase"):
        ran += 1
        if case.find("skipped") is not None:
            skipped += 1
        elif case.find("failure") is not None or case.find("error") is not None:
            failures.append(f"{case.get('classname', '').rsplit('.', 1)[-1]}: {case.get('name')}")
print(f"Instrumented: {ran} tests, {len(failures)} failing, {skipped} skipped")
for failure in failures[:30]:
    print(f"  - {failure}")
sys.exit(1 if failures or not ran else 0)
