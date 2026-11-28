# 安全静态门禁三件套（ai-demo-v2）

> ADV-127 交付物。v2 移植：源 V1 scripts/check_code_security.py + scripts/quality/{ast_grep_gate,semgrep_gate}.py + .ast-grep/ + .semgrep.yml。
> 条款权威：v2 docs/standards/security/code-security.md（SPEC-CODE-SECURITY）；工具注册见 agents/tools/registry.json。

## 组成

| 组件 | 文件 | 说明 |
| --- | --- | --- |
| GW-SEC 主门禁 | check_code_security.py + security-code-baseline.txt | 12 类 344 条评审转化规则（P0~P2），含上下文谓词（软删 WHERE 仅 update 块）与 allowlist 豁免 |
| ast-grep 门禁 | ast_grep_gate.py + ast-grep/（sgconfig + rules）+ ast-grep-baseline.tsv | AST 结构规则：System.out/printStackTrace/new ObjectMapper/Runtime.exec、innerHTML/eval/echarts 星号导入 |
| Semgrep 门禁 | semgrep_gate.py + semgrep.yml + semgrep-baseline.tsv | 通用模式规则：Mapper ${}/SELECT *、vue v-html、js eval/innerHTML；仅 ERROR 级计入门禁 |

## 调用（仓库根执行）

~~~text
py -3 quality/security/check_code_security.py                # GW-SEC 检查（退出 0=无新增违规，>0=阻断）
py -3 quality/security/check_code_security.py --update-baseline   # 整改缩量后重建基线（需在交付说明给出理由）
ast-grep scan --config quality/security/ast-grep/sgconfig.yml --json=pretty > .artifacts/gates/ast-grep.json
py -3 quality/security/ast_grep_gate.py --report .artifacts/gates/ast-grep.json
semgrep scan --config quality/security/semgrep.yml --metrics=off --json --output .artifacts/gates/semgrep.json
py -3 quality/security/semgrep_gate.py --report .artifacts/gates/semgrep.json
~~~

## 退出码纪律（CIC-01）

- 0 = 通过（GW-SEC：无新增违规；gate 脚本：命中均在基线内）。失败必须归因修复后重跑，禁止跳过/放宽/碰运气重跑/新增违规入基线。
- >0 = 新增违规阻断。存量违规在基线不挡路；新增合规路径只有两条——改代码达标，或规则 allowlist 说明误报理由。
- 整改缩量后重建基线并随代码同批提交；基线文件是治理资产，更新须留痕。

## 基线更新流程

1. 整改完成（或合理豁免调整后）在仓库根执行对应 --update-baseline；
2. 复跑不带参数的检查命令确认退出 0；
3. 基线文件随代码同批提交，PR/交付说明写明缩量或豁免理由。

## V1 → v2 适配点

| # | 适配 | 原因 |
| --- | --- | --- |
| 1 | REPO_ROOT 推导改为脚本上两级（quality/security/ → 仓库根） | 目录层级与 V1 不同 |
| 2 | BASELINE_PATH 移到 quality/security/ 下 | 基线与脚本同处，便于归属 security 写域 |
| 3 | 前端规则 include ai-admin/** → frontend/** | v2 前端根目录名 |
| 4 | EXCLUDE_DIR_PARTS 增 logs | v2 根目录存在 logs/ |
| 5 | iter_repo_files 对 is_file() 加 OSError 防护 | v2 .artifacts/mysql-export-tmp/data/mysql.sock 等特殊文件 Windows 无法 stat |
| 6 | ast-grep sgconfig ruleDirs 改为 rules（相对 sgconfig 所在目录） | sgconfig 随目录迁移 |
| 7 | 基线由本仓库现状重建（47 条 / 87 处，2026-11-22），不继承 V1 数值 | v2 代码库是子集+Boot4.2 批次 |

## 2026-11-22 实测记录

- py -3 quality/security/check_code_security.py --update-baseline：退出 0，47 条登记、87 处存量命中（GW-SQLI-SANDWICH/GW-SELECT-STAR/GW-DEBUG-OUT 等）；
- py -3 quality/security/check_code_security.py（检查模式）：退出 0「通过：无新增违规」；
- ast-grep CLI（Get-Command ast-grep / sg）：本机不可用 → ast-grep-baseline.tsv 暂为空基线（注释含建立命令）；
- semgrep CLI（Get-Command semgrep / py -3 shutil.which）：本机不可用 → semgrep-baseline.tsv 暂为空基线（注释含建立命令）；
- __pycache__/ 由根 .gitignore 的 __pycache__/ 规则排除，不入库。

## 遗留项

- ast-grep / semgrep CLI 安装后跑一次 scan + --update-baseline 即可激活两道 AST/通用门禁；CLI 未安装期间 GW-SEC 单独承担静态安全检查。
- frontend/ 目录建立后，GW-FE-* / vue-v-html 规则自动生效；无需改规则文件。
- CI 接线（security-static job 进 .github/workflows/quality.yml）属 devops_engineer 后续任务，本目录脚本已按容器内 python 可运行设计（纯标准库）。

