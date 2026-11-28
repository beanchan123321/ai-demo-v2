"""Route audit: verify every deliverable maps to exactly one owning unit.

Stdlib only; no shell execution, no Git writes. Paths use POSIX separators.
Exit codes: 0 = all files MAPPED with recorded exceptions, 1 = violations,
2 = bad input.
"""
from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path, PurePosixPath

from agent_core import ROOT, load_registry, matches

COORDINATION_ROLES = {"main_orchestrator", "acceptance"}


def normalize(path: str) -> str:
    return path.strip().lstrip("\ufeff").replace("\\", "/")


def classify(path: str, roles: dict) -> tuple[str, list[str]]:
    owners = [rid for rid, role in roles.items()
              if any(matches(path, pattern) for pattern in role.get("write", []))]
    if not owners:
        return "UNROUTED", []
    # Maven failsafe convention: *IT.java are integration tests owned by
    # ai_test_engineer even when an implementation unit's write domain
    # (e.g. api/**) also covers the path.
    if len(owners) > 1 and PurePosixPath(path).name.endswith("IT.java") \
            and "ai_test_engineer" in owners:
        return "MAPPED", ["ai_test_engineer"]
    business = [rid for rid in owners if rid not in COORDINATION_ROLES]
    if len(business) == 1:
        return "MAPPED", business
    if not business:
        return "MAPPED", owners[:1]
    return "MULTI", owners


def main() -> int:
    parser = argparse.ArgumentParser(description="Deliverable routing audit")
    parser.add_argument("--files", help="JSON file containing an array of deliverable paths")
    parser.add_argument("--executed-by", default="main_orchestrator",
                        help="unit id that actually produced the deliverables")
    parser.add_argument("--self-done", action="append", default=[],
                        help="deliverable executed by main_orchestrator despite foreign ownership; repeatable")
    args = parser.parse_args()

    if args.files:
        try:
            data = json.loads(Path(args.files).read_text(encoding="utf-8-sig"))
        except json.JSONDecodeError as exc:
            print("route-audit: --files must contain valid JSON (an array of paths): " + str(exc),
                  file=sys.stderr)
            return 2
        if not isinstance(data, list):
            print("route-audit: --files must contain a JSON array of paths", file=sys.stderr)
            return 2
        files = [normalize(str(item)) for item in data]
    else:
        files = [normalize(line) for line in sys.stdin.read().splitlines() if line.strip()]
    if not files:
        print("route-audit: no deliverable paths provided", file=sys.stderr)
        return 2

    registry = load_registry()
    roles = {role["id"]: role for role in registry["roles"]}
    self_done = [normalize(path) for path in args.self_done]
    results = []
    violations = 0
    for path in files:
        status, owners = classify(path, roles)
        note = ""
        if status == "UNROUTED":
            violations += 1
            note = "no registered unit owns this path; extend registry via standards change, not ad hoc"
        elif status == "MULTI":
            violations += 1
            note = "multiple business units own this path; split the deliverable or record an exception"
        elif owners[0] != args.executed_by:
            if args.executed_by == "main_orchestrator" and path in self_done:
                note = "SELF-DONE recorded exception; delivery record must carry reason and independent review"
            else:
                status = "SELF-DONE-UNRECORDED" if args.executed_by == "main_orchestrator" else "EXECUTOR-MISMATCH"
                violations += 1
                note = "executed_by " + args.executed_by + " does not own the path (owner: " + owners[0] + ")"
        results.append({"file": path, "status": status, "owners": owners,
                        "executed_by": args.executed_by, "note": note})

    report = {"tool": "route-audit", "files": len(files), "violations": violations, "results": results}
    out_dir = ROOT / ".artifacts/agent-system/route-audit"
    out_dir.mkdir(parents=True, exist_ok=True)
    (out_dir / "latest.json").write_text(
        json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(report, ensure_ascii=False))
    return 1 if violations else 0


if __name__ == "__main__":
    raise SystemExit(main())
