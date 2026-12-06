"""ADV-157/ADV-161 Phase 0 规则正负向单测：只校验任务包与 active 指针，不启动服务、不访问 Jira。"""
from __future__ import annotations

import copy
import json
import tempfile
import unittest
from pathlib import Path
from unittest import mock

from agent_core import (ACTIVE_TASK_PATH, is_business_write, requires_phase0,
                        validate_active_task, validate_packet, validate_phase0)

REPO = Path(__file__).resolve().parents[2]
# 校验任务包需要读取的仓库级事实；复制到临时根，用例不受真实活跃指针影响。
HARNESS_FILES = ("agents/registry.json", "agents/tools/registry.json",
                 "docs/workflows/index.json", "docs/standards/index.json")


def isolated_root(root: Path) -> Path:
    for rel in HARNESS_FILES:
        target = root / rel
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes((REPO / rel).read_bytes())
    (root / "AGENTS.md").write_text("", encoding="utf-8")
    return root


def jira_phase0(**overrides):
    data = {
        "provider": "jira",
        "epic_key": "ADV-74",
        "story_key": "ADV-160",
        "task_key": "ADV-161",
        "status": "IN_PROGRESS",
        "assignee": "beanchan",
        "verified_at": "2026-12-03T09:00:00+08:00",
        "verification": ["who_am_i", "jql"],
        "duplicate_check": "NO_DUPLICATE",
    }
    data.update(overrides)
    return data


def local_phase0(**overrides):
    data = {
        "provider": "local",
        "epic_key": "LOCAL-20261203-OFFLINE",
        "story_key": None,
        "task_key": "LOCAL-20261203-OFFLINE-TASK",
        "status": "IN_PROGRESS",
        "assignee": "beanchan",
        "verified_at": "2026-12-03",
        "verification": ["jira_unreachable"],
        "sync_todo": "Jira 恢复后补建真实 ADV 并回填",
    }
    data.update(overrides)
    return data


def active_task(phase0, **overrides):
    data = {
        "epic_key": phase0["epic_key"],
        "story_key": phase0.get("story_key"),
        "task_key": phase0["task_key"],
        "status": "In Progress",
    }
    data.update(overrides)
    return data


def write_active(root: Path, data) -> None:
    target = root / ACTIVE_TASK_PATH
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(json.dumps(data, ensure_ascii=False), encoding="utf-8")


def minimal_packet(write=("docs/review/ADV-157.md",)):
    return {
        "schema_version": 2,
        "task_id": "ADV-157",
        "from": "main_orchestrator",
        "to": "java_developer",
        "goal": "Phase 0 门禁正负向验证",
        "acceptance": [{"id": "AC-1", "input": "x", "expected": "y"}],
        "scope": {"write": list(write)},
        "context": ["AGENTS.md"],
        "verify": ["design-verify"],
        "workflow": "code-review",
        "standards": [{"id": "STD-ORCHESTRATION", "version": "1.2.6", "status": "APPROVED"}],
        "outputs": [list(write)[0]],
        "independent_reviewer": "acceptance",
        "status": "RUNNING",
    }


class BusinessScopeTest(unittest.TestCase):
    def test_business_domains(self):
        for path in ("api/admin-api/A.java", "common/A.java", "gateway/g/A.java",
                     "web/apps/kb/src/A.vue", "ops/docker-compose.yml"):
            self.assertTrue(is_business_write(path), path)
        for path in ("docs/standards/README.md", "agents/tasks/x.json", ".codex/hooks.json", "AGENTS.md"):
            self.assertFalse(is_business_write(path), path)

    def test_requires_phase0(self):
        self.assertTrue(requires_phase0(minimal_packet(write=["api/x.java"])))
        cross_role = minimal_packet(write=["docs/x.md"])
        cross_role["cross_role"] = True
        self.assertTrue(requires_phase0(cross_role))
        self.assertFalse(requires_phase0(minimal_packet()))


class Phase0ValidationTest(unittest.TestCase):
    def test_valid_jira_and_local(self):
        self.assertEqual(validate_phase0(jira_phase0()), [])
        self.assertEqual(validate_phase0(local_phase0()), [])

    def test_pure_technical_task_without_story_is_valid(self):
        self.assertEqual(validate_phase0(jira_phase0(story_key=None)), [])
        self.assertEqual(validate_phase0(jira_phase0(story_key="")), [])

    def test_hierarchy_binding_required(self):
        cases = [
            jira_phase0(epic_key=None),
            jira_phase0(task_key=None),
            jira_phase0(story_key=None, task_key=None),
            jira_phase0(task_key="ADV-74"),
            jira_phase0(task_key="ADV-160"),
            jira_phase0(story_key="ADV-74"),
            jira_phase0(issue_key="ADV-157"),
            jira_phase0(parent_key="ADV-999"),
        ]
        for case in cases:
            self.assertTrue(validate_phase0(case), case)

    def test_legacy_issue_key_must_equal_task_key(self):
        self.assertEqual(validate_phase0(jira_phase0(issue_key="ADV-161")), [])
        self.assertTrue(validate_phase0(jira_phase0(issue_key="ADV-160")))

    def test_forged_or_incomplete_jira(self):
        cases = [
            jira_phase0(task_key="ADV-abc"),
            jira_phase0(task_key="ADV-0"),
            jira_phase0(epic_key="ADV-abc"),
            jira_phase0(status="DONE"),
            jira_phase0(assignee=""),
            jira_phase0(verification=["jql"]),
            jira_phase0(verification=["who_am_i"]),
            jira_phase0(duplicate_check="SKIPPED"),
            jira_phase0(verified_at="昨天"),
        ]
        for case in cases:
            self.assertTrue(validate_phase0(case), case)

    def test_local_fallback_requirements(self):
        self.assertTrue(validate_phase0(local_phase0(sync_todo=" ")))
        self.assertTrue(validate_phase0(local_phase0(verification=["who_am_i"])))
        self.assertTrue(validate_phase0(local_phase0(epic_key="LOCAL-2026-OFFLINE")))
        self.assertTrue(validate_phase0(local_phase0(task_key="LOCAL-2026-OFFLINE")))


