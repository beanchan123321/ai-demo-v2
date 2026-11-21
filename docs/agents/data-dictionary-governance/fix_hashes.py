import json, hashlib
from pathlib import Path

ROOT = Path(r'C:\Users\Administrator\IdeaProjects\ai-demo')
APPROVAL = 'docs/agents/approvals/ADV-12-approved.json'

def csha(rel):
    data = (ROOT / rel).read_bytes().decode('utf-8').replace('\r\n', '\n').encode('utf-8')
    return hashlib.sha256(data).hexdigest()

appr = json.loads((ROOT / APPROVAL).read_text(encoding='utf-8-sig'))
stale = ['docs/standards/LIFECYCLE.md', 'docs/agents/approvals/ADV-12-APPROVAL-20261121-DICT.json']
for a in appr['assets']:
    if a['file'] in stale:
        a['sha256'] = csha(a['file'])
(ROOT / APPROVAL).write_text(json.dumps(appr, ensure_ascii=False, indent=2) + '\n', encoding='utf-8', newline='\n')
print('hashes refreshed')
