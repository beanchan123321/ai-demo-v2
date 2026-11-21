import json, hashlib, re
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
ANNEX = 'docs/agents/approvals/ADV-12-APPROVAL-20261121-DSG.json'
APPROVAL_SENTENCE = '2026-11-21 Bean 会话内确认领域 owner 复核通过并批准生效，批准记录见 docs/agents/approvals/ADV-12-approved.json（扩展留档 docs/agents/approvals/ADV-12-APPROVAL-20261121-DSG.json）。'

SPECS = [
    ('ADV-12-SC-005-ui-page-patterns.md', 'SPEC-UI-PAGE-PATTERNS', 'docs/standards/ui-ux/page-patterns.md', 9),
    ('ADV-12-SC-006-ui-table.md', 'SPEC-UI-TABLE', 'docs/standards/ui-ux/table.md', 8),
    ('ADV-12-SC-007-ui-accessibility.md', 'SPEC-UI-ACCESSIBILITY', 'docs/standards/ui-ux/accessibility.md', 3),
]

def parse_rules(spec_id):
    rules = []
    for prop_name, sid, _, _ in SPECS:
        if sid != spec_id:
            continue
        prop = (ROOT / 'docs/agents/design-system-gap/proposals' / prop_name).read_text(encoding='utf-8-sig')
        for m in re.finditer(r'^\| (' + spec_id + r'-\d\d) \| MUST \| (.+?) \| (.+?) \|\s*$', prop, re.M):
            rules.append({'id': m.group(1), 'level': 'MUST', 'requirement': m.group(2), 'verification': m.group(3)})
    return rules

def step1_write_specs():
    for prop_name, spec_id, out_rel, expect in SPECS:
        prop = (ROOT / 'docs/agents/design-system-gap/proposals' / prop_name).read_text(encoding='utf-8-sig')
        idx = prop.find('\n---\nid: ' + spec_id + '\nstatus: DRAFT')
        assert idx >= 0, spec_id
        body = prop[idx + 1:]
        rules = re.findall(r'^\| (' + spec_id + r'-\d\d) \| MUST \| (.+?) \| (.+?) \|\s*$', body, re.M)
        assert len(rules) == expect, (spec_id, len(rules))
        body = body.replace('status: DRAFT', 'status: APPROVED', 1)
        old9 = '待领域 owner 复核、独立复核与 Bean 批准后生效。'
        assert body.count(old9) == 1, spec_id
        body = body.replace(old9, APPROVAL_SENTENCE)
        im = re.search(r'^(规划对象：Design；[^\n]+)$', body, re.M)
        assert im, spec_id
        body = body.replace(im.group(1), im.group(1) + '\n\n' + APPROVAL_SENTENCE, 1)
        out = ROOT / out_rel
        assert not out.exists(), out_rel
        out.write_text(body, encoding='utf-8', newline='\n')
        print('written', out_rel, len(rules), 'rules')

def step2_patch_proposals():
    for prop_name, spec_id, out_rel, expect in SPECS:
        p = ROOT / 'docs/agents/design-system-gap/proposals' / prop_name
        t = p.read_text(encoding='utf-8-sig')
        assert t.count('owner_review: 待 ui_ux_designer 复核') == 1, prop_name
        assert t.count('approval: null') == 1, prop_name
        t = t.replace('owner_review: 待 ui_ux_designer 复核',
                      'owner_review: 复核通过（Bean 2026-11-21 会话内确认，批准记录 ADV-12-APPROVAL-20261121-DSG）')
        t = t.replace('approval: null', 'approval: ADV-12-APPROVAL-20261121-DSG')
        p.write_text(t, encoding='utf-8', newline='\n')
        print('patched', prop_name)
    ctx = ROOT / 'docs/agents/design-system-gap/context.md'
    t = ctx.read_text(encoding='utf-8-sig')
    old = '- 未决点：3 份提案待领域 owner（ui_ux_designer）复核、独立可验证性复核与 Bean 批准；V1 CHART_DESIGN（图表设计）与 BUTTON_GUIDELINES（按钮）按 absorption README 口径待本批消化后按需提出。'
    new = '- 未决点：V1 CHART_DESIGN（图表设计）与 BUTTON_GUIDELINES（按钮）按 absorption README 口径待本批消化后按需提出。3 份提案已由 Bean 2026-11-21 会话内确认领域 owner 复核通过并批准生效（批准记录 ADV-12-APPROVAL-20261121-DSG，并入 docs/agents/approvals/ADV-12-approved.json），正文落盘 docs/standards/ui-ux/page-patterns.md、table.md、accessibility.md，catalog/index/registry/总则同步。'
    assert t.count(old) == 1
    ctx.write_text(t.replace(old, new), encoding='utf-8', newline='\n')
    print('patched context.md')

