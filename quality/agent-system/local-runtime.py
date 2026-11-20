"""Start this checkout jar on loopback and verify health/metrics/API commands."""
from __future__ import annotations

import json
import os
import socket
import subprocess
import time
import urllib.error
import urllib.request
from datetime import datetime, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]


def main() -> int:
    directory = ROOT / ".artifacts/agent-system/local-runtime" / datetime.now(timezone.utc).strftime("%Y%m%dT%H%M%S")
    directory.mkdir(parents=True)
    java = Path(os.environ.get("JAVA_HOME", "")) / "bin/java.exe"
    if not java.is_file():
        raise RuntimeError("JAVA_HOME java.exe is required; PATH java is not assumed")
    jars = [f for f in (ROOT / "target").glob("*.jar") if not f.name.endswith(".original")]
    if len(jars) != 1:
        raise RuntimeError(f"expected one built application jar, found {len(jars)}")
    with socket.socket() as probe:
        probe.bind(("127.0.0.1", 0))
        port = probe.getsockname()[1]
    url = f"http://127.0.0.1:{port}"
    argv = [str(java), "-jar", str(jars[0]), "--server.address=127.0.0.1", f"--server.port={port}"]
    report = {"argv": argv, "url": url, "checks": [], "status": "RUNNING"}
    with (directory / "app.stdout.log").open("w", encoding="utf-8") as stdout, \
         (directory / "app.stderr.log").open("w", encoding="utf-8") as stderr:
        app = subprocess.Popen(argv, cwd=ROOT, stdout=stdout, stderr=stderr)
        try:
            deadline = time.monotonic() + 60
            while time.monotonic() < deadline:
                if app.poll() is not None:
                    raise RuntimeError(f"application exited early: {app.returncode}")
                try:
                    with urllib.request.urlopen(url + "/actuator/health", timeout=2) as response:
                        body = response.read().decode("utf-8")
                        if response.status == 200 and json.loads(body).get("status") == "UP":
                            (directory / "health.json").write_text(body, encoding="utf-8")
                            report["checks"].append({"id": "health", "status": "PASS", "http_status": response.status})
                            break
                except (OSError, ValueError, urllib.error.URLError):
                    time.sleep(0.4)
            else:
                raise RuntimeError("application did not become healthy within 60 seconds")
            with urllib.request.urlopen(url + "/actuator/prometheus", timeout=5) as response:
                metrics = response.read().decode("utf-8")
                (directory / "metrics.txt").write_text(metrics, encoding="utf-8")
                ok = response.status == 200 and "jvm_memory_used_bytes" in metrics
                report["checks"].append({"id": "prometheus", "status": "PASS" if ok else "FAIL", "http_status": response.status})
            env = os.environ.copy()
            env["E2E_BASE_URL"] = url
            node = "node"
            commands = [
                ("health-smoke", [node, "node_modules/@playwright/test/cli.js", "test", "-c",
                                  "quality/playwright/playwright.config.js", "--grep", "AC-HEALTH", "--retries=0"]),
                ("newman", [node, "node_modules/newman/bin/newman.js", "run",
                            "quality/postman/ai-demo-v2.postman_collection.json", "-e",
                            "quality/postman/local.postman_environment.json", "--env-var", f"baseUrl={url}",
                            "--reporters", "cli,json", "--reporter-json-export", str(directory / "newman.json")])
            ]
            for name, cmd in commands:
                start = time.monotonic()
                result = subprocess.run(cmd, cwd=ROOT, env=env, capture_output=True, encoding="utf-8",
                                        errors="replace", timeout=90)
                (directory / f"{name}.stdout.log").write_text(result.stdout, encoding="utf-8")
                (directory / f"{name}.stderr.log").write_text(result.stderr, encoding="utf-8")
                report["checks"].append({"id": name, "status": "PASS" if result.returncode == 0 else "FAIL",
                                         "exit_code": result.returncode, "elapsed_seconds": round(time.monotonic()-start, 3)})
            report["status"] = "PASS" if all(c["status"] == "PASS" for c in report["checks"]) else "FAIL"
        except (OSError, ValueError, RuntimeError, subprocess.TimeoutExpired) as exc:
            report.update(status="FAIL", error=str(exc))
        finally:
            if app.poll() is None:
                app.terminate()
                try:
                    app.wait(timeout=15)
                except subprocess.TimeoutExpired:
                    app.kill()
                    app.wait(timeout=5)
            report["app_stopped"] = app.poll() is not None
            (directory / "report.json").write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps({**report, "evidence": directory.relative_to(ROOT).as_posix()}, ensure_ascii=False, indent=2))
    return 0 if report["status"] == "PASS" else 1


if __name__ == "__main__":
    raise SystemExit(main())
