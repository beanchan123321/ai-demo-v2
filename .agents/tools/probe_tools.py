"""Probe existing executables; never install, authenticate or print credentials."""
from __future__ import annotations

import json
import os
import re
import shutil
import subprocess
from datetime import datetime, timezone
from pathlib import Path

from agent_core import ROOT, read_json


def executable(name: str) -> str | None:
    if os.name == "nt" and name in {"mvn", "npm", "jmeter"}:
        return shutil.which(name + ".cmd") or shutil.which(name + ".bat")
    return shutil.which(name)


def main() -> int:
    rows = []
    for tool in read_json("agents/tools/registry.json")["tools"]:
        row = {"id": tool["id"], "status": "UNVERIFIED", "version": None}
        probe = tool.get("probe")
        if not probe:
            row["reason"] = "MCP availability and auth must be observed in the active session"
        else:
            exe = executable(probe[0])
            if not exe:
                row.update(status="MISSING", reason="executable not found")
            else:
                try:
                    proc = subprocess.run([exe, *probe[1:]], cwd=ROOT, capture_output=True,
                                          encoding="utf-8", errors="replace", timeout=15)
                    output = (proc.stdout + proc.stderr).strip()
                    row.update(status="INSTALLED" if proc.returncode == 0 else "BROKEN",
                               executable=exe, exit_code=proc.returncode, version=output[:1800])
                except (OSError, subprocess.TimeoutExpired) as exc:
                    row.update(status="BROKEN", reason=str(exc))
        # Repository scripts may configure tools outside PATH. Observe those too.
        candidates = []
        if tool["id"] == "java-runtime" and os.environ.get("JAVA_HOME"):
            candidates.append(([str(Path(os.environ["JAVA_HOME"]) / "bin/java.exe"), "-version"], "JAVA_HOME"))
        if tool["id"] == "jmeter":
            script = (ROOT / "scripts/run-jmeter.ps1").read_text(encoding="utf-8")
            match = re.search(r'\[string\]\$JmeterHome\s*=\s*"([^"\n]+)"', script)
            java_home = os.environ.get("JAVA_HOME")
            if match and java_home:
                jar = Path(match.group(1)) / "bin/ApacheJMeter.jar"
                if jar.is_file():
                    candidates.append(([str(Path(java_home) / "bin/java.exe"), "-jar", str(jar), "--version"],
                                       "scripts/run-jmeter.ps1 configured JmeterHome"))
        for argv, source in candidates:
            try:
                fallback = subprocess.run(argv, cwd=ROOT, capture_output=True, encoding="utf-8",
                                          errors="replace", timeout=15)
                if fallback.returncode == 0:
                    row["path_status"] = row["status"]
                    row.update(status="AVAILABLE_CONFIGURED", configured_source=source, configured_argv=argv,
                               configured_version=(fallback.stdout + fallback.stderr).strip()[:1800])
            except (OSError, subprocess.TimeoutExpired):
                continue
        rows.append(row)
    java_home = os.environ.get("JAVA_HOME")
    report = {"at": datetime.now(timezone.utc).isoformat(), "tools": rows,
              "java_home_present": bool(java_home),
              "java_home_executable_exists": bool(java_home and (Path(java_home) / "bin/java.exe").is_file()),
              "note": "installed is not a successful scan, runtime check, license approval or auth proof"}
    out = ROOT / ".artifacts/agent-system/tools.json"
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps({"report": str(out), "tools": [{"id": r["id"], "status": r["status"]}
                                                    for r in rows]}, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