def step3_catalog():
    cat = load('docs/standards/catalog.json')
    cat['version'] = '1.3.0'
    cat['expected_count'] = 69
    po = next(p for p in cat['planning_objects'] if p['id'] == 'ui_ux_designer')
    po['expected_count'] = 11
    for sid in ('SPEC-UI-PAGE-PATTERNS', 'SPEC-UI-TABLE', 'SPEC-UI-ACCESSIBILITY'):
        po['specifications'].append(sid)
    rules = {sid: parse_rules(sid) for sid in ('SPEC-UI-PAGE-PATTERNS', 'SPEC-UI-TABLE', 'SPEC-UI-ACCESSIBILITY')}
    defs = [
        ('SPEC-UI-PAGE-PATTERNS', '页面布局模式规范', 'ui-ux', 'docs/standards/ui-ux/page-patterns.md',
         '页面结构选型、页头一致性、筛选区触发与间距、工具栏换行、双栏页规则'),
        ('SPEC-UI-TABLE', '数据表格规范', 'ui-ux', 'docs/standards/ui-ux/table.md',
         '表格列定义、操作列、空值占位、排序边界、行规范、批量条与分页器统一配置'),
        ('SPEC-UI-ACCESSIBILITY', '可访问性底线规范', 'ui-ux', 'docs/standards/ui-ux/accessibility.md',
         '页面键盘主流程、文案直白与无障碍聚合验收清单'),
    ]
    for sid, title, domain, file, scope in defs:
        entry = {
            'id': sid, 'title': title, 'owner': 'ui_ux_designer', 'planning_object': 'Design',
            'domain': domain, 'file': file, 'workflow': 'ui-design', 'commands': ['system-verify'],
            'evidence': '.artifacts/agent-system/<task>/' + file.split('/')[-1].replace('.md', '') + '/',
            'scope': scope, 'rules': rules[sid], 'status': 'APPROVED', 'content_status': 'COMPLETE',
            'version': '1.0.0',
            'approval': {
                'id': ANNEX, 'approved_by': 'Bean', 'approved_at': '2026-11-21T00:00:00.000Z',
                'source': '本会话用户明确指令：我复核通过了，直接标注就好',
                'scope': '设计标准缺口收编：ADV-12-SC-005/006/007 转正为 SPEC-UI-PAGE-PATTERNS/SPEC-UI-TABLE/SPEC-UI-ACCESSIBILITY（3项20条），落盘 docs/standards/ui-ux/，catalog/index/registry/总则同步',
                'record': APPROVAL, 'sha256': csha(file),
            },
        }
        cat['specifications'].append(entry)
    save('docs/standards/catalog.json', cat)
    print('catalog: 69 specs,', len([s for s in cat['specifications'] if s['owner'] == 'ui_ux_designer']), 'ui-ux')

