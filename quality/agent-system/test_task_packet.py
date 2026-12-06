"""Behavioral regressions for handoff ownership, commands, standard state and closed packets."""
from __future__ import annotations

import copy
import importlib.util
import json
import os
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / ".agent/tools"))
from agent_core import conflicts, requires_phase0, safe_relative, validate_packet  # noqa: E402

FIXTURE_PACKET = ROOT / "quality/agent-system/fixtures/valid-packet.json"
PACKET_SCHEMA = ROOT / "agents/task-packet.schema.json"
TERMINAL_PACKET_STATUSES = ("PASS", "FAIL", "BLOCKED", "NOT_APPLICABLE")
JSONSCHEMA_AVAILABLE = importlib.util.find_spec("jsonschema") is not None
# 任务包校验需要读取的仓库级事实；复制到临时根，使用例不依赖真实活跃指针。
HARNESS_FILES = (
    "agents/registry.json",
    "agents/tools/registry.json",
    "docs/workflows/index.json",
    "docs/standards/index.json",
)


def business_packet() -> dict:
    """业务写域任务包：覆盖 Phase 0 活跃态与终态两种合法/非法组合。"""
    standards = {s["id"]: s for s in json.loads(
        (ROOT / "docs/standards/index.json").read_text(encoding="utf-8-sig"))["standards"]}
    backend = standards["STD-BACKEND"]
    return {
        "schema_version": 2,
        "task_id": "ADV-900-BACKEND",
        "from": "main_orchestrator",
        "to": "java_developer",
        "goal": "门禁行为测试用的业务任务包",
        "acceptance": [{"id": "AC-1", "input": "validate_packet", "expected": "无校验错误"}],
        "scope": {"write": ["api/ontology-service/src/main/java/com/aidemo/Demo.java"],
                  "forbidden": ["ops/**"]},
        "context": ["AGENTS.md"],
        "verify": ["java-compile"],
        "workflow": "feature-development",
        "standards": [{"id": "STD-BACKEND", "version": backend["version"],
                       "status": backend["status"]}],
        "outputs": ["api/ontology-service/src/main/java/com/aidemo/Demo.java"],
        "independent_reviewer": "code_reviewer",
        "cross_role": True,
        "status": "RUNNING",
        "phase0": {
            "provider": "jira",
            "epic_key": "ADV-78",
            "story_key": None,
            "task_key": "ADV-900",
            "status": "IN_PROGRESS",
            "assignee": "beanchan",
            "verified_at": "2026-12-06",
            "verification": ["who_am_i", "jql", "transition"],
            "duplicate_check": "NO_DUPLICATE",
        },
    }


