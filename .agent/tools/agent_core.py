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
BUSINESS_WRITE_PATTERNS = ("api/**", "common/**", "gateway/**", "web/**", "ops/**")
PHASE0_ACTIVE_STATES = {"READY", "RUNNING"}
# 任务交付后的合法关闭态：终态任务包不再授权写入，也不需要活跃指针。
TERMINAL_PACKET_STATES = {"PASS", "FAIL", "BLOCKED", "NOT_APPLICABLE"}
PHASE0_CLOSED_STATES = {"DONE"}
ACTIVE_TASK_PATH = "agents/tasks/.active-task.json"
IN_PROGRESS_STATES = {"In Progress", "IN_PROGRESS"}
ADV_ISSUE = re.compile(r"ADV-[1-9][0-9]*")
LOCAL_ISSUE = re.compile(r"LOCAL-[0-9]{8}-[A-Za-z0-9-]+")
VERIFIED_AT = re.compile(r"[0-9]{4}-[0-9]{2}-[0-9]{2}(?:[T ][0-9:.+Z-]+)?")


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


def is_business_write(value: str) -> bool:
    """True when a path falls in the five business write domains."""
    return isinstance(value, str) and any(matches(value, p) for p in BUSINESS_WRITE_PATTERNS)


def requires_phase0(packet: dict) -> bool:
    """Business write scope or an explicit cross-role change needs Phase 0 evidence."""
    if not isinstance(packet, dict):
        return False
    scope = packet.get("scope")
    write = scope.get("write") if isinstance(scope, dict) else None
    if isinstance(write, list) and any(is_business_write(p) for p in write):
        return True
    return packet.get("cross_role") is True


def delegated_write_paths(scope: dict, units: dict, root: Path = ROOT) -> tuple[set[str], list[str]]:
    """校验 ``scope.write_by_unit``，返回被委派给他人的写域路径集合与错误。

    跨写域单包（例如后端包顺带改一个前端页面）不再必须拆成两个任务包：
    在 ``scope.write`` 里照常列全路径，再用 ``write_by_unit`` 指明哪些路径归属
    哪个执行单元。被委派路径仍须是具体文件、仍受 protected/forbidden 约束。
    """
    errors: list[str] = []
    declared_map = scope.get("write_by_unit")
    if declared_map is None:
        return set(), errors
    if not isinstance(declared_map, dict):
        return set(), ["scope.write_by_unit must be an object of unit -> concrete path list"]
    write = scope.get("write") if isinstance(scope.get("write"), list) else []
    delegated: set[str] = set()
    for unit_id, declared in declared_map.items():
        unit = units.get(unit_id)
        if unit is None:
            errors.append("scope.write_by_unit has unknown unit: " + str(unit_id))
            continue
        if not isinstance(declared, list) or not declared:
            errors.append("scope.write_by_unit." + str(unit_id) + " must be a nonempty path list")
            continue
        for rel in declared:
            if not isinstance(rel, str) or not safe_relative(rel, root):
                errors.append("unsafe delegated write path: " + str(rel))
                continue
            if rel not in write:
                errors.append("delegated path must also appear in scope.write: " + rel)
                continue
            if not any(matches(rel, p) for p in unit.get("write", [])):
                errors.append("delegated write outside " + str(unit_id) + " ownership: " + rel)
                continue
            delegated.add(rel)
    return delegated, errors


def issue_key_valid(provider: str, value) -> bool:
    """ADV-<positive integer> for Jira; LOCAL-<YYYYMMDD>-<SLUG> only when offline."""
    if not isinstance(value, str) or not value.strip():
        return False
    pattern = LOCAL_ISSUE if provider == "local" else ADV_ISSUE
    return pattern.fullmatch(value) is not None


def validate_hierarchy(record: dict, provider: str, prefix: str = "phase0.") -> list[str]:
    """Epic -> optional Story -> execution Task; shared by packets and .active-task.json."""
    errors: list[str] = []
    epic = record.get("epic_key")
    task = record.get("task_key")
    story = record.get("story_key")
    has_story = story is not None and str(story).strip() != ""
    label = "LOCAL-<YYYYMMDD>-<SLUG>" if provider == "local" else "真实 ADV-<正整数>"
    if not issue_key_valid(provider, epic):
        errors.append(prefix + "epic_key must be " + label + " (locate or create the Epic first)")
    if not issue_key_valid(provider, task):
        errors.append(prefix + "task_key must be " + label
                      + " (split an execution task; a Story alone is not enough)")
    if has_story and not issue_key_valid(provider, story):
        errors.append(prefix + "story_key must be " + label + " or empty")
    if issue_key_valid(provider, epic) and issue_key_valid(provider, task) and task == epic:
        errors.append(prefix + "task_key must differ from epic_key")
    if has_story and issue_key_valid(provider, story):
        if story == task:
            errors.append(prefix + "task_key must differ from story_key (do not use a Story as the task)")
        if story == epic:
            errors.append(prefix + "story_key must differ from epic_key")
    return errors


