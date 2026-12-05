#!/usr/bin/env python3
"""意图判定评测命令。

设计约束：脚本只做机械动作（读用例、发请求、打印报告、落盘）。问句与期望值一律来自
cases.json，脚本里不出现业务字面量；判定本身由服务端线上同一个
AgentQueryRewriteService 执行，保证评测与线上同源。

用法：
    $env:AIDEMO_INTERNAL_TOKEN = "<内部令牌>"       # 只放环境变量，不入库
    py -3 quality/agent-intent-eval/run_intent_eval.py
    py -3 quality/agent-intent-eval/run_intent_eval.py --model-alias intent-fast --model-alias intent-backup
    py -3 quality/agent-intent-eval/run_intent_eval.py --cases other.json --min-accuracy 0.9

退出码：0 达到准确率门槛；1 未达到；2 配置/连接错误。
"""
from __future__ import annotations

import argparse
import json
import os
import sys
import time
import urllib.error
import urllib.request
from datetime import datetime
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
ARTIFACT_DIR = ROOT / ".artifacts" / "agent-intent-eval"


def post_json(url: str, body: dict, headers: dict[str, str], timeout: int) -> dict:
    data = json.dumps(body, ensure_ascii=False).encode("utf-8")
    req = urllib.request.Request(url, data=data, headers=headers, method="POST")
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        return json.loads(resp.read().decode("utf-8"))


def load_cases(path: Path) -> list[dict]:
    payload = json.loads(path.read_text(encoding="utf-8"))
    cases = payload.get("cases") if isinstance(payload, dict) else payload
    if not isinstance(cases, list) or not cases:
        raise SystemExit(f"用例文件为空或格式不对: {path}")
    return cases


def unwrap(payload: dict) -> dict:
    """兼容 Result<T> 包装：{code,data} 或裸对象。"""
    if isinstance(payload, dict) and "data" in payload and isinstance(payload["data"], dict):
        return payload["data"]
    return payload


def print_report(report: dict, model_aliases: list[str]) -> None:
    aliases = ", ".join(report.get("modelAliases") or model_aliases) or "(服务端配置)"
    print(f"模型别名: {aliases}")
    print(f"用例: {report.get('total', 0)}  通过: {report.get('passed', 0)}  准确率: {report.get('accuracy', 0)}%")

    by_intent = report.get("byExpectedIntent") or {}
    if by_intent:
        print("\n按期望意图分布:")
        for intent, count in by_intent.items():
            print(f"  {intent}: {count}")

    confusion = report.get("confusion") or []
    if confusion:
        print("\n混淆矩阵 (期望 -> 实际):")
        for row in confusion:
            print(f"  {row.get('expected')} -> {row.get('actual')}: {row.get('count')}")

    failures = report.get("failures") or []
    if failures:
        print("\n失败明细:")
        for item in failures:
            reasons = ", ".join(item.get("reasons") or [])
            print(f"  [{item.get('id')}] {item.get('question')}")
            print(f"      期望 {item.get('expectedIntent')} / 实际 {item.get('actualIntent')}"
                  f" / confidence={item.get('confidence')} / ambiguous={item.get('ambiguous')}")
            print(f"      原因: {reasons}")
            print(f"      重写: {item.get('rewrittenQuery')}")
    else:
        print("\n无失败用例。")


def main() -> int:
    parser = argparse.ArgumentParser(description="意图判定评测")
    parser.add_argument("--cases", default=str(HERE / "cases.json"), help="用例文件路径")
    parser.add_argument("--base-url", default=os.environ.get("AGENT_BASE_URL", "http://127.0.0.1:19095"))
    parser.add_argument("--model-alias", action="append", dest="model_aliases",
                        help="待评测的模型别名，可重复；不传则用服务端配置的降级链")
    parser.add_argument("--min-accuracy", type=float, default=0.8, help="通过门槛（0~1）")
    parser.add_argument("--timeout", type=int, default=600, help="单次请求超时秒数")
    args = parser.parse_args()

    token = os.environ.get("AIDEMO_INTERNAL_TOKEN", "").strip()
    if not token:
        raise SystemExit("缺少环境变量 AIDEMO_INTERNAL_TOKEN（不在仓库保存凭据）")

    cases = load_cases(Path(args.cases))
    headers = {
        "X-Internal-Token": token,
        "Content-Type": "application/json",
        "Accept": "application/json",
    }
    body = {"cases": cases}
    if args.model_aliases:
        body["modelAliases"] = args.model_aliases

    url = args.base_url.rstrip("/") + "/internal/agent/intent-eval/run"
    started = time.time()
    try:
        payload = post_json(url, body, headers, args.timeout)
    except urllib.error.HTTPError as exc:
        detail = exc.read().decode("utf-8", errors="replace")[:500]
        print(f"请求失败 HTTP {exc.code}: {detail}", file=sys.stderr)
        return 2
    except (urllib.error.URLError, TimeoutError) as exc:
        print(f"无法连接 {url}: {exc}", file=sys.stderr)
        return 2
    elapsed = round(time.time() - started, 2)

    report = unwrap(payload)
    print_report(report, args.model_aliases or [])
    print(f"\n耗时: {elapsed}s")

    ARTIFACT_DIR.mkdir(parents=True, exist_ok=True)
    stamp = datetime.now().strftime("%Y%m%d-%H%M%S")
    artifact = ARTIFACT_DIR / f"intent-eval-{stamp}.json"
    artifact.write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
    print(f"报告: {artifact}")

    accuracy = float(report.get("accuracy", 0)) / 100.0
    if accuracy < args.min_accuracy:
        print(f"未达到门槛 {args.min_accuracy:.0%}，当前 {accuracy:.0%}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
