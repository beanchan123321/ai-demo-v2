"""Mirror repo skills into Codex default scan path (.agents/skills) as plain files."""
from __future__ import annotations

import json
import shutil
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / ".agent/skills"
DST = ROOT / ".agents/skills"


def main() -> int:
    if not SRC.is_dir():
        print(json.dumps({"status": "FAIL", "reason": "missing .agent/skills"}))
        return 1
    copied = []
    DST.mkdir(parents=True, exist_ok=True)
    for skill_dir in sorted(SRC.iterdir()):
        if not skill_dir.is_dir() or skill_dir.name.startswith("_"):
            continue
        target = DST / skill_dir.name
        if target.exists():
            shutil.rmtree(target)
        shutil.copytree(skill_dir, target)
        copied.append(skill_dir.name)
    print(json.dumps({"status": "OK", "skills": copied, "target": ".agents/skills"}))
    return 0


if __name__ == "__main__":
    sys.exit(main())
