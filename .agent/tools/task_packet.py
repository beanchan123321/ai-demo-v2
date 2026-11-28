"""Validate task handoffs and optional parallel directory ownership."""
from __future__ import annotations

import argparse
import json
from pathlib import Path

from agent_core import ROOT, conflicts, validate_packet


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("packets", nargs="+", type=Path)
    parser.add_argument("--parallel", action="store_true")
    args = parser.parse_args()
    packets = []
    failures = []
    for filename in args.packets:
        try:
            packet = json.loads(filename.read_text(encoding="utf-8-sig"))
            issues = validate_packet(packet, ROOT)
            packets.append(packet)
            failures.extend(f"{filename}: {issue}" for issue in issues)
        except (OSError, ValueError, KeyError, TypeError) as exc:
            failures.append(f"{filename}: {exc}")
    if args.parallel:
        failures.extend(conflicts(packets))
    print(json.dumps({"status": "FAIL" if failures else "PASS", "packets": len(packets),
                      "errors": failures}, ensure_ascii=False, indent=2))
    return 1 if failures else 0


if __name__ == "__main__":
    raise SystemExit(main())
