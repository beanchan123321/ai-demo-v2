#!/usr/bin/env python3
"""Agent 工作台基线回归。

设计约束：脚本只做机械动作（鉴权、发流、拼答案、按声明比对），
问句、期望值、目标地址一律来自 cases.json 与环境变量，不在本文件出现业务字面量。

用法：
    py -3 quality/agent-e2e/run_baseline.py
    py -3 quality/agent-e2e/run_baseline.py --cases other.json --only count-1203

退出码：0 全部通过；1 有用例失败；2 配置/连接错误。
"""
from __future__ import annotations

import argparse
import hashlib
import hmac
import json
import os
import re
import socket
import sys
import time
import urllib.error
import urllib.request
from datetime import datetime
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
ARTIFACT_DIR = ROOT / ".artifacts" / "agent-e2e"


def resolve(env_name: str, default: str | None, required: bool) -> str:
    value = os.environ.get(env_name) or default
    if required and not value:
        raise SystemExit(f"缺少必需的环境变量 {env_name}（不在仓库保存凭据）")
    return value or ""


def hmac_hex(payload: str, token: str) -> str:
    return hmac.new(token.encode("utf-8"), payload.encode("utf-8"), hashlib.sha256).hexdigest()


def auth_headers(user_id: str, tenant_id: str, token: str, token_header: str) -> dict[str, str]:
    ts = str(int(time.time()))
    return {
        token_header: token,
        "X-User-Id": user_id,
        "X-User-Ts": ts,
        "X-User-Sig": hmac_hex(f"{user_id}:{ts}", token),
        "X-Tenant-Id": tenant_id,
        "X-Tenant-Sig": hmac_hex(f"{user_id}:{tenant_id}:{ts}", token),
        "Content-Type": "application/json",
        "Accept": "text/event-stream",
    }


def post_json(url: str, body: dict, headers: dict[str, str], timeout: int) -> dict:
    data = json.dumps(body, ensure_ascii=False).encode("utf-8")
    json_headers = {**headers, "Accept": "application/json"}
    req = urllib.request.Request(url, data=data, headers=json_headers, method="POST")
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        return json.loads(resp.read().decode("utf-8"))


def stream_answer(url: str, body: dict, headers: dict[str, str], timeout: int) -> tuple[str, list[dict]]:
    """消费 SSE，返回 (最终答案, 事件列表)。答案来自 token 事件的 delta 累加。"""
    data = json.dumps(body, ensure_ascii=False).encode("utf-8")
    req = urllib.request.Request(url, data=data, headers=headers, method="POST")
    chunks: list[str] = []
    events: list[dict] = []
    event_name = ""
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        for raw in resp:
            line = raw.decode("utf-8", errors="replace").rstrip("\r\n")
            if not line:
                event_name = ""
                continue
            if line.startswith("event:"):
                event_name = line[len("event:"):].strip()
                continue
            if not line.startswith("data:"):
                continue
            payload = line[len("data:"):].strip()
            try:
                parsed = json.loads(payload)
            except json.JSONDecodeError:
                parsed = {"raw": payload}
            events.append({"event": event_name, "data": parsed})
            if event_name == "token":
                chunks.append(str(parsed.get("delta", "")))
            if event_name == "error":
                raise RuntimeError(parsed.get("message", "SSE error"))
            if event_name == "done":
                break
    return "".join(chunks), events


def evaluate(case: dict, answer: str) -> list[str]:
    expect = case.get("expect") or {}
    problems: list[str] = []
    for needle in expect.get("all", []):
        if needle not in answer:
            problems.append(f"缺少「{needle}」")
    for pattern in expect.get("regex", []):
        if not re.search(pattern, answer):
            problems.append(f"不匹配 /{pattern}/")
    for needle in expect.get("none", []):
        if needle in answer:
            problems.append(f"出现禁用词「{needle}」")
    for spec in expect.get("sumCheck", []):
        problems.extend(check_table_sum(answer, spec))
    return problems


