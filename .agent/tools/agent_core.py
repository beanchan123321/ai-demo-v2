"""Shared validation and evidence primitives; no shell execution or Git writes."""
from __future__ import annotations

import fnmatch
import hashlib
import json
import re
from pathlib import Path, PurePosixPath

ROOT = Path(__file__).resolve().parents[2]
STATES = {"READY", "RUNNING", "PASS", "FAIL", "BLOCKED", "NOT_APPLICABLE", "NEEDS_REVIEW"}
EXECUTION_MODES = {"QUICK", "STANDARD", "FULL"}


def read_json(relative: str, root: Path = ROOT):
    return json.loads((root / relative).read_text(encoding="utf-8-sig"))


def load_registry(root: Path = ROOT):
    return read_json("agents/registry.json", root)


def commands(root: Path = ROOT):
    return {c["id"]: c for c in read_json("agents/tools/registry.json", root)["commands"]}


def safe_relative(value: str, root: Path = ROOT) -> bool:
    if not isinstance(value, str) or not value or "\\" in value or ":" in value:
        return False
    pure = PurePosixPath(value)
    if pure.is_absolute() or ".." in pure.parts or any(c in value for c in "*?[]"):
        return False
    try:
        (root / value).resolve().relative_to(root.resolve())
    except (ValueError, OSError):
        return False
    return True


def matches(value: str, pattern: str) -> bool:
    # Glob-to-regex: per-segment '*' never crosses '/', '**' spans directories
    # (leading '**/' also matches zero directories).
    parts = pattern.split("/")
    out = []
    for i, part in enumerate(parts):
        if part == "**":
            if i == len(parts) - 1:
                out.append("(?:[^/]+(?:/[^/]+)*)?")
            else:
                out.append("(?:[^/]+/)*")
                continue
        else:
            out.append("".join("[^/]*" if ch == "*" else re.escape(ch) for ch in part))
        if i < len(parts) - 1:
            out.append("/")
    return re.fullmatch("".join(out), value) is not None


