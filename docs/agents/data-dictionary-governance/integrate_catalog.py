import json, hashlib, re, io
from pathlib import Path

ROOT = Path(r'C:\Users\Administrator\IdeaProjects\ai-demo')

def csha(rel):
    data = (ROOT / rel).read_bytes().decode('utf-8').replace('\r\n', '\n').encode('utf-8')
    return hashlib.sha256(data).hexdigest()

def load(rel):
    return json.loads((ROOT / rel).read_text(encoding='utf-8-sig'))

def save(rel, obj):
    (ROOT / rel).write_text(json.dumps(obj, ensure_ascii=False, indent=2) + '\n', encoding='utf-8', newline='\n')

APPROVAL = 'docs/agents/approvals/ADV-12-approved.json'
SPEC_FILE = 'docs/standards/data-warehouse/data-dictionary.md'
STD_FILE = 'docs/standards/data-warehouse/STANDARD.md'

# 1) parse exact rule texts from the specification body
body = (ROOT / SPEC_FILE).read_text(encoding='utf-8-sig')
section = body.split('## 4.', 1)[1].split('## 5.', 1)[0]
parsed = {}
for m in re.finditer(r'^\| (SPEC-DATA-DICTIONARY-\d\d) \| MUST \| (.+?) \| (.+?) \|\s*$', section, re.M):
    parsed[m.group(1)] = (m.group(2), m.group(3))
assert len(parsed) == 8, parsed.keys()

# 2) catalog: approval id/record/sha + verbatim rule texts
cat = load('docs/standards/catalog.json')
spec = next(s for s in cat['specifications'] if s['id'] == 'SPEC-DATA-DICTIONARY')
spec['approval']['id'] = 'ADV-12-APPROVAL-20261121-SPEC-EXT'
spec['approval']['record'] = APPROVAL
spec['approval']['sha256'] = csha(SPEC_FILE)
for rule in spec['rules']:
    req, ver = parsed[rule['id']]
    rule['requirement'] = req
    rule['verification'] = ver
save('docs/standards/catalog.json', cat)

# 3) index: STD-DATA-WAREHOUSE approval sha
idx = load('docs/standards/index.json')
entry = next(e for e in idx['standards'] if e['id'] == 'STD-DATA-WAREHOUSE')
entry['approval']['sha256'] = csha(STD_FILE)
save('docs/standards/index.json', idx)

# 4) validate_design.py coverage 65->66, 544->552
vd = ROOT / '.agents/tools/validate_design.py'
txt = vd.read_text(encoding='utf-8-sig')
txt = txt.replace('len(specs) == 65', 'len(specs) == 66', 1).replace('== 544)', '== 552)', 1)
vd.write_text(txt, encoding='utf-8', newline='\n')

# 5) ADV-12-approved.json: refresh asset hashes, add new assets, recount
appr = load(APPROVAL)
assets = {a['file']: a for a in appr['assets']}
refresh = [
    'AGENTS.md', 'agents/README.md', 'agents/registry.json',
    'docs/standards/LIFECYCLE.md', 'docs/standards/README.md',
    'docs/standards/catalog.json', 'docs/standards/index.json',
    STD_FILE, '.agents/tools/validate_design.py',
]
add = [
    SPEC_FILE,
    'docs/architecture/data/DICTIONARY.md',
    'scripts/gen-dict-md.ps1',
    'docs/agents/approvals/ADV-12-APPROVAL-20261121-DICT.json',
    'docs/agents/data-dictionary-governance/proposal.md',
    'docs/agents/data-dictionary-governance/context.md',
]
for f in refresh:
    assets[f]['sha256'] = csha(f)
for f in add:
    if f not in assets:
        assets[f] = {'file': f, 'sha256': csha(f), 'previous_sha256': None}
appr['assets'] = [assets[k] for k in sorted(assets)]
appr['counts']['approved_assets'] = len(appr['assets'])
save(APPROVAL, appr)

# 6) annex record: canonical hashes + consolidation pointer
annex_rel = 'docs/agents/approvals/ADV-12-APPROVAL-20261121-DICT.json'
annex = load(annex_rel)
annex['consolidated_under'] = APPROVAL
annex['note'] = '校验器以 ADV-12-approved.json 为唯一批准事实源；本记录为数据字典治理扩展的原文与资产摘要留档'
for a in annex['assets']:
    a['sha256'] = csha(a['file'])
save(annex_rel, annex)

# 7) LIFECYCLE wording: point to consolidated approval + annex
lc = ROOT / 'docs/standards/LIFECYCLE.md'
t = lc.read_text(encoding='utf-8-sig')
old = '同日数据字典治理批准新增 SPEC-DATA-DICTIONARY（共66细则），批准记录见 docs/agents/approvals/ADV-12-APPROVAL-20261121-DICT.json。'
new = '同日数据字典治理批准新增 SPEC-DATA-DICTIONARY（共66细则），批准并入 ADV-12-approved.json，扩展原文留档见 docs/agents/approvals/ADV-12-APPROVAL-20261121-DICT.json。'
assert old in t
lc.write_text(t.replace(old, new, 1), encoding='utf-8', newline='\n')

print('catalog integration done')