def validate_active_task(phase0: dict, root: Path = ROOT) -> list[str]:
    """The runtime pointer must name the same in-progress execution task as the packet."""
    file = root / ACTIVE_TASK_PATH
    if not file.is_file():
        return [ACTIVE_TASK_PATH + " is required: record the in-progress epic_key/story_key/task_key"]
    try:
        data = json.loads(file.read_text(encoding="utf-8-sig"))
    except (OSError, ValueError):
        return [ACTIVE_TASK_PATH + " is not valid JSON"]
    if not isinstance(data, dict):
        return [ACTIVE_TASK_PATH + " must be a JSON object"]
    errors = validate_hierarchy(data, phase0.get("provider"), ACTIVE_TASK_PATH + " ")
    if str(data.get("status", "")).strip() not in IN_PROGRESS_STATES:
        errors.append(ACTIVE_TASK_PATH + ' status must be "In Progress"')
    if data.get("epic_key") != phase0.get("epic_key"):
        errors.append("active epic_key differs from phase0.epic_key")
    if data.get("task_key") != phase0.get("task_key"):
        errors.append("active task_key differs from phase0.task_key")
    active_story = "" if data.get("story_key") is None else str(data.get("story_key"))
    packet_story = "" if phase0.get("story_key") is None else str(phase0.get("story_key"))
    if active_story != packet_story:
        errors.append("active story_key differs from phase0.story_key")
    return errors


def validate_phase0(phase0: dict, closed: bool = False) -> list[str]:
    """Validate the Phase 0 block shared by Jira and LOCAL fallback paths.

    ``closed`` 表示任务包已进入终态：此时 Phase 0 必须记 ``DONE``，而不是要求
    仍在进行中；其余事实（层级、受托人、核验时间、查重）照常校验。
    """
    if not isinstance(phase0, dict):
        return ["phase0 must be an object"]
    errors: list[str] = []
    provider = phase0.get("provider")
    if provider not in ("jira", "local"):
        errors.append("phase0.provider must be jira or local")
    assignee = phase0.get("assignee")
    if not isinstance(assignee, str) or not assignee.strip():
        errors.append("phase0.assignee must be nonempty")
    if closed and phase0.get("status") not in PHASE0_CLOSED_STATES:
        errors.append("phase0.status must be DONE when the packet is closed")
    elif not closed and phase0.get("status") != "IN_PROGRESS":
        errors.append("phase0.status must be IN_PROGRESS")
    verified_at = phase0.get("verified_at")
    if not isinstance(verified_at, str) or not VERIFIED_AT.fullmatch(verified_at.strip()):
        errors.append("phase0.verified_at must be an ISO-8601 date or timestamp")
    verification = phase0.get("verification")
    if not isinstance(verification, list) or not verification or not all(
            isinstance(v, str) and v.strip() for v in verification):
        errors.append("phase0.verification must be a nonempty string list")
        verification = []
    errors.extend(validate_hierarchy(phase0, provider))
    legacy_issue = phase0.get("issue_key")
    if legacy_issue is not None and str(legacy_issue).strip() != "" and legacy_issue != phase0.get("task_key"):
        errors.append("phase0.issue_key is deprecated; when kept it must equal task_key")
    parent = phase0.get("parent_key")
    if parent is not None and str(parent).strip() != "":
        allowed = [value for value in (phase0.get("epic_key"), phase0.get("story_key"))
                   if isinstance(value, str) and value.strip()]
        if parent not in allowed:
            errors.append("phase0.parent_key must equal epic_key or story_key")
    if provider == "jira":
        if phase0.get("duplicate_check") not in ("NO_DUPLICATE", "EXISTING_ISSUE"):
            errors.append("phase0.duplicate_check must be NO_DUPLICATE or EXISTING_ISSUE")
        for item in ("who_am_i", "jql"):
            if item not in verification:
                errors.append("phase0.verification must include " + item)
    elif provider == "local":
        if "jira_unreachable" not in verification:
            errors.append("phase0.verification must include jira_unreachable")
        sync_todo = phase0.get("sync_todo")
        if not isinstance(sync_todo, str) or not sync_todo.strip():
            errors.append("phase0.sync_todo must describe the Jira backfill")
    return errors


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
    delegated, delegated_errors = delegated_write_paths(scope, units, root)
    errors.extend(delegated_errors)
    if delegated and packet.get("cross_role") is not True:
        errors.append("scope.write_by_unit requires cross_role=true")
    for rel in scope["write"]:
        if not safe_relative(rel, root):
            errors.append("unsafe or nonconcrete write path: " + str(rel))
        elif any(matches(rel, p) for p in reg["protected"]):
            errors.append("protected file requires a separately approved change: " + rel)
        elif any(matches(rel, p) for p in scope.get("forbidden", [])):
            errors.append("write also forbidden: " + rel)
        elif rel not in delegated and not any(matches(rel, p) for p in allowed):
            errors.append("write outside receiver ownership: " + rel)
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
    status = packet.get("status", "READY")
    if status not in STATES:
        errors.append("invalid task state")
    if requires_phase0(packet):
        # 终态包是交付记录，不再授权写入：要求 phase0=DONE，且不依赖活跃指针。
        closed = status in TERMINAL_PACKET_STATES
        if not closed and status not in PHASE0_ACTIVE_STATES:
            errors.append("phase0 task packet must stay READY or RUNNING while work is authorized")
        phase0 = packet.get("phase0")
        if phase0 is None:
            errors.append("phase0 is required for business write scope or cross_role changes")
        else:
            errors.extend(validate_phase0(phase0, closed=closed))
            if not closed and any(is_business_write(p) for p in scope["write"]):
                errors.extend(validate_active_task(phase0, root))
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