class TaskPacketTests(unittest.TestCase):
    def setUp(self):
        self.tmp = Path(tempfile.mkdtemp(prefix="adv-packet-"))
        self.addCleanup(shutil.rmtree, self.tmp, True)
        for rel in HARNESS_FILES:
            target = self.tmp / rel
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(ROOT / rel, target)
        (self.tmp / "AGENTS.md").write_text("", encoding="utf-8")
        self.packet = business_packet()
        self.write_pointer()

    def write_pointer(self, **overrides) -> None:
        data = {"epic_key": "ADV-78", "story_key": None,
                "task_key": "ADV-900", "status": "In Progress"}
        data.update(overrides)
        pointer = self.tmp / "agents/tasks/.active-task.json"
        pointer.parent.mkdir(parents=True, exist_ok=True)
        pointer.write_text(json.dumps(data), encoding="utf-8")

    def errors(self, packet: dict | None = None) -> list[str]:
        return validate_packet(packet or self.packet, self.tmp)

    # --- 基础合同 -------------------------------------------------------

    def test_real_packet_is_executable(self):
        packet = json.loads(FIXTURE_PACKET.read_text(encoding="utf-8"))
        self.assertEqual([], validate_packet(packet))

    def test_active_business_packet_passes_with_pointer(self):
        self.assertEqual([], self.errors())

    def test_receiver_cannot_write_business_code(self):
        self.packet["scope"]["write"].append("web/apps/agent/src/App.vue")
        self.assertTrue(any("ownership" in error for error in self.errors()))

    def test_paths_cannot_escape_or_grant_future_glob_writes(self):
        for path in ("../outside.txt", "quality/../../outside.txt", "C:/Windows/file",
                     "quality/**", "/tmp/file", "quality\\file.txt"):
            with self.subTest(path=path):
                self.assertFalse(safe_relative(path))

    def test_arbitrary_command_is_rejected(self):
        self.packet["verify"] = ["echo success"]
        self.assertTrue(any("unregistered" in e for e in self.errors()))

    def test_tool_from_other_unit_is_rejected(self):
        self.packet["verify"] = ["lint-css"]
        self.assertTrue(any("cannot execute" in e for e in self.errors()))

    def test_nonexistent_context_is_not_a_valid_handoff(self):
        self.packet["context"] = ["docs/architecture/does-not-exist.md"]
        self.assertTrue(any("missing context" in e for e in self.errors()))

    def test_stale_standard_version_is_rejected(self):
        self.packet["standards"][0]["version"] = "99.0.0"
        self.assertTrue(any("stale standard" in e for e in self.errors()))

    def test_unknown_standard_is_rejected(self):
        self.packet["standards"] = [{"id": "STD-NOT-EXIST", "version": "1.0.0", "status": "APPROVED"}]
        self.assertTrue(any("unknown standard" in e for e in self.errors()))

    def test_self_handoff_and_self_review_are_rejected(self):
        self.packet["from"] = self.packet["to"]
        self.packet["independent_reviewer"] = self.packet["to"]
        errors = self.errors()
        self.assertTrue(any("self handoff" in e for e in errors))
        self.assertTrue(any("independent_reviewer" in e for e in errors))

    def test_acceptance_requires_input_and_expected(self):
        self.packet["acceptance"] = [{"id": "AC-1", "input": "HTTP404", "expected": ""}]
        self.assertTrue(any("acceptance" in e for e in self.errors()))

    def test_same_directory_parallel_writers_are_rejected(self):
        other = copy.deepcopy(self.packet)
        other["task_id"] = "ADV-900-OTHER"
        other["scope"]["write"] = ["api/ontology-service/src/main/java/com/aidemo/Other.java"]
        self.assertTrue(conflicts([self.packet, other]))

    def test_distinct_directories_can_run_in_parallel(self):
        other = copy.deepcopy(self.packet)
        other["task_id"] = "ADV-900-OTHER"
        other["scope"]["write"] = ["api/ai-agent-service/src/main/java/com/aidemo/Other.java"]
        self.assertEqual([], conflicts([self.packet, other]))

    def test_output_must_be_declared_writable(self):
        self.packet["outputs"].append("docs/reviews/undeclared.md")
        self.assertTrue(any("not declared" in e for e in self.errors()))

    # --- B8：合法关闭态 -------------------------------------------------

    def test_closed_packet_needs_done_phase0_and_no_active_pointer(self):
        self.packet["status"] = "PASS"
        self.packet["phase0"]["status"] = "DONE"
        (self.tmp / "agents/tasks/.active-task.json").unlink()
        self.assertEqual([], self.errors())

    def test_closed_packet_with_in_progress_phase0_is_rejected(self):
        self.packet["status"] = "PASS"
        errors = self.errors()
        self.assertTrue(any("phase0.status must be DONE" in e for e in errors), errors)

    def test_active_packet_with_done_phase0_is_rejected(self):
        self.packet["phase0"]["status"] = "DONE"
        errors = self.errors()
        self.assertTrue(any("phase0.status must be IN_PROGRESS" in e for e in errors), errors)

    def test_closed_packet_does_not_need_pointer_for_business_scope(self):
        self.packet["status"] = "BLOCKED"
        self.packet["phase0"]["status"] = "DONE"
        self.write_pointer(task_key="ADV-901")
        errors = self.errors()
        self.assertFalse(any(".active-task.json" in e for e in errors), errors)

    # --- B8：跨写域单包表达 ---------------------------------------------

    def test_delegated_write_allows_other_unit_path(self):
        self.packet["scope"]["write"].append("web/apps/agent/src/App.vue")
        self.packet["scope"]["write_by_unit"] = {"vue_developer": ["web/apps/agent/src/App.vue"]}
        self.assertEqual([], self.errors())

    def test_delegated_write_requires_cross_role(self):
        self.packet["scope"]["write"].append("web/apps/agent/src/App.vue")
        self.packet["scope"]["write_by_unit"] = {"vue_developer": ["web/apps/agent/src/App.vue"]}
        self.packet.pop("cross_role")
        self.assertTrue(any("cross_role=true" in e for e in self.errors()))

    def test_delegated_path_must_stay_in_write_scope(self):
        self.packet["scope"]["write_by_unit"] = {"vue_developer": ["web/apps/agent/src/App.vue"]}
        self.assertTrue(any("must also appear in scope.write" in e for e in self.errors()))

    def test_delegated_path_must_match_declared_unit(self):
        self.packet["scope"]["write"].append("web/apps/agent/src/App.vue")
        self.packet["scope"]["write_by_unit"] = {"java_developer": ["web/apps/agent/src/App.vue"]}
        self.assertTrue(any("delegated write outside java_developer" in e for e in self.errors()))

    def test_forbidden_scope_wins_over_delegation(self):
        self.packet["scope"]["forbidden"] = ["web/**"]
        self.packet["scope"]["write"].append("web/apps/agent/src/App.vue")
        self.packet["scope"]["write_by_unit"] = {"vue_developer": ["web/apps/agent/src/App.vue"]}
        self.assertTrue(any("write also forbidden" in e for e in self.errors()))

    def test_unknown_delegated_unit_is_rejected(self):
        self.packet["scope"]["write"].append("web/apps/agent/src/App.vue")
        self.packet["scope"]["write_by_unit"] = {"ghost_unit": ["web/apps/agent/src/App.vue"]}
        self.assertTrue(any("unknown unit" in e for e in self.errors()))

    # --- B8：web-build 命令登记 -----------------------------------------

    def test_web_build_is_registered_for_frontend_unit(self):
        packet = copy.deepcopy(self.packet)
        packet["to"] = "vue_developer"
        packet["scope"]["write"] = ["web/apps/agent/src/App.vue"]
        packet["outputs"] = ["web/apps/agent/src/App.vue"]
        packet["verify"] = ["web-build"]
        self.assertEqual([], self.errors(packet))

    # --- 运行器 ---------------------------------------------------------

    def test_runner_rejects_command_escalation_before_running(self):
        result = subprocess.run([sys.executable, str(ROOT / ".agent/tools/run_task.py"),
                                 str(FIXTURE_PACKET),
                                 "--commands", "java-verify"], capture_output=True, text=True, cwd=ROOT)
        self.assertEqual(2, result.returncode)
        self.assertIn("exceeds packet", result.stdout)

    def test_runner_rejects_remote_health_target(self):
        result = subprocess.run([sys.executable, str(ROOT / ".agent/tools/run_task.py"),
                                 str(FIXTURE_PACKET),
                                 "--base-url", "http://example.com"], capture_output=True, text=True, cwd=ROOT)
        self.assertEqual(2, result.returncode)
        self.assertIn("loopback", result.stdout)

    def test_runner_rejects_inherited_remote_target(self):
        with patch.dict(os.environ, {"E2E_BASE_URL": "http://example.com"}):
            result = subprocess.run([sys.executable, str(ROOT / ".agent/tools/run_task.py"),
                                     str(FIXTURE_PACKET)],
                                    capture_output=True, text=True, cwd=ROOT)
        self.assertEqual(2, result.returncode)
        self.assertIn("effective E2E_BASE_URL", result.stdout)