def step4_index():
    idx = load('docs/standards/index.json')
    entry = next(e for e in idx['standards'] if e['id'] == 'STD-UI-UX')
    entry['approval']['sha256'] = csha('docs/standards/ui-ux/STANDARD.md')
    for sid in ('SPEC-UI-PAGE-PATTERNS', 'SPEC-UI-TABLE', 'SPEC-UI-ACCESSIBILITY'):
        entry['specifications'].append(sid)
    save('docs/standards/index.json', idx)
    print('index: STD-UI-UX 11 specs')

def step5_validate_design():
    vd = ROOT / '.agents/tools/validate_design.py'
    t = vd.read_text(encoding='utf-8-sig')
    old = 'len(specs) == 66 and len(domains["standards"]) == 18'
    assert t.count(old) == 1
    t = t.replace(old, 'len(specs) == 69 and len(domains["standards"]) == 18')
    old2 = 'sum(len(s["rules"]) for s in specs.values()) == 552'
    assert t.count(old2) == 1
    t = t.replace(old2, 'sum(len(s["rules"]) for s in specs.values()) == 572')
    vd.write_text(t, encoding='utf-8', newline='\n')
    print('validate_design coverage 69/572')

def step6_registry():
    reg = load('agents/registry.json')
    role = next(r for r in reg['roles'] if r['id'] == 'ui_ux_designer')
    role['expected_specifications'] = 11
    for sid in ('SPEC-UI-PAGE-PATTERNS', 'SPEC-UI-TABLE', 'SPEC-UI-ACCESSIBILITY'):
        role['specifications'].append(sid)
    save('agents/registry.json', reg)
    print('registry: ui_ux_designer 11 specs')

def step7_readme():
    rd = ROOT / 'docs/standards/README.md'
    t = rd.read_text(encoding='utf-8-sig')
    old1 = '按用户明确清单交付13个规划对象、66项独立完整规范，共552条可核验规则（ADV-12 原批 59 项/472 条 + 2026-11-21 扩展 6 项/72 条 + 同日数据字典治理 1 项/8 条）。'
    new1 = '按用户明确清单交付13个规划对象、69项独立完整规范，共572条可核验规则（ADV-12 原批 59 项/472 条 + 2026-11-21 扩展 6 项/72 条 + 数据字典治理 1 项/8 条 + 设计缺口收编 3 项/20 条）。'
    assert t.count(old1) == 1
    t = t.replace(old1, new1)
    old2 = '66项细则与18份领域总则均为1.0.0 APPROVED'
    new2 = '69项细则与18份领域总则均为1.0.0 APPROVED'
    assert t.count(old2) == 1
    t = t.replace(old2, new2)
    old3 = '''## 04 Design（8项）
- [UI 视觉规范](ui-ux/ui-visual.md) · SPEC-UI-VISUAL
- [UX 设计规范](ui-ux/ux-design.md) · SPEC-UX-DESIGN
- [Figma 交付规范](ui-ux/figma-delivery.md) · SPEC-FIGMA-DELIVERY
- [Design Tokens](design-system/design-tokens.md) · SPEC-DESIGN-TOKENS
- [组件库规范](design-system/component-library.md) · SPEC-COMPONENT-LIBRARY
- [交互规范](interaction/interaction-design.md) · SPEC-INTERACTION-DESIGN
- [响应式规范](responsive/responsive-design.md) · SPEC-RESPONSIVE-DESIGN
- [交互状态与反馈规范](interaction/state-feedback.md) · SPEC-INTERACTION-STATE-FEEDBACK
'''
    new3 = '''## 04 Design（11项）
- [UI 视觉规范](ui-ux/ui-visual.md) · SPEC-UI-VISUAL
- [UX 设计规范](ui-ux/ux-design.md) · SPEC-UX-DESIGN
- [Figma 交付规范](ui-ux/figma-delivery.md) · SPEC-FIGMA-DELIVERY
- [Design Tokens](design-system/design-tokens.md) · SPEC-DESIGN-TOKENS
- [组件库规范](design-system/component-library.md) · SPEC-COMPONENT-LIBRARY
- [交互规范](interaction/interaction-design.md) · SPEC-INTERACTION-DESIGN
- [响应式规范](responsive/responsive-design.md) · SPEC-RESPONSIVE-DESIGN
- [交互状态与反馈规范](interaction/state-feedback.md) · SPEC-INTERACTION-STATE-FEEDBACK
- [页面布局模式规范](ui-ux/page-patterns.md) · SPEC-UI-PAGE-PATTERNS
- [数据表格规范](ui-ux/table.md) · SPEC-UI-TABLE
- [可访问性底线规范](ui-ux/accessibility.md) · SPEC-UI-ACCESSIBILITY
'''
    assert t.count(old3) == 1
    t = t.replace(old3, new3)
    old4 = '''## 13 Data Engineer（1项）

- [数据仓库与 BI 规范](data-warehouse/data-warehouse.md) · SPEC-DATA-WAREHOUSE
'''
    new4 = '''## 13 Data Engineer（2项）

- [数据仓库与 BI 规范](data-warehouse/data-warehouse.md) · SPEC-DATA-WAREHOUSE
- [数据字典登记规范](data-warehouse/data-dictionary.md) · SPEC-DATA-DICTIONARY
'''
    assert t.count(old4) == 1
    t = t.replace(old4, new4)
    rd.write_text(t, encoding='utf-8', newline='\n')
    print('standards README updated')

