// Exercise the real smoke command against deterministic loopback responses.
import { spawn } from 'node:child_process';
import { createServer } from 'node:http';
import { mkdir, writeFile } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../..');
const directory = path.join(root, '.artifacts/agent-system/health-regression', Date.now().toString());
await mkdir(directory, { recursive: true });
const scenarios = [
  { id: 'healthy', status: 200, body: '{"status":"UP"}', contentType: 'application/json', expected: 0 },
  { id: 'actuator-json', status: 200, body: '{"status":"UP"}', contentType: 'application/vnd.spring-boot.actuator.v3+json', expected: 0 },
  { id: 'unauthorized', status: 401, body: '{"status":"UP"}', contentType: 'application/json', expected: 1 },
  { id: 'missing', status: 404, body: '{"status":"UP"}', contentType: 'application/json', expected: 1 },
  { id: 'unavailable', status: 503, body: '{"status":"DOWN"}', contentType: 'application/json', expected: 1 },
  { id: 'down', status: 200, body: '{"status":"DOWN"}', contentType: 'application/json', expected: 1 },
  { id: 'invalid-json', status: 200, body: 'not-json', contentType: 'application/json', expected: 1 },
  { id: 'wrong-content-type', status: 200, body: '{"status":"UP"}', contentType: 'text/plain', expected: 1 }
];

function execute(url, outputFile) {
  return new Promise((resolve, reject) => {
    const child = spawn(process.execPath, ['node_modules/@playwright/test/cli.js', 'test',
      '-c', 'quality/playwright/playwright.config.js', '--grep', 'AC-HEALTH',
      '--retries=0', '--reporter=json'], {
      cwd: root, env: { ...process.env, E2E_BASE_URL: url, PLAYWRIGHT_JSON_OUTPUT_FILE: outputFile },
      stdio: ['ignore', 'pipe', 'pipe']
    });
    let stdout = '';
    let stderr = '';
    const timer = setTimeout(() => { child.kill(); reject(new Error('smoke timed out')); }, 30000);
    child.stdout.on('data', chunk => { stdout += chunk; });
    child.stderr.on('data', chunk => { stderr += chunk; });
    child.on('error', error => { clearTimeout(timer); reject(error); });
    child.on('close', code => { clearTimeout(timer); resolve({ code, stdout, stderr }); });
  });
}

const results = [];
for (const scenario of scenarios) {
  const server = createServer((request, response) => {
    if (request.url !== '/actuator/health') { response.writeHead(404); response.end(); return; }
    response.writeHead(scenario.status, { 'Content-Type': scenario.contentType });
    response.end(scenario.body);
  });
  await new Promise((resolve, reject) => { server.once('error', reject); server.listen(0, '127.0.0.1', resolve); });
  try {
    const url = `http://127.0.0.1:${server.address().port}`;
    const output = path.join(directory, scenario.id + '.json');
    const result = await execute(url, output);
    await writeFile(path.join(directory, scenario.id + '.stdout.log'), result.stdout);
    await writeFile(path.join(directory, scenario.id + '.stderr.log'), result.stderr);
    const { readFile } = await import('node:fs/promises');
    const report = JSON.parse(await readFile(output, 'utf8'));
    const stats = report.stats;
    const ranOne = stats && stats.expected + stats.unexpected === 1 && stats.skipped === 0;
    const correct = ranOne && result.code === scenario.expected &&
      (scenario.expected === 0 ? stats.expected === 1 : stats.unexpected === 1);
    results.push({ id: scenario.id, expected_exit: scenario.expected, actual_exit: result.code,
      status: correct ? 'PASS' : 'FAIL', stats, evidence: path.relative(root, output).split(path.sep).join('/') });
  } finally {
    server.closeAllConnections();
    await new Promise(resolve => server.close(resolve));
  }
}
const summary = { status: results.every(r => r.status === 'PASS') ? 'PASS' : 'FAIL', results };
await writeFile(path.join(directory, 'summary.json'), JSON.stringify(summary, null, 2));
console.log(JSON.stringify({ ...summary, directory }, null, 2));
process.exitCode = summary.status === 'PASS' ? 0 : 1;
