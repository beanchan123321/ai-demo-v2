"""ADV-157 Phase 0 规则正负向单测：只校验任务包，不启动服务、不访问 Jira。"""
from __future__ import annotations

import copy
import unittest

from agent_core import is_business_write, requires_phase0, validate_packet, validate_phase0


def jira_phase0(**overrides):
    data = {
        "provider": "jira",
        "issue_key": "ADV-157",
        "status": "IN_PROGRESS",
        "assignee": "beanchan",
        "verified_at": "2026-12-03T09:00:00+08:00",
        "verification": ["who_am_i", "jql"],
        "parent_key": "ADV-74",
        "duplicate_check": "NO_DUPLICATE",
    }
    data.update(overrides)
    return data


def local_phase0(**overrides):
    data = {
        "provider": "local",
        "issue_key": "LOCAL-20261203-OFFLINE",
        "status": "IN_PROGRESS",
        "assignee": "beanchan",
        "verified_at": "2026-12-03",
        "verification": ["jira_unreachable"],
        "sync_todo": "Jira 恢复后补建真实 ADV 并回填",
    }
    data.update(overrides)
    return data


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
        "standards": [{"id": "STD-ORCHESTRATION", "version": "1.2.5", "status": "APPROVED"}],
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

    def test_forged_or_incomplete_jira(self):
        cases = [
            jira_phase0(issue_key="ADV-abc"),
            jira_phase0(issue_key="ADV-0"),
            jira_phase0(status="DONE"),
            jira_phase0(assignee=""),
            jira_phase0(verification=["jql"]),
            jira_phase0(verification=["who_am_i"]),
            jira_phase0(parent_key=""),
            jira_phase0(duplicate_check="SKIPPED"),
            jira_phase0(verified_at="昨天"),
        ]
        for case in cases:
            self.assertTrue(validate_phase0(case), case)

    def test_local_fallback_requirements(self):
        self.assertTrue(validate_phase0(local_phase0(sync_todo=" ")))
        self.assertTrue(validate_phase0(local_phase0(verification=["who_am_i"])))
        self.assertTrue(validate_phase0(local_phase0(issue_key="LOCAL-2026-OFFLINE")))


class PacketGateTest(unittest.TestCase):
    def test_business_packet_without_phase0_fails(self):
        errors = validate_packet(minimal_packet(write=["api/x.java"]))
        self.assertTrue(any("phase0" in error for error in errors), errors)

    def test_business_packet_with_valid_phase0_has_no_phase0_error(self):
        packet = minimal_packet(write=["api/x.java"])
        packet["phase0"] = jira_phase0()
        errors = [e for e in validate_packet(packet) if "phase0" in e]
        self.assertEqual(errors, [])

    def test_cross_role_packet_without_phase0_fails(self):
        packet = minimal_packet()
        packet["cross_role"] = True
        errors = validate_packet(packet)
        self.assertTrue(any("phase0" in error for error in errors), errors)

    def test_docs_packet_does_not_require_phase0(self):
        errors = validate_packet(minimal_packet())
        self.assertEqual([e for e in errors if "phase0" in e], [])

    def test_completed_packet_cannot_authorize_business_writes(self):
        packet = minimal_packet(write=["api/x.java"])
        packet["phase0"] = jira_phase0()
        packet["status"] = "PASS"
        errors = validate_packet(packet)
        self.assertTrue(any("READY or RUNNING" in error for error in errors), errors)

    def test_packet_is_not_mutated(self):
        packet = minimal_packet(write=["api/x.java"])
        snapshot = copy.deepcopy(packet)
        validate_packet(packet)
        self.assertEqual(packet, snapshot)


if __name__ == "__main__":
    unittest.main(verbosity=2)