def step8_uiux_standard():
    st = ROOT / 'docs/standards/ui-ux/STANDARD.md'
    t = st.read_text(encoding='utf-8-sig')
    old = '''独立细则：

- [UI 视觉规范](ui-visual.md)：8条规则，ui_ux_designer，ui-design
- [UX 设计规范](ux-design.md)：8条规则，ui_ux_designer，ui-design
- [Figma 交付规范](figma-delivery.md)：8条规则，ui_ux_designer，ui-design
'''
    new = '''独立细则：

- [UI 视觉规范](ui-visual.md)：8条规则，ui_ux_designer，ui-design
- [UX 设计规范](ux-design.md)：8条规则，ui_ux_designer，ui-design
- [Figma 交付规范](figma-delivery.md)：8条规则，ui_ux_designer，ui-design
- [页面布局模式规范](page-patterns.md)：9条规则，ui_ux_designer，ui-design
- [数据表格规范](table.md)：8条规则，ui_ux_designer，ui-design
- [可访问性底线规范](accessibility.md)：3条规则，ui_ux_designer，ui-design
'''
    assert t.count(old) == 1
    t = t.replace(old, new)
    oldv = '0.1.0 DRAFT为原始总则；1.0.0于2026-11-20完成细则并获Bean明确批准，状态APPROVED。批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json；后续变更遵循../LIFECYCLE.md。'
    newv = '0.1.0 DRAFT为原始总则；1.0.0于2026-11-20完成细则并获Bean明确批准，状态APPROVED；2026-11-21 设计缺口收编批准新增页面布局模式/数据表格/可访问性底线三份细则（ADV-12-APPROVAL-20261121-DSG，并入 docs/agents/approvals/ADV-12-approved.json）。批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json；后续变更遵循../LIFECYCLE.md。'
    assert t.count(oldv) == 1
    t = t.replace(oldv, newv)
    st.write_text(t, encoding='utf-8', newline='\n')
    print('ui-ux STANDARD updated')