class ActiveTaskPointerTest(unittest.TestCase):
    def test_matching_pointer_passes(self):
        phase0 = jira_phase0()
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            write_active(root, active_task(phase0))
            self.assertEqual(validate_active_task(phase0, root), [])

    def test_missing_pointer_is_rejected(self):
        with tempfile.TemporaryDirectory() as tmp:
            errors = validate_active_task(jira_phase0(), Path(tmp))
            self.assertTrue(any(ACTIVE_TASK_PATH in e for e in errors), errors)

    def test_status_and_hierarchy_must_match(self):
        phase0 = jira_phase0()
        broken = [
            active_task(phase0, status="Done"),
            active_task(phase0, status=""),
            active_task(phase0, epic_key="ADV-75"),
            active_task(phase0, task_key="ADV-162"),
            active_task(phase0, story_key="ADV-162"),
            active_task(phase0, task_key=phase0["epic_key"]),
            active_task(phase0, task_key=phase0["story_key"]),
        ]
        for data in broken:
            with tempfile.TemporaryDirectory() as tmp:
                root = Path(tmp)
                write_active(root, data)
                self.assertTrue(validate_active_task(phase0, root), data)

    def test_isolated_story_pointer_is_rejected(self):
        phase0 = jira_phase0(task_key="ADV-160")
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            write_active(root, active_task(phase0))
            errors = validate_active_task(phase0, root)
            self.assertTrue(any("story_key" in e for e in errors), errors)


class PacketGateTest(unittest.TestCase):
    def test_business_packet_without_phase0_fails(self):
        errors = validate_packet(minimal_packet(write=["api/x.java"]))
        self.assertTrue(any("phase0" in error for error in errors), errors)

    def test_business_packet_with_valid_phase0_has_no_phase0_error(self):
        packet = minimal_packet(write=["api/x.java"])
        packet["phase0"] = jira_phase0()
        with mock.patch("agent_core.validate_active_task", return_value=[]):
            errors = [e for e in validate_packet(packet) if "phase0" in e]
        self.assertEqual(errors, [])

    def test_business_packet_without_active_pointer_fails(self):
        packet = minimal_packet(write=["api/x.java"])
        packet["phase0"] = jira_phase0()
        with tempfile.TemporaryDirectory() as tmp:
            errors = validate_packet(packet, isolated_root(Path(tmp)))
        self.assertTrue(any(ACTIVE_TASK_PATH in e for e in errors), errors)

    def test_cross_role_packet_without_phase0_fails(self):
        packet = minimal_packet()
        packet["cross_role"] = True
        errors = validate_packet(packet)
        self.assertTrue(any("phase0" in error for error in errors), errors)

    def test_docs_packet_does_not_require_phase0(self):
        errors = validate_packet(minimal_packet())
        self.assertEqual([e for e in errors if "phase0" in e], [])

    def test_completed_packet_cannot_authorize_business_writes(self):
        # 终态包是交付记录：phase0 仍写 IN_PROGRESS 视为「关闭态没登记」，不得放行写入。
        packet = minimal_packet(write=["api/x.java"])
        packet["phase0"] = jira_phase0()
        packet["status"] = "PASS"
        errors = validate_packet(packet)
        self.assertTrue(any("must be DONE" in error for error in errors), errors)

    def test_closed_packet_with_done_phase0_is_a_record_not_an_authorization(self):
        packet = minimal_packet(write=["api/x.java"])
        packet["phase0"] = jira_phase0(status="DONE")
        packet["status"] = "PASS"
        with mock.patch("agent_core.validate_active_task") as active:
            errors = [e for e in validate_packet(packet) if "phase0" in e]
        self.assertEqual([], errors, errors)
        active.assert_not_called()

    def test_packet_is_not_mutated(self):
        packet = minimal_packet(write=["api/x.java"])
        snapshot = copy.deepcopy(packet)
        validate_packet(packet)
        self.assertEqual(packet, snapshot)


if __name__ == "__main__":
    unittest.main(verbosity=2)
