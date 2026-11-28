"""Run fixed registered commands with raw evidence; no arbitrary shell input."""
from __future__ import annotations

import argparse
import json
import os
import subprocess
import time
import uuid
from datetime import datetime, timezone
from pathlib import Path
from urllib.parse import urlparse

from agent_core import ROOT, commands, hashes, validate_packet
from probe_tools import executable


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("packet", type=Path)
    parser.add_argument("--base-url", help="optional authorized loopback health target")
    parser.add_argument("--commands", nargs="+", help="subset of this packet verification ids")
    args = parser.parse_args()
    try:
        packet = json.loads(args.packet.read_text(encoding="utf-8-sig"))
        errors = validate_packet(packet)
    except (OSError, ValueError, TypeError, KeyError) as exc:
        print(f"FAIL: invalid packet: {exc}")
        return 2
    if errors:
        print(json.dumps({"status": "FAIL", "errors": errors}, ensure_ascii=False, indent=2))
        return 2
    selected = args.commands or packet["verify"]
    if any(c not in packet["verify"] for c in selected):
        print("FAIL: command subset exceeds packet authorization")
        return 2
    env = os.environ.copy()
    effective_target = args.base_url or env.get("E2E_BASE_URL")
    if "health-smoke" in selected and not effective_target:
        effective_target = "http://localhost:8080"
    if effective_target:
        parsed = urlparse(effective_target)
        if parsed.scheme != "http" or parsed.hostname not in {"localhost", "127.0.0.1", "::1"} or parsed.username or parsed.password:
            print("FAIL: effective E2E_BASE_URL requires credential-free HTTP loopback")
            return 2
        env["E2E_BASE_URL"] = effective_target
    run_id = datetime.now(timezone.utc).strftime("%Y%m%dT%H%M%SZ") + "-" + uuid.uuid4().hex[:8]
    directory = ROOT / ".artifacts/agent-system/runs" / run_id
    directory.mkdir(parents=True)
    manifest = {"schema_version": 1, "run_id": run_id, "task_id": packet["task_id"],
                "executor": packet["to"], "status": "RUNNING", "run_status": "RUNNING",
                "task_status": "NEEDS_REVIEW", "commands": [],
                "required_commands": packet["verify"], "selected_commands": selected,
                "packet_sha256": hashes([args.packet.resolve().relative_to(ROOT).as_posix()]),
                "target": effective_target, "started_at": datetime.now(timezone.utc).isoformat()}
    command_map = commands()
    for command_id in selected:
        spec = command_map[command_id]
        argv = spec["argv"]
        before = hashes(spec["inputs"])
        row = {"id": command_id, "argv": argv, "cwd": str(ROOT), "input_sha256": before}
        start = time.monotonic()
        exe = executable(argv[0])
        stdout = ""
        stderr = ""
        if not exe:
            row.update(status="BLOCKED", exit_code=None, reason="executable not found")
        else:
            try:
                proc = subprocess.run([exe, *argv[1:]], cwd=ROOT, env=env, capture_output=True,
                                      encoding="utf-8", errors="replace", timeout=spec["timeout_seconds"])
                stdout, stderr = proc.stdout, proc.stderr
                row.update(status="PASS" if proc.returncode == 0 else "FAIL", exit_code=proc.returncode)
            except subprocess.TimeoutExpired as exc:
                stdout = exc.stdout.decode("utf-8", "replace") if isinstance(exc.stdout, bytes) else (exc.stdout or "")
                stderr = exc.stderr.decode("utf-8", "replace") if isinstance(exc.stderr, bytes) else (exc.stderr or "")
                row.update(status="BLOCKED", exit_code=None, reason="command timed out")
            except OSError as exc:
                row.update(status="BLOCKED", exit_code=None, reason=str(exc))
        row["elapsed_seconds"] = round(time.monotonic() - start, 3)
        row["inputs_unchanged"] = before == hashes(spec["inputs"])
        if not row["inputs_unchanged"] and row["status"] == "PASS":
            row.update(status="NEEDS_REVIEW", reason="command inputs changed while evidence was being produced")
        for stream, content in (("stdout", stdout), ("stderr", stderr)):
            outfile = directory / f"{command_id}.{stream}.log"
            outfile.write_text(content, encoding="utf-8")
            row[stream] = outfile.relative_to(ROOT).as_posix()
        manifest["commands"].append(row)
        (directory / "manifest.json").write_text(json.dumps(manifest, ensure_ascii=False, indent=2), encoding="utf-8")
        if row["status"] != "PASS":
            break
    # Later commands or a concurrent writer can invalidate earlier evidence.
    for row in manifest["commands"]:
        row["inputs_current"] = row["input_sha256"] == hashes(command_map[row["id"]]["inputs"])
        if row["status"] == "PASS" and not row["inputs_current"]:
            row.update(status="NEEDS_REVIEW", reason="inputs changed after this command completed")
    manifest["run_status"] = "PASS" if all(r["status"] == "PASS" for r in manifest["commands"]) else next(
        r["status"] for r in manifest["commands"] if r["status"] != "PASS")
    manifest["not_run"] = [c for c in packet["verify"] if c not in {r["id"] for r in manifest["commands"]}]
    manifest["missing_outputs"] = [rel for rel in packet["outputs"] if not (ROOT / rel).is_file()]
    manifest["output_sha256"] = hashes([rel for rel in packet["outputs"] if (ROOT / rel).is_file()])
    if manifest["run_status"] != "PASS":
        manifest["status"] = manifest["run_status"]
    elif manifest["missing_outputs"]:
        manifest["status"] = "NEEDS_REVIEW"
    elif manifest["not_run"]:
        manifest["status"] = "PARTIAL"
    else:
        manifest["status"] = "COMMANDS_PASS"
    # Commands and file presence do not decide acceptance criteria. Only an
    # independent reviewer can approve task completion, outside this runner.
    manifest["task_status"] = "FAIL" if manifest["run_status"] == "FAIL" else (
        "BLOCKED" if manifest["run_status"] == "BLOCKED" else "NEEDS_REVIEW")
    manifest["finished_at"] = datetime.now(timezone.utc).isoformat()
    (directory / "manifest.json").write_text(json.dumps(manifest, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps({"status": manifest["status"], "run_status": manifest["run_status"],
                      "task_status": manifest["task_status"],
                      "manifest": (directory / "manifest.json").relative_to(ROOT).as_posix(),
                      "commands": [{"id": r["id"], "status": r["status"], "exit_code": r["exit_code"],
                                    "seconds": r["elapsed_seconds"]} for r in manifest["commands"]],
                      "not_run": manifest["not_run"], "missing_outputs": manifest["missing_outputs"]},
                     ensure_ascii=False, indent=2))
    return 0 if manifest["run_status"] == "PASS" and not manifest["missing_outputs"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