def check_table_sum(answer: str, spec: dict) -> list[str]:
    """校验「明细行之和 == 声明的合计」，避免把易变的业务数字写死进用例。

    正则与阈值由 cases.json 声明，本函数只做通用算术比对。
    """
    rows = [int(value) for value in re.findall(spec["rowRegex"], answer)]
    totals = [int(value) for value in re.findall(spec["totalRegex"], answer)]
    if not rows:
        return ["未解析到明细行"]
    if not totals:
        return ["未解析到合计值"]
    if sum(rows) != totals[0]:
        return [f"明细之和 {sum(rows)} 与合计 {totals[0]} 不一致"]
    return []


def resolve_agent_id(base_url: str, agent_code: str, headers: dict[str, str], timeout: int) -> int:
    result = post_json(f"{base_url}/api/agent/agents/list", {}, headers, timeout)
    rows = result.get("data") or []
    if isinstance(rows, dict):
        rows = rows.get("records") or rows.get("list") or []
    for row in rows:
        if str(row.get("code")) == agent_code:
            return int(row["id"])
    raise SystemExit(f"未找到 agentCode={agent_code} 的智能体，请检查 {base_url} 或配置")


def main() -> int:
    parser = argparse.ArgumentParser(description="Agent 工作台基线回归")
    parser.add_argument("--cases", default=str(HERE / "cases.json"))
    parser.add_argument("--only", default=None, help="只跑指定 case id")
    parser.add_argument("--json-out", default=None)
    args = parser.parse_args()

    spec = json.loads(Path(args.cases).read_text(encoding="utf-8"))
    target = spec["target"]
    base_url = resolve(target["baseUrlEnv"], target.get("defaultBaseUrl"), False).rstrip("/")
    token = resolve(target["tokenEnv"], None, True)
    tenant_id = resolve(target["tenantIdEnv"], target.get("defaultTenantId"), False)
    user_id = resolve(target["userIdEnv"], target.get("defaultUserId"), True)
    timeout = int(target.get("timeoutSeconds", 180))

    token_header = target.get("internalTokenHeader") or "X-Internal-Token"
    headers = auth_headers(user_id, tenant_id, token, token_header)
    try:
        agent_id = resolve_agent_id(base_url, target["agentCode"], headers, 15)
    except (urllib.error.URLError, socket.timeout, OSError) as exc:
        print(f"[配置错误] 无法连接 {base_url}: {exc}", file=sys.stderr)
        return 2

    cases = [c for c in spec["cases"] if args.only is None or c["id"] == args.only]
    started = datetime.now()
    results = []
    for case in cases:
        began = time.time()
        record = {"id": case["id"], "question": case["question"]}
        try:
            answer, events = stream_answer(
                f"{base_url}/api/agent/runs/stream",
                {"agentId": agent_id, "message": case["question"]},
                headers,
                timeout,
            )
            problems = evaluate(case, answer)
            record.update({
                "status": "PASS" if not problems else "FAIL",
                "problems": problems,
                "answer": answer,
                "eventCount": len(events),
            })
        except Exception as exc:  # 单例失败不阻断整轮，便于一次看全
            record.update({"status": "ERROR", "problems": [f"{type(exc).__name__}: {exc}"], "answer": ""})
        record["elapsedMs"] = int((time.time() - began) * 1000)
        results.append(record)
        print(f"[{record['status']:5}] {record['id']:22} {record['elapsedMs']:>7}ms  {case['question']}")
        for problem in record["problems"]:
            print(f"         - {problem}")

    passed = sum(1 for r in results if r["status"] == "PASS")
    report = {
        "startedAt": started.isoformat(timespec="seconds"),
        "baseUrl": base_url,
        "agentCode": target["agentCode"],
        "total": len(results),
        "passed": passed,
        "failed": len(results) - passed,
        "results": results,
    }
    ARTIFACT_DIR.mkdir(parents=True, exist_ok=True)
    out = Path(args.json_out) if args.json_out else ARTIFACT_DIR / f"baseline-{started:%Y%m%d-%H%M%S}.json"
    out.write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
    print(f"\n合计 {report['passed']}/{report['total']} 通过；报告：{out}")
    return 0 if report["failed"] == 0 else 1


if __name__ == "__main__":
    raise SystemExit(main())