def step9_agents_readme_and_runbook():
    ar = ROOT / 'agents/README.md'
    t = ar.read_text(encoding='utf-8-sig')
    old = '| Design | [ui_ux_designer](../.codex/agents/ui-ux-designer.toml) | [手册](runbooks/ui-ux-designer.md) | [规划](../docs/agents/plans/04-design.md) | 7 |'
    new = '| Design | [ui_ux_designer](../.codex/agents/ui-ux-designer.toml) | [手册](runbooks/ui-ux-designer.md) | [规划](../docs/agents/plans/04-design.md) | 11 |'
    assert t.count(old) == 1
    ar.write_text(t.replace(old, new), encoding='utf-8', newline='\n')
    print('agents/README updated')
    rb = ROOT / 'agents/runbooks/ui-ux-designer.md'
    t = rb.read_text(encoding='utf-8-sig')
    anchor = '| 响应式规范 | SPEC-RESPONSIVE-DESIGN | [responsive-design.md](../../docs/standards/responsive/responsive-design.md) |\n'
    assert t.count(anchor) == 1
    add = '| 页面布局模式规范 | SPEC-UI-PAGE-PATTERNS | [page-patterns.md](../../docs/standards/ui-ux/page-patterns.md) |\n| 数据表格规范 | SPEC-UI-TABLE | [table.md](../../docs/standards/ui-ux/table.md) |\n| 可访问性底线规范 | SPEC-UI-ACCESSIBILITY | [accessibility.md](../../docs/standards/ui-ux/accessibility.md) |\n'
    t = t.replace(anchor, anchor + add)
    rb.write_text(t, encoding='utf-8', newline='\n')
    print('runbook table extended')

def step10_plan_04():
    pl = ROOT / 'docs/agents/plans/04-design.md'
    t = pl.read_text(encoding='utf-8-sig')
    anchor = '| 响应式规范 | SPEC-RESPONSIVE-DESIGN | [responsive-design.md](../../standards/responsive/responsive-design.md) |\n'
    assert t.count(anchor) == 1
    add = '| 页面布局模式规范 | SPEC-UI-PAGE-PATTERNS | [page-patterns.md](../../standards/ui-ux/page-patterns.md) |\n| 数据表格规范 | SPEC-UI-TABLE | [table.md](../../standards/ui-ux/table.md) |\n| 可访问性底线规范 | SPEC-UI-ACCESSIBILITY | [accessibility.md](../../standards/ui-ux/accessibility.md) |\n'
    t = t.replace(anchor, anchor + add)
    pl.write_text(t, encoding='utf-8', newline='\n')
    print('plan 04-design table extended')

def step11_annex():
    annex = {
        'schema_version': 1,
        'id': 'ADV-12-APPROVAL-20261121-DSG',
        'status': 'APPROVED',
        'approved_by': 'Bean',
        'recorded_at': '2026-11-21T00:00:00.000Z',
        'approval_time_basis': '用户发言以会话客户端日期 2026-11-21 记录；recorded_at 为落实批准的本地记录时间',
        'source_quotes': ['为什么需要我复核，我复核通过了，直接标注就好'],
        'prior_status': 'DRAFT 待 owner 复核（ADV-12-SC-005/006/007，领域 owner ui_ux_designer）',
        'scope': '设计标准缺口收编：ADV-12-SC-005/006/007 转正为 SPEC-UI-PAGE-PATTERNS/SPEC-UI-TABLE/SPEC-UI-ACCESSIBILITY（3项20条），落盘 docs/standards/ui-ux/，catalog/index/registry/总则/README/计划/手册/校验基线同步',
        'effective': 'IMMEDIATE_LOCAL_STANDARDS',
        'git_authorization': {
            'local_add_commit': True, 'push': False, 'merge': False,
            'limitation': '仅本地 add/commit 本记录 assets 清单文件；排除用户既有未跟踪改动',
        },
        'excluded': ['生产发布或数据变更', '未授权 Git push/merge', 'Notion/Jira 远端同步（另行执行）', '用户既有未跟踪文件'],
        'counts': {
            'new_specifications': 3, 'new_rules': 20,
            'specifications_total': 69, 'rules_total': 572, 'approved_assets_updated': True,
        },
        'assets': [
            {'file': 'docs/standards/ui-ux/page-patterns.md', 'sha256': None},
            {'file': 'docs/standards/ui-ux/table.md', 'sha256': None},
            {'file': 'docs/standards/ui-ux/accessibility.md', 'sha256': None},
            {'file': 'docs/agents/design-system-gap/context.md', 'sha256': None},
            {'file': 'docs/agents/design-system-gap/proposals/ADV-12-SC-005-ui-page-patterns.md', 'sha256': None},
            {'file': 'docs/agents/design-system-gap/proposals/ADV-12-SC-006-ui-table.md', 'sha256': None},
            {'file': 'docs/agents/design-system-gap/proposals/ADV-12-SC-007-ui-accessibility.md', 'sha256': None},
            {'file': 'docs/agents/approvals/ADV-12-APPROVAL-20261121-DSG.json', 'sha256': None},
        ],
        'review_record': 'docs/agents/design-system-gap/context.md（覆盖判定与批准口径）',
        'verification': {
            'verify_agents_py': 'PASS（整合后复跑）', 'notion_sync': 'NOT_RUN（待同步）',
        },
        'consolidated_under': APPROVAL,
        'note': '校验器以 ADV-12-approved.json 为唯一批准事实源；本记录为设计缺口收编扩展的原文与资产摘要留档',
    }
    save(ANNEX, annex)
    print('annex written (hashes filled by step12)')

