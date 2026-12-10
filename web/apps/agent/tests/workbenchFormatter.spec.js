import { describe, it } from 'node:test';
import assert from 'node:assert/strict';
import {
  formatCitationLabel,
  formatHistorySteps,
  formatLiveEvent,
  renderSafeMarkdown,
  runStatusLabel,
  summarizeKeyValues,
  unwrapAgentAnswer
} from '../src/utils/workbenchFormatter.js';

describe('workbenchFormatter', () => {
  it('unwraps ReAct JSON envelope into clean finalAnswer', () => {
    const raw = JSON.stringify({
      thought: '已完成查询',
      action: 'FINAL_ANSWER',
      finalAnswer: '## 查询结果\n- 共找到 **3** 条记录'
    });
    assert.equal(unwrapAgentAnswer(raw), '## 查询结果\n- 共找到 **3** 条记录');
  });

  it('extracts partial finalAnswer while streaming ReAct JSON', () => {
    const partial = '{"thought":"ok","action":"FINAL_ANSWER","finalAnswer":"正在汇总\\n第一条';
    assert.equal(unwrapAgentAnswer(partial), '正在汇总\n第一条');
  });

  it('formats standalone JSON as fenced code block', () => {
    const raw = '{"status":"ok","count":2}';
    assert.equal(unwrapAgentAnswer(raw), '```json\n{\n  "status": "ok",\n  "count": 2\n}\n```');
  });

  it('formats skill_loaded, tool_call, and tool_result into friendly entries', () => {
    const skill = formatLiveEvent('skill_loaded', {
      skillName: '知识库检索 SOP',
      unlockedTools: ['kb_search', 'doc_get']
    });
    assert.equal(skill.type, 'SKILL');
    assert.equal(skill.title, '知识库检索 SOP');
    assert.deepEqual(skill.badges, ['kb_search', 'doc_get']);

    const call = formatLiveEvent('tool_call', {
      toolCode: 'kb_search',
      toolName: '检索知识库',
      args: { query: '安全基线', topK: 5 }
    });
    assert.equal(call.type, 'TOOL');
    assert.equal(call.kvItems.length, 2);
    assert.equal(call.kvItems[0].key, 'query');

    const res = formatLiveEvent('tool_result', {
      toolCode: 'kb_search',
      summary: '{"total":3,"hit":"security-baseline.md"}'
    });
    assert.equal(res.type, 'RESULT');
    assert.equal(res.kvItems[0].key, 'total');
    assert.ok(res.prettyJson.includes('"total": 3'));
  });

  it('formats history steps cleanly', () => {
    const formatted = formatHistorySteps([
      { stepNo: 1, stepType: 'SKILL_LOAD', skillCode: 'kb-qa-sop', toolResultSummary: '已加载 SOP' },
      { stepNo: 2, stepType: 'TOOL_CALL', toolCode: 'kb_search', toolArgsJson: '{"q":"test"}', toolResultSummary: '{"ok":true}' }
    ]);
    assert.equal(formatted.length, 3);
    assert.equal(formatted[0].type, 'SKILL');
    assert.equal(formatted[1].type, 'TOOL');
    assert.equal(formatted[2].type, 'RESULT');
  });

  it('escapes HTML in renderSafeMarkdown to prevent XSS', () => {
    const html = renderSafeMarkdown('# 标题\n<script>alert(1)</script>\n- **重点**');
    assert.ok(!html.includes('<script>'));
    assert.ok(html.includes('&lt;script&gt;alert(1)&lt;/script&gt;'));
    assert.ok(html.includes('<h1>标题</h1>'));
    assert.ok(html.includes('<strong>重点</strong>'));
  });

  it('hides internal IDs in citations and tool args and localizes ABORTED', () => {
    assert.equal(
      formatCitationLabel({ badge: '[DW-1]', kind: 'DATASET', refId: 'ds:386149562730938368', title: '' }),
      '[DW-1] 数据仓数据集'
    );
    assert.equal(
      formatCitationLabel({ badge: '[KB-1]', kind: 'CHUNK', docId: '388320402750832640', title: '文档 #388320402750832640' }),
      '[KB-1] 知识库文档'
    );
    assert.equal(
      formatCitationLabel({ badge: '[KB-2]', kind: 'CHUNK', title: '《数据巡察规范》' }),
      '[KB-2] 《数据巡察规范》'
    );
    const kv = summarizeKeyValues({ datasetOrTable: 'ds:386149562730938368', kbId: 123, pageNum: 1 });
    assert.deepEqual(kv, [
      { key: 'datasetOrTable', value: '已关联数据集' },
      { key: 'pageNum', value: '1' }
    ]);
    assert.equal(runStatusLabel('ABORTED'), '已中止');
  });
});