class SchemaConsistencyTests(unittest.TestCase):
    """JSON Schema 不得拒绝 Python 校验器放行的任务包（B8 回归）。"""

    def setUp(self):
        self.schema = json.loads(PACKET_SCHEMA.read_text(encoding="utf-8-sig"))
        self.tmp = Path(tempfile.mkdtemp(prefix="adv-schema-"))
        self.addCleanup(shutil.rmtree, self.tmp, True)
        for rel in HARNESS_FILES:
            target = self.tmp / rel
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(ROOT / rel, target)
        (self.tmp / "AGENTS.md").write_text("", encoding="utf-8")
        self.packet = business_packet()
        pointer = self.tmp / "agents/tasks/.active-task.json"
        pointer.parent.mkdir(parents=True, exist_ok=True)
        pointer.write_text(json.dumps({"epic_key": "ADV-78", "story_key": None,
                                       "task_key": "ADV-900",
                                       "status": "In Progress"}), encoding="utf-8")

    # --- 结构声明：不依赖第三方库也能兜住 B8 的两种表达 ---------------

    def test_schema_declares_both_phase0_states(self):
        phase0_status = self.schema["properties"]["phase0"]["properties"]["status"]
        allowed = set(phase0_status.get("enum", [phase0_status.get("const")]))
        self.assertEqual({"IN_PROGRESS", "DONE"}, allowed)

    def test_schema_declares_delegated_write_scope(self):
        write_by_unit = self.schema["properties"]["scope"]["properties"]["write_by_unit"]
        self.assertEqual("object", write_by_unit["type"])
        self.assertEqual("array", write_by_unit["additionalProperties"]["type"])
        self.assertGreaterEqual(write_by_unit["additionalProperties"]["minItems"], 1)

    def test_schema_requires_done_for_terminal_packets(self):
        terminal = [rule for rule in self.leaf_rules()
                    if set(rule.get("if", {}).get("properties", {}).get("status", {})
                           .get("enum", [])) == set(TERMINAL_PACKET_STATUSES)]
        self.assertTrue(terminal, "schema must branch on terminal packet states")
        then_phase0 = terminal[0]["then"]["properties"]["phase0"]["properties"]["status"]
        self.assertEqual("DONE", then_phase0["const"])

    def test_schema_requires_cross_role_for_delegation(self):
        rules = [rule for rule in self.schema["allOf"]
                 if "write_by_unit" in json.dumps(rule.get("if", {}), ensure_ascii=False)]
        self.assertTrue(rules, "schema must gate write_by_unit on cross_role")
        self.assertIs(True, rules[0]["then"]["properties"]["cross_role"]["const"])

    def leaf_rules(self) -> list[dict]:
        """展开 allOf 中的内层条件分支，便于断言终态/活跃态映射。"""
        rules = []
        for rule in self.schema["allOf"]:
            rules.append(rule)
            rules.extend(rule.get("then", {}).get("allOf", []))
        return rules

    # --- 真校验：Schema 放行 Python 放行的包，拒绝 Python 拒绝的包 -----

    @unittest.skipUnless(JSONSCHEMA_AVAILABLE, "jsonschema not installed")
    def assert_schema(self, packet: dict) -> None:
        import jsonschema
        jsonschema.validate(packet, self.schema)

    @unittest.skipUnless(JSONSCHEMA_AVAILABLE, "jsonschema not installed")
    def assert_schema_rejects(self, packet: dict) -> None:
        import jsonschema
        with self.assertRaises(jsonschema.ValidationError):
            jsonschema.validate(packet, self.schema)

    @unittest.skipUnless(JSONSCHEMA_AVAILABLE, "jsonschema not installed")
    def test_active_packet_accepted_by_both_validators(self):
        self.assertEqual([], validate_packet(self.packet, self.tmp))
        self.assert_schema(self.packet)

    @unittest.skipUnless(JSONSCHEMA_AVAILABLE, "jsonschema not installed")
    def test_closed_packet_accepted_by_both_validators(self):
        self.packet["status"] = "PASS"
        self.packet["phase0"]["status"] = "DONE"
        (self.tmp / "agents/tasks/.active-task.json").unlink()
        self.assertEqual([], validate_packet(self.packet, self.tmp))
        self.assert_schema(self.packet)

    @unittest.skipUnless(JSONSCHEMA_AVAILABLE, "jsonschema not installed")
    def test_delegated_packet_accepted_by_both_validators(self):
        self.packet["scope"]["write"].append("web/apps/agent/src/App.vue")
        self.packet["scope"]["write_by_unit"] = {"vue_developer": ["web/apps/agent/src/App.vue"]}
        self.assertEqual([], validate_packet(self.packet, self.tmp))
        self.assert_schema(self.packet)

    @unittest.skipUnless(JSONSCHEMA_AVAILABLE, "jsonschema not installed")
    def test_fixture_packet_accepted_by_both_validators(self):
        packet = json.loads(FIXTURE_PACKET.read_text(encoding="utf-8"))
        self.assertEqual([], validate_packet(packet))
        self.assert_schema(packet)

    @unittest.skipUnless(JSONSCHEMA_AVAILABLE, "jsonschema not installed")
    def test_schema_rejects_closed_packet_still_in_progress(self):
        self.packet["status"] = "PASS"
        self.assertTrue(validate_packet(self.packet, self.tmp))
        self.assert_schema_rejects(self.packet)

    @unittest.skipUnless(JSONSCHEMA_AVAILABLE, "jsonschema not installed")
    def test_schema_rejects_active_packet_already_done(self):
        self.packet["phase0"]["status"] = "DONE"
        self.assertTrue(validate_packet(self.packet, self.tmp))
        self.assert_schema_rejects(self.packet)

    @unittest.skipUnless(JSONSCHEMA_AVAILABLE, "jsonschema not installed")
    def test_schema_rejects_delegation_without_cross_role(self):
        self.packet["scope"]["write"].append("web/apps/agent/src/App.vue")
        self.packet["scope"]["write_by_unit"] = {"vue_developer": ["web/apps/agent/src/App.vue"]}
        self.packet.pop("cross_role")
        self.assertTrue(validate_packet(self.packet, self.tmp))
        self.assert_schema_rejects(self.packet)

    @unittest.skipUnless(JSONSCHEMA_AVAILABLE, "jsonschema not installed")
    def test_repository_packet_files_match_schema(self):
        """Python 放行的 Phase 0 任务包必须同样通过 Schema；非 Phase 0 包不在本约束内。"""
        accepted = 0
        for path in sorted((ROOT / "agents/tasks").glob("ADV-*.json")):
            packet = json.loads(path.read_text(encoding="utf-8-sig"))
            if not requires_phase0(packet) or validate_packet(packet, ROOT):
                continue
            accepted += 1
            with self.subTest(packet=path.name):
                self.assert_schema(packet)
        self.assertGreater(accepted, 0, "no executable Phase 0 packet found to cross-check")


if __name__ == "__main__":
    unittest.main()