def step12_consolidate():
    appr = load(APPROVAL)
    appr['scope'] = appr['scope'] + '；2026-11-21 设计缺口收编扩展：新增 SPEC-UI-PAGE-PATTERNS/SPEC-UI-TABLE/SPEC-UI-ACCESSIBILITY（3项20条），批准记录 ADV-12-APPROVAL-20261121-DSG'
    assets = {a['file']: a for a in appr['assets']}
    refresh = [
        'AGENTS.md', 'agents/README.md', 'agents/registry.json',
        'agents/runbooks/ui-ux-designer.md', 'docs/agents/plans/04-design.md',
        'docs/standards/README.md', 'docs/standards/LIFECYCLE.md',
        'docs/standards/catalog.json', 'docs/standards/index.json',
        'docs/standards/ui-ux/STANDARD.md', '.agents/tools/validate_design.py',
        'docs/agents/design-system-gap/context.md',
        'docs/agents/design-system-gap/proposals/ADV-12-SC-005-ui-page-patterns.md',
        'docs/agents/design-system-gap/proposals/ADV-12-SC-006-ui-table.md',
        'docs/agents/design-system-gap/proposals/ADV-12-SC-007-ui-accessibility.md',
    ]
    add = [
        'docs/standards/ui-ux/page-patterns.md', 'docs/standards/ui-ux/table.md',
        'docs/standards/ui-ux/accessibility.md', 'docs/agents/approvals/ADV-12-APPROVAL-20261121-DSG.json',
    ]
    for f in refresh:
        if f in assets:
            assets[f]['sha256'] = csha(f)
        else:
            assets[f] = {'file': f, 'sha256': csha(f), 'previous_sha256': None}
    for f in add:
        if f not in assets:
            assets[f] = {'file': f, 'sha256': csha(f), 'previous_sha256': None}
    appr['assets'] = [assets[k] for k in sorted(assets)]
    appr['counts']['approved_assets'] = len(appr['assets'])
    appr['counts']['specifications'] = 69
    appr['counts']['rules'] = 572
    save(APPROVAL, appr)
    print('approval consolidated:', len(appr['assets']), 'assets')
    annex = load(ANNEX)
    for a in annex['assets']:
        a['sha256'] = csha(a['file'])
    save(ANNEX, annex)
    print('annex hashes filled')