def validate_packet(packet: dict, root: Path = ROOT) -> list[str]:
    errors: list[str] = []
    required = {"schema_version", "task_id", "from", "to", "goal", "acceptance", "scope",
                "context", "verify", "workflow", "standards", "outputs"}
    if not isinstance(packet, dict):
        return ["task packet must be an object"]
    errors.extend("missing field: " + k for k in sorted(required - packet.keys()))
    if errors:
        return errors
    if packet["schema_version"] != 2:
        errors.append("schema_version must be 2; legacy packets require explicit migration")
    mode = packet.get("execution_mode", "STANDARD")
    if mode not in EXECUTION_MODES:
        errors.append("execution_mode must be QUICK, STANDARD or FULL")
    if not re.fullmatch(r"(?:ADV-\d+|LOCAL-[A-Za-z0-9-]+)(?:-[A-Za-z0-9-]+)?", str(packet["task_id"])):
        errors.append("invalid task_id")
    reg = load_registry(root)
    units = {r["id"]: r for r in reg["roles"] + reg["modes"]}
    if packet["from"] not in units or packet["to"] not in units:
        errors.append("unknown sender or receiver")
    if packet["from"] == packet["to"]:
        errors.append("self handoff is not allowed")
    if not isinstance(packet["goal"], str) or len(packet["goal"].strip()) < 8:
        errors.append("goal must describe an observable outcome")
    ac = packet["acceptance"]
    if not isinstance(ac, list) or not ac:
        errors.append("acceptance must be nonempty")
    else:
        ids = []
        for row in ac:
            if not isinstance(row, dict) or any(not isinstance(row.get(k), str) or not row[k].strip()
                                                for k in ("id", "input", "expected")):
                errors.append("each acceptance needs id/input/expected")
            else:
                ids.append(row["id"])
        if len(ids) != len(set(ids)):
            errors.append("acceptance ids must be unique")
    scope = packet["scope"]
    if not isinstance(scope, dict) or not isinstance(scope.get("write"), list):
        return errors + ["scope.write must be a concrete path list"]
    allowed = units.get(packet["to"], {}).get("write", [])
    for rel in scope["write"]:
        if not safe_relative(rel, root):
            errors.append("unsafe or nonconcrete write path: " + str(rel))
        elif not any(matches(rel, p) for p in allowed):
            errors.append("write outside receiver ownership: " + rel)
        elif any(matches(rel, p) for p in reg["protected"]):
            errors.append("protected file requires a separately approved change: " + rel)
        elif any(matches(rel, p) for p in scope.get("forbidden", [])):
            errors.append("write also forbidden: " + rel)
    for field in ("context", "outputs"):
        if not isinstance(packet[field], list) or not packet[field]:
            errors.append(field + " must be nonempty")
            continue
        for rel in packet[field]:
            if not safe_relative(rel, root):
                errors.append("unsafe " + field + " path: " + str(rel))
            elif field == "context" and not (root / rel).is_file():
                errors.append("missing context file: " + rel)
            elif field == "outputs" and rel not in scope["write"]:
                errors.append("output not declared in scope.write: " + rel)
    command_map = commands(root)
    verify = packet["verify"]
    if not isinstance(verify, list) or not verify:
        errors.append("verify requires registered command ids")
    else:
        receiver_tools = units.get(packet["to"], {}).get("tools", [])
        for name in verify:
            if name not in command_map:
                errors.append("unregistered verify command: " + str(name))
            elif command_map[name]["tool"] not in receiver_tools:
                errors.append("receiver cannot execute command: " + name)
    workflow_ids = {w["id"] for w in read_json("docs/workflows/index.json", root)["workflows"]}
    if packet["workflow"] not in workflow_ids:
        errors.append("unknown workflow")
    standards = {s["id"]: s for s in read_json("docs/standards/index.json", root)["standards"]}
    if not isinstance(packet["standards"], list) or not packet["standards"]:
        errors.append("standards must record applicable versions and states")
    else:
        for std in packet["standards"]:
            if not isinstance(std, dict) or std.get("id") not in standards:
                errors.append("unknown standard")
            else:
                actual = standards[std["id"]]
                if std.get("version") != actual["version"] or std.get("status") != actual["status"]:
                    errors.append("stale standard: " + std["id"])
                if actual["status"] != "APPROVED" and not packet.get("draft_usage_reason"):
                    errors.append("draft usage must explain applicable existing rules")
    reviewer = packet.get("independent_reviewer")
    if mode == "FULL":
        if reviewer not in units or reviewer == packet["to"]:
            errors.append("FULL packets require an independent reviewer")
    elif reviewer is not None and (reviewer not in units or reviewer == packet["to"]):
        errors.append("independent_reviewer must be a different registered unit")
    if packet.get("status", "READY") not in STATES:
        errors.append("invalid task state")
    return errors


def conflicts(packets: list[dict]) -> list[str]:
    owners: dict[str, str] = {}
    errors = []
    for p in packets:
        for rel in p.get("scope", {}).get("write", []):
            # Repository convention locks the whole containing directory.
            directory = str(PurePosixPath(rel).parent)
            owner = owners.get(directory)
            if owner and owner != p["task_id"]:
                errors.append(f"directory conflict: {directory}: {owner} / {p['task_id']}")
            owners[directory] = p["task_id"]
    return errors


def hashes(patterns: list[str], root: Path = ROOT) -> dict[str, str]:
    result = {}
    for pattern in patterns:
        for p in sorted(root.glob(pattern)):
            if p.is_file() and p.suffix != ".pyc" and "__pycache__" not in p.parts:
                result[p.relative_to(root).as_posix()] = hashlib.sha256(p.read_bytes()).hexdigest()
    return result


def artifact_path(relative: str, root: Path = ROOT) -> Path:
    if not safe_relative(relative, root) or not relative.startswith(".artifacts/agent-system/"):
        raise ValueError("report path must be under .artifacts/agent-system")
    return root / relative
