#!/usr/bin/env python3
"""Semgrep 增量门禁：存量入基线，新增/增量命中即失败。

v2 移植（ADV-127）：源 V1 scripts/quality/semgrep_gate.py；适配 DEFAULT_BASELINE
到 quality/security/。核心对比逻辑与 V1 一致：默认只统计 ERROR 级命中，
WARNING 仅入报告不计入门禁（--include-non-error 可放宽，仅诊断用）。

用法：
  py -3 quality/security/semgrep_gate.py --report .artifacts/gates/semgrep.json
  py -3 quality/security/semgrep_gate.py --report .artifacts/gates/semgrep.json --update-baseline

报告来源（semgrep CLI 可用时）：
  semgrep scan --config quality/security/semgrep.yml --metrics=off --json
    --output .artifacts/gates/semgrep.json
"""
from __future__ import annotations

import argparse
import collections
import json
import sys
from pathlib import Path

DEFAULT_BASELINE = Path("quality/security/semgrep-baseline.tsv")


def norm(path: str) -> str:
    return path.replace("\\", "/")


def load_report(path: Path, only_error: bool = True) -> collections.Counter[tuple[str, str]]:
    data = json.loads(path.read_text(encoding="utf-8"))
    counter: collections.Counter[tuple[str, str]] = collections.Counter()
    for finding in data.get("results", []):
        if only_error and finding.get("extra", {}).get("severity") != "ERROR":
            continue
        rule = finding.get("check_id", "")
        file = norm(finding.get("path", ""))
        counter[(rule, file)] += 1
    return counter


def load_baseline(path: Path) -> collections.Counter[tuple[str, str]]:
    counter: collections.Counter[tuple[str, str]] = collections.Counter()
    if not path.exists():
        return counter
    for line in path.read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if not line or line.startswith("#"):
            continue
        parts = line.split("\t")
        if len(parts) != 3:
            continue
        rule, file, count = parts
        counter[(rule, norm(file))] = int(count)
    return counter


def write_baseline(path: Path, counter: collections.Counter[tuple[str, str]]) -> None:
    lines = ["# check_id\tpath\tcount —— Semgrep 存量基线，新增命中阻断交付（调用见 quality/security/README.md）"]
    for (rule, file), count in sorted(counter.items()):
        lines.append(f"{rule}\t{file}\t{count}")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text("\n".join(lines) + "\n", encoding="utf-8")


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--report", required=True, type=Path)
    parser.add_argument("--baseline", type=Path, default=DEFAULT_BASELINE)
    parser.add_argument("--update-baseline", action="store_true")
    parser.add_argument("--include-non-error", action="store_true",
                        help="统计全部严重级别（默认只统计 ERROR，warning 仅入报告）")
    args = parser.parse_args()

    current = load_report(args.report, only_error=not args.include_non_error)
    if not current:
        print("semgrep: 无命中")
        return 0

    if args.update_baseline:
        write_baseline(args.baseline, current)
        print(f"semgrep: 基线已重建 -> {args.baseline} ({sum(current.values())} 条)")
        return 0

    baseline = load_baseline(args.baseline)
    regressions = []
    for key, count in sorted(current.items()):
        allowed = baseline.get(key, 0)
        if count > allowed:
            regressions.append((key, allowed, count))

    if regressions:
        print(f"semgrep: 发现 {sum(c - a for _, a, c in regressions)} 条新增命中（存量不挡路，增量必合规）:")
        for (rule, file), allowed, count in regressions:
            print(f"  FAIL {rule} {file} baseline={allowed} current={count}")
        print("修复后可执行 --update-baseline 重建基线（需在交付说明中给出理由）。")
        return 1

    print(f"semgrep: {sum(current.values())} 条命中均在基线内")
    return 0


if __name__ == "__main__":
    sys.exit(main())