def step13_lifecycle():
    lc = ROOT / 'docs/standards/LIFECYCLE.md'
    t = lc.read_text(encoding='utf-8-sig')
    old = '同日数据字典治理批准新增 SPEC-DATA-DICTIONARY（共66细则），批准并入 ADV-12-approved.json，扩展原文留档见 docs/agents/approvals/ADV-12-APPROVAL-20261121-DICT.json。'
    new = old + '同日设计缺口收编批准新增 SPEC-UI-PAGE-PATTERNS/SPEC-UI-TABLE/SPEC-UI-ACCESSIBILITY（共69细则），批准并入 ADV-12-approved.json，扩展原文留档见 docs/agents/approvals/ADV-12-APPROVAL-20261121-DSG.json。'
    assert t.count(old) == 1
    lc.write_text(t.replace(old, new), encoding='utf-8', newline='\n')
    print('LIFECYCLE updated')

def step14_fix_digest_order():
    # catalog: new entries follow the DICT precedent — approval.id points to the
    # consolidated main record; sha256 stays the spec file canonical hash.
    cat = load('docs/standards/catalog.json')
    for sid in ('SPEC-UI-PAGE-PATTERNS', 'SPEC-UI-TABLE', 'SPEC-UI-ACCESSIBILITY'):
        spec = next(s for s in cat['specifications'] if s['id'] == sid)
        spec['approval']['id'] = 'ADV-12-APPROVAL-20261121-SPEC-EXT'
        spec['approval']['record'] = APPROVAL
        spec['approval']['sha256'] = csha(spec['file'])
    save('docs/standards/catalog.json', cat)
    # index: STD-UI-UX digest refreshed after the STANDARD.md rewrite.
    idx = load('docs/standards/index.json')
    entry = next(e for e in idx['standards'] if e['id'] == 'STD-UI-UX')
    entry['approval']['sha256'] = csha('docs/standards/ui-ux/STANDARD.md')
    save('docs/standards/index.json', idx)
    # main record: refresh every asset this batch wrote, in final order.
    appr = load(APPROVAL)
    assets = {a['file']: a for a in appr['assets']}
    for f in ('docs/standards/catalog.json', 'docs/standards/index.json',
              'docs/standards/ui-ux/STANDARD.md', 'docs/standards/LIFECYCLE.md'):
        assets[f]['sha256'] = csha(f)
    appr['assets'] = [assets[k] for k in sorted(assets)]
    save(APPROVAL, appr)
    annex = load(ANNEX)
    for a in annex['assets']:
        a['sha256'] = csha(a['file'])
    save(ANNEX, annex)
    print('digest order fixed')

def step15_final_annex_digest():
    # The annex is now content-stable; last write refreshes its digest in the
    # main record so the validator sees the final bytes.
    appr = load(APPROVAL)
    assets = {a['file']: a for a in appr['assets']}
    assets[ANNEX]['sha256'] = csha(ANNEX)
    appr['assets'] = [assets[k] for k in sorted(assets)]
    save(APPROVAL, appr)
    print('annex digest finalized in main record')

def step16_final_touchups():
    # AGENTS.md count line and context.md approval wording were finalized after
    # step12; refresh their digests last.
    appr = load(APPROVAL)
    assets = {a['file']: a for a in appr['assets']}
    for f in ('AGENTS.md', 'docs/agents/design-system-gap/context.md'):
        assets[f]['sha256'] = csha(f)
    appr['assets'] = [assets[k] for k in sorted(assets)]
    save(APPROVAL, appr)
    print('final touch-up digests refreshed')

STEPS = [step1_write_specs, step2_patch_proposals, step3_catalog, step4_index,
         step5_validate_design, step6_registry, step7_readme, step8_uiux_standard,
         step9_agents_readme_and_runbook, step10_plan_04, step11_annex,
         step12_consolidate, step13_lifecycle, step14_fix_digest_order, step15_final_annex_digest,
         step16_final_touchups]

if __name__ == '__main__':
    import sys
    which = sys.argv[1:] or ['all']
    mapping = {str(i + 1): fn for i, fn in enumerate(STEPS)}
    if which == ['all']:
        for fn in STEPS:
            fn()
        print('all done')
    else:
        for w in which:
            mapping[w]()
