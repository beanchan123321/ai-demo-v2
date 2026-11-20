"""Behavioral regressions for handoff ownership, commands and standard state."""
from __future__ import annotations

import copy
import json
import subprocess
import sys
import unittest
from pathlib import Path
from unittest.mock import patch
import os

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / ".agents/tools"))
from agent_core import conflicts, safe_relative, validate_packet  # noqa: E402


class TaskPacketTests(unittest.TestCase):
    def setUp(self):
        self.packet = json.loads((ROOT / "agents/tasks/ADV-12-HEALTH.json").read_text(encoding="utf-8"))

    def test_real_packet_is_executable(self):
        self.assertEqual([], validate_packet(self.packet))

    def test_receiver_cannot_write_business_code(self):
        self.packet["scope"]["write"].append("src/main/java/ai/demo/v2/core/PlatformInfo.java")
        self.assertTrue(any("ownership" in error for error in validate_packet(self.packet)))

    def test_paths_cannot_escape_or_grant_future_glob_writes(self):
        for path in ("../outside.txt", "quality/../../outside.txt", "C:/Windows/file",
                     "quality/**", "/tmp/file", "quality\\file.txt"):
            with self.subTest(path=path):
                self.assertFalse(safe_relative(path))

    def test_arbitrary_command_is_rejected(self):
        self.packet["verify"] = ["echo success"]
        self.assertTrue(any("unregistered" in e for e in validate_packet(self.packet)))

    def test_tool_from_other_unit_is_rejected(self):
        self.packet["verify"] = ["lint-css"]
        self.assertTrue(any("cannot execute" in e for e in validate_packet(self.packet)))

    def test_nonexistent_context_is_not_a_valid_handoff(self):
        self.packet["context"] = ["docs/architecture/does-not-exist.md"]
        self.assertTrue(any("missing context" in e for e in validate_packet(self.packet)))

    def test_stale_standard_version_is_rejected(self):
        self.packet["standards"][0]["version"] = "99.0.0"
        self.assertTrue(any("stale standard" in e for e in validate_packet(self.packet)))

    def test_draft_cannot_be_silently_treated_as_approved(self):
        self.packet.pop("draft_usage_reason")
        self.assertTrue(any("draft usage" in e for e in validate_packet(self.packet)))

    def test_self_handoff_and_self_review_are_rejected(self):
        self.packet["from"] = self.packet["to"]
        self.packet["independent_reviewer"] = self.packet["to"]
        errors = validate_packet(self.packet)
        self.assertTrue(any("self handoff" in e for e in errors))
        self.assertTrue(any("independent_reviewer" in e for e in errors))

    def test_acceptance_requires_input_and_expected(self):
        self.packet["acceptance"] = [{"id": "AC-1", "input": "HTTP404", "expected": ""}]
        self.assertTrue(any("acceptance" in e for e in validate_packet(self.packet)))

    def test_same_directory_parallel_writers_are_rejected(self):
        other = copy.deepcopy(self.packet)
        other["task_id"] = "ADV-12-OTHER"
        other["scope"]["write"] = ["quality/playwright/tests/another.spec.js"]
        self.assertTrue(conflicts([self.packet, other]))

    def test_distinct_directories_can_run_in_parallel(self):
        other = copy.deepcopy(self.packet)
        other["task_id"] = "ADV-12-OTHER"
        other["scope"]["write"] = ["docs/reviews/ADV-12.md"]
        self.assertEqual([], conflicts([self.packet, other]))

    def test_output_must_be_declared_writable(self):
        self.packet["outputs"].append("docs/reviews/undeclared.md")
        self.assertTrue(any("not declared" in e for e in validate_packet(self.packet)))

    def test_runner_rejects_command_escalation_before_running(self):
        result = subprocess.run([sys.executable, str(ROOT / ".agents/tools/run_task.py"),
                                 str(ROOT / "agents/tasks/ADV-12-HEALTH.json"),
                                 "--commands", "java-verify"], capture_output=True, text=True, cwd=ROOT)
        self.assertEqual(2, result.returncode)
        self.assertIn("exceeds packet", result.stdout)

    def test_runner_rejects_remote_health_target(self):
        result = subprocess.run([sys.executable, str(ROOT / ".agents/tools/run_task.py"),
                                 str(ROOT / "agents/tasks/ADV-12-HEALTH.json"),
                                 "--base-url", "http://example.com"], capture_output=True, text=True, cwd=ROOT)
        self.assertEqual(2, result.returncode)
        self.assertIn("loopback", result.stdout)

    def test_runner_rejects_inherited_remote_target(self):
        with patch.dict(os.environ, {"E2E_BASE_URL": "http://example.com"}):
            result = subprocess.run([sys.executable, str(ROOT / ".agents/tools/run_task.py"),
                                     str(ROOT / "agents/tasks/ADV-12-HEALTH.json")],
                                    capture_output=True, text=True, cwd=ROOT)
        self.assertEqual(2, result.returncode)
        self.assertIn("effective E2E_BASE_URL", result.stdout)


if __name__ == "__main__":
    unittest.main()
