"""Runner evidence must not silently claim task acceptance."""
from __future__ import annotations

import contextlib
import io
import json
import sys
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / ".agents/tools"))
import run_task  # noqa: E402


class RunnerEvidenceTests(unittest.TestCase):
    def run_fixture(self, *, subset=False, missing=False, mutate=False, later_mutation=False):
        # Test-only files stay under ignored artifacts; no repository changes.
        base = ROOT / ".artifacts/agent-system/runner-tests"
        base.mkdir(parents=True, exist_ok=True)
        directory = Path(tempfile.mkdtemp(dir=base))
        (directory / "input.txt").write_text("before", encoding="utf-8")
        if not missing:
            (directory / "output.txt").write_text("actual output", encoding="utf-8")
        packet = {"task_id": "LOCAL-runner", "to": "ai_test_engineer", "verify": ["one", "two"],
                  "outputs": ["output.txt"]}
        filename = directory / "packet.json"
        filename.write_text(json.dumps(packet), encoding="utf-8")
        script = "from pathlib import Path; Path('input.txt').write_text('after')" if mutate else "print('command completed')"
        specs = {key: {"argv": [sys.executable, "-c", script], "inputs": ["input.txt"],
                       "timeout_seconds": 10} for key in ("one", "two")}
        if later_mutation:
            specs["two"] = {"argv": [sys.executable, "-c",
                           "from pathlib import Path; Path('input.txt').write_text('later')"],
                            "inputs": ["output.txt"], "timeout_seconds": 10}
        argv = ["run_task.py", str(filename)] + (["--commands", "one"] if subset else [])
        with patch.object(run_task, "ROOT", directory), patch.object(run_task, "validate_packet", return_value=[]), \
             patch.object(run_task, "commands", return_value=specs), patch.object(sys, "argv", argv), \
             contextlib.redirect_stdout(io.StringIO()):
            # hashes takes the real root by default; redirect it explicitly.
            original = run_task.hashes
            with patch.object(run_task, "hashes", side_effect=lambda patterns: original(patterns, directory)):
                code = run_task.main()
        report = next((directory / ".artifacts/agent-system/runs").glob("*/manifest.json"))
        return code, json.loads(report.read_text(encoding="utf-8"))

    def test_subset_records_all_omitted_required_commands(self):
        code, report = self.run_fixture(subset=True)
        self.assertEqual(0, code)
        self.assertEqual("PARTIAL", report["status"])
        self.assertEqual(["two"], report["not_run"])
        self.assertEqual("NEEDS_REVIEW", report["task_status"])

    def test_absent_delivery_prevents_completed_run_status(self):
        code, report = self.run_fixture(missing=True)
        self.assertEqual(1, code)
        self.assertEqual("NEEDS_REVIEW", report["status"])
        self.assertEqual(["output.txt"], report["missing_outputs"])

    def test_inputs_changing_invalidates_success_evidence(self):
        code, report = self.run_fixture(mutate=True)
        self.assertEqual(1, code)
        self.assertFalse(report["commands"][0]["inputs_unchanged"])
        self.assertEqual("NEEDS_REVIEW", report["status"])

    def test_full_commands_never_automatically_approve_task(self):
        code, report = self.run_fixture()
        self.assertEqual(0, code)
        self.assertEqual("COMMANDS_PASS", report["status"])
        self.assertEqual("NEEDS_REVIEW", report["task_status"])
        self.assertIn("output.txt", report["output_sha256"])

    def test_later_command_cannot_leave_earlier_evidence_valid(self):
        code, report = self.run_fixture(later_mutation=True)
        self.assertEqual(1, code)
        self.assertTrue(report["commands"][0]["inputs_unchanged"])
        self.assertFalse(report["commands"][0]["inputs_current"])
        self.assertEqual("NEEDS_REVIEW", report["status"])


if __name__ == "__main__":
    unittest.main()
