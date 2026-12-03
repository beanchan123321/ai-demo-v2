"""Validate Agent design files only; never run services, scanners or child commands."""
from __future__ import annotations

import ast
import hashlib
import json
import re
import sys
from datetime import datetime, timezone
from urllib.parse import unquote, urlsplit

from agent_core import ROOT, matches, safe_relative, validate_packet

APPROVAL = "docs/agents/approvals/ADV-12-approved.json"
REPORT = ROOT / ".artifacts/agent-system/design-validation.json"


def main() -> int:
    checks = []

    def check(name, ok, detail=""):
        checks.append({"check": name, "status": "PASS" if ok else "FAIL", "detail": detail})

    def read(relative):
        return (ROOT / relative).read_text(encoding="utf-8-sig")

    def load(relative):
        return json.loads(read(relative))

    def sha(relative):
        data = (ROOT / relative).read_bytes().decode('utf-8').replace('\r\n', '\n').encode('utf-8')
        return hashlib.sha256(data).hexdigest()

    try:
        registry = load("agents/registry.json")
        tools = load("agents/tools/registry.json")
        plans = load("docs/agents/plans/index.json")
        catalog = load("docs/standards/catalog.json")
        domains = load("docs/standards/index.json")
        workflows = load("docs/workflows/index.json")
        approval = load(APPROVAL)
        roles = {r["id"]: r for r in registry["roles"]}
        tool_ids = {t["id"] for t in tools["tools"]}
        command_ids = {c["id"] for c in tools["commands"]}
        domain_ids = {s["domain"] for s in domains["standards"]}
        workflow_ids = {w["id"] for w in workflows["workflows"]}
        specs = {s["id"]: s for s in catalog["specifications"]}
        assets = {a["file"]: a for a in approval["assets"]}
        check("user approval source", approval.get("status") == "APPROVED"
              and approval.get("approved_by") == "Bean" and bool(approval.get("source_quotes"))
              and bool(approval.get("scope")) and bool(approval.get("recorded_at")))
        check("approval asset paths unique", len(assets) == len(approval["assets"]))
        for filename, item in assets.items():
            valid = safe_relative(filename) and (ROOT / filename).is_file()
            check("approved content: " + filename, valid and sha(filename) == item["sha256"] if valid else False,
                  "canonical UTF-8/LF content; not a runtime attestation")
        check("registered task units", len(roles) == 13 and len(roles) == len(registry["roles"])
              and registry["controller"] == "main_orchestrator" and registry["acceptance_mode"] == "acceptance")
        check("approved registries", all(x.get("status") == "APPROVED"
              for x in (registry, tools, plans, catalog, domains, workflows)))
        check("requested specification coverage", len(specs) == 79 and len(domains["standards"]) == 18
              and sum(len(s["rules"]) for s in specs.values()) == 660)
        check("unique tools and commands", len(tool_ids) == len(tools["tools"])
              and len(command_ids) == len(tools["commands"]))
        check("workflow and plan coverage", len(workflow_ids) == 12 and len(plans["agents"]) == 13
              and {p["id"] for p in plans["agents"]} == set(roles))

        for role_id, role in roles.items():
            if "config" in role:
                check(role_id + " config removed after ADV-153", False,
                      "config key must be deleted from registry (single-session role model)")
            manual_body = read(role["manual"])
            check(role_id + " manual executable contract", "ADV-153" in manual_body
                  and "docs/agents/approvals/ADV-12-approved.json" in manual_body and "APPROVED" in manual_body)
            check(role_id + " manual approved bytes", role["manual"] in assets)
            for key in ("manual", "plan"):
                body = read(role[key])
                numbers = [int(x) for x in re.findall(r"^## (\d+)\.", body, re.M)]
                check(role_id + " " + key + " 18 steps", numbers == list(range(1, 19))
                      and "status: APPROVED" in body and role_id in body)
                check(role_id + " " + key + " approved bytes", role[key] in assets)
            check(role_id + " tool and workflow links", set(role["tools"]) <= tool_ids
                  and set(role["workflows"]) <= workflow_ids and set(role["standards"]) <= domain_ids)
            owned = [s for s in specs.values() if s["owner"] == role_id]
            check(role_id + " standards ownership", {s["id"] for s in owned} == set(role["specifications"])
                  and len(owned) == role["expected_specifications"]
                  and all(any(matches(s["file"], p) for p in role["write"]) for s in owned))
            for name in role["skills"]:
                filename = ".agent/skills/" + name + "/SKILL.md"
                body = read(filename)
                check(role_id + " skill " + name, body.startswith("---\n")
                      and ("name: " + name + "\n") in body and "description:" in body and filename in assets)
        for alias in registry["modes"]:
            check("alias " + alias["id"], alias.get("status") == "DEPRECATED_ALIAS"
                  and alias.get("alias_of") in roles and (ROOT / alias["manual"]).is_file())

        rule_ids = []
        for standard in [*specs.values(), *domains["standards"]]:
            body = read(standard["file"])
            metadata = dict(re.findall(r"^(id|status|version|owner):\s*(.+)$", body, re.M))
            check(standard["id"] + " metadata", all(metadata.get(k) == standard.get(k)
                  for k in ("id", "status", "version", "owner"))
                  and standard["status"] == "APPROVED" and standard["owner"] in roles)
            check(standard["id"] + " 9 complete sections", [int(x) for x in
                  re.findall(r"^## (\d+)\.", body, re.M)] == list(range(1, 10)))
            bound = assets.get(standard["file"], {})
            check(standard["id"] + " approval digest", standard.get("approval", {}).get("id") == approval["id"]
                  and standard["approval"].get("sha256") == sha(standard["file"]) == bound.get("sha256"))
            if "rules" in standard:
                for rule in standard["rules"]:
                    rule_ids.append(rule["id"])
                    check(rule["id"] + " traceable requirement", all(isinstance(rule.get(k), str) and rule[k].strip()
                          for k in ("id", "requirement", "verification"))
                          and all(rule[k] in body for k in ("id", "requirement", "verification")))
                check(standard["id"] + " references", standard["workflow"] in workflow_ids
                      and set(standard["commands"]) <= command_ids)
            else:
                check(standard["id"] + " specification index", set(standard["specifications"]) <= set(specs))
        check("unique rule identifiers", len(rule_ids) == len(set(rule_ids)))
        for tool in tools["tools"]:
            check("tool " + tool["id"] + " operational contract", all(tool.get(k) for k in
                  ("purpose", "version_requirement", "installation_status", "availability_check", "installation",
                   "invocation", "input", "output", "failure", "alternative", "license"))
                  and set(tool["agents"]) <= set(roles) and set(tool["commands"]) <= command_ids)
        for cmd in tools["commands"]:
            check("command " + cmd["id"], cmd["tool"] in tool_ids and isinstance(cmd["argv"], list)
                  and bool(cmd["argv"]) and all(isinstance(a, str) for a in cmd["argv"])
                  and cmd["timeout_seconds"] > 0 and bool(cmd["inputs"]) and bool(cmd["success"]))
        for item in workflows["workflows"]:
            wf = load(item["file"])
            required = ("triggers", "inputs", "steps", "units", "tools", "dependencies", "outputs", "acceptance", "failure")
            check("workflow " + item["id"], wf["id"] == item["id"] and wf["status"] == "APPROVED"
                  and all(wf.get(k) for k in required) and set(wf["units"]) <= set(roles)
                  and set(wf["tools"]) <= tool_ids and set(wf["commands"]) <= command_ids
                  and set(wf["standards"]) <= domain_ids and (ROOT / item["guide"]).is_file()
                  and "design-verify" in wf["commands"] and bool(wf.get("selection_rule")))
            check("workflow " + item["id"] + " approved pair", item["file"] in assets and item["guide"] in assets)

        errors = validate_packet(load("agents/tasks/ADV-12-DESIGN.json"))
        check("current design task packet", not errors, errors)
        hooks_config = load(".codex/hooks.json")
        pre_tool = hooks_config.get("hooks", {}).get("PreToolUse", [])
        check("phase0 guard registered", (ROOT / ".codex/hooks/phase0_guard.mjs").is_file()
              and any(all(token in entry.get("matcher", "") for token in ("apply_patch", "Edit", "Write"))
                      and any(".codex/hooks/phase0_guard.mjs" in hook.get("command", "")
                              for hook in entry.get("hooks", []))
                      for entry in pre_tool)
              and "--git" in read(".codex/hooks/phase0_guard.mjs"))
        packet_schema = load("agents/task-packet.schema.json")
        phase0_schema = packet_schema.get("properties", {}).get("phase0", {})
        check("phase0 schema gate", "phase0" in packet_schema.get("properties", {})
              and {"epic_key", "task_key"} <= set(phase0_schema.get("required", []))
              and any("phase0" in branch.get("then", {}).get("required", [])
                      for branch in packet_schema.get("allOf", [])))
        guard_body = read(".codex/hooks/phase0_guard.mjs")
        check("phase0 hierarchy gate",
              "SPEC-TASK-MANAGEMENT-15" in {rule.get("id") for s in specs.values() for rule in s.get("rules", [])}
              and all(token in guard_body for token in ("epic_key", "task_key", "story_key", "validateActiveTask")))
        source_roots = ["agents", ".agent", "docs/agents", "docs/standards", "docs/workflows", "docs/references", ".codex"]
        md_files = [ROOT / "AGENTS.md", ROOT / "docs/notes/THEORY.MD"]
        parsed = {"markdown": 0, "json": 0, "python": 0}
        for folder in source_roots:
            for filename in sorted((ROOT / folder).rglob("*")):
                if not filename.is_file() or "__pycache__" in filename.parts:
                    continue
                rel = filename.relative_to(ROOT).as_posix()
                if filename.suffix == ".json":
                    load(rel)
                    parsed["json"] += 1
                elif filename.suffix == ".py":
                    ast.parse(read(rel), filename=rel)
                    parsed["python"] += 1
                elif filename.suffix == ".md":
                    md_files.append(filename)
        check("all JSON TOML Python parse", True, parsed.copy())
        for filename in md_files:
            relative = filename.relative_to(ROOT).as_posix()
            body = filename.read_text(encoding="utf-8-sig")
            fence = chr(96)
            body = re.sub(r"(?ms)^(" + fence + r"{3,}|~{3,}).*?^\1\s*$", "", body)
            broken = []
            for raw in re.findall(r"(?<!!)\[[^\]\n]+\]\(([^)\n]+)\)", body):
                href = raw.strip().strip("<>").split(' "', 1)[0]
                if not href or href.startswith("#") or urlsplit(href).scheme or "<" in href or ">" in href:
                    continue
                target = unquote(href.split("#", 1)[0].split("?", 1)[0])
                if not (filename.parent / target).resolve().exists():
                    broken.append(target)
            check("local links " + relative, not broken, broken)
            parsed["markdown"] += 1
        check("no stale pending-approval phase", all("PLAN_REVIEW" not in read(p) for p in
              ("agents/CONTRACT.md", "agents/ACTIVATION.md", "docs/agents/PLAN.md", "docs/standards/README.md")))
    except (OSError, ValueError, KeyError, TypeError, SyntaxError) as exc:
        check("read and parse design assets", False, f"{type(exc).__name__}: {exc}")

    failures = [c for c in checks if c["status"] == "FAIL"]
    report = {
        "schema_version": 1, "task": "ADV-12",
        "scope": "Agent design files and approval consistency only",
        "generated_at": datetime.now(timezone.utc).isoformat(),
        "status": "PASS" if not failures else "FAIL",
        "checks": len(checks), "passed": len(checks) - len(failures), "failed": len(failures),
        "results": checks, "independent_acceptance": "NOT_RUN",
        "runtime_agent_loading": "NOT_VERIFIED", "business_tests": "NOT_RUN_OUT_OF_SCOPE",
        "tools_probed": False,
        "limitations": ["Static checks do not establish Agent domain execution capability",
                        "Approval source records explicit user instructions, not a cryptographic signature",
                        "Existing running agents are not asserted to hot reload"],
    }
    REPORT.parent.mkdir(parents=True, exist_ok=True)
    REPORT.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"status": report["status"], "checks": len(checks), "failed": len(failures),
                      "report": REPORT.relative_to(ROOT).as_posix(), "failures": failures}, ensure_ascii=False))
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
