"""Generate Antigravity-native subagent markdown from Codex TOML + registry."""
from __future__ import annotations

import argparse
import json
import sys
import tomllib
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
AGENTS_DIR = ROOT / ".agent/agents"


def load_agents() -> list[dict]:
    agents = []
    for config_path in sorted((ROOT / ".codex/agents").glob("*.toml")):
        config = tomllib.loads(config_path.read_text(encoding="utf-8"))
        agents.append({"slug": config_path.stem, **config})
    return agents


def load_registry() -> dict[str, dict]:
    registry = json.loads((ROOT / "agents/registry.json").read_text(encoding="utf-8"))
    return {role["id"]: role for role in registry["roles"]}


def frontmatter(agent: dict, role: dict) -> str:
    is_main = agent["name"] == "main_orchestrator"
    name = role["id"]
    description = agent["description"].strip()
    lines = [
        "---",
        "name: " + name,
        "description: " + json.dumps(description, ensure_ascii=False),
        "subagent: true",
        "mainAgent: " + ("true" if is_main else "false"),
    ]
    skills = ["skills/" + skill for skill in role.get("skills", [])]
    if skills:
        lines.append("skills:")
        lines.extend("- " + json.dumps(skill, ensure_ascii=False) for skill in skills)
    lines.append("---")
    return "\n".join(lines) + "\n"


def standards_block(role: dict) -> str:
    lines = ["## 开工前必读专业规范（直达路径）", ""]
    lines.append("以下路径相对仓库根；开工前必读本域各 STANDARD.md 总则；同域细则按总则内的速查路由表，按需只读与本任务直接相关的 1~2 份，不要逐份全读。")
    for domain in role.get("standards", []):
        lines.append("- docs/standards/" + domain + "/STANDARD.md")
    return "\n".join(lines)


def system_prompt(agent: dict, role: dict) -> str:
    body = agent["developer_instructions"].strip()
    return standards_block(role) + "\n\n# System Prompt\n\n" + body + "\n"


def render(agent: dict, role: dict) -> str:
    return frontmatter(agent, role) + "\n" + system_prompt(agent, role)


def main() -> int:
    parser = argparse.ArgumentParser(description="Sync Antigravity agents from Codex configs")
    parser.add_argument("--check", action="store_true", help="check mode: report diff without writing")
    args = parser.parse_args()

    registry = load_registry()
    agents = load_agents()
    if len(agents) != 13:
        print(json.dumps({"status": "FAIL", "reason": "expected 13 TOML agents", "found": len(agents)}))
        return 1
    generated = 0
    for agent in agents:
        role = registry[agent["name"]]
        content = render(agent, role)
        target = AGENTS_DIR / (agent["slug"] + ".md")
        if args.check:
            current = target.read_text(encoding="utf-8") if target.exists() else None
            if current != content:
                print("DRIFT", target.name, len(content.encode("utf-8")))
            else:
                generated += 1
            continue
        AGENTS_DIR.mkdir(parents=True, exist_ok=True)
        target.write_text(content, encoding="utf-8", newline="\n")
        generated += 1
    print(json.dumps({"status": "OK", "generated": generated, "agents_dir": ".agent/agents"}))
    return 0


if __name__ == "__main__":
    sys.exit(main())