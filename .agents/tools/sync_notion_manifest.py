#!/usr/bin/env python3
"""Notion 同步清单检查工具。

读取 docs/notes/notion-sync/files.json，对 status 为 synced 的条目比较仓库文件
mtime 与 synced_at，输出待同步清单；帮助后续批次不欠账。

用法：
    py -3 .agents/tools/sync_notion_manifest.py            # 输出待同步项
    py -3 .agents/tools/sync_notion_manifest.py --all      # 输出全部条目状态

退出码：0 正常（有无待同步都算正常）；1 清单文件缺失或 JSON 损坏。
"""
from __future__ import annotations

import json
import sys
from datetime import datetime, timezone
from pathlib import Path

REPO = Path(__file__).resolve().parents[2]
MANIFEST = REPO / "docs/notes/notion-sync/files.json"


def parse_ts(value: str) -> float:
    return datetime.fromisoformat(value).timestamp()


def main() -> int:
    if not MANIFEST.exists():
        print(json.dumps({"status": "MISSING", "manifest": str(MANIFEST)}, ensure_ascii=False))
        return 1
    try:
        entries = json.loads(MANIFEST.read_text(encoding="utf-8"))
    except json.JSONDecodeError as exc:
        print(json.dumps({"status": "BROKEN", "error": str(exc)}, ensure_ascii=False))
        return 1
    now = datetime.now(timezone.utc).isoformat()
    pending: list[dict] = []
    rows = []
    for entry in entries:
        repo_path = REPO / entry["repo"]
        synced_at = entry.get("synced_at")
        state = entry.get("status", "unknown")
        detail = {"repo": entry["repo"], "notion": entry.get("notion"), "status": state}
        if not repo_path.exists():
            detail["check"] = "FILE_MISSING"
            pending.append(detail)
        elif state == "synced" and synced_at:
            if repo_path.stat().st_mtime > parse_ts(synced_at):
                detail["check"] = "PENDING"
                pending.append(detail)
            else:
                detail["check"] = "OK"
        else:
            detail["check"] = "NOT_SYNCED"
            pending.append(detail)
        rows.append(detail)
    print(json.dumps({"checked_at": now, "total": len(rows), "pending": pending}, ensure_ascii=False))
    return 0


if __name__ == "__main__":
    sys.exit(main())
